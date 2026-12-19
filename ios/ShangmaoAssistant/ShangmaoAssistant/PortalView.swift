//
//  PortalView.swift
//  商贸助手 · iOS
//
//  门户/教务的 WKWebView 容器（对应安卓 WebLoginActivity 的主线）：
//   1. 打开 https://portal.casb.jsbc.edu.cn:5443/（WebVPN → 网上办事服务大厅）
//   2. documentStart 注入 hook.js（旁听接口），onPageFinished 后执行 extract.js（解析）
//   3. 登录页自动填账号密码并提交
//   4. 还没数据就自动推进：门户 → 教务 xskb_list.do → 再抽
//   5. 抓到就回调给 H5（window.TguSync(json, mode)）
//
//  与安卓共用同一份 hook.js / extract.js 源码，行为一致。
//
import UIKit
import WebKit

final class PortalViewController: UIViewController, WKNavigationDelegate, WKUIDelegate {

    var mode: String = "admin"          // admin / dorm
    var prefill: String = ""
    var creds: Creds!
    var onResult: ((String) -> Void)?

    private var web: WKWebView!
    private var extractJS: String = ""
    private var autofilled = false
    private var tries = 0
    private var navigatedToJw = false
    private var finished = false

    private let portalURL = "https://portal.casb.jsbc.edu.cn:5443/"
    private let timetableURL = "https://jwglqz.jsbc.edu.cn/jsxsd/sso.jsp?jumpUrl=/xskb/xskb_list.do"

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground

        title = mode == "dorm" ? "宿舍卫生" : "课表同步"
        navigationItem.leftBarButtonItem = UIBarButtonItem(
            title: "关闭", style: .plain, target: self, action: #selector(close))

        extractJS = Self.loadResource("extract") ?? ""
        let hookJS = Self.loadResource("hook") ?? ""

        let cfg = WKWebViewConfiguration()
        cfg.allowsInlineMediaPlayback = true
        cfg.defaultWebpagePreferences.preferredContentMode = .mobile
        let viewportFix = "var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}if(m){m.setAttribute('content','width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no');}"
        let ucc = WKUserContentController()
        ucc.addUserScript(WKUserScript(source: hookJS + "\n" + Self.autofillJS,
                                       injectionTime: .atDocumentStart,
                                       forMainFrameOnly: false))
        ucc.addUserScript(WKUserScript(source: viewportFix,
                                       injectionTime: .atDocumentEnd,
                                       forMainFrameOnly: false))
        cfg.userContentController = ucc

        web = WKWebView(frame: view.bounds, configuration: cfg)
        web.customUserAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
        web.pageZoom = 1.0
        web.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        web.navigationDelegate = self
        web.uiDelegate = self
        view.addSubview(web)

        Logger.shared.i("portal open mode=\(mode) extract=\(extractJS.count)B")
        if let url = URL(string: portalURL) {
            web.load(URLRequest(url: url))
        }
    }

    private static func loadResource(_ name: String) -> String? {
        guard let url = Bundle.main.url(forResource: name, withExtension: "js") else { return nil }
        return try? String(contentsOf: url, encoding: .utf8)
    }

    /// 登录页自动填表（只在 H5 注入前定义，不主动点击）
    private static let autofillJS = """
    window.__TGU_AUTOFILL = function(user, pass) {
      try {
        var u = document.querySelector('input[name=username], #username, #un, input[name=userName]');
        var p = document.querySelector('input[name=password], #password, #pd, input[type=password]');
        if (!u || !p) return false;
        u.focus(); u.value = user;
        u.dispatchEvent(new Event('input', { bubbles: true }));
        u.dispatchEvent(new Event('change', { bubbles: true }));
        p.focus(); p.value = pass;
        p.dispatchEvent(new Event('input', { bubbles: true }));
        p.dispatchEvent(new Event('change', { bubbles: true }));
        var btn = document.querySelector('button[type=submit], input[type=submit], .login-btn, #login, a[onclick*=login]');
        if (btn) { btn.click(); return true; }
        return false;
      } catch (e) { return false; }
    };
    """

