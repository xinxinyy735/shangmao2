import Foundation
import ShangmaoCore
import CommonCrypto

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
        let q = url.query.map { "?" + $0 } ?? ""
        return client + prefix + url.path + q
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

    func oneLogin() {
        var url = client + onePath + "/berserker-auth/cas/login/wisedu"
        var ticket = ""
        for _ in 0..<20 {
            let r = follow(url)
            guard let loc = r.headers["location"] ?? r.headers["Location"],
                  [301, 302, 303, 307, 308].contains(r.status) else { break }
            let base = URL(string: url)
            let next = URL(string: loc, relativeTo: base)?.absoluteString ?? loc
            let mapped = rewrite(next)
            if let rng = mapped.range(of: "ticket=") {
                let rest = mapped[rng.upperBound...]
                ticket = String(rest.split(separator: "&").first ?? "")
            }
            url = mapped
        }
        let body = "username=" + ticket + "&password=" + ticket
            + "&grant_type=password&scope=all&loginFrom=h5&logintype=sso&device_token=h5&synAccessSource=h5"
        let h = ["Content-Type": "application/x-www-form-urlencoded",
                 "Authorization": "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0",
                 "synAccessSource": "h5"]
        let tr = raq(client + onePath + "/berserker-auth/oauth/token?enlink-vpn", method: "POST", headers: h, body: body)
        if let d = tr.text.data(using: .utf8), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
            oneToken = j["access_token"] as? String ?? ""
        }
    }

    func oneGet(_ path: String) -> [String: Any] {
        if oneToken.isEmpty { oneLogin() }
        let h = ["synjones-auth": "bearer " + oneToken,
                 "synAccessSource": "h5",
                 "X-Requested-With": "XMLHttpRequest"]
        let r = raq(client + onePath + path, method: "GET", headers: h, body: nil)
        guard let d = r.text.data(using: .utf8),
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return [:] }
        return j
    }

    /// 一卡通：最近消费 + 当月收支
    func onecardSummary(from: String, to: String) -> [String: Any] {
        var out: [String: Any] = [:]
        let t = oneGet("/berserker-search/search/personal/turnover?size=8&current=1&synAccessSource=h5&enlink-vpn")
        let d = t["data"] as? [String: Any] ?? [:]
        out["records"] = d["records"] as? [[String: Any]] ?? []
        let c = oneGet("/berserker-search/statistics/turnover/count?timeFrom=" + from + "&timeTo=" + to + "&synAccessSource=h5&enlink-vpn")
        if let cd = c["data"] as? [String: Any] {
            out["income"] = cd["income"] as? Double ?? 0
            out["expenses"] = cd["expenses"] as? Double ?? 0
        }
        return out
    }

    /// 一卡通付款码（20 位动态码）
    func oneBarcode() -> String {
        let u = oneGet("/berserker-base/user?synAccessSource=h5&enlink-vpn")
        let d = u["data"] as? [String: Any] ?? [:]
        let acc = d["cardAccount"] as? String ?? ""
        let j = oneGet("/berserker-app/ykt/tsm/batchGetBarCodeGet?account=\(acc)&payacc=%23%23%23&paytype=1&synAccessSource=h5&enlink-vpn")
        let jd = j["data"] as? [String: Any] ?? [:]
        let arr = jd["barcode"] as? [String] ?? []
        return arr.first ?? ""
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
                 "Referer": client + xgPath + "/xsfw/sys/sswsapp/*default/index.do"]
        let r = raq(client + xgPath + path, method: "POST", headers: h, body: body)
        guard let d = r.text.data(using: .utf8),
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return [:] }
        return j
    }

    /// 宿舍卫生学生查询（sswsapp）
    func dormList() -> [[String: Any]] {
        if xgApp != "sswsapp" { xgLogin("sswsapp") }
        _ = xgPost("/xsfw/sys/funauthapp/api/changeAppRole/sswsapp/ba18bbd2153f4a698f3095d95daa9043.do?enlink-vpn")
        _ = xgPost("/xsfw/sys/swpubapp/indexmenu/getAppConfig.do?appId=4606888687682093&appName=sswsapp&enlink-vpn")
        let j = xgPost("/xsfw/sys/sswsapp/modules/dorm_health_student/sswsxs_sswsxsbg.do?enlink-vpn",
                       "pageSize=30&pageNumber=1")
        let d = j["datas"] as? [String: Any] ?? [:]
        let m = d["sswsxs_sswsxsbg"] as? [String: Any] ?? [:]
        return m["rows"] as? [[String: Any]] ?? []
    }

    /// 我的报修（ssbxapp）
    func repairList(userId: String) -> [[String: Any]] {
        if xgApp != "ssbxapp" { xgLogin("ssbxapp") }
        _ = xgPost("/xsfw/sys/funauthapp/api/changeAppRole/ssbxapp/ba18bbd2153f4a698f3095d95daa9043.do?enlink-vpn")
        _ = xgPost("/xsfw/sys/swpubapp/indexmenu/getAppConfig.do?appId=4800608052951664&appName=ssbxapp&enlink-vpn")
        _ = xgPost("/xsfw/sys/swpubapp/userinfo/setXgCommonAppRole.do?enlink-vpn",
                   "requestParamStr={\"ROLEID\":\"ba18bbd2153f4a698f3095d95daa9043\"}")
        let enc = userId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? userId
        let j = xgPost("/xsfw/sys/ssbxapp/modules/bxjl/bxjlcxbg.do?enlink-vpn",
                       "BXR=" + enc + "&pageSize=12&pageNumber=1")
        let d = j["datas"] as? [String: Any] ?? [:]
        let m = d["bxjlcxbg"] as? [String: Any] ?? [:]
        return m["rows"] as? [[String: Any]] ?? []
    }

    private func check(_ response: Resp, stage: String) throws {
        guard response.status > 0 else { throw PortalError.message(stage + "未收到有效响应，请检查网络并重试。") }
        guard (200..<300).contains(response.status) else {
            throw PortalError.message("\(stage)返回 HTTP \(response.status)，请稍后重试。")
        }
    }

    func timetableHtml(term: String) throws -> String {
        let root = client + jxsPath + "/jsxsd"
        let target = "/xskb/xskb_list.do"
        let entry = follow(root + "/sso.jsp?jumpUrl=" + TimetableParser.queryValue(target))
        try check(entry,stage:"教务入口")
        let loc = pick(entry.text, #"(?i)(?:window\.)?location(?:\.href)?\s*=\s*['"]([^'"]+)['"]"#)
        if !loc.isEmpty {
            let normalized = loc.replacingOccurrences(of:"&amp;",with:"&")
            if let service = URLComponents(string:normalized)?.queryItems?.first(where: { $0.name == "service" })?.value,
               !service.isEmpty {
                let result = follow(client + casPath + "/authserver/login?service=" + TimetableParser.queryValue(service))
                try check(result,stage:"教务授权")
            }
        }
        let form = "xnxq01id=" + TimetableParser.queryValue(term)
            + "&zc=&kbjcmsid=A86BE84C51154F1A871A5D3E80EF2AB2&sfFD=1&wkbkc=1"
        let headers = ["Content-Type":"application/x-www-form-urlencoded",
                       "Referer":root + "/framework/xsMainV.htmlx?jumpUrl=" + target,
                       "Origin":client]
        var result = follow(root + target,method:"POST",headers:headers,body:form)
        let firstPage = TimetableParser.pageDescription(result.text)
        if result.status == 0 || result.status == 204 ||
            (result.status == 200 && !TimetableParser.containsTable(result.text)
                && firstPage != "登录页" && firstPage != "权限提示页") {
            let second = follow(root + target + "?" + form,headers:["Referer":headers["Referer"] ?? root])
            if TimetableParser.containsTable(second.text) || result.status == 0 || result.text.isEmpty {
                result = second
            } else {
                throw PortalError.message("查询返回\(firstPage)（\(result.status)，\(result.text.utf8.count) 字节），复查为\(TimetableParser.pageDescription(second.text))（\(second.status)）。")
            }
        }
        try check(result,stage:"课表查询")
        guard TimetableParser.containsTable(result.text) else {
            let page = TimetableParser.pageDescription(result.text)
            throw PortalError.message("教务返回\(page)（HTTP \(result.status)，\(result.text.utf8.count) 字节）。")
        }
        return result.text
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
