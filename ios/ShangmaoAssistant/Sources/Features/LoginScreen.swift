import SwiftUI
import UIKit
import ShangmaoCore

/// 教务登录：纯接口登录（CAS 纯 HTTP → ehall → jsxsd 课表），不再用 WKWebView / HTML 页面
struct LoginScreen: View {
    var syncOnOpen = false
    @State private var started = false
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var user = ""
    @State private var pass = ""
    @State private var busy = false
    @State private var msg = ""
    @State private var authenticated = false
    @State private var settings = false
    @AppStorage("syncTerm") private var term = "2026-2027-1"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("教务登录（接口）")
                    .font(.system(size: 26, weight: .bold))
                Text("直连学校接口，不打开网页")
                    .font(.system(size: 13))
                    .foregroundColor(.secondary)

                Button { settings = true } label: {
                    Label("设置 · 教务学期 " + term,systemImage:"gearshape")
                }
                TextField("学工号", text: $user)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .padding(14)
                    .background(Color.white)
                    .cornerRadius(16)
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.black.opacity(0.08), lineWidth: 1))

                SecureField("密码", text: $pass)
                    .textContentType(.password)
                    .padding(14)
                    .background(Color.white)
                    .cornerRadius(16)
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.black.opacity(0.08), lineWidth: 1))

                if !msg.isEmpty {
                    Text(msg).font(.system(size: 13)).foregroundColor(.red)
                }

                Button {
                    go()
                } label: {
                    HStack {
                        Spacer()
                        if busy { ProgressView().tint(.white) }
                        Text(busy ? (authenticated ? "正在获取课表…" : "正在登录…") : authenticated ? "重新同步课表" : "登录并同步课表")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundColor(.white)
                        Spacer()
                    }
                    .padding(.vertical, 15)
                    .background(Color.tguBlue)
                    .cornerRadius(26)
                }
                .disabled(busy)

                Text("账号密码仅保存在本机（Keychain），登录成功后直接通过接口拉取课表。")
                    .font(.system(size: 12))
                    .foregroundColor(.secondary)
                Button {
                    UserDefaults.standard.set(true, forKey: "firstLoginDone")
                    dismiss()
                } label: {
                    Text(authenticated ? "保留登录，先进入首页" : "先逛逛，稍后在「我的」里登录")
                        .font(.system(size: 13))
                        .foregroundColor(.secondary)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
                .padding(.top, 6)
            }
            .padding(22)
        }
        .disabled(busy).interactiveDismissDisabled(busy)
        .background(Color.tguBg.ignoresSafeArea())
        .sheet(isPresented:$settings) { SettingsView() }
        .onAppear {
            guard !started else { return }
            started = true
            if user.isEmpty { user = model.creds.user(realm: .portal) }
            if pass.isEmpty { pass = model.creds.pass(realm: .portal) }
            if syncOnOpen && !user.isEmpty && !pass.isEmpty { go() }
        }
    }

    private func go() {
        let u = user.trimmingCharacters(in: .whitespacesAndNewlines)
        if u.isEmpty || pass.isEmpty { msg = "先填学工号和密码"; return }
        msg = ""
        busy = true
        let p = pass
        let requestedTerm = term
        authenticated = false

        DispatchQueue.global(qos: .userInitiated).async {
            do {
                let api = PortalApi(forTimetable:true)
                let who = try api.login(user: u, pass: p)
                guard !who.isEmpty else {
                    DispatchQueue.main.async {
                        busy = false
                        msg = "未获取到登录身份，请检查学校认证状态后重试。"
                    }
                    return
                }
                model.creds.save(realm: .portal, user: u, pass: p)
                DispatchQueue.main.async { authenticated = true }
                let html: String
                do { html = try api.timetableHtml(term:requestedTerm) }
                catch {
                    DispatchQueue.main.async {
                        busy = false
                        msg = "登录成功，" + error.localizedDescription + " 原课表已保留。"
                    }
                    return
                }
                let json = TimetableParser().coursesJSON(html:html)
                let courses = Course.parse(json:json)
                guard !courses.isEmpty else {
                    DispatchQueue.main.async {
                        busy = false
                        msg = "已获取 \(requestedTerm) 课表页，但未识别到课程。请核对学期，原课表已保留。"
                    }
                    return
                }
                DispatchQueue.main.async {
                    model.apply(json: json)
                    if !courses.contains(where:{ $0.active(in:model.week) }),
                       let first = (1...AppModel.total).first(where:{ week in courses.contains { $0.active(in:week) } }) {
                        model.setWeek(first)
                    }
                    Reminders.reschedule(courses: model.courses)
                    UserDefaults.standard.set("已同步 " + AppModel.todayText(),forKey:"lastSync")
                    UserDefaults.standard.set(true, forKey: "firstLoginDone")
                    busy = false
                    dismiss()
                }
            } catch {
                DispatchQueue.main.async {
                    busy = false
                    msg = "登录失败：\(error.localizedDescription)"
                }
            }
        }
    }
}
