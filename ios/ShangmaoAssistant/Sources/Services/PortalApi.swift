import Foundation
import ShangmaoCore
import CommonCrypto
import CryptoKit

/// 学校融合门户接口层（纯 HTTP，WKWebView / HTML 都不参与）
/// CAS 登录（AES-128-CBC）→ WebVPN → ehall → 门户 JSON → 教务 jsxsd
final class PortalApi {

    static let shared = PortalApi()

    private let client = "https://client.casb.jsbc.edu.cn:5443"
    private let casPath = "/https/webvpnf632aa79d797ca3e26392ad110ba91c1c5f45d96500c642f102d02b1dfa601fc"
    private let portalPath = "/https/webvpn867ff80c6a833af6ffd471764b0d4b7872725ffd1d963947cbdf8b64505b2832"
    private let jxsPath = "/https/webvpn9adfeeb952e8d7c3a6ee625ba0dd528b6a598f17a6f60bec01d57a751c95dbdf"
    private let xgPath = "/http/webvpn18c9366900fb94dc98ad5699dfc67f7769020123467be77462482dcb1f5ca4bb"
    private let onePath = "/http/webvpn84ef69015eaa70f26c6848fef65ad0483e6a97292b9be52f7900d322e9bbe7c5"
    private let ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private var jar: [String: String] = [:]

    private struct Resp { let status: Int; let headers: [String: String]; let text: String }

    // MARK: - HTTP

