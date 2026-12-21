import SwiftUI
import ShangmaoCore

struct ScheduleView: View {
    @State private var detail: Course?
    @EnvironmentObject var model: AppModel
    @AppStorage("nick") private var nick = ""

    private let days = ["一", "二", "三", "四", "五", "六", "日"]
    private let rowH: CGFloat = 62
    private let rows = 13

    private var todayCourses: [Course] {
        let d = AppModel.todayWeekday()
        return model.courses.filter { $0.day == d && $0.active(in: model.week) }
    }

    var body: some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 10) {
                    Text("🍃").font(.system(size: 26))
                    Text("\(greetingText())，\(nick.isEmpty ? "同学" : (nick == "同学" ? "同学" : nick + "同学"))")
                        .font(.system(size: 26, weight: .bold)).foregroundColor(.tguInk)
                        .lineLimit(1).minimumScaleFactor(0.7)
                }
                Text("\(dateText()) · 南通市").font(.system(size: 13)).foregroundColor(.tguSub)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.top, 6)

            TguCard {
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("今天").font(.system(size: 12, weight: .semibold)).foregroundColor(.tguBlue)
                            .padding(.horizontal, 8).padding(.vertical, 3)
                            .background(Color.tguBlueSoft).cornerRadius(8)
                        Text("今天 \(todayCourses.count) 节").font(.system(size: 12)).foregroundColor(.tguSub)
                        Spacer()
                        Text(todayCourses.isEmpty ? "没有课" : "").font(.system(size: 12)).foregroundColor(.tguSub)
                    }
                    Text(todayCourses.isEmpty ? "今天没有课" : "今天有 \(todayCourses.count) 节课")
                        .font(.system(size: 20, weight: .bold)).foregroundColor(.tguInk)
                    if let nx = tomorrowFirst {
                        Text("明天 \(nx.name)").font(.system(size: 13)).foregroundColor(.tguSub)
                    }
                }
                .padding(.vertical, 8)
            }
            .padding(.horizontal, 16)

            HStack(spacing: 8) {
                Text("第 \(model.week) 周").font(.system(size: 20, weight: .bold)).foregroundColor(.tguInk)
                Text("2026-2027学年 第1学期").font(.system(size: 11.5)).foregroundColor(.tguSub)
                    .lineLimit(1).minimumScaleFactor(0.7)
                Spacer()
                Button { model.setWeek(model.week - 1) } label: { Image(systemName: "chevron.left") }
                    .foregroundColor(.tguInk)
                Button { model.setWeek(model.week + 1) } label: { Image(systemName: "chevron.right") }
                    .foregroundColor(.tguInk)
                Button("今") { model.setWeek(AppModel.semesterWeek()) }
                    .font(.system(size: 12)).foregroundColor(.tguBlue)
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 4)

            statusBanner

            HStack(spacing: 0) {
                Spacer().frame(width: 44)
                ForEach(1...7, id: \.self) { d in
                    let isToday = d == AppModel.todayWeekday()
                    VStack(spacing: 1) {
                        Text(isToday ? "今" : days[d - 1])
                            .font(.system(size: 11))
                            .foregroundColor(isToday ? .tguRed : .tguSub)
                        Text("\(Calendar.current.component(.day, from: AppModel.date(week: model.week, day: d)))")
                            .font(.system(size: 13, weight: isToday ? .heavy : .semibold))
                            .foregroundColor(isToday ? .tguRed : .tguInk)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 6)

            if model.courses.isEmpty {
                Spacer()
                Text("还没有课表\n去「我的」→「登录并同步课表」")
                    .multilineTextAlignment(.center)
                    .foregroundColor(.tguSub)
                Spacer()
            } else {
                ScrollView {
                    GeometryReader { geo in
                        let colW = (geo.size.width - 44) / 7
                        ZStack(alignment: .topLeading) {
                            // 网格线
                            ForEach(0..<rows, id: \.self) { r in
                                Divider().frame(width: geo.size.width, height: 1)
                                    .offset(y: CGFloat(r) * rowH + rowH - 1)
                            }
                            ForEach(0..<rows, id: \.self) { r in
                                Text("\(r + 1)")
                                    .font(.system(size: 10))
                                    .foregroundColor(.tguSub)
                                    .frame(width: 44, height: rowH, alignment: .center)
                                    .offset(y: CGFloat(r) * rowH)
                            }
                            ForEach(model.courses.filter { $0.active(in: model.week) }) { c in
                                CourseTile(course: c)
                                    .frame(width: colW - 4,
                                           height: CGFloat(max(1, min(c.end, rows) - c.start + 1)) * rowH - 4)
                                    .offset(x: 44 + CGFloat(max(0, c.day - 1)) * colW + 2,
                                            y: CGFloat(max(0, c.start - 1)) * rowH + 2)
                                    .onTapGesture { detail = c }
                            }
                        }
                        .frame(height: rowH * CGFloat(rows), alignment: .topLeading)
                    }
                    .frame(height: rowH * CGFloat(rows))
                    .padding(.horizontal, 16)
                }
            }
        }
        .background(Color.tguBg)
        .sheet(item: $detail) { c in
            CourseDetailSheet(course: c, currentWeek: model.week)
        }
    }

    private var tomorrowFirst: Course? {
        let d = AppModel.todayWeekday() % 7 + 1
        return model.courses.filter { $0.day == d && $0.active(in: model.week) }
            .sorted { $0.start < $1.start }.first
    }

    private func greetingText() -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        let h = cal.component(.hour, from: Date())
        if h < 11 { return "早上好" } else if h < 13 { return "上午好" } else if h < 18 { return "下午好" } else { return "晚上好" }
    }

    private func dateText() -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.timeZone = cal.timeZone
        f.dateFormat = "M月d日 EEEE"
        return f.string(from: Date())
    }

    @ViewBuilder
    private var statusBanner: some View {
        let info = SchoolPeriods.currentAndNext(todayCourses)
        if let live = info.live {
            bannerText("正在上课", live.name, SchoolPeriods.timeRange(live), Color.tguBlue.opacity(0.12))
        } else if let next = info.next {
            bannerText("下一节", next.name, SchoolPeriods.timeRange(next), Color.tguCard2)
        }
    }

    private func bannerText(_ tag: String, _ name: String, _ time: String, _ bg: Color) -> some View {
        HStack {
            Text(tag).font(.caption).bold().foregroundColor(.tguInk)
            Text(name).font(.caption).lineLimit(1).foregroundColor(.tguInk)
            Spacer()
            Text(time).font(.caption2).foregroundColor(.tguSub)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(bg)
        .cornerRadius(10)
        .padding(.horizontal, 16)
        .padding(.bottom, 6)
    }
}

