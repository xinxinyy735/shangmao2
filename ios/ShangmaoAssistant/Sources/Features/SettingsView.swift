import SwiftUI
import CryptoKit
import ShangmaoCore
import UniformTypeIdentifiers

private struct TimetableFile: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    let bytes: Data
    init(_ text:String) { bytes = Data(text.utf8) }
    init(configuration:ReadConfiguration) throws { bytes = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration:WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents:bytes)
    }
}

struct SettingsView: View {
    var initialSetup = false
    @AppStorage("onboarding2171") private var ready = false
    @AppStorage("syncTerm") private var term = "2026-2027-1"
    @State private var termDraft = ""
    init(initialSetup:Bool = false) { self.initialSetup = initialSetup }
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject var model: AppModel
    @AppStorage("appearance") private var appearance = 0
    @AppStorage("glass") var glass = 50.0
    @AppStorage("termLabel") var label = "2026-2027学年 第1学期"
    @AppStorage("termStart") var start = "2026-09-07"
    @AppStorage("termWeeks") var length = "18"
    @State private var title = ""
    @State private var date = Date()
    @State private var count = 18
    @State private var importing = false
    @State private var exporting = false
    @State private var clear = false
    @State private var pending = ""
    @State private var confirm = false
    @State private var result = ""
    @State private var showCode = false
    @State private var code = ""
    @AppStorage("local.shower") private var shower = false
    private var draftWeek:Binding<Int> {
        Binding(get:{ TeachingDay(date:Date(),monday:date,count:count).page },set:{ target in
            let cal = AppModel.calendar
            let days = (target-1)*7 + AppModel.todayWeekday()-1
            date = cal.date(byAdding:.day,value:-days,to:cal.startOfDay(for:Date())) ?? date
        })
    }
    private var formatter: DateFormatter {
        let f = DateFormatter()
        f.calendar = AppModel.calendar
        f.timeZone = AppModel.calendar.timeZone
        f.dateFormat = "yyyy-MM-dd"
        return f
    }
    @discardableResult private func saveTerm() -> Bool {
        let id = termDraft.trimmingCharacters(in:.whitespacesAndNewlines)
        guard id.range(of:#"^\d{4}-\d{4}-[123]$"#,options:.regularExpression) != nil else {
            result = "教务学期格式示例：2026-2027-1"
            return false
        }
        guard AppModel.calendar.component(.weekday,from:date) == 2 else {
            result = "请选择开学周的周一"
            return false
        }
        if length != String(count) || start != formatter.string(from:date) {
            start = formatter.string(from:date)
            length = String(count)
            model.refreshDay(reset:true)
            Reminders.reschedule(courses:model.courses)
        }
        term = id
        label = title
        result = "已保存学期设置"
        return true
    }
    var body: some View {
        NavigationView {
            Form {
                Section("学期设置") {
                    TextField("学期名称",text:$title)
                    HStack {
                        Text("教务学期")
                        TextField("2026-2027-1",text:$termDraft).multilineTextAlignment(.trailing)
                    }
                    if !result.isEmpty { Text(result).font(.footnote) }
                    DatePicker("第一周周一",selection:$date,displayedComponents:.date)
                        .environment(\.timeZone,AppModel.calendar.timeZone)
                    Stepper("共 \(count) 周",value:$count,in:1...52)
                    Button("保存学期设置") { saveTerm() }
                    Stepper("当前第 \(draftWeek.wrappedValue) 周",value:draftWeek,in:1...count)
                }
                Section("课表数据") {
                    Button("导入教务 HTML 或课表 JSON") { importing = true }
                    Button("导出课表 JSON") { exporting = true }
                    Button("清空本机课表",role:.destructive) { clear = true }
                }
                Section("外观与显示") {
                    Picker("外观模式",selection:$appearance) {
                        Text("跟随系统").tag(0)
                        Text("浅色").tag(1)
                        Text("深色").tag(2)
                    }
                    Text("卡片不透明度").font(.caption).foregroundColor(.secondary)
                    Slider(value:$glass,in:0...100,step:1)
                    Text("当前 \(Int(glass)) · 默认 50")
                }
                if !initialSetup {
                    if shower { Section { Toggle("宿舍淋浴",isOn:$shower) } }
                    Section("启动与引导") {
                        Button("重新查看欢迎页") { dismiss(); ready = false }
                    }
                }
                Link("反馈问题",destination:URL(string:"https://github.com/xinxinyy735/shangmao2/issues")!)
            }
            .navigationBarTitleDisplayMode(.inline)
            .sheet(isPresented:$showCode,onDismiss:{ code = "" }) {
                NavigationView {
                    Form { SecureField("输入代码",text:$code).textInputAutocapitalization(.never).autocorrectionDisabled() }
                    .toolbar {
                        ToolbarItem(placement:.cancellationAction) { Button("取消") { showCode = false } }
                        ToolbarItem(placement:.confirmationAction) {
                            Button("确定") {
                                let hash = SHA256.hash(data:Data(code.utf8)).map { String(format:"%02x",$0) }.joined()
                                if hash == "b18548644669a4218e9a46cb4a30a74f5e6e882f6b3b3a8feaac9b6b9cacad50" { shower = true }
                                showCode = false
                            }
                        }
                    }
                }.navigationViewStyle(.stack)
            }
            .toolbar {
                ToolbarItem(placement:.principal) {
                    Text("设置").font(.headline).padding(8).contentShape(Rectangle())
                        .onLongPressGesture(minimumDuration:1.2) { if !initialSetup { showCode = true } }
                }
                ToolbarItem(placement:.confirmationAction) {
                    Button(initialSetup ? "下一步 · 登录" : "完成") { if saveTerm() { dismiss() } }
                }
                ToolbarItem(placement:.cancellationAction) {
                    Button(initialSetup ? "跳过" : "取消") { dismiss() }
                }
            }
        }.navigationViewStyle(.stack)
        .onAppear { termDraft = term; title = label; date = AppModel.semesterStart(); count = AppModel.total }
        .fileExporter(isPresented:$exporting,document:TimetableFile(model.exportJSON()),contentType:.json,defaultFilename:"商贸课表") { outcome in
            if case .failure(let error) = outcome { result = error.localizedDescription }
        }
        .fileImporter(isPresented:$importing,allowedContentTypes:[.json,.html]) { outcome in
            do {
                let url = try outcome.get()
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                let data = try Data(contentsOf:url)
                let text = TimetableParser.decode(data)
                pending = url.pathExtension.lowercased() == "json" ? text : TimetableParser().coursesJSON(html:text)
                guard !Course.parse(json:pending).isEmpty else {
                    result = "文件未包含可用课程，已保留原课表。请选择教务课表本页或导出的 JSON。"
                    return
                }
                confirm = true
            } catch { result = error.localizedDescription }
        }
        .confirmationDialog("已识别 \(Course.parse(json:pending).count) 条课程安排，替换本机课表？",isPresented:$confirm) {
            Button("确认导入") {
                if model.importJSON(pending) {
                    result = "已导入 \(model.courses.count) 门课程"
                    Reminders.reschedule(courses:model.courses)
                } else { result = "未找到有效课程，已保留原课表" }
            }
        }
        .confirmationDialog("清空课表及上课提醒？",isPresented:$clear) {
            Button("确认清空",role:.destructive) {
                model.clearCourses()
                Reminders.reschedule(courses:[])
                UserDefaults.standard.removeObject(forKey:"lastSync")
                result = "已清空课表"
            }
        }
    }
}
