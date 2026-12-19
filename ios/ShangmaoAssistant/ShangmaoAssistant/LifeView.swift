import SwiftUI
import UIKit

struct LifeView: View {
    @State private var webTitle = ""
    @State private var webURL = ""
    @State private var showWeb = false
    @State private var dormText = ""
    @State private var showDormAlert = false
    @State private var cardText = ""
    @State private var showCardAlert = false

    private let portal = "https://portal.casb.jsbc.edu.cn:5443/"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "生活", sub: "宿舍 · 洗衣 · 校园 · 快递")
                    .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        TguRow(icon: "🧹", title: "宿舍卫生", sub: "接口获取")
                            .onTapGesture { fetchDorm() }
                        TguRow(icon: "🧺", title: "洗衣（胖乖）", sub: "扫码洗衣下一版接入")
                        TguRow(icon: "💳", title: "一卡通", sub: "余额与消费（接口）")
                            .onTapGesture { fetchOnecard() }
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
        .alert("宿舍卫生", isPresented: $showDormAlert) {
            Button("好", role: .cancel) { }
        } message: { Text(dormText) }
        .alert("一卡通", isPresented: $showCardAlert) {
            Button("好", role: .cancel) { }
        } message: { Text(cardText) }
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

    private func fetchDorm() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        if u.isEmpty || p.isEmpty {
            dormText = "先在「我的」登录教务账号"
            showDormAlert = true
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: p)
                let rows = PortalApi.shared.dormList()
                let top = rows.prefix(5).map { r -> String in
                    let room = "\(r["SSLMC"] as? String ?? "")-\(r["FJH"] as? String ?? "")"
                    let score = r["FS"] as? Double ?? 0
                    let date = r["JCRQ"] as? String ?? ""
                    return "\(room)  \(Int(score)) 分  \(date)"
                }.joined(separator: "\n")
                DispatchQueue.main.async {
                    dormText = rows.isEmpty ? "暂无宿舍卫生记录" : "最新 \(rows.count) 条：\n" + top
                    showDormAlert = true
                }
            } catch {
                DispatchQueue.main.async {
                    dormText = "接口失败：\(error.localizedDescription)"
                    showDormAlert = true
                }
            }
        }
    }

    private func fetchOnecard() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        if u.isEmpty || p.isEmpty {
            cardText = "先在「我的」登录教务账号"
            showCardAlert = true
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: p)
                let sum = PortalApi.shared.onecardSummary(from: "2026-12-01", to: "2026-12-31")
                let recs = sum["records"] as? [[String: Any]] ?? []
                let income = sum["income"] as? Double ?? 0
                let expenses = sum["expenses"] as? Double ?? 0
                var lines: [String] = []
                lines.append("当月收入 \(String(format: "%.2f", income / 100)) 元 · 支出 \(String(format: "%.2f", expenses / 100)) 元")
                if let r0 = recs.first {
                    let bal = r0["cardBalance"] as? Double ?? 0
                    lines.append("最近余额 \(String(format: "%.2f", bal / 100)) 元")
                }
                for r in recs.prefix(6) {
                    let date = r["jndatetimeStr"] as? String ?? ""
                    let type = r["turnoverType"] as? String ?? ""
                    let amt = (r["tranamt"] as? Double ?? 0) / 100
                    let note = r["resume"] as? String ?? ""
                    lines.append("\(date) \(type) \(String(format: "%.2f", amt)) 元 | \(note)")
                }
                DispatchQueue.main.async {
                    cardText = lines.joined(separator: "\n")
                    showCardAlert = true
                }
            } catch {
                DispatchQueue.main.async {
                    cardText = "接口失败：\(error.localizedDescription)"
                    showCardAlert = true
                }
            }
        }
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
