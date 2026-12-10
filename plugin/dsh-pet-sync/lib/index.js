/**
 * dsh-pet-sync —— DSH 的实时状态 + 余额 + 动画素材，一次给全。
 *
 *   GET /pet-state          实时状态（pose/busy/tool/text/running/balance）
 *   GET /pet-state?refresh=1 顺手刷新一次余额（DeepSeek 官方接口）
 *   GET /anim/list.json     本机 dsh-pet 的全部动画文件名
 *   GET /anim/<file.webm>   动画本体（App 直接从这儿取，不必把 53MB 打进 APK）
 *   POST /pet/chat          { text, context } -> { ok, text, sessionId }
 *   GET /health
 *
 * pose：idle | thinking | working | result | waiting | success | error
 * 余额：走 @deepseek-ai/dsh-credentials 的 DEEPSEEK_API_KEY，调 api.deepseek.com/user/balance，
 *       60 秒缓存；失败只标 ok:false，不影响主状态。
 *
 * 默认监听 0.0.0.0，方便同一局域网内的 App 自动发现；只读状态，不含 API Key。
 * 如需只允许本机：设置 DSH_PET_SYNC_HOST=127.0.0.1。
 * 只读：不写会话、不落盘；text 只留最近 80 字。
 */
import { createServer } from "node:http";
import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { createHash } from "node:crypto";
import { createUserMessage } from "@deepseek-ai/dsh-llm";
import { createReadStream, existsSync, mkdirSync, readFileSync, readdirSync, statSync, unlinkSync, writeFileSync } from "node:fs";
import os from "node:os";
import path from "node:path";

export const name = "dsh-pet-sync";

const execFileAsync = promisify(execFile);
const PORT = Number(process.env.DSH_PET_SYNC_PORT || 3921);
const HOST = process.env.DSH_PET_SYNC_HOST || "0.0.0.0";
const TRANSIENT_MS = 60000;
const BALANCE_TTL_MS = 60_000;

const LEGACY_ANIM_DIRS = [
  process.env.DSH_PET_ANIM_DIR,
  "/root/.dsh/plugin-src/dsh-pet/assets/webm",
  "/root/dsh-pet/assets/webm",
].filter(Boolean);

let cachedAnimDir;

/** 候选目录：显式环境变量优先，其次本机已装的 dsh-pet 包（Windows 上没有 /root 那套路径）。 */
function animCandidates() {
  const out = [...LEGACY_ANIM_DIRS];
  try {
    const profiles = path.join(os.homedir(), ".dsh", "profiles");
    for (const profile of readdirSync(profiles)) {
      out.push(path.join(profiles, profile, "node_modules", "dsh-pet", "assets", "webm"));
    }
  } catch {
    /* 没有 profiles 目录就只试前面几个 */
  }
  return out;
}

function animDir() {
  if (cachedAnimDir) return cachedAnimDir;
  for (const d of animCandidates()) {
    try {
      if (existsSync(d) && statSync(d).isDirectory()) {
        cachedAnimDir = d;
        return d;
      }
    } catch {
      /* 继续试下一个 */
    }
  }
  return "";
}

function listAnimations() {
  const d = animDir();
  if (!d) return [];
  try {
    return readdirSync(d).filter((f) => f.toLowerCase().endsWith(".webm")).sort((a, b) => a.localeCompare(b, "zh"));
  } catch {
    return [];
  }
}

function toolLabel(n) {
  const s = String(n || "");
  if (/bash|shell|exec|command|terminal/i.test(s)) return "正在执行命令";
  if (/write|edit|patch|apply|create/i.test(s)) return "正在改文件";
  if (/read|cat|view/i.test(s)) return "正在读文件";
  if (/grep|search|glob|find/i.test(s)) return "正在搜索";
  if (/fetch|web|http|browse/i.test(s)) return "正在联网";
  if (/task|agent|subagent/i.test(s)) return "正在派子任务";
  if (/todo|plan/i.test(s)) return "正在整理计划";
  if (/screenshot|image|vision/i.test(s)) return "正在看图";
  return "正在干活";
}

