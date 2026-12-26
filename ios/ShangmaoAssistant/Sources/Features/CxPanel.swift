import SwiftUI
import ShangmaoCore

enum CxModule: String, CaseIterable, Identifiable {
    case course = "刷课", notice = "通知", work = "作业", exam = "考试", attendance = "签到"
    var id: String { rawValue }
    var ai: Bool { self == .work || self == .exam }
    var symbol: String {
        switch self {
        case .course: return "play.rectangle.fill"
        case .notice: return "bell.fill"
        case .work: return "doc.text.fill"
        case .exam: return "pencil.and.outline"
        case .attendance: return "checkmark.circle.fill"
        }
    }
    var tint: Color {
        switch self {
        case .course: return .blue
        case .notice: return .orange
        case .work: return .indigo
        case .exam: return .pink
        case .attendance: return .teal
        }
    }
    var section: String {
        switch self {
        case .course: return "章节与任务点"
        case .notice: return "通知中心"
        case .work: return "课程作业"
        case .exam: return "考试安排"
        case .attendance: return "课堂签到"
        }
    }
    var hint:String {
        switch self {
        case .course: return "选择课程和学习项目，点「开始刷课」进入章节。"
        case .notice: return "在学习通通知中心查看消息。"
        case .work: return "选择课程查看作业列表和提交情况。"
        case .exam: return "选择课程查看考试。仅在允许使用 AI 时提问。"
        case .attendance: return "选择课程后进入课堂活动，按老师要求本人签到。"
        }
    }
}

struct CxPanel: View {
    @State private var module: CxModule?
    @State private var setup = false
    var body: some View {
        TguCard {
            VStack(spacing:16) {
                HStack {
                    Text("学习通").font(.title3.bold())
                    Spacer()
                    Button { setup = true } label: {
                        Label("AI 设置",systemImage:"slider.horizontal.3").font(.subheadline)
                    }
                }
                HStack(spacing:2) {
                    ForEach(CxModule.allCases) { item in
                        Button { module = item } label: {
                            VStack(spacing:8) {
                                NishiIconBadge(systemName:item.symbol,tint:item.tint,size:42)
                                Text(item.rawValue).font(.subheadline.weight(.medium))
                            }.frame(maxWidth:.infinity,minHeight:64).contentShape(Rectangle())
                        }.buttonStyle(.plain).accessibilityIdentifier("cx.module." + item.rawValue)
                    }
                }
            }
        }.sheet(item:$module) { CxStudyView(module:$0) }
         .sheet(isPresented:$setup) { AISettings() }
         #if targetEnvironment(simulator)
         .onAppear {
             if UserDefaults.standard.bool(forKey:"previewProjects") { module = .course }
             else if UserDefaults.standard.bool(forKey:"previewAttendance") { module = .attendance }
             else if UserDefaults.standard.bool(forKey:"previewStudyWork") { module = .work }
         }
         #endif
    }
}

private func currentConfig() -> StudyAI {
    (try? JSONDecoder().decode(StudyAI.self,from:Data(Creds().studyConfig.utf8))) ?? StudyAI()
}

struct AISettings: View {
    @Environment(\.dismiss) private var dismiss
    @State private var config = currentConfig()
    @State private var warning = ""
    @State private var clearing = false
    var body:some View {
        NavigationView {
            Form {
                Section("OpenAI 兼容接口") {
                    TextField("https://服务地址/v1",text:$config.address).keyboardType(.URL)
                        .onChange(of:config.address) { _ in config.key = "" }
                    TextField("模型名称",text:$config.model)
                    SecureField("API Key",text:$config.key)
                }.textInputAutocapitalization(.never).autocorrectionDisabled()
                if let url = config.endpoint {
                    Section("实际请求地址") { Text(url.absoluteString).font(.footnote).textSelection(.enabled) }
                }
                Section {
                    Text("密钥保存在本机钥匙串。修改接口地址后请重新输入密钥。模型服务可能按用量收费。")
                        .font(.footnote).foregroundColor(.secondary)
                    if !warning.isEmpty { Text(warning).foregroundColor(.red) }
                    Button("清除本机配置",role:.destructive) { clearing = true }
                }
            }.navigationTitle("AI 设置").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.cancellationAction) { Button("取消") { dismiss() } }
                    ToolbarItem(placement:.confirmationAction) { Button("保存") { save() } }
                }
                .alert("清除模型地址、名称和密钥？",isPresented:$clearing) {
                    Button("取消",role:.cancel) {}
                    Button("清除",role:.destructive) { store("") }
                }
        }.navigationViewStyle(.stack)
    }
    private func save() {
        func trim(_ text:String) -> String { text.trimmingCharacters(in:.whitespacesAndNewlines) }
        let value = StudyAI(address:trim(config.address),model:trim(config.model),key:trim(config.key))
        do {
            _ = try value.request("检查配置")
            store(String(decoding:try JSONEncoder().encode(value),as:UTF8.self))
        } catch { warning = error.localizedDescription }
    }
    private func store(_ value:String) {
        if Creds().storeStudyConfig(value) { dismiss() }
        else { warning = "钥匙串写入失败，请重试。" }
    }
}

