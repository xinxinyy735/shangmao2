import SwiftUI
import SafariServices
import ShangmaoCore

struct LifeRepairCard: View {
    private enum Panel: Int, Identifiable {
        case apply, progress
        var id: Int { rawValue }
    }
    @State private var panel: Panel?

    var body: some View {
        TguCard {
            VStack(alignment: .leading, spacing: 12) {
                Label("我的报修", systemImage: "wrench.and.screwdriver.fill")
                    .font(.system(size: 16, weight: .bold)).foregroundColor(.tguBlue)
                HStack(spacing: 10) {
                    LifeCardAction("申请报修", "plus.circle", false) { panel = .apply }
                    LifeCardAction("报修进度", "clock", true) { panel = .progress }
                }
            }
        }
        .sheet(item: $panel) { target in
            switch target {
            case .apply:
                if let url = PortalApi.shared.repairFormURL {
                    RepairForm(url: url).ignoresSafeArea()
                } else {
                    Text("无法打开学校报修页面")
                }
            case .progress:
                RepairProgress()
            }
        }
    }
}

private struct RepairForm: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> SFSafariViewController {
        let browser = SFSafariViewController(url: url)
        browser.dismissButtonStyle = .close
        browser.preferredControlTintColor = UIColor(Color.tguBlue)
        return browser
    }
    func updateUIViewController(_ controller: SFSafariViewController, context: Context) {}
}

private struct RepairProgress: View {
    @Environment(\.dismiss) private var dismiss
    @State private var loading = false
    @State private var records: [RepairRecord] = []
    @State private var message = ""

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if loading {
                        ProgressView("正在查询报修进度…").frame(maxWidth: .infinity)
                    } else if !message.isEmpty {
                        Text(message).foregroundColor(.tguSub).frame(maxWidth: .infinity)
                    } else {
                        ForEach(records.indices, id: \.self) { index in
                            let record = records[index]
                            TguCard {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text(record.status).font(.headline).foregroundColor(.tguBlue)
                                    let summary = [record.category, record.location].filter { !$0.isEmpty }
                                    if !summary.isEmpty { Text(summary.joined(separator: " · ")) }
                                    if !record.detail.isEmpty { Text(record.detail).font(.subheadline) }
                                    if !record.date.isEmpty { Text(record.date).font(.footnote).foregroundColor(.tguSub) }
                                }.foregroundColor(.tguInk)
                            }
                        }
                    }
                }.padding(18)
            }
            .background(Color.tguBg)
            .navigationTitle("报修进度").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { Button("关闭") { dismiss() } }
                ToolbarItem(placement: .navigationBarTrailing) { Button("刷新", action: refresh).disabled(loading) }
            }
        }
        .navigationViewStyle(.stack)
        .onAppear(perform: refresh)
    }

    private func refresh() {
        guard !loading else { return }
        let credentials = Creds()
        let user = credentials.user(realm: .portal)
        let password = credentials.pass(realm: .portal)
        records = []
        guard !user.isEmpty, !password.isEmpty else {
            message = "请先在「我的」登录融合门户。"
            return
        }
        loading = true
        DispatchQueue.global(qos: .userInitiated).async {
            let result = Result { () throws -> [RepairRecord] in
                let api = try PortalApi.signedInPortal(user: user, pass: password)
                return try api.repairList(userId: user)
            }
            DispatchQueue.main.async {
                loading = false
                guard Creds().user(realm: .portal) == user else {
                    message = "当前账号已更换，请刷新。"
                    return
                }
                switch result {
                case .success(let list):
                    records = list
                    message = list.isEmpty ? "暂无报修记录" : ""
                case .failure:
                    message = "暂时无法读取报修进度，请刷新重试。"
                }
            }
        }
    }
}
