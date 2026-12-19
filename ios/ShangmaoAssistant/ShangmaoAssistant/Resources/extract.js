/*
 * 在登录后的页面里执行：一次性尝试解析「课表」和「宿舍卫生」。
 * 只读 DOM 文本 + 本页自己发出的接口响应（window.__TGU_CAP），
 * 不读任何 input、不读密码框、不额外发请求。
 * 返回 JSON 字符串（WebView.evaluateJavascript 会再包一层引号）。
 */
(function () {
  var R = {
    ok: false,
    url: location.href,
    title: document.title,
    courses: [],
    dorm: [],
    homework: [],
    scores: [],
    user: { name: '' },
    raw: '',
    caps: []
  };

  try { R.raw = collectText(); } catch (e) { R.raw = ''; }
  try { R.caps = collectCaps(); } catch (e) { R.caps = []; }

  var tables = [];
  try { tables = collectTables(); } catch (e) { tables = []; }

  var grids = [];
  try { grids = collectGrids(); } catch (e) { grids = []; }

  try { R.courses = parseCourses(tables); } catch (e) { R.courses = []; R.err = String((e && e.stack) || e); }
  try { R.unscheduled = parseUnscheduled(tables); } catch (e) { R.unscheduled = []; }
  try { R.dorm = parseDorm(tables, grids); } catch (e) { R.dorm = []; }
  try { R.homework = parseHomework(tables); } catch (e) { R.homework = []; }
  try { R.scores = parseScores(tables); } catch (e) { R.scores = []; }
  try { R.user = parseUser(); } catch (e) { R.user = { name: '' }; }

  R.ok = true;
  return JSON.stringify(R);

  /* ehall 这类大厅会把每个服务放在 iframe 里，所以要往同源 iframe 里钻（跨域的直接跳过） */
  function eachDoc(fn) {
    function walk(doc, depth) {
      if (!doc || depth > 3) return;
      try { fn(doc); } catch (e) {}
      var fr = [];
      try { fr = doc.querySelectorAll('iframe, frame'); } catch (e) {}
      for (var i = 0; i < fr.length; i++) {
        try { walk(fr[i].contentDocument, depth + 1); } catch (e) {}
      }
    }
    walk(document, 0);
  }

  function collectTables() {
    var out = [];
    eachDoc(function (doc) {
      var ts = doc.querySelectorAll('table');
      for (var i = 0; i < ts.length; i++) out.push(ts[i]);
    });
    return out;
  }

  /**
   * 宿舍卫生那页压根没有 <table>：金智 xsfw 用的是 jqxGrid，行是 tr[role=row]、
   * 格子是 td[role=gridcell]、表头是 div[role=columnheader] 里的 span[title]。
   * 这里把它读成「表头 + 行」的朴素结构，后面的列映射就能和普通表格共用。
   */
  function collectGrids() {
    var out = [];
    eachDoc(function (doc) {
      var heads = doc.querySelectorAll('[role=columnheader]');
      var rows = doc.querySelectorAll('tr[role=row],div[role=row]');
      if (!heads.length || !rows.length) return;
      var head = [];
      for (var i = 0; i < heads.length; i++) {
        var sp = heads[i].querySelector('span[title]');
        head.push((sp ? (sp.getAttribute('title') || text(sp)) : text(heads[i])).trim());
      }
      var body = [];
      for (var r = 0; r < rows.length; r++) {
        var cs = rows[r].querySelectorAll('[role=gridcell]');
        if (!cs.length) continue;
        var arr = [];
        for (var c = 0; c < cs.length; c++) {
          var s2 = cs[c].querySelector('span[title]');
          arr.push((s2 ? (s2.getAttribute('title') || '') : text(cs[c])).trim());
        }
        body.push(arr);
      }
      if (body.length && head.length) out.push({ head: head, rows: body });
    });
    return out;
  }

  function collectText() {
    var parts = [];
    eachDoc(function (doc) {
      try { parts.push(text(doc.body)); } catch (e) {}
    });
    return parts.join('\n').slice(0, 6000);
  }

  function collectCaps() {
    var out = [];
    function walk(win, depth) {
      if (!win || depth > 3) return;
      try { if (win.__TGU_CAP) out = out.concat(win.__TGU_CAP); } catch (e) {}
      try {
        for (var i = 0; i < win.frames.length; i++) walk(win.frames[i], depth + 1);
      } catch (e) {}
    }
    walk(window, 0);
    return out.slice(-12);
  }

  /* ---------------- 工具 ---------------- */
  function text(el) {
    return ((el && (el.innerText || el.textContent)) || '').replace(/\u00a0/g, ' ').trim();
  }
  function lines(s) {
    return String(s || '').split(/\n+/)
      .map(function (x) { return x.replace(/[ \t]+/g, ' ').trim(); })
      .filter(Boolean);
  }
  function num(s) {
    var m = String(s || '').match(/\d{1,3}(\.\d+)?/);
    return m ? +m[0] : null;
  }
  function findCol(head, re) {
    for (var i = 0; i < head.length; i++) if (re.test(head[i])) return i;
    return -1;
  }

  /* 注意：这个 IIFE 在 return 之后才执行下面的 var 赋值，所以这里不能用外层的 var 数组 */
  function dayOf(s) {
    var m = String(s || '').match(/(?:星期|周|礼拜)\s*([一二三四五六日天])/);
    if (!m) return 0;
    var c = m[1] === '天' ? '日' : m[1];
    return ['一', '二', '三', '四', '五', '六', '日'].indexOf(c) + 1;
  }

  /* 展开 rowspan / colspan */
  function expand(rows) {
    var grid = [];
    for (var r = 0; r < rows.length; r++) {
      grid[r] = grid[r] || [];
      var cells = rows[r].cells, ci = 0, c = 0;
      while (ci < cells.length) {
        while (grid[r][c]) c++;
        var cell = cells[ci++];
        var rs = Math.max(1, cell.rowSpan || 1);
        var cs = Math.max(1, cell.colSpan || 1);
        for (var y = 0; y < rs; y++) {
          grid[r + y] = grid[r + y] || [];
          for (var x = 0; x < cs; x++) grid[r + y][c + x] = cell;
        }
        c += cs;
      }
    }
    return grid;
  }

  /* 正方常把完整信息藏在 title 属性里（例如 地点：崇川楼302），一起读 */
  function cellText(cell) {
    var parts = [];
    // 关键：用「含隐藏节点」的深文本，innerText 会跳过 display:none 的弹层（教室就在里面）
    try { parts.push(deepText(cell)); } catch (e) { parts.push(text(cell)); }
    var pushTitle = function (v) {
      if (v) parts.push(String(v).replace(/[ \t\u00a0]+/g, '\n'));
    };
    try {
      if (cell.getAttribute) pushTitle(cell.getAttribute('title'));
      var nodes = cell.querySelectorAll ? cell.querySelectorAll('[title]') : [];
      for (var i = 0; i < nodes.length; i++) pushTitle(nodes[i].getAttribute('title'));
      var alt = cell.querySelectorAll ? cell.querySelectorAll('img[alt]') : [];
      for (var j = 0; j < alt.length; j++) pushTitle(alt[j].getAttribute('alt'));
    } catch (e) {}
    return parts.join('\n');
  }

  /** 把 td 拆成若干课程块：正方的 .kbcontent / .item-box / .box 都是独立的一门课 */
  function cellBlocks(cell) {
    var cands = [];
    try {
      var nodes = cell.querySelectorAll('[class*="kbcontent"],[class*="item-box"],.box');
      for (var i = 0; i < nodes.length; i++) {
        var n = nodes[i];
        var hasBlockChild = false;
        for (var j = 0; j < nodes.length; j++) {
          if (j !== i && n !== nodes[j] && n.contains(nodes[j])) { hasBlockChild = true; break; }
        }
        if (!hasBlockChild) cands.push(n);
      }
    } catch (e) {}

    // 只保留真的像“一门课”的块（有周次/小节标记），否则退回整格
    var real = [];
    for (var k = 0; k < cands.length; k++) {
      var t = '';
      try { t = deepText(cands[k]); } catch (e2) { t = ''; }
      if (/[（(]\s*周\s*[)）]|小节|第\s*\d+\s*周|\d+\s*[-~]\s*\d+\s*节/.test(t)) real.push(cands[k]);
    }
    if (real.length) return real.slice(0, 8);
    return [cell];
  }

  /** 取文本但保留块级换行，且包含 display:none 的内容 */
  function deepText(el) {
    var out = [];
    var BLOCK = /^(P|DIV|TR|TD|LI|UL|H[1-6]|TABLE|SECTION|ARTICLE|FONT|SPAN)$/;
    (function walk(n) {
      if (!n) return;
      if (n.nodeType === 3) { out.push(n.nodeValue); return; }
      if (n.nodeType !== 1) return;
      var tag = String(n.tagName || '').toUpperCase();
      if (tag === 'BR') { out.push('\n'); return; }
      if (tag === 'SCRIPT' || tag === 'STYLE') return;
      var block = BLOCK.test(tag);
      if (block) out.push('\n');
      for (var i = 0; i < n.childNodes.length; i++) walk(n.childNodes[i]);
      if (block) out.push('\n');
    })(el);
    return out.join('').replace(/[ \t]+/g, ' ').replace(/\n{2,}/g, '\n').trim();
  }

  /* ---------------- 课表 ---------------- */
  function parseCourses(tables) {
    // 正方 xskb_list（学期理论课表）结构特殊：每个格子里是若干 div.kbcontent，
    // 字段藏在 <font title="教师|周次(节次)|教室"> 里，先按它解析
    // 课表还有「纯文本表格」版（没有 div.kbcontent，整格就是
    // "造型基础 胡菊海 6-9,11-17(周)[02-03-04-05节] 润德楼307"），单独解析
    try {
      var simple = parseSimpleTable(tables);
      R.simpleN = simple ? simple.length : -1;
      if (simple && simple.length) return simple;
    } catch (e) { R.simpleErr = String((e && e.stack) || e); }
    var zf = [];
    try { zf = parseZhengfang(); } catch (e) { zf = []; }
    if (zf.length) return zf;

    var best = null;
    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 3) return;
      var maxCols = 0;
      rows.forEach(function (r) { if (r.cells.length > maxCols) maxCols = r.cells.length; });
      if (maxCols < 5) return;
      var head = '';
      for (var i = 0; i < Math.min(3, rows.length); i++) head += text(rows[i]) + ' ';
      var score = maxCols + (/(星期|周|礼拜)[一二三四五六日天]/.test(head) ? 6 : 0) + rows.length / 6;
      if (!best || score > best.score) best = { rows: rows, score: score };
    });
    if (!best) return [];

    var grid = expand(best.rows);
    var dayCol = {}, headerRow = -1;
    for (var r = 0; r < Math.min(4, grid.length) && headerRow < 0; r++) {
      var tmp = {}, found = 0;
      for (var c = 0; c < grid[r].length; c++) {
        var d = dayOf(text(grid[r][c]));
        if (d) { tmp[c] = d; found++; }
      }
      if (found >= 3) { dayCol = tmp; headerRow = r; }
    }
    if (headerRow < 0) return [];

    var periodCol = -1;
    for (var c2 = 0; c2 < grid[headerRow].length; c2++) {
      if (/节/.test(text(grid[headerRow][c2]))) { periodCol = c2; break; }
    }
    if (periodCol < 0) periodCol = 0;

    var rowPeriod = {}, lastStart = 0, lastEnd = 0;
    for (var r2 = headerRow + 1; r2 < grid.length; r2++) {
      var t2 = text(grid[r2][periodCol]);
      var m = t2.match(/(\d{1,2})\s*[-~,，]\s*(\d{1,2})/) || t2.match(/^(\d{1,2})\s*$/);
      if (m) { lastStart = +m[1]; lastEnd = +(m[2] || m[1]); }
      rowPeriod[r2] = [lastStart, lastEnd];
    }

    var seen = [], out = [];
    var names = courseNames(tables);
    for (var r3 = headerRow + 1; r3 < grid.length; r3++) {
      for (var c3 = 0; c3 < grid[r3].length; c3++) {
        var d3 = dayCol[c3];
        if (!d3) continue;
        var cell = grid[r3][c3];
        if (!cell || seen.indexOf(cell) >= 0) continue;
        seen.push(cell);
        var p = rowPeriod[r3] || [0, 0];
        // 一个 td 里可能有「可见摘要 + 隐藏详情」多个块，逐块解析，避免字段串行
        var blocks = cellBlocks(cell);
        for (var bi = 0; bi < blocks.length; bi++) {
          splitBlocks(cellText(blocks[bi])).forEach(function (ls) {
            var co = parseBlock(ls, d3, p[0], p[1], names);
            if (co) out.push(co);
          });
        }
      }
    }

    // 同一格会被“摘要块 + 详情块”重复解析：按 课名+星期+节次 合并，优先保留带教室的
    var uniq = {}, out2 = [];
    out.forEach(function (c) {
      var k = [c.name, c.day, c.start, c.end].join('|');
      var prev = uniq[k];
      if (!prev) { uniq[k] = c; out2.push(c); return; }
      if ((!prev.room && c.room) || (c.room && c.room.length > prev.room.length)) {
        prev.room = c.room;
        prev.teacher = prev.teacher || c.teacher;
        if (!prev.ranges.length && c.ranges.length) { prev.ranges = c.ranges; prev.weeks = c.weeks; }
      }
    });
    return out2;
  }

  /**
   * 「无课表课程」：表格标题写着「无课表课程」，列是 序号|上课班级|课程编号|课程名称|授课教师|…
   * 这些课在网格里没有位置（军训、网课、实践），不读就会显得"课表少了课"。
   */
  function parseUnscheduled(tables) {
    var out = [];
    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 3) return;
      // 标题行（含「无课表课程」）或者表头里同时有 课程名称 + 授课教师
      var title = (rows[0] ? text(rows[0]) : '');
      var headRow = -1, head = [];
      for (var hr = 0; hr < Math.min(3, rows.length); hr++) {
        var probe = [].slice.call(rows[hr].cells).map(function (c) { return text(c); });
        var j = probe.join('|');
        if (/课程名称/.test(j) && /(授课教师|教师|任课教师)/.test(j)) { headRow = hr; head = probe; break; }
      }
      if (headRow < 0) return;
      if (!/无课表|未排课/.test(title) && !/无课表|未排课/.test(head.join('|'))) {
        // 有的版本把标题放在表格外面的 th 里，这里再放宽一点：只要是这张表的列结构就认
        if (t.id !== 'dataTables') return;
      }
      var iName = findCol(head, /课程名称/);
      var iTeacher = findCol(head, /(授课教师|任课教师|教师)/);
      var iCode = findCol(head, /课程编号|课程号/);
      var iCls = findCol(head, /(上课班级|班级)/);
      if (iName < 0) return;

      rows.slice(headRow + 1).forEach(function (r) {
        var cells = [].slice.call(r.cells).map(function (c) { return text(c); });
        var name = cells[iName] || '';
        if (!name || name.length > 30) return;
        if (/^(序号|合计)$/.test(name)) return;
        out.push({
          name: name,
          teacher: iTeacher >= 0 ? (cells[iTeacher] || '') : '',
          code: iCode >= 0 ? (cells[iCode] || '') : '',
          cls: iCls >= 0 ? (cells[iCls] || '') : ''
        });
      });
    });
    // 去重
    var seen = {}, uniq = [];
    out.forEach(function (u) {
      var k = u.name + '|' + u.teacher;
      if (seen[k]) return;
      seen[k] = 1;
      uniq.push(u);
    });
    return uniq;
  }

  /**
   * 正方 xskb_list（学期理论课表）：
   *   表头是 星期一..星期日，行首是节次（"1-2"），每个 td 里若干个 div.kbcontent；
   *   字段是带 title 的 <font>：教师 / 周次(节次) / 教室，课名是第一个没 title 的 font。
   *   隐藏的空 div、以及摘要用的 kbcontent1 都不读（kbcontent1 不是 .kbcontent 的匹配）。
   */
  /** 纯文本表格：每格一行「课名 教师 周次(节次) 教室」 */
  /** 纯文本表格：每格是「课名 教师：X 学分：N 02~03~04~05小节 教室 第N周(全部)」这样的串 */
  /** 解析一格里的单门课；支持两种排版：
   *   A) 造型基础 胡菊海 6-9,11-17(周)[02-03-04-05节] 润德楼307
   *   B) 应用文写作 教师：张弘弢 学分：2 04~05节 润德楼207 第13周(全部)
   */
  function parseSimpleChunk(piece, day) {
    var t = String(piece || '').replace(/\s+/g, ' ').trim();
    if (!t || t.length < 5) return null;
    if (/^(备注|军训)/.test(t)) return null;
    var jr = jieciRange(t);
    var wr = weekRanges(t);
    if (!jr || !wr.length) return null;

    var teacher = (t.match(/教师[：:]\s*([^\s学]{1,10})/) || [])[1] || '';
    // 单元格 innerText 可能一个空格都没有，必须按「教师：/学分：/节次」切，不能按空格
    var name = (t.split(/教师[：:]|学分[：:]|第\d+周|\d{1,2}(?:[~\-－—]\d{1,2})+\s*[小节]/)[0] || '').trim();
    name = name.replace(/[\d,，\-]+\(周\).*$/, '').replace(/[\[【(（].*$/, '').trim();
    // 段首残留「星期四 群号:链接:」这类噪声（上一门课的尾巴）
    name = name.replace(/^.*(?:群号[:：]?\s*链接[:：]|链接[:：])/, '');
    name = name.replace(/^.*(?:星期[一二三四五六日天])/, '');
    name = name.replace(/^(?:群号|链接)[:：]?/, '').trim();
    if (!name) return null;
    if (!teacher) {
      var second = t.split(' ')[1] || '';
      if (/^[\u4e00-\u9fa5]{2,4}$/.test(second)) teacher = second;
    }
    if (name.length > 30) name = name.slice(0, 30);

    var room = '';
    var rm = t.match(/([^\s]*(?:楼|馆|室|场|厅)[^\s]*)/);
    if (rm) {
      room = rm[1].replace(/第\d+周.*$/, '').trim();
      // 「润德楼（3号楼）-润德楼207」只留最后一段
      if (room.indexOf('-') > 0) room = room.split('-').pop().trim();
      room = room.replace(/^[（(][^）)]*[）)]\s*/, '');
    }

    return {
      name: name, day: day, start: jr[0], end: jr[1],
      teacher: teacher, room: room,
      weeks: [wr[0][0], wr[wr.length - 1][1]], ranges: wr, source: 'jsxsd-simple',
      // 只拿到「第N周(全部)」这种单周 → 说明这是「本周课表」视图，未来周次不全
      oneWeek: wr.length === 1 && wr[0][0] === wr[0][1]
    };
  }

  /** 纯文本表格：c0=时间槽(1-2/3-5…)，c1..c7=周一..周日，每格可能是多门课拼在一起 */
  function parseSimpleTable(tables) {
    var out = [];
    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 3) return;
      var headRow = -1, dayCol = {};
      for (var r = 0; r < Math.min(3, rows.length) && headRow < 0; r++) {
        var cells = [].slice.call(rows[r].cells), map = {}, n = 0, col = 0;
        for (var c = 0; c < cells.length; c++) {
          var d = dayOf(text(cells[c]));
          if (d) { map[col] = d; n++; }
          col += Math.max(1, cells[c].colSpan || 1);
        }
        if (n >= 3) { dayCol = map; headRow = r; }
      }
      if (headRow < 0) return;

      for (var r2 = headRow + 1; r2 < rows.length; r2++) {
        var tds = [].slice.call(rows[r2].cells);
        var col2 = 0;
        for (var c2 = 0; c2 < tds.length; c2++) {
          var span = Math.max(1, tds[c2].colSpan || 1);
          var day = dayCol[col2];
          col2 += span;
          if (!day) continue;
          var raw = String(tds[c2].innerText || '').replace(/\r/g, '').replace(/\u00a0/g, ' ');
          if (!raw.trim()) continue;
          // 一格叠多门课，两种分隔都见过：
          //   1) 每门课末尾写「第N周(全部)」
          //   2) 课与课之间用一串短横线 ------ 隔开（没有第N周写法，劳动教育就是这样混进来的）
          var segs = [];
          raw.split(/-{3,}/).forEach(function (part) {
            if (!part || !part.trim()) return;
            part.split(/(?<=第\d+周\(全部\))/).forEach(function (x) { if (x && x.trim()) segs.push(x); });
          });
          if (!segs.length) segs = [raw];
          for (var k = 0; k < segs.length; k++) {
            var one = parseSimpleChunk(segs[k], day);
            if (one) out.push(one);
          }
        }
      }
    });
    return out;
  }
  /** 解析一格里的单门课 */
  function parseZhengfang() {
    var out = [];
    eachDoc(function (doc) {      var ts = doc.querySelectorAll('table');
      for (var ti = 0; ti < ts.length; ti++) {
        var rows = [].slice.call(ts[ti].rows);
        if (rows.length < 3) continue;

        var headRow = -1, dayCol = {};
        for (var r = 0; r < Math.min(3, rows.length) && headRow < 0; r++) {
          var cells = [].slice.call(rows[r].cells), map = {}, n = 0;
          for (var c = 0; c < cells.length; c++) {
            var d = dayOf(text(cells[c]));
            if (d) { map[c] = d; n++; }
          }
          if (n >= 3) { dayCol = map; headRow = r; }
        }
        if (headRow < 0) continue;

        // 调试：把这张表的单元格结构存下来（定位「课程没显示/节次错位」用）
        try {
          if (!R.ttDump) {
            var dr = [];
            for (var rr = 0; rr < Math.min(rows.length, 14); rr++) {
              var cs = [];
              for (var cc = 0; cc < Math.min(rows[rr].cells.length, 9); cc++) {
                var cellEl = rows[rr].cells[cc];
                cs.push({ c: cc, rs: cellEl.rowSpan, cs: cellEl.colSpan,
                  t: String(cellEl.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 40) });
              }
              dr.push(cs);
            }
            R.ttDump = { tableIndex: ti, headRow: headRow, dayCol: dayCol, rows: dr };
          }
        } catch (e2) { }

        var lastRowStart = 0, lastRowEnd = 0;
        for (var ri = headRow + 1; ri < rows.length; ri++) {
          var tds = [].slice.call(rows[ri].cells);
          if (!tds.length) continue;
          var first = text(tds[0]);
          var pm = first.match(/(\d{1,2})\s*[-~－—]\s*(\d{1,2})/);
          if (pm) { lastRowStart = +pm[1]; lastRowEnd = +pm[2]; }
          else if (/^\d{1,2}$/.test(first.trim())) { lastRowStart = lastRowEnd = +first.trim(); }
          // 合并单元格时行首没有数字，沿用上一行的节次，别退回 0（0 会被当成第 1 节）
          var rowStart = lastRowStart, rowEnd = lastRowEnd;

          for (var ci = 0; ci < tds.length; ci++) {
            var day = dayCol[ci];
            if (!day) continue;
            var cellText = String(tds[ci].innerText || "");
            // 一个 td 里可能有 02-03 和 04-05 两段：把格子里所有「xx-yy节」按顺序取出来，
            // 第 b 个课程块就用第 b 段，避免全部回落到同一个行节次而被合并成一段。
            var pairList = [];
            var pmAll = cellText.match(/(\d{1,2}(?:\s*[-~－—]\s*\d{1,2})+)\s*节/g) || [];
            for (var pi = 0; pi < pmAll.length; pi++) {
              var rr2 = jieciRange(pmAll[pi]);
              if (rr2) pairList.push(rr2);
            }
            var blocks = tds[ci].querySelectorAll('div.kbcontent');
            var got = 0;
            for (var b = 0; b < blocks.length; b++) {
              var fp = pairList.length ? pairList[Math.min(b, pairList.length - 1)] : null;
              var arr = zfCoursesInBlock(blocks[b], day,
                fp ? fp[0] : rowStart, fp ? fp[1] : rowEnd);
              if (arr.length) { out = out.concat(arr); got += arr.length; }
            }
            // 个别格子只有摘要块 div.kbcontent1（没有详细块），不补就会漏课
            if (!got) {
              var summ = tds[ci].querySelectorAll('div.kbcontent1');
              for (var s2 = 0; s2 < summ.length; s2++) {
                var fp2 = pairList.length ? pairList[Math.min(s2, pairList.length - 1)] : null;
                out = out.concat(zfCoursesInBlock(summ[s2], day,
                  fp2 ? fp2[0] : rowStart, fp2 ? fp2[1] : rowEnd));
              }
            }
          }
        }
      }
    });

    // 同一门课、同一个节次，可能被拆成好几段周次（13周 一段、17-18周 另一段）。
    // 合并时必须把周次并起来——以前只留第一段的，于是那门课在后半学期就"消失"了。
    var uniq = {}, res = [];
    out.forEach(function (c) {
      var k = [c.name, c.day, c.start, c.end].join('|');
      var prev = uniq[k];
      if (!prev) { uniq[k] = c; res.push(c); return; }
      if (!prev.teacher && c.teacher) prev.teacher = c.teacher;
      if ((!prev.room && c.room) || (c.room && c.room.length > prev.room.length)) prev.room = c.room;
      prev.ranges = unionRanges(prev.ranges, c.ranges);
      prev.weeks = prev.ranges.length ? [prev.ranges[0][0], prev.ranges[prev.ranges.length - 1][1]] : [];
    });
    return res;
  }

  /**
   * 一个 div.kbcontent / div.kbcontent1 里可能塞了**好几门课**，用 ---------------------- 分隔：
   *   国家安全教育 / 5-11(周) / 笃行楼阶梯教室113 / ----- / 中国共产党历史 / 12-18(周) / 崇德楼阶梯教室106
   * 以前一格只取第一门，后面的全丢——这就是"课程缺失"的主因。
   * 这里按「无 title 的 font」当分隔，一门一门地攒。
   */
  /** 周次区间取并集（重叠或相邻的合并），用于同一门课被拆成多段的情况 */
  function unionRanges(a, b) {
    var all = (a || []).concat(b || []).map(function (r) { return [+r[0], +r[1]]; });
    if (!all.length) return [];
    all.sort(function (x, y) { return x[0] - y[0]; });
    var out = [all[0]];
    for (var i = 1; i < all.length; i++) {
      var cur = all[i], last = out[out.length - 1];
      if (cur[0] <= last[1] + 1) { last[1] = Math.max(last[1], cur[1]); }
      else out.push(cur);
    }
    return out;
  }

  function zfCoursesInBlock(div, day, rowStart, rowEnd) {
    if (!div) return [];
    var st = String(div.getAttribute('style') || '');
    if (/display\s*:\s*none/i.test(st) && !text(div)) return [];

    // 一个块里可能是「国家安全教育 … ------ 中国共产党历史 …」：
    // 先按分隔线把子节点切成段，每段单独解析，字段就不会串到别的课上
    var segs = [], cur = [], i, n;
    for (n = div.firstChild; n; n = n.nextSibling) {
      var isSep = (n.nodeType === 3) && /^[-—]{6,}$/.test(String(n.nodeValue || '').trim());
      if (isSep) {
        if (cur.length) segs.push(cur);
        cur = [];
        continue;
      }
      cur.push(n);
    }
    if (cur.length) segs.push(cur);

    var out = [];
    for (var si = 0; si < segs.length; si++) {
      var fonts = [];
      (function collect(nodes) {
        for (var k = 0; k < nodes.length; k++) {
          var nd = nodes[k];
          if (nd.nodeType !== 1) continue;
          if (String(nd.tagName).toUpperCase() === 'FONT') fonts.push(nd);
          var inner = nd.querySelectorAll ? nd.querySelectorAll('font') : [];
          for (var q = 0; q < inner.length; q++) fonts.push(inner[q]);
        }
      })(segs[si]);
      if (!fonts.length) continue;

      var name = '', teacher = '', wk = '', room = '', jxlmc = '';
      for (i = 0; i < fonts.length; i++) {
        var el = fonts[i];
        var t = String(el.getAttribute('title') || '').trim();
        var v = text(el);
        if (!v) continue;
        if (/^(教师|老师)/.test(t)) { if (!teacher) teacher = v; continue; }
        if (/周次/.test(t)) { if (!wk) wk = v; continue; }
        if (/^教室/.test(t)) { if (!room) room = v; continue; }
        if (/^教学楼/.test(t) || el.getAttribute('name') === 'jxlmc') { if (!jxlmc) jxlmc = v; continue; }
        if (t) continue;
        var fn = String(el.getAttribute('name') || '');
        if (fn && fn !== 'jxlmc') continue;      // xsks/wkxx/tzdbh/ktmcstr 都不是课名
        if (/^[（(]?\s*(讲课|实验|上机|学时|理论)/.test(v)) continue;
        if (!name && v.length <= 30) name = v;
      }
      name = String(name).replace(/\s+/g, ' ').trim();
      if (!name) continue;
      if (/^(通知单|班级|备注|讲课|实验|上机)/.test(name)) continue;

      // 节次可能写成：[02-03节] / (02-03节) / [02-03-04-05节]（连上四节）
      // 后者是正方 xskb 的常见写法，以前只认两段，于是回落到行标签「1-2 / 3-5」→ 时间全错
      var jr = jieciRange(wk);
      var startP = jr ? jr[0] : rowStart;
      var endP = jr ? jr[1] : rowEnd;
      if (!(startP > 0)) continue;
      if (!(endP >= startP)) endP = startP;
      var ranges = weekRanges(wk);
      var room2 = String(room || jxlmc || '').replace(/[【】]/g, '').trim();
      out.push({
        name: name,
        day: day,
        start: startP,
        end: endP,
        teacher: String(teacher || '').trim(),
        room: room2,
        weeks: ranges.length ? [ranges[0][0], ranges[ranges.length - 1][1]] : [],
        ranges: ranges,
        source: 'jsxsd'
      });
    }
    return out;
  }

  /**
   * 周次文本 → 区间数组。正方会写成好几种样子：
   *   "6-18(周)[02-03节]"   → [[6,18]]
   *   "6-11,14-18(周)"      → [[6,11],[14,18]]   ← 多段，以前只认到最后一个 18，课就只在 18 周出现
   *   "1-8(周),10-16(周)"   → [[1,8],[10,16]]
   *   "13(周)"              → [[13,13]]
   *   "1-15(周)[单周]"      → 1,3,5…15
   */
  /**
   * 从「周次(节次)」文本里取节次范围（支持连上多节）：
   *   "6-9,11-17(周)[02-03-04-05节]" → [2,5]
   *   "(06节)" → [6,6]；取不到返回 null
   */
  function jieciRange(s) {
    var t = String(s || "");
    var m = t.match(/[\[【(（]\s*(\d{1,2}(?:\s*[-~－—]\s*\d{1,2})+)\s*节\s*[\]】)）]/);
    if (m) {
      var p = m[1].split(/[-~－—]/).map(Number).filter(function (n) { return n > 0; });
      if (p.length) return [p[0], p[p.length - 1]];
    }
    var one = t.match(/[\[【(（]\s*(\d{1,2})\s*节\s*[\]】)）]/);
    if (one) return [+one[1], +one[1]];
    var loose = t.match(/(\d{1,2}(?:\s*[-~－—]\s*\d{1,2})+)\s*节/);
    if (loose) {
      var q = loose[1].split(/[-~－—]/).map(Number).filter(function (n) { return n > 0; });
      if (q.length) return [q[0], q[q.length - 1]];
    }
    var l1 = t.match(/(\d{1,2})\s*节/);
    if (l1) return [+l1[1], +l1[1]];
    return null;
  }

  function weekRanges(s) {
    var txt = String(s || '').replace(/\s+/g, '');
    var out = [], m;
    var seg = /([0-9]+(?:[,\-，][0-9]+)*)\(周\)/g;
    while ((m = seg.exec(txt))) {
      String(m[1]).replace(/，/g, ',').split(',').forEach(function (p) {
        var r = p.match(/^(\d{1,2})-(\d{1,2})$/);
        if (r) { out.push([+r[1], +r[2]]); return; }
        var one = p.match(/^(\d{1,2})$/);
        if (one) out.push([+one[1], +one[1]]);
      });
    }
    if (!out.length) {
      // 兜底：老式 "1-16周" / 不带括号的
      var re2 = /(\d{1,2})\s*[-~]\s*(\d{1,2})\s*周/g;
      while ((m = re2.exec(txt))) out.push([+m[1], +m[2]]);
      if (!out.length) {
        var re3 = /(?:^|[^\d])(\d{1,2})\s*周/g;
        while ((m = re3.exec(txt))) out.push([+m[1], +m[1]]);
      }
    }
    // 单/双周：区间表达不了，展开成一节一节
    var odd = /单周|\(单\)|\[单\]/.test(txt);
    var even = /双周|\(双\)|\[双\]/.test(txt);
    if ((odd || even) && out.length) {
      var single = [];
      out.forEach(function (r) {
        for (var w = r[0]; w <= r[1]; w++) {
          if (odd && w % 2 === 0) continue;
          if (even && w % 2 === 1) continue;
          single.push([w, w]);
        }
      });
      if (single.length) out = single;
    }
    // 去重 + 排序
    var seen = {}, norm = [];
    out.forEach(function (r) {
      var k = r[0] + '-' + r[1];
      if (seen[k]) return;
      seen[k] = 1;
      norm.push(r);
    });
    norm.sort(function (a, b) { return a[0] - b[0]; });
    return norm;
  }

  /** 「我的课程」表：用来把被截断的课名补全（Pytho... → Python程序设计） */  function courseNames(tables) {
    var out = [];
    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 2) return;
      var head = [].slice.call(rows[0].cells).map(function (c) { return text(c); }).join('|');
      if (!/课程名称/.test(head)) return;
      if (!/(老师|教师)/.test(head)) return;
      rows.slice(1).forEach(function (r) {
        var c = r.cells;
        if (!c || c.length < 2) return;
        var n = text(c[0]).trim();
        if (n && n.length <= 30) out.push(n);
      });
    });
    return out;
  }

  /* 一个格子里可能塞了好几门课，用 --- 分隔 */
  function splitBlocks(txt) {
    var all = lines(txt), cur = [], res = [];
    all.forEach(function (ln) {
      if (/^[-—]{2,}$/.test(ln)) {
        if (cur.length) res.push(cur);
        cur = [];
        return;
      }
      cur.push(ln);
    });
    if (cur.length) res.push(cur);
    return res;
  }

  /* 「6-11,14-18(周)」→ [[6,11],[14,18]] */
  function parseRanges(s) {
    var out = [];
    String(s || '').split(/[,，、]/).forEach(function (p) {
      var t = p.trim();
      var m = t.match(/^(\d{1,2})\s*[~〜-]\s*(\d{1,2})$/);
      if (m) out.push([+m[1], +m[2]]);
      else if (/^\d{1,2}$/.test(t)) out.push([+t, +t]);
    });
    return out;
  }

  function parseBlock(ls, day, pStart, pEnd, names) {
    if (!ls.length) return null;

    var start = pStart, end = pEnd, weeksText = '';
    var name = '', teacher = '', room = '';

    ls.forEach(function (ln) {
      var m;
      // 周次行可能是「6-18(周)[02-03节]」，括弧后面还有节次
      if ((m = ln.match(/^([\d,，、\-\s]+)\s*[（(]\s*周\s*[)）]/))) { weeksText = m[1]; }
      // 也可能是「第6-18周」
      if (!weeksText && (m = ln.match(/第\s*(\d{1,2})\s*[-~]\s*(\d{1,2})\s*周/))) { weeksText = m[1] + '-' + m[2]; }
      // 课程自身的节次（02~03节 / [02-03节]）优先——表格行只是显示位置，不代表真实开始节次
      if ((m = ln.match(/(\d{1,2})\s*[~〜-]\s*(\d{1,2})\s*小节/))) { start = +m[1]; end = +m[2]; return; }
      if ((m = ln.match(/\[?\s*(\d{1,2})\s*[-~]\s*(\d{1,2})\s*节\s*\]?/))) { start = +m[1]; end = +m[2]; return; }
      if ((m = ln.match(/^教师\s*[:：]\s*(.+)$/))) {
        var tname = m[1].trim();
        if (tname && teacher.indexOf(tname) < 0) teacher = teacher ? (teacher + ',' + tname) : tname;
        return;
      }
      if ((m = ln.match(/(?:上课地点|地点|教室)\s*[:：]\s*([^\s,，;；|]{2,24})/))) { room = m[1].trim(); return; }
      if (!name) { name = ln; return; }
      // 教室行
      if (!room && ln.length <= 30 && /[楼馆室场]|中心|实训|基地/.test(ln)) {
        if (/^[【\[（(]/.test(ln) && /^[【\[（(][^】\]）)]*[】\]）)]$/.test(ln)) return; // 纯楼名标签，跳过
        var parts2 = ln.split(/[-—]/);
        room = (parts2.length === 2 && parts2[0] === parts2[1]) ? parts2[0] : ln;
        return;
      }
      // 教师行（单独一行的 2-4 个汉字）
      if (!teacher && /^[\u4e00-\u9fa5]{2,4}$/.test(ln)) { teacher = ln; return; }
    });

    if (!name) return null;
    // 备注里的「军训 1-2周;急救教育 1-8周;」不是课表格子
    if (/[;；]/.test(name) && /周/.test(name) && !/[（(]/.test(name)) return null;

    if (names && names.length && /(\.\.\.|…)\s*$/.test(name)) {
      var prefix = name.replace(/(\.\.\.|…)+\s*$/, '');
      var hits = names.filter(function (n) { return n.indexOf(prefix) === 0; });
      if (hits.length === 1) name = hits[0];
    }

    var ranges = parseRanges(weeksText);
    var weeks = null;
    if (ranges.length) {
      weeks = [ranges[0][0], ranges[ranges.length - 1][1]];
    }

    var s = start || 1;
    return {
      name: name.slice(0, 40),
      teacher: teacher.slice(0, 16),
      room: room.slice(0, 30),
      day: day,
      start: s,
      end: Math.max(s, end || s),
      weeks: weeks || [1, 18],
      ranges: ranges,
      weeksKnown: ranges.length > 0
    };
  }

  /* ---------------- 当前登录人 ---------------- */
  function parseUser() {
    var name = '';
    try {
      var txt = text(document.body);
      var m = txt.match(/(?:欢迎|你好|您好)[，,：:\s]*([\u4e00-\u9fa5]{2,4})/);
      if (m) name = m[1];
      if (!name) {
        // 门户右上角/卡片里的用户名
        var nodes = document.querySelectorAll('[class*="user"],[class*="name"],[class*="avatar"],[id*="user"]');
        for (var i = 0; i < nodes.length && i < 60; i++) {
          var t = text(nodes[i]).trim();
          if (/^[\u4e00-\u9fa5]{2,4}$/.test(t)) { name = t; break; }
        }
      }
      if (!name) {
      // 金智 ehall 的接口里带 userName，从旁听到的响应里捞
      try {
        for (var k = 0; k < R.caps.length && !name; k++) {
          var m3 = String(R.caps[k].b || '').match(/"userName"\s*:\s*"([\u4e00-\u9fa5]{2,4})"/);
          if (m3) name = m3[1];
        }
      } catch (e) {}
    }
    } catch (e) {}
    return { name: name };
  }

  /* ---------------- 成绩 ---------------- */
  function parseScores(tables) {
    var out = [];
    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 2) return;

      var head = [].slice.call(rows[0].cells).map(function (c) { return text(c); });
      var all = head.join('|');
      if (!/(课程|科目)/.test(all)) return;
      if (!/(成绩|分数|总评|绩点)/.test(all)) return;

      var idx = {
        name: findCol(head, /(课程|科目|名称)/),
        score: findCol(head, /(总评|成绩|分数)/),
        credit: findCol(head, /学分/)
      };

      rows.slice(1).forEach(function (r) {
        var cells = [].slice.call(r.cells).map(function (c) { return text(c); });
        if (!cells.length) return;
        var name = idx.name >= 0 ? cells[idx.name] : cells[0];
        if (!name || name.length > 30) return;
        if (/^(合计|总计|平均|暂无)/.test(name)) return;

        var raw = idx.score >= 0 ? cells[idx.score] : '';
        var score = parseFloat(String(raw).replace(/[^\d.]/g, ''));
        if (isNaN(score)) return;

        out.push({
          name: name,
          score: score,
          credit: idx.credit >= 0 ? (parseFloat(String(cells[idx.credit]).replace(/[^\d.]/g, '')) || 0) : 0,
          raw: raw
        });
      });
    });
    return out.slice(0, 60);
  }

  /* ---------------- 学习通 / 作业考试 ---------------- */
  function parseHomework(tables) {
    var out = [];
    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 2) return;

      var head = [].slice.call(rows[0].cells).map(function (c) { return text(c); });
      var all = head.join('|');
      if (!/(作业|考试|任务)/.test(all)) return;
      if (!/(截止|结束|时间|状态|提交|批阅|成绩|剩余)/.test(all)) return;

      var idx = {
        title: findCol(head, /(作业|任务|标题|名称|考试)/),
        course: findCol(head, /课程/),
        due: findCol(head, /(截止|结束|时间|deadline)/i),
        status: findCol(head, /(状态|提交|批阅|成绩|剩余)/)
      };

      rows.slice(1).forEach(function (r) {
        var cells = [].slice.call(r.cells).map(function (c) { return text(c); });
        if (!cells.length) return;
        var title = idx.title >= 0 ? cells[idx.title] : cells[0];
        if (!title || title.length > 60) return;
        if (/^(暂无|没有|无数据)/.test(title)) return;

        out.push({
          title: title,
          course: idx.course >= 0 ? (cells[idx.course] || '') : '',
          due: idx.due >= 0 ? (cells[idx.due] || '') : '',
          status: idx.status >= 0 ? (cells[idx.status] || '') : '',
          type: /考试/.test(all) ? '考试' : '作业'
        });
      });
    });

    // 表格兜底：正文里「xxx 截止时间 2026-11-30 23:59」
    if (!out.length) {
      try {
        var txt = text(document.body);
        var re = /([^\n]{4,40})\s*\n?[^\n]{0,8}截止(?:时间|日期)?[：:]?\s*(\d{4}[-/.]\d{1,2}[-/.]\d{1,2}[^\n]{0,10})/g;
        var m;
        var guard = 0;
        while ((m = re.exec(txt)) && guard < 20) {
          guard++;
          out.push({ title: m[1].trim(), course: '', due: m[2].trim(), status: '', type: '作业' });
        }
      } catch (e) {}
    }

    return out.slice(0, 60);
  }

  /* ---------------- 宿舍卫生 ---------------- */
  function parseDorm(tables, grids) {
    var out = [];

    tables.forEach(function (t) {
      var rows = [].slice.call(t.rows);
      if (rows.length < 2) return;

      // 表头不一定在第 0 行（上面可能有工具条/筛选条），前 5 行里找
      var headRow = -1, head = [];
      for (var hr = 0; hr < Math.min(5, rows.length); hr++) {
        var probe = [].slice.call(rows[hr].cells).map(function (c) { return text(c); });
        if (!isDormHead(probe)) continue;
        headRow = hr;
        head = probe;
        break;
      }
      if (headRow < 0) return;

      var body = rows.slice(headRow + 1).map(function (r) {
        return [].slice.call(r.cells).map(function (c) { return text(c); });
      });
      dormRows(head, body, out);
    });

    // 金智 jqxGrid（没有 <table> 的那种）
    if (!out.length && grids && grids.length) {
      grids.forEach(function (g) {
        if (!isDormHead(g.head)) return;
        dormRows(g.head, g.rows, out);
      });
    }

    if (!out.length) out = parseDormText();

    // 同一间房同一天可能重复出现（分页/合并单元格），按 房间+日期+分数 去重
    var seen = {}, uniq = [];
    out.forEach(function (d) {
      var k = [d.room, d.date, d.score, d.level].join('|');
      if (seen[k]) return;
      seen[k] = 1;
      uniq.push(d);
    });
    return uniq.slice(0, 120);
  }

  function isDormHead(head) {
    var j = String(head || '').split('|').join('|');
    if (!/(宿舍|寝室|房间|楼栋|楼号)/.test(j)) return false;
    return /(分数|得分|评分|检查|等级|日期)/.test(j);
  }

  /**
   * 一张宿舍卫生表（表头 + 每行单元格文本）→ 记录。
   * 列的语义必须分清楚：等级=优秀/合格/不合格，分数=数字，备注=扣分原因。
   * 真页面的列是：操作|宿舍楼|房间号|检查日期|检查类型|周次|班级|上午分数|下午分数|当日分数|备注|学年|学期
   * 没有「等级」列，等级就按当日分数推。
   */
  function dormRows(head, body, out) {
    var idx = {
      building: findCol(head, /(宿舍楼|楼栋|楼号|公寓|楼宇)/),
      room: findCol(head, /(房间号|房号|寝室号|宿舍号|房间)/),
      date: findCol(head, /(检查日期|日期|时间)/),
      level: findCol(head, /(等级|等第|评价|评定|结果)/),
      score: findCol(head, /(当日分数|当日得分|总分|总得分|得分|评分|成绩)/),
      am: findCol(head, /上午/),
      pm: findCol(head, /下午/),
      note: findCol(head, /(备注|问题|扣分|原因|说明|情况)/),
      type: findCol(head, /(检查类型|类型)/)
    };
    // 只有「上午分数/下午分数」时退一步，别把日期当分数
    if (idx.score < 0) idx.score = findCol(head, /分数/);

    body.forEach(function (cells) {
      if (!cells || !cells.length) return;

      var building = idx.building >= 0 ? String(cells[idx.building] || '') : '';
      var roomNo = idx.room >= 0 ? String(cells[idx.room] || '') : '';
      roomNo = roomNo.replace(/\s+/g, '');
      building = building.replace(/\s+/g, '');
      if (!roomNo && !building) return;
      if (roomNo && !/[0-9]/.test(roomNo)) return;   // 6#305 / 6-305 / 305 / A305 都算

      var score = null;
      [idx.score, idx.am, idx.pm].forEach(function (i) {
        if (score !== null || i < 0) return;
        var n = parseFloat(String(cells[i]).replace(/[^\d.]/g, ''));
        if (!isNaN(n) && n <= 100) score = n;
      });

      // 备注里有时直接写「优秀宿舍 / 合格」，这也是等级；其余备注是扣分原因
      var note = idx.note >= 0 ? String(cells[idx.note] || '') : '';
      var level = idx.level >= 0 ? String(cells[idx.level] || '').replace(/\s+/g, '') : '';
      if (!level || /^-+$/.test(level)) {
        var m = note.match(/(优秀宿舍|文明宿舍|优秀|良好|合格|不合格)/);
        if (m) level = m[1];
      }
      if (!level) level = levelFromScore(score);
      if (/^(优秀宿舍|文明宿舍)$/.test(level)) level = '优秀';

      out.push({
        room: (building ? building + ' ' : '') + roomNo,
        score: score,
        level: level,
        date: idx.date >= 0 ? String(cells[idx.date] || '') : '',
        note: note.trim(),
        type: idx.type >= 0 ? String(cells[idx.type] || '') : '',
        source: 'portal'
      });
    });
  }

  /** 没有等级列时，用分数推等级（多数学校就是这个口径） */
  function levelFromScore(n) {
    if (n === null || n === undefined || isNaN(n)) return '';
    if (n >= 90) return '优秀';
    if (n >= 80) return '良好';
    if (n >= 60) return '合格';
    return '不合格';
  }

  /* 金智 xsfw 的表格有时是 div 网格，退化成按正文行解析 */
  function parseDormText() {
    var out = [];
    var txt = text(document.body);
    var rows = txt.split(/\n+/);
    rows.forEach(function (ln) {
      if (!/\d{4}-\d{2}-\d{2}/.test(ln)) return;
      if (!/(上午|下午|当日|\d{2,3}\s*$)/.test(ln)) return;
      var date = (ln.match(/\d{4}-\d{2}-\d{2}/) || [''])[0];
      var nums = ln.match(/\b\d{3,5}\b/g) || [];
      var scores = ln.match(/\b\d{1,3}(?:\.\d+)?\b/g) || [];
      var room = nums[0] || '';
      if (!room) return;
      var score = null;
      for (var i = scores.length - 1; i >= 0; i--) {
        var n = parseFloat(scores[i]);
        if (n >= 0 && n <= 100) { score = n; break; }
      }
      out.push({
        room: room,
        score: score,
        level: (ln.match(/(优秀宿舍|文明宿舍|合格|不合格)/) || [''])[0],
        date: date,
        note: (ln.match(/定期检查|抽查/) || [''])[0],
        source: 'portal'
      });
    });
    return out;
  }
})()
