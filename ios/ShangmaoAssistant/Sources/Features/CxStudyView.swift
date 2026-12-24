import SwiftUI
import WebKit

private struct CxItem: Decodable {
    struct Counts: Decodable { let done, total: Int }
    let name, teacher, url: String
    let progress: Counts?
    var classHome: String? = nil
    var examList: String? = nil
    var activities: String?
    let uid: String?
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decode(String.self, forKey: .name)
        teacher = try c.decodeIfPresent(String.self, forKey: .teacher) ?? ""
        url = try c.decodeIfPresent(String.self, forKey: .url) ?? ""
        progress = try c.decodeIfPresent(Counts.self, forKey: .progress)
        classHome = try c.decodeIfPresent(String.self, forKey: .classHome)
        examList = try c.decodeIfPresent(String.self, forKey: .examList)
        activities = try c.decodeIfPresent(String.self, forKey: .activities)
        uid = try c.decodeIfPresent(String.self, forKey: .uid)
    }
    init(name:String, teacher:String, url:String, progress:Counts?, activities:String?, uid:String?) {
        self.name = name; self.teacher = teacher; self.url = url
        self.progress = progress; self.activities = activities; self.uid = uid
    }
    private enum CodingKeys: String, CodingKey { case name, teacher, url, progress, activities, uid, classHome, examList }
}

private final class CxSession: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler {
    // Only the interactive browser is mounted. JSON never enters its navigation history.
    @Published private(set) var web: WKWebView = {
        let v = WKWebView()
        v.customUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        return v
    }()
    private var reader: WKWebView?
    @Published private(set) var attendance: CxItem?
    let home = "https://v8.chaoxing.com/"
    let notices = "https://notice.chaoxing.com/pc/notice/myNotice"
    private let list = "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1"
    @Published var courses = [CxItem]()
    @Published var status = ""
    @Published var browsing = false
    @Published var busy = false
    @Published var chapters = ""
    private var generation = 0
    private var pending: WKNavigation?

    private var checkingNotices = false
    private var menu = ""
    private var timeout: DispatchWorkItem?

    /// 学习通页面与数据读取共用同一个 Cookie 存储，避免 reader 读接口时未登录返回登录页。
    private let cookies = WKWebsiteDataStore.default()
    /// 任务引擎（cx-engine.js，参考用户提供的浏览器脚本算法）：日志/进度/结束、模块选项
    @Published var engineLogs = [String]()
    @Published var engineRunning = false
    @Published var enginePercent = 0
    @Published var enginePhase = ""
    var options: [String: Any] = ["video": true, "document": true, "work": false, "live": false,
                                  "autoSubmit": true, "vgqtlv": 85, "beisu": 1, "doAI": false,
                                  "doRenmu": false, "doNoMission": false, "chuangguan": false, "tkToken": ""]

    func enter(_ item:CxItem, module:CxModule) {
        if let course = attendance {
            var address = item.url
            if let uid = course.uid, !uid.isEmpty { address += "&uid=" + uid }
            open(address)
        } else if module == .attendance {
            var copy = item
            if (copy.activities ?? "").isEmpty { copy.activities = derivedActivities(item) }
            guard let address = copy.activities else { status = "缺少班级信息，请刷新课程。"; return }
            fetch(address,course:copy)
        } else {
            enterClass(item,module:module)
        }
    }

    /// 从课程 URL 的 courseid/clazzid 推出活动列表接口（cx-list 在缺少 activities 时也能落在这里）。
    private func derivedActivities(_ item: CxItem) -> String? {
        guard let comps = URLComponents(string: item.url) else { return nil }
        func value(_ names: [String]) -> String? {
            for n in names {
                if let q = comps.queryItems?.first(where: { $0.name.lowercased() == n })?.value, !q.isEmpty { return q }
            }
            return nil
        }
        guard let course = value(["courseid"]), let clazz = value(["clazzid", "classid"]) else { return nil }
        return "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist?fid=0&courseId=\(course)&classId=\(clazz)&showNotStartedActive=0"
    }