    private final class NoRedirect: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask,
                        willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest,
                        completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
        }
    }

    // A sync owns one ephemeral session. Keep it independent of campus service requests.
    private let timetableSession: URLSession?
    init(forTimetable: Bool = false) {
        if forTimetable {
            let config = URLSessionConfiguration.ephemeral
            config.urlCache = nil
            config.requestCachePolicy = .reloadIgnoringLocalCacheData
            config.timeoutIntervalForRequest = 25
            config.timeoutIntervalForResource = 45
            config.httpShouldSetCookies = true
            timetableSession = URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
        } else {
            timetableSession = nil
        }
    }
    deinit { timetableSession?.invalidateAndCancel() }

    private final class ResponseBox: @unchecked Sendable {
        var value = Resp(status:0,headers:[:],text:"")
        let ready = DispatchSemaphore(value:0)
    }

    // Called only on the background sync worker. Foundation handles content encoding,
    // response framing and scoped cookies, including on intermediate redirects.
    private func send(_ session:URLSession, _ url:URL, _ method:String,
                      _ headers:[String:String], _ body:String?, binary:Data? = nil) -> Resp {
        let result = ResponseBox()
        guard url.absoluteString.hasPrefix(client + "/") else { return result.value }
        var request = URLRequest(url:url)
        request.httpMethod = method
        request.httpShouldHandleCookies = true
        for (key,value) in headers { request.setValue(value,forHTTPHeaderField:key) }
        if let binary = binary { request.httpBody = binary }
        else if let body = body, method != "GET" { request.httpBody = Data(body.utf8) }
        let task = session.dataTask(with:request) { data,response,error in
            defer { result.ready.signal() }
            guard error == nil, let http = response as? HTTPURLResponse else { return }
            var fields:[String:String] = [:]
            if let location = http.value(forHTTPHeaderField:"Location") { fields["location"] = location }
            result.value = Resp(status:http.statusCode,headers:fields,text:TimetableParser.decode(data ?? Data()))
        }
        task.resume()
        guard result.ready.wait(timeout:.now()+50) == .success else {
            task.cancel()
            return Resp(status:0,headers:[:],text:"")
        }
        return result.value
    }

    private func cookieHeader() -> String {
        jar.map { "\($0.key)=\($0.value)" }.joined(separator: "; ")
    }

    private func store(_ cookies: [HTTPCookie]) {
        for c in cookies { jar[c.name] = c.value }
    }

    private func raq(_ url: String, method: String = "GET", headers: [String: String] = [:], body: String? = nil) -> Resp {
        guard let u = URL(string: url) else { return Resp(status: 0, headers: [:], text: "") }
        var hh = headers
        hh["User-Agent"] = ua
        hh["Accept-Language"] = "zh-CN,zh;q=0.9"
        if let session = timetableSession { return send(session,u,method,hh,body) }
        if !jar.isEmpty { hh["Cookie"] = cookieHeader() }
        // 全部走 RawHttp（NWConnection 手写 HTTP/1.1），与 Android HttpURLConnection + 手动 Cookie 行为一致；
        // URLSession 曾把 POST 发两次/丢 Cookie，导致 CAS execution 被消耗或 401
        let raw = RawHttp.send(url, method: method, headers: hh, body: body)
        if let sc = raw.headers["set-cookie"] { storeSetCookieValue(sc, u) }
        return Resp(status: raw.status, headers: raw.headers, text: raw.body)
    }

    private func storeSetCookieValue(_ raw: String, _ u: URL) {
        var pieces: [String] = [raw]
        if let re = try? NSRegularExpression(pattern: ",\\s*(?=[A-Za-z0-9_\\-]+=)") {
            let ns = raw as NSString
            var outP: [String] = []
            var last = 0
            for m in re.matches(in: raw, range: NSRange(location: 0, length: ns.length)) {
                outP.append(ns.substring(with: NSRange(location: last, length: m.range.location - last)))
                last = m.range.location + m.range.length
            }
            outP.append(ns.substring(from: last))
            pieces = outP
        }
        var parsed: [HTTPCookie] = []
        for piece in pieces {
            parsed.append(contentsOf: HTTPCookie.cookies(withResponseHeaderFields: ["Set-Cookie": piece], for: u))
        }
        store(parsed)
    }

    private func rewrite(_ u: String) -> String {
        guard let url = URL(string: u), let host = url.host else { return u }
        var prefix = ""
        if host == "authserver.jsbc.edu.cn" { prefix = casPath }
        else if host == "jwglqz.jsbc.edu.cn" { prefix = jxsPath }
        else if host == "ehall.jsbc.edu.cn" { prefix = portalPath }
        else if host == "xgxt.jsbc.edu.cn" { prefix = xgPath }
        else if host == "onecard.jsbc.edu.cn" { prefix = onePath }
        if prefix.isEmpty { return u }
        guard let parts = URLComponents(url:url,resolvingAgainstBaseURL:true) else { return u }
        let q = parts.percentEncodedQuery.map { "?" + $0 } ?? ""
        return client + prefix + parts.percentEncodedPath + q
    }

    private func follow(_ url: String, method: String = "GET", headers: [String: String] = [:], body: String? = nil, max: Int = 20) -> Resp {
        var curURL = url, curMethod = method, curHeaders = headers, curBody = body
        var r = raq(curURL, method: curMethod, headers: curHeaders, body: curBody)
        for _ in 0..<max {
            guard let loc = r.headers["location"] ?? r.headers["Location"], loc.isEmpty == false else { break }
            guard [301, 302, 303, 307, 308].contains(r.status) else { break }
            var next: String
            if let base = URL(string: curURL), let joined = URL(string: loc, relativeTo: base) {
                next = rewrite(joined.absoluteString)
            } else { next = rewrite(loc) }
            guard next.hasPrefix(client + "/") else { return r }
            if r.status == 307 || r.status == 308 {
                curURL = next
                r = raq(curURL,method:curMethod,headers:curHeaders,body:curBody)
                continue
            }
            var h = curHeaders
            h["Content-Type"] = nil
            h["Content-Length"] = nil
            curURL = next; curMethod = "GET"; curHeaders = h; curBody = nil
            r = raq(curURL, method: curMethod, headers: curHeaders, body: curBody)
        }
        return r
    }

    // MARK: - 加密

    private static let chars = Array("ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678")
    private static func rand(_ n: Int) -> String {
        var s = ""
        for _ in 0..<n { s.append(chars[Int.random(in: 0..<chars.count)]) }
        return s
    }

    static func encryptPassword(_ pwd: String, salt: String) -> String {
        let key = Array(salt.utf8)
        guard key.count == 16 else { return "" }
        let iv = Array(rand(16).utf8)
        let data = Array((rand(64) + pwd).utf8)
        var out = [UInt8](repeating: 0, count: data.count + kCCBlockSizeAES128)
        var outLen = 0
        let st = CCCrypt(CCOperation(kCCEncrypt), CCAlgorithm(kCCAlgorithmAES),
                         CCOptions(kCCOptionPKCS7Padding), key, key.count, iv,
                         data, data.count, &out, out.count, &outLen)
        guard st == kCCSuccess else { return "" }
        return Data(out.prefix(outLen)).base64EncodedString()
    }

    // MARK: - 接口

    private func pick(_ text: String, _ pattern: String) -> String {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return "" }
        let ns = text as NSString
        guard let m = re.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)) else { return "" }
        return m.numberOfRanges > 1 ? ns.substring(with: m.range(at: 1)) : ""
    }

    private enum PortalError: Error, LocalizedError {
        case message(String)
        var errorDescription: String? {
            if case .message(let s) = self { return s }
            return nil
        }
    }

    /// 纯 HTTP 登录：返回姓名
    /// New per-operation portal session. Only a verified portal identity can
    /// enter either the academic service or campus card view.
    static func signedInPortal(user: String, pass: String) throws -> PortalApi {
        let account = user.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !account.isEmpty, !pass.isEmpty else {
            throw PortalError.message("请先登录融合门户。")
        }
        let api = PortalApi(forTimetable:true)
        let name = try api.login(user:account,pass:pass).trimmingCharacters(in:.whitespacesAndNewlines)
        guard !name.isEmpty else {
            throw PortalError.message("未获取到登录身份，请检查学校认证状态后重试。")
        }
        return api
    }

    func login(user: String, pass: String) throws -> String {
        jar = [:]
        let service = client + "/enlink/api/client/callback/cas"
        var unreservedQ = CharacterSet.alphanumerics
        unreservedQ.insert(charactersIn: "-._*")
        let svcEnc = service.addingPercentEncoding(withAllowedCharacters: unreservedQ) ?? service
        let casURL = client + casPath + "/authserver/login?service=" + svcEnc
        let first = follow(casURL)
        let html = first.text
        let execution = pick(html, "name=\"execution\"[^>]*value=\"([^\"]*)\"")
        let lt = pick(html, "name=\"lt\"[^>]*value=\"([^\"]*)\"")
        let salt = pick(html, "id=\"pwdEncryptSalt\"[^>]*value=\"([^\"]+)\"")
        if salt.isEmpty || execution.isEmpty { throw PortalError.message("CAS 登录页解析失败") }
        let enc = PortalApi.encryptPassword(pass, salt: salt)
        if enc.isEmpty { throw PortalError.message("密码加密失败") }
        func esc(_ s: String) -> String {
            var allowed = CharacterSet.alphanumerics
            allowed.insert(charactersIn: "-._*")
            return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
        }
        let body = "username=" + esc(user) + "&password=" + esc(enc)
            + "&captcha=&_eventId=submit&cllt=userNameLogin&lt=" + esc(lt)
            + "&execution=" + esc(execution) + "&rmShown=1"
        let post = follow(casURL, method: "POST",
                   headers: ["Content-Type": "application/x-www-form-urlencoded", "Referer": casURL, "Origin": client],
                   body: body)
        if post.status == 0 { throw PortalError.message("统一认证连接失败") }
        if post.status >= 400 { throw PortalError.message("学校认证服务返回 HTTP \(post.status)") }
        _ = follow(client + casPath + "/authserver/login?service=" + esc("https://ehall.jsbc.edu.cn/login"))
        let me = portalJson("/getLoginUser")
        let data = me["data"] as? [String: Any] ?? [:]
        let name = data["userName"] as? String ?? ""
        return name
    }

    func portalJson(_ path: String, method: String = "GET", body: [String: Any]? = nil) -> [String: Any] {
        var qs = ""
        if let r = path.range(of: "?") {
            let p = String(path[path.startIndex..<r.lowerBound])
            let q = String(path[r.upperBound...])
            qs = q + "&enlink-vpn"
            return requestPortal(p, query: qs, method: method, body: body)
        }
        qs = "enlink-vpn"
        return requestPortal(path, query: qs, method: method, body: body)
    }

    private func requestPortal(_ path: String, query: String, method: String, body: [String: Any]?) -> [String: Any] {
        let p = path.hasPrefix("/") ? String(path.dropFirst()) : path
        let url = client + portalPath + "/" + p + "?" + query
        var h = ["Accept": "application/json, text/plain, */*",
                 "X-Requested-With": "XMLHttpRequest",
                 "localeLang": "zh_CN",
                 "Referer": client + portalPath + "/index.html"]
        var payload: String? = nil
        if let b = body {
            h["Content-Type"] = "application/json"
            if let d = try? JSONSerialization.data(withJSONObject: b), let s = String(data: d, encoding: .utf8) { payload = s }
        }
        let r = raq(url, method: method, headers: h, body: payload)
        guard let d = r.text.data(using: .utf8),
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return [:] }
        return j
    }

    // MARK: - 一卡通（校园e卡 / onecard）

    private var oneToken = ""

    var cardReady: Bool { !oneToken.isEmpty }
    private var cardFailure = "一卡通授权未完成。"

    private func oneLogin() {
        oneToken = ""
        var url = client + onePath + "/berserker-auth/cas/login/wisedu"
        var ticket = ""
        for step in 1...20 {
            let r = raq(url)
            cardFailure = r.status == 0 ? "一卡通认证连接失败。" : "一卡通认证未完成（第 \(step) 步，HTTP \(r.status)）。"
            guard let loc = r.headers["location"] ?? r.headers["Location"],
                  [301, 302, 303, 307, 308].contains(r.status) else { break }
            let base = URL(string: url)
            let next = URL(string: loc, relativeTo: base)?.absoluteString ?? loc
            let mapped = rewrite(next)
            guard mapped.hasPrefix(client + "/") else {
                cardFailure = "一卡通认证跳转地址异常。"
                return
            }
            if let rng = mapped.range(of: "ticket=") {
                let rest = mapped[rng.upperBound...]
                ticket = String(rest.split(separator: "&").first ?? "")
            }
            url = mapped
        }
        guard !ticket.isEmpty else { return }
        let body = "username=" + ticket + "&password=" + ticket
            + "&grant_type=password&scope=all&loginFrom=h5&logintype=sso&device_token=h5&synAccessSource=h5"
        let h = ["Content-Type": "application/x-www-form-urlencoded",
                 "Authorization": "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0",
                 "synAccessSource": "h5"]
        let tr = raq(client + onePath + "/berserker-auth/oauth/token?enlink-vpn", method: "POST", headers: h, body: body)
        cardFailure = CardServiceError.message(status:tr.status,body:tr.text)
        guard (200..<300).contains(tr.status) else { return }
        if let d = tr.text.data(using: .utf8), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
            oneToken = j["access_token"] as? String ?? ""
        }
    }

    private func oneGet(_ resource: CardResource, query: String) -> [String: Any] {
        if oneToken.isEmpty { oneLogin() }
        guard !oneToken.isEmpty else { return [:] }
        let h = ["synjones-auth": "bearer " + oneToken,
                 "synAccessSource": "h5",
                 "X-Requested-With": "XMLHttpRequest"]
        let r = raq(client + onePath + resource.rawValue + "?" + query, method: "GET", headers: h, body: nil)
        return CampusCardData.response(status:r.status,text:r.text) ?? [:]
    }

    /// The portal's own read-only card information service has no payment capability.
    func portalCardBalance(user: String) -> String? {
        let root = client + portalPath
        return CampusCardData.readBalance(user:user,open:{ path in
            let page = self.follow(root + path)
            return (page.status,page.text)
        },post:{ path in
            let headers = ["Content-Type":"application/x-www-form-urlencoded; charset=UTF-8",
                           "Accept":"application/json", "X-Requested-With":"XMLHttpRequest",
                           "Referer":root + CampusCardData.mobileEntry]
            let data = self.raq(root + path,method:"POST",headers:headers,body:"")
            return (data.status,data.text)
        })
    }

    func currentCardBalances() -> CardBalances? {
        let reply = oneGet(.balance, query:"scene=recharge&synAccessSource=h5&enlink-vpn")
        return CardBalances(reply)
    }

    /// 一卡通：最近消费 + 当月收支
    func onecardSummary(from: String, to: String) -> [String: Any] {
        var out: [String: Any] = [:]
        let t = oneGet(.transactions, query:"size=8&current=1&synAccessSource=h5&enlink-vpn")
        guard cardReady else { return ["failure":cardFailure] }
        let d = t["data"] as? [String: Any] ?? [:]
        out["available"] = d["records"] is [[String:Any]]
        out["records"] = d["records"] as? [[String: Any]] ?? []
        let c = oneGet(.totals, query:"timeFrom=" + from + "&timeTo=" + to + "&synAccessSource=h5&enlink-vpn")
        if let cd = c["data"] as? [String: Any] {
            out["income"] = cd["income"]
            out["expenses"] = cd["expenses"]
        }
        return out
    }

    /// 一卡通付款码（20 位动态码）
    func oneBarcode() throws -> String {
        let u = oneGet(.profile, query:"synAccessSource=h5&enlink-vpn")
        guard !oneToken.isEmpty else { throw PortalError.message(cardFailure) }
        let user = u["data"] as? [String:Any]
        let account = CampusValue.text(user?["cardAccount"])
        guard !account.isEmpty else { throw PortalError.message("未获取到一卡通账户，请确认校园卡已绑定。") }
        let acc = TimetableParser.queryValue(account)
        let response = oneGet(.payment, query:"account=\(acc)&payacc=%23%23%23&paytype=1&synAccessSource=h5&enlink-vpn")
        let data = response["data"] as? [String:Any]
        guard let code = CampusValue.cardCode(data?["barcode"]) else {
            throw PortalError.message("一卡通未返回可用付款码，请刷新重试。")
        }
        return code
    }

    // MARK: - 一卡通充值（卡片充值 feeitemid=410）

    private static let chargeSecret = "0osTIhce7uPvDKHz6aa67bhCukaKoYl4"
    private static let chargeAppId = "56321"
    private static let chargeFeeItemId = "410"

    struct RechargePayment {
        let orderid: String
        let payid: String
        let webUrl: String?
        let paysubmit: String?
        let weixinUrl: String?
    }

    /// 从微信 paysubmit 表单取 action 地址
    static func paysubmitAction(_ paysubmit: String) -> String? {
        guard let r = paysubmit.range(of: "action=\""),
              let end = paysubmit[r.upperBound...].firstIndex(of: "\"") else { return nil }
        return String(paysubmit[r.upperBound..<end]).replacingOccurrences(of: "&amp;", with: "&")
    }

    /// 用 action 的 prepay_id/package/ct/sign 拼 weixin://wap/pay（兜底用：sign 与 checkmweb 页面生成的签名不同，
    /// 直接打开会被微信报「签名验证失败」，优先用 weixinDeeplink 从页面里取）
    static func weixinPayLink(from paysubmit: String) -> String? {
        guard let r = paysubmit.range(of: "action=\""),
              let end = paysubmit[r.upperBound...].firstIndex(of: "\"") else { return nil }
        let action = String(paysubmit[r.upperBound..<end]).replacingOccurrences(of: "&amp;", with: "&")
        guard let comps = URLComponents(string: action) else { return nil }
        var q: [String: String] = [:]
        for it in comps.queryItems ?? [] where q[it.name] == nil { q[it.name] = it.value ?? "" }
        guard let prepay = q["prepay_id"], !prepay.isEmpty,
              let pkg = q["package"], !pkg.isEmpty,
              let ct = q["ct"], !ct.isEmpty,
              let sign = q["sign"], !sign.isEmpty else { return nil }
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        func enc(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s }
        return "weixin://wap/pay?prepayid%3D" + enc(prepay)
            + "&package=" + enc(pkg) + "&noncestr=" + enc(ct) + "&sign=" + enc(sign)
    }

    private static let formCharset: CharacterSet = {
        var c = CharacterSet.alphanumerics
        c.insert(charactersIn: "-._~")
        return c
    }()

    private static func formBody(_ params: [String: String]) -> String {
        params.keys.sorted().map { k in
            k + "=" + ((params[k] ?? "").addingPercentEncoding(withAllowedCharacters: formCharset) ?? "")
        }.joined(separator: "&")
    }

    private static func sha256Upper(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).map { String(format: "%02X", $0) }.joined()
    }

    /// 与支付页 JS 相同：按 key ASCII 升序拼非空 key=value&，末尾追加 SECRET_KEY，SHA256 大写
    private static func signedChargeParams(_ params: [String: String]) -> [String: String] {
        var p = params
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = TimeZone.current
        fmt.dateFormat = "yyyyMMddHHmmss"
        p["APP_ID"] = chargeAppId
        p["TIMESTAMP"] = fmt.string(from: Date())
        p["SIGN_TYPE"] = "SHA256"
        let chars = Array("abcdefghijklmnopqrstuvwxyz0123456789")
        p["NONCE"] = String((0..<32).map { _ in chars[Int.random(in: 0..<chars.count)] })
        var raw = ""
        for k in p.keys.sorted() where k != "SIGN" && k != "SECRET_KEY" {
            let v = p[k] ?? ""
            if !v.isEmpty { raw += k + "=" + v + "&" }
        }
        raw += "SECRET_KEY=" + chargeSecret
        p["SIGN"] = sha256Upper(raw)
        return p
    }

    private func chargeHeaders() -> [String: String] {
        ["synjones-auth": "bearer " + oneToken,
         "synAccessSource": "h5",
         "X-Requested-With": "XMLHttpRequest"]
    }

    private func chargeGet(_ path: String, _ query: String) -> [String: Any] {
        if oneToken.isEmpty { oneLogin() }
        guard !oneToken.isEmpty else { return [:] }
        let url = client + onePath + path + "?" + query
        var r = raq(url, method: "GET", headers: chargeHeaders(), body: nil)
        if r.status == 401 {
            oneLogin()
            guard !oneToken.isEmpty else { return [:] }
            r = raq(url, method: "GET", headers: chargeHeaders(), body: nil)
        }
        guard (200..<300).contains(r.status), let d = r.text.data(using: .utf8),
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return [:] }
        return j
    }

    private func chargePost(_ path: String, _ query: String, _ params: [String: String], signed: Bool) -> (status: Int, location: String, json: [String: Any]) {
        if oneToken.isEmpty { oneLogin() }
        var h = chargeHeaders()
        h["Content-Type"] = "application/x-www-form-urlencoded; charset=UTF-8"
        let body = PortalApi.formBody(signed ? PortalApi.signedChargeParams(params) : params)
        let url = client + onePath + path + (query.isEmpty ? "" : "?" + query)
        var r = raq(url, method: "POST", headers: h, body: body)
        if r.status == 401 {
            oneLogin()
            r = raq(url, method: "POST", headers: h, body: body)
        }
        var j: [String: Any] = [:]
        if let d = r.text.data(using: .utf8), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] { j = o }
        return (r.status, r.headers["location"] ?? r.headers["Location"] ?? "", j)
    }

    /// 充值项目：金额档位（layout: 10,50,100）与支付 appid（chargeunit: 56321）
    func rechargeFee() -> (amounts: [Int], appid: String) {
        let j = chargeGet("/charge/feeitem/singleFeeitem", "feeitemid=" + PortalApi.chargeFeeItemId + "&synAccessSource=h5&enlink-vpn")
        let f = j["feeitem"] as? [String: Any] ?? [:]
        let amounts = CampusValue.text(f["layout"]).split(separator: ",").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }.filter { $0 > 0 }
        let appid = CampusValue.text(f["chargeunit"])
        return (amounts.isEmpty ? [10, 50, 100] : amounts, appid.isEmpty ? PortalApi.chargeAppId : appid)
    }

    private func rechargeCardAccount() -> String {
        let profile = chargeGet("/berserker-base/user", "synAccessSource=h5&enlink-vpn")
        let acc = CampusValue.text((profile["data"] as? [String: Any])?["cardAccount"])
        if !acc.isEmpty { return acc }
        let q = chargeGet("/berserker-app/ykt/tsm/queryCard", "scene=recharge&synAccessSource=h5&enlink-vpn")
        let cards = (q["data"] as? [String: Any])?["card"] as? [[String: Any]] ?? []
        return CampusValue.text(cards.first?["account"])
    }

    /// 一卡通充值：下单（yktcard=校园卡账号）→ 取支付方式 → 发起支付；返回支付宝 webUrl 或微信 paysubmit HTML
    func startRecharge(amount: Int, method: String) throws -> RechargePayment {
        if oneToken.isEmpty { oneLogin() }
        guard !oneToken.isEmpty else { throw PortalError.message(cardFailure) }
        let card = rechargeCardAccount()
        guard !card.isEmpty else { throw PortalError.message("未获取到一卡通卡号，请刷新余额后重试。") }
        let fee = rechargeFee()
        let order = chargePost("/charge/order/thirdOrder", "", [
            "feeitemid": PortalApi.chargeFeeItemId,
            "appid": fee.appid,
            "tranamt": String(amount),
            "source": "app",
            "yktcard": card,
            "synAccessSource": "h5",
            "abstracts": "{\"type\":\"recharge\"}",
            "synjones-auth": "bearer " + oneToken
        ], signed: true)
        var orderid = ""
        if let rng = order.location.range(of: "orderid=") {
            let rest = order.location[rng.upperBound...]
            orderid = String(rest.prefix { $0 != "&" })
        }
        guard !orderid.isEmpty else {
            let msg = CampusValue.text(order.json["msg"])
            throw PortalError.message(msg.isEmpty ? "创建充值订单失败，请稍后重试。" : msg)
        }
        let info = chargeGet("/charge/pay/getpayinfo", "orderid=" + orderid + "&userAgent=h5&synAccessSource=h5&enlink-vpn")
        let payList = info["payList"] as? [[String: Any]] ?? []
        let wechat = method.contains("微信")
        let wantRemark = wechat ? "weixin" : "alipay"
        let wantName = wechat ? "微信" : "支付宝"
        let hit = payList.first { item in
            let remark = CampusValue.text(item["remark"]).lowercased()
            let name = CampusValue.text(item["name"])
            return remark == wantRemark || remark == (wechat ? "wechat" : "") || name.contains(wantName)
        }
        guard let picked = hit else {
            throw PortalError.message(payList.isEmpty ? "未获取到支付方式，请稍后重试。" : "校园卡暂不支持所选支付方式。")
        }
        let payid = CampusValue.text(picked["payid"])
        let paycode = CampusValue.text(picked["code"])
        let pay = chargePost("/blade-pay/pay", "enlink-vpn", [
            "opAppId": "",
            "paytypeid": payid,
            "paytype": paycode.isEmpty ? "CAMPUSCARD" : paycode,
            "paystep": "2",
            "orderid": orderid,
            "redirect_url": "shangmao2://pay/result",
            "userAgent": "h5",
            "synAccessSource": "h5"
        ], signed: true)
        let data = pay.json["data"] as? [String: Any] ?? [:]
        let webUrl = CampusValue.text(data["webUrl"])
        let paysubmit = CampusValue.text(data["paysubmit"])
        if !webUrl.isEmpty || !paysubmit.isEmpty {
            var wxLink: String? = nil
            if !paysubmit.isEmpty {
                // 微信 H5 支付：checkmweb 页面会用自己重新生成的 sign 拼 weixin://wap/pay，
                // 与表单 action 里的 sign 不同；直接用 action 的 sign 会被微信报「签名验证失败」。
                // 所以先带校方 Referer POST 表单拿到页面，再从页面里提取深链。
                let referer = "http://onecard.jsbc.edu.cn:28992/payment/?name=result&orderid=\(orderid)&payid=\(payid)"
                if let action = PortalApi.paysubmitAction(paysubmit) {
                    wxLink = weixinDeeplink(action: action, referer: referer)
                }
                if wxLink == nil { wxLink = PortalApi.weixinPayLink(from: paysubmit) }
            }
            return RechargePayment(orderid: orderid, payid: payid, webUrl: webUrl.isEmpty ? nil : webUrl,
                                   paysubmit: paysubmit.isEmpty ? nil : paysubmit, weixinUrl: wxLink)
        }
        let msg = CampusValue.text(pay.json["msg"])
        throw PortalError.message(msg.isEmpty ? "发起支付失败，请稍后重试。" : msg)
    }

    /// POST 微信 checkmweb 表单（带校方 Referer，否则微信报「商家存在未配置的参数」），从返回页面提取 weixin://wap/pay 深链
    private func weixinDeeplink(action: String, referer: String) -> String? {
        let headers = ["Content-Type": "application/x-www-form-urlencoded",
                       "Referer": referer,
                       "User-Agent": "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"]
        let raw = RawHttp.send(action, method: "POST", headers: headers, body: "=")
        guard (200..<400).contains(raw.status), let rng = raw.body.range(of: "weixin://wap/pay?") else { return nil }
        var link = String(raw.body[rng.lowerBound...])
        if let end = link.firstIndex(where: { "\"'<> \n\r".contains($0) }) { link = String(link[..<end]) }
        return link.replacingOccurrences(of: "&amp;", with: "&")
    }

    // MARK: - 学工系统（xgxt）：宿舍卫生 / 报修

    private var xgApp = ""

    func xgLogin(_ app: String) {
        let svc = "http://xgxt.jsbc.edu.cn/xsfw/sys/\(app)/*default/index.do"
        let enc = svc.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? svc
        let casURL = client + casPath + "/authserver/login?service=" + enc
        _ = follow(casURL)
        _ = raq(client + "/webvpn/getcookie?domain=xgxt.jsbc.edu.cn", method: "POST", body: "")
        let r = raq(client + "/webvpn/setcookie?domain=xgxt.jsbc.edu.cn&value=EMAP_LANG%3Dzh%3Bpath%3D%2Fxsfw%2F", method: "POST", body: "")
        if let d = r.text.data(using: .utf8), let arr = try? JSONSerialization.jsonObject(with: d) as? [[String: Any]] {
            for it in arr {
                if let k = it["key"] as? String, !k.isEmpty { jar[k] = (it["value"] as? String) ?? "" }
            }
        }
        xgApp = app
    }

    func xgPost(_ path: String, _ body: String = "") -> [String: Any] {
        let h = ["Content-Type": "application/x-www-form-urlencoded; charset=UTF-8",
                 "X-Requested-With": "XMLHttpRequest",
                 "Accept": "application/json, text/javascript, */*; q=0.01",
                 "Origin": client,
                 "Referer": client + xgPath + "/xsfw/sys/" + xgApp + "/*default/index.do"]
        let r = raq(client + xgPath + path, method: "POST", headers: h, body: body)
        guard let d = r.text.data(using: .utf8),
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return [:] }
        return j
    }

    /// 宿舍卫生学生查询（sswsapp）
    func dormList() throws -> [DormRecord] {
        let service = "http://xgxt.jsbc.edu.cn/xsfw/sys/sswsapp/*default/index.do"
        let encoded = TimetableParser.queryValue(service).replacingOccurrences(of:"%2A",with:"*")
        let entry = follow(client + casPath + "/authserver/login?service=" + encoded)
        guard (200..<300).contains(entry.status), TimetableParser.pageDescription(entry.text) != "登录页" else {
            throw PortalError.message("学工系统登录未完成（HTTP \(entry.status)）")
        }
        func request(_ path:String,_ stage:String,_ form:String = "") throws -> Resp {
            let headers = ["Content-Type":"application/x-www-form-urlencoded; charset=UTF-8",
                           "X-Requested-With":"XMLHttpRequest","Accept":"application/json, text/javascript, */*; q=0.01",
                           "Origin":client,"Referer":client + xgPath + "/xsfw/sys/sswsapp/*default/index.do"]
            let r = raq(client + xgPath + path,method:"POST",headers:headers,body:form)
            guard (200..<300).contains(r.status) else {
                throw PortalError.message("\(stage)失败（HTTP \(r.status)）")
            }
            return r
        }
        _ = try request("/xsfw/sys/funauthapp/api/changeAppRole/sswsapp/ba18bbd2153f4a698f3095d95daa9043.do?enlink-vpn","学生身份确认")
        _ = try request("/xsfw/sys/swpubapp/indexmenu/getAppConfig.do?appId=4606888687682093&appName=sswsapp&enlink-vpn","宿舍卫生配置")
        let page = try request("/xsfw/sys/sswsapp/modules/dorm_health_student/sswsxs_sswsxsbg.do?enlink-vpn",
                               "宿舍卫生查询","pageSize=30&pageNumber=1")
        guard let json = try? JSONSerialization.jsonObject(with:Data(page.text.utf8)) as? [String:Any] else {
            throw PortalError.message("宿舍卫生查询返回\(TimetableParser.pageDescription(page.text))（HTTP \(page.status)）")
        }
        return try DormHistory.parse(json)
    }

    /// 我的报修（ssbxapp）
    func prepareRepair() {
        if xgApp != "ssbxapp" { xgLogin("ssbxapp") }
        _ = xgPost("/xsfw/sys/funauthapp/api/changeAppRole/ssbxapp/ba18bbd2153f4a698f3095d95daa9043.do?enlink-vpn")
        _ = xgPost("/xsfw/sys/swpubapp/indexmenu/getAppConfig.do?appId=4800608052951664&appName=ssbxapp&enlink-vpn")
        _ = xgPost("/xsfw/sys/swpubapp/userinfo/setXgCommonAppRole.do?enlink-vpn",
                   "requestParamStr={\"ROLEID\":\"ba18bbd2153f4a698f3095d95daa9043\"}")
    }

    /// 报修照片上传：学工 emap 组件的 cache-upload 链路（原来 POST modules/wybx/upload.do 会 403）
    /// 1) POST /xsfw/sys/emapcomponent/file/uploadTempFile/{scope}/{token}.do（multipart，字段 files[]）
    /// 2) POST /xsfw/sys/emapcomponent/file/saveAttachment/{scope}/{token}.do（attachmentParam JSON，orderMap 为文件顺序）
    /// 返回的 token（scope + "1"）就是表单 GZTP 字段的值。
    func uploadRepair(_ images:[Data], reference:String) -> String? {
        guard let session = timetableSession, !images.isEmpty else { return nil }
        let scope = UUID().uuidString.replacingOccurrences(of:"-",with:"").lowercased()
            + String(Int.random(in: 0...99))
        let token = scope + "1"
        let base = client + xgPath + "/xsfw/sys/emapcomponent/file/"
        let referer = client + xgPath + "/xsfw/sys/ssbxapp/*default/index.do"
        func post(_ urlString:String,_ headers:[String:String],_ binary:Data, _ text:String?) -> [String:Any]? {
            guard let url = URL(string:urlString) else { return nil }
            let result = send(session,url,"POST",headers,text,binary: text == nil ? binary : nil)
            guard (200..<300).contains(result.status),
                  let json = try? JSONSerialization.jsonObject(with:Data(result.text.utf8)) as? [String:Any] else { return nil }
            return json
        }
        var ids:[String] = []
        for (index, bytes) in images.enumerated() {
            let boundary = "----WebKitFormBoundary" + UUID().uuidString.replacingOccurrences(of:"-",with:"")
            let fields = ["scope":scope,"fileToken":token,"size":"0","type":"jpg,jpeg,png",
                          "storeId":"file","isSingle":"0","fileName":"repair\(index).jpg"]
            let body = emapMultipart(fields:fields,fieldName:"files[]",filename:"repair\(index).jpg",
                                     mime:"image/jpeg",data:bytes,boundary:boundary)
            let headers = ["Content-Type":"multipart/form-data; boundary=" + boundary,
                           "User-Agent":ua, "Origin":client, "X-Requested-With":"XMLHttpRequest",
                           "Referer":referer]
            guard let json = post(base + "uploadTempFile/\(scope)/\(token).do?enlink-vpn", headers, body, nil),
                  json["success"] as? Bool == true, let id = json["id"] as? String, !id.isEmpty else { return nil }
            ids.append(id)
        }
        var order:[String:Int] = [:]
        for (i, id) in ids.enumerated() { order[id] = i + 1 }
        let attachment:[String:Any] = ["storeId":"file","scope":scope,"fileToken":token,
                                       "params":[String:Any](),"orderMap":order]
        guard let data = try? JSONSerialization.data(withJSONObject:attachment),
              let text = String(data:data, encoding:.utf8) else { return nil }
        let form = "attachmentParam=" + TimetableParser.queryValue(text) + "&fileToken=" + token + "&scope=" + scope
        let headers = ["Content-Type":"application/x-www-form-urlencoded; charset=UTF-8",
                       "User-Agent":ua, "Origin":client, "X-Requested-With":"XMLHttpRequest",
                       "Referer":referer]
        guard let saved = post(base + "saveAttachment/\(scope)/\(token).do?enlink-vpn", headers, Data(), form),
              saved["success"] as? Bool == true else { return nil }
        return token
    }

    private func emapMultipart(fields:[String:String], fieldName:String, filename:String,
                               mime:String, data:Data, boundary:String) -> Data {
        var body = Data()
        func add(_ s:String) { body.append(Data(s.utf8)) }
        for (k, v) in fields {
            add("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(k)\"\r\n\r\n\(v)\r\n")
        }
        add("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(fieldName)\"; filename=\"\(filename)\"\r\nContent-Type: \(mime)\r\n\r\n")
        body.append(data)
        add("\r\n--\(boundary)--\r\n")
        return body
    }

    func repairList(userId: String) throws -> [RepairRecord] {
        prepareRepair()
        let enc = TimetableParser.queryValue(userId)
        let j = xgPost("/xsfw/sys/ssbxapp/modules/bxjl/bxjlcxbg.do?enlink-vpn",
                       "BXR=" + enc + "&pageSize=12&pageNumber=1")
        guard let rows = RepairRecord.list(from: j) else {
            throw PortalError.message("暂时无法读取报修进度，请稍后重试。")
        }
        return rows
    }

    func timetableHtml(term: String) throws -> String {
        let sync = AcademicSync(origin:client,academicPath:jxsPath,casPath:casPath)
        return try sync.load(term:term,get:{ address in
            let response = self.follow(address)
            return .init(response.status,response.text)
        },post:{ address,headers,form in
            let response = self.raq(address,method:"POST",headers:headers,body:form)
            return .init(response.status,response.text)
        })
    }

    /// 返回所有匹配（不取分组）；full: true 时用 group(1)+"\u{2}"+group(2)
    private func all(_ text: String, pattern: String, full: Bool = false) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return [] }
        let ns = text as NSString
        var out: [String] = []
        for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
            if full {
                if m.numberOfRanges > 2 { out.append(ns.substring(with: m.range(at: 1)) + "\u{2}" + ns.substring(with: m.range(at: 2))) }
            } else if m.numberOfRanges > 1 {
                out.append(ns.substring(with: m.range(at: 1)))
            }
        }
        return out
    }
}

private extension Dictionary where Key == String, Value == String {
    func mapKeys(_ f: (String) -> String) -> [String: String] {
        var out: [String: String] = [:]
        for (k, v) in self { out[f(k)] = v }
        return out
    }
}
