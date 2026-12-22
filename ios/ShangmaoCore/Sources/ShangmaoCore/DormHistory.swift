import Foundation

public struct DormRecord: Codable, Equatable {
    public let date: String
    public let room: String
    public let score: Double
    public var summary: String { "\(date) · \(room) · \(String(format:"%.1f",score)) 分" }
}

public enum DormHistory {
    public enum Failure: LocalizedError {
        case invalid
        public var errorDescription: String? { "宿舍卫生接口没有返回有效检查记录，已保留本机数据。" }
    }
    private static func string(_ value:Any?) -> String {
        if let text = value as? String { return text.trimmingCharacters(in:.whitespacesAndNewlines) }
        return (value as? NSNumber)?.stringValue ?? ""
    }
    public static func parse(_ object:[String:Any]) throws -> [DormRecord] {
        guard let data = object["datas"] as? [String:Any],
              let section = data["sswsxs_sswsxsbg"] as? [String:Any],
              let rows = section["rows"] as? [[String:Any]] else { throw Failure.invalid }
        return try rows.prefix(30).map { row in
            let date = string(row["JCRQ"])
            let room = [string(row["SSLMC"]),string(row["FJH"])].filter { !$0.isEmpty }.joined(separator:"-")
            guard !date.isEmpty, !room.isEmpty, let score = Double(string(row["FS"])), score.isFinite else { throw Failure.invalid }
            return DormRecord(date:date,room:room,score:score)
        }.sorted { $0.date > $1.date }
    }
    public static func load(_ user:String, defaults:UserDefaults = .standard) -> [DormRecord] {
        guard !user.isEmpty, let bytes = defaults.data(forKey:"dorm.records."+user) else { return [] }
        return (try? JSONDecoder().decode([DormRecord].self,from:bytes)) ?? []
    }
    public static func save(_ records:[DormRecord], user:String, defaults:UserDefaults = .standard) throws {
        guard !records.isEmpty, !user.isEmpty else { return }
        defaults.set(try JSONEncoder().encode(records),forKey:"dorm.records."+user)
    }
}
