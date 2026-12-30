import SwiftUI
import WebKit
import ShangmaoCore

private struct CxChapter: Decodable {
    let key, title, state:String
    let tags:[Int]
    let enabled:Bool
    static let groups = ["视频","章节测试","文档与课件","直播与回放","任务引擎","非任务点","未标明类型"]
}

private struct CxItem: Decodable, Identifiable {
    var id:String { url + name }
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

// Never forward a list request (or its session cookie) to a login redirect.
private final class CxListDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session:URLSession, task:URLSessionTask, willPerformHTTPRedirection response:HTTPURLResponse,
                    newRequest request:URLRequest, completionHandler:@escaping (URLRequest?)->Void) {
        completionHandler(nil)
    }
}

private final class CxSession: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    // Only the interactive browser is mounted. JSON never enters its navigation history.
    @Published private(set) var web: WKWebView?
    private var listTask: URLSessionDataTask?
    private var readID: UUID?
    deinit {
        listTask?.cancel()
        timeout?.cancel()
    }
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
    private var assessmentDeadline: UUID?

    private lazy var cookies = WKWebsiteDataStore.default()
    let login = "https://passport2.chaoxing.com/mlogin?fid=&newversion=true&refer=https%3A%2F%2Fv8.chaoxing.com%2F"
    @Published var selected = Set(CxChapter.groups.indices)
    @Published var unfinished = false
    @Published private(set) var items = [CxChapter]()
    @Published private(set) var overview = false
    @Published private(set) var routing = false
    @Published private(set) var courseTitle = ""
    private var targetCourse:CxItem?
    private var targetModule:CxModule?
    private var startWhenReady = false
    private var playlist:[String] = []
    private var continuing = false
    private var autoPlay = false
    private var watching = 0
    var canStart:Bool { visibleItems.contains { items[$0].enabled } }
    var inLesson:Bool { targetModule == .course && !overview && !items.isEmpty }
    @Published private(set) var checkingPage = false
    var covered:Bool { routing || checkingPage }
    var canReadAssessment:Bool { targetModule?.ai == true && assessmentOpened && !covered }
    var signPage: URL? {
        guard attendance != nil, let page = entryPage, let url = URL(string:page),
              url.host == "mobilelearn.chaoxing.com", url.path == "/newsign/preSign" else { return nil }
        return url
    }
    private var entryPage:String?
    private var triedCourseMenu = false
    private var triedFrame = false
    private var directTried = false
    private var assessmentOpened = false
    private var assessmentList: URL?
    private var showingAssessmentDetail = false
    private var routeHops = 0
    var visibleItems:[Int] {
        items.indices.filter { i in
            (!unfinished || items[i].state != "已完成") && !selected.isDisjoint(with:items[i].tags)
        }
    }
    private func isChapter(_ url:URL?) -> Bool {
        guard let url = url else { return false }
        if url.lastPathComponent.lowercased() == "fanyav3" { return true }
        return ["stu","studentcourse","studentstudy"].contains(url.lastPathComponent.lowercased()) &&
            url.deletingLastPathComponent().lastPathComponent == "mycourse"
    }
    var canReturnInPage:Bool {
        web?.canGoBack == true && !(targetModule?.ai == true && isChapter(web?.backForwardList.backItem?.url))
    }
    func returnToAssessmentList() -> Bool {
        guard showingAssessmentDetail, let url = assessmentList, let browser = web else { return false }
        routing = true
        menu = targetModule?.rawValue ?? ""
        busy = true
        startAssessmentDeadline()
        pending = load(url,in:browser)
        return true
    }
    func retry() {
        if let course = targetCourse, let module = targetModule, overview || routing {
            enterClass(course,module:module)
        } else if checkingPage, let page = entryPage {
            open(page)
        } else { web?.reload() }
    }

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

    func enterClass(_ item:CxItem, module:CxModule, start:Bool = false) {
        let assessment = module == .work || module == .exam
        let address = assessment ? item.classHome : item.url
        guard let url = address, !url.isEmpty, url != home else { status = "课程信息不完整，请刷新课程。"; return }
        open(url,course:item,module:module,start:start)
    }

    func reloadActivities() {
        if let course = attendance, let url = course.activities { fetch(url,course:course) }
        else { refresh() }
    }

    private func nextRequest() {
        watching += 1
        autoPlay = false
        continuing = false
        playlist.removeAll()
        generation += 1
        timeout?.cancel()
        assessmentDeadline = nil
        cancelRead()
        pending = nil
        menu = ""
        startWhenReady = false
        overview = false
        routing = false
        checkingPage = false
        entryPage = nil
        directTried = false
        assessmentOpened = false
        assessmentList = nil
        showingAssessmentDetail = false
        triedCourseMenu = false
        triedFrame = false
        routeHops = 0
        items = []
        targetCourse = nil
        targetModule = nil
        status = ""
        chapters = ""
        busy = true
    }

    private func cancelRead() {
        readID = nil
        listTask?.cancel()
        listTask = nil
    }

    private func fetch(_ address:String, course:CxItem?) {
        nextRequest()
        web?.navigationDelegate = nil
        web?.pauseAllMediaPlayback(completionHandler:nil)
        web?.stopLoading()
        browsing = false
        web = nil
        attendance = course
        courses = []
        guard let url = URL(string:address), let endpoint = StudyListEndpoint(url) else {
            finishRead(nil)
            return
        }
        let id = UUID()
        readID = id
        let limit = DispatchWorkItem { [weak self] in
            guard let self = self, self.readID == id else { return }
            self.finishRead(nil,error:"学习通响应超时，请刷新重试。")
        }
        timeout = limit
        DispatchQueue.main.asyncAfter(deadline:.now()+28,execute:limit)
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        read(endpoint,cookies:[],id:id)
        #else
        cookies.httpCookieStore.getAllCookies { [weak self] values in
            self?.read(endpoint,cookies:values,id:id)
        }
        #endif
    }

    private func read(_ endpoint:StudyListEndpoint, cookies:[HTTPCookie], id:UUID) {
        guard readID == id else { return }
        let request = endpoint.request(cookies:cookies,userAgent:Self.desktopUA)
        let parser = script("cx-list")
        let config = URLSessionConfiguration.ephemeral
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.urlCache = nil
        config.timeoutIntervalForResource = 25
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        config.protocolClasses = [CxFixtureProtocol.self]
        #endif
        let session = URLSession(configuration:config,delegate:CxListDelegate(),delegateQueue:nil)
        let task = session.dataTask(with:request) { [weak self] data,response,error in
            let rows:[CxItem]?
            let message:String?
            if let http = response as? HTTPURLResponse, http.url == request.url,
               (200..<300).contains(http.statusCode), error == nil, let data = data,
               let parsed = endpoint.parse(data,script:parser) {
                rows = try? JSONDecoder().decode([CxItem].self,from:parsed)
                message = nil
            } else {
                rows = nil
                if (error as? URLError)?.code == .timedOut {
                    message = "学习通响应超时，请刷新重试。"
                } else if error != nil || ((response as? HTTPURLResponse)?.statusCode ?? 0) >= 500 {
                    message = "学习通加载失败，请检查网络后重试。"
                } else {
                    message = nil
                }
            }
            DispatchQueue.main.async { [weak self] in
                guard let self = self, self.readID == id else { return }
                self.finishRead(rows,error:message)
            }
        }
        listTask = task
        task.resume()
        session.finishTasksAndInvalidate()
    }

    private func finishRead(_ rows:[CxItem]?, error:String? = nil) {
        timeout?.cancel()
        cancelRead()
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

    func fillChoices(_ lines:String) {
        guard canReadAssessment, let data = try? JSONEncoder().encode(lines) else { return }
        let ticket = generation
        let source = script("cx-choice").replacingOccurrences(of:"__ANSWERS__",with:String(decoding:data,as:UTF8.self))
        web?.evaluateJavaScript(source) { [weak self] value,_ in
            guard let self = self, self.generation == ticket else { return }
            let count = value as? Int ?? 0
            self.status = count > 0 ? "已填入 "+String(count)+" 道选择题，请逐题核对。未交卷。" : "没有可匹配的空白选项，请手动核对。"
        }
    }
    func recognizeQuestions(_ receive:@escaping (String)->Void) {
        guard canReadAssessment else { return }
        evaluateMenu("question",receive)
    }
    private func evaluateMenu(_ title:String,_ receive:@escaping (String)->Void) {
        let ticket = generation
        // Keep the original class through nested menus and HTTP redirects.
        let encoded:Data?
        if let home = targetCourse?.classHome, title != "question" {
            encoded = try? JSONEncoder().encode([title,home,assessmentOpened ? "opened" : "entry"])
        } else {
            encoded = try? JSONEncoder().encode(title)
        }
        guard let data = encoded else { receive(""); return }
        let source = script("cx-menu").replacingOccurrences(of:"__MODE__",with:String(decoding:data,as:UTF8.self))
        web?.evaluateJavaScript(source) { [weak self] value,_ in
            guard let self = self, self.generation == ticket else { return }
            receive(value as? String ?? "")
        }
    }
    func refresh() { fetch(list,course:nil) }
    static let desktopUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private func makeWeb(course:Bool) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = cookies
        config.allowsInlineMediaPlayback = true
        if course { config.mediaTypesRequiringUserActionForPlayback = [] }
        let view = WKWebView(frame:CGRect(x:0,y:0,width:390,height:600),configuration:config)
        view.navigationDelegate = self
        view.uiDelegate = self
        view.allowsBackForwardNavigationGestures = true
        if attendance == nil { view.customUserAgent = Self.desktopUA }
        return view
    }

    func openChapter(_ index:Int) {
        guard items.indices.contains(index), items[index].enabled else { return }
        playlist = []
        autoPlay = false
        openLesson("window.smOpenChapter && window.smOpenChapter(\(index))")
    }

    func startCourse() {
        guard canStart, overview, !busy else { return }
        let available = visibleItems.filter { items[$0].enabled }
        let pending = available.filter { items[$0].state != "已完成" }
        let ordered = pending.isEmpty ? Array(available.prefix(1)) : pending
        playlist = ordered.map { items[$0].key }
        playNext()
    }

    private func playNext() {
        continuing = false
        guard let key = playlist.first else { status = "已播放到所选视频末尾。"; return }
        let matches = visibleItems.filter { items[$0].key == key && items[$0].enabled }
        guard matches.count == 1, let index = matches.first else {
            status = "目录已变化，请重新选择章节。"
            playlist = []
            return
        }
        playlist.removeFirst()
        autoPlay = true
        openLesson("window.smOpenChapter && window.smOpenChapter(\(index))")
    }

    private func observeLesson(_ attempt:Int = 0) {
        guard inLesson else { return }
        watching += 1
        let token = watching, ticket = generation
        DispatchQueue.main.asyncAfter(deadline:.now() + (attempt == 0 ? 0.45 : 1.2)) { [weak self] in
            guard let self = self, self.inLesson, ticket == self.generation, token == self.watching else { return }
            guard UIApplication.shared.applicationState == .active else { self.observeLesson(attempt); return }
            let source = self.script("cx-lesson").replacingOccurrences(of:"__START__",with:self.autoPlay ? "true" : "false")
            self.web?.evaluateJavaScript(source) { [weak self] result,_ in
                guard let self = self, self.inLesson, ticket == self.generation, token == self.watching else { return }
                let state = result as? String ?? "无法读取播放器状态，请在页面内查看。"
                if state == "ended" {
                    self.status = "视频播放结束"
                    if self.autoPlay, let course = self.targetCourse, !self.playlist.isEmpty {
                        let remaining = self.playlist
                        self.enterClass(course,module:.course)
                        self.playlist = remaining
                        self.continuing = true
                    }
                    return
                }
                let playing = state.hasPrefix("视频播放中") || state.hasPrefix("视频已暂停")
                let waitingForPlayer = state == "正在加载播放器…"
                if attempt >= 5 && state.hasPrefix("仍在目录") {
                    self.playlist = []
                    self.autoPlay = false
                    self.overview = true
                    self.status = "未进入章节，请选择可用的章节重试。"
                    self.readTasks()
                    return
                }
                if waitingForPlayer && attempt >= 45 {
                    self.status = "播放器加载超时，请重新加载或打开学习通。"
                    return
                }
                if playing || attempt >= 3 { self.status = state }
                if playing || waitingForPlayer || attempt < 10 { self.observeLesson(attempt+1) }
            }
        }
    }

    func stopPlayback() {
        watching += 1
        playlist = []
        autoPlay = false
        web?.pauseAllMediaPlayback(completionHandler:nil)
    }
    func returnToCatalog() {
        if let course = targetCourse { enterClass(course,module:.course) }
    }

    private func openLesson(_ action:String) {
        guard overview, !busy else { return }
        let ticket = generation
        busy = true
        status = "正在打开章节…"
        web?.evaluateJavaScript("!!(\(action))") { [weak self] result,_ in
            guard let self = self, self.generation == ticket else { return }
            self.busy = false
            if result as? Bool == true {
                self.overview = false
                self.status = "正在加载课程内容…"
                self.observeLesson()
            } else {
                self.status = "本章节暂不可打开，请刷新目录。"
            }
        }
    }

    private func readTasks(_ attempt:Int = 0) {
        let ticket = generation
        busy = true
        web?.evaluateJavaScript(script("cx-tasks")) { [weak self] value,_ in
            guard let self = self, self.overview, ticket == self.generation else { return }
            if let rows = value as? [[String:Any]], !rows.isEmpty,
               let bytes = try? JSONSerialization.data(withJSONObject:rows),
               let items = try? JSONDecoder().decode([CxChapter].self,from:bytes) {
                self.items = items
                if !self.status.hasPrefix("未进入章节") { self.status = "" }
                self.busy = false
                let start = self.startWhenReady
                self.startWhenReady = false
                self.checkChapters()
                if self.continuing { self.playNext() }
                else if start { self.startCourse() }
            } else if !self.triedFrame && attempt >= 3 {
                self.triedFrame = true
                self.evaluateMenu("catalog") { [weak self] address in
                    guard let self = self, self.overview, ticket == self.generation else { return }
                    if let url = URL(string:address), url.scheme == "https",
                       url.host?.hasSuffix(".chaoxing.com") == true, url != self.web?.url {
                        if let browser = self.web { self.pending = self.load(url,in:browser) }
                    } else { self.readTasks(attempt+1) }
                }
            } else if attempt < 10 {
                DispatchQueue.main.asyncAfter(deadline:.now()+0.65) { [weak self] in
                    guard let self = self, ticket == self.generation, self.overview else { return }
                    self.readTasks(attempt+1)
                }
            } else {
                self.startWhenReady = false
                self.continuing = false
                self.items = []
                self.status = "未读取到章节，请重新加载或重新登录。"
                self.busy = false
            }
        }
    }

    private func load(_ url:URL, in view:WKWebView) -> WKNavigation? {
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        return view.loadHTMLString(FlowFixture.html(for:url),baseURL:url)
        #else
        return view.load(URLRequest(url:url,cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:25))
        #endif
    }

    func open(_ address:String, course:CxItem? = nil, module:CxModule? = nil, start:Bool = false) {
        guard let url = URL(string: address), url.scheme == "https" else { return }
        nextRequest()
        targetCourse = course
        targetModule = module
        courseTitle = course?.name ?? ""
        overview = module == .course
        startWhenReady = start && overview
        routing = module?.ai == true
        if routing {
            menu = module?.rawValue ?? ""
            startAssessmentDeadline()
        }
        if address == home || address == login { attendance = nil }
        checkingPage = address == notices || attendance != nil
        entryPage = checkingPage ? address : nil
        if web == nil || !browsing || address == home || address == login || checkingPage {
            web?.navigationDelegate = nil
            web?.stopLoading()
            web = makeWeb(course:module == .course)
        }
        if address != home && address != login { checkingNotices = address == notices }
        guard let browser = web else { return }
        browsing = true
        pending = load(url,in:browser)
    }

    func webView(_ view:WKWebView, decidePolicyFor action:WKNavigationAction,
                 decisionHandler:@escaping (WKNavigationActionPolicy)->Void) {
        if view === web, let url = action.request.url, action.targetFrame?.isMainFrame != false,
           ["/mycourse/backclazzdata","/v2/apis/active/student/activelist"].contains(url.path) {
            decisionHandler(.cancel)
            reloadActivities()
            return
        }
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        if view === web, action.navigationType == .linkActivated, let url = action.request.url {
            decisionHandler(.cancel)
            pending = load(url,in:view)
            return
        }
        #endif
        decisionHandler(.allow)
    }
    private func script(_ name: String) -> String {
        guard let url = Bundle.main.url(forResource: name, withExtension: "txt") else { return "" }
        return (try? String(contentsOf: url, encoding: .utf8)) ?? ""
    }
    func checkChapters() {
        let current = generation
        web?.evaluateJavaScript(script("cx-chapters")) { [weak self] value, _ in
            guard let self = self, current == self.generation else { return }
            self.chapters = value as? String ?? "当前页面未提供章节状态"
        }
    }
    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        guard webView === web && browsing else { return }
        pending = navigation
        if let target = targetModule, target.ai {
            if !routing { startAssessmentDeadline() }
            routing = true
            menu = target.rawValue
        }
        generation += 1
        chapters = ""
        status = ""
        busy = true
    }

    private func verifyPage(_ attempt:Int = 0) {
        let ticket = generation
        busy = true
        evaluateMenu("page") { [weak self] state in
            guard let self = self, self.checkingPage, self.generation == ticket else { return }
            if state == "ready" {
                self.checkingPage = false
                self.busy = false
                self.status = self.attendance == nil ? "" : "请按课堂要求本人签到。扫码、定位或手势无法完成时，请打开学习通。"
            } else if state != "json" && attempt < 8 {
                DispatchQueue.main.asyncAfter(deadline:.now()+0.6) { [weak self] in
                    guard let self = self, self.generation == ticket, self.checkingPage else { return }
                    self.verifyPage(attempt+1)
                }
            } else {
                self.busy = false
                self.status = self.attendance == nil ? "通知页未加载，请重试或重新登录。" : "签到页未加载，请重试或返回刷新活动。"
            }
        }
    }

    private func startAssessmentDeadline() {
        let id = UUID()
        assessmentDeadline = id
        DispatchQueue.main.asyncAfter(deadline:.now()+60) { [weak self] in
            guard let self = self, self.routing, self.assessmentDeadline == id else { return }
            self.failAssessment("学习通页面响应超时，请重试或返回课程列表。")
        }
    }

    private func failAssessment(_ message:String) {
        web?.navigationDelegate = nil
        web?.stopLoading()
        web = nil
        pending = nil
        assessmentDeadline = nil
        busy = false
        status = message
    }

    private func route(_ target:String, attempt:Int = 0) {
        let ticket = generation
        guard routing else { return }
        busy = true
        evaluateMenu(target) { [weak self] address in
            guard let self = self, self.routing else { return }
            if address == "handled" || address.hasPrefix("list:") {
                self.assessmentOpened = true
                self.showingAssessmentDetail = address == "handled"
                if !self.showingAssessmentDetail {
                    self.assessmentList = URL(string:String(address.dropFirst(5)))
                }
                self.routing = false
                self.assessmentDeadline = nil
                self.busy = false
                self.status = ""
                self.menu = ""
                return
            }
            var destination = address
            if (destination.isEmpty || self.assessmentOpened) && attempt < 8 {
                DispatchQueue.main.asyncAfter(deadline:.now()+0.6) { [weak self] in
                    guard let self = self, ticket == self.generation else { return }
                    self.route(target,attempt:attempt+1)
                }
                return
            }
            if self.assessmentOpened {
                self.failAssessment("此页无法确认为本班\(target)，请重试或返回课程列表。")
                return
            }
            if destination.isEmpty && target == "考试" && !self.directTried {
                self.directTried = true
                destination = self.targetCourse?.examList ?? ""
            }
            if destination.isEmpty && !self.triedCourseMenu {
                self.triedCourseMenu = true
                destination = self.targetCourse?.url ?? ""
            }
            if self.routeHops < 3, let url = URL(string:destination), url.scheme == "https",
               let host = url.host, host.hasSuffix(".chaoxing.com"), url != self.web?.url {
                self.routeHops += 1
                if let browser = self.web { self.pending = self.load(url,in:browser) }
            } else {
                self.failAssessment("未取得本班\(target)列表，请重试或重新登录。")
            }
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard navigation === pending else { return }
        guard webView === web && browsing else { return }
        let host = webView.url?.host ?? ""
        let path = webView.url?.lastPathComponent.lowercased() ?? ""
        if host.hasPrefix("passport") || webView.url?.absoluteString == home {
            startWhenReady = false
            items = []
            overview = false
            routing = false
            assessmentDeadline = nil
            checkingPage = false
            targetCourse = nil
            targetModule = nil
            busy = false
            status = "登录完成后点「" + (checkingNotices ? "通知中心" : "课程列表") + "」"
        } else if checkingPage {
            verifyPage()
        } else if routing {
            route(menu)
        } else if targetModule == .course && ["studentcourse","stu","fanyav3"].contains(path) {
            overview = true
            readTasks()
        } else if targetModule == .course {
            startWhenReady = false
            overview = false
            busy = false
            observeLesson()
        } else {
            busy = false
        }
    }
    func webViewWebContentProcessDidTerminate(_ view:WKWebView) {
        if view === web && browsing {
            generation += 1
            watching += 1
            startWhenReady = false
            let message = "学习通页面已关闭，请重新加载。"
            if routing { failAssessment(message) }
            else { busy = false; status = message }
        }
    }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        guard navigation === pending else { return }
        guard webView === web && browsing else { return }
        startWhenReady = false
        busy = false
        if (error as NSError).code != NSURLErrorCancelled {
            let message = "学习通加载失败，请检查网络后重试。"
            if routing { failAssessment(message) }
            else { status = message }
        }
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
    let concealed: Bool

    func makeUIView(context: Context) -> UIView {
        let host = UIView()
        setConcealed(in:host)
        return host
    }

    func updateUIView(_ uiView:UIView, context:Context) { setConcealed(in:uiView) }

    private func setConcealed(in host:UIView) {
        // Keep the offscreen browser at a real viewport size for the course scripts.
        host.accessibilityElementsHidden = concealed
        if concealed {
            if web.superview === host { web.removeFromSuperview() }
            if host.bounds.width > 0 && host.bounds.height > 0 { web.frame = host.bounds }
        } else if web.superview !== host {
            web.frame = host.bounds
            web.autoresizingMask = [.flexibleWidth,.flexibleHeight]
            host.addSubview(web)
        }
    }
}

