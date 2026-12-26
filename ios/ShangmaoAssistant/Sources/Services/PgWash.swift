import Foundation
import CoreFoundation
import ShangmaoCore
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
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        return FlowFixture.isWash
        #else
        let t = token
        return !t.isEmpty && t != "guest"
        #endif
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
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        return FlowFixture.wash(path,fields)
        #else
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
        #endif
    }

    static func sendCode(_ phone: String) -> [String: Any] {
        let r = call("/common/sms/sendCode", ["phone": phone, "template": "1"])
        let ok = CampusValue.success(r?["code"])
        return ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "已发送" : "发送失败")]
    }

    static func login(_ phone: String, _ verify: String) -> [String: Any] {
        let r = call("/user/reg", ["channel": channel, "phone": phone, "verify": verify])
        let data = r?["data"] as? [String: Any]
        let tok = data?["token"] as? String ?? ""
        if CampusValue.success(r?["code"]) && !tok.isEmpty {
            token = tok
            return ["ok": true, "msg": "登录成功"]
        }
        return ["ok": false, "msg": (r?["msg"] as? String) ?? "登录失败"]
    }

    static func detail(_ number:String, goods:String, byNumber:Bool = false) -> WashOrderState? {
        guard !number.isEmpty,
              let r = call("/order/detail", [(byNumber ? "orderNo" : "orderId"):number]), CampusValue.success(r["code"]),
              let row = r["data"] as? [String:Any] else { return nil }
        return WashOrderState(row,order:number,goods:goods,now:Date())
    }

    // For an independently scanned machine, verify goodsId in the detail before
    // associating an order. Names alone are not unique across laundries.
    private static func runningOrder(goods:String, name:String) -> WashOrderState? {
        guard let r = call("/order/list", ["page":"1","pageSize":"10","orderStatus":""]),
              CampusValue.success(r["code"]) else { return nil }
        let rows = (r["data"] as? [String:Any])?["items"] as? [[String:Any]] ?? r["data"] as? [[String:Any]] ?? []
        for row in rows where CampusValue.text(row["orderStatus"]) == "2" {
            let linked = WashOrderState(row,order:"",goods:goods,now:Date())
            if linked == nil && (name.isEmpty || CampusValue.text(row["machineName"]) != name) { continue }
            let id = ["id","orderId","orderNo"].map { CampusValue.text(row[$0]) }.first { !$0.isEmpty } ?? ""
            if let d = detail(id,goods:linked == nil ? "" : goods), d.active,
               linked != nil || d.devices.contains(goods) { return d }
            if let linked = linked { return linked }
        }
        return nil
    }

    static func query(_ raw: String, trackingID: String? = nil, orderID:String = "") -> [String: Any] {
        let code = normalizeCode(raw)
        if code.isEmpty { return ["ok": false, "msg": "先扫码或粘贴机器码"] }
        var sd: [String:Any]?
        var goodsId = trackingID ?? ""
        if goodsId.isEmpty {
            guard let scan = call("/goods/scan/v2", ["NQT": code]) else {
                return ["ok": false, "msg": "扫码接口没返回"]
            }
            if !CampusValue.success(scan["code"]) {
                return ["ok": false, "msg": (scan["msg"] as? String) ?? "扫码失败"]
            }
            sd = scan["data"] as? [String: Any]
            goodsId = CampusValue.text(sd?["id"])
            guard !goodsId.isEmpty else {
                return ["ok": false, "msg": "这台机器没绑定商家"]
            }
        }
        let details = call("/goods/normal/details", ["goodsId": goodsId])
        guard CampusValue.success(details?["code"]), let det = details?["data"] as? [String:Any],
              !det.isEmpty else { return ["ok":false,"msg":"无法获取设备详情，请重新查询"] }
        let errCode = CampusValue.text(det["deviceErrorCode"])
        let measured = Date()
        let device = CampusValue.amount(det["remainTime"]) ?? 0
        let value = device > 0 ? device : CampusValue.amount(sd?["remainTime"]) ?? 0
        let remain = value > 0 && value <= 1440 ? Int(ceil(value)) : 0
        var kind: String
        if (errCode.isEmpty || errCode == "0") && remain == 0 { kind = "idle" }
        else if errCode == "2" || remain > 0 { kind = "running" }
        else if errCode == "7" { kind = "reserved" }
        else if errCode == "4111" { kind = "disabled" }
        else if errCode == "4204" || errCode == "99" { kind = "offline" }
        else if errCode == "-100" || errCode == "4000" || errCode == "4107" || errCode == "5023" { kind = "fault" }
        else { kind = "unknown" }
        let order: WashOrderState?
        if !orderID.isEmpty { order = detail(orderID,goods:goodsId) }
        else if kind == "running" { order = runningOrder(goods:goodsId,name:CampusValue.text(det["name"])) }
        else { order = nil }
        if let order = order { kind = order.resolveStatus(machine:kind,observedZero:CampusValue.amount(det["remainTime"]) == 0) }
        if !orderID.isEmpty && kind == "idle" { kind = "verifying" }
        let reply = trackingID == nil && kind == "idle" ? call("/goods/normal/skus", ["goodsId": goodsId]) : nil
        let sku = reply?["data"] as? [[String: Any]] ?? []
        let reason = CampusValue.success(reply?["code"]) ? "" : (reply?["msg"] as? String ?? "套餐查询失败")
        let orgId = CampusValue.text(det["orgId"] ?? sd?["orgId"])
        var out: [String: Any] = [
            "ok": true,
            "goodsId": goodsId,
            "name": det["name"] as? String ?? "",
            "orgName": det["orgName"] as? String ?? "",
            "orgId": orgId,
            "status": kind,
            "remain": remain,
            "skus": sku, "skuError":reason, "errMsg":CampusValue.text(det["deviceErrorMsg"])
        ]
        out["measured"] = measured
        if let order = order {
            out["orderNo"] = order.id
            if let end = order.estimatedEnd(minutes:remain, measured:measured) { out["endAt"] = end }
        }
        return out
    }

    static func statusText(_ k: String) -> String {
        switch k {
        case "completed": return "订单已完成"
        case "verifying": return "正在核对订单"
        case "closed": return "订单已关闭或退款"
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
        let promo = [["assetId":"0","oldPromotionId":"3482","orgId":orgId,"promotionId":"0","promotionType":"4"]]
        let lines = [["amount":"1","goodsId":goodsId,"num":"1","skuId":skuId,"soldType":"1"]]
        guard !goodsId.isEmpty, !skuId.isEmpty,
              let promoBytes = try? JSONSerialization.data(withJSONObject:promo),
              let itemBytes = try? JSONSerialization.data(withJSONObject:lines) else {
            return ["ok":false,"msg":"缺少设备或套餐信息"]
        }
        let promotions = String(decoding:promoBytes,as:UTF8.self)
        let items = String(decoding:itemBytes,as:UTF8.self)
        let r = call("/trade/create", ["promotions": promotions, "items": items])
        let ok = CampusValue.success(r?["code"])
        var out: [String: Any] = ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "下单成功" : "下单失败")]
        let data = r?["data"] as? [String:Any]
        let number = WashOrderState.paymentNumber(data ?? [:])
        out["orderId"] = CampusValue.text(data?["orderId"])
        if ok && !number.isEmpty { out["orderNo"] = number }
        else if !CampusValue.text(data?["incompleteOrderId"]).isEmpty {
            out = ["ok":false,"msg":"已有未完成订单，请先在胖乖中核对，避免重复下单。"]
        } else if ok || r == nil {
            out = ["ok":false,"msg":"未确认订单号，请先在胖乖核对订单，避免重复下单。"]
        }
        return out
    }

    static func prePay(_ orderNo: String, _ payType: Int, again:Bool) -> [String: Any] {
        let r = call("/pay/unify/prePay", ["orderNo": orderNo, "payType": String(payType), "againFlag":again ? "1" : "0"])
        let ok = CampusValue.success(r?["code"])
        let d = r?["data"] as? [String: Any]
        return ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "ok" : "取支付串失败"),
                "prepayParam": d?["prepayParam"] as? String ?? ""]
    }

    static func walletPay(_ orderNo: String) -> [String: Any] {
        let r = call("/pay/unify/pay", ["orderNo": orderNo, "payType": "2"])
        let ok = CampusValue.success(r?["code"])
        return ["ok": ok, "msg": (r?["msg"] as? String) ?? (ok ? "支付成功" : "余额支付失败")]
    }

    static func syncPaid(_ number:String, method:Int) -> Bool {
        let r = call("/order/sync", ["orderNo":number,"payType":String(method)])
        return CampusValue.success(r?["code"])
    }

    static func payStatus(_ orderNo: String, _ payType: Int) -> [String: Any] {
        let r = call("/order/pay_status", ["orderNo": orderNo, "payType": String(payType)])
        let paid = CampusValue.paid(r ?? [:])
        let known = (r?["data"] as? NSNumber).map { CFGetTypeID($0) == CFBooleanGetTypeID() } == true || ["true","false","0","1"].contains(CampusValue.text(r?["data"]).lowercased())
        return ["ok": CampusValue.success(r?["code"]), "paid": paid, "known":known,
                "msg": (r?["msg"] as? String) ?? (paid ? "已支付" : "未支付")]
    }
}
