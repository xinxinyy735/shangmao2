/*
 * tap.js —— 门户大厅里的「入口定位 + 点击反馈」
 *
 * 门户（Vue SPA）的卡片只认真实输入：JS 里 el.click() 打出来的 click 是 isTrusted=false，
 * 有的卡片干脆绑在 pointerdown / mousedown 上，合成事件根本进不去处理函数。
 * 所以这里只负责三件事，不替用户点：
 *   1. find(wants)   找到「我的课表 / 宿舍卫生 / 校园报修」这类入口，回报它在屏幕上的 CSS 坐标；
 *   2. probe / fb    量一次点击落在哪（原生侧据此把坐标换算成设备像素），并回报真实触摸落点；
 *   3. shim          接管 window.open（门户用它打开带 webvpn token 的地址），记下地址并在当前页打开。
 *
 * 只读页面文本，不改页面内容，不外发任何东西。
 * 注意：Android 6 自带的 WebView 是 Chromium 44，这里必须是 ES5（不用箭头函数 / let / 模板串）。
 */
(function () {
  if (window.__TGU_TAP) return;

  /** 这些卡片跟课表无关，名字里带同音词时别误点 */
  var SKIP = /校园卡|图书借阅|天气|待办任务|查看更多/;
  var MAXD = 4;

  function J(o) { try { return JSON.stringify(o); } catch (e) { return '{}'; } }
  function T(el) {
    try {
      return String(el.innerText || el.textContent || '')
        .replace(/\u00a0/g, ' ')
        .replace(/\s+/g, ' ')
        .trim();
    } catch (e) { return ''; }
  }
  function C(el) {
    try {
      var c = el.className;
      if (typeof c === 'string') return c;
      return (c && c.baseVal) ? String(c.baseVal) : '';
    } catch (e) { return ''; }
  }
  function W(doc) { try { return doc.defaultView || window; } catch (e) { return window; } }
  function topWin() { try { return window.top || window; } catch (e) { return window; } }

  function clickable(el, doc) {
    var s = null;
    try { s = W(doc).getComputedStyle(el); } catch (e) {}
    if (s && s.cursor === 'pointer') return true;
    var tag = String(el.tagName || '').toLowerCase();
    if (tag === 'a' || tag === 'button') return true;
    if (el.hasAttribute && (el.hasAttribute('onclick') || el.hasAttribute('role'))) return true;
    return /cursor-pointer|is-click|clickable/i.test(C(el));
  }

  function sized(el) {
    try { var r = el.getBoundingClientRect(); return r.width >= 4 && r.height >= 4; } catch (e) { return false; }
  }

  function shown(el, doc) {
    if (!el || !sized(el)) return false;
    var s = null;
    try { s = W(doc).getComputedStyle(el); } catch (e) { return true; }
    if (!s) return true;
    if (s.display === 'none' || s.visibility === 'hidden') return false;
    if (parseFloat(s.opacity) === 0) return false;
    return true;
  }

  function frames(doc) {
    var out = [];
    try {
      var fs = doc.querySelectorAll('iframe,frame');
      for (var i = 0; i < fs.length; i++) out.push(fs[i]);
    } catch (e) {}
    return out;
  }

  /**
   * 容器的 innerText 也包含卡片名（"我的课表 宿舍卫生"），只认最里面那层：
   * 如果某个后代也带这个词，说明当前这个是容器，跳过。
   */
  function innermost(el, want, doc) {
    var ds = null;
    try { ds = el.querySelectorAll('div,span,p,a,li,td,strong,b,button,label'); }
    catch (e) { return true; }
    for (var i = 0; i < ds.length && i < 400; i++) {
      var t = T(ds[i]);
      if (!t || t.length > 20) continue;
      if (t.indexOf(want) < 0) continue;
      if (!shown(ds[i], doc)) continue;
      return false;
    }
    return true;
  }

  /** 在 doc（连同同源 iframe）里找「短文本里带 want」的元素；优先返回可点的那个 */
  function search(doc, want, depth, ox, oy) {
    if (!doc || depth > MAXD) return null;
    var els = null;
    try {
      els = doc.querySelectorAll('div,span,p,a,li,td,strong,b,button,label');
    } catch (e) { return null; }
    var first = null;
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      var t = T(el);
      if (!t || t.length > 20) continue;
      if (t.indexOf(want) < 0) continue;
      if (SKIP.test(t)) continue;
      if (!shown(el, doc)) continue;
      if (!innermost(el, want, doc)) continue;
      var m = { el: el, label: t.slice(0, 14), doc: doc, ox: ox, oy: oy };
      // 标题栏里的同名文字（<b>办事大厅</b> 这种）点了没反应，优先选按钮/链接/cursor:pointer
      if (clickable(el, doc) || (el.parentElement && clickable(el.parentElement, doc))) return m;
      if (!first) first = m;
    }
    if (first) return first;
    var fs = frames(doc);
    for (var k = 0; k < fs.length; k++) {
      var fr = fs[k];
      var r = null, cd = null;
      try { r = fr.getBoundingClientRect(); } catch (e) { continue; }
      try { cd = fr.contentDocument; } catch (e) { cd = null; }
      if (!cd) continue;                       // 跨域 iframe：读不到，交给原生侧重试
      var mm = search(cd, want, depth + 1, ox + r.left, oy + r.top);
      if (mm) return mm;
    }
    return null;
  }

  /** 类名里是否有「卡片」这个词（按分词比，card 容器用的 cards 不算） */
  function cardish(cls) {
    var parts = String(cls || '').split(/\s+/);
    for (var i = 0; i < parts.length; i++) {
      var p = parts[i].toLowerCase();
      if (!p || p.length > 40) continue;
      if (/^(card|item|service|app|tile|entry|box|cells?)([-_]|__|$)/.test(p)) return true;
      if (/[-_](card|wrapper|item|service|tile|entry)$/.test(p)) return true;
    }
    return false;
  }

  /** 从文字往上找那个真正绑了点击的卡片（只往上爬几层，且不吞掉整屏） */
  function wrapper(el, doc) {
    var w = el;
    var vw = W(doc).innerWidth || 1, vh = W(doc).innerHeight || 1;
    for (var i = 0; i < 3; i++) {
      var p = w.parentElement;
      if (!p || p === doc.body || p === doc.documentElement) break;
      var looks = cardish(C(p)) || clickable(p, doc);
      if (!looks) break;
      var r = p.getBoundingClientRect();
      if (r.width > 0.75 * vw) break;
      if (r.width * r.height > 0.5 * vw * vh) break;
      w = p;
    }
    return w;
  }

  function ptOf(e) {
    if (!e) return null;
    if (typeof e.clientX === 'number') return { x: e.clientX, y: e.clientY };
    var t = (e.touches && e.touches[0]) || (e.changedTouches && e.changedTouches[0]);
    if (t && typeof t.clientX === 'number') return { x: t.clientX, y: t.clientY };
    return null;
  }

  function find(wants) {
    if (!wants || !wants.length) return J({ ok: 0, why: 'nowant' });
    var m = null;
    for (var k = 0; k < wants.length && !m; k++) m = search(document, wants[k], 0, 0, 0);
    if (!m) return J({ ok: 0, why: 'notfound' });

    var el = m.el, doc = m.doc, w = wrapper(el, doc);
    try { el.scrollIntoView({ block: 'center', inline: 'center' }); }
    catch (e) { try { el.scrollIntoView(true); } catch (e2) {} }

    var r = el.getBoundingClientRect();
    var cx = r.left + r.width / 2, cy = r.top + r.height / 2;
    var x = cx + m.ox, y = cy + m.oy;
    var vw = window.innerWidth || 360, vh = window.innerHeight || 640;
    if (x < 1 || y < 1 || x > vw - 1 || y > vh - 1) {
      return J({ ok: 0, why: 'offscreen', x: x, y: y, vw: vw, vh: vh });
    }

    // 落点是文字中心；如果那里被别的东西盖住，说明卡片还没渲染好或被遮罩挡住
    var hit = null;
    try { hit = doc.elementFromPoint(cx, cy); } catch (e) {}
    var hitOk = false;
    try {
      hitOk = !!hit && (hit === el || hit === w || el.contains(hit) || w.contains(hit) || hit.contains(el));
    } catch (e) {}
    var hb = 0;
    if (!hitOk && hit) hb = /mask|loading|overlay|dialog|modal|layer|cover|toast/i.test(C(hit)) ? 2 : 1;

    return J({
      ok: 1, label: m.label, x: x, y: y, vw: vw, vh: vh, hb: hb,
      tag: String(el.tagName || ''), cls: C(w).slice(0, 60), hit: hit ? C(hit).slice(0, 40) : ''
    });
  }

  /* ---------- 量一次落点：在页面上盖一层透明罩子，罩住这次点击 ---------- */

  var pEl = null, pData = null;

  function probeEndRaw() {
    if (pEl && pEl.parentNode) { try { pEl.parentNode.removeChild(pEl); } catch (e) {} }
    pEl = null;
  }

  function probeBegin(x, y) {
    probeEndRaw();
    pData = { hit: 0 };
    var o = document.createElement('div');
    o.id = '__tgu_probe';
    o.style.cssText = 'position:fixed;left:0;top:0;width:100%;height:100%;' +
      'z-index:2147483647;background:rgba(0,0,0,0.001);';
    var got = function (e) {
      var p = ptOf(e);
      if (!p) return;
      pData = { hit: 1, x: p.x, y: p.y, kind: String(e.type || ''), tr: e.isTrusted === false ? 0 : 1 };
      try { e.preventDefault(); } catch (e1) {}
      try { e.stopPropagation(); } catch (e2) {}
    };
    var types = ['pointerdown', 'touchstart', 'mousedown', 'click'];
    for (var i = 0; i < types.length; i++) {
      try { o.addEventListener(types[i], got, true); } catch (e) {}
    }
    try { (document.body || document.documentElement).appendChild(o); } catch (e) {}
    pEl = o;
    return 'ok';
  }

  function probeRead() { return J(pData || { hit: 0 }); }

  function probeEnd() { probeEndRaw(); return 'ok'; }

  /* ---------- 真实点击的落点反馈：给每层文档挂捕获监听 ---------- */

  function armDoc(doc, ox, oy) {
    try {
      if (doc.__tguArmed) { doc.__tguOff = { x: ox, y: oy }; return; }
      doc.__tguArmed = 1;
      doc.__tguOff = { x: ox, y: oy };
    } catch (e) { return; }
    var handler = function (e) {
      var p = ptOf(e);
      if (!p) return;
      var off = { x: 0, y: 0 };
      try { off = doc.__tguOff || off; } catch (e0) {}
      var tgt = e.target || null;
      try {
        doc.__fb = {
          hit: 1,
          x: p.x + off.x, y: p.y + off.y,
          kind: String(e.type || ''),
          tr: e.isTrusted === false ? 0 : 1,
          tag: tgt && tgt.tagName ? String(tgt.tagName) : '',
          txt: tgt ? T(tgt).slice(0, 20) : '',
          ts: new Date().getTime()
        };
      } catch (e1) {}
    };
    var types = ['pointerdown', 'touchstart', 'mousedown', 'mouseup', 'click'];
    for (var i = 0; i < types.length; i++) {
      try { doc.addEventListener(types[i], handler, true); } catch (e) {}
    }
  }

  function walkDocs(doc, depth, ox, oy, fn) {
    if (!doc || depth > MAXD) return;
    fn(doc, ox, oy);
    var fs = frames(doc);
    for (var i = 0; i < fs.length; i++) {
      var r = null, cd = null;
      try { r = fs[i].getBoundingClientRect(); } catch (e) { continue; }
      try { cd = fs[i].contentDocument; } catch (e) { cd = null; }
      if (cd) walkDocs(cd, depth + 1, ox + r.left, oy + r.top, fn);
    }
  }

  function fbArm() {
    walkDocs(document, 0, 0, 0, function (doc, ox, oy) { armDoc(doc, ox, oy); });
    return 'ok';
  }

  function fbClear() {
    walkDocs(document, 0, 0, 0, function (doc) {
      try { doc.__fb = null; } catch (e) {}
    });
    return 'ok';
  }

  function fbPick() {
    var best = null;
    walkDocs(document, 0, 0, 0, function (doc) {
      var f = null;
      try { f = doc.__fb; } catch (e) {}
      if (f && (!best || f.ts > best.ts)) best = f;
    });
    return best;
  }

  function fbRead() { return J(fbPick() || { hit: 0 }); }

  /* ---------- 兜底：合成 click（有的页面认，有的不认，只当最后一招） ---------- */

  function click(wants) {
    if (!wants || !wants.length) return '';
    var m = null;
    for (var k = 0; k < wants.length && !m; k++) m = search(document, wants[k], 0, 0, 0);
    if (!m) return '';
    var w = wrapper(m.el, m.doc);
    try { (w || m.el).click(); } catch (e) {}
    return m.label;
  }

  /* ---------- window.open：只记录，不破坏门户的弹窗流程 ---------- */

  function opList() {
    try {
      var t = topWin();
      return t.__OP || [];
    } catch (e) { return []; }
  }

  /** 只有真地址才记、才跳；about:blank / javascript: 这类是门户开窗口的中间态，不能拿它顶掉当前页 */
  function usable(u) {
    var s = String(u == null ? '' : u).trim();
    if (!s) return '';
    if (/^(about|javascript|blob|data|file):/i.test(s)) return '';
    return s;
  }

  function record(u) {
    try {
      var t = topWin();
      if (!t.__OP) t.__OP = [];
      t.__OP.push(String(u));
      if (t.__OP.length > 40) t.__OP.shift();
    } catch (e) {}
  }

  function go(u) {
    var s = usable(u);
    if (!s) return;
    try { window.location.href = s; } catch (e) {}
  }

  /**
   * 门户的点击处理是「先开新窗口，再让新窗口跳到 webvpn 改写后的地址」，
   * 而且它要在**原页面继续跑**的情况下才去拿 webvpn 的 cookie。
   * 所以这里绝不能把 window.open 改成当前页跳转——只能记录，然后原样调用。
   * 只有真弹不出来（被浏览器拦了、返回 null）时，才退回到当前页跳过去。
   */
  function hookWin(w) {
    if (!w) return;
    try {
      if (w.open && w.open.__tguHook) return;
      var orig = w.open;
      if (typeof orig !== 'function') return;
      var wrapped = function (u) {
        var s = usable(u);
        var win = null;
        try { win = orig.apply(w, arguments); } catch (e) { win = null; }
        if (s) {
          if (win) {
            record(s);
          } else {
            record(s);
            go(s);           // 弹窗被拦：退回当前页打开，至少别卡住
          }
        }
        return win;
      };
      wrapped.__tguHook = 1;
      w.open = wrapped;
    } catch (e) {}
  }

  function shim() {
    hookWin(window);
    walkDocs(document, 0, 0, 0, function (doc) {
      var w = null;
      try { w = doc.defaultView; } catch (e) {}
      if (w) hookWin(w);
    });
    return 'ok';
  }

  function state() {
    return J({
      o: opList().length,
      u: String(window.location.href || ''),
      f: fbPick() || { hit: 0 }
    });
  }

  window.__TGU_TAP = {
    find: find,
    probeBegin: probeBegin,
    probeRead: probeRead,
    probeEnd: probeEnd,
    fbArm: fbArm,
    fbClear: fbClear,
    fbRead: fbRead,
    click: click,
    shim: shim,
    opLen: function () { return J(opList().length); },
    opList: function () { return J(opList()); },
    state: state
  };
})();