    func enterClass(_ item:CxItem, module:CxModule) {
        let address = module == .work ? item.classHome : module == .exam ? item.examList : item.url
        guard let url = address, !url.isEmpty else { status = "课程信息不完整，请刷新课程。"; return }
        open(url)
        if module != .exam && url != home { menu = module.rawValue }
    }

    func reloadActivities() {
        if let course = attendance, let url = course.activities { fetch(url,course:course) }
        else { refresh() }
    }

    private func nextRequest() {
        generation += 1
        timeout?.cancel()
        reader?.navigationDelegate = nil
        reader?.stopLoading()
        reader = nil
        pending = nil
        menu = ""
        status = ""
        chapters = ""
        busy = true
    }

    private func fetch(_ address:String, course:CxItem?) {
        guard let url = URL(string:address) else { return }
        nextRequest()
        web.navigationDelegate = nil
        web.stopLoading()
        browsing = false
        attendance = course
        courses = []
        let config = WKWebViewConfiguration()
        config.websiteDataStore = cookies
        let view = WKWebView(frame: .zero, configuration: config)
        view.customUserAgent = CxSession.desktopUA
        reader = view
        view.navigationDelegate = self
        pending = view.load(URLRequest(url:url,cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:25))
        let limit = DispatchWorkItem { [weak self, weak view] in
            guard let self = self, let view = view, self.reader === view else { return }
            self.finishRead(nil, error:"学习通响应超时，请刷新重试。")
        }
        timeout = limit
        DispatchQueue.main.asyncAfter(deadline:.now()+28, execute:limit)
    }

    private func finishRead(_ rows:[CxItem]?, error:String? = nil) {
        timeout?.cancel()
        reader?.navigationDelegate = nil
        reader?.stopLoading()
        reader = nil
        busy = false
        guard let rows = rows else {
            status = error ?? (attendance == nil ? "未取得课程，请登录学习通，完成验证后点「课程列表」。" : "未能取得签到活动，请刷新或进入课程查看。")
            return
        }
        courses = rows
        if let course = attendance {
            status = course.name + (rows.isEmpty ? " · 暂无进行中的签到" : " · \(rows.count) 个签到进行中")
        } else {
            status = rows.isEmpty ? "暂未找到课程，请确认已登录正确的学习通账号。" : "我的课程 · \(rows.count) 门"
        }
    }

