#!/usr/bin/env node
/**
 * dsha-pet-bridge —— 把「本地正在运行的 DSH」状态暴露给安卓桌宠。
 *
 * 不依赖 DSH 重启、不注入插件、不需要浏览器登录态：
 * 它只读 $DSH_HOME/sessions/<workspace>/session-xxx/session.v4.jsonl.zstd 这个
 * 追加写入的会话日志，边解 zstd 帧边解析事件，推导出：
 *
 *   pose = idle | think | busy | tidy | wait | ok | error
 *   text = 最近一句工作状态 / 助手正文片段
 *   tool = 最近一次工具名
 *
 * 然后在本机 HTTP 上提供（与 dsh-pet-sync 的 /pet-state 同形，App 直接轮询）：
 *
 *   GET /pet-state            当前状态
 *   GET /pet-state?refresh=1  顺手刷新一次 DeepSeek 余额
 *   GET /sessions             最近活跃的会话列表
 *   GET /health               健康检查
 *
 * 用法：
 *   node bridge/dsha-pet-bridge.mjs                 # 127.0.0.1:3921，自动跟随最新会话
 *   node bridge/dsha-pet-bridge.mjs --host 0.0.0.0  # 允许手机通过局域网访问
 *   node bridge/dsha-pet-bridge.mjs --session /path/to/session-xxx
 *   node bridge/dsha-pet-bridge.mjs --once          # 打印一次状态后退出
 */

import { createServer } from 'node:http';
import { closeSync, existsSync, openSync, readFileSync, readdirSync, readSync, statSync } from 'node:fs';
import { basename, join, resolve } from 'node:path';
import { zstdDecompressSync } from 'node:zlib';

const DSH_HOME = process.env.DSH_HOME || process.env.DSHA_HOME || join(process.env.HOME || '/root', '.dsh');
const SESSIONS_ROOT = join(DSH_HOME, 'sessions');
const TRANSIENT_MS = 60000;
const BALANCE_TTL_MS = 60_000;
const ZSTD_MAGIC = Buffer.from([0x28, 0xb5, 0x2f, 0xfd]);

function arg(name, fallback) {
  const i = process.argv.indexOf('--' + name);
  if (i < 0) return fallback;
  const v = process.argv[i + 1];
  return v === undefined || v.startsWith('--') ? true : v;
}
const PORT = Number(arg('port', process.env.DSH_PET_BRIDGE_PORT || 3921));
const HOST = String(arg('host', process.env.DSH_PET_BRIDGE_HOST || '127.0.0.1'));
const INTERVAL = Number(arg('interval', 650));
const FIXED_SESSION = arg('session', '');
const ONCE = Boolean(arg('once', false));

function short(s, n = 96) {
  if (typeof s !== 'string') return '';
  s = s.replace(/\s+/gu, ' ').trim();
  return s.length <= n ? s : s.slice(0, n) + '…';
}

function toolLabel(name) {
  const s = String(name || '');
  if (/bash|shell|exec|command|terminal/iu.test(s)) return '正在执行命令';
  if (/write|edit|patch|apply|create/iu.test(s)) return '正在改文件';
  if (/read|cat|view/iu.test(s)) return '正在读文件';
  if (/grep|search|glob|find/iu.test(s)) return '正在搜索';
  if (/fetch|web|http|browse/iu.test(s)) return '正在联网';
  if (/task|agent|subagent/iu.test(s)) return '正在派子任务';
  if (/todo|plan/iu.test(s)) return '正在整理计划';
  if (/screenshot|image|vision/iu.test(s)) return '正在看图';
  if (/apply_patch|patch/iu.test(s)) return '正在打补丁';
  return s ? '正在用 ' + s : '正在干活';
}

function textOfMessage(message) {
  if (!message || typeof message !== 'object') return '';
  const content = message.content;
  if (typeof content === 'string') return content;
  if (!Array.isArray(content)) return '';
  return content
    .map((part) => (part && part.type === 'text' && typeof part.text === 'string' ? part.text : ''))
    .join('\n')
    .trim();
}

function findSessionFiles(root) {
  const out = [];
  const walk = (dir, depth) => {
    if (depth > 4) return;
    let names;
    try { names = readdirSync(dir, { withFileTypes: true }); } catch { return; }
    for (const ent of names) {
      if (ent.name === '.sessions-trash' || ent.name.startsWith('.')) continue;
      const p = join(dir, ent.name);
      if (ent.isDirectory()) walk(p, depth + 1);
      else if (ent.isFile() && ent.name === 'session.v4.jsonl.zstd') {
        try {
          const st = statSync(p);
          out.push({ path: p, mtime: st.mtimeMs, size: st.size });
        } catch { /* 忽略读不到的会话 */ }
      }
    }
  };
  walk(root, 0);
  out.sort((a, b) => b.mtime - a.mtime);
  return out;
}