struct CourseTile: View {
    let course: Course

    private static let palette: [Color] = [
        Color(red: 0x3B / 255, green: 0x82 / 255, blue: 0xF6 / 255),
        Color(red: 0x10 / 255, green: 0xB9 / 255, blue: 0x81 / 255),
        Color(red: 0xF5 / 255, green: 0x9E / 255, blue: 0x0B / 255),
        Color(red: 0xEF / 255, green: 0x44 / 255, blue: 0x44 / 255),
        Color(red: 0x8B / 255, green: 0x5C / 255, blue: 0xF6 / 255)
    ]

    private var color: Color {
        let sum = course.name.unicodeScalars.reduce(0) { $0 + Int($1.value) }
        return CourseTile.palette[sum % CourseTile.palette.count]
    }

    var body: some View {
        VStack(alignment: .center, spacing: 1) {
            Text(course.name).font(.system(size: 11, weight: .semibold)).lineLimit(2)
                .minimumScaleFactor(0.75)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity, alignment: .top)
                .foregroundColor(.tguInk)
            Spacer(minLength: 0)
            if !course.teacher.isEmpty || !course.room.isEmpty {
                VStack(spacing: 0) {
                    if !course.teacher.isEmpty {
                        Text(course.teacher).font(.system(size: 8, weight: .medium)).lineLimit(1)
                    }
                    if !course.room.isEmpty {
                        Text(course.room).font(.system(size: 8, weight: .medium)).lineLimit(1)
                    }
                }
                .foregroundColor(.tguInk.opacity(0.85))
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 2)
                .padding(.horizontal, 3)
                .background(Color.white.opacity(0.5))
                .cornerRadius(4)
            }
        }
        .padding(5)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(color.opacity(0.18))
        .cornerRadius(9)
        .overlay(RoundedRectangle(cornerRadius: 9).stroke(color.opacity(0.28), lineWidth: 1))
    }
}

struct CourseDetailSheet: View {
    let course: Course
    let currentWeek: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(course.name).font(.system(size: 20, weight: .bold)).foregroundColor(.tguInk)
            Text("\(SchoolPeriods.timeRange(course)) · 周\(["一","二","三","四","五","六","日"][max(0, min(6, course.day - 1))]) · 第 \(course.start)-\(course.end) 节")
                .font(.system(size: 13)).foregroundColor(.tguSub)
            Text("教师：\(course.teacher)").font(.system(size: 13)).foregroundColor(.tguInk)
            Text("地点：\(course.room)").font(.system(size: 13)).foregroundColor(.tguInk)
            Text("周次：\(weekText)").font(.system(size: 13)).foregroundColor(.tguInk)
            Text("进度：\(progressText)")
                .font(.system(size: 13, weight: .semibold)).foregroundColor(.tguBlue)
            Spacer()
        }
        .padding(22)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Color.tguBg)
    }

    private var weekText: String {
        let parts = course.ranges.filter { $0.count >= 2 }.map { "第\($0[0])-\($0[1])周" }
        return parts.isEmpty ? "未标注" : parts.joined(separator: "、")
    }

    private var progressText: String {
        var total = 0, done = 0, thisWeek = false
        for r in course.ranges where r.count >= 2 {
            let a = r[0], b = max(r[0], r[1])
            for w in a...b {
                total += 1
                if w < currentWeek { done += 1 }
                if w == currentWeek { thisWeek = true }
            }
        }
        if total == 0 { return "周次未标注" }
        var s = "共 \(total) 周 · 已过 \(done) 周 · 还剩 \(total - done) 周"
        s += done >= total ? " · 已结课" : (thisWeek ? " · 本周有课" : " · 本周没课")
        return s
    }
}
