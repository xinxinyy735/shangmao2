// cx-engine.js — 学习通任务引擎（章节刷课 / 章节测试 / 作业 / 考试 / AI 题库）
// 参考 E:\Desktop\参考.js（超星学习通九九助手 v3.0.9，用户提供）的算法：
//   - 章节任务点：knowledge/cards → mArg → attachments（video/document/workid/live/...）
//   - 视频心跳 enc = md5([clazzid][uid][jobid][objectid][playTime*1000][d_yHJ!$pdA~5][duration*1000][0_duration])
//   - 文档任务 /ananas/job/document?jobid&knowledgeid&courseid&clazzid&jtoken
//   - 章节测试：取题 → 题库/Omni 答题 → iframe 内 toadd()/submitAction() 或 noSubmit()
//   - 作业：TiMu 取题 → 题库 → 填选项/填空 → 不自动提交（提示自行检查提交）
//   - 考试：整卷/单题预览 → 题库 → 填答案；支持阅卷/单题模式
// 由原生宿主通过 addJavascriptInterface/script message 提供 CX.request 桥（带 Cookie 的 HTTP，App 内没有 CORS 问题）。
// 提供 window.CxEngine.start(options) / stop() / status()
(function () {
  'use strict';
  if (window.CxEngine) return;

  // ================= 工具 =================
  var enc = encodeURIComponent;
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function rnd(a, b) { return a + Math.random() * (b - a); }
  function randomString(z) {
    var t = 'abcdef1234567890' + (z ? 'ghijklmnopqrstuvwxyz' : ''), r = '';
    for (var i = 0; i < 32; i++) r += t[Math.floor(Math.random() * t.length)];
    return r;
  }
  // MD5 (参考脚本同实现)
  function md5(str) {
    function hex_md5(s) { return binl2hex(core_md5(str2binl(s), s.length * 8)); }
    function core_md5(x, len) {
      x[len >> 5] |= 0x80 << ((len) % 32);
      x[(((len + 64) >>> 9) << 4) + 14] = len;
      var a = 1732584193, b = -271733879, c = -1732584194, d = 271733878;
      for (var i = 0; i < x.length; i += 16) {
        var olda = a, oldb = b, oldc = c, oldd = d;
        a = md5_ff(a, b, c, d, x[i] || 0, 7, -680876936);
        d = md5_ff(d, a, b, c, x[i + 1] || 0, 12, -389564586);
        c = md5_ff(c, d, a, b, x[i + 2] || 0, 17, 606105819);
        b = md5_ff(b, c, d, a, x[i + 3] || 0, 22, -1044525330);
        a = md5_ff(a, b, c, d, x[i + 4] || 0, 7, -176418897);
        d = md5_ff(d, a, b, c, x[i + 5] || 0, 12, 1200080426);
        c = md5_ff(c, d, a, b, x[i + 6] || 0, 17, -1473231341);
        b = md5_ff(b, c, d, a, x[i + 7] || 0, 22, -45705983);
        a = md5_ff(a, b, c, d, x[i + 8] || 0, 7, 1770035416);
        d = md5_ff(d, a, b, c, x[i + 9] || 0, 12, -1958414417);
        c = md5_ff(c, d, a, b, x[i + 10] || 0, 17, -42063);
        b = md5_ff(b, c, d, a, x[i + 11] || 0, 22, -1990404162);
        a = md5_ff(a, b, c, d, x[i + 12] || 0, 7, 1804603682);
        d = md5_ff(d, a, b, c, x[i + 13] || 0, 12, -40341101);
        c = md5_ff(c, d, a, b, x[i + 14] || 0, 17, -1502002290);
        b = md5_ff(b, c, d, a, x[i + 15] || 0, 22, 1236535329);
        a = md5_gg(a, b, c, d, x[i + 1] || 0, 5, -165796510);
        d = md5_gg(d, a, b, c, x[i + 6] || 0, 9, -1069501632);
        c = md5_gg(c, d, a, b, x[i + 11] || 0, 14, 643717713);
        b = md5_gg(b, c, d, a, x[i] || 0, 20, -373897302);
        a = md5_gg(a, b, c, d, x[i + 5] || 0, 5, -701558691);
        d = md5_gg(d, a, b, c, x[i + 10] || 0, 9, 38016083);
        c = md5_gg(c, d, a, b, x[i + 15] || 0, 14, -660478335);
        b = md5_gg(b, c, d, a, x[i + 4] || 0, 20, -405537848);
        a = md5_gg(a, b, c, d, x[i + 9] || 0, 5, 568446438);
        d = md5_gg(d, a, b, c, x[i + 14] || 0, 9, -1019803690);
        c = md5_gg(c, d, a, b, x[i + 3] || 0, 14, -187363961);
        b = md5_gg(b, c, d, a, x[i + 8] || 0, 20, 1163531501);
        a = md5_gg(a, b, c, d, x[i + 13] || 0, 5, -1444681467);
        d = md5_gg(d, a, b, c, x[i + 2] || 0, 9, -51403784);
        c = md5_gg(c, d, a, b, x[i + 7] || 0, 14, 1735328473);
        b = md5_gg(b, c, d, a, x[i + 12] || 0, 20, -1926607734);
        a = md5_hh(a, b, c, d, x[i + 5] || 0, 4, -378558);
        d = md5_hh(d, a, b, c, x[i + 8] || 0, 11, -2022574463);
        c = md5_hh(c, d, a, b, x[i + 11] || 0, 16, 1839030562);
        b = md5_hh(b, c, d, a, x[i + 14] || 0, 23, -35309556);
        a = md5_hh(a, b, c, d, x[i + 1] || 0, 4, -1530992060);
        d = md5_hh(d, a, b, c, x[i + 4] || 0, 11, 1272893353);
        c = md5_hh(c, d, a, b, x[i + 7] || 0, 16, -155497632);
        b = md5_hh(b, c, d, a, x[i + 10] || 0, 23, -1094730640);
        a = md5_hh(a, b, c, d, x[i + 13] || 0, 4, 681279174);
        d = md5_hh(d, a, b, c, x[i] || 0, 11, -358537222);
        c = md5_hh(c, d, a, b, x[i + 3] || 0, 16, -722521979);
        b = md5_hh(b, c, d, a, x[i + 6] || 0, 23, 76029189);
        a = md5_hh(a, b, c, d, x[i + 9] || 0, 4, -640364487);
        d = md5_hh(d, a, b, c, x[i + 12] || 0, 11, -421815835);
        c = md5_hh(c, d, a, b, x[i + 15] || 0, 16, 530742520);
        b = md5_hh(b, c, d, a, x[i + 2] || 0, 23, -995338651);
        a = md5_ii(a, b, c, d, x[i] || 0, 6, -198630844);
        d = md5_ii(d, a, b, c, x[i + 7] || 0, 10, 1126891415);
        c = md5_ii(c, d, a, b, x[i + 14] || 0, 15, -1416354905);
        b = md5_ii(b, c, d, a, x[i + 5] || 0, 21, -57434055);
        a = md5_ii(a, b, c, d, x[i + 12] || 0, 6, 1700485571);
        d = md5_ii(d, a, b, c, x[i + 3] || 0, 10, -1894986606);
        c = md5_ii(c, d, a, b, x[i + 10] || 0, 15, -1051523);
        b = md5_ii(b, c, d, a, x[i + 1] || 0, 21, -2054922799);
        a = md5_ii(a, b, c, d, x[i + 8] || 0, 6, 1873313359);
        d = md5_ii(d, a, b, c, x[i + 15] || 0, 10, -30611744);
        c = md5_ii(c, d, a, b, x[i + 6] || 0, 15, -1560198380);
        b = md5_ii(b, c, d, a, x[i + 13] || 0, 21, 1309151649);
        a = md5_ii(a, b, c, d, x[i + 4] || 0, 6, -145523070);
        d = md5_ii(d, a, b, c, x[i + 11] || 0, 10, -1120210379);
        c = md5_ii(c, d, a, b, x[i + 2] || 0, 15, 718787259);
        b = md5_ii(b, c, d, a, x[i + 9] || 0, 21, -343485551);
        a = safe_add(a, olda); b = safe_add(b, oldb); c = safe_add(c, oldc); d = safe_add(d, oldd);
      }
      return [a, b, c, d];
    }
    function md5_cmn(q, a, b, x, s, t) { return safe_add(bit_rol(safe_add(safe_add(a, q), safe_add(x, t)), s), b); }
    function md5_ff(a, b, c, d, x, s, t) { return md5_cmn((b & c) | (~b & d), a, b, x, s, t); }
    function md5_gg(a, b, c, d, x, s, t) { return md5_cmn((b & d) | (c & ~d), a, b, x, s, t); }
    function md5_hh(a, b, c, d, x, s, t) { return md5_cmn(b ^ c ^ d, a, b, x, s, t); }
    function md5_ii(a, b, c, d, x, s, t) { return md5_cmn(c ^ (b | ~d), a, b, x, s, t); }
    function safe_add(x, y) { var lsw = (x & 0xFFFF) + (y & 0xFFFF); var msw = (x >> 16) + (y >> 16) + (lsw >> 16); return (msw << 16) | (lsw & 0xFFFF); }
    function bit_rol(num, cnt) { return (num << cnt) | (num >>> (32 - cnt)); }
    function str2binl(str) { var bin = []; for (var i = 0; i < str.length * 8; i += 8) bin[i >> 5] |= (str.charCodeAt(i / 8) & 255) << (i % 32); return bin; }
    function binl2hex(binarray) {
      var hex_tab = '0123456789abcdef', s = '';
      for (var i = 0; i < binarray.length * 4; i++) s += hex_tab.charAt((binarray[i >> 2] >> ((i % 4) * 8 + 4)) & 0xF) + hex_tab.charAt((binarray[i >> 2] >> ((i % 4) * 8)) & 0xF);
      return s;
    }
    return hex_md5(str);
  }

  // ================= 宿主桥 =================
  // Android 端通过 addJavascriptInterface 注入 window.CXNative（request/log/progress/done/left）；
  // iOS 端通过 WKScriptMessageHandler 在文档开始时注入 window.CX；这里把 Android 接口适配成同一个 CX。
  (function () {
    if (window.CX || !window.CXNative) return;
    window.CX = {
      request: function (json) { try { window.CXNative.request(json); } catch (e) { } },
      log: function (json) { try { window.CXNative.log(json); } catch (e) { } },
      progress: function (json) { try { window.CXNative.progress(json); } catch (e) { } },
      done: function (json) { try { window.CXNative.done(json); } catch (e) { } },
      left: function (n) { try { window.CXNative.left(String(n)); } catch (e) { } }
    };
  })();
  // Host bridge: window.CX.request({url, method, data, headers}) -> Promise({status, responseText})
  var DESKTOP_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';
  function http(opt) {
    var url = opt.url;
    if (url.charAt(0) === '/') url = location.origin + url;
    opt.headers = opt.headers || {};
    if (!opt.headers['User-Agent']) opt.headers['User-Agent'] = DESKTOP_UA;
    return new Promise(function (resolve) {
      if (window.CX && typeof window.CX.request === 'function') {
        try {
          window.CX.request(JSON.stringify({ url: url, method: opt.method || 'GET', data: opt.data || '', headers: opt.headers || {} }));
        } catch (e) { resolve({ status: 0, responseText: '' }); return; }
        _reqResolvers.push(resolve);
        return;
      }
      // 浏览器内调试：直接 fetch
      fetch(url, { method: opt.method || 'GET', headers: opt.headers || {}, body: opt.method === 'POST' ? (opt.data || null) : undefined, credentials: 'include' })
        .then(function (r) { return r.text().then(function (t) { resolve({ status: r.status, responseText: t }); }); })
        .catch(function () { resolve({ status: 0, responseText: '' }); });
    });
  }
  var _reqResolvers = [];
  window.CX_onResponse = function (status, text) {
    var r = _reqResolvers.shift();
    if (r) r({ status: status, responseText: text || '' });
  };

  function brequest(url, method, data, headers) {
    var u = url + (url.indexOf('?') >= 0 ? '&' : '?') + 'ran=' + Date.now();
    return http({ url: u, method: method || 'GET', data: data, headers: headers }).then(function (r) {
      try { return JSON.parse(r.responseText); } catch (e) { return false; }
    });
  }

  // ================= 状态 / 日志 =================
  var S = {
    running: false, phase: '', progress: 0, logs: [],
    options: { video: true, document: true, work: false, live: false, autoSubmit: true, vgqtlv: 85, beisu: 1, doAI: false, doRenmu: false, doNoMission: false, chuangguan: false, tkToken: '' },
    host: 'https://tk.wanjuantiku.com/', version: '309'
  };
  function log(msg, color) {
    var now = new Date();
    var t = [now.getHours(), now.getMinutes(), now.getSeconds()].map(function (x) { return ('0' + x).slice(-2); }).join(':');
    var entry = '[' + t + '] ' + msg;
    S.logs.push(entry);
    if (S.logs.length > 300) S.logs.shift();
    // UI 只显示进度与关键状态：过程日志静默（progress 事件另行发送）
    var important = (color === 'red' || color === 'green' || color === 'orange') && S.options && S.options.showLogs === true;
    try { if (window.CX && window.CX.log) window.CX.log(JSON.stringify({ msg: msg, color: color || 'black', silent: !important })); } catch (e) { }
  }
  function taskProgress(frac) { if (!S.taskSpan) return; var p = (S.taskBase || 0) + (S.taskSpan || 0) * Math.max(0, Math.min(1, frac)); setProgress(Math.round(p * 10) / 10); }
  function setProgress(p) { S.progress = p > 100 ? 100 : p; try { if (window.CX && window.CX.progress) window.CX.progress(JSON.stringify({ percent: S.progress, phase: S.phase })); } catch (e) { } }

  // ================= 题库/AI 查答案 =================
  function tkHostCheck() {
    var hosts = ['https://tk.wanjuantiku.com/', 'https://proxy.tk.wanjuantiku.com/', 'https://scriptcat.cn/'];
    return brequest(hosts[0] + 'api/status?version=' + S.version).then(function (r) {
      if (r && r.status === 'f') log('题库服务器暂停服务：' + (r.info || ''), 'orange');
      if (r && r.status === 'u' && r.url) { /* 有更新 */ }
      S.host = hosts[0];
      return hosts[0];
    });
  }
  function queryAnswer(tm, type, options, answernum, wid, cid, courseName) {
    var token = S.options.tkToken || '';
    if (!token) return Promise.resolve(false);
    var body = 'tm=' + enc(tm) + '&type=' + type + '&answernum=' + (answernum || '') + '&wid=' + (wid || '') +
      '&cid=' + (cid || '') + '&options=' + enc(JSON.stringify(options || [])) + '&ai=' + (S.options.doAI ? '1' : '0') +
      '&coursename=' + enc(courseName || '');
    return brequest(S.host + 'api/query?token=' + token + '&version=' + S.version, 'POST', body,
      { 'Content-Type': 'application/x-www-form-urlencoded' });
  }
  function tkRegister(tempToken) {
    return brequest(S.host + 'api/register', 'PUT', JSON.stringify({ token: tempToken, md5: md5(tempToken) }), { 'Content-Type': 'application/json' });
  }
  function ctk(token) {
    if (!token) return;
    brequest(S.host + 'api/checkLeft?token=' + token).then(function (success) {
      try {
        var left = success && success.data != null ? success.data : 0;
        if (left == -1) { tkRegister(token); left = 0; }
        if (window.CX && window.CX.left) window.CX.left(String(left));
        if (success && success.msg && success.msg.length > 4) log(success.msg, 'orange');
      } catch (e) { }
    });
  }
  function autoToken() {
    var t = S.options.tkToken || '';
    if (!/^[0-9a-z]{32}$/i.test(t)) { t = randomString(true); S.options.tkToken = t; tkRegister(t); }
    return t;
  }

  function panDuan(str) {
    var right = ['正确', '对', '是', 'T', '√', 'ri', 'true', 'A'];
    var wrong = ['错误', '错', '否', 'F', '×', 'wr', 'false', 'B'];
    var result = false;
    right.forEach(function (e) { if (str.indexOf(e) >= 0) result = 'r'; });
    wrong.forEach(function (e) { if (str.indexOf(e) >= 0) result = 'w'; });
    return result;
  }
  function decodeHtmlEntities(t) { var ta = document.createElement('textarea'); ta.innerHTML = t; return ta.value; }
  function clean(s) { return String(s || '').replace(/<[^>]*>/g, '').replace(/&nbsp;/g, ' ').replace(/\s+/g, ' ').trim(); }

  // ================= 任务点 / 章节 =================
  var C = {}; // 运行时上下文

  function readContext() {
    var q = {};
    location.search.replace(/^\?/, '').split('&').forEach(function (kv) {
      var p = kv.split('='); if (p[0]) q[p[0]] = decodeURIComponent(p[1] || '');
    });
    C.courseId = q.courseId || q.courseid || '';
    C.classId = q.clazzid || q.classid || q.classId || '';
    C.cpi = q.cpi || '';
    C.courseName = decodeURIComponent(q.coursename || document.title || '');
    var um = document.cookie.match(/(?:^|;\s*)(?:UID|_uid)=([^;]+)/);
    C.uid = q.uid || (um ? um[1] : '');
    C.fid = q.fid || '';
    var fm = document.cookie.match(/(?:^|;\s*)fid=([^;]+)/);
    if (!C.fid && fm) C.fid = fm[1];
    var remark = document.querySelector('.warn-txt, .continue-study');
    C.closed = !!(remark && /结课/.test(remark.textContent || ''));
  }

  // 从章节页 HTML 或当前 DOM 收集 mArg（任务点集合），同时记录 defaults（reportUrl/userid/fid）供心跳使用
  function rememberDefaults(json) {
    if (!json || !json.defaults) return;
    var d = json.defaults;
    if (d.reportUrl) C.reportUrl = d.reportUrl;
    if (d.userid && !C.uid) C.uid = String(d.userid);
    if (d.fid) C.fid = String(d.fid);
  }
  function collectTasksFromHTML(html) {
    if (!html) return [];
    // 参考脚本精确匹配：mArg<空白>=<空白><json>;<空白>}<空白>catch(e)
    var candidates = [];
    var re = /mArg[\s\x00-\x1F\x7F]*=[\s\x00-\x1F\x7F]*(.+);[\s\x00-\x1F\x7F]*}[\s\x00-\x1F\x7F]*catch\s*\(\s*e\s*\)/g;
    var m;
    while ((m = re.exec(html)) !== null) {
      var body = m[1].trim();
      // 去掉可能的前导 $mArg; 之类
      try { candidates.push(JSON.parse(body)); } catch (e) {
        var last = body.lastIndexOf('}');
        if (last > 0) { try { candidates.push(JSON.parse(body.substring(0, last + 1))); } catch (e2) { } }
      }
    }
    // 退而求其次：任何 JSON 里带 attachments 的
    var json = null;
    for (var i = 0; i < candidates.length; i++) {
      if (candidates[i] && candidates[i].attachments) { json = candidates[i]; break; }
    }
    if (!json && candidates.length) json = candidates[0];
    if (!json) return [];
    rememberDefaults(json);
    var list = json.attachments || [];
    var out = [];
    for (var k = 0; k < list.length; k++) {
      var a = list[k];
      if (!a) continue;
      var jobid = a.jobid || (a.property && (a.property._jobid || a.property.jobid)) || null;
      // 参考脚本：没有 job 的任务点不算（除非开 doNoMission）
      if (!a.job && !(S.options && S.options.doNoMission)) continue;
      if (!jobid) jobid = a.jobid = (a.type === 'workid' ? (a.property && a.property._jobid) : '') || jobid;
      if (!jobid && a.type !== 'workid') continue;
      out.push(a);
    }
    return out;
  }

  // 章节列表：从课程主页的目录 DOM 拿 chapterId（章节页本身展示目录）
  function chapterIdsFromDoc() {
    var ids = [], all = [];
    var nodes = document.querySelectorAll('[id^="cur"]');
    for (var i = 0; i < nodes.length; i++) {
      var id = nodes[i].id || '';
      if (!/^cur\d+$/.test(id)) continue;
      var html = nodes[i].innerHTML || '';
      all.push(id.replace('cur', ''));
      // 参考脚本：只挑未完成章节（节点里带 jobUnfinishCount，或闯关模式下不含“已完成”）
      if (html.indexOf('jobUnfinishCount') >= 0 || (S.options.chuangguan && html.indexOf('已完成') < 0)) {
        ids.push(id.replace('cur', ''));
      }
    }
    // 页面 DOM 里没有任何未完成标记（结构变化）时退回全部章节
    return ids.length ? ids : all;
  }

  async function handleTask(job) {
    var type = job.type, prop = job.property || job || {};
    if (job.job && job.job.onlyStudy) { /* 同 */ }
    if (!job.job) return;
    if (type === 'video' || (prop.module || '').indexOf('audio') >= 0) {
      if (!S.options.video) { log('跳过任务：' + (prop.name || type), 'red'); return; }
      await doVideo(job);
    } else if (type === 'document' || type === 'book' || type === 'hyperlink') {
      if (!S.options.document) { log('跳过任务：' + (prop.name || prop.title || type), 'red'); return; }
      await doDocument(job);
    } else if (type === 'workid') {
      if (!S.options.work) { log('跳过任务：' + (prop.title || prop.name || type), 'red'); return; }
      await doWorkInChapter(job);
    } else if (type === 'live' || type === 'chaoxingClass' || type === 'microCourse') {
      if (!S.options.live) { log('跳过任务：' + (prop.title || prop.name || type)); return; }
      await doLive(job);
    } else {
      log('暂不支持的任务类型：' + type);
    }
  }

  async function doVideo(job) {
    var prop = job.property || {}, jobid = job.jobid, objectid = prop.objectid;
    var fid = C.fid || '666';
    var status = await http({ url: '/ananas/status/' + objectid + '?k=' + fid + '&flag=normal', headers: { 'Referer': location.origin + '/ananas/modules/video/index.html?v=2025-0725-1842' } });
    var info;
    try { info = JSON.parse(status.responseText); } catch (e) { log('获取视频信息失败：' + prop.name, 'red'); return; }
    if (info.status !== 'success' || !info.duration) { log('视频异常/未就绪：' + prop.name, 'red'); return; }
    var duration = Number(info.duration), dtoken = info.dtoken || prop.dtoken || '';
    var beisu = Number(S.options.beisu) || 1;
    var uid = C.uid;
    log('开始刷视频：' + prop.name + '（' + Math.ceil(duration / 60) + ' 分钟）');
    var steps = [];
    for (var t = 0, isdrag = 3; ; t += Math.max(1, Math.round(60 * beisu))) {
      if (t >= duration) { t = duration; isdrag = 4; }
      steps.push({ t: t, isdrag: isdrag });
      if (isdrag === 4) break;
    }
    for (var i = 0; i < steps.length && S.running; i++) {
      var st = steps[i];
      var encStr = '[' + C.classId + '][' + uid + '][' + jobid + '][' + objectid + '][' + (st.t * 1000) + '][d_yHJ!$pdA~5][' + (duration * 1000) + '][0_' + duration + ']';
      var e = md5(encStr);
      var reportPrefix = C.reportUrl || '';
      // 参考脚本：sendUrl = reportUrl + url，url 以 '/' + dtoken 开头（reportUrl 来自 mArg.defaults.reportUrl，已含 cpi 前缀）
      var url = reportPrefix + '/' + dtoken + '?clazzId=' + C.classId + '&playingTime=' + st.t + '&duration=' + duration + '&clipTime=0_' + duration +
        '&objectId=' + objectid + '&otherInfo=' + (prop.otherInfo || job.otherInfo || '') + '&jobid=' + jobid + '&userid=' + uid +
        '&isdrag=' + st.isdrag + '&view=pc&enc=' + e + '&rt=' + (prop.rt || '0.9') + '&videoFaceCaptureEnc=' + (job.videoFaceCaptureEnc || '') +
        '&dtype=' + 'Video' + '&_t=' + Date.now() + '&attDuration=' + (job.attDuration || '0') + '&attDurationEnc=' + (job.attDurationEnc || '');
      var r = await http({ url: url, headers: { 'Referer': 'https://mooc1.chaoxing.com/ananas/modules/video/index.html?v=2025-0725-1842' } });
      if (!r || r.status !== 200) { log('上传视频进度失败，重试', 'red'); await sleep(3000); i--; continue; }
      var j = {}; try { j = JSON.parse(r.responseText); } catch (e2) { }
      taskProgress(st.t / duration);
      if (j.isPassed) { log('视频任务完成：' + prop.name, 'green'); break; }
      if (st.isdrag === 4) { log('视频已观看完毕但任务未完成：' + prop.name, 'red'); break; }
      log('视频已看 ' + Math.floor(st.t / 60) + ' 分钟，总计 ' + Math.ceil(duration / 60) + ' 分钟');
      await sleep(3000);
    }
  }

  async function doDocument(job) {
    var prop = job.property || {};
    log('开始文档任务：' + (prop.name || prop.title || ''));
    await sleep(2000);
    var r = await http({ url: '/ananas/job/document?jobid=' + job.jobid + '&knowledgeid=' + C.chapterId + '&courseid=' + C.courseId + '&clazzid=' + C.classId + '&jtoken=' + (job.jtoken || '') });
    try {
      var j = JSON.parse(r.responseText);
      if (j.status) { log('文档任务完成：' + (prop.name || ''), 'green'); return; }
    } catch (e) { }
    log('文档任务失败：' + (prop.name || ''), 'red');
  }

  async function doLive(job) {
    log('直播任务：' + ((job.property || {}).title || (job.property || {}).name || ''));
    try {
      var r = await http({ url: '/ananas/job/document?jobid=' + job.jobid + '&knowledgeid=' + C.chapterId + '&courseid=' + C.courseId + '&clazzid=' + C.classId + '&jtoken=' + (job.jtoken || '') });
      log('直播任务已提交', 'green');
    } catch (e) { log('直播任务失败', 'red'); }
  }

  // ================= 章节测试（workid） =================
  async function doWorkInChapter(job) {
    var prop = job.property || {};
    var wid = (job.jobid || '').replace('work-', '') || prop.workid || '';
    if (!wid) { log('章节测试缺 workid', 'red'); return; }
    log('开启章节测试：' + (prop.title || prop.name || ''));
    var url = '/mooc-ans/work/phone/work?workId=' + wid + '&courseId=' + C.courseId + '&clazzId=' + C.classId + '&knowledgeId=' + C.chapterId + '&jobId=' + job.jobid + '&enc=' + (job.enc || '');
    var r = await http({ url: url, headers: { 'User-Agent': 'Mozilla/5.0 (Linux; Android 11.0.1) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/52.0.2743.100 Mobile Safari/537.36 com.chaoxing.mobile/ChaoXingStudy' } });
    if (!r.responseText || r.responseText.indexOf('submitData()') < 0) { log('跳过已答测试'); return; }
    // 用 iframe 载入，在内部按脚本方式答题
    var iframe = document.createElement('iframe');
    iframe.style.cssText = 'width:100%;height:600px;border:0';
    var doc = r.responseText.replace(/alert\(/ig, 'console.log(').replace(/confirm\((.*?)\)/ig, 'true').replace('ua = "pc"', 'ua = "app"');
    iframe.srcdoc = doc;
    document.body.appendChild(iframe);
    await new Promise(function (res) { iframe.onload = res; });
    var w = iframe.contentWindow, d = iframe.contentDocument;
    if (!d) { log('测试页加载失败（跨域）', 'red'); return; }
    await answerFrame(w, d, C.courseId, wid, C.courseName);
    if (S.options.autoSubmit) { try { w.toadd(); w.submitAction(); log('正确率达标，自动提交', 'green'); } catch (e) { log('提交失败：' + e.message, 'red'); } }
    else { try { w.noSubmit(); log('已自动保存（未提交）'); } catch (e) { } }
    iframe.remove();
  }

  // 通用：在一份问卷文档内答题（章节测试/作业共用解析）
  async function answerFrame(w, d, cid, wid, courseName) {
    var qs = d.getElementsByClassName('Py-mian1');
    if (!qs.length) return;
    var correct = 0;
    for (var i = 0; i < qs.length && S.running; i++) {
      var qel = qs[i];
      var inputs = qel.querySelectorAll('input');
      var qid = '0', typeN = '666', qtitle = '';
      var te = qel.getElementsByClassName('Py-m1-title fs16')[0] || qel.querySelector('.fontLabel, .Zy_TItle');
      qtitle = te ? clean(te.innerHTML) : '';
      for (var z = 0; z < inputs.length; z++) {
        var id = inputs[z].id || '';
        if (/answertype\d+/.test(id)) { typeN = inputs[z].value; qid = id.replace('answertype', 'answer'); }
        else if (/answer(s)?\d+/.test(id)) qid = id.replace('answers', 'answer');
      }
      if (!['0', '1', '2', '3'].includes(typeN) || !qtitle) continue;
      var typeMap = { '0': '单选题', '1': '多选题', '2': '填空题', '3': '判断题' };
      var type = typeMap[typeN];
      var options = [], optionEls = [];
      if (type === '单选题' || type === '多选题') {
        var li = qel.querySelectorAll('.answerList li');
        for (var x = 0; x < li.length; x++) {
          var txt = clean(li[x].innerHTML).replace(/^[A-Z][\.、]?\s*/, '');
          var em = li[x].querySelector('em');
          options.push(txt);
          optionEls.push({ el: li[x], value: em ? em.getAttribute('id-param') : String.fromCharCode(65 + x) });
        }
      }
      var tk = await queryAnswer(qtitle, typeN, options, inputs.length, wid, cid, courseName);
      await sleep(rnd(1200, 2500));
      if (!tk || tk.code !== 1 || !tk.data) { log('无答案：' + qtitle.substring(0, 30), 'red'); continue; }
      var ans = String(tk.data).trim();
      if (type === '判断题') {
        var pd = panDuan(ans);
        var target = pd === 'w' ? '错' : '对';
        var lis = qel.getElementsByTagName('li');
        for (var k = 0; k < lis.length; k++) {
          if (clean(lis[k].innerHTML).indexOf(target) >= 0) { lis[k].setAttribute('class', 'clearfix cur'); var inp = qel.querySelector('#' + qid + ', input[name="' + qid + '"]'); if (inp) inp.value = target === '对' ? 'true' : 'false'; break; }
        }
      } else if (type === '填空题') {
        var ansList = ans.split('#!#');
        var fInputs = qel.querySelectorAll('input.answerInput');
        if (fInputs.length === ansList.length) { for (var f = 0; f < fInputs.length; f++) fInputs[f].value = ansList[f]; }
      } else {
        for (var m = 0; m < options.length; m++) {
          var o = options[m].replace(/\s+/g, '');
          var a = ans.replace(/\s+/g, '');
          if (o === a || o.indexOf(a) >= 0 || a.indexOf(o) >= 0) {
            optionEls[m].el.setAttribute('class', 'clearfix cur');
            var cur = qel.querySelector('#' + qid + ', input[name="' + qid + '"]');
            if (cur) {
              if (type === '单选题') cur.value = optionEls[m].value;
              else { var v = cur.value || ''; cur.value = (v + optionEls[m].value).split('').sort().join(''); }
            }
            if (type === '单选题' && o === a) break;
          }
        }
      }
      correct++;
      log(qtitle.substring(0, 24) + ' → ' + ans);
    }
    return correct;
  }

  // ================= 作业（doHomeWorkNew 页面） =================
  async function answerHomework(courseId, courseName) {
    var tmEs = document.getElementsByClassName('TiMu');
    var wid = (document.getElementById('workLibraryId') || {}).value || '';
    log('开始作答作业，共 ' + tmEs.length + ' 题');
    for (var i = 0; i < tmEs.length && S.running; i++) {
      var tmE = tmEs[i];
      var typeN = '9', inputs = tmE.getElementsByTagName('input');
      for (var j = 0; j < inputs.length; j++) {
        if ((inputs[j].name || '').indexOf('answertype') >= 0) { typeN = inputs[j].value; break; }
      }
      if (!['0', '1', '2', '3'].includes(typeN)) { log('不支持的题型'); continue; }
      var qEl = tmE.querySelector('.fontLabel') || tmE.querySelector('.Zy_TItle');
      var qtitle = qEl ? clean(qEl.innerHTML) : '';
      var liEls = tmE.getElementsByTagName('li'), optEls = [], options = [];
      for (var k = 0; k < liEls.length; k++) {
        var zz = liEls[k].getElementsByTagName('input');
        if (zz.length && (zz[0].getAttribute('type') === 'radio' || zz[0].getAttribute('type') === 'checkbox')) {
          if (zz[0].checked) zz[0].checked = false;
          optEls.push(liEls[k]);
          options.push(clean(liEls[k].innerHTML).replace(/^[A-Z][\.、]?\s*/, ''));
        }
      }
      if (JSON.stringify(options) === '["",""]') options = ['对', '错'];
      var ansNum = (typeN === '2') ? tmE.querySelectorAll('iframe').length : 0;
      var tk = await queryAnswer(qtitle, typeN, options, ansNum, wid, courseId, courseName);
      await sleep(rnd(1500, 2500));
      if (!tk || tk.code !== 1 || !tk.data) { log('未找到答案：' + qtitle.substring(0, 24), 'red'); continue; }
      var ans = String(tk.data).trim();
      if (typeN === '0' || typeN === '1') {
        for (var o = 0; o < optEls.length; o++) {
          var ov = options[o].replace(/\s+/g, '');
          var av = ans.replace(/\s+/g, '');
          if (ov === av || ov.indexOf(av) >= 0 || av.indexOf(ov) >= 0) {
            optEls[o].getElementsByTagName('input')[0].click();
            if (typeN === '0' && ov === av) break;
          }
        }
      } else if (typeN === '3') {
        var pd = panDuan(ans);
        if (pd === 'r') optEls[0].getElementsByTagName('input')[0].click();
        else if (pd === 'w') optEls[1].getElementsByTagName('input')[0].click();
      } else {
        var parts = ans.split('#!#');
        for (var p = 0; p < parts.length; p++) {
          var ed = window.UE && window.UE.getEditor && window.UE.getEditor('answerEditor' + (tmE.getAttribute('data') || '') + (p + 1));
          if (ed) { ed.setContent(parts[p] || ''); if (window.syncAnswer) window.syncAnswer(tmE.getAttribute('data'), '2'); }
        }
      }
      log(qtitle.substring(0, 24) + ' → ' + ans);
    }
    log('作业作答完成，请检查后自行提交（不交别忘了点保存）', 'green');
  }

  // ================= 考试 =================
  async function answerExam(previewOnly) {
    // 单题页面（exam/test）或整卷预览（preview）
    var box = document.querySelector('.noSplitBx');
    if (!box) { log('获取题目失败'); return; }
    var typeE = box.querySelector('h2.type_tit');
    if (!typeE) { log('获取题目类型失败'); return; }
    var t = -1, html = typeE.innerHTML;
    if (html.includes('单选题')) t = 0; else if (html.includes('多选题')) t = 1; else if (html.includes('填空题')) t = 2; else if (html.includes('判断题')) t = 3;
    if (t === -1) return;
    var nameE = document.querySelector('div.marking_left_280>div.padlr24>h2.h2_subject');
    var examName = nameE ? nameE.innerText : '';
    var tmFuck = box.querySelector('h3.mark_name.colorDeep');
    if (!tmFuck) return;
    var m = clean(tmFuck.innerHTML).match(/^\s*\d+\.\s*\(.{2,10}题,\s*\d+\.\d+\s*分\)\s*(.+)\s*$/);
    var tm = m ? m[1] : clean(tmFuck.innerHTML);
    var options = [], optionEls = [];
    if (t < 2) {
      var obs = box.querySelector('div.stem_answer');
      if (!obs) return;
      var cs = Array.prototype.slice.call(obs.children, 0);
      for (var i = 0; i < cs.length; i++) {
        var mm = clean(cs[i].innerHTML).match(/^\s*[A-Z]\s*(.+)\s*$/);
        if (mm) { options.push(mm[1]); optionEls.push(cs[i]); }
      }
    } else if (t === 3) {
      var jds = box.querySelectorAll('div.judgeoption');
      if (jds.length !== 2) return;
      optionEls = [jds[0], jds[1]];
      options = ['对', '错'];
    }
    var tk = await queryAnswer(tm, t, options, t === 2 ? box.querySelectorAll('.Answer').length : 0, '', '', examName);
    if (!tk || tk.code !== 1 || !tk.data) { log('未找到答案：' + tm.substring(0, 30), 'red'); return; }
    var ans = String(tk.data).trim();
    if (t < 2) {
      for (var j = 0; j < options.length; j++) {
        var ov = options[j].replace(/\s+/g, ''), av = ans.replace(/\s+/g, '');
        if (ov === av || ov.indexOf(av) >= 0 || av.indexOf(ov) >= 0) { try { optionEls[j].click(); } catch (e) { } if (t === 0 && ov === av) break; }
      }
    } else if (t === 3) {
      var pd = panDuan(ans);
      try { (pd === 'r' ? optionEls[0] : optionEls[1]).click(); } catch (e) { }
    } else {
      var ansBox = Array.prototype.slice.call(box.querySelectorAll('.Answer'), 0);
      var parts = ans.split('#!#');
      for (var k = 0; k < ansBox.length && k < parts.length; k++) {
        var ed = ansBox[k].querySelector('textarea, input[type=text], [contenteditable]');
        if (ed) { ed.value = parts[k]; ed.textContent = parts[k]; }
      }
    }
    log('作答：' + tm.substring(0, 24) + ' → ' + ans);
  }


  // ================= 考试整卷预览（ans/mooc2/exam/preview）作答 =================
  // 参考脚本的思路：每道题在 .TiMu 根元素里，题干 .mark_name / .fontLabel，选项 li[data] 或 .stem_answer 子项；
  // 题型通过 .type_tit 或 input[name^=answertype] 的值判断：单选题0 多选题1 填空题2 判断题3
  async function answerExamPreview() {
    var qs = document.getElementsByClassName('TiMu');
    if (!qs.length) qs = document.querySelectorAll('.questionBox .noSplitBx');
    if (!qs.length) { log('未找到试卷题目'); return; }
    log('整卷预览：共 ' + qs.length + ' 题');
    for (var i = 0; i < qs.length && S.running; i++) {
      var qel = qs[i];
      var typeE = qel.querySelector('.type_tit') || qel.querySelector('h2.type_tit');
      var typeHtml = typeE ? typeE.innerHTML : '';
      var qtitleE = qel.querySelector('.mark_name.colorDeep') || qel.querySelector('h3.mark_name') || qel.querySelector('.Zy_TItle') || qel.querySelector('.fontLabel');
      var tm = qtitleE ? clean(qtitleE.innerHTML).replace(/^\s*\d+\.\s*\(.{2,10}题,\s*\d+\.\d+\s*分\)\s*/, '') : '';
      var t = -1;
      if (/单选题/.test(typeHtml)) t = 0; else if (/多选题/.test(typeHtml)) t = 1; else if (/填空题/.test(typeHtml)) t = 2; else if (/判断题/.test(typeHtml)) t = 3;
      if (t === -1) {
        var tt = qel.querySelector('input[name^="answertype"], input[id^="answertype"]');
        if (tt) { if (tt.value === '0' || tt.value === '1' || tt.value === '2' || tt.value === '3') t = Number(tt.value); }
      }
      if (t === -1 || !tm) continue;
      var options = [], optionEls = [];
      var stems = [];
      if (t < 2) {
        var obs = qel.querySelector('div.stem_answer');
        if (obs) { stems = Array.prototype.slice.call(obs.children, 0); }
        if (!stems.length) {
          // 另一套样式：<ul><li data="...">A.xxx</li></ul>
          stems = Array.prototype.slice.call(qel.querySelectorAll('ul > li[data]'));
        }
        for (var j = 0; j < stems.length; j++) {
          var optTxt = clean(stems[j].innerHTML).replace(/^\s*[A-Z]\s*[\.、]?\s*/, '');
          if (optTxt) { options.push(optTxt); optionEls.push(stems[j]); }
        }
      } else if (t === 3) {
        var jds = qel.querySelectorAll('div.judgeoption');
        if (jds.length !== 2) {
          var lis = qel.querySelectorAll('li');
          for (var q2 = 0; q2 < lis.length && jds.length < 2; q2++) { if (clean(lis[q2].innerHTML) && /对|错|正确|错误/.test(clean(lis[q2].innerHTML))) jds = (jds && jds.length ? jds : [lis[q2]]); }
        }
        optionEls = Array.prototype.slice.call(jds, 0, 2);
        options = ['对', '错'];
      }
      var answerNum = t === 2 ? qel.querySelectorAll('.Answer, .emptyAnswer, textarea, input[type=text]').length : 0;
      var tk = await queryAnswer(tm, t, options, answerNum, '', '', '');
      await sleep(rnd(800, 1600));
      if (!tk || tk.code !== 1 || !tk.data) { log('无答案：' + tm.substring(0, 26), 'red'); continue; }
      var ans = String(tk.data).trim();
      if (t < 2) {
        for (var k = 0; k < options.length; k++) {
          var ov = options[k].replace(/\s+/g, ''), av = ans.replace(/\s+/g, '');
          if (ov === av || ov.indexOf(av) >= 0 || av.indexOf(ov) >= 0) {
            try { optionEls[k].click(); } catch (e) { }
            var checkbox = optionEls[k].querySelector('input');
            if (checkbox) { try { if (!checkbox.checked) checkbox.click(); } catch (e) { } }
            if (t === 0 && ov === av) break;
          }
        }
      } else if (t === 3) {
        var pd = panDuan(ans);
        var idx = pd === 'r' ? 0 : 1;
        try { optionEls[idx].click(); } catch (e) { }
        var cb = optionEls[idx] && optionEls[idx].querySelector('input');
        if (cb) { try { if (!cb.checked) cb.click(); } catch (e) { } }
      } else {
        var boxes = qel.querySelectorAll('.Answer, .emptyAnswer');
        var parts = ans.split('#!#');
        for (var z = 0; z < boxes.length && z < parts.length; z++) {
          var ta = boxes[z].querySelector('textarea, input[type=text]');
          if (ta) ta.value = parts[z];
          var ce = boxes[z].querySelector('[contenteditable]');
          if (ce) ce.textContent = parts[z];
        }
      }
      log(tm.substring(0, 24) + ' → ' + ans);
      setProgress(Math.round(((i + 1) / qs.length) * 100));
    }
  }

  // ================= 入口 =================
  function isDesktopUA() {
    try { return !/Mobi|Android|iPhone|iPad|iPod|Windows Phone/i.test(navigator.userAgent || ''); } catch (e) { return true; }
  }
  function detectPage() {
    var l = location.href;
    if (l.includes('work/doHomeWorkNew?')) return 'homework';
    if (l.includes('ans/mooc2/exam/preview') || l.includes('exam-ans/exam/test') || l.includes('reVersionTestStartNew')) return 'exam';
    if (l.includes('studentstudy') || l.includes('studentcourse') || l.includes('mycourse/stu')) return 'chapters';
    return 'other';
  }

  async function runChapters() {
    C.chapterId = new URL(location.href).searchParams.get('chapterId') || '';
    var ids = chapterIdsFromDoc();
    // 参考脚本在章节页从 DOM 的 #cur<id> 判断任务点未完成的章节；没有目录时从 /mycourse/studentstudycourselist 拉
    if (!ids.length) {
      var listUrl = '/mycourse/studentstudycourselist?courseId=' + C.courseId + '&clazzid=' + C.classId + '&mooc2=1';
      var lr = await http({ url: listUrl });
      var m = (lr.responseText || '').match(/id="cur(\d+)"/g) || [];
      ids = m.map(function (s) { return s.replace(/[^0-9]/g, ''); });
    }
    if (C.chapterId) { ids = [C.chapterId].concat(ids.filter(function (x) { return x !== C.chapterId; })); }
    if (!ids.length) { log('未找到章节列表', 'red'); return; }
    log('共有 ' + ids.length + ' 个章节');
    // 先统计所有章节的任务点总数（用于按任务点算总进度），并判断哪些章节还没完成
    S.totalTasks = 0; S.doneTasks = 0;
    var chapterJobs = {};
    var pending = [];
    for (var q = 0; q < ids.length && S.running; q++) {
      var cid = ids[q];
      var cj = [], qp = 0;
      while (qp < 6) {
        var apiHost0 = 'https://mooc1.chaoxing.com';
        var c0 = await http({ url: apiHost0 + '/knowledge/cards?clazzid=' + C.classId + '&courseid=' + C.courseId + '&knowledgeid=' + cid + '&num=' + qp + '&ut=s&cpi=' + C.cpi + '&v=20160407-1',
          headers: { 'Referer': apiHost0 + '/mycourse/studentstudy?chapterId=' + cid + '&courseId=' + C.courseId + '&clazzid=' + C.classId + '&cpi=' + C.cpi + '&enc=' + randomString() + '&mooc2=1&openc=' + randomString() } });
        if (!c0 || !c0.responseText) break;
        var pj0 = collectTasksFromHTML(c0.responseText);
        if (qp > 0 && !pj0.length) break;
        cj = cj.concat(pj0);
        qp++;
      }
      chapterJobs[cid] = cj;
      var open = 0;
      for (var z = 0; z < cj.length; z++) {
        var fin = cj[z].job && (cj[z].job.finish === true || cj[z].job.finish === 1 || cj[z].job.finish === '1');
        if (!fin) open++;
      }
      S.totalTasks += cj.length;
      if (open > 0) pending.push(cid);
      setProgress(Math.round(((q + 1) / ids.length) * 100));
    }
    if (!S.totalTasks) { setProgress(100); log('没有可刷的任务点，可能已经全部完成', 'green'); return; }
    log('共 ' + S.totalTasks + ' 个任务点，待刷章节 ' + pending.length + ' 个');
    if (pending.length) ids = pending;
    for (var i = 0; i < ids.length && S.running; i++) {
      C.chapterId = ids[i];
      if (S.options.chuangguan) { await http({ url: '/mooc-ans/mycourse/studentstudyAjax?courseId=' + C.courseId + '&clazzid=' + C.classId + '&chapterId=' + C.chapterId }); }
      // 参考脚本会先进入章节页（拿到 cpi/uid/fid/reportUrl 等 defaults）；我们同样先请求一次章节页 HTML
      try {
        var chapterPage = await http({ url: 'https://mooc1.chaoxing.com/mycourse/studentstudy?chapterId=' + C.chapterId + '&courseId=' + C.courseId + '&clazzid=' + C.classId + '&cpi=' + C.cpi + '&enc=' + randomString() + '&mooc2=1&openc=' + randomString() });
        if (chapterPage && chapterPage.responseText) {
          var pj = collectTasksFromHTML(chapterPage.responseText);
          if (pj.length) C.prefetched = C.prefetched || {};
          // 页面里的 mArg 直接带 reportUrl/defaults，记住
          if (C.reportUrl) { }
        }
      } catch (e) { }
      var jobs = [], page = 0;
      if (chapterJobs && chapterJobs[C.chapterId]) { jobs = chapterJobs[C.chapterId]; page = 99; }
      while (page < 5) {
        var apiHost = 'https://mooc1.chaoxing.com';
        var card = await http({ url: apiHost + '/knowledge/cards?clazzid=' + C.classId + '&courseid=' + C.courseId + '&knowledgeid=' + C.chapterId + '&num=' + page + '&ut=s&cpi=' + C.cpi + '&v=20160407-1',
          headers: { 'Referer': apiHost + '/mycourse/studentstudy?chapterId=' + C.chapterId + '&courseId=' + C.courseId + '&clazzid=' + C.classId + '&cpi=' + C.cpi + '&enc=' + randomString() + '&mooc2=1&openc=' + randomString() } });
        if (!card || !card.responseText) break;
        window.__lastCard = card.responseText;
        var pageJobs = collectTasksFromHTML(card.responseText);
        if (page > 0 && !pageJobs.length) break; // 后面页无任务点即结束
        jobs = jobs.concat(pageJobs);
        page++;
        if (page > 30) break;
      }
      if (!jobs.length) {
        continue;
      }
      log('章节 ' + C.chapterId + ' 有 ' + jobs.length + ' 个任务点');
      for (var k = 0; k < jobs.length && S.running; k++) {
        S.taskSpan = S.totalTasks ? (100 / S.totalTasks) : 0;
        S.taskBase = (S.doneTasks || 0) * S.taskSpan;
        setProgress(Math.round(S.taskBase * 10) / 10);
        await handleTask(jobs[k]);
        S.doneTasks = (S.doneTasks || 0) + 1;
        S.taskBase = S.doneTasks * S.taskSpan;
        setProgress(Math.round(S.taskBase * 10) / 10);
        await sleep(rnd(1000, 2500));
      }
    }
    log('所有任务已完成', 'green');
  }

  async function runHomework() {
    readContext();
    var idx = location.search.indexOf('courseId');
    if (idx >= 0) C.courseId = location.search.substring(idx).split('&')[0].split('=')[1];
    var cn = '/mooc-ans/work/getAllWork?classId=' + C.classId + '&courseId=' + C.courseId;
    await answerHomework(C.courseId, C.courseName);
  }

  async function runExam() {
    if (location.href.includes('ans/mooc2/exam/preview')) { await answerExamPreview(); return; }
    await answerExam();
  }

  window.CxEngine = {
    start: function (opts) {
      S.options = Object.assign(S.options, opts || {});
      S.running = true;
      // 用户已选的模式优先：chapters/homework/exam；否则按当前页面自动判断
      var forced = opts && opts.mode ? String(opts.mode) : '';
      if (forced === 'chapters' || forced === 'homework' || forced === 'exam') { S.phase = forced; }
      else { S.phase = detectPage(); }
      S.logs = []; S.progress = 0;
      // 学习通用「手机浏览器」不计数甚至清空进度：非桌面 UA 时拒绝开始并提示（桌面 UA 由原生 WebView 设置）
      if (!isDesktopUA()) {
        log('检测到手机浏览器 UA，学习通手机网页端不会计入学习进度，请用桌面 iPad/电脑版模式', 'red');
        S.running = false; S.phase = 'blocked';
        try { if (window.CX && window.CX.done) window.CX.done(JSON.stringify({ logs: S.logs.slice(-50), blocked: true })); } catch (e) { }
        return false;
      }
      log('任务已启动（' + S.phase + '）', 'green');
      readContext();
      if (S.phase === 'chapters' && !C.courseId) {
        // 页面可能是课程首页：从 URL 再兜底取 courseId/classId
        var q = {}; location.search.replace(/^\?/, '').split('&').forEach(function (kv) { var p = kv.split('='); if (p[0]) q[p[0]] = decodeURIComponent(p[1] || ''); });
        C.courseId = C.courseId || q.courseId || q.courseid || '';
        C.classId = C.classId || q.clazzid || q.classid || q.classId || '';
        C.cpi = C.cpi || q.cpi || '';
      }
      (async function () {
        try {
          if (S.phase === 'chapters') await runChapters();
          else if (S.phase === 'homework') await runHomework();
          else if (S.phase === 'exam') await runExam();
          else log('当前页面不支持自动任务：' + location.href);
        } catch (e) { log('运行异常：' + (e && e.message ? e.message : e), 'red'); }
        finally { S.running = false; log('任务结束', 'green'); try { if (window.CX && window.CX.done) window.CX.done(JSON.stringify({ logs: S.logs.slice(-50) })); } catch (e2) { } }
      })();
      return true;
    },
    stop: function () { S.running = false; log('已停止'); return true; },
    status: function () { return JSON.stringify({ running: S.running, phase: S.phase, progress: S.progress, logs: S.logs.slice(-50) }); }
  };
})();
