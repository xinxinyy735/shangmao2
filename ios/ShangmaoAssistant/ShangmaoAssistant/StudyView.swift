import SwiftUI

struct StudyView: View {
    @State private var user = CxClient.shared.user
    @State private var pass = CxClient.shared.pass
    @State private var status = ""
    @State private var courses: [CxCourse] = []
    @State private var busy = false
    @State private var showWeb = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "学习", sub: "学习通 · 课程与通知")
                    .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 10) {
                        Button("打开学习通网页") { showWeb = true }
                            .foregroundColor(.tguBlue)

                        TextField("手机号 / 账号", text: $user)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .textFieldStyle(.roundedBorder)
                        SecureField("密码", text: $pass)
                            .textFieldStyle(.roundedBorder)
                        HStack {
                            Button("登录") { Task { await doLogin() } }.disabled(busy)
                                .foregroundColor(.tguBlue)
                            Spacer()
                            Button("刷新课程") { Task { await refresh() } }.disabled(busy)
                                .foregroundColor(.tguBlue)
                        }
                        if !status.isEmpty {
                            Text(status).font(.system(size: 12)).foregroundColor(.tguSub)
                        }
                    }
                    .padding(.vertical, 12)
                }
                .padding(.horizontal, 16)

                if !courses.isEmpty {
                    TguCard {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("我的课程（\(courses.count)）")
                                .font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                            ForEach(courses) { c in
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(c.name).font(.system(size: 14.5, weight: .semibold)).foregroundColor(.tguInk)
                                    if !c.teacher.isEmpty {
                                        Text(c.teacher).font(.system(size: 11.5)).foregroundColor(.tguSub)
                                    }
                                }
                            }
                        }
                        .padding(.vertical, 12)
                    }
                    .padding(.horizontal, 16)
                }
            }
            .padding(.bottom, 20)
        }
        .background(Color.tguBg)
        .sheet(isPresented: $showWeb) {
            WebSheet(title: "学习通", urlString: "https://v8.chaoxing.com/")
        }
    }

    private func doLogin() async {
        let u = user.trimmingCharacters(in: .whitespaces)
        if u.isEmpty || pass.isEmpty { status = "先填账号和密码"; return }
        busy = true
        status = "登录中…"
        let r = await CxClient.shared.login(account: u, password: pass)
        if r.ok {
            let list = await CxClient.shared.courses()
            courses = list
            status = "登录成功" + (list.isEmpty ? "" : " · 课程 \(list.count) 门")
        } else {
            status = r.msg
        }
        busy = false
    }

    private func refresh() async {
        busy = true
        status = "刷新中…"
        let list = await CxClient.shared.courses()
        courses = list
        status = "已刷新：课程 \(list.count) 门"
        busy = false
    }
}
