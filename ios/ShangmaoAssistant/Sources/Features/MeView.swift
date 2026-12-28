import SwiftUI
import PhotosUI

struct MeView: View {
    enum Panel: String,Identifiable {
        case login,profile,grades,stats,settings,report,leave,hub
        var id: String { rawValue }
    }
    @EnvironmentObject var model: AppModel
    @AppStorage("nick") var nick = ""
    @AppStorage("profileImage") var image = Data()
    @AppStorage("lastSync") var sync = ""
    @State private var panel: Panel?
    @State private var rename = false
    @State private var draft = ""
    @State private var message = ""
    @State private var alert = false
    private var version: String { Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "" }
    var body: some View {
        ScrollView {
            VStack(alignment:.leading,spacing: 14) {
                Text("我的").font(.largeTitle.bold())
                TguCard { HStack(spacing:14) {
                    Image(uiImage: UIImage(data:image) ?? UIImage(named:"school_crest") ?? UIImage())
                        .resizable().scaledToFill().frame(width:60,height:60).clipShape(Circle())
                    VStack(alignment:.leading,spacing:3) {
                        Text(nick.isEmpty ? "还没起名字" : nick).font(.system(size:21,weight:.bold))
                        Text("江苏商贸职业学院").font(.system(size:12.5)).foregroundColor(.tguSub)
                    }
                    Spacer()
                    Button("设置") { panel = .settings }
                } }
                section("课程与同步") {
                    row("✏️","改名字","当前：" + nick) { draft = nick; rename = true }
                    row("🖼️","换 Logo","只改这里的头像（默认校徽）") { panel = .profile }
                    row("🔄","同步课表",sync.isEmpty ? "登录教务并获取课表" : sync) { panel = .login }
                }
                section("学业与成绩") {
                    row("📊","学业统计","学期进度 · 周课时 · 考试周") { panel = .stats }
                    row("🎓","成绩与绩点","手动录入与加权计算") { panel = .grades }
                }
                section("校园服务") {
                    row("📅","今日校园请假","申请 · 记录 · 查看分享假条") { panel = .leave }.accessibilityIdentifier("campus.leave")
                    row("📮","公告与反馈","上传日志 · 手机控制台") { panel = .hub }.accessibilityIdentifier("campus.hub")
                }
                section("外观与数据") {
                    row("⚙️","设置","学期 · 课表数据 · 欢迎页") { panel = .settings }
                    row("🔔","通知与权限","在系统设置中管理提醒和相机权限") {
                        if let url = URL(string:UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                    }
                    row("🐞","向开发者报告问题","预览并分享不含账号的设备信息") { panel = .report }
                    row("⬆️","检查更新","当前 v"+version) { checkUpdate() }
                    row("ℹ️","关于商贸助手","v"+version) { message = "商贸助手 v"+version+"\n江苏商贸职业学院"; alert = true }
                }
            }.padding(.horizontal,18).padding(.top,22).padding(.bottom,30)
        }
        .sheet(item:$panel) { item in
            switch item {
            case .login: LoginScreen(syncOnOpen:true)
            case .settings: SettingsView()
            case .profile: AvatarPicker(data:$image)
            case .stats: AcademicStats()
            case .grades: GradeBook()
            case .leave: CampusHub(leave:true)
            case .hub: CampusHub(leave:false)
            case .report: ReportShare(text:"商贸助手 v\(version) · iOS \(UIDevice.current.systemVersion)\n问题描述：")
            }
        }
        .alert("改名字",isPresented:$rename) {
            TextField("昵称",text:$draft)
            Button("保存") { let n = draft.trimmingCharacters(in:.whitespacesAndNewlines); if !n.isEmpty { nick = n } }
            Button("取消",role:.cancel) {}
        }
        .alert("商贸助手",isPresented:$alert) { Button("好") {} } message: { Text(message) }
    }
    private func section<Content:View>(_ name:String,@ViewBuilder content: () -> Content) -> some View {
        VStack(alignment:.leading,spacing:8) {
            Text(name).font(.system(size:13,weight:.bold)).foregroundColor(.tguSub)
            TguCard { VStack(spacing: 0) { content() } }
        }
    }
    private func row(_ icon:String,_ title:String,_ sub:String,_ action:@escaping () -> Void) -> some View {
        Button(action:action) { TguRow(icon:icon,title:title,sub:sub) }.buttonStyle(.plain)
    }
    private func checkUpdate() {
        guard let url = URL(string:"https://api.github.com/repos/xinxinyy735/shangmao2/releases?per_page=10") else { return }
        URLSession.shared.dataTask(with:url) { data,_,_ in
            let list = (try? JSONSerialization.jsonObject(with:data ?? Data())) as? [[String:Any]]
            let latest = list?.first { ($0["draft"] as? Bool) != true }
            let tag = latest?["tag_name"] as? String
            DispatchQueue.main.async {
                message = tag.map { "最近发布：\($0)\n当前版本：v\(version)" } ?? "暂时未获取到版本信息"
                alert = true
            }
        }.resume()
    }
}

private struct ReportShare: UIViewControllerRepresentable {
    let text:String
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems:[text],applicationActivities:nil)
    }
    func updateUIViewController(_ uiViewController:UIActivityViewController,context:Context) {}
}

private struct AvatarPicker: UIViewControllerRepresentable {
    @Binding var data:Data
    func makeCoordinator() -> Coordinator { Coordinator(data:$data) }
    func makeUIViewController(context:Context) -> PHPickerViewController {
        var config = PHPickerConfiguration()
        config.filter = .images
        let picker = PHPickerViewController(configuration:config)
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ uiViewController:PHPickerViewController,context:Context) {}
    final class Coordinator: NSObject,PHPickerViewControllerDelegate {
        let data: Binding<Data>
        init(data:Binding<Data>) { self.data = data }
        func picker(_ picker:PHPickerViewController,didFinishPicking results:[PHPickerResult]) {
            picker.dismiss(animated:true)
            results.first?.itemProvider.loadObject(ofClass:UIImage.self) { object,_ in
                guard let photo = object as? UIImage else { return }
                let side = min(photo.size.width,photo.size.height)
                let size = CGSize(width:180,height:180)
                let cropped = UIGraphicsImageRenderer(size:size).image { _ in
                    let w = photo.size.width*180/side, h = photo.size.height*180/side
                    photo.draw(in:CGRect(x:(180-w)/2,y:(180-h)/2,width:w,height:h))
                }
                if let bytes = cropped.jpegData(compressionQuality:0.85) {
                    DispatchQueue.main.async { self.data.wrappedValue = bytes }
                }
            }
        }
    }
}
