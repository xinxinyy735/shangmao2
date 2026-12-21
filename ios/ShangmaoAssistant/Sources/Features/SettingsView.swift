import SwiftUI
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
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject var model: AppModel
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
    private var formatter: DateFormatter {
        let f = DateFormatter()
        f.calendar = AppModel.calendar
        f.timeZone = AppModel.calendar.timeZone
        f.dateFormat = "yyyy-MM-dd"
        return f
    }
    var body: some View {
        NavigationView {
            Form {
                Section("学期设置") {
                    TextField("学期名称",text:$title)
                    DatePicker("第一周周一",selection:$date,displayedComponents:.date)
                        .environment(\.timeZone,AppModel.calendar.timeZone)
                    Stepper("共 \(count) 周",value:$count,in:1...52)
                    Button("保存学期设置") {
                        guard AppModel.calendar.component(.weekday,from:date) == 2 else { result = "请选择开学周的周一"; return }
                        label = title
                        length = String(count)
                        start = formatter.string(from:date)
                        model.setWeek(AppModel.semesterWeek())
                        Reminders.reschedule(courses:model.courses)
                        result = "已保存学期设置"
                    }
                    Stepper("当前第 \(model.week) 周",value:Binding(get:{model.week},set:{model.setWeek($0)}),in:1...AppModel.total)
                }
                Section("课表数据") {
                    Button("从 JSON 导入") { importing = true }
                    Button("导出课表 JSON") { exporting = true }
                    Button("清空本机课表",role:.destructive) { clear = true }
                }
                Section("卡片不透明度") {
                    Slider(value:$glass,in:0...100,step:1)
                    Text("当前 \(Int(glass)) · 默认 50")
                }
                if !result.isEmpty { Text(result) }
                Link("反馈问题",destination:URL(string:"https://github.com/xinxinyy735/shangmao2/issues")!)
            }
            .navigationTitle("设置")
            .toolbar { Button("完成") { dismiss() } }
        }.navigationViewStyle(.stack)
        .onAppear { title = label; date = AppModel.semesterStart(); count = AppModel.total }
        .fileExporter(isPresented:$exporting,document:TimetableFile(model.exportJSON()),contentType:.json,defaultFilename:"商贸课表") { outcome in
            if case .failure(let error) = outcome { result = error.localizedDescription }
        }
        .fileImporter(isPresented:$importing,allowedContentTypes:[.json]) { outcome in
            do {
                let url = try outcome.get()
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                pending = try String(contentsOf:url,encoding:.utf8)
                confirm = true
            } catch { result = error.localizedDescription }
        }
        .confirmationDialog("导入后替换本机课表？",isPresented:$confirm) {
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
