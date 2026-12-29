import SwiftUI
import CryptoKit
import WebKit

struct CampusHub: View {
    let leave: Bool
    @Environment(\.dismiss) private var dismiss
    @State private var share = ""
    @State private var code = CampusNotice.code
    @State private var status = ""
    private let school = "https://fdm.jsbc.edu.cn/wec-counselor-leave-new-apps/stu/"
    private var detail: URL? {
        guard let parts = URLComponents(string:share.trimmingCharacters(in:.whitespacesAndNewlines)),
              parts.scheme == "https", parts.host == "fdm.jsbc.edu.cn", parts.user == nil,
              parts.password == nil, parts.port == nil,
              parts.path == "/wec-counselor-leave-new-apps/stu/share/index.html",
              let items = parts.queryItems,
              let id = items.first(where:{$0.name == "leaveId"})?.value,
              let type = items.first(where:{$0.name == "typeWid"})?.value,
              id.range(of:"^[a-fA-F0-9]{32}$",options:.regularExpression) != nil,
              type.range(of:"^[0-9]{1,16}$",options:.regularExpression) != nil else { return nil }
        return URL(string:school+"share/index.html?typeWid=\(type)&leaveId=\(id)&channel=#/leaveDetail")
    }
    var body: some View {
        NavigationView {
            Form {
                if leave {
                    Section(header:Text("辅导猫 · 江苏商贸职业学院"),footer:Text("在学校页面登录、申请和查询进度。若提示仅限客户端，请在今日校园内搜索“请假”。以校方审批记录为准。")) {
                        Link("申请请假与查询记录",destination:URL(string:school+"home/index.html")!)
                        Link("学校服务大厅",destination:URL(string:"https://ehall.jsbc.edu.cn/")!)
                    }
                    Section(header:Text("查看分享的假条"),footer:Text("只在学校网站打开，本应用不保存链接。")) {
                        TextField("粘贴本校今日校园请假分享链接",text:$share).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        if let url = detail { Link("打开校方请假详情",destination:url) }
                        else if !share.isEmpty { Text("请检查链接中的学校域名和请假编号").foregroundColor(.red) }
                    }
                } else {
                    Section(header:Text("连接服务"),footer:Text("只使用可信管理员提供的连接码。连接后将定期获取公告，提交反馈前可自行选择日志。")) {
                        SecureField("https://域名#连接密钥",text:$code).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Button("保存并检查公告") {
                            let value = code.trimmingCharacters(in:.whitespacesAndNewlines)
                            guard CampusNotice.config(value) != nil else { status = "连接码格式错误"; return }
                            code = value
                            UserDefaults.standard.set(value,forKey:"campus.connection")
                            status = "正在检查…"
                            CampusNotice.check(force:true) { status = $0 }
                        }
                        if !status.isEmpty { Text(status).font(.footnote) }
                    }
                    if let (base,_) = CampusNotice.config(CampusNotice.code), code == CampusNotice.code {
                        Section(header:Text(base.host ?? "")) {
                            NavigationLink("上传反馈与日志",destination:CampusConsolePage(url:base.appendingPathComponent("feedback"),title:"上传反馈与日志"))
                                .accessibilityIdentifier("campus.feedback")
                            NavigationLink("手机控制台 · 发布公告与审查日志",destination:CampusConsolePage(url:base.appendingPathComponent("admin"),title:"手机控制台"))
                                .accessibilityIdentifier("campus.admin")
                            Button("断开服务",role:.destructive) { UserDefaults.standard.removeObject(forKey:"campus.connection"); code = ""; status = "已断开" }
                        }
                    }
                }
            }.navigationTitle(leave ? "今日校园请假" : "公告与反馈")
            .toolbar { ToolbarItem(placement:.confirmationAction) { Button("完成") { dismiss() }.accessibilityIdentifier("campus.close") } }
        }.navigationViewStyle(.stack)
    }
}

private struct CampusConsolePage: View {
    let url: URL
    let title: String
    @Environment(\.dismiss) private var dismiss
    @State private var failed = false
    @State private var reload = 0

    var body: some View {
        VStack(spacing:0) {
            Text(url.host ?? "").font(.footnote).foregroundColor(.secondary).padding(8)
            if failed {
                Text("无法连接校园服务。请检查网络和服务证书。").multilineTextAlignment(.center).padding()
                Button("重新加载") { failed = false; reload += 1 }
                Spacer()
            } else {
                CampusConsoleWeb(url:url,onError:{failed = true}).id(reload)
            }
        }
        .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(true)
        .toolbar { ToolbarItem(placement:.navigationBarLeading) {
            Button("返回") { dismiss() }.accessibilityIdentifier("campus.console.back")
        } }
    }
}

