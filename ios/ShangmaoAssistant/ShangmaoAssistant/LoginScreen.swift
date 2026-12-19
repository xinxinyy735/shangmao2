import SwiftUI
import UIKit

/// 教务登录：WKWebView 走门户 / CAS，登录后跳到课表页，用 extract.js 抓 JSON，回传原生解析
struct LoginScreen: UIViewControllerRepresentable {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    func makeUIViewController(context: Context) -> UIViewController {
        let vc = PortalViewController()
        vc.mode = "admin"
        vc.creds = model.creds
        vc.onResult = { json in
            DispatchQueue.main.async {
                model.apply(json: json)
                dismiss()
            }
        }
        return UINavigationController(rootViewController: vc)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
