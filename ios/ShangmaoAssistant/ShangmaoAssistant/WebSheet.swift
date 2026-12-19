import SwiftUI
import WebKit
import UIKit

struct WebSheet: View {
    let title: String
    let urlString: String
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            WebView(urlString: urlString)
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .navigationBarLeading) {
                        Button("关闭") { dismiss() }
                    }
                }
        }
    }
}

struct WebView: UIViewRepresentable {
    let urlString: String

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.defaultWebpagePreferences.preferredContentMode = .mobile
        let v = WKWebView(frame: .zero, configuration: cfg)
        v.customUserAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
        v.pageZoom = 1.0
        if let u = URL(string: urlString) {
            v.load(URLRequest(url: u))
        }
        return v
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
