import SwiftUI
import ShangmaoCore

/// 学习页：对齐 Android 的 learningTab
struct StudyView: View {
    @EnvironmentObject var model: AppModel
    @AppStorage("gradeBook.v1") private var grades = Data()
    private var summary: String {
        let items = (try? JSONDecoder().decode([GradeBook.Entry].self,from:grades)) ?? []
        let credit = items.reduce(0.0) { $0 + $1.credit }
        guard credit > 0 else { return "绩点、学分与加权均分" }
        let points = items.reduce(0.0) { $0 + $1.score * $1.credit }
        return String(format:"已录 %d 门 · 加权 %.1f",items.count,points/credit)
    }
    @State private var showCx = false
    @State private var showStats = false
    @State private var showGrades = false
    @State private var showAll = false
    @State private var cet = false
    @State private var showExam = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "学习", sub: "江苏商贸职业学院 · 第 \(model.week) 周")


                Button { showGrades = true } label: {
                    HStack(spacing:12) {
                        NishiIconBadge(systemName:"rosette",tint:.tguBlue,size:48)
                        VStack(alignment:.leading,spacing:5) {
                            Text("成绩查询").font(.title3.bold())
                            Text(summary).font(.subheadline).foregroundColor(.secondary)
                        }
                        Spacer()
                        Image(systemName:"chevron.right")
                    }.padding(18).background(Color.tguBlueSoft).cornerRadius(20)
                }.buttonStyle(.plain)
                Text("学业信息").font(.headline)
                TguCard {
                    VStack(spacing:0) {
                        toolTile("📚","学习通","我的课程、章节进度与通知") { showCx = true }
                        Divider()
                        toolTile("📈","学业统计","学期进度与课时") { showStats = true }
                        Divider()
                        toolTile("📝","成绩与绩点","录入成绩与计算绩点") { showGrades = true }
                    }
                }
                Text("课程与考试").font(.headline)
                TguCard {
                    VStack(spacing:0) {
                        toolTile("📚","已选课程","本学期全部课程") { showAll = true }
                        Divider()
                        toolTile("🗓️","考试周","第 \(AppModel.total) 周") { showExam = true }
                        Divider()
                        toolTile("🎧","四级倒计时","距离考试还有 \(daysToCet()) 天") { cet = true }
                    }
                }
            }
            .padding(.horizontal,16).padding(.bottom,30)
        }
        .background(Color.tguBg)
        .sheet(isPresented: $showCx) { CxStudyView() }
        .sheet(isPresented: $showStats) { AcademicStats() }
        .sheet(isPresented: $showGrades) { GradeBook() }
        .sheet(isPresented: $showAll) {
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    Text("已选课程（\(model.courses.count)）").font(.system(size: 18, weight: .bold))
                    ForEach(model.courses) { c in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.name).font(.system(size: 14.5, weight: .semibold)).foregroundColor(.tguInk)
                            Text("周\(c.day) 第 \(c.start)-\(c.end) 节 · \(c.teacher) · \(c.room)")
                                .font(.system(size: 12)).foregroundColor(.tguSub)
                        }
                        Divider()
                    }
                }
                .padding(20)
            }
        }
        .alert("四级考试 · 2026-12-19",isPresented:$cet) { Button("好") {} }
        .sheet(isPresented: $showExam) {
            infoSheet("考试周", lines: ["第 \(AppModel.total) 周", "考试周安排以教务通知为准"])
        }
    }

    private func toolTile(_ icon: String, _ title: String, _ sub: String, _ action: @escaping () -> Void) -> some View {
        Button(action:action) { TguRow(icon:icon,title:title,sub:sub) }.buttonStyle(.plain)
    }

    private func infoSheet(_ title: String, lines: [String]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(.system(size: 18, weight: .bold)).foregroundColor(.tguInk)
            ForEach(lines, id: \.self) { l in
                Text(l).font(.system(size: 14)).foregroundColor(.tguSub)
            }
            Spacer()
        }
        .padding(22)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Color.tguBg)
    }

    private func daysToCet() -> Int {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        var c = DateComponents(); c.year = 2026; c.month = 12; c.day = 19
        guard let exam = cal.date(from: c) else { return 0 }
        let d = cal.dateComponents([.day], from: cal.startOfDay(for: Date()), to: cal.startOfDay(for: exam)).day ?? 0
        return max(0, d)
    }
}