function findBySessionId(id) {
  if (!id) return '';
  const files = findSessionFiles(SESSIONS_ROOT);
  const hit = files.find((f) => basename(join(f.path, '..')) === id || f.path.includes(id));
  return hit ? hit.path : '';
}

class SessionTail {
  constructor(path) {
    this.path = path;
    this.offset = 0;
    this.pendingBytes = Buffer.alloc(0);
    this.pendingText = '';
    this.events = 0;
  }

  reset() {
    this.offset = 0;
    this.pendingBytes = Buffer.alloc(0);
    this.pendingText = '';
    this.events = 0;
  }

  /** 读取新增字节 → 拆帧 → 解压 → 逐行回调。 */
  poll(onLine) {
    let st;
    try { st = statSync(this.path); } catch { return false; }
    if (st.size < this.offset) this.reset();
    if (st.size === this.offset) return true;
    let fd;
    let chunk;
    try {
      fd = openSync(this.path, 'r');
      const len = st.size - this.offset;
      chunk = Buffer.alloc(len);
      let read = 0;
      while (read < len) {
        const n = readSync(fd, chunk, read, len - read, this.offset + read);
        if (n <= 0) break;
        read += n;
      }
      chunk = chunk.subarray(0, read);
      this.offset += read;
    } catch {
      return false;
    } finally {
      if (fd !== undefined) { try { closeSync(fd); } catch { /* ignore */ } }
    }

    let buf = Buffer.concat([this.pendingBytes, chunk]);
    if (buf.length < 4) { this.pendingBytes = buf; return true; }
    // 丢掉帧头之前的杂质（正常情况下没有）
    if (buf.indexOf(ZSTD_MAGIC) !== 0) {
      const first = buf.indexOf(ZSTD_MAGIC);
      if (first < 0) { this.pendingBytes = buf.length > 1024 * 1024 ? Buffer.alloc(0) : buf; return true; }
      buf = buf.subarray(first);
    }
    let pos = 0;
    while (pos + 4 <= buf.length) {
      const next = buf.indexOf(ZSTD_MAGIC, pos + 4);
      const end = next < 0 ? buf.length : next;
      const seg = buf.subarray(pos, end);
      let text;
      try {
        text = zstdDecompressSync(seg).toString('utf8');
      } catch {
        if (next < 0) {
          // 末尾帧还没写完，留给下一次
          this.pendingBytes = buf.subarray(pos);
          return true;
        }
        pos = end;
        continue;
      }
      const merged = this.pendingText + text;
      const lines = merged.split('\n');
      this.pendingText = lines.pop() ?? '';
      for (const line of lines) {
        const s = line.trim();
        if (!s) continue;
        this.events++;
        try { onLine(JSON.parse(s)); } catch { /* 坏行不影响后续 */ }
      }
      pos = end;
    }
    this.pendingBytes = Buffer.alloc(0);
    return true;
  }
}

const state = {
  ok: true,
  pose: 'idle',
  text: '',
  task: '',
  tool: '',
  running: 0,
  session: '',
  sessionTitle: '',
  cwd: '',
  turn: 0,
  event: '',
  updatedAt: Date.now(),
  startedAt: Date.now(),
  events: 0,
  balance: { ok: false, reason: 'pending', message: '余额还没拉取' },
};

let transientUntil = 0;
let goalRound = false;
let closing = null;
let lastAssistant = '';
let tail = null;
let currentPath = '';
let balanceKey = '';
let lastBalanceAt = 0;

function set(patch, event = '') {
  Object.assign(state, patch);
  if (event) state.event = event;
  state.updatedAt = Date.now();
}

function transient(pose, text, event) {
  set({ pose, text, tool: '', event }, event);
  transientUntil = Date.now() + TRANSIENT_MS;
}

function currentTaskFromTodo(data) {
  const todos = Array.isArray(data?.todos) ? data.todos : [];
  let current;
  for (const t of todos) if (t?.status === 'in_progress') current = t;
  if (!current) current = todos.find((t) => t?.status === 'pending');
  const content = String(current?.content ?? '').trim();
  if (!content) return null;
  const points = Array.from(content);
  return points.length > 40 ? points.slice(0, 40).join('') + '…' : content;
}

