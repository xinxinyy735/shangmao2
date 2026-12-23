import Foundation

/// A school day is independent of the week currently displayed in the pager.
public struct TeachingDay {
    public let week: Int?
    public let weekday: Int
    public let minute: Int
    public let page: Int

    public init(date: Date, monday: Date, count: Int) {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier:"Asia/Shanghai")!
        let days = calendar.dateComponents([.day], from:calendar.startOfDay(for:monday),
                                            to:calendar.startOfDay(for:date)).day ?? -1
        let index = days < 0 ? 0 : days / 7 + 1
        week = index > 0 && index <= count ? index : nil
        page = max(1,min(index,count))
        weekday = (calendar.component(.weekday,from:date) + 5) % 7 + 1
        minute = calendar.component(.hour,from:date)*60 + calendar.component(.minute,from:date)
    }

    public func courses(_ all:[Course]) -> [Course] {
        guard let week = week else { return [] }
        return all.filter { $0.day == weekday && $0.active(in:week) && $0.start >= 1 &&
            $0.start <= $0.end && $0.end <= SchoolPeriods.winter.count }.sorted { $0.start < $1.start }
    }

    public func live(_ course:Course) -> Bool {
        guard let week = week, course.active(in:week), weekday == course.day, course.start > 0,
              course.end >= course.start, course.end <= SchoolPeriods.winter.count else { return false }
        return minute >= SchoolPeriods.minutes(SchoolPeriods.winter[course.start-1].start) &&
               minute < SchoolPeriods.minutes(SchoolPeriods.winter[course.end-1].end)
    }
}