    func selectedText(_ receive:@escaping (String)->Void) {
        evaluateMenu("selection",receive)
    }
    private func evaluateMenu(_ title:String,_ receive:@escaping (String)->Void) {
        let ticket = generation
        let source = script("cx-menu").replacingOccurrences(of:"__MODE__",with:"\""+title+"\"")
        web.evaluateJavaScript(source) { [weak self] value,_ in
            guard let self = self, self.generation == ticket else { return }
            receive(value as? String ?? "")
        }
    }
    func refresh() { fetch(list,course:nil) }
    /// 打开一个学通页面到交互式浏览器（签到详情 preSign 等）
    func openWeb(_ address: String) {
        open(address)
    }
    /// 交互浏览器 + 宿主桥（CX.request → WKWebView 内 fetch 带 Cookie 发起，CX.log / CX.progress / CX.done → 原生）
    /// 伪装成电脑端 Chrome（学习通手机网页版会拦截章节学习，桌面端才能正常显示任务点/视频）
    static let desktopUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private func makeWeb() -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = cookies
        let ucc = WKUserContentController()
        ucc.add(self, name: "cxBridge")
        // 在页面里把 CxEngine 的宿主桥接到 WKScriptMessageHandler：
        //   CX.request(JSON) → postMessage({op:'req',...}) → 原生用 web.fetch 请求（共享 Cookie），回包调用 window.CX_onResponse
        let shim = """
        (function(){ if (window.CX) return; window.CX = {
          request:function(json){
            var box = JSON.parse(json);
            try { window.webkit.messageHandlers.cxBridge.postMessage({op:'req', id:+(''+Date.now()), url:box.url, method:box.method||'GET', data:box.data||'', headers:box.headers||{}}); } catch(e){}
          },
          _pending:{},
          _respond:function(id, status, text){
            try { window.CX_onResponse(Number(status), String(text)); } catch(e){}
          },
          log:function(json){ try { window.webkit.messageHandlers.cxBridge.postMessage({op:'log', msg:json}); } catch(e){} },
          progress:function(json){ try { window.webkit.messageHandlers.cxBridge.postMessage({op:'progress', json:json}); } catch(e){} },
          done:function(json){ try { window.webkit.messageHandlers.cxBridge.postMessage({op:'done', json:json}); } catch(e){} },
          left:function(n){ try { window.webkit.messageHandlers.cxBridge.postMessage({op:'left', n:n}); } catch(e){} }
        }; })();
        """
        ucc.addUserScript(WKUserScript(source: shim, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        config.userContentController = ucc
        let view = WKWebView(frame: .zero, configuration: config)
        view.navigationDelegate = self
        view.uiDelegate = self
        view.allowsBackForwardNavigationGestures = true
        view.customUserAgent = CxSession.desktopUA
        return view
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == "cxBridge", let body = message.body as? [String: Any] else { return }
        let op = body["op"] as? String ?? ""
        if op == "log" {
            if let msg = body["msg"] as? String, let d = msg.data(using: .utf8),
               let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any],
               let text = o["msg"] as? String {
                let color = o["color"] as? String ?? "black"
                appendEngineLog((color == "red" ? "⚠ " : color == "green" ? "✓ " : "") + text)
            }
        } else if op == "progress" {
            if let js = body["json"] as? String, let d = js.data(using: .utf8),
               let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                enginePercent = o["percent"] as? Int ?? enginePercent
                enginePhase = o["phase"] as? String ?? enginePhase
            }
        } else if op == "done" {
            engineRunning = false
        } else if op == "left" {
            appendEngineLog("题库剩余次数：" + (body["n"] as? String ?? "?"))
        } else if op == "req" {
            let url = body["url"] as? String ?? ""
            let method = body["method"] as? String ?? "GET"
            let data = body["data"] as? String ?? ""
            let headers = body["headers"] as? [String: String] ?? [:]
            fetchForEngine(url: url, method: method, data: data, headers: headers)
        }
    }

    private func fetchForEngine(url: String, method: String, data: String, headers: [String: String]) {
        guard let u = URL(string: url) else { return }
        var req = URLRequest(url: u)
        req.httpMethod = method
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        if method == "POST" || method == "PUT" {
            req.httpBody = data.data(using: .utf8)
            if req.value(forHTTPHeaderField: "Content-Type") == nil { req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type") }
        }
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let sem = DispatchSemaphore(value: 0)
            var status = 0, text = ""
            URLSession.shared.dataTask(with: req) { d, resp, _ in
                status = (resp as? HTTPURLResponse)?.statusCode ?? 0
                if let d = d { text = String(data: d, encoding: .utf8) ?? "" }
                sem.signal()
            }.resume()
            _ = sem.wait(timeout: .now() + 30)
            let quoted = self?.jsonString(text) ?? "\"\""
            DispatchQueue.main.async {
                let js = "window.CX && window.CX._respond(0, \(status), \(quoted));"
                self?.web.evaluateJavaScript(js, completionHandler: nil)
            }
        }
    }

    private func jsonString(_ s: String) -> String {
        let data = (try? JSONSerialization.data(withJSONObject: [s])) ?? Data("[]".utf8)
        let text = String(data: data, encoding: .utf8) ?? "[]"
        return String(text.dropFirst().dropLast())
    }

    private func appendEngineLog(_ line: String) {
        DispatchQueue.main.async {
            self.engineLogs.append(line)
            if self.engineLogs.count > 200 { self.engineLogs.removeFirst(self.engineLogs.count - 200) }
        }
    }

    /// 读取打包的 cx-engine.js（与 cx-*.txt 不同，扩展名是 .js）
    private func engineScript() -> String {
        guard let url = Bundle.main.url(forResource: "cx-engine", withExtension: "js") else { return "" }
        return (try? String(contentsOf: url, encoding: .utf8)) ?? ""
    }
    /// 在交互浏览器上注入任务引擎并启动（刷课/作业/考试/章节测试）
    func startEngine(mode: String = "") {
        var engineText = engineScript()
        if engineText.isEmpty, let url = Bundle.main.url(forResource: "cx-engine", withExtension: "js", subdirectory: "Sources") {
            engineText = (try? String(contentsOf: url, encoding: .utf8)) ?? ""
        }
        guard !engineText.isEmpty else { status = "引擎脚本缺失"; return }
        engineRunning = true
        engineLogs = []
        enginePercent = 0
        var payload = options
        if !mode.isEmpty { payload["mode"] = mode }
        let opts = (try? JSONSerialization.data(withJSONObject: payload)) ?? Data("{}".utf8)
        let optJSON = String(data: opts, encoding: .utf8) ?? "{}"
        web.evaluateJavaScript(engineText) { [weak self] _, err in
            guard let self = self else { return }
            let js = "window.CxEngine && window.CxEngine.start(\(optJSON));"
            self.web.evaluateJavaScript(js) { _, e2 in
                if let e = e2 { self.appendEngineLog("启动失败：" + e.localizedDescription); self.engineRunning = false }
            }
        }
    }
    func stopEngine() {
        web.evaluateJavaScript("window.CxEngine && window.CxEngine.stop();", completionHandler: nil)
        engineRunning = false
    }

    func open(_ address: String) {
        guard let url = URL(string: address), url.scheme == "https" else { return }
        nextRequest()
        if !browsing || address == home || address == notices {
            web.navigationDelegate = nil
            web.stopLoading()
            web = makeWeb()
        }
        if address == home { attendance = nil }
        if address != home { checkingNotices = address == notices }
        browsing = true
        pending = web.load(URLRequest(url:url, cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:25))
    }

    func webView(_ view:WKWebView, decidePolicyFor action:WKNavigationAction,
                 decisionHandler:@escaping (WKNavigationActionPolicy)->Void) {
        if view === web, let url = action.request.url, action.targetFrame?.isMainFrame != false,
           ["/mycourse/backclazzdata","/v2/apis/active/student/activelist"].contains(url.path) {
            decisionHandler(.cancel)
            reloadActivities()
            return
        }
        decisionHandler(.allow)
    }
    private func script(_ name: String) -> String {
        guard let url = Bundle.main.url(forResource: name, withExtension: "txt") else { return "" }
        return (try? String(contentsOf: url, encoding: .utf8)) ?? ""
    }
    func checkChapters() {
        let current = generation
        web.evaluateJavaScript(script("cx-chapters")) { [weak self] value, _ in
            guard let self = self, current == self.generation else { return }
            self.chapters = value as? String ?? "当前页面未提供章节状态"
        }
    }
    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        guard webView === web && browsing else { return }
        pending = navigation
        generation += 1
        chapters = ""
        status = ""
        busy = true
    }

    private func route(_ target:String, attempt:Int = 0) {
        let ticket = generation
        guard target != "签到" else { return }
        evaluateMenu(target) { [weak self] address in
            guard let self = self else { return }
            if address == "handled" { return }
            if address == "chapters" { self.checkChapters(); return }
            if !address.isEmpty { self.open(address); return }
            if attempt < 3 {
                DispatchQueue.main.asyncAfter(deadline:.now()+0.65) { [weak self] in
                    guard let self = self, ticket == self.generation else { return }
                    self.route(target,attempt:attempt+1)
                }
            } else {
                self.status = "请在课程页选择「" + (target=="签到" ? "活动" : target=="刷课" ? "章节" : target) + "」。"
            }
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard navigation === pending else { return }
        if webView === reader {
            let path = attendance == nil ? "/mycourse/backclazzdata" : "/v2/apis/active/student/activelist"
            guard webView.url?.path == path else { finishRead(nil); return }
            webView.evaluateJavaScript(script("cx-list")) { [weak self, weak webView] value, _ in
                guard let self = self, let webView = webView, self.reader === webView else { return }
                guard let rows = value as? [[String:Any]],
                      let data = try? JSONSerialization.data(withJSONObject:rows),
                      let items = try? JSONDecoder().decode([CxItem].self,from:data) else {
                    self.finishRead(nil)
                    return
                }
                self.finishRead(items)
            }
            return
        }
        guard webView === web && browsing else { return }
        busy = false
        let target = menu
        menu = ""
        if webView.url?.host == "passport2.chaoxing.com" || webView.url?.absoluteString == home {
            status = "登录完成后点「" + (checkingNotices ? "通知中心" : "课程列表") + "」"
        } else if !target.isEmpty { route(target) }
    }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        guard navigation === pending else { return }
        if webView === reader { finishRead(nil,error:"学习通加载失败，请检查网络后重试。"); return }
        guard webView === web && browsing else { return }
        busy = false
        if (error as NSError).code != NSURLErrorCancelled { status = "学习通加载失败，请检查网络后重试。" }
    }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        self.webView(webView, didFail: navigation, withError: error)
    }
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if action.targetFrame == nil, action.request.url?.scheme == "https" { webView.load(action.request) }
        return nil
    }
}

