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

private final class CxSession: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    // Only the interactive browser is mounted. JSON never enters its navigation history.
    @Published private(set) var web = WKWebView()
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
    func open(_ address: String) {
        guard let url = URL(string: address), url.scheme == "https" else { return }
        nextRequest()
        if !browsing || address == home || address == notices {
            web.navigationDelegate = nil
            web.stopLoading()
            let config = WKWebViewConfiguration()
            config.websiteDataStore = cookies
            web = WKWebView(frame: .zero, configuration: config)
            web.navigationDelegate = self
            web.uiDelegate = self
            web.allowsBackForwardNavigationGestures = true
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
                if module == .course { Link("网页可能不计进度，计分学习请使用学习通 App", destination:URL(string:"https://apps.apple.com/cn/app/id977946724")!).font(.footnote) }
                if session.busy { ProgressView() }
                if !session.status.isEmpty {
                    Text(session.status).font(.subheadline).foregroundColor(.secondary).padding(.horizontal)
                }
            }
            ZStack {
                if session.browsing {
                    CxBrowser(web: session.web).id(ObjectIdentifier(session.web))
                } else {
                    ScrollView {
                        VStack(spacing: 12) {
                            dashboard
                            ForEach(matches, id: \.offset) { row in
                                let course = row.element
                                Button { session.enter(course,module:module) } label: {
                                    TguCard {
                                        VStack(alignment: .leading, spacing: 7) {
                                            HStack {
                                                Text(course.name).font(.headline)
                                                Spacer()
                                                Image(systemName: "chevron.right")
                                            }
                                            if !course.teacher.isEmpty { Text(course.teacher).font(.subheadline) }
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
                                    }
                                }.buttonStyle(.plain)
                            }
                        }.padding(.horizontal)
                    }.id(session.attendance?.activities ?? "courses")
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
        .onAppear {
            guard !started else { return }
            started = true
            if module == .notice { session.open(session.notices) } else { session.refresh() }
        }
    }
}
