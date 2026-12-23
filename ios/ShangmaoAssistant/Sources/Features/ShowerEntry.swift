import SwiftUI
import UIKit
import CoreImage

// The OAuth callback belongs to NCT. Share only the public entry, never a session URL.
struct ShowerEntry: View {
    private static let entry = "https://nct.jsbc.edu.cn/user/?hostFlag=weCom&isWanxiaoBind=0&redirectFlag=User&state=login#/"
    @Environment(\.dismiss) private var dismiss
    @State private var sharing = false
    @State private var status = ""

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 18) {
                    Image(systemName: "drop.fill").font(.largeTitle).foregroundColor(.blue)
                    Text("使用学校企业微信登录").font(.title2.bold())
                    Text("切换到学校身份，把链接发到自己的会话，再点开链接。授权后请留在企业微信内预约浴室、查看用水码和今日记录。")
                        .foregroundColor(.secondary)
                    Button(action: launch) {
                        Text("复制入口并打开企业微信").frame(maxWidth: .infinity).padding(.vertical, 7)
                    }.buttonStyle(.borderedProminent)
                    if !status.isEmpty { Text(status).font(.callout) }
                    Button("分享学校入口") { sharing = true }
                    Divider()
                    if let image = Self.qr {
                        Text("用企业微信扫一扫").font(.headline)
                        Image(uiImage: image).interpolation(.none).resizable().scaledToFit()
                            .frame(maxWidth: 222).padding(20).background(Color.white)
                            .accessibilityLabel("学校宿舍淋浴入口二维码")
                        Text("也可截图后在企业微信扫一扫中从相册选择。")
                            .font(.footnote).foregroundColor(.secondary)
                    }
                }.padding(22)
            }
            .navigationTitle("宿舍淋浴").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("关闭") { dismiss() } } }
            .sheet(isPresented: $sharing) { ShowerShare(entry: Self.entry) }
        }.navigationViewStyle(.stack)
    }

    private func launch() {
        UIPasteboard.general.string = Self.entry
        status = "已复制，请在企业微信内粘贴并打开链接。"
        if let app = URL(string: "wxwork://") {
            UIApplication.shared.open(app, options: [:]) { opened in
                if !opened { status = "入口已复制。未能打开企业微信，请手动打开或使用其他设备扫码。" }
            }
        }
    }

    private static let qr: UIImage? = {
        guard let filter = CIFilter(name: "CIQRCodeGenerator") else { return nil }
        filter.setValue(Data(entry.utf8), forKey: "inputMessage")
        filter.setValue("M", forKey: "inputCorrectionLevel")
        guard let output = filter.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)),
              let cg = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cg)
    }()
}

private struct ShowerShare: UIViewControllerRepresentable {
    let entry: String
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [entry], applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
