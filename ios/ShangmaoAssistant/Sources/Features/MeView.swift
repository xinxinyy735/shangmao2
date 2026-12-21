import SwiftUI
import UIKit

struct MeView: View {
    @EnvironmentObject var model: AppModel
    @State private var showLogin = false
    @State private var user = ""
    @State private var pass = ""
    @State private var tip = ""
    @State private var showSettings = false
    @State private var showUpdate = false
    @AppStorage("nick") private var nick = ""
    @State private var showRename = false
    @State private var nameDraft = ""
    @State private var updateText = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .top) {
                    TguPageHeader(title: "我的", sub: "江苏商贸职业学院")
                    Spacer()
                    Button("设置") { showSettings = true }
                        .foregroundColor(.tguBlue)
                        .padding(.top, 18)
                }
                .padding(.horizontal, 18)

                TguCard {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("教务账号").font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                            .padding(.top, 10)
                        TextField("学号 / 工号", text: $user)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .textFieldStyle(.roundedBorder)
                        SecureField("密码", text: $pass)
                            .textFieldStyle(.roundedBorder)
                        Button {
                            let u = user.trimmingCharacters(in: .whitespaces)
                            if u.isEmpty || pass.isEmpty { return }
                            model.creds.save(realm: .portal, user: u, pass: pass)
                            showLogin = true
                        } label: {
                            Text("登录并同步课表")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                                .background(Color.tguBlue)
                                .cornerRadius(14)
                        }
                        .buttonStyle(.plain)
                        .padding(.bottom, 12)
                    }
                }
                .padding(.horizontal, 18)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        TguRow(icon: "🗓", title: "当前第 \(model.week) 周", sub: "点右侧按钮调整")
                        HStack {
                            Button("-") { model.setWeek(model.week - 1) }
                                .foregroundColor(.tguBlue)
                            Spacer()
                            Button("+") { model.setWeek(model.week + 1) }
                                .foregroundColor(.tguBlue)
                        }
                        TguRow(icon: "✏️", title: "改名字", sub: nick.isEmpty ? "还没设置" : "当前：\(nick)")
                            .onTapGesture { nameDraft = nick; showRename = true }
                        TguRow(icon: "📤", title: "导出课表", sub: "复制到剪贴板")
                            .onTapGesture {
                                UIPasteboard.general.string = model.exportJSON()
                                tip = "已复制到剪贴板"
                            }
                        TguRow(icon: "📥", title: "导入课表", sub: "从剪贴板")
                            .onTapGesture {
                                let text = UIPasteboard.general.string ?? ""
                                tip = model.importJSON(text) ? "已导入课表" : "剪贴板里没有可用的课表 JSON"
                            }
                        TguRow(icon: "🔔", title: "提醒设置", sub: "系统通知")
                            .onTapGesture {
                                if let url = URL(string: UIApplication.openSettingsURLString) {
                                    UIApplication.shared.open(url)
                                }
                            }
                        TguRow(icon: "🧹", title: "清空课表", sub: "只清本机已保存的课表")
                            .onTapGesture { model.clearCourses() }
                        TguRow(icon: "⬆️", title: "检查更新", sub: "从 GitHub 拉最新版本")
                            .onTapGesture { checkUpdate() }
                        if !tip.isEmpty {
                            Text(tip).font(.system(size: 12)).foregroundColor(.tguSub).padding(.bottom, 8)
                        }
                    }
                    .padding(.bottom, 4)
                }
                .padding(.horizontal, 18)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("关于").font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                            .padding(.top, 10)
                        TguRow(icon: "📅", title: "学期", sub: "2026-2027 学年 第 1 学期 · 开学 2026-09-07 · 共 18 周")
                        TguRow(icon: "ℹ️", title: "版本",
                               sub: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")
                        Link("开源地址：github.com/xinxinyy735/shangmao2",
                             destination: URL(string: "https://github.com/xinxinyy735/shangmao2")!)
                            .font(.system(size: 13))
                            .padding(.vertical, 10)
                    }
                    .padding(.bottom, 4)
                }
                .padding(.horizontal, 18)
            }
            .padding(.bottom, 30)
        }
        .background(Color.tguBg)
        .onAppear {
            user = model.creds.user(realm: .portal)
            pass = model.creds.pass(realm: .portal)
        }
        .sheet(isPresented: $showLogin) {
            LoginScreen().environmentObject(model)
        }
        .sheet(isPresented: $showSettings) {
            SettingsView().environmentObject(model)
        }
        .sheet(isPresented: $showRename) {
            VStack(alignment: .leading, spacing: 14) {
                Text("改名字").font(.system(size: 20, weight: .bold)).foregroundColor(.tguInk)
                Text("课表页会这样跟你打招呼：「早上好，小明同学」")
                    .font(.system(size: 12.5)).foregroundColor(.tguSub)
                TextField("比如：小明", text: $nameDraft)
                    .textFieldStyle(.roundedBorder)
                Button {
                    let v = nameDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !v.isEmpty { nick = v }
                    showRename = false
                } label: {
                    Text("保存").font(.system(size: 15, weight: .semibold)).foregroundColor(.white)
                        .frame(maxWidth: .infinity).padding(.vertical, 11)
                        .background(Color.tguBlue).cornerRadius(14)
                }
                .buttonStyle(.plain)
                Button("关闭") { showRename = false }.foregroundColor(.tguSub)
                Spacer()
            }
            .padding(22)
            .background(Color.tguBg)
        }
        .alert("检查更新", isPresented: $showUpdate) {
            Button("好", role: .cancel) { }
        } message: { Text(updateText) }
    }

    private func checkUpdate() {
        guard let url = URL(string: "https://api.github.com/repos/xinxinyy735/shangmao2/releases/latest") else { return }
        var req = URLRequest(url: url)
        req.setValue("shangmao2", forHTTPHeaderField: "User-Agent")
        updateText = "正在检查更新…"
        showUpdate = true
        URLSession.shared.dataTask(with: req) { data, _, _ in
            var text = "没连上 GitHub，稍后再试"
            if let d = data, let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                let tag = o["tag_name"] as? String ?? ""
                let name = o["name"] as? String ?? ""
                if !tag.isEmpty { text = "最新版本：\(tag)\n\(name)" }
            }
            DispatchQueue.main.async { updateText = text }
        }.resume()
    }
}