private struct CxBrowser: UIViewRepresentable {
    let web: WKWebView
    func makeUIView(context: Context) -> WKWebView { web }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

struct CxStudyView: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var session = CxSession()
    var module:CxModule = .course
    @State private var showingAI = false
    @State private var question = ""
    @State private var answer = ""
    @State private var started = false
    @State private var search = ""
    @State private var pickerCourse: CxItem?
    @State private var showOptions = false
    @State private var showEngineLog = false
    @State private var engineOptionToggles = EngineOptions.draft()
    private var matches: [(offset:Int,element:CxItem)] {
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines)
        return session.courses.enumerated().filter { row in
            session.attendance != nil || query.isEmpty || row.element.name.localizedCaseInsensitiveContains(query)
                || row.element.teacher.localizedCaseInsensitiveContains(query)
        }
    }

    private var dashboard: some View {
        VStack(spacing: 14) {
            TguCard {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 12) {
                        NishiIconBadge(systemName:module.symbol,tint:module.tint,size:48)
                        VStack(alignment:.leading,spacing:4) {
                            Text(module.section).font(.title3.bold())
                            Text(module.hint).font(.footnote).foregroundColor(.secondary)
                                .fixedSize(horizontal:false,vertical:true)
                        }
                        Spacer(minLength:0)
                    }
                    Divider()
                    if session.busy {
                        HStack { ProgressView(); Text(session.attendance == nil ? "正在同步课程…" : "正在查询签到…") }
                    } else {
                        Text(session.status).foregroundColor(.secondary).font(.subheadline)
                    }
                    HStack(spacing:10) {
                        Button { search = ""; session.refresh() } label: {
                            Label(session.attendance == nil ? "刷新课程" : "课程列表",systemImage:session.attendance == nil ? "arrow.clockwise" : "chevron.left").frame(maxWidth:.infinity)
                        }.buttonStyle(.bordered).disabled(session.busy)
                        if session.attendance != nil {
                            Button { session.reloadActivities() } label: {
                                Text("刷新签到").frame(maxWidth:.infinity)
                            }.buttonStyle(.borderedProminent).disabled(session.busy)
                        } else {
                            Button { session.open(session.home) } label: {
                                Text("登录学习通").frame(maxWidth:.infinity)
                            }.buttonStyle(.borderedProminent)
                        }
                    }.controlSize(.large).font(.subheadline.weight(.medium))
                    if session.attendance != nil {
                        Link("学习通 App",destination:URL(string:"https://apps.apple.com/cn/app/id977946724")!)
                    }
                }
            }
            if module.ai {
                Button { showingAI = true } label: {
                    TguCard {
                        HStack(spacing:12) {
                            NishiIconBadge(systemName:"sparkles",tint:.indigo,size:42)
                            VStack(alignment:.leading,spacing:5) {
                                Text("AI 答题").font(.headline)
                                Text("输入题目与选项，获取参考答案和解析").font(.footnote).foregroundColor(.secondary)
                            }
                            Spacer()
                            Image(systemName:"chevron.right").foregroundColor(.secondary)
                        }
                    }
                }.buttonStyle(.plain)
            }
            if session.attendance != nil || (module == .course && session.browsing) {
                // 进入课程页面后（或签到）才显示脚本任务入口
                engineCard
            }
            if session.attendance == nil && !session.courses.isEmpty {
                TextField("搜索课程或老师",text:$search).textFieldStyle(.roundedBorder)
                if matches.isEmpty { Text("没有匹配的课程").foregroundColor(.secondary) }
            } else if session.attendance != nil && !session.courses.isEmpty {
                HStack(spacing:8) {
                    Image(systemName:"exclamationmark.circle.fill").foregroundColor(.orange)
                    Text("有 \(session.courses.count) 个签到活动进行中：点下面可进入签到页，需本人完成验证。")
                        .font(.footnote).foregroundColor(.secondary)
                }
            }
        }
    }

    private var engineCard: some View {
        TguCard {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Image(systemName: "gearshape.2.fill").foregroundColor(.tguBlue)
                    Text("脚本任务").font(.headline)
                    Spacer()
                    Button(session.engineRunning ? "停止" : "开始") {
                        if session.engineRunning { session.stopEngine() }
                        else { session.options = engineOptionToggles.payload(); session.startEngine() }
                    }.font(.subheadline).buttonStyle(.borderedProminent).controlSize(.small)
                    Button("选项") { showOptions = true }.font(.subheadline).buttonStyle(.bordered).controlSize(.small)
                }
                ProgressView(value: Double(session.enginePercent), total: 100)
                Text(engineStatusText)
                    .font(.caption).foregroundColor(.secondary)
                if !session.engineLogs.isEmpty {
                    Button("查看日志（\(session.engineLogs.count)）") { showEngineLog = true }.font(.caption)
                }
            }
        }
    }

    private var engineStatusText: String {
        if session.enginePercent > 0 {
            return "进度 \(session.enginePercent)% · \(session.enginePhase)"
        }
        return session.engineRunning ? "任务运行中…" : "进入课程后点「开始刷课」"
    }

    private var courseList: some View {
        ScrollView {
            VStack(spacing: 12) {
                dashboard
                ForEach(matches, id: \.offset) { row in
                    courseRow(row.element)
                }
            }.padding(.horizontal)
        }.id(session.attendance?.activities ?? "courses")
    }

    @ViewBuilder
    private func courseRow(_ course: CxItem) -> some View {
        Button {
            session.enter(course,module:module)
        } label: {
            courseCard(course)
        }.buttonStyle(.plain)
    }

    @ViewBuilder
    private func courseCard(_ course: CxItem) -> some View {
        TguCard {
            VStack(alignment: .leading, spacing: 7) {
                HStack {
                    Text(course.name).font(.headline)
                    Spacer()
                    Image(systemName: "chevron.right")
                }
                if !course.teacher.isEmpty {
                    Text(course.teacher).font(.subheadline)
                }
                courseCaption(course)
            }
        }
    }

    @ViewBuilder
    private func courseCaption(_ course: CxItem) -> some View {
        if session.attendance != nil {
            Text("打开签到页，按要求完成签到").font(.caption).foregroundColor(module.tint)
        } else if module != .course {
            Text("进入课程查看" + (module == .attendance ? "课堂活动" : module.rawValue)).font(.caption).foregroundColor(module.tint)
        } else if let p = course.progress {
            ProgressView(value: Double(p.done), total: Double(p.total))
            Text("任务点 \(p.done) / \(p.total)").font(.caption)
        } else {
            Text(course.url == session.home ? "在学习通首页选择此课程" : "未返回任务点 · 打开课程查看章节")
                .font(.caption).foregroundColor(.secondary)
        }
    }

    var body: some View {
        VStack(spacing: 10) {
            HStack {
                Text("学习通 · "+module.rawValue).font(.headline)
                Spacer()
                Button("关闭") { dismiss() }.frame(minHeight:44)
            }.padding(.horizontal)
            if session.browsing {
                HStack {
                    Button("登录") { session.open(session.home) }
                    Spacer()
                    Button(module == .notice ? "通知中心" : "课程列表") {
                        if module == .notice { session.open(session.notices) } else { search = ""; session.refresh() }
                    }
                    if module.ai {
                        Spacer()
                        Button { showingAI = true } label: { Label("AI 答题",systemImage:"sparkles") }
                            .buttonStyle(.borderedProminent)
                    }
                }.padding(.horizontal)
                if module == .course {
                    HStack(spacing: 8) {
                        Button(session.engineRunning ? "停止" : "开始刷课") {
                            if session.engineRunning { session.stopEngine() }
                            else { session.options = engineOptionToggles.payload(); session.startEngine(mode: "chapters") }
                        }.buttonStyle(.borderedProminent).controlSize(.small)
                        Button("选项") { showOptions = true }.buttonStyle(.bordered).controlSize(.small)
                        if session.enginePercent > 0 {
                            Text("\(session.enginePercent)%").font(.caption).foregroundColor(.secondary)
                        }
                        Spacer()
                        if !session.engineLogs.isEmpty {
                            Button("日志") { showEngineLog = true }.font(.caption)
                        }
                    }.padding(.horizontal)
                }
                if module == .course { Text("已按桌面端 UA 运行（手机网页端不计进度）").font(.footnote).foregroundColor(.secondary) }
                if session.busy { ProgressView() }
                if !session.status.isEmpty {
                    Text(session.status).font(.subheadline).foregroundColor(.secondary).padding(.horizontal)
                }
            }
            ZStack {
                if session.browsing {
                    CxBrowser(web: session.web).id(ObjectIdentifier(session.web))
                } else {
                    courseList
                }
            }.frame(maxWidth:.infinity,maxHeight:.infinity)
            if session.browsing {
                if !session.chapters.isEmpty { Text(session.chapters).font(.caption) }
                HStack {
                    Button("返回") { if session.web.canGoBack { session.web.goBack() } else if module == .notice { dismiss() } else { session.reloadActivities() } }
                    Spacer()
                    if module.ai {
                        Button("使用选中文字") {
                            session.selectedText { value in
                                if value.isEmpty { session.status = "请先选中题目，或打开 AI 答题手动输入。" }
                                else { question = value; answer = ""; showingAI = true }
                            }
                        }
                    } else if module == .course {
                        Button("章节进度") { session.checkChapters() }
                    }
                    Spacer()
                    Button("重新加载") { session.web.reload() }
                }.padding(.horizontal)
            }
        }.padding(.vertical).tint(.tguBlue)
        .background(Color.tguBg.ignoresSafeArea())
        .sheet(isPresented:$showingAI) { AnswerSheet(question:$question,answer:$answer) }
        .sheet(isPresented: Binding(get: { pickerCourse != nil }, set: { if !$0 { pickerCourse = nil } })) { ModulePickerSheet(courseName: pickerCourse?.name ?? "", 
            onPick: { mode in
                guard let picked = pickerCourse else { return }
                pickerCourse = nil
                session.enter(picked, module: module)
                let engineMode: String? = mode == "章节" ? "chapters" : mode == "作业" ? "homework" : mode == "考试" ? "exam" : nil
                if let m = engineMode {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.8) { session.startEngine(mode: m) }
                }
            }, onCancel: { pickerCourse = nil })
        }
        .sheet(isPresented:$showOptions) {
            EngineOptionsSheet(options:$engineOptionToggles) { session.options = engineOptionToggles.payload(); showOptions = false }
        }
        .sheet(isPresented:$showEngineLog) {
            EngineLogSheet(lines: session.engineLogs)
        }
        .onAppear {
            guard !started else { return }
            started = true
            if module == .notice { session.open(session.notices) } else { session.refresh() }
        }
    }
}


