import Foundation

public struct RepairRecord {
    public let status: String
    public let location: String
    public let date: String
    public let category: String
    public let detail: String

    private init(_ row: [String: Any]) {
        func text(_ keys: String...) -> String {
            for key in keys {
                let value = CampusValue.text(row[key])
                if !value.isEmpty && value.lowercased() != "null" { return value }
            }
            return ""
        }
        let name = text("BXZT_DISPLAY", "BXZTMC", "BXZT")
        status = name.isEmpty ? "状态待更新" : name
        location = text("GZDD", "BXDD")
        date = text("BXSJ", "SQSJ", "BXRQ")
        category = text("BXLXMC", "BXLX_DISPLAY", "BXMC")
        detail = text("BXNR", "GZMS", "BZ")
    }

    // Missing rows means the query failed. Only an explicit empty list is "no repairs".
    public static func list(from response: [String: Any]) -> [RepairRecord]? {
        guard let data = response["datas"] as? [String: Any],
              let page = data["bxjlcxbg"] as? [String: Any],
              let rows = page["rows"] as? [[String: Any]] else { return nil }
        return rows.prefix(12).map { RepairRecord($0) }
    }
}
