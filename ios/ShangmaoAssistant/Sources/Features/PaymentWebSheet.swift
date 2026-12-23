import SwiftUI
import WebKit
import UIKit

/// 校方支付页（支付宝收银台 / 微信 H5 支付）：把 webUrl 或 paysubmit 表单放进 WKWebView，
/// 遇到 alipays:// / weixin:// 等第三方 scheme 时交给系统打开对应 App。
/// baseURLString 传校方支付结果页地址（http://onecard.jsbc.edu.cn:28992/payment/?name=result&orderid=…&payid=…），
/// 让支付页以校方域名作为来源/Referer —— 微信 H5 支付要求 Referer 属于商户配置的域名，否则会报
/// 「商家存在未配置的参数，请联系商家解决」。
struct PaymentWebSheet: View {
    let urlString: String?
    let html: String?
    var baseURLString: String? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var loading = true

    var body: some View {
        NavigationView {
            ZStack {
                PaymentWebView(urlString: urlString, html: html, baseURLString: baseURLString, loading: $loading)
                if loading { ProgressView() }
            }
            .navigationTitle("支付")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { Button("关闭") { dismiss() } }
            }
        }.navigationViewStyle(.stack)
    }
}

struct PaymentWebView: UIViewRepresentable {
    let urlString: String?
    let html: String?
    let baseURLString: String?
    @Binding var loading: Bool

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.defaultWebpagePreferences.preferredContentMode = .mobile
        cfg.allowsInlineMediaPlayback = true
        let v = WKWebView(frame: .zero, configuration: cfg)
        v.navigationDelegate = context.coordinator
        v.customUserAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
        v.pageZoom = 1.0
        let base = baseURLString.flatMap { URL(string: $0) }
        if let html = html, !html.isEmpty {
            v.loadHTMLString(html, baseURL: base ?? URL(string: "https://wx.tenpay.com/"))
        } else if let s = urlString, let u = URL(string: s) {
            if let base = base {
                // 从校方支付结果页同源跳转，带上校方 Referer。
                // 注意：URL 必须原样放进 JS 字符串（只转义反斜杠/单引号）；整体 percent-encode 会变成相对地址，
                // 页面会跳到 http://onecard…/payment/https%3A%2F%2F… 导致白屏。
                let js = s.replacingOccurrences(of: "\\", with: "\\\\")
                    .replacingOccurrences(of: "'", with: "\\'")
                    .replacingOccurrences(of: "\n", with: "")
                    .replacingOccurrences(of: "\r", with: "")
                let page = "<html><head><meta name=\"referrer\" content=\"origin\"></head><body>"
                    + "<script>location.replace('" + js + "')</script></body></html>"
                v.loadHTMLString(page, baseURL: base)
            } else {
                v.load(URLRequest(url: u))
            }
        }
        return v
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        private let parent: PaymentWebView
        private var loaded = false
        init(_ parent: PaymentWebView) { self.parent = parent }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            if let url = navigationAction.request.url, let scheme = url.scheme?.lowercased() {
                // 回到助手自己的 scheme，或校方支付结果页（支付已走完）→ 直接回助手界面刷新余额，不打开网页/浏览器
                let returned = scheme == "shangmao2"
                    || (loaded && url.host?.lowercased() == "onecard.jsbc.edu.cn" && url.path.contains("/payment"))
                if returned {
                    loaded = false
                    DispatchQueue.main.async {
                        NotificationCenter.default.post(name: .tguPayReturn, object: url)
                    }
                    decisionHandler(.cancel)
                    return
                }
                if !["http", "https", "about", "data", "blob"].contains(scheme) {
                    DispatchQueue.main.async {
                        UIApplication.shared.open(url, options: [:], completionHandler: nil)
                    }
                    decisionHandler(.cancel)
                    return
                }
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            loaded = true
            parent.loading = false
        }
        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { parent.loading = false }
        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { parent.loading = false }
    }
}
