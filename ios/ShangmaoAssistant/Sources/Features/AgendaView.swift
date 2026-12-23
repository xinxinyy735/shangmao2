import SwiftUI
import ShangmaoCore

struct AgendaView: View {
    @EnvironmentObject var model: AppModel
    @AppStorage(Reminders.keyOn) private var remindOn = true
    @AppStorage(Reminders.keyBefore) private var remindBefore = true
    @AppStorage(Reminders.keyAt) private var remindAtStart = true

    @State private var selected: Course?
    private var school:TeachingDay {
        #if targetEnvironment(simulator)
        if UserDefaults.standard.bool(forKey:"previewAgenda") {
            let today = AppModel.calendar.startOfDay(for:Date())
            let date = today.addingTimeInterval(8*3600+15*60)
            return AppModel.teachingDay(date)
        }
        #endif
        return model.day
    }
    private func status(_ c:Course) -> some View {
        let now = school.minute
        let a = SchoolPeriods.winter.first { $0.index == c.start }.map { SchoolPeriods.minutes($0.start) } ?? 0
        let b = SchoolPeriods.winter.first { $0.index == c.end }.map { SchoolPeriods.minutes($0.end) } ?? 0
        let color:Color = now < a ? .tguBlue : now < b ? .tguRed : .tguSub
        return Text(now < a ? "待上课" : now < b ? "上课中" : "已结束")
            .font(.system(size:12,weight:.bold)).padding(6).foregroundColor(color).background(color.opacity(0.09)).cornerRadius(9)
    }
    var body: some View {
        let todayList = school.courses(model.courses)
        let active = todayList.first(where:school.live)
        let weekLabel = school.week.map { "第 \($0) 周" } ?? "学期外"
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "今天", sub: "\(AppModel.dayLabel) · \(weekLabel)")
                    .padding(.horizontal, 18)

                if todayList.isEmpty {
                    TguCard {
                        VStack(spacing:6) {
                            NishiIconBadge(systemName:"sun.max",tint:.orange,size:46)
                            Text("今天没课，去图书馆坐坐").font(.system(size:15,weight:.bold))
                        }.frame(maxWidth:.infinity)
                    }.padding(.horizontal,18)
                }
                if let live = active {
                    Button { selected = live } label: {
                        ActiveLesson(course:live,minute:school.minute)
                    }.buttonStyle(.plain).padding(.horizontal,18)
                }
                ForEach(todayList.filter { $0 != active }) { c in
                    Button { selected = c } label: {
                        TguCard {
                            VStack(alignment:.leading,spacing:4) {
                                HStack {
                                    Text(SchoolPeriods.timeRange(c)).bold()
                                    Spacer()
                                    status(c)
                                }
                                Text(c.name).font(.system(size:16.5,weight:.bold)).padding(.top,4)
                                Text("\(c.teacher) · \(c.room) · 第 \(c.start)-\(c.end) 节")
                                    .font(.system(size:12.5)).foregroundColor(.tguSub)
                            }
                        }
                    }.buttonStyle(.plain).padding(.horizontal,18)
                }
                Text("上课提醒")
                    .font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                    .padding(.horizontal, 20)
                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        Toggle(isOn: $remindOn) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("开启上课提醒").font(.system(size: 15, weight: .semibold)).foregroundColor(.tguInk)
                                Text("课前与上课时通过通知提醒").font(.system(size: 12)).foregroundColor(.tguSub)
                            }
                        }
                        .padding(.vertical, 6)
                        Divider()
                        Toggle(isOn: $remindBefore) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("课前提醒").font(.system(size: 15, weight: .semibold)).foregroundColor(.tguInk)
                                Text("提前 10 分钟提醒").font(.system(size: 12)).foregroundColor(.tguSub)
                            }
                        }
                        .padding(.vertical, 6)
                        Divider()
                        Toggle(isOn: $remindAtStart) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("上课时刻提醒").font(.system(size: 15, weight: .semibold)).foregroundColor(.tguInk)
                                Text("打铃时提醒一次").font(.system(size: 12)).foregroundColor(.tguSub)
                            }
                        }
                        .padding(.vertical, 6)
                    }
                }
                .padding(.horizontal, 18)

                Text("系统通知提醒，App 退到后台也会响")
                    .font(.system(size: 11.5)).foregroundColor(.tguSub)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
            .padding(.bottom, 30)
        }
        .sheet(item: $selected) { CourseEditor(course: $0) }
        .onAppear {
            if remindOn { Reminders.requestAuth() }
            Reminders.reschedule(courses: model.courses)
        }
        .onChange(of: remindOn) { _ in
            if remindOn { Reminders.requestAuth() }
            Reminders.reschedule(courses: model.courses)
        }
        .onChange(of: remindBefore) { _ in Reminders.reschedule(courses: model.courses) }
        .onChange(of: remindAtStart) { _ in Reminders.reschedule(courses: model.courses) }
        .background(Color.tguBg)
    }
}

private struct ActiveLesson: View {
    let course:Course
    let minute:Int
    var body:some View {
        let end = SchoolPeriods.minutes(SchoolPeriods.winter[course.end-1].end)
        VStack(alignment:.leading,spacing:10) {
            HStack(spacing:6) {
                Circle().fill(Color(rgb:0xffd34d)).frame(width:7,height:7)
                Text("正在进行")
                Spacer()
                Text("还剩 \(end-minute) 分钟下课").monospacedDigit()
            }.font(.system(size:12,weight:.medium))
            Text(course.name).font(.system(size:23,weight:.heavy))
            HStack {
                Text(SchoolPeriods.timeRange(course)).font(.system(size:13))
                Text("第 \(course.start)-\(course.end) 节").font(.system(size:11))
                    .padding(.horizontal,7).padding(.vertical,3).background(Color.white.opacity(0.2)).cornerRadius(7)
            }
            Label([course.room.isEmpty ? "地点待定" : course.room,course.teacher].filter { !$0.isEmpty }.joined(separator:" · "),
                  systemImage:"mappin.and.ellipse").font(.system(size:13))
        }.foregroundColor(.white).padding(18)
        .background(LinearGradient(colors:[Color(rgb:0xab2f9d),Color(rgb:0x861f81),Color(rgb:0x6d1a72)],startPoint:.topLeading,endPoint:.bottomTrailing))
        .cornerRadius(26).shadow(color:Color(rgb:0x7a1f78).opacity(0.22),radius:12,y:7)
    }
}