private struct CampusConsoleWeb: UIViewRepresentable {
    let url: URL
    let onError: () -> Void

    func makeCoordinator() -> Delegate { Delegate(origin:url,onError:onError) }
    func makeUIView(context:Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.preferences.javaScriptCanOpenWindowsAutomatically = false
        let view = WKWebView(frame:.zero,configuration:config)
        view.navigationDelegate = context.coordinator
        view.load(URLRequest(url:url))
        return view
    }
    func updateUIView(_ view:WKWebView,context:Context) {}

    final class Delegate: NSObject, WKNavigationDelegate {
        let origin: URL
        let onError: () -> Void
        init(origin:URL,onError:@escaping () -> Void) { self.origin = origin; self.onError = onError }

        func webView(_ webView:WKWebView,decidePolicyFor action:WKNavigationAction,decisionHandler:@escaping (WKNavigationActionPolicy) -> Void) {
            let url = action.request.url
            let allowed = action.targetFrame?.isMainFrame == true && url?.scheme == "https" && url?.host == origin.host &&
                (url?.port ?? 443) == (origin.port ?? 443) && url?.user == nil && url?.password == nil
            decisionHandler(allowed ? .allow : .cancel)
            if !allowed && action.navigationType == .other { onError() }
        }
        func webView(_ webView:WKWebView,didFailProvisionalNavigation navigation:WKNavigation!,withError error:Error) { onError() }
        func webView(_ webView:WKWebView,didFail navigation:WKNavigation!,withError error:Error) { onError() }
    }
}

@MainActor enum CampusNotice {
    static var code: String { UserDefaults.standard.string(forKey:"campus.connection") ?? "" }
    static var foregroundWindow: UIWindow? {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .filter { $0.activationState == .foregroundActive }
            .flatMap { $0.windows }.first { $0.isKeyWindow }
    }
    static func config(_ s:String) -> (URL,Data)? {
        let p = s.components(separatedBy:"#")
        guard p.count == 2, let base = URL(string:p[0]), base.scheme == "https", base.host != nil,
              base.user == nil, base.password == nil, base.query == nil, base.path.isEmpty || base.path == "/",
              let key = Data(base64Encoded:p[1]),key.count == 32 else { return nil }
        return (base,key)
    }
    struct Notice: Decodable { let id,title,body,frequency,button,link:String; let until:Int }
    static var busy = false
    static var last = Date.distantPast
    static func check(force:Bool = false, done:@escaping (String)->Void = { _ in }) {
        let current = code
        guard let (url,key) = config(current), !busy, force || Date().timeIntervalSince(last) >= 55 else { done("稍后重试"); return }
        busy = true; last = Date()
        Task { @MainActor in
            defer { busy = false }
            do {
                let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "0"
                let request = URLRequest(url:URL(string:"/notice?platform=ios&version="+build,relativeTo:url)!.absoluteURL,cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:10)
                let (data,response) = try await URLSession.shared.data(for:request)
                guard current == code, let http = response as? HTTPURLResponse, http.url == request.url else { done("服务地址已变化"); return }
                if http.statusCode == 204 { done("暂无公告"); return }
                guard http.statusCode == 200, data.count < 32768 else { done("服务异常"); return }
                let bytes = try AES.GCM.open(AES.GCM.SealedBox(combined:data),using:SymmetricKey(data:key))
                let n = try JSONDecoder().decode(Notice.self,from:bytes)
                let now = Int(Date().timeIntervalSince1970)
                let stamp = n.id + (n.frequency == "daily" ? "-\((now+28800)/86400)" : "")
                let prefs = UserDefaults.standard
                guard now < n.until, force || stamp != prefs.string(forKey:"campus.seen") else { done("暂无新公告"); return }
                guard UIApplication.shared.applicationState == .active,
                      var vc = foregroundWindow?.rootViewController else { done("请回到前台"); return }
                while let presented = vc.presentedViewController { vc = presented }
                guard !(vc is UIAlertController), !vc.isBeingDismissed, force || vc.presentingViewController == nil else { done("稍后重试"); return }
                let alert = UIAlertController(title:n.title,message:n.body,preferredStyle:.alert)
                alert.addAction(UIAlertAction(title:"知道了",style:.cancel))
                if let link = URL(string:n.link), link.scheme == "https", let host = link.host {
                    alert.addAction(UIAlertAction(title:n.button+" · "+host,style:.default) { _ in UIApplication.shared.open(link) })
                }
                vc.present(alert,animated:true) { prefs.set(stamp,forKey:"campus.seen") }
                done("已收到公告")
            } catch { done("请检查网络、域名或连接密钥") }
        }
    }
}