    // MARK: - 页面事件

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        let url = webView.url?.absoluteString ?? ""
        Logger.shared.i("portal page \(url)")

        tryAutofillIfNeeded()
        scheduleGrab()
    }

    /// 每个页面都试一次自动填表：只有真的找到登录框并点下去才置 autofilled
    private func tryAutofillIfNeeded() {
        guard !autofilled, creds != nil, creds.has(.portal) else { return }
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        web.evaluateJavaScript("(function(){return !!(window.__TGU_AUTOFILL && window.__TGU_AUTOFILL(\(BridgeJS.jsString(u)), \(BridgeJS.jsString(p))));})()") { ok, _ in
            let done = (ok as? Bool) ?? ((ok as? NSNumber)?.boolValue ?? false)
            if done { self.autofilled = true }
            Logger.shared.i("portal autofill active=\(done)")
        }
    }

    private func scheduleGrab() {
        guard !finished else { return }
        tries += 1
        if tries > 14 {
            Logger.shared.w("portal give up after \(tries) tries")
            finish(with: "{\"courses\":[],\"dorm\":[]}")
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.2) { [weak self] in
            self?.grabOnce()
        }
    }

    private func grabOnce() {
        guard !finished else { return }
        guard !extractJS.isEmpty else {
            Logger.shared.w("portal missing extract.js")
            finish(with: "{\"courses\":[],\"dorm\":[]}")
            return
        }
        web.evaluateJavaScript(extractJS) { result, error in
            if let err = error {
                Logger.shared.w("portal extract error \(err.localizedDescription)")
            }
            let text = Self.unwrap(result)
            if let text = text, !text.isEmpty,
               let data = text.data(using: .utf8),
               let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                let courses = (obj["courses"] as? [Any])?.count ?? 0
                let dorm = (obj["dorm"] as? [Any])?.count ?? 0
                Logger.shared.i("portal extract courses=\(courses) dorm=\(dorm)")
                let got = self.mode == "dorm" ? dorm > 0 : courses > 0
                if got {
                    let payload: [String: Any] = ["courses": obj["courses"] ?? [],
                                                  "dorm": obj["dorm"] ?? [],
                                                  "unscheduled": obj["unscheduled"] ?? [],
                                                  "user": obj["user"] ?? [:],
                                                  "url": obj["url"] ?? ""]
                    if let out = try? JSONSerialization.data(withJSONObject: payload),
                       let s = String(data: out, encoding: .utf8) {
                        self.finish(with: s)
                        return
                    }
                }
            }
            // 没拿到：第一次没跳教务就跳过去
            if !self.navigatedToJw, self.tries >= 2,
               let url = URL(string: self.timetableURL) {
                self.navigatedToJw = true
                Logger.shared.i("portal navigate → xskb")
                self.web.load(URLRequest(url: url))
            } else if self.tries % 4 == 0 {
                Logger.shared.i("portal reload \(self.tries)")
                self.web.reload()
            }
            self.scheduleGrab()
        }
    }

    /// WKWebView 的 evaluateJavaScript 对字符串会原样返回；安卓那边会包一层引号，这里统一剥一次
    private static func unwrap(_ value: Any?) -> String? {
        if let s = value as? String { return s }
        if let d = value as? Data { return String(data: d, encoding: .utf8) }
        return nil
    }

    private func finish(with json: String) {
        guard !finished else { return }
        finished = true
        Logger.shared.i("portal finish len=\(json.count) mode=\(mode)")
        onResult?(json)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
            self.dismiss(animated: true)
        }
    }

    @objc private func close() {
        finish(with: "{\"courses\":[],\"dorm\":[]}")
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = navigationAction.request.url {
            webView.load(URLRequest(url: url))
        }
        return nil
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        Logger.shared.w("portal provisional fail \(error.localizedDescription)")
    }
}