function processEvent(o) {
  if (!o || typeof o !== 'object') return;
  const data = o.data || {};
  switch (o.type) {
    case 'session':
      set({ session: o.id || currentPath, cwd: o.cwd || '', pose: 'idle', text: '', tool: '', running: 0, turn: 0 }, o.type);
      break;
    case 'session/title':
      if (typeof data.title === 'string') set({ sessionTitle: data.title }, o.type);
      break;
    case 'turn/start':
      goalRound = false;
      closing = null;
      set({ pose: 'think', text: '开始思考…', task: '', tool: '', turn: Number(data.turn) || 0, running: 0 }, o.type);
      break;
    case 'user/message': {
      const kind = String(data?.source?.kind ?? data?.source ?? '');
      goalRound = kind === 'goal' || Boolean(data?.goalRound);
      closing = null;
      // 原版 user/message 只负责标记 goal 续跑轮，不驱动档位动画
      break;
    }
    case 'step/start':
      break;
    case 'assistant/message': {
      const t = textOfMessage(data.message);
      if (t) lastAssistant = t;
      // 原版 workStatus 不由 assistant/message 驱动，保持当前档位
      break;
    }
    case 'tool/call': {
      const name = String(data.name || '');
      if (name === 'update_goal') {
        try {
          const raw = data.arguments ?? data.input ?? '{}';
          const args = typeof raw === 'string' ? JSON.parse(raw) : raw;
          const action = String(args?.action || '');
          if (action === 'complete' || action === 'blocked') closing = action;
        } catch {}
      }
      const waiting = name === 'ask_user_question';
      set({
        pose: waiting ? 'wait' : 'busy',
        tool: name,
        running: waiting ? state.running : Math.max(1, state.running + 1),
        text: waiting ? '等你确认一下…' : toolLabel(name),
      }, o.type);
      break;
    }
    case 'tool/result': {
      state.running = Math.max(0, state.running - 1);
      const failed = Boolean(data.error || data.message?.error)
        || (Array.isArray(data.message?.content) && data.message.content.some((p) => p && p.type === 'tool-error'));
      // 原版 tool/result 统一进「整理」；失败由 turn/end 的错误兜底，不在这里提前庆祝/报错
      if (state.running > 0) {
        set({ pose: 'busy', text: '还有任务在跑…' }, o.type);
      } else {
        set({ pose: 'tidy', text: '整理一下刚才的结果…' }, o.type);
      }
      break;
    }
    case 'approval/asked':
      set({ pose: 'wait', text: '等你确认一下…' }, o.type);
      break;
    case 'step/end':
      // 原版不因 step/end 切档
      break;
    case 'turn/end': {
      const reason = String(data.reason?.kind || '');
      if (reason === 'completed') {
        // goal 自动续跑的中间轮只算「整理」，真正收尾（closing=complete）才庆祝
        if (goalRound && closing !== 'complete') {
          set({ pose: closing === 'blocked' ? 'error' : 'tidy',
                text: closing === 'blocked' ? '目标被阻塞了…' : '这一轮完成，继续下一步…' }, o.type);
        } else {
          transient('ok', goalRound ? '整个任务收尾啦！' : '这轮好啦', o.type);
        }
      } else if (reason === 'blocked') {
        set({ pose: 'wait', text: '等你确认一下…' }, o.type);
      } else if (reason === 'error' || reason === 'failed' || reason === 'max-tokens' || reason === 'timeout') {
        transient('error', '这一轮出错了…', o.type);
      } else {
        set({ pose: 'idle', text: '先停一下～', tool: '', running: 0 }, o.type);
      }
      state.running = 0;
      state.tool = '';
      goalRound = false;
      closing = null;
      break;
    }
    case 'todo/write': {
      // 任务详情只更新文案，不切档位；state/task 同属当前会话
      if (state.pose && state.pose !== 'idle') {
        const task = currentTaskFromTodo(data);
        set({ task: task || '' }, o.type);
      }
      break;
    }
    case 'workspace/changes':
      break;
    default:
      break;
  }
}

function followNewest() {
  const files = findSessionFiles(SESSIONS_ROOT);
  if (files.length === 0) return;
  let path;
  if (FIXED_SESSION) {
    path = FIXED_SESSION === true ? '' : String(FIXED_SESSION);
    if (path && !existsSync(path)) path = findBySessionId(basename(path));
  } else {
    path = files[0].path;
  }
  if (!path) return;
  if (path !== currentPath) {
    currentPath = path;
    tail = new SessionTail(path);
    state.session = basename(join(path, '..'));
    state.events = 0;
    console.log('[bridge] 跟随会话：' + path);
  }
  if (tail) {
    tail.poll((line) => {
      state.events = tail.events;
      processEvent(line);
    });
  }
}

