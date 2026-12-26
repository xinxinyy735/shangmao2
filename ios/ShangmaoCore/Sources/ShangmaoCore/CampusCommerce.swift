import Foundation
import CoreFoundation

public enum CampusValue {
    public static func text(_ value:Any?) -> String {
        if let s = value as? String { return s.trimmingCharacters(in:.whitespacesAndNewlines) }
        guard let n = value as? NSNumber, CFGetTypeID(n) != CFBooleanGetTypeID() else { return "" }
        return n.stringValue
    }
    public static func amount(_ value:Any?) -> Double? {
        guard let number = Double(text(value)), number.isFinite else { return nil }
        return number
    }
    public static func success(_ value:Any?) -> Bool { text(value) == "0" }
    public static func paid(_ result:[String:Any]) -> Bool {
        guard success(result["code"]) else { return false }
        if let flag = result["data"] as? NSNumber, CFGetTypeID(flag) == CFBooleanGetTypeID() { return flag.boolValue }
        return ["true","1"].contains(text(result["data"]).lowercased())
    }
    public static func cardCode(_ input:Any?) -> String? {
        guard let item = (input as? [Any])?.first else { return nil }
        let first: Any
        if let fields = item as? [String: Any] {
            guard let value = fields["barcode"] as? String ?? fields["code"] as? String else { return nil }
            first = value
        } else {
            first = item
        }
        if let n = first as? NSNumber, !(n is NSDecimalNumber), ["d","f"].contains(String(cString:n.objCType)) { return nil }
        let code = text(first)
        guard !code.isEmpty, code.utf8.allSatisfy({ (48...57).contains($0) }) else { return nil }
        return code
    }
    public static func alipayURL(_ payload:String) -> URL? {
        guard !payload.isEmpty, payload.utf8.count <= 16384,
              let suffix = payload.addingPercentEncoding(withAllowedCharacters:CharacterSet(charactersIn:"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")) else { return nil }
        return URL(string:"alipays://platformapi/startapp?appId=20000125&orderSuffix=" + suffix)
    }
}

public struct WashPlan: Identifiable {
    public let id:String
    public let title:String
    public let feature:String
    public let price:String
    public init?(_ json:[String:Any]) {
        let sku = CampusValue.text(json["skuId"])
        guard !sku.isEmpty else { return nil }
        id = sku
        let name = CampusValue.text(json["name"])
        title = name.isEmpty ? "洗衣套餐" : name
        feature = CampusValue.text(json["feature"])
        guard let value = CampusValue.amount(json["discountPrice"]) ?? CampusValue.amount(json["price"]),
              value >= 0 else { return nil }
        price = String(format:"%.2f",value)
    }
}

public struct WashOrder: Codable {
    public let number:String
    public let machine:String
    public let plan:String
    public let price:String
    public let code:String
    public var method:Int
    public var goods:String?
    public var syncRequested:Bool?
    // nil for orders saved by an older version, "" for orderNo-only lookups.
    public var orderID:String?
    public var prepaid:Bool?
    public init(number:String,machine:String,plan:WashPlan,code:String,goods:String? = nil) {
        self.goods = goods
        self.number = number
        self.machine = machine
        self.plan = plan.title
        self.price = plan.price
        self.code = code
        method = 0
    }
    public var summary:String { "\(machine) · \(plan) · ¥\(price)" }
}
