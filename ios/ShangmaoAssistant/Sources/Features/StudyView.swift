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
    @State private var showExam = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "学习", sub: "江苏商贸职业学院 · 第 \(model.week) 周")
                    .padding(.horizontal, 18)

                Button { showCx = true } label: {
                    TguCard {
                        HStack(spacing: 14) {
                            Image(systemName: "books.vertical.fill").font(.title2).foregroundColor(.tguBlue)
                                .frame(width: 52, height: 52).background(Color.tguBlueSoft).clipShape(Circle())
                            VStack(alignment: .leading, spacing: 4) {
                                Text("学习通").bold()
                                Text("我的课程 · 章节进度 · 通知").font(.system(size: 12)).foregroundColor(.tguSub)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").foregroundColor(.tguSub)
                        }
                    }
                }.buttonStyle(.plain).padding(.horizontal, 18)

                TguCard {
                    HStack(spacing: 14) {
                        Text("🏅").font(.system(size:22)).frame(width:52,height:52).background(Color.tguBlueSoft).clipShape(Circle())
                        VStack(alignment:.leading,spacing:4) {
                            Text("成绩查询").bold()
                            Text(summary).font(.system(size:12)).foregroundColor(.tguSub)
                        }
                        Spacer()
                        Text("›")
                    }.contentShape(Rectangle())
                        .onTapGesture { showGrades = true }
                }
                .padding(.horizontal, 18)

                TguCard {
                    HStack(spacing: 12) {
                        Text("🎧").font(.system(size: 24))
                        VStack(alignment: .leading, spacing: 2) {
                            Text("四级倒计时").font(.system(size: 15, weight: .semibold)).foregroundColor(.tguInk)
                            Text("2026-12-19 · 还剩 \(daysToCet()) 天")
                                .font(.system(size: 12)).foregroundColor(.tguSub)
                        }
                        Spacer()
                        Text("\(daysToCet())")
                            .font(.system(size: 22, weight: .heavy)).foregroundColor(.tguBlue)
                    }
                    .padding(.vertical, 4)
                }
                .padding(.horizontal, 18)

                Text("学业工具")
                    .font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                    .padding(.horizontal, 20)

                LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                    toolTile("📈", "学业统计", "进度 · 课时 · 考试周") { showStats = true }
                    toolTile("📝", "成绩与绩点", "录入成绩 · 计算绩点") { showGrades = true }
                    toolTile("📚", "已选课程", "本学期全部课程") { showAll = true }
                    toolTile("🗓️", "考试周", "第 \(AppModel.total) 周") { showExam = true }
                }
                .padding(.horizontal, 18)
            }
            .padding(.bottom, 30)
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
        .sheet(isPresented: $showExam) {
            infoSheet("考试周", lines: ["第 \(AppModel.total) 周", "考试周安排以教务通知为准"])
        }
    }

    private func toolTile(_ icon: String, _ title: String, _ sub: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 6) {
                Text(icon).font(.system(size: 24))
                Text(title).font(.system(size: 15, weight: .semibold)).foregroundColor(.tguInk)
                Text(sub).font(.system(size: 11.5)).foregroundColor(.tguSub)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(Color.tguCard2)
            .cornerRadius(18)
        }
        .buttonStyle(.plain)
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
