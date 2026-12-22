import Foundation

// Paths checked against both campus catalogs. No host, account or session data here.
public enum CardResource: String, CaseIterable {
    case balance = "/berserker-app/ykt/tsm/queryCard"
    case profile = "/berserker-base/user"
    case payment = "/berserker-app/ykt/tsm/batchGetBarCodeGet"
    case transactions = "/berserker-search/search/personal/turnover"
    case totals = "/berserker-search/statistics/turnover/count"
}

public enum CampusCardData {
    public static let mobileEntry = "/qljfwapp/sys/lwPsXykApp/*default/index.do"
    public static let information = "/qljfwapp/sys/lwPsXykApp/modules/WisCardViewController/getWisCardInformation.do"

    // The catalog describes read endpoints but not the JSON envelopes.
    // Fail closed on transport errors or explicit rejection, even with a data field.
    public static func response(status: Int, text: String) -> [String:Any]? {
        guard (200..<300).contains(status),
              let json = try? JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String:Any],
              accepted(json) else { return nil }
        return json
    }

    private static func accepted(_ object: [String:Any]) -> Bool {
        for key in ["success","ok"] {
            if let flag = object[key] as? Bool, !flag { return false }
            if ["0","false","fail","failed"].contains(CampusValue.text(object[key]).lowercased()) { return false }
        }
        if let error = object["error"], !(error is NSNull),
           !["0","false"].contains(CampusValue.text(error).lowercased()),
           (error as? String) != "" { return false }
        for key in ["status","code"] {
            let value = CampusValue.text(object[key]).lowercased()
            if ["fail","failed","error","denied","unauthorized","forbidden"].contains(value) { return false }
            if let n = Int(value), n < 0 || (400...599).contains(n) { return false }
        }
        return true
    }

    // Only accept a single current user's explicitly labelled balance. Unknown
    // units must not be guessed from the number of digits or a card number.
    public static func balance(_ root: [String:Any], user: String) -> String? {
        guard !user.isEmpty else { return nil }
        var value = root
        for _ in 0..<6 {
            guard accepted(value) else { return nil }
            for field in ["studentNo","studentId","xh","XH","学号","学工号"] {
                let owner = CampusValue.text(value[field])
                if !owner.isEmpty && owner != user { return nil }
            }
            for key in ["balanceYuan","余额（元）","余额(元)","balanceFen","余额（分）","余额(分)",
                        "balance","cardBalance","余额","校园卡余额","YE","ye"] {
                guard let raw = value[key], !(raw is NSNull) else { continue }
                if let number = raw as? NSNumber, String(cString: number.objCType) == "c" { return nil }
                var text = CampusValue.text(raw)
                let unit = CampusValue.text(value["unit"])
                var fen = key == "balanceFen" || key.contains("分") || unit == "分"
                var yuan = key == "balanceYuan" || key.contains("元") || unit == "元"
                if text.hasSuffix("分") { fen = true; text.removeLast() }
                if text.hasSuffix("元") { yuan = true; text.removeLast() }
                if text.hasPrefix("¥") || text.hasPrefix("￥") { yuan = true; text.removeFirst() }
                text = text.trimmingCharacters(in:.whitespaces)
                guard fen != yuan,
                      text.range(of:fen ? #"^-?[0-9]{1,10}$"# : #"^-?[0-9]{1,8}(\.[0-9]{1,2})?$"#,
                                 options:.regularExpression) != nil,
                      let n = Double(text) else { return nil }
                return String(format:"%.2f 元",fen ? n / 100 : n)
            }
            let children = ["data","datas","result","rows","getWisCardInformation","cardInfo"].compactMap { value[$0] }
            guard children.count == 1 else { return nil }
            if let next = children[0] as? [String:Any] { value = next }
            else if let list = children[0] as? [[String:Any]], list.count == 1 { value = list[0] }
            else { return nil }
        }
        return nil
    }

    public static func readBalance(user: String, open: (String) -> (Int,String),
                                   post: (String) -> (Int,String)) -> String? {
        guard !user.isEmpty else { return nil }
        let page = open(mobileEntry)
        guard (200..<300).contains(page.0), !page.1.isEmpty,
              !["登录页","权限提示页"].contains(TimetableParser.pageDescription(page.1)) else { return nil }
        let result = post(information)
        guard let object = response(status:result.0,text:result.1) else { return nil }
        return balance(object,user:user)
    }
}
