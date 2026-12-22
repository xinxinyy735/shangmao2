import SwiftUI
import ShangmaoCore

struct AcademicStats: View {
    @EnvironmentObject var model: AppModel
    @AppStorage("termLabel") var term = "2026-2027 学年 第 1 学期"
    var body: some View {
        let list = model.courses.filter { $0.active(in:model.week) }
        let hours = list.reduce(0) { $0 + max(0,$1.end-$1.start+1) }
        return Form {
            Section("学业统计") {
                Text(term)
                ProgressView(value: Double(min(model.week,AppModel.total)),total: Double(AppModel.total))
                Text("第 \(model.week) 周 / 共 \(AppModel.total) 周")
                Text("本周 \(hours) 课时 · \(Set(list.map(\.name)).count) 门课程")
                Text("已选课程 \(Set(model.courses.map(\.name)).count) 门")
                Text("考试周：第 \(AppModel.total) 周")
            }
        }
    }
}

struct GradeBook: View {
    struct Entry: Identifiable,Codable {
        let id: UUID
        var name: String
        var score: Double
        var credit: Double
        var point: Double {
            let scale: [(Double,Double)] = [(90,4),(85,3.7),(82,3.3),(78,3),(75,2.7),(72,2.3),(68,2),(64,1.5),(60,1)]
            return scale.first { score >= $0.0 }?.1 ?? 0
        }
    }
    @AppStorage("gradeBook.v1") private var storage = Data()
    @State private var name = ""
    @State private var score = ""
    @State private var credits = ""
    @State private var editing: UUID?
    @State private var error = ""
    private var entries: [Entry] { (try? JSONDecoder().decode([Entry].self,from:storage)) ?? [] }
    private func store(_ items: [Entry]) {
        guard let encoded = try? JSONEncoder().encode(items) else { error = "保存失败"; return }
        storage = encoded
        name = ""
        score = ""
        credits = ""
        editing = nil
        error = ""
    }
    private func save() {
        let title = name.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !title.isEmpty, let value = Double(score), (0...100).contains(value),
              let weight = Double(credits), weight > 0, weight.isFinite else {
            error = "请填课程名、0 到 100 的成绩和正数学分"
            return
        }
        var list = entries
        let item = Entry(id:editing ?? UUID(),name:title,score:value,credit:weight)
        if let index = list.firstIndex(where: { $0.id == item.id }) { list[index] = item }
        else { list.append(item) }
        store(list)
    }
    var body: some View {
        let total = entries.reduce(0.0) { $0 + $1.credit }
        let sum = entries.reduce(0.0) { $0 + $1.credit * $1.score }
        let points = entries.reduce(0.0) { $0 + $1.credit * $1.point }
        return Form {
            Section("成绩与绩点") {
                Text(total > 0 ? String(format:"加权平均 %.2f   平均绩点 %.2f",sum/total,points/total) : "尚未录入成绩")
                Text(String(format:"已修学分 %.1f",total))
            }
            Section("手动录入") {
                TextField("课程名称",text:$name)
                TextField("成绩",text:$score).keyboardType(.decimalPad)
                TextField("学分",text:$credits).keyboardType(.decimalPad)
                if !error.isEmpty { Text(error).foregroundColor(.tguRed) }
                Button(editing == nil ? "添加成绩" : "保存修改",action:save)
            }
            Section("点按修改 · 左滑删除") {
                ForEach(entries) { item in
                    Button {
                        editing = item.id
                        name = item.name
                        score = String(item.score)
                        credits = String(item.credit)
                    } label: {
                        VStack(alignment:.leading) {
                            Text(item.name)
                            Text(String(format:"%.1f 分 · %.1f 学分 · 绩点 %.1f",item.score,item.credit,item.point)).font(.caption)
                        }
                    }
                }.onDelete { indices in
                    var list = entries
                    list.remove(atOffsets:indices)
                    store(list)
                }
            }
        }
    }
}
