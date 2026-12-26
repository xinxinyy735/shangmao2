import Foundation

/// Associate status and time with the same order and machine. Creation time is
/// intentionally excluded: payment, queueing and device startup can take minutes.
public struct WashOrderState {
    public let id: String
    public let status: String
    public let devices: [String]
    public let deadline: Date?
    public var active:Bool { status == "2" }
    public var completed:Bool { status == "3" }
    public var closed:Bool { ["1","4","5"].contains(status) }

    public func resolveStatus(machine:String, observedZero:Bool) -> String {
        if completed { return machine == "idle" && observedZero ? "completed" : "verifying" }
        if closed { return "closed" }
        if active && machine == "idle" { return "running" }
        return machine
    }

    public func estimatedEnd(minutes:Int, measured:Date) -> Date? {
        guard let end = deadline else { return nil }
        if minutes > 0 && measured.addingTimeInterval(Double(minutes) * 60).timeIntervalSince(end) > 120 { return nil }
        return end
    }

    /// A trade number is passed as orderNo to the payment service. An orderId
    /// belongs to the machine service and can differ from the payment number.
    public static func paymentNumber(_ row:[String:Any]) -> String {
        for key in ["tradeNo","orderNo","orderId"] {
            let value = CampusValue.text(row[key])
            if !value.isEmpty && value.lowercased() != "null" { return value }
        }
        return ""
    }

    public init?(_ row:[String:Any], order:String, goods:String, now:Date) {
        let numbers = ["id","orderId","orderNo","tradeNo"].map { CampusValue.text(row[$0]) }.filter { !$0.isEmpty }
        guard let number = numbers.first, order.isEmpty || numbers.contains(order) else { return nil }
        var devices = (row["lineItems"] as? [[String:Any]] ?? []).map { CampusValue.text($0["goodsId"]) }
        devices.append(CampusValue.text(row["goodsId"]))
        devices.removeAll { $0.isEmpty }
        if !devices.isEmpty && !goods.isEmpty && !devices.contains(goods) { return nil }
        if order.isEmpty && (goods.isEmpty || !devices.contains(goods)) { return nil }
        self.devices = devices
        id = number
        status = CampusValue.text(row["orderStatus"])
        guard ["0","1","2","3","4","5"].contains(status) else { return nil }
        let stamp = CampusValue.text(row["completeTime"])
        let end:Date?
        if let n = Double(stamp), n.isFinite, stamp.count == 10 || stamp.count == 13 {
            end = Date(timeIntervalSince1970: stamp.count == 13 ? n/1000 : n)
        } else {
            let fmt = DateFormatter()
            fmt.locale = Locale(identifier:"en_US_POSIX")
            fmt.timeZone = TimeZone(identifier:"Asia/Shanghai")
            fmt.dateFormat = "yyyy-MM-dd HH:mm:ss"
            end = fmt.date(from:stamp) ?? ISO8601DateFormatter().date(from:stamp)
        }
        if status == "2", let end = end, (0...86400).contains(end.timeIntervalSince(now)), end > now {
            deadline = end
        } else { deadline = nil }
    }
}
