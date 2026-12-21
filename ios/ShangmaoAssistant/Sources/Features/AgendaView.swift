import SwiftUI
import ShangmaoCore

struct AgendaView: View {
    @EnvironmentObject var model: AppModel
    @AppStorage(Reminders.keyOn) private var remindOn = true
    @AppStorage(Reminders.keyBefore) private var remindBefore = true
    @AppStorage(Reminders.keyAt) private var remindAtStart = true

    @State private var selected: Course?
    private func status(_ c:Course) -> some View {
        let now = SchoolPeriods.nowMinutes()
        let a = SchoolPeriods.winter.first { $0.index == c.start }.map { SchoolPeriods.minutes($0.start) } ?? 0
        let b = SchoolPeriods.winter.first { $0.index == c.end }.map { SchoolPeriods.minutes($0.end) } ?? 0
        let color:Color = now < a ? .tguBlue : now < b ? .tguRed : .tguSub
        return Text(now < a ? "待上课" : now < b ? "上课中" : "已结束")
            .font(.system(size:12,weight:.bold)).padding(6).foregroundColor(color).background(color.opacity(0.09)).cornerRadius(9)
    }
    var body: some View {
        let today = AppModel.todayWeekday()
        let todayList = model.courses
            .filter { $0.day == today && $0.active(in: model.week) }
            .sorted { $0.start < $1.start }
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "日程", sub: "\(AppModel.dayLabel) · 第 \(model.week) 周")
                    .padding(.horizontal, 18)

                if todayList.isEmpty {
                    TguCard {
                        VStack(spacing:6) {
                            Text("🌤️").font(.system(size:30))
                            Text("今天没课，去图书馆坐坐").font(.system(size:15,weight:.bold))
                        }.frame(maxWidth:.infinity)
                    }.padding(.horizontal,18)
                }
                ForEach(todayList) { c in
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
