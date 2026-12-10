/* dsh-pet Android · 动画链（移植自 dsh-pet src/client/pet.ts 的行为，纯 JS 渲染壳） */
(function () {
  'use strict';

  var P = window.PET_CONFIG || {};
  var A = P.animations || {};
  var W = P.weights || { idle: 10, turn: 5, move: 5 };
  var FILES = P.files || {};

  var va = document.getElementById('va');
  var vb = document.getElementById('vb');
  var front = va;
  var back = vb;

  var generation = 0;
  var currentName = '';
  var mode = 'chain';          // chain | once | event | hold
  var paused = false;
  var dragging = false;
  var facing = Math.random() < 0.5 ? 1 : -1;
  var chainTimer = null;
  var lastRandom = '';
  var lastEventPick = {};
  var CUSTOM = {};
  var REDUCED = false;
  var eventLoop = null;
  var poseWaitToken = 0;
  var lastMoveAt = 0;
  var ROAM_GUARANTEE = true;
  var WALK_FIX = true;
  var noMirrorNow = false;
  var started = false;
  var randomEnabled = true;
  var actionBusy = false;
  var roamPending = false;
  var dshLock = false;
  var stunned = false;
  var baifanLock = false;
  var flightLock = false;

  function bridge() {
    try {
      if (typeof PetBridge !== 'undefined' && PetBridge) return PetBridge;
    } catch (e) {}
    return null;
  }
  function log(msg) {
    var b = bridge();
    try { if (b && b.onLog) b.onLog(String(msg)); } catch (e) {}
  }

  function choose(list) {
    if (!list || !list.length) return null;
    return list[Math.floor(Math.random() * list.length)];
  }
  function chooseDifferent(list, last) {
    if (!list || !list.length) return null;
    if (list.length === 1) return list[0];
    for (var i = 0; i < 5; i++) {
      var v = choose(list);
      if (v !== last) return v;
    }
    return choose(list);
  }
  function fileOf(name) {
    return FILES[name] || '';
  }
  function mirrorForWalk() {
    return facing > 0;
  }
  function mirrorFor(name, opts) {
    if (opts && typeof opts.mirror === 'boolean') return opts.mirror;
    return facing > 0;
  }
  function applyMirror(video, mirror) {
    try { video.style.transform = 'translateX(-50%) scaleX(' + (mirror ? -1 : 1) + ')'; } catch (e) {}
  }

  function eventCandidates(kind, index) {
    var ev = (A.events || {})[kind];
    if (!ev || !ev.length) return [];
    var item = ev[Math.max(0, Math.min(ev.length - 1, Number(index) || 0))];
    return Array.isArray(item) ? item.slice() : (item ? [item] : ev.slice());
  }

  function pickEventName(kind, index) {
    var candidates = eventCandidates(kind, index);
    if (!candidates.length) return null;
    if (candidates.length === 1) return candidates[0];
    var key = kind + ':' + index;
    var last = lastEventPick[key] || '';
    var name = candidates[Math.floor(Math.random() * candidates.length)];
    for (var n = 0; n < 6 && name === last; n++) {
      name = candidates[Math.floor(Math.random() * candidates.length)];
    }
    lastEventPick[key] = name;
    return name;
  }

  function pickRandomEventName(kind) {
    var ev = (A.events || {})[kind];
    if (!ev || !ev.length) return null;
    var candidates = [];
    for (var i = 0; i < ev.length; i++) {
      var item = ev[i];
      if (Array.isArray(item)) candidates = candidates.concat(item);
      else if (item) candidates.push(item);
    }
    if (!candidates.length) return null;
    var last = lastEventPick[kind] || '';
    var name = candidates[Math.floor(Math.random() * candidates.length)];
    for (var n = 0; n < 6 && name === last; n++) {
      name = candidates[Math.floor(Math.random() * candidates.length)];
    }
    lastEventPick[kind] = name;
    return name;
  }

  function playName(name, opts) {
    opts = opts || {};
    if (!name) { scheduleNext(120); return; }
    var file = fileOf(name);
    var customUrl = CUSTOM[name] || '';
    if (!file && !customUrl) {
      log('missing animation: ' + name);
      scheduleNext(300);
      return;
    }
    if (opts.loop && currentName === name && front && !front.ended) return;
    actionBusy = !opts.loop;

    var g = ++generation;
    var next = back;
    var prev = front;
    var mirror = mirrorFor(name, opts);
    noMirrorNow = !!opts.noMirror;

    try {
      next.pause();
      next.removeAttribute('src');
      next.load();
    } catch (e) {}
    next.loop = !!opts.loop;
    applyMirror(next, mirror);
    var revealed = false;
    var showFrame = function () {
      if (revealed || g !== generation) return;
      revealed = true;
      try { prev.pause(); } catch (e) {}
      if (REDUCED) {
        next.style.transition = 'none';
        next.style.zIndex = '2';
        next.classList.add('show');
        prev.classList.remove('show');
        prev.style.zIndex = '0';
      } else {
        // 旧帧留在下层作为不透明底，新帧在上层淡入；等淡入结束再隐藏旧帧
        next.style.transition = '';
        next.style.zIndex = '2';
        prev.style.zIndex = '1';
        next.classList.add('show');
        var oldPrev = prev;
        setTimeout(function () {
          if (g !== generation) return;
          oldPrev.classList.remove('show');
          oldPrev.style.zIndex = '0';
        }, 160);
      }
      front = next;
      back = prev;
      currentName = name;
      started = true;
    };
    var waitFirstFrame = function () {
      if (g !== generation || revealed) return;
      // 等视频真正呈现第一帧再显示，避免 src 刚换时出现 Android 视频灰块
      if (next.requestVideoFrameCallback) {
        var fired = false;
        next.requestVideoFrameCallback(function () {
          fired = true;
          if (g === generation) showFrame();
        });
        setTimeout(function () {
          if (!fired && g === generation && !revealed) {
            log('first frame callback timeout: ' + file);
            if (next.readyState >= 2 && next.currentTime > 0) showFrame();
          }
        }, 700);
      } else {
        setTimeout(function () {
          if (g === generation && !revealed) {
            if (next.readyState >= 2) showFrame();
            else log('video not ready: ' + file);
          }
        }, 60);
      }
    };
    var startPlay = function () {
      if (g !== generation || revealed) return;
      var pr = null;
      try { pr = next.play(); } catch (e) { pr = null; }
      if (pr && pr.then) {
        pr.then(waitFirstFrame).catch(function () {
          log('play rejected: ' + file);
        });
      } else {
        waitFirstFrame();
      }
    };
    next.addEventListener('loadeddata', startPlay, { once: true });
    // 极端情况下 loadeddata 不回调：保留旧画面，不显示未就绪的视频
    setTimeout(function () {
      if (!revealed && g === generation && next.readyState >= 2) startPlay();
    }, 900);
    next.src = customUrl ? customUrl : ('webm/' + encodeURIComponent(file));
    try { next.currentTime = 0; } catch (e) {}
    try { next.load(); } catch (e) {}

    if (opts.onMeta) {
      var onMeta = function () {
        next.removeEventListener('loadedmetadata', onMeta);
        if (g !== generation) return;
        try { opts.onMeta(next.duration || 0); } catch (e) {}
      };
      next.addEventListener('loadedmetadata', onMeta);
    }
  }

  function scheduleNext(ms) {
    if (chainTimer) { clearTimeout(chainTimer); chainTimer = null; }
    chainTimer = setTimeout(function () {
      chainTimer = null;
      nextChain();
    }, ms || 90);
  }

  function pickKind() {
    if (!randomEnabled) return 'idle';
    var cats = A.categories || [];
    var total = (W.idle || 0) + (W.turn || 0) + (W.move || 0);
    for (var i = 0; i < cats.length; i++) total += (cats[i].weight || 0);
    if (total <= 0) return 'idle';
    var r = Math.random() * total;
    if ((W.idle || 0) > 0) { if (r < W.idle) return 'idle'; r -= W.idle; }
    if ((W.turn || 0) > 0) { if (r < W.turn) return 'turn'; r -= W.turn; }
    if ((W.move || 0) > 0) { if (r < W.move) return 'move'; r -= W.move; }
    return 'category';
  }

  function pickCategory() {
    var cats = A.categories || [];
    var total = 0;
    for (var i = 0; i < cats.length; i++) total += (cats[i].weight || 0);
    if (total <= 0) return null;
    var r = Math.random() * total;
    for (var j = 0; j < cats.length; j++) {
      r -= (cats[j].weight || 0);
      if (r < 0) return cats[j];
    }
    return cats[cats.length - 1] || null;
  }

  function nextChain() {
    if (!started) return;
    if (baifanLock || flightLock) return;
    if (stunned || dshLock) return;
    if (paused || dragging) return;
    if (mode !== 'chain') { mode = 'chain'; }
    var kind = pickKind();
    if (kind === 'idle') {
      var idle = choose(A.idle || []);
      if (idle) { mode = 'action'; playName(idle, {}); }
      else scheduleNext(1500);
      return;
    }
    if (kind === 'turn') {
      facing = -facing;
      var turn = choose(A.turn || []);
      if (turn) { mode = 'action'; playName(turn, { mirror: facing > 0 }); }
      else scheduleNext(600);
      return;
    }
    if (kind === 'move') {
      if (actionBusy) roamPending = true;
      else startWalk();
      return;
    }
    var cat = pickCategory();
    if (!cat) { scheduleNext(500); return; }
    var act = chooseDifferent(cat.actions || [], lastRandom);
    if (!act) { scheduleNext(400); return; }
    lastRandom = act;
    var noMirror = !!cat.noMirror;
    mode = 'action';
    playName(act, { mirror: noMirror ? false : facing > 0, noMirror: noMirror });
  }

  function tryMoveNamed(name) {
    var moves = A.moves || {};
    var actions = moves.actions || [];
    var pick = null;
    for (var i = 0; i < actions.length; i++) {
      if (actions[i] && actions[i].name === name) { pick = actions[i]; break; }
    }
    if (!pick) return false;
    lastMoveAt = Date.now();
    var def = moves['default'] || { minDist: 60, maxDist: 240, margin: 20, leadSec: 2, tailSec: 2 };
    var p = {};
    for (var k in def) p[k] = def[k];
    var src = pick.params || {};
    for (var k2 in src) p[k2] = src[k2];
    var minD = Number(p.minDist) || 60;
    var maxD = Number(p.maxDist) || Math.max(minD, 240);
    var dist = minD + Math.random() * Math.max(0, maxD - minD);
    var lead = Number(p.leadSec) || 2;
    var tail = Number(p.tailSec) || 2;
    // 这些动画本体朝左；窗口位移取反，镜像仍由当前朝向决定
    var dir = facing;
    playName(name, {
      mirror: mirrorForWalk(),
      onMeta: function (duration) {
        var dur = (isFinite(duration) && duration > 0) ? duration : 6;
        dur = Math.max(1.4, Math.min(12.0, dur));
        var b = bridge();
        try {
          if (b && b.onMove2) {
            b.onMove2(String(name), dir, 0, Math.round(dist), Math.round(dur * 1000),
              Math.round(lead * 1000), Math.round(tail * 1000));
          } else if (b && b.onMove) {
            b.onMove(String(name), dir, Math.round(dist), Math.round(dur * 1000),
              Math.round(lead * 1000), Math.round(tail * 1000));
          }
        } catch (e) { log('onMove2: ' + e); }
      }
    });
    return true;
  }

  function startWalk() {
    if (actionBusy || mode === 'event' || mode === 'hold' || paused || dragging) {
      roamPending = true;
      return;
    }
    roamPending = false;
    mode = 'move';
    actionBusy = false;
    lastMoveAt = Date.now();
    var moves = A.moves || {};
    var actions = moves.actions || [];
    if (!actions.length) { scheduleNext(400); return; }
    var pick = actions[Math.floor(Math.random() * actions.length)];
    var def = moves['default'] || { minDist: 60, maxDist: 240, margin: 20, leadSec: 2, tailSec: 2 };
    var p = {};
    var src = pick.params || {};
    for (var k in def) p[k] = def[k];
    for (var k2 in src) p[k2] = src[k2];
    var minD = Number(p.minDist) || 60;
    var maxD = Number(p.maxDist) || Math.max(minD, 240);
    var dist = minD + Math.random() * Math.max(0, maxD - minD);
    var lead = Number(p.leadSec) || 2;
    var tail = Number(p.tailSec) || 2;
    // 八方向漫游：东南西北 + 四个斜向；水平分量决定朝向
    var dirs = [[1,0],[-1,0],[0,1],[0,-1],[1,1],[1,-1],[-1,1],[-1,-1]];
    var pickDir = dirs[Math.floor(Math.random() * dirs.length)];
    var dirX = pickDir[0], dirY = pickDir[1];
    if (dirX !== 0) facing = dirX;
    var requested = pick.name;

    playName(requested, {
      mirror: mirrorForWalk(),
      loop: true,
      onMeta: function (duration) {
        var dur = (isFinite(duration) && duration > 0) ? duration : 4;
        dur = Math.max(1.4, Math.min(12.0, dur));
        var b = bridge();
        try {
          if (b && b.onMove2) {
            b.onMove2(String(requested), dirX, dirY, Math.round(dist), Math.round(dur * 1000),
              Math.round(lead * 1000), Math.round(tail * 1000));
          } else if (b && b.onMove) {
            b.onMove(String(requested), dirX, Math.round(dist), Math.round(dur * 1000),
              Math.round(lead * 1000), Math.round(tail * 1000));
          }
        } catch (e) { log('onMove2: ' + e); }
      }
    });
  }

  function onEnded(e) {
    if (e.target !== front) return;
    actionBusy = false;
    if (paused || dragging) return;
    if (eventLoop && eventLoop.candidates && eventLoop.candidates.length > 1) {
      var pool = eventLoop.candidates;
      var nextName = pool[0];
      for (var i = 0; i < 8 && nextName === eventLoop.last; i++) {
        nextName = pool[Math.floor(Math.random() * pool.length)];
      }
      eventLoop.last = nextName;
      mode = 'event';
      playName(nextName, { mirror: facing > 0, loop: false });
      return;
    }
    var b = bridge();
    try { if (b && b.onAnimationEnd) b.onAnimationEnd(currentName); } catch (err) {}
    if (poseWaitToken) {
      var token = poseWaitToken;
      poseWaitToken = 0;
      try { if (b && b.onPoseWaitEnded) b.onPoseWaitEnded(token); } catch (err) {}
    }
    if (baifanLock || flightLock) return;
    mode = 'chain';
    if (roamPending && !paused && !dragging) {
      roamPending = false;
      startWalk();
      return;
    }
    scheduleNext(80);
  }

  function resumeAfterPause() {
    if (baifanLock || paused || dragging || actionBusy) return;
    if (roamPending) {
      roamPending = false;
      startWalk();
      return;
    }
    if (mode !== 'chain') {
      mode = 'chain';
      scheduleNext(100);
    }
  }

  function onVideoError(video) {
    if (video !== front) return;
    log('video error ' + currentName);
    actionBusy = false;
    mode = 'chain';
    if (roamPending && !paused && !dragging) {
      roamPending = false;
      startWalk();
      return;
    }
    scheduleNext(200);
  }
  va.addEventListener('ended', onEnded);
  vb.addEventListener('ended', onEnded);
  va.addEventListener('error', function () { onVideoError(va); });
  vb.addEventListener('error', function () { onVideoError(vb); });

  // 漫游保底：随机动作关闭时不触发；开启时即使权重没抽中，也至少约一分钟走一次
  setInterval(function () {
    if (!started || paused || dragging || !randomEnabled || !ROAM_GUARANTEE) return;
    var now = Date.now();
    if (mode !== 'chain' || actionBusy) {
      if (now - lastMoveAt > 55000) roamPending = true;
      return;
    }
    if (now - lastMoveAt > 55000) startWalk();
  }, 5000);

  /* ---------------- 对 Java 暴露的接口 ---------------- */
  var API = {
    ready: function () {
      var b = bridge();
      try { if (b && b.onReady) b.onReady(); } catch (e) {}
    },
    setDshLock: function (on) {
      dshLock = !!on;
      if (!dshLock) {
        // 结束 DSH 的循环动作，交还随机动画链
        actionBusy = false;
        eventLoop = null;
        if (mode === 'event') {
          mode = 'chain';
          if (front) front.loop = false;
          scheduleNext(120);
        } else if (mode === 'chain') {
          scheduleNext(120);
        }
      }
    },
    playDshAction: function (name) {
      eventLoop = null;
      if (!name) return;
      dshLock = true;
      mode = 'event';
      noMirrorNow = false;
      playName(name, { mirror: facing > 0, loop: true });
    },
    setCustomAnimations: function (map) {
      try { CUSTOM = map ? JSON.parse(map) : {}; } catch (e) { CUSTOM = {}; }
    },
    setReducedMotion: function (on) { REDUCED = !!on; },
    setRoamGuarantee: function (on) { ROAM_GUARANTEE = !!on; },
    setFacingWalk: function (dir) {
      facing = Number(dir) < 0 ? -1 : 1;
      applyMirror(va, facing > 0);
      applyMirror(vb, facing > 0);
    },
    setFacing: function (dir) {
      facing = Number(dir) < 0 ? -1 : 1;
      // 动画切换中的两张视频都同步，避免新动画已加载但只镜像了旧帧
      applyMirror(va, facing > 0);
      applyMirror(vb, facing > 0);
    },
    endWalk: function () {
      mode = 'chain';
      if (front) front.loop = false;
      scheduleNext(80);
    },
    debugWalk: function () {
      startWalk();
    },
    setStun: function (ms, anim) {
      stunned = true;
      dshLock = true;
      actionBusy = true;
      mode = 'event';
      playName(anim || '碰撞回应-眩晕扶额', { mirror: facing > 0, loop: false });
      setTimeout(function () {
        stunned = false;
        dshLock = false;
        actionBusy = false;
        if (!flightLock && !baifanLock) {
          mode = 'chain';
          scheduleNext(100);
        }
      }, Math.max(300, Number(ms) || 1500));
    },
    playPose: function (name) {
      eventLoop = null;
      if (!name) return;
      mode = 'once';
      noMirrorNow = false;
      playName(name, { mirror: facing > 0 });
    },
    playPoseLoop: function (name) {
      eventLoop = null;
      if (!name) return;
      mode = 'loop';
      noMirrorNow = false;
      playName(name, { mirror: facing > 0, loop: true });
    },
    releaseDragToFlight: function () {
      dragging = false;
      flightLock = true;
      mode = 'once';
      actionBusy = false;
      var idle = choose(A.idle || []);
      if (idle) playName(idle, { mirror: facing > 0 });
    },
    setFlightLock: function (on) {
      flightLock = !!on;
      if (!flightLock) {
        mode = 'chain';
        scheduleNext(80);
      }
    },
    setBaifanLock: function (on) {
      baifanLock = !!on;
      if (!baifanLock) {
        mode = 'chain';
        scheduleNext(100);
      }
    },
    playPoseWait: function (name, token) {
      eventLoop = null;
      if (!name) return;
      poseWaitToken = Number(token) || 0;
      mode = 'once';
      noMirrorNow = false;
      playName(name, { mirror: facing > 0 });
    },
    playAction: function (name) {
      eventLoop = null;
      if (!name) return;
      if (tryMoveNamed(name)) return;
      mode = 'once';
      noMirrorNow = false;
      playName(name, { mirror: facing > 0 });
    },
    playEvent: function (kind, index) {
      if (dshLock && kind !== 'workStatus') return;
      eventLoop = null;
      var name = pickEventName(kind, index);
      if (!name) { mode = 'chain'; nextChain(); return; }
      mode = 'event';
      playName(name, { mirror: facing > 0 });
    },
    playEventLoop: function (kind, index, loop) {
      var candidates = eventCandidates(kind, index);
      var name = pickEventName(kind, index);
      if (!name) { mode = 'chain'; nextChain(); return; }
      mode = 'event';
      if (loop && candidates.length > 1) {
        eventLoop = { kind: kind, index: index, candidates: candidates, last: name };
        playName(name, { mirror: facing > 0, loop: false });
      } else {
        eventLoop = null;
        playName(name, { mirror: facing > 0, loop: !!loop });
      }
    },
    playRandomEvent: function (kind) {
      if (dshLock) return;
      eventLoop = null;
      var name = pickRandomEventName(kind);
      if (!name) return;
      mode = 'event';
      playName(name, { mirror: facing > 0 });
    },
    click: function () {
      if (dshLock) return;
      eventLoop = null;
      var c = choose(A.clicks || []);
      mode = 'once';
      if (c) playName(c, { mirror: facing > 0 });
    },
    beginDrag: function () {
      eventLoop = null;
      dragging = true;
      actionBusy = false;
      roamPending = false;
      mode = 'hold';
      var d = choose(A.drag || []);
      if (d) playName(d, { loop: true, force: true, mirror: facing > 0 });
    },
    endDrag: function () {
      dragging = false;
      mode = 'chain';
      var idle = choose(A.idle || []);
      if (idle) playName(idle, {});
      else scheduleNext(100);
    },
    setPaused: function (p) {
      paused = !!p;
      if (!paused) resumeAfterPause();
    },
    setCustomAnimations: function (map) {
      try { CUSTOM = map ? JSON.parse(map) : {}; } catch (e) { CUSTOM = {}; }
    },
    setReducedMotion: function (on) { REDUCED = !!on; },
    setRoamGuarantee: function (on) { ROAM_GUARANTEE = !!on; },
    setFacingWalk: function (dir) {
      facing = Number(dir) < 0 ? -1 : 1;
      applyMirror(va, facing > 0);
      applyMirror(vb, facing > 0);
    },
    setFacing: function (dir) {
      facing = Number(dir) < 0 ? -1 : 1;
      if (front) applyMirror(front, facing > 0 && !noMirrorNow);
    },
    resume: function () {
      paused = false;
      mode = 'chain';
      actionBusy = false;
      resumeAfterPause();
      scheduleNext(60);
    },
    setRandomActions: function (on) {
      randomEnabled = !!on;
      if (!randomEnabled) roamPending = false;
    },
    playIdle: function () {
      mode = 'chain';
      var idle = choose(A.idle || []);
      if (idle) playName(idle, {});
    },
    getState: function () {
      return JSON.stringify({
        current: currentName, mode: mode, facing: facing,
        paused: paused, dragging: dragging,
        duration: front ? (front.duration || 0) : 0,
        time: front ? (front.currentTime || 0) : 0
      });
    }
  };
  window.PetAPI = API;

  /* 启动：随机朝向 + 待机 */
  (function boot() {
    var idle = choose(A.idle || []);
    if (idle) {
      playName(idle, { mirror: facing > 0 });
    } else {
      log('no idle animation');
    }
    setTimeout(function () {
      var b = bridge();
      try { if (b && b.onReady) b.onReady(); } catch (e) {}
    }, 120);
  })();
})();
