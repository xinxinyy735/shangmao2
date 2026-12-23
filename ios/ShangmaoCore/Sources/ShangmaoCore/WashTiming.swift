import Foundation

public struct WashTiming: Codable {
    public private(set) var end: Date?
    public private(set) var lastMinutes = 0
    public init() {}

    // Whole minutes can repeat across polls. Do not restart that minute every time.
    public mutating func update(minutes: Int, now: Date) {
        guard minutes > 0, minutes <= 1440 else {
            end = nil
            lastMinutes = 0
            return
        }
        let target = now.addingTimeInterval(Double(minutes * 60))
        if let previous = end, previous > now,
           (lastMinutes == minutes || abs(previous.timeIntervalSince(target)) < 45) {
            lastMinutes = minutes
            return
        }
        lastMinutes = minutes
        end = target
    }

    /// 用订单推算出的结束时间直接设置倒计时（官方没有剩余时间接口：createTime + markMinutes）。
    public mutating func setEnd(_ target: Date, now: Date) {
        guard target > now, target.timeIntervalSince(now) <= 86400 else {
            end = nil
            lastMinutes = 0
            return
        }
        if let previous = end, abs(previous.timeIntervalSince(target)) < 45 { return }
        end = target
        lastMinutes = max(1, Int(ceil(target.timeIntervalSince(now) / 60)))
    }

    public func remaining(at now: Date) -> String? {
        guard let delta = end?.timeIntervalSince(now), delta > 0, delta <= 86400 else { return nil }
        let seconds = Int(ceil(delta))
        return String(format: "%02d:%02d", seconds / 60, seconds % 60)
    }
}
