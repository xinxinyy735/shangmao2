import SwiftUI
import ShangmaoCore

struct AgendaView: View {
    @EnvironmentObject var model: AppModel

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
                TguPageHeader(title: "日程", sub: "周\(weekCN) · \(AppModel.todayText()) · 第 \(model.week) 周")
                    .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        if todayList.isEmpty {
                            Text("今天没有课").foregroundColor(.tguSub).padding(.vertical, 12)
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
                            .padding(.vertical, 10)
                        }
                    }
                }
                .padding(.horizontal, 16)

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
                .padding(.horizontal, 16)
            }
            .padding(.bottom, 20)
        }
        .background(Color.tguBg)
    }
}
