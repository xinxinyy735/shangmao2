import SwiftUI
import ShangmaoCore

struct CourseEditor: View {
    let course: Course
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) var dismiss
    @State var name = ""
    @State var room = ""
    @State var teacher = ""
    @State var note = ""
    @State var weeks = Set<Int>()
    @State var deleting = false
    var body: some View {
        Form {
            Section {
                HStack {
                    NishiIconBadge(systemName:"book.closed",tint:course.tint(false),size:42)
                    VStack(alignment:.leading) {
                        Text(course.name.isEmpty ? "添加课程" : course.name).font(.headline)
                        Text(SchoolPeriods.timeRange(course)).font(.caption).foregroundColor(.secondary)
                    }
                }
            }
            Section("课程信息") {
                TextField("课程名",text: $name)
                TextField("教师",text: $teacher)
                TextField("教室",text: $room)
                Text("周\(course.day) 第 \(course.start)-\(course.end) 节 · \(SchoolPeriods.timeRange(course))")
            }
            Section("课程笔记") {
                TextEditor(text:$note).frame(minHeight:72)
            }
            Section("共 \(weeks.count) 周 · 已过 \(weeks.filter { $0 < model.week }.count) 周 · \(weeks.contains(model.week) ? "本周有课" : "本周没课")") {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible()),count: 6)) {
                    ForEach(1...AppModel.total,id: \.self) { n in
                        Button("\(n)") { if !weeks.insert(n).inserted { weeks.remove(n) } }
                            .buttonStyle(.borderedProminent).tint(weeks.contains(n) ? .tguBlue : .gray)
                    }
                }
            }
            Button("保存") { save() }.disabled(weeks.isEmpty || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            if !course.name.isEmpty { Button("删除课程",role: .destructive) { deleting = true } }
            Button("取消") { dismiss() }
        }.onAppear {
            name = course.name
            teacher = course.teacher
            room = course.room
            weeks = Set((1...AppModel.total).filter { course.active(in: $0) })
            note = UserDefaults.standard.string(forKey:"note."+course.id) ?? ""
        }.confirmationDialog("删除这门课程？",isPresented: $deleting) {
            Button("确认删除",role: .destructive) { save(remove: true) }
        }
    }
    private func save(remove: Bool = false) {
        if let index = model.courses.firstIndex(of: course) { model.courses.remove(at:index) }
        UserDefaults.standard.removeObject(forKey:"note."+course.id)
        if !remove {
            let updated = Course(name:name,teacher:teacher,room:room,day:course.day,start:course.start,end:course.end,ranges:weeks.sorted().map { [$0,$0] })
            model.courses.append(updated)
            UserDefaults.standard.set(note,forKey:"note."+updated.id)
        }
        model.save()
        Reminders.reschedule(courses:model.courses)
        dismiss()
    }
}