private final class NoAIForwarding:NSObject,URLSessionTaskDelegate {
    func urlSession(_ session:URLSession, task:URLSessionTask, willPerformHTTPRedirection response:HTTPURLResponse,
                    newRequest request:URLRequest, completionHandler:@escaping (URLRequest?)->Void) { completionHandler(nil) }
}

struct AnswerSheet:View {
    @Environment(\.dismiss) private var dismiss
    @Binding var question:String
    @Binding var answer:String
    let captured:String
    let apply:(String)->Void
    @State private var confirming = false
    @State private var pending = true
    private var choiceLines:String {
        guard !captured.isEmpty, question == captured else { return "" }
        return answer.components(separatedBy:.newlines).map { $0.trimmingCharacters(in:.whitespaces) }
            .filter { $0.range(of:"^【第[1-9][0-9]*题】 *[A-H]{1,8}$",options:.regularExpression) != nil }
            .joined(separator:"\n")
    }
    @State private var config = currentConfig()
    @State private var editing = false
    @State private var problem = ""
    @State private var running:Task<Void,Never>?
    var body:some View {
        NavigationView {
            Form {
                Section {
                    Button { editing = true } label: {
                        Label(config.model.isEmpty ? "先配置 AI 接口" : config.model,systemImage:"slider.horizontal.3")
                    }.disabled(running != nil)
                }
                Section("题目与选项") {
                    TextEditor(text:$question).frame(minHeight:128).disabled(running != nil)
                        .onChange(of:question) { _ in answer = ""; problem = "" }
                    Text("只将框中内容发送给 \(config.endpoint?.host ?? "你配置的服务")。请先删除个人信息，并遵守课程规则。")
                        .font(.footnote).foregroundColor(.secondary)
                    if running != nil {
                        Button("停止请求") { stop() }
                    } else {
                        Button("确认发送并解析") { ask() }
                            .disabled(config.key.isEmpty || question.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
                    }
                    if !problem.isEmpty { Text(problem).foregroundColor(.red) }
                }
                if !answer.isEmpty {
                    Section("参考答案与解析 · 请自行核对") {
                        Text(verbatim:answer).textSelection(.enabled)
                        Button("复制解析") { UIPasteboard.general.string = answer }
                        if !choiceLines.isEmpty {
                            Button("填入空白选项") { confirming = true }.accessibilityIdentifier("cx.fill")
                        }
                    }
                }
            }.navigationTitle("AI 答题").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement:.confirmationAction) { Button("完成") { stop(); dismiss() } } }
                 .sheet(isPresented:$editing,onDismiss:{ config = currentConfig(); beginIfReady() }) { AISettings() }
                .alert("只填入匹配的空白选择题。平台可能自动保存，请先核对。不会交卷。",isPresented:$confirming) {
                    Button("取消",role:.cancel) {}
                    Button("确认填入") { apply(choiceLines); dismiss() }
                }
        }.navigationViewStyle(.stack).onAppear { beginIfReady() }.onDisappear { stop() }
    }
    private func beginIfReady() {
        guard pending, !captured.isEmpty, captured == question, answer.isEmpty, running == nil else { return }
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        if FlowFixture.scenario == "solve" {
            pending = false
            answer = FlowFixture.solve(question)
            return
        }
        #endif
        guard !config.key.isEmpty else { problem = "请先配置 AI 接口，保存后将解析当前题目。"; return }
        pending = false
        ask()
    }
    private func stop() { running?.cancel(); running = nil }
    private func ask() {
        problem = ""; answer = ""
        running = Task { @MainActor in
            let settings = URLSessionConfiguration.ephemeral
            settings.httpCookieStorage = nil
            settings.urlCredentialStorage = nil
            let session = URLSession(configuration:settings,delegate:NoAIForwarding(),delegateQueue:nil)
            defer { session.invalidateAndCancel(); if !Task.isCancelled { running = nil } }
            do {
                let (data,response) = try await session.data(for:config.request(question))
                guard !Task.isCancelled else { return }
                answer = try StudyAI.parse(data,status:(response as? HTTPURLResponse)?.statusCode ?? 0)
            } catch let error as StudyAI.Failure { if !Task.isCancelled { problem = error.rawValue } }
            catch { if !Task.isCancelled { problem = "连接失败，请检查网络和接口地址后重试。" } }
        }
    }
}