// ================= 脚本任务 UI（参考浏览器脚本的弹窗：选完课程先选要刷的内容） =================

private struct ModulePickerSheet: View {
    let courseName: String
    let onPick: (String) -> Void
    let onCancel: () -> Void
    var body: some View {
        NavigationView {
            List {
                Section(header: Text(courseName)) {
                    Button("刷章节（视频/文档/章节测试/直播）") { onPick("章节") }
                    Button("刷作业（AI/题库答题，答后自行提交）") { onPick("作业") }
                    Button("刷考试（整卷预览 / 单题作答）") { onPick("考试") }
                    Button("查看课程（只打开页面）") { onPick("查看") }
                }
            }.navigationTitle("选择要刷的内容").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement:.cancellationAction) { Button("取消",action:onCancel) } }
        }.navigationViewStyle(.stack)
    }
}

private struct EngineOptions: Equatable {
    var video = true, document = true, work = false, live = false, autoSubmit = true, doAI = false, chuangguan = false
    var beisu = 1, vgqtlv = 85
    var tkToken = ""
    static func draft() -> EngineOptions { EngineOptions() }
    func payload() -> [String: Any] {
        return ["video": video, "document": document, "work": work, "live": live, "autoSubmit": autoSubmit,
                "doAI": doAI, "chuangguan": chuangguan, "beisu": beisu, "vgqtlv": vgqtlv, "tkToken": tkToken,
                "doRenmu": false, "doNoMission": false]
    }
}