struct CxStudyView: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var session = CxSession()
    var module:CxModule = .course
    // Keep the captured text with the presentation that requested it. A
    // Boolean sheet can otherwise see the previous capture on first open.
    private struct AnswerRequest: Identifiable {
        let id = UUID()
        let captured: String
    }
    @State private var answerRequest: AnswerRequest?
    @State private var question = ""
    @State private var answer = ""
    @State private var started = false
    @State private var search = ""
    @State private var pickerCourse: CxItem?
    @State private var showOptions = false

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
                        }.buttonStyle(.bordered).disabled(session.busy).accessibilityIdentifier("cx.refreshCourses")
                        if session.attendance != nil {
                            Button { session.reloadActivities() } label: {
                                Text("刷新签到").frame(maxWidth:.infinity)
                            }.buttonStyle(.borderedProminent).disabled(session.busy)
                        } else {
                            Button { session.open(session.login) } label: {
                                Text("登录学习通").frame(maxWidth:.infinity)
                            }.buttonStyle(.borderedProminent)
                        }
                    }.controlSize(.large).font(.subheadline.weight(.medium))
                    if session.attendance != nil {
                        Link("学习通 App（App Store）",destination:Self.cxAppStore)
                    }
                }
            }
            if module.ai {
                Button { answerRequest = AnswerRequest(captured:"") } label: {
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

    private var chapterList: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:12) {
                TguCard {
                    VStack(alignment:.leading,spacing:10) {
                        Text(session.courseTitle).font(.headline)
                        if !session.chapters.isEmpty { Text(session.chapters).font(.subheadline).foregroundColor(.secondary) }
                        HStack {
                            Text("已筛选 \(session.visibleItems.count) / \(session.items.count) 节").font(.subheadline)
                            Spacer()
                            Button("选项") { showOptions = true }.buttonStyle(.bordered)
                                .disabled(session.busy)
                        }
                        if !session.items.isEmpty {
                            Button { session.startCourse() } label: {
                                Label("开始刷课",systemImage:"play.fill")
                                    .frame(maxWidth:.infinity,minHeight:30)
                            }
                            .buttonStyle(.borderedProminent).controlSize(.large)
                            .disabled(session.busy || !session.canStart)
                            .accessibilityIdentifier("cx.startFromList")
                            if !session.canStart {
                                Text(session.visibleItems.isEmpty ? "没有符合条件的章节，可在选项中调整类型。" : "所选章节尚未解锁或暂不可打开，请调整选项。")
                                    .font(.footnote).foregroundColor(.secondary)
                            }
                        }
                    }
                }
                ForEach(session.visibleItems,id:\.self) { index in
                    if session.items.indices.contains(index) {
                        let row = session.items[index]
                        Button { session.openChapter(index) } label: {
                            TguCard {
                                HStack(spacing:12) {
                                    Image(systemName:row.state == "已完成" ? "checkmark.circle.fill" : "book.closed")
                                        .foregroundColor(row.state == "已完成" ? Color.green : Color.tguBlue)
                                    VStack(alignment:.leading,spacing:4) {
                                        Text(row.title).font(.body.weight(.medium)).multilineTextAlignment(.leading)
                                        if !row.state.isEmpty { Text(row.state).foregroundColor(.secondary).font(.caption) }
                                    }
                                    Spacer()
                                    if row.enabled { Image(systemName:"chevron.right").foregroundColor(.secondary) }
                                }
                            }
                        }.buttonStyle(.plain).disabled(!row.enabled)
                         .accessibilityIdentifier("cx.chapter.\(index)")
                    }
                }
            }.padding(.horizontal)
        }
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
            if module == .course { pickerCourse = course }
            else { session.enter(course,module:module) }
        } label: {
            courseCard(course).contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityIdentifier(session.attendance == nil ? "cx.course" : "cx.activity")
    }

    @ViewBuilder
    private func courseCard(_ course: CxItem) -> some View {
        TguCard {
            VStack(alignment: .leading, spacing: 7) {
                HStack {
                    Text(course.name).font(.headline).multilineTextAlignment(.leading)
                    Spacer()
                    if module == .course {
                        Label("开始刷课",systemImage:"play.fill")
                            .font(.caption.bold()).fixedSize()
                            .padding(.horizontal,12).padding(.vertical,8)
                            .foregroundColor(.white).background(Color.tguBlue,in:Capsule())
                    } else { Image(systemName: "chevron.right") }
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

    private static let cxAppStore = URL(string:"https://apps.apple.com/cn/app/id977946724")!
    @State private var showSignOptions = false

    private func recognizeAssessment() {
        session.recognizeQuestions { value in
            if value.isEmpty { session.status = "未识别到文本题。请在列表中打开具体题页，等题目加载后再试。" }
            else if value == "__SM_TOO_LONG__" { session.status = "本页识别内容超过 12000 字。如有分页，请逐页打开后识别。" }
            else {
                question = value
                answer = ""
                answerRequest = AnswerRequest(captured:value)
            }
        }
    }

    private func openOfficialSign() {
        guard let url = session.signPage else { return }
        UIApplication.shared.open(url,options:[.universalLinksOnly:true]) { opened in
            if !opened { showSignOptions = true }
        }
    }

    var body: some View {
        VStack(spacing: 10) {
            HStack {
                Text("学习通 · "+module.rawValue).font(.headline)
                Spacer()
                Button("关闭") { dismiss() }.frame(minHeight:44).accessibilityIdentifier("cx.close")
            }.padding(.horizontal)
            if session.browsing {
                HStack {
                    Button("登录") { session.open(session.login) }
                    Spacer()
                    Button(module == .notice ? "通知中心" : "课程列表") {
                        if module == .notice { session.open(session.notices) } else { search = ""; session.refresh() }
                    }
                    if module.ai && session.canReadAssessment {
                        Spacer()
                        Button(action:recognizeAssessment) { Label("识题并作答",systemImage:"sparkles") }
                            .buttonStyle(.borderedProminent).accessibilityIdentifier("cx.solve")
                    }
                }.padding(.horizontal)
                if session.busy { ProgressView() }
                if module.ai && session.canReadAssessment {
                    Text("打开题页后可直接识题。将题目发给已配置的模型，可能产生费用。请遵守课程规则。")
                        .font(.caption).foregroundColor(.secondary).padding(.horizontal)
                }
                if !session.status.isEmpty {
                    Text(session.status).font(.subheadline).foregroundColor(.secondary).padding(.horizontal)
                    if module == .course && session.status.contains("打开学习通") {
                        Link("学习通 App",destination:Self.cxAppStore).font(.subheadline)
                    }
                }
            }
            ZStack {
                if session.browsing {
                    if let browser = session.web {
                        CxBrowser(web:browser,concealed:session.overview || session.covered).id(ObjectIdentifier(browser))
                            .allowsHitTesting(!session.overview && !session.covered)
                            .accessibilityHidden(session.overview || session.covered)
                    }
                    if session.overview { chapterList }
                    else if session.covered {
                        VStack(spacing:14) {
                            Text(session.attendance?.name ?? (session.routing ? session.courseTitle : module.section)).font(.headline)
                            if session.busy { Text("正在打开\(module.rawValue)…").foregroundColor(.secondary) }
                            else {
                                Button("重试") { session.retry() }.buttonStyle(.borderedProminent)
                                    .accessibilityIdentifier("cx.retryPage")
                            }
                        }.padding(.horizontal)
                    }
                } else {
                    courseList
                }
            }.frame(maxWidth:.infinity,maxHeight:.infinity)
            if session.browsing {
                if !session.overview && !session.chapters.isEmpty { Text(session.chapters).font(.caption) }
                HStack {
                    Button(session.inLesson ? "返回目录" : "返回") {
                        if session.inLesson { session.returnToCatalog() }
                        else if session.overview || session.routing { session.refresh() }
                        else if session.checkingPage && module == .attendance { session.reloadActivities() }
                        else if session.returnToAssessmentList() { return }
                        else if session.canReturnInPage { session.web?.goBack() }
                        else if module == .notice { dismiss() }
                        else { session.reloadActivities() }
                    }.accessibilityIdentifier("cx.back")
                    Spacer()
                    if module == .attendance && session.signPage != nil {
                        Button("打开学习通",action:openOfficialSign).accessibilityIdentifier("cx.openOfficialSign")
                    } else if module == .course && !session.overview {
                        Button("章节进度") { session.checkChapters() }
                    }
                    Spacer()
                    Button("重新加载") { session.retry() }
                }.padding(.horizontal)
            }
        }.padding(.vertical).tint(.tguBlue)
        .background(Color.tguBg.ignoresSafeArea())
        .onDisappear { session.stopPlayback() }
        .confirmationDialog("请在学习通 App 内打开同一课程的签到活动。",isPresented:$showSignOptions,titleVisibility:.visible) {
            Button("在浏览器打开签到页") {
                if let url = session.signPage { UIApplication.shared.open(url) }
            }
            Button("查看 App Store") { UIApplication.shared.open(Self.cxAppStore) }
            Button("取消",role:.cancel) {}
        }
        .sheet(item:$answerRequest) { request in
            AnswerSheet(question:$question,answer:$answer,captured:request.captured,apply:session.fillChoices)
        }
        .sheet(item:$pickerCourse) { course in
            CxProjectPicker(title:course.name,selected:session.selected,unfinished:session.unfinished) { selected,unfinished,start in
                session.selected = selected
                session.unfinished = unfinished
                pickerCourse = nil
                session.enterClass(course,module:module,start:start)
            }
        }
        .sheet(isPresented:$showOptions) {
            CxProjectPicker(title:session.courseTitle,selected:session.selected,unfinished:session.unfinished) { selected,unfinished,start in
                session.selected = selected
                session.unfinished = unfinished
                showOptions = false
                if start { session.startCourse() }
            }
        }
        .onAppear {
            guard !started else { return }
            started = true
            #if targetEnvironment(simulator)
            if module == .course && UserDefaults.standard.bool(forKey:"previewProjects") {
                pickerCourse = CxItem(name:"数据库基础 · 模拟课程",teacher:"",url:"",progress:nil,activities:nil,uid:nil)
                return
            }
            #endif
            if module == .notice { session.open(session.notices) } else { session.refresh() }
        }
    }
}


private struct CxProjectPicker: View {
    @Environment(\.dismiss) private var dismiss
    let title:String
    @State var selected:Set<Int>
    @State var unfinished:Bool
    let apply:(Set<Int>,Bool,Bool)->Void
    var body:some View {
        NavigationView {
            Form {
                Section(header:Text(title),footer:Text("优先打开未完成的章节。未标注类型的章节请选「未标明类型」。")) {
                    ForEach(CxChapter.groups.indices,id:\.self) { i in
                        Button {
                            if selected.contains(i) { selected.remove(i) } else { selected.insert(i) }
                        } label: {
                            Label(CxChapter.groups[i],systemImage:selected.contains(i) ? "checkmark.circle.fill" : "circle")
                        }.accessibilityIdentifier("cx.filter.\(i)")
                    }
                }
                Toggle("只看未完成和进度未知的章节",isOn:$unfinished)
            }
            .safeAreaInset(edge:.bottom,spacing:0) {
                VStack(spacing:10) {
                    Text(selected.isEmpty ? "请至少选择一项" : "已选 \(selected.count) 类学习项目")
                        .font(.footnote).foregroundColor(.secondary)
                    HStack(spacing:10) {
                        Button { apply(selected,unfinished,false) } label: {
                            Text("查看章节").frame(maxWidth:.infinity)
                        }.buttonStyle(.bordered).accessibilityIdentifier("cx.apply")
                        Button { apply(selected,unfinished,true) } label: {
                            Label("开始刷课",systemImage:"play.fill").frame(maxWidth:.infinity)
                        }.buttonStyle(.borderedProminent).accessibilityIdentifier("cx.start")
                    }.font(.subheadline.bold()).controlSize(.large).disabled(selected.isEmpty)
                }.padding(.horizontal).padding(.vertical,12).background(.regularMaterial)
            }
            .navigationTitle("选择学习项目").navigationBarTitleDisplayMode(.inline)
             .toolbar {
                ToolbarItem(placement:.cancellationAction){ Button("取消"){ dismiss() } }
                ToolbarItem(placement:.confirmationAction){ Button(selected.count == CxChapter.groups.count ? "清空" : "全选"){ selected = selected.count == CxChapter.groups.count ? [] : Set(CxChapter.groups.indices) }.accessibilityIdentifier("cx.toggleAll") }
             }
        }.navigationViewStyle(.stack)
    }
}
