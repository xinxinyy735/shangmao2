/*
 * 注入到教务/门户页面：把本页自己发出的 XHR / fetch 响应记下来（最多 24 条、每条 24KB）。
 * 学校门户是 Vue 单页应用，宿舍卫生这类数据只存在于接口返回的 JSON 里，DOM 表格可能是空的。
 * 只是旁听本页请求，不修改、不重放、不外发。
 */
(function () {
  if (window.__TGU_HOOK) return;
  window.__TGU_HOOK = 1;
  window.__TGU_CAP = window.__TGU_CAP || [];

  function push(u, b) {
    try {
      if (typeof b !== 'string' || !b) return;
      var s = b.trim();
      if (!s) return;
      window.__TGU_CAP.push({ u: String(u || '').slice(0, 240), b: s.slice(0, 24000) });
      if (window.__TGU_CAP.length > 24) window.__TGU_CAP.shift();
    } catch (e) {}
  }

  var of = window.fetch;
  if (of) {
    window.fetch = function () {
      var p = of.apply(this, arguments);
      try {
        p.then(function (res) {
          try {
            res.clone().text().then(function (t) { push(res.url, t); });
          } catch (e) {}
        }, function () {});
      } catch (e) {}
      return p;
    };
  }

  var ox = XMLHttpRequest.prototype.open;
  var os = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function (m, u) {
    this.__tguU = u;
    return ox.apply(this, arguments);
  };
  XMLHttpRequest.prototype.send = function () {
    var self = this;
    try {
      self.addEventListener('load', function () {
        try {
          var ct = '';
          try { ct = self.getResponseHeader('content-type') || ''; } catch (e) {}
          var txt = self.responseText || '';
          if (/json/i.test(ct) || /^\s*[\[{]/.test(txt)) push(self.__tguU, txt);
        } catch (e) {}
      });
    } catch (e) {}
    return os.apply(this, arguments);
  };
})()
