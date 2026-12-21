import SwiftUI
import ShangmaoCore

struct AgendaView: View {
    @EnvironmentObject var model: AppModel
    @AppStorage(Reminders.keyOn) private var remindOn = true
    @AppStorage(Reminders.keyBefore) private var remindBefore = true
    @AppStorage(Reminders.keyAt) private var remindAtStart = true

    @State private var selected: Course?
    var body: some View {
        let today = AppModel.todayWeekday()
        let todayList = model.courses
            .filter { $0.day == today && $0.active(in: model.week) }
            .sorted { $0.start < $1.start }
        let weekList = model.courses
            .filter { $0.active(in: model.week) }
            .sorted { ($0.day, $0.start) < ($1.day, $1.start) }
        let weekCN = ["一", "二", "三", "四", "五", "六", "日"][max(0, today - 1)]

        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "日程", sub: "\(AppModel.dayLabel) · 第 \(model.week) 周")
                    .padding(.horizontal, 18)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        if todayList.isEmpty {
                            Text("🌤️  今天没课，去图书馆坐坐").foregroundColor(.tguSub).padding(.vertical, 12)
                        }
                        ForEach(todayList) { c in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(c.name).font(.system(size: 15, weight: .semibold)).foregroundColor(.tguInk)
                                Text("\(SchoolPeriods.timeRange(c)) · 第 \(c.start)-\(c.end) 节 · \(c.room)")
                                    .font(.system(size: 12)).foregroundColor(.tguSub)
                                if !c.teacher.isEmpty {
                                    Text(c.teacher).font(.system(size: 12)).foregroundColor(.tguSub)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 10).contentShape(Rectangle()).onTapGesture { selected = c }
                        }
                    }
                }
                .padding(.horizontal, 18)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("本周全部").font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                            .padding(.top, 10)
                        ForEach(weekList) { c in
                            Text("周\(c.day) 第\(c.start)-\(c.end)节  \(c.name)  \(c.room)")
                                .font(.system(size: 12)).foregroundColor(.tguInk)
                                .padding(.vertical, 5)
                        }
                    }
                }
                .padding(.horizontal, 18)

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
            Reminders.requestAuth()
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
