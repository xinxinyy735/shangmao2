import SwiftUI
import UIKit

struct LifeView: View {
    @State private var webTitle = ""
    @State private var webURL = ""
    @State private var showWeb = false

    private let portal = "https://portal.casb.jsbc.edu.cn:5443/"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "生活", sub: "宿舍 · 洗衣 · 校园 · 快递")
                    .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        TguRow(icon: "🧹", title: "宿舍卫生", sub: "门户打开")
                            .onTapGesture { open("宿舍卫生", portal) }
                        TguRow(icon: "🧺", title: "洗衣（胖乖）", sub: "扫码洗衣下一版接入")
                        TguRow(icon: "💳", title: "一卡通", sub: "余额与消费（门户直达）")
                            .onTapGesture {
                                open("一卡通", "http://onecard.jsbc.edu.cn:28992/berserker-auth/cas/login/wisedu")
                            }
                        TguRow(icon: "📚", title: "图书馆", sub: "借阅与续借（门户直达）")
                            .onTapGesture {
                                open("图书馆", "https://ehall.jsbc.edu.cn/qljfwapp/sys/lwPsTsgApp/*default/index.do#/wgh")
                            }
                    }
                }
                .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("快递").font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                            .padding(.top, 10).padding(.bottom, 4)
                        HStack(spacing: 8) {
                            shipButton("菜鸟") { openApp("cainiao://", fallback: "https://m.cainiao.com") }
                            shipButton("淘宝") { openApp("taobao://", fallback: "https://m.taobao.com") }
                            shipButton("拼多多") { openApp("pinduoduo://", fallback: "https://mobile.yangkeduo.com") }
                        }
                        .padding(.bottom, 10)
                    }
                }
                .padding(.horizontal, 16)
            }
            .padding(.bottom, 20)
        }
        .background(Color.tguBg)
        .sheet(isPresented: $showWeb) {
            WebSheet(title: webTitle, urlString: webURL)
        }
    }

    private func shipButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).font(.system(size: 13, weight: .semibold))
                .foregroundColor(.tguBlue)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .background(Color.tguBlueSoft)
                .cornerRadius(12)
        }
        .buttonStyle(.plain)
    }

    private func open(_ title: String, _ url: String) {
        webTitle = title
        webURL = url
        showWeb = true
    }

    private func openApp(_ scheme: String, fallback: String) {
        if let u = URL(string: scheme), UIApplication.shared.canOpenURL(u) {
            UIApplication.shared.open(u)
        } else if let u = URL(string: fallback) {
            UIApplication.shared.open(u)
        }
    }
}
