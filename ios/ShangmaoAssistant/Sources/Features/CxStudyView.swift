import SwiftUI
import WebKit

private struct CxItem: Decodable {
    struct Counts: Decodable { let done, total: Int }
    let name, teacher, url: String
    let progress: Counts?
}

private final class CxSession: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    let web = WKWebView()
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

    override init() {
        super.init()
        web.navigationDelegate = self
        web.uiDelegate = self
        web.allowsBackForwardNavigationGestures = true
    }
    private var menu = ""
    func enter(_ item:CxItem, module:CxModule) {
        open(item.url)
        if item.url != home { menu = module.rawValue }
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
    func refresh() { open(list) }
    func open(_ address: String) {
        guard let url = URL(string: address) else { return }
        generation += 1
        menu = ""
        browsing = address != list
        status = ""
        chapters = ""
        busy = true
        courses = []
        pending = web.load(URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 25))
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
        pending = navigation
        generation += 1
        chapters = ""
        busy = true
    }
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard navigation === pending else { return }
        busy = false
        if webView.url?.absoluteString == list { browsing = false }
        if browsing {
            let target = menu
            menu = ""
            if !target.isEmpty {
                evaluateMenu(target) { [weak self] address in
                    if address.isEmpty {
                        self?.status = "请在课程页选择「" + (target=="签到" ? "活动" : target=="刷课" ? "章节" : target) + "」。"
                    } else { self?.open(address) }
                }
            }
            return
        }
        let current = generation
        web.evaluateJavaScript(script("cx-list")) { [weak self] value, _ in
            guard let self = self, current == self.generation else { return }
            guard let rows = value as? [[String: Any]],
                  let data = try? JSONSerialization.data(withJSONObject: rows),
                  let items = try? JSONDecoder().decode([CxItem].self, from: data) else {
                self.status = "未取得课程，请先在学习通登录，完成验证后点「我的课程」。"
                return
            }
            self.courses = items
            self.status = items.isEmpty ? "暂未找到课程，请确认已登录正确的学习通账号。" : "我的课程 · \(items.count) 门"
        }
    }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        guard navigation === pending, (error as NSError).code != NSURLErrorCancelled else { return }
        busy = false
        status = "学习通加载失败，请检查网络后重试。"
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
    var body: some View {
        VStack(spacing: 10) {
            HStack {
                NishiIconBadge(systemName:module.symbol,tint:module.tint)
                Text("学习通 · "+module.rawValue).font(.headline)
                Spacer()
                Button("关闭") { dismiss() }
            }.padding(.horizontal)
            HStack {
                Button("登录") { session.open(session.home) }
                Spacer()
                Button(module == .notice ? "通知中心" : session.browsing ? "课程列表" : "刷新课程") {
                    if module == .notice { session.open(session.notices) } else { session.refresh() }
                }
                if module.ai {
                    Spacer()
                    Button { showingAI = true } label: { Label("AI 答题",systemImage:"sparkles") }
                        .buttonStyle(.borderedProminent)
                }
            }.padding(.horizontal)
            if !session.browsing {
                Text(module.hint).font(.footnote).foregroundColor(.secondary).padding(.horizontal)
            }
            if session.busy { ProgressView().progressViewStyle(.circular) }
            if !session.status.isEmpty {
                Text(session.status).font(.subheadline).foregroundColor(.secondary).padding(.horizontal)
            }
            ZStack {
                CxBrowser(web: session.web).opacity(session.browsing ? 1 : 0)
                    .allowsHitTesting(session.browsing).accessibilityHidden(!session.browsing)
                if !session.browsing {
                    ScrollView {
                        LazyVStack(spacing: 12) {
                            ForEach(session.courses.indices, id: \.self) { index in
                                let course = session.courses[index]
                                Button { session.enter(course,module:module) } label: {
                                    TguCard {
                                        VStack(alignment: .leading, spacing: 7) {
                                            HStack {
                                                Text(course.name).font(.headline)
                                                Spacer()
                                                Image(systemName: "chevron.right")
                                            }
                                            if !course.teacher.isEmpty { Text(course.teacher).font(.subheadline) }
                                            if module != .course {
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
                    }
                }
            }
            if session.browsing {
                if !session.chapters.isEmpty { Text(session.chapters).font(.caption) }
                HStack {
                    Button("返回") { if session.web.canGoBack, session.web.backForwardList.backItem?.url.path != "/mycourse/backclazzdata" { session.web.goBack() } else if module == .notice { dismiss() } else { session.refresh() } }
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
