import Foundation

/// 一门课（一个课表格子）
public struct Course: Codable, Identifiable, Hashable {
    public let name: String
    public let teacher: String
    public let room: String
    public let day: Int      // 1 = 周一 ... 7 = 周日
    public let start: Int    // 起始节
    public let end: Int      // 结束节
    public let ranges: [[Int]]   // 周次区间 [[6,9],[11,17]]

    public var id: String { "\(name)|\(day)|\(start)|\(end)|\(room)|\(teacher)" }

    public init(name: String, teacher: String, room: String, day: Int, start: Int, end: Int, ranges: [[Int]]) {
        self.name = name
        self.teacher = teacher
        self.room = room
        self.day = day
        self.start = start
        self.end = end
        self.ranges = ranges
    }

    public func active(in week: Int) -> Bool {
        ranges.contains { $0.count >= 2 && week >= $0[0] && week <= $0[1] }
    }

    public static func intVal(_ v: Any?) -> Int {
        if let i = v as? Int { return i }
        if let d = v as? Double { return Int(exactly:d) ?? 0 }
        if let n = v as? NSNumber { return n.intValue }
        if let s = v as? String { return Int(s) ?? 0 }
        return 0
    }

    /// 解析 extract.js 返回的 JSON
    public static func parse(json: String) -> [Course] {
        guard let data = json.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let list = obj["courses"] as? [[String: Any]] else { return [] }
        var out: [Course] = []
        for it in list {
            let name = (it["name"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if name.isEmpty { continue }
            var ranges: [[Int]] = []
            if let rr = it["ranges"] as? [[Any]] {
                for pair in rr {
                    let a = intVal(pair.first)
                    let b = intVal(pair.last)
                    if a > 0 && b > 0 { ranges.append([a, b]) }
                }
            }
            if ranges.isEmpty, let w = it["weeks"] as? [Any], w.count >= 2 {
                let a = intVal(w[0])
                let b = intVal(w[1])
                if a > 0 && b > 0 { ranges.append([a, b]) }
            }
            let day = intVal(it["day"])
            let start = intVal(it["start"])
            let end = intVal(it["end"])
            guard (1...7).contains(day), (1...13).contains(start), end >= start, end <= 13,
                  !ranges.isEmpty, ranges.allSatisfy({ $0[0] <= $0[1] && $0[1] <= 52 }) else { continue }
            out.append(Course(name: name,
                              teacher: (it["teacher"] as? String) ?? "",
                              room: (it["room"] as? String) ?? "",
                              day: intVal(it["day"]),
                              start: intVal(it["start"]),
                              end: intVal(it["end"]),
                              ranges: ranges))
        }
        return out
    }
}