function currentTaskFromTodo(data) {
  const todos = Array.isArray(data?.todos) ? data.todos : [];
  let current;
  for (const t of todos) if (t?.status === "in_progress") current = t;
  if (!current) current = todos.find((t) => t?.status === "pending");
  const content = String(current?.content ?? "").trim();
  if (!content) return "";
  const points = Array.from(content);
  return points.length > 40 ? points.slice(0, 40).join("") + "…" : content;
}

async function captureScreen() {
  const tmp = path.join(os.tmpdir(), `dsh-pet-screen-${process.pid}-${Date.now()}.png`);
  const q = (v) => String(v).replace(/'/g, "''");
  try {
    if (process.platform === "win32") {
      const script = [
        "Add-Type -AssemblyName System.Windows.Forms;",
        "Add-Type -AssemblyName System.Drawing;",
        "$b=[System.Windows.Forms.Screen]::PrimaryScreen.Bounds;",
        "$bmp=New-Object System.Drawing.Bitmap $b.Width,$b.Height;",
        "$g=[System.Drawing.Graphics]::FromImage($bmp);",
        "$g.CopyFromScreen($b.Location,[System.Drawing.Point]::Empty,$b.Size);",
        `$bmp.Save('${q(tmp)}',[System.Drawing.Imaging.ImageFormat]::Png);`,
        "$g.Dispose(); $bmp.Dispose();",
      ].join(" ");
      await execFileAsync("powershell.exe", ["-NoProfile", "-NonInteractive", "-Command", script],
        { timeout: 15000, windowsHide: true, maxBuffer: 1024 * 1024 });
    } else if (process.platform === "darwin") {
      await execFileAsync("screencapture", ["-x", "-t", "png", tmp], { timeout: 15000 });
    } else {
      const candidates = [
        ["grim", [tmp]],
        ["gnome-screenshot", ["-f", tmp]],
        ["import", ["-window", "root", tmp]],
        ["scrot", ["-o", tmp]],
        ["spectacle", ["-b", "-n", "-o", tmp]],
      ];
      let ok = false, last = "";
      for (const [bin, args] of candidates) {
        try {
          await execFileAsync(bin, args, { timeout: 15000, maxBuffer: 1024 * 1024 });
          if (existsSync(tmp) && statSync(tmp).size > 0) { ok = true; break; }
        } catch (e) { last = String(e?.message || e); }
      }
      if (!ok) throw new Error(`没有可用的 Linux 截图命令（试过 grim/gnome-screenshot/import/scrot/spectacle）${last ? "：" + last : ""}`);
    }
    if (!existsSync(tmp) || statSync(tmp).size === 0) throw new Error("截图命令没有生成文件");
    return { platform: process.platform, data: readFileSync(tmp).toString("base64") };
  } finally {
    try { if (existsSync(tmp)) unlinkSync(tmp); } catch { /* ignore */ }
  }
}

function sendJson(res, code, obj) {
  if (!res || res.writableEnded || res.destroyed) return;
  try {
    const body = JSON.stringify(obj);
    if (!res.headersSent) {
      res.writeHead(code, { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" });
    }
    if (!res.writableEnded) res.end(body);
  } catch { /* 客户端已断开，不能再次写响应 */ }
}

export async function apply(ctx) {
  const state = {
    busy: false,
    pose: "idle",
    text: "",
    task: "",
    tool: "",
    running: 0,
    balance: { ok: false, reason: "pending", message: "余额还在拉取" },
    host: { platform: process.platform, arch: process.arch },
    updatedAt: Date.now(),
  };
  let decay = null;
  let apiKey = null;
  let goalRound = false;
  let closing = null;
  const replyBySession = new Map();
  const reasoningBySession = new Map();
  function isPetSession(session) {
    return String(session?.id || "").startsWith("pet-");
  }
  const petWork = new Map();
  let chatBusy = false;
  let agentsSvc = null;
  let defaultModelSvc = null;
  let attachmentsSvc = null;
  const petHandles = new Map();
  const petCreating = new Map();
  let workspaceRegistry = null;
  let workspaceReady = null;
  let petWorkspace = null;
  const PET_WORKSPACE = path.join(os.homedir(), "deepseek-pet-chat");
  const SESSION_MAP = path.join(PET_WORKSPACE, ".pet-sessions.json");
  let sessionIds = {};
  try { sessionIds = JSON.parse(readFileSync(SESSION_MAP, "utf8")); } catch { sessionIds = {}; }
  function saveSessionIds() {
    try { writeFileSync(SESSION_MAP, JSON.stringify(sessionIds, null, 2), "utf8"); } catch { /* 不影响聊天 */ }
  }

  ctx.inject(["agents"], (cctx) => {
    try { agentsSvc = cctx.get("agents"); } catch { /* ignore */ }
  });
  ctx.inject(["agentDefaultModel"], (cctx) => {
    try { defaultModelSvc = cctx.get("agentDefaultModel"); } catch { /* ignore */ }
  });
  ctx.inject(["attachments"], (cctx) => {
    try { attachmentsSvc = cctx.get("attachments"); } catch { /* ignore */ }
  });
  ctx.inject(["workspaceRegistry"], (cctx) => {
    try { workspaceRegistry = cctx.get("workspaceRegistry"); } catch { /* ignore */ }
  });

  function textFromMessage(message) {
    const blocks = Array.isArray(message?.content) ? message.content : [];
    return blocks.filter((b) => b?.type === "text" && typeof b.text === "string")
      .map((b) => b.text).join("").trim();
  }

  function reasoningFromMessage(message) {
    const blocks = Array.isArray(message?.content) ? message.content : [];
    return blocks.filter((b) => (b?.type === "reasoning" || b?.type === "thinking") && typeof b.text === "string")
      .map((b) => b.text).join("\n").trim();
  }

  const set = (patch) => {
    Object.assign(state, patch);
    state.updatedAt = Date.now();
  };
  const transient = (pose, text) => {
    set({ busy: false, pose, text });
    if (decay) clearTimeout(decay);
    decay = setTimeout(() => {
      if (state.pose === pose) set({ pose: "idle", text: "" });
    }, TRANSIENT_MS);
    decay.unref?.();
  };

  // ---- 余额（凭证服务可能还没就绪，用 ctx.inject 软等到它出现）----
  async function refreshBalance() {
    if (!apiKey) {
      set({ balance: { ok: false, reason: "no-credential", message: "没拿到 DeepSeek 凭证" } });
      return state.balance;
    }
    try {
      const res = await fetch("https://api.deepseek.com/user/balance", {
        headers: { Authorization: "Bearer " + apiKey, "User-Agent": "dsh-pet-sync" },
        signal: AbortSignal.timeout(8000),
      });
      if (!res.ok) throw new Error("HTTP " + res.status);
      const body = await res.json();
      const infos = Array.isArray(body?.balance_infos) ? body.balance_infos : [];
      const first = infos[0] || {};
      set({
        balance: {
          ok: true,
          currency: first.currency || "CNY",
          total: String(first.total_balance ?? ""),
          granted: String(first.granted_balance ?? ""),
          toppedUp: String(first.topped_up_balance ?? ""),
          at: Date.now(),
        },
      });
    } catch (error) {
      set({ balance: { ok: false, reason: "fetch-error", message: "查询失败：" + String(error?.message ?? error) } });
    }
    return state.balance;
  }

  ctx.inject(["credentials"], (cctx) => {
    try {
      const creds = cctx.get("credentials");
      // credentials.resolve 返回 ResolvedCredential（{ value, source }），老版本直接返回字符串。
      Promise.resolve(creds.resolve("DEEPSEEK_API_KEY"))
        .then((resolved) => {
          apiKey = (typeof resolved === "string" ? resolved : resolved?.value) || null;
          void refreshBalance();
        })
        .catch(() => {
          set({ balance: { ok: false, reason: "credential-error", message: "读取凭证出错" } });
        });
    } catch {
      set({ balance: { ok: false, reason: "credential-unavailable", message: "凭证服务不可用" } });
    }
  });

  const balanceTimer = setInterval(() => { void refreshBalance(); }, BALANCE_TTL_MS);
  balanceTimer.unref?.();

  // ---- 会话状态（原版六档：thinking / working / result / waiting / success / error）----
  ctx.on("session/event", (session, event) => {
    try {
      const type = event?.type;
      const data = event?.data;

      if (type === "assistant/message") {
        const text = textFromMessage(data?.message);
        if (text) replyBySession.set(session, text);
        const reasoning = reasoningFromMessage(data?.message);
        if (reasoning) reasoningBySession.set(session, reasoning);
      }
      // 桌宠会话：普通聊天不进入工作状态，只有真正调用工具才算“工作”
      if (isPetSession(session)) {
        if (type === "turn/start") {
          petWork.set(session, { did: false, error: false });
          return;
        }
        if (type === "user/message" || type === "todo/write" || type === "session/title") return;
        if (type === "tool/call") {
          const info = petWork.get(session) || { did: false, error: false };
          info.did = true;
          petWork.set(session, info);
          // 继续走下面的 tool/call 状态更新
        } else if (type === "tool/result") {
          // 继续走下面的忙碌/结果状态
        } else if (type === "approval/asked") {
          const info = petWork.get(session) || { did: false, error: false };
          info.did = true;
          petWork.set(session, info);
        } else if (type === "turn/end") {
          const info = petWork.get(session);
          petWork.delete(session);
          if (!info?.did) return;
          // 有实际工具执行，继续走下面的完成/出错状态
        } else {
          return;
        }
      }

      const clearDecay = () => {
        if (decay) { clearTimeout(decay); decay = null; }
      };

      if (type === "todo/write") {
        // 任务详情只更新文案，不切档位；和原版一样绑定当前活动会话
        if (state.pose && state.pose !== "idle") {
          clearDecay();
          set({ task: currentTaskFromTodo(data) });
        }
        return;
      }
      if (type === "user/message") {
        // 只判断 goal 自动续跑轮，不驱动档位
        const kind = String(data?.source?.kind ?? data?.source ?? "");
        goalRound = kind === "goal" || Boolean(data?.goalRound);
        closing = null;
        return;
      }
      if (type === "turn/start") {
        clearDecay();
        goalRound = false;
        closing = null;
        set({ busy: true, pose: "thinking", text: "开始思考…", task: "", tool: "", running: 0 });
        return;
      }
      if (type === "tool/call") {
        clearDecay();
        const name = String(data?.name || "");
        if (name === "update_goal") {
          try {
            const raw = data?.arguments ?? data?.input ?? "{}";
            const args = typeof raw === "string" ? JSON.parse(raw) : raw;
            const action = String(args?.action || "");
            if (action === "complete" || action === "blocked") closing = action;
          } catch { /* 非 JSON 按未收尾 */ }
        }
        if (name === "ask_user_question") {
          set({ busy: true, pose: "waiting", tool: name, text: "等你确认一下…" });
        } else {
          state.running = (state.running || 0) + 1;
          set({ busy: true, pose: "working", tool: name, text: toolLabel(name) });
        }
        return;
      }
      if (type === "tool/result") {
        clearDecay();
        state.running = Math.max(0, (state.running || 0) - 1);
        if (state.running > 0) {
          set({ busy: true, pose: "working", text: "还有任务在跑…" });
        } else {
          set({ busy: true, pose: "result", text: "整理一下刚才的结果…" });
        }
        return;
      }
      if (type === "approval/asked") {
        clearDecay();
        set({ busy: true, pose: "waiting", text: "等你确认一下…" });
        return;
      }
      if (type === "turn/end") {
        clearDecay();
        const reason = String(data?.reason?.kind || "");
        if (reason === "completed") {
          if (goalRound && closing !== "complete") {
            set({ busy: true, pose: closing === "blocked" ? "error" : "result",
                  text: closing === "blocked" ? "目标被阻塞了…" : "这一轮完成，继续下一步…" });
          } else {
            transient("success", goalRound ? "整个任务收尾啦！" : "这轮好啦");
          }
        } else if (reason === "blocked") {
          set({ busy: true, pose: "waiting", text: "等你确认一下…" });
        } else if (reason === "error" || reason === "failed" || reason === "max-tokens" || reason === "timeout") {
          transient("error", "这一轮出错了…");
        } else {
          set({ busy: false, pose: "idle", text: "先停一下～", task: "", tool: "", running: 0 });
        }
        state.running = 0;
        state.tool = "";
        goalRound = false;
        closing = null;
      }
    } catch {
      /* 绝不影响 agent */
    }
  });

  async function ensurePetWorkspace() {
    if (workspaceReady) return workspaceReady;
    workspaceReady = (async () => {
      try { mkdirSync(PET_WORKSPACE, { recursive: true }); } catch { /* ignore */ }
      try {
        petWorkspace = await workspaceRegistry?.create?.(PET_WORKSPACE, "deepseek-pet-chat");
      } catch { /* 已存在或服务缺失 */ }
      await pruneOldSessions();
      return PET_WORKSPACE;
    })().finally(() => { workspaceReady = null; });
    return workspaceReady;
  }

  function setPetTitle(agent, title) {
    try {
      if (!agent?.session || !title) return;
      agent.session.append("session/title", {
        title: String(title).slice(0, 40),
        messageSeqs: [],
        source: { kind: "user" },
      });
    } catch { /* 标题不是对话必需项 */ }
  }

  function petKey(petId, petName, mode) {
    return createHash("sha1").update(String(petName || petId || "main") + "|" + String(mode || "chat")).digest("hex").slice(0, 12);
  }

  async function getPetHandle(petId, petName, mode, effort) {
    const key = petKey(petId, petName, mode);
    const title = mode === "whisper"
      ? (petName || "桌宠") + "-碎碎念"
      : (mode === "command" ? (petName || "桌宠") + "-命令" : (petName || "桌宠") + "-对话");
    if (petHandles.get(key)?.agent) {
      const h = petHandles.get(key);
      const live = agentsSvc?.get?.(h.agent.session?.id);
      if (live === h.agent) {
        setPetTitle(h.agent, title);
        return h;
      }
      petHandles.delete(key);
    }
    if (petCreating.has(key)) return petCreating.get(key);
    const creating = (async () => {
      if (!agentsSvc) throw new Error("DSH agents 服务还没就绪");
      const cwd = await ensurePetWorkspace();
      const selection = defaultModelSvc?.currentSelection?.();
      const optsBase = { sessionId: "", meta: { cwd } };
      if (selection?.provider && selection?.model) {
        optsBase.agentOptions = { ...selection };
        if (effort) optsBase.agentOptions.reasoningEffort = effort;
      }
      let h = null;
      const existingId = sessionIds[key];
      if (existingId) {
        const live = agentsSvc.get?.(existingId);
        if (live?.agent) {
          h = { agent: live.agent, dispose: async () => {} };
        } else {
          try {
            h = await agentsSvc.resume({ resumeSessionId: existingId, agentOptions: optsBase.agentOptions });
          } catch {
            try { await petWorkspace?.detachSession?.(existingId); } catch { /* ignore */ }
            delete sessionIds[key];
            saveSessionIds();
          }
        }
      }
      if (!h) {
        const sessionId = `pet-${key}-${Date.now().toString(36)}`;
        const opts = { ...optsBase, sessionId };
        h = await agentsSvc.create(opts);
        sessionIds[key] = sessionId;
        saveSessionIds();
      }
      try { await petWorkspace?.attachSession?.(h.agent.session?.id); } catch { /* 会话可能尚未入库 */ }
      setPetTitle(h.agent, title);
      petHandles.set(key, h);
      return h;
    })().finally(() => { petCreating.delete(key); });
    petCreating.set(key, creating);
    return creating;
  }

  let activeStreamSession = "";
  ctx.on("agent/assistant-stream", (payload) => {
    try {
      const frame = payload?.frame;
      if (!activeStreamSession || frame?.type !== "chunk") return;
      const attempt = String(frame.attemptId || "");
      if (!attempt.startsWith(activeStreamSession + ":")) return;
      const chunk = frame.chunk;
      if (chunk?.type === "reasoning-delta" && typeof chunk.text === "string" && chunk.text) {
        reasoningBySession.set(activeStreamSession,
          (reasoningBySession.get(activeStreamSession) || "") + chunk.text);
      }
    } catch { /* ignore */ }
  });

  async function pruneOldSessions() {
    try {
      const active = new Set(Object.values(sessionIds));
      const ids = Array.isArray(petWorkspace?.sessionIds) ? [...petWorkspace.sessionIds] : [];
      for (const id of ids) {
        if (String(id).startsWith("pet-") && !active.has(id)) {
          try { await petWorkspace.detachSession(id); } catch { /* ignore */ }
        }
      }
    } catch { /* ignore */ }
  }

  // ---- HTTP ----
  const server = createServer((req, res) => {
    try {
      const u = new URL(req.url || "/", "http://127.0.0.1");
      const url = u.pathname;

      if (url === "/pet-state" || url === "/pet-state.json") {
        const refresh = u.searchParams.get("refresh") === "1";
        const reply = () => {
          res.writeHead(200, {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "no-store",
            "Access-Control-Allow-Origin": "*",
          });
          res.end(JSON.stringify(state));
        };
        if (refresh) { refreshBalance().then(reply).catch(reply); } else reply();
        return;
      }

      if (url === "/anim/list.json") {
        const files = listAnimations();
        res.writeHead(200, {
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "no-store",
          "Access-Control-Allow-Origin": "*",
        });
        res.end(JSON.stringify({ dir: animDir(), count: files.length, files }));
        return;
      }

      if (url.startsWith("/anim/")) {
        const dir = animDir();
        const name = decodeURIComponent(url.slice("/anim/".length));
        if (!dir || !name || name.includes("/") || name.includes("..")) {
          res.writeHead(404);
          res.end("not found");
          return;
        }
        const file = path.join(dir, name);
        if (!existsSync(file) || !statSync(file).isFile()) {
          res.writeHead(404);
          res.end("not found");
          return;
        }
        res.writeHead(200, { "Content-Type": "video/webm", "Cache-Control": "public, max-age=3600" });
        createReadStream(file).pipe(res);
        return;
      }

      if (url === "/pet/screen" && req.method === "GET") {
        captureScreen()
          .then((r) => sendJson(res, 200, { ok: true, platform: r.platform, mime: "image/png", data: r.data }))
          .catch((e) => sendJson(res, 500, { ok: false, platform: process.platform, error: String(e?.message ?? e) }));
        return;
      }

      if (url === "/pet/chat" && req.method === "POST") {
        if (chatBusy) {
          sendJson(res, 429, { ok: false, error: "桌宠对话还在处理上一条" });
          return;
        }
        let body = "";
        req.on("data", (chunk) => {
          body += chunk;
          if (body.length > 80 * 1024 * 1024) req.destroy();
        });
        req.on("end", async () => {
          chatBusy = true;
          let handle;
          try {
            const input = JSON.parse(body || "{}");
            const text = String(input.text || "").trim();
            if (!text) throw new Error("缺少 text");
            const context = String(input.context || "").trim().slice(0, 12000);
            const petId = String(input.petId || "");
            const petName = String(input.petName || "桌宠").trim() || "桌宠";
            const rawMode = String(input.mode || "chat");
            const mode = rawMode === "whisper" ? "whisper" : (rawMode === "command" ? "command" : "chat");
            const effort = String(input.reasoningEffort || "").trim();
            handle = await getPetHandle(petId, petName, mode, effort);
            const agent = handle.agent;
            const sessionId = agent.session?.id || "pet";
            if (effort && agent.model?.select) {
              const cur = agent.model.current?.();
              if (cur?.provider && cur?.model) {
                try {
                  agent.model.select({ provider: cur.provider, model: cur.model, reasoningEffort: effort });
                } catch (error) {
                  ctx.logger?.warn?.(`[dsh-pet-sync] reasoning select failed: ${error?.message ?? error}`);
                }
              }
            }
            replyBySession.delete(agent.session);
            reasoningBySession.delete(agent.session);
            const promptName = petName === "蓝毛小女仆" ? "小女仆" : petName;
            const prompt = [
              "你现在是用户 Android 桌面上的桌宠「" + promptName + "」，不是在写代码的助手。",
              mode === "whisper"
                ? "这是碎碎念对话：只输出一句轻轻的短句，不要执行工具，不要长篇解释。"
                : (mode === "command"
                  ? "这是命令模式：优先调用工具完成用户交代的任务，最后简短汇报结果。"
                  : "请保持桌宠人设和语气，同时可以使用工具完成用户的指令。"),
              "最终只输出可以对用户说的自然语言，不要输出工具日志、JSON 或执行过程。",
              context ? "【桌宠上下文】\n" + context : "",
              "【" + (mode === "whisper" ? "碎碎念请求" : "用户说") + "】\n" + text,
            ].filter(Boolean).join("\n\n");
            activeStreamSession = agent.session?.id || "";
            let content = [{ type: "text", text: prompt }];
            const image = input.image;
            if (image?.data && image?.mediaType) {
              if (!attachmentsSvc?.admitPromptContent) throw new Error("图片附件服务未就绪");
              content.push({
                type: "image",
                data: String(image.data),
                mediaType: String(image.mediaType),
                ...(image.name ? { name: String(image.name) } : {}),
              });
              content = await attachmentsSvc.admitPromptContent(content);
            }
            agent.followup(createUserMessage({
              content,
              source: { kind: "pet-app" },
            }));
            await Promise.race([
              agent.whenIdle(),
              new Promise((_, reject) => setTimeout(() => reject(new Error("DSH 处理超时")), 120_000)),
            ]);
            try { await petWorkspace?.attachSession?.(sessionId); } catch { /* 下次请求会重试 */ }
            let reply = replyBySession.get(agent.session) || "";
            const reasoning = reasoningBySession.get(agent.session) || "";
            if (!reply) {
              const events = Array.isArray(agent.session?.events) ? agent.session.events : [];
              for (const ev of events) {
                if (ev?.type === "assistant/message") {
                  const t = textFromMessage(ev?.data?.message);
                  if (t) reply = t;
                }
              }
            }
            if (!reply) {
              const evs = Array.isArray(agent.session?.events) ? agent.session.events : [];
              const types = evs.map((x) => x?.type).filter(Boolean);
              const last = types.slice(-8).join(",");
              ctx.logger?.warn?.(`[dsh-pet-sync] no reply session=${agent.session?.id} seq=${agent.session?.seq} events=${evs.length} last=${last}`);
              throw new Error("DSH 没有返回文字（events=" + evs.length + " last=" + last + "）");
            }
            sendJson(res, 200, { ok: true, text: reply, reasoning, sessionId: agent.session?.id || sessionId });
          } catch (error) {
            try { handle?.agent?.cancel?.({ kind: "pet-chat-failed" }); } catch { /* ignore */ }
            sendJson(res, 500, { ok: false, error: String(error?.message ?? error) });
          } finally {
            activeStreamSession = "";
            chatBusy = false;
          }
        });
        return;
      }

      if (url === "/health") {
        res.writeHead(200, { "Content-Type": "text/plain" });
        res.end("OK");
        return;
      }

      res.writeHead(404, { "Content-Type": "text/plain" });
      res.end("not found");
    } catch (error) {
      try { res.writeHead(500); res.end(String(error?.message ?? error)); } catch { /* ignore */ }
    }
  });

  // 端口被占（本机 3921 常被安全软件/残留句柄占住）时顺延几个端口，避免整插件静默失效。
  const MAX_PORT_TRIES = 10;
  server.once("listening", () => {
    const actual = server.address()?.port ?? PORT;
    ctx.logger?.info?.(
      `[dsh-pet-sync] 桌宠状态：http://${HOST}:${actual}/pet-state（动画 ${listAnimations().length} 个）`,
    );
  });
  const listen = (port, attempt = 0) => {
    server.once("error", (error) => {
      if (error?.code === "EADDRINUSE" && attempt < MAX_PORT_TRIES) {
        listen(port + 1, attempt + 1);
        return;
      }
      ctx.logger?.warn?.(`[dsh-pet-sync] ${HOST}:${port} 监听失败：${error?.message ?? error}`);
    });
    server.listen(port, HOST);
  };
  listen(PORT);

  ctx.effect(() => () => {
    if (decay) clearTimeout(decay);
    clearInterval(balanceTimer);
    try { server.close(); } catch { /* ignore */ }
  }, "dsh-pet-sync: http 服务");
}
