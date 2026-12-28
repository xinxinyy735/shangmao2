import SwiftUI
import ShangmaoCore

@main
struct ShangmaoApp: App {
    @StateObject private var model = AppModel()
    @StateObject private var checkout = WashCheckout()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup { RootView().environmentObject(model).environmentObject(checkout)
            .onChange(of:phase) { state in
                if state == .active { checkout.resume(); model.refreshDay(); CampusNotice.check() }
            }
            .onReceive(Timer.publish(every:1,on:.main,in:.common).autoconnect()) { time in
                if phase == .active { CampusNotice.check() }
                if phase == .active && Int(time.timeIntervalSince1970 / 60) != model.lastMinute { model.refreshDay() }
            }
            .onOpenURL { url in
                // 支付完成后微信/支付宝会跳到 shangmao2://pay/result?...（App 自定义 scheme）→ 回到助手界面
                if url.scheme?.lowercased() == "shangmao2" {
                    checkout.resume()
                    NotificationCenter.default.post(name: .tguPayReturn, object: url)
                }
            } }
    }
}

extension Notification.Name {
    static let tguPayReturn = Notification.Name("tgu.pay.return")
}

final class AppModel: ObservableObject {
    @Published var courses: [Course] = []
    @Published private(set) var day = AppModel.teachingDay()
    @Published var previewWeek: Int?
    var week:Int { day.page }
    var displayedWeek:Int { min(AppModel.total,previewWeek ?? week) }

    static func teachingDay(_ date:Date = Date()) -> TeachingDay {
        TeachingDay(date:date,monday:semesterStart(),count:total)
    }
    var lastMinute = Int(Date().timeIntervalSince1970 / 60)
    func refreshDay(reset:Bool = false) {
        lastMinute = Int(Date().timeIntervalSince1970 / 60)
        let next = Self.teachingDay()
        if reset || next.week != day.week || next.weekday != day.weekday {
            previewWeek = nil
            day = next
        } else if next.minute != day.minute {
            day = next
        }
    }

    let creds = Creds()
    private let coursesKey = "sm.courses.v2"

    init() {
        if let data = UserDefaults.standard.data(forKey: coursesKey),
           let list = try? JSONDecoder().decode([Course].self, from: data) {
            courses = list
        }
        #if targetEnvironment(simulator)
        if ProcessInfo.processInfo.arguments.contains("-previewTab") {
            if UserDefaults.standard.bool(forKey:"previewAgenda") {
                let day = AppModel.todayWeekday()
                courses = [Course(name:"商务沟通",teacher:"王老师",room:"A203",day:day,start:1,end:2,ranges:[[1,18]]),
                           Course(name:"高等数学",teacher:"陈老师",room:"A105",day:day,start:3,end:4,ranges:[[1,18]])]
                return
            }
            courses = ["大学英语","高等数学","体育","跨境电子商务实务","商务沟通","会计基础","信息技术"].enumerated().map { index, title in
                let start = (index % 3)*2+1
                return Course(name:title,teacher:"王老师",room:"A20"+String(index),day:index+1,start:start,end:start+1,ranges:[[1,18]])
            }
        }
        #endif
    }

    static var calendar: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        cal.firstWeekday = 2
        return cal
    }

    /// 2026-09-07（周一）为第一周
    static func semesterStart() -> Date {
        if let value = UserDefaults.standard.string(forKey: "termStart") {
            let formatter = DateFormatter()
            formatter.calendar = calendar
            formatter.timeZone = calendar.timeZone
            formatter.dateFormat = "yyyy-MM-dd"
            if let date = formatter.date(from:value) { return date }
        }
        var c = DateComponents()
        c.year = 2026
        c.month = 9
        c.day = 7
        return calendar.date(from: c) ?? Date()
    }

    static func todayWeekday() -> Int {
        let w = calendar.component(.weekday, from: Date())
        return w == 1 ? 7 : w - 1
    }

    static func date(week: Int, day: Int) -> Date {
        let cal = calendar
        let base = cal.date(byAdding: .day, value: (week - 1) * 7 + (day - 1), to: semesterStart()) ?? Date()
        return base
    }

    static func todayText() -> String {
        let cal = calendar
        let c = cal.dateComponents([.month, .day], from: Date())
        return "\(c.month ?? 0)月\(c.day ?? 0)日"
    }

    func save() {
        if let data = try? JSONEncoder().encode(courses) {
            UserDefaults.standard.set(data, forKey: coursesKey)
        }
    }

    func apply(json: String) {
        let list = Course.parse(json: json)
        if list.isEmpty { return }
        courses = list
        save()
    }

    func importJSON(_ text: String) -> Bool {
        let list = Course.parse(json: text)
        guard !list.isEmpty, let object = try? JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String:Any],
              let rows = object["courses"] as? [[String:Any]], rows.count == list.count else { return false }
        courses = list
        save()
        return true
    }

    func clearCourses() {
        courses = []
        save()
    }

    func exportJSON() -> String {
        let arr = courses.map { c -> [String: Any] in
            ["name": c.name, "teacher": c.teacher, "room": c.room,
             "day": c.day, "start": c.start, "end": c.end,
             "ranges": c.ranges]
        }
        let obj: [String: Any] = ["week": week, "courses": arr]
        if let data = try? JSONSerialization.data(withJSONObject: obj, options: [.prettyPrinted, .sortedKeys]),
           let s = String(data: data, encoding: .utf8) {
            return s
        }
        return "{}"
    }
}