private struct EngineOptionsSheet: View {
    @Binding var options: EngineOptions
    let onDone: () -> Void
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationView {
            Form {
                Section("任务类型") {
                    Toggle("视频任务", isOn: $options.video)
                    Toggle("文档/图书/链接", isOn: $options.document)
                    Toggle("章节测试", isOn: $options.work)
                    Toggle("直播任务", isOn: $options.live)
                    Toggle("闯关模式", isOn: $options.chuangguan)
                }
                Section("答题设置") {
                    Toggle("AI 答题（题库）", isOn: $options.doAI)
                    Toggle("正确率达标自动提交", isOn: $options.autoSubmit)
                    Stepper("最低正确率：\(options.vgqtlv)%", value: $options.vgqtlv, in: 0...100, step: 5)
                    Stepper("视频倍速：\(options.beisu)x（>2 有风险）", value: $options.beisu, in: 1...4, step: 1)
                }
                Section("题库 Token（32 位小写字母数字；来自参考脚本的题库）") {
                    TextField("留空则自动生成", text: $options.tkToken)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                }
            }.navigationTitle("脚本选项").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.cancellationAction) { Button("取消") { dismiss() } }
                    ToolbarItem(placement:.confirmationAction) { Button("保存", action:onDone) }
                }
        }.navigationViewStyle(.stack)
    }
}

private struct EngineLogSheet: View {
    let lines: [String]
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(lines.indices, id: \.self) { i in
                        Text(lines[i]).font(.system(size: 12, design: .monospaced))
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }.padding()
            }.navigationTitle("任务日志").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement:.confirmationAction) { Button("完成") { dismiss() } } }
        }.navigationViewStyle(.stack)
    }
}
