import Foundation
import CryptoKit

/// 胖乖生活（qiekj）洗衣机状态查询，纯接口（参照 1.x 版 PgWash.java）
enum PgWash {
    private static let base = "https://userapi.qiekj.com"
    private static let secret = "nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o="
    private static let channel = "android_app"
    private static let version = "1.151.1"
    private static let ua = "QEUser/1.151.1 (com.qiekj.user; build:402; Android 13; userChannel:android_app; version:1.151.1) OkHttp/4.12.0"
    static var token: String {
        get { UserDefaults.standard.string(forKey: "pg.token") ?? "guest" }
        set {
            let t = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            UserDefaults.standard.set(t.isEmpty ? "guest" : t, forKey: "pg.token")
        }
    }

    static var loggedIn: Bool {
        let t = token
        return !t.isEmpty && t != "guest"
    }

    private static let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_.~")

    static func sha256(_ s: String) -> String {
        let d = SHA256.hash(data: Data(s.utf8))
        return d.map { String(format: "%02x", $0) }.joined()
    }

    static func normalizeCode(_ raw: String) -> String {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { return "" }
        for key in ["NQT=", "SN="] {
            if let r = s.range(of: key) {
                var t = String(s[r.upperBound...])
                if let amp = t.firstIndex(of: "&") { t = String(t[..<amp]) }
                return t
            }
        }
        return s
    }

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    private static func call(_ path: String, _ fields: [String: String]) -> [String: Any]? {
        let ts = String(Int(Date().timeIntervalSince1970 * 1000))
        let sign = sha256("appSecret=\(secret)&channel=\(channel)&timestamp=\(ts)&token=\(token)&version=\(version)&\(path)")
        var body = fields.map { "\(enc($0.key))=\(enc($0.value))" }.joined(separator: "&")
        if !fields.keys.contains("token") {
            if !body.isEmpty { body += "&" }
            body += "token=" + enc(token)
        }
        guard let url = URL(string: base + path) else { return nil }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.httpBody = body.data(using: .utf8)
        req.timeoutInterval = 20
        req.setValue(token, forHTTPHeaderField: "Authorization")
        req.setValue(version, forHTTPHeaderField: "Version")
        req.setValue(channel, forHTTPHeaderField: "channel")
        req.setValue(ts, forHTTPHeaderField: "timestamp")
        req.setValue(sign, forHTTPHeaderField: "sign")
        req.setValue("Xiaomi", forHTTPHeaderField: "phoneBrand")
        req.setValue("tgu-imei", forHTTPHeaderField: "imei")
        req.setValue("wash", forHTTPHeaderField: "categoryCode")
        req.setValue("39.903179", forHTTPHeaderField: "lat")
        req.setValue("116.397755", forHTTPHeaderField: "lng")
        req.setValue(ua, forHTTPHeaderField: "User-Agent")
        req.setValue("application/x-www-form-urlencoded;charset=UTF-8", forHTTPHeaderField: "Content-Type")

        let sem = DispatchSemaphore(value: 0)
        var out: [String: Any]?
        URLSession.shared.dataTask(with: req) { data, _, _ in
            if let d = data, let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] { out = o }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 25)
        return out
    }

    static func sendCode(_ phone: String) -> [String: Any] {
        let r = call("/common/sms/sendCode", ["phone": phone, "template": "1"])
        let ok = (r?["code"] as? Int ?? -1) == 0
        return ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "已发送" : "发送失败")]
    }

    static func login(_ phone: String, _ verify: String) -> [String: Any] {
        let r = call("/user/reg", ["channel": channel, "phone": phone, "verify": verify])
        let data = r?["data"] as? [String: Any]
        let tok = data?["token"] as? String ?? ""
        if (r?["code"] as? Int ?? -1) == 0 && !tok.isEmpty {
            token = tok
            return ["ok": true, "msg": "登录成功"]
        }
        return ["ok": false, "msg": (r?["msg"] as? String) ?? "登录失败"]
    }

    static func query(_ raw: String) -> [String: Any] {
        let code = normalizeCode(raw)
        if code.isEmpty { return ["ok": false, "msg": "先扫码或粘贴机器码"] }
        guard let scan = call("/goods/scan/v2", ["NQT": code]) else {
            return ["ok": false, "msg": "扫码接口没返回"]
        }
        if (scan["code"] as? Int ?? -1) != 0 {
            return ["ok": false, "msg": (scan["msg"] as? String) ?? "扫码失败"]
        }
        let sd = scan["data"] as? [String: Any]
        guard let goodsId = sd?["id"] as? String, !goodsId.isEmpty else {
            return ["ok": false, "msg": "这台机器没绑定商家"]
        }
        let det = call("/goods/normal/details", ["goodsId": goodsId])?["data"] as? [String: Any]
        let sku = call("/goods/normal/skus", ["goodsId": goodsId])?["data"] as? [[String: Any]] ?? []
        let errCode = (det?["deviceErrorCode"]).map { "\($0)" } ?? ""
        let remain = det?["remainTime"] as? Int ?? 0
        let kind: String
        if errCode.isEmpty && remain == 0 { kind = "idle" }
        else if errCode == "2" || remain > 0 { kind = "running" }
        else if errCode == "7" { kind = "reserved" }
        else if errCode == "4111" { kind = "disabled" }
        else if errCode == "4204" || errCode == "99" { kind = "offline" }
        else if errCode == "-100" || errCode == "4000" || errCode == "4107" || errCode == "5023" { kind = "fault" }
        else { kind = "unknown" }
        let orgId = (det?["orgId"] as? String) ?? (sd?["orgId"] as? String) ?? ""
        return [
            "ok": true,
            "goodsId": goodsId,
            "name": det?["name"] as? String ?? "",
            "orgName": det?["orgName"] as? String ?? "",
            "orgId": orgId,
            "status": kind,
            "remain": remain,
            "skus": sku
        ]
    }

    static func statusText(_ k: String) -> String {
        switch k {
        case "idle": return "空闲"
        case "running": return "使用中"
        case "reserved": return "已预约"
        case "offline": return "离线"
        case "fault": return "故障"
        case "disabled": return "停用"
        default: return "未知"
        }
    }

    // ---------- 下单 / 支付 / 订单 ----------

    static func createTrade(goodsId: String, skuId: String, orgId: String) -> [String: Any] {
        let promotions = "[{\"assetId\":\"0\",\"oldPromotionId\":\"3482\",\"orgId\":\"" + orgId
            + "\",\"promotionId\":\"0\",\"promotionType\":\"4\"}]"
        let items = "[{\"amount\":\"1\",\"goodsId\":\"" + goodsId + "\",\"num\":\"1\",\"skuId\":\""
            + skuId + "\",\"soldType\":\"1\"}]"
        let r = call("/trade/create", ["promotions": promotions, "items": items])
        let ok = (r?["code"] as? Int ?? -1) == 0
        var out: [String: Any] = ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "下单成功" : "下单失败")]
        if ok, let d = r?["data"] as? [String: Any] { out["orderNo"] = d["orderId"] as? String ?? "" }
        return out
    }

    static func prePay(_ orderNo: String, _ payType: Int) -> [String: Any] {
        let r = call("/pay/unify/prePay", ["orderNo": orderNo, "payType": String(payType)])
        let ok = (r?["code"] as? Int ?? -1) == 0
        let d = r?["data"] as? [String: Any]
        return ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "ok" : "取支付串失败"),
                "prepayParam": d?["prepayParam"] as? String ?? ""]
    }

    static func walletPay(_ orderNo: String) -> [String: Any] {
        let r = call("/pay/unify/pay", ["orderNo": orderNo, "payType": "2"])
        let ok = (r?["code"] as? Int ?? -1) == 0
        return ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "支付成功" : "余额支付失败")]
    }

    static func payStatus(_ orderNo: String, _ payType: Int) -> [String: Any] {
        let r = call("/order/pay_status", ["orderNo": orderNo, "payType": String(payType)])
        let paid = r?["data"] as? Bool ?? false
        return ["ok": (r?["code"] as? Int ?? -1) == 0, "paid": paid,
                "msg": (r?["msg"] as? String) ?? (paid ? "已支付" : "未支付")]
    }
}
