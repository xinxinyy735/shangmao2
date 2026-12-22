import Foundation

/// Monetary fields from queryCard are in fen. The two ledgers must not be added.
public struct CardBalances: Equatable {
    public let card: String?
    public let electronic: String?

    public init?(_ reply: [String:Any]) {
        guard let data = reply["data"] as? [String:Any],
              ["", "0"].contains(CampusValue.text(data["retcode"])),
              let cards = data["card"] as? [[String:Any]], !cards.isEmpty else { return nil }
        let account = CampusValue.text(data["account"])
        let matches = account.isEmpty ? cards : cards.filter { CampusValue.text($0["account"]) == account }
        guard matches.count == 1, let selected = matches.first else { return nil }
        card = Self.money(selected["db_balance"])
        let accounts = selected["accinfo"] as? [[String:Any]]
        let wallet = accounts?.first { CampusValue.text($0["name"]) == "电子账户" }
        electronic = Self.money(wallet?["balance"]) ?? Self.money(selected["elec_accamt"])
        guard card != nil || electronic != nil else { return nil }
    }

    private static func money(_ field: Any?) -> String? {
        guard let cents = Int64(CampusValue.text(field)), (-9999999999...9999999999).contains(cents) else { return nil }
        let n = abs(cents)
        return (cents < 0 ? "-" : "") + "\(n/100)." + String(format:"%02d",Int(n%100))
    }
}

public enum TopUpChoice {
    public static let amounts = [10,50,100]
    public static let channels = ["支付宝","微信支付"]
}
