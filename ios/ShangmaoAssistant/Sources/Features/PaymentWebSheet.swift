import SwiftUI
import WebKit
import UIKit

/// 校方支付页（支付宝收银台 / 微信 H5 支付）：把 webUrl 或 paysubmit 表单放进 WKWebView，
/// 遇到 alipays:// / weixin:// 等第三方 scheme 时交给系统打开对应 App。
struct PaymentWebSheet: View {
    let urlString: String?
    let html: String?
    @Environment(\.dismiss) private var dismiss
    @State private var loading = true

    var body: some View {
        NavigationView {
            ZStack {
                PaymentWebView(urlString: urlString, html: html, loading: $loading)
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
        if let html = html, !html.isEmpty {
            v.loadHTMLString(html, baseURL: URL(string: "https://wx.tenpay.com/"))
        } else if let s = urlString, let u = URL(string: s) {
            v.load(URLRequest(url: u))
        }
        return v
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        private let parent: PaymentWebView
        init(_ parent: PaymentWebView) { self.parent = parent }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            if let url = navigationAction.request.url, let scheme = url.scheme?.lowercased(),
               !["http", "https", "about", "data", "blob"].contains(scheme) {
                DispatchQueue.main.async {
                    UIApplication.shared.open(url, options: [:], completionHandler: nil)
                }
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { parent.loading = false }
        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { parent.loading = false }
        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { parent.loading = false }
    }
}