function readCredentialKey() {
  try {
    const p = join(DSH_HOME, '.credentials.yaml');
    if (!existsSync(p)) return '';
    const raw = readFileSync(p, 'utf8');
    const m = raw.match(/DEEPSEEK(?:_OFFICIAL)?_API_KEY\s*:\s*(sk-[A-Za-z0-9_-]+)/u);
    return m ? m[1] : '';
  } catch {
    return '';
  }
}

async function refreshBalance(force = false) {
  if (!balanceKey) balanceKey = readCredentialKey();
  if (!balanceKey) {
    state.balance = { ok: false, reason: 'no-credential', message: '没找到 DeepSeek 凭证' };
    return state.balance;
  }
  if (!force && Date.now() - lastBalanceAt < BALANCE_TTL_MS) return state.balance;
  lastBalanceAt = Date.now();
  try {
    const res = await fetch('https://api.deepseek.com/user/balance', {
      headers: { Authorization: 'Bearer ' + balanceKey, 'User-Agent': 'dsha-pet-bridge/1.0' },
      signal: AbortSignal.timeout(9000),
    });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    const body = await res.json();
    const first = Array.isArray(body?.balance_infos) ? body.balance_infos[0] : undefined;
    if (!first) throw new Error('响应缺少 balance_infos');
    state.balance = {
      ok: true,
      currency: first.currency || 'CNY',
      total: String(first.total_balance ?? ''),
      granted: String(first.granted_balance ?? ''),
      toppedUp: String(first.topped_up_balance ?? ''),
      at: Date.now(),
    };
  } catch (e) {
    state.balance = { ok: false, reason: 'fetch-error', message: '查询失败：' + (e?.message ?? String(e)) };
  }
  return state.balance;
}

function snapshot() {
  const now = Date.now();
  if (state.pose === 'error' && transientUntil > 0 && now > transientUntil) {
    set({ pose: 'idle', text: '我在这儿陪你～', tool: '' }, 'decay');
  }
  if ((state.pose === 'ok') && transientUntil > 0 && now > transientUntil) {
    set({ pose: 'idle', text: '', tool: '' }, 'decay');
  }
  return { ...state, ageMs: now - state.updatedAt };
}

function startServer() {
  const server = createServer(async (req, res) => {
    const u = new URL(req.url || '/', 'http://127.0.0.1');
    const json = (code, obj) => {
      res.writeHead(code, {
        'Content-Type': 'application/json; charset=utf-8',
        'Cache-Control': 'no-store',
        'Access-Control-Allow-Origin': '*',
      });
      res.end(JSON.stringify(obj));
    };
    if (u.pathname === '/pet-state' || u.pathname === '/pet-state.json') {
      if (u.searchParams.get('refresh') === '1') await refreshBalance(true);
      return json(200, snapshot());
    }
    if (u.pathname === '/sessions') {
      const rows = findSessionFiles(SESSIONS_ROOT).slice(0, 8).map((f) => ({
        id: basename(join(f.path, '..')),
        path: f.path,
        mtime: f.mtime,
        size: f.size,
        current: f.path === currentPath,
      }));
      return json(200, { ok: true, sessions: rows });
    }
    if (u.pathname === '/health') {
      res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
      return res.end('OK ' + state.pose + ' ' + state.session);
    }
    if (u.pathname === '/shutdown' && req.method === 'POST') {
      json(200, { ok: true });
      setTimeout(() => process.exit(0), 50);
      return;
    }
    return json(404, { ok: false, error: 'not found' });
  });
  server.on('error', (e) => {
    console.error('[bridge] 监听失败：' + (e?.message ?? e));
    process.exitCode = 1;
  });
  server.listen(PORT, HOST, () => {
    console.log(`[bridge] 桌宠状态源：http://${HOST}:${PORT}/pet-state`);
    console.log(`[bridge] 会话根目录：${SESSIONS_ROOT}`);
    if (HOST === '127.0.0.1') {
      console.log('[bridge] 仅本机可访问；手机若不在同一网络命名空间，请用 --host 0.0.0.0');
    }
  });
}

function main() {
  console.log('[bridge] dsha-pet-bridge 启动');
  followNewest();
  if (ONCE) {
    if (tail) tail.poll((line) => processEvent(line));
    // 再等一拍，确保末尾帧被解出来
    setTimeout(() => {
      console.log(JSON.stringify(snapshot(), null, 2));
      process.exit(0);
    }, 300);
    return;
  }
  startServer();
  setInterval(() => {
    try { followNewest(); } catch (e) { console.warn('[bridge] follow: ' + (e?.message ?? e)); }
  }, INTERVAL).unref?.();
  setInterval(() => { void refreshBalance(false); }, BALANCE_TTL_MS).unref?.();
  void refreshBalance(false);
  process.on('SIGINT', () => process.exit(0));
  process.on('SIGTERM', () => process.exit(0));
}

main();
