import Foundation

/// 一节课的作息时间
public struct PeriodInfo: Codable, Hashable {
    public let index: Int
    public let start: String
    public let end: String

    public init(index: Int, start: String, end: String) {
        self.index = index
        self.start = start
        self.end = end
    }
}

/// 学校作息与课表时间换算
public enum SchoolPeriods {
    public static let winter: [PeriodInfo] = [
        PeriodInfo(index: 1, start: "07:50", end: "08:30"),
        PeriodInfo(index: 2, start: "08:40", end: "09:20"),
        PeriodInfo(index: 3, start: "09:35", end: "10:15"),
        PeriodInfo(index: 4, start: "10:30", end: "11:10"),
        PeriodInfo(index: 5, start: "11:20", end: "12:00"),
        PeriodInfo(index: 6, start: "13:45", end: "14:25"),
        PeriodInfo(index: 7, start: "14:35", end: "15:15"),
        PeriodInfo(index: 8, start: "15:35", end: "16:15"),
        PeriodInfo(index: 9, start: "16:15", end: "16:55"),
        PeriodInfo(index: 10, start: "18:30", end: "19:10"),
        PeriodInfo(index: 11, start: "19:10", end: "19:50"),
        PeriodInfo(index: 12, start: "20:00", end: "20:40"),
        PeriodInfo(index: 13, start: "20:40", end: "21:20")
    ]

    public static func minutes(_ hhmm: String) -> Int {
        let parts = hhmm.split(separator: ":")
        guard parts.count == 2, let h = Int(parts[0]), let m = Int(parts[1]) else { return 0 }
        return h * 60 + m
    }

    /// 课程对应的「开始-结束」时间
    public static func timeRange(_ c: Course) -> String {
        let s = winter.first { $0.index == c.start }
        let e = winter.first { $0.index == c.end }
        guard let s = s, let e = e else { return "" }
        return "\(s.start)-\(e.end)"
    }

    public static func nowMinutes() -> Int {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        let c = cal.dateComponents([.hour, .minute], from: Date())
        return (c.hour ?? 0) * 60 + (c.minute ?? 0)
    }

    /// 今天正在上的课 / 下一节课
    public static func currentAndNext(_ todayCourses: [Course]) -> (live: Course?, next: Course?) {
        let now = nowMinutes()
        var live: Course? = nil
        var next: Course? = nil
        for c in todayCourses.sorted(by: { $0.start < $1.start }) {
            guard let s = winter.first(where: { $0.index == c.start }),
                  let e = winter.first(where: { $0.index == c.end }) else { continue }
            let sm = minutes(s.start), em = minutes(e.end)
            if now >= sm && now < em { live = c }
            if sm > now && next == nil { next = c }
        }
        return (live, next)
    }
}
