import Foundation
import UserNotifications
import ShangmaoCore

/// 上课提醒：本地通知（UNUserNotificationCenter）
enum Reminders {
    static let keyOn = "remind.on"
    static let keyBefore = "remind.before"
    static let keyAt = "remind.atStart"

    static func requestAuth() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
    }

    static func reschedule(courses: [Course]) {
        let center = UNUserNotificationCenter.current()
        center.removeAllPendingNotificationRequests()
        let d = UserDefaults.standard
        guard (d.object(forKey: keyOn) as? Bool ?? true) else { return }
        let before = d.object(forKey: keyBefore) as? Bool ?? true
        let atStart = d.object(forKey: keyAt) as? Bool ?? true
        let mins = max(1, (d.object(forKey: "remind.minutes") as? Int) ?? 10)

        let cal = AppModel.calendar
        let now = Date()
        let semStart = AppModel.semesterStart()
        for off in 0..<7 {
            guard let day = cal.date(byAdding: .day, value: off, to: now) else { continue }
            let wd = cal.component(.weekday, from: day)
            let dayIdx = wd == 1 ? 7 : wd - 1
            let sod = cal.startOfDay(for: day)
            let days = cal.dateComponents([.day], from: cal.startOfDay(for: semStart), to: sod).day ?? 0
            let wk = days / 7 + 1
            for c in courses where c.day == dayIdx && c.active(in: wk) {
                guard let p = SchoolPeriods.winter.first(where: { $0.index == c.start }) else { continue }
                let m = SchoolPeriods.minutes(p.start)
                guard let base = cal.date(byAdding: .minute, value: m, to: sod) else { continue }
                if before {
                    let fire = base.addingTimeInterval(-Double(mins) * 60)
                    if fire > now { add(center, fire, "快上课了：" + c.name, "\(p.start) 上课 · \(c.room)") }
                }
                if atStart && base > now {
                    add(center, base, "上课了：" + c.name, "\(p.start) · \(c.room)")
                }
            }
        }
    }

    private static func add(_ center: UNUserNotificationCenter, _ date: Date, _ title: String, _ body: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        let interval = max(1, date.timeIntervalSinceNow)
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
        let req = UNNotificationRequest(identifier: "tgu-lesson-\(UUID().uuidString)", content: content, trigger: trigger)
        center.add(req)
    }
}
