import Foundation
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
    var loginTrace = ""
    private var jsxsdReady = false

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
        var r = URLRequest(url: u)
        r.httpMethod = method
        r.timeoutInterval = 25
        r.setValue(ua, forHTTPHeaderField: "User-Agent")
        r.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")
        if !jar.isEmpty { r.setValue(cookieHeader(), forHTTPHeaderField: "Cookie") }
        for (k, v) in headers { r.setValue(v, forHTTPHeaderField: k) }
        if let b = body, method != "GET" { r.httpBody = b.data(using: .utf8) }

        let cfg = URLSessionConfiguration.ephemeral
        // 关掉 URLSession 自带的 cookie 管理：ephemeral 每个请求新建 session，自带 store 永远是空的，
        // 开着时它还会覆盖手动设置的 Cookie 头 → POST 变成无 cookie → WebVPN 401
        cfg.httpShouldSetCookies = false
        cfg.httpCookieStorage = nil
        let session = URLSession(configuration: cfg, delegate: NoRedirect(), delegateQueue: nil)
        let sem = DispatchSemaphore(value: 0)
        var out = Resp(status: 0, headers: [:], text: "")
        session.dataTask(with: r) { [weak self] data, resp, _ in
            let http = resp as? HTTPURLResponse
            var hd: [String: String] = [:]
            if let all = http?.allHeaderFields {
                for (k, v) in all { hd[String(describing: k)] = String(describing: v) }
            }
            // Set-Cookie 可能被合并成一行；逐个切出来解析，避免丢 cookie 导致后续 SSO/课表 401
            if let raw = hd.first(where: { $0.key.lowercased() == "set-cookie" })?.value {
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
                self?.store(parsed)
            }
            out = Resp(status: http?.statusCode ?? 0, headers: hd.mapKeys { $0.lowercased() },
                       text: String(data: data ?? Data(), encoding: .utf8) ?? "")
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 30)
        if out.status == 401 {
            // URLSession 层仍 401：用手写 HTTP/1.1 (NWConnection) 重发一次，Cookie 头完全由我们控制
            var rawH = headers
            rawH["User-Agent"] = ua
            rawH["Accept-Language"] = "zh-CN,zh;q=0.9"
            if !jar.isEmpty { rawH["Cookie"] = cookieHeader() }
            let raw = RawHttp.send(url, method: method, headers: rawH, body: body)
            if raw.status != 0 && raw.status != 401 {
                if let sc = raw.headers["set-cookie"] { storeSetCookieValue(sc, u) }
                return Resp(status: raw.status, headers: raw.headers, text: raw.body)
            }
        }
        return out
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
        jar = [:]; jsxsdReady = false
        let service = client + "/enlink/api/client/callback/cas"
        var unreservedQ = CharacterSet.alphanumerics
        unreservedQ.insert(charactersIn: "-._*")
        let svcEnc = service.addingPercentEncoding(withAllowedCharacters: unreservedQ) ?? service
        let casURL = client + casPath + "/authserver/login?service=" + svcEnc
        let first = follow(casURL)
        let html = first.text
        loginTrace = "GET cas \(first.status) len=\(html.count)"
        let execution = pick(html, "name=\"execution\"[^>]*value=\"([^\"]*)\"")
        let lt = pick(html, "name=\"lt\"[^>]*value=\"([^\"]*)\"")
        let salt = pick(html, "id=\"pwdEncryptSalt\"[^>]*value=\"([^\"]+)\"")
        if salt.isEmpty || execution.isEmpty { throw PortalError.message("CAS 登录页解析失败") }
        loginTrace += " ex=\(execution.count) lt=\(lt.count) salt=\(salt.count) user=\(user)"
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
        let pbody = post.text.replacingOccurrences(of: "\n", with: " ").prefix(240)
        loginTrace += " | POST \(post.status) loc=\(String((post.headers["location"] ?? "").prefix(80))) body=\(pbody)"
        let eh = follow(client + casPath + "/authserver/login?service=" + esc("https://ehall.jsbc.edu.cn/login"))
        loginTrace += " | ehall \(eh.status) loc=\(String((eh.headers["location"] ?? "").prefix(60)))"
        let me = portalJson("/getLoginUser")
        let data = me["data"] as? [String: Any] ?? [:]
        let name = data["userName"] as? String ?? ""
        loginTrace += " | me code=\(me["code"] ?? "nil") name=\(name) cookie=\(jar.keys.sorted().prefix(6).joined(separator: ","))"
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

    func ensureJsxsd() {
        if jsxsdReady { return }
        let target = "/xskb/xskb_list.do"
        let sso = follow(client + jxsPath + "/jsxsd/sso.jsp?jumpUrl=" + (target.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? target))
        let html = sso.text
        let loc = pick(html, "window\\.location\\.href\\s*=\\s*'([^']+)'")
        if !loc.isEmpty, let u = URL(string: loc), let comps = URLComponents(url: u, resolvingAgainstBaseURL: false) {
            if let svc = comps.queryItems?.first(where: { $0.name == "service" })?.value {
                var allowedS = CharacterSet.alphanumerics
                allowedS.insert(charactersIn: "-._*")
                let enc = svc.addingPercentEncoding(withAllowedCharacters: allowedS) ?? svc
                _ = follow(client + casPath + "/authserver/login?service=" + enc)
            }
        }
        jsxsdReady = true
    }

    func timetableHtml(term: String) -> String {
        ensureJsxsd()
        let form = "xnxq01id=" + (term.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? term)
            + "&zc=&kbjcmsid=A86BE84C51154F1A871A5D3E80EF2AB2&sfFD=1&wkbkc=1"
        let h = ["Content-Type": "application/x-www-form-urlencoded",
                 "Referer": client + jxsPath + "/jsxsd/framework/xsMainV.htmlx?jumpUrl=/xskb/xskb_list.do",
                 "Origin": client]
        let r = raq(client + jxsPath + "/jsxsd/xskb/xskb_list.do", method: "POST", headers: h, body: form)
        return r.text
    }

    /// 解析 table#timetable → {"courses":[...]} JSON（与 extract.js 同结构）
    private func ttStrip(_ s: String) -> String {
        var t = s.replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression)
        t = t.replacingOccurrences(of: "&nbsp;", with: " ")
        t = t.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        return t.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func splitByRegex(_ s: String, _ pattern: String) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return [s] }
        let ns = s as NSString
        var out: [String] = []
        var last = 0
        for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
            out.append(ns.substring(with: NSRange(location: last, length: m.range.location - last)))
            last = m.range.location + m.range.length
        }
        out.append(ns.substring(from: last))
        return out
    }

    private func ttDay(_ s: String) -> Int {
        guard let re = try? NSRegularExpression(pattern: "(?:星期|周)([一二三四五六日天])") else { return 0 }
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return 0 }
        var ch = ns.substring(with: m.range(at: 1))
        if ch == "天" { ch = "日" }
        let days = ["一", "二", "三", "四", "五", "六", "日"]
        return (days.firstIndex(of: ch) ?? -1) + 1
    }

    private func ttPairRange(_ s: String) -> [Int]? {
        guard let re = try? NSRegularExpression(pattern: "(\\d{1,2})\\s*[-~－—]\\s*(\\d{1,2})") else { return nil }
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return nil }
        guard let a = Int(ns.substring(with: m.range(at: 1))) else { return nil }
        let b = Int(ns.substring(with: m.range(at: 2))) ?? a
        return a > 0 ? [a, max(a, b)] : nil
    }

    private func ttJieci(_ wk: String) -> [Int]? {
        guard let re = try? NSRegularExpression(pattern: "\\[([0-9\\-]+)\\s*节\\]") else { return nil }
        let ns = wk as NSString
        guard let m = re.firstMatch(in: wk, range: NSRange(location: 0, length: ns.length)) else { return nil }
        let parts = ns.substring(with: m.range(at: 1)).split(separator: "-")
        guard let a = Int(parts.first ?? ""), let b = Int(parts.last ?? ""), a > 0 else { return nil }
        return [a, max(a, b)]
    }

    private func ttAttr(_ attrs: String, _ key: String) -> String {
        guard let re = try? NSRegularExpression(pattern: key + "=[\"']([^\"']*)[\"']") else { return "" }
        let ns = attrs as NSString
        guard let m = re.firstMatch(in: attrs, range: NSRange(location: 0, length: ns.length)) else { return "" }
        return ns.substring(with: m.range(at: 1))
    }

    func coursesJSON(html: String) -> String {
        var list: [[String: Any]] = []
        guard let tiRange = html.range(of: "id=\"timetable\"") ?? html.range(of: "id='timetable'") else {
            return "{\"courses\":[]}"
        }
        let tail = html[tiRange.lowerBound...]
        let table = tail.range(of: "</table>").map { String(tail[..<$0.lowerBound]) } ?? String(tail)
        let rows = table.components(separatedBy: "<tr")

        var dayCol: [Int: Int] = [:]
        var headerRow = -1
        for i in 0..<min(3, rows.count) {
            let cs = splitByRegex(rows[i], "<t[hd]")
            var mp: [Int: Int] = [:]
            if cs.count > 1 {
                for c in 1..<cs.count {
                    let d = ttDay(ttStrip(cs[c]))
                    if d > 0 { mp[c - 1] = d }
                }
            }
            if mp.count >= 3 { dayCol = mp; headerRow = i; break }
        }
        if headerRow < 0 { return "{\"courses\":[]}" }

        var seen = Set<String>()
        var lastStart = 0, lastEnd = 0
        for r in (headerRow + 1)..<rows.count {
            let row = rows[r]
            if !row.contains("<td") { continue }
            let td = row.components(separatedBy: "<td")
            if td.count < 2 { continue }
            let first = ttStrip(td[0])
            if let pr = ttPairRange(first) { lastStart = pr[0]; lastEnd = pr[1] }
            else if let v = Int(first) { lastStart = v; lastEnd = v }
            let rowStart = lastStart, rowEnd = lastEnd

            for j in 1..<td.count {
                guard let day = dayCol[j], day > 0 else { continue }
                let cell = td[j]
                var pairs: [[Int]] = []
                if let reP = try? NSRegularExpression(pattern: "(\\d{1,2}(?:\\s*[-~－—]\\s*\\d{1,2})+)\\s*节") {
                    let ns = cell as NSString
                    for m in reP.matches(in: cell, range: NSRange(location: 0, length: ns.length)) {
                        if let r2 = ttPairRange(ttStrip(ns.substring(with: m.range(at: 1)))) { pairs.append(r2) }
                    }
                }
                var blocks: [String] = []
                if let reB = try? NSRegularExpression(pattern: "class=\"kbcontent\"") {
                    let ns = cell as NSString
                    for m in reB.matches(in: cell, range: NSRange(location: 0, length: ns.length)) {
                        let after = cell.index(cell.startIndex, offsetBy: m.range.location + m.range.length)
                        if let open = cell[after...].firstIndex(of: ">") {
                            var pos = cell.index(after: open)
                            var depth = 1
                            var endIdx = cell.endIndex
                            while pos < cell.endIndex {
                                let nd = cell.range(of: "<div", range: pos..<cell.endIndex)
                                let cd = cell.range(of: "</div>", range: pos..<cell.endIndex)
                                guard let close = cd else { break }
                                if let n = nd, n.lowerBound < close.lowerBound {
                                    depth += 1
                                    pos = n.upperBound
                                } else {
                                    depth -= 1
                                    if depth == 0 { endIdx = close.lowerBound; break }
                                    pos = close.upperBound
                                }
                            }
                            if endIdx > open { blocks.append(String(cell[cell.index(after: open)..<endIdx])) }
                        }
                    }
                }
                if blocks.isEmpty, let r1 = cell.range(of: "class=\"kbcontent1\"") {
                    let tail2 = cell[r1.upperBound...]
                    if let open = tail2.firstIndex(of: ">") { blocks.append(String(tail2[cell.index(after: open)...])) }
                }
                for (bi, blk) in blocks.enumerated() {
                    let segs = splitByRegex(blk, "-{6,}")
                    for segHtml in segs {
                        var name = "", teacher = "", wk = "", room = "", jxlmc = ""
                        if let reF = try? NSRegularExpression(pattern: "<font([^>]*)>([^<]*)</font>") {
                            let ns = segHtml as NSString
                            for m in reF.matches(in: segHtml, range: NSRange(location: 0, length: ns.length)) {
                                let attrs = ns.substring(with: m.range(at: 1))
                                let val = ttStrip(ns.substring(with: m.range(at: 2)))
                                if val.isEmpty { continue }
                                let title = ttAttr(attrs, "title").trimmingCharacters(in: .whitespaces)
                                let nm = ttAttr(attrs, "name").trimmingCharacters(in: .whitespaces)
                                if title.hasPrefix("教师") || title.hasPrefix("老师") { if teacher.isEmpty { teacher = val }; continue }
                                if title.contains("周次") { if wk.isEmpty { wk = val }; continue }
                                if title.hasPrefix("教室") { if room.isEmpty { room = val }; continue }
                                if title.hasPrefix("教学楼") || nm == "jxlmc" { if jxlmc.isEmpty { jxlmc = val }; continue }
                                if !title.isEmpty { continue }
                                if !nm.isEmpty && nm != "jxlmc" { continue }
                                if val.range(of: "^[（(]?\\s*(讲课|实验|上机|学时|理论).*", options: .regularExpression) != nil { continue }
                                if name.isEmpty && val.count <= 30 { name = val }
                            }
                        }
                        name = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        if name.isEmpty { continue }
                        if name.range(of: "^(通知单|班级|备注|讲课|实验|上机).*", options: .regularExpression) != nil { continue }
                        name = name.replacingOccurrences(of: "\\s*[（(]\\s*\\d+\\s*[）)]\\s*$", with: "", options: .regularExpression)
                        if name.isEmpty { continue }

                        let jr = ttJieci(wk)
                        var sp: [Int]
                        if let jr = jr { sp = jr }
                        else if pairs.isEmpty { sp = [rowStart, rowEnd] }
                        else { sp = pairs[min(bi, pairs.count - 1)] }
                        var start = sp[0], end = sp[1]
                        if start <= 0 { continue }
                        if end < start { end = start }

                        var ranges: [[Int]] = []
                        if let reW = try? NSRegularExpression(pattern: "([0-9,\\-]+)\\s*\\(周\\)") {
                            let ns = wk as NSString
                            if let m = reW.firstMatch(in: wk, range: NSRange(location: 0, length: ns.length)) {
                                for part in ns.substring(with: m.range(at: 1)).components(separatedBy: ",") {
                                    let pp = part.components(separatedBy: "-")
                                    if let a = Int(pp.first ?? ""), a > 0 {
                                        let b = Int(pp.last ?? "") ?? a
                                        ranges.append([a, b])
                                    }
                                }
                            }
                        }
                        let key = "\(name)|\(day)|\(start)|\(teacher)"
                        if seen.contains(key) { continue }
                        seen.insert(key)
                        list.append(["name": name, "teacher": teacher,
                                     "room": room.isEmpty ? jxlmc : room,
                                     "day": day, "start": start, "end": end, "ranges": ranges])
                    }
                }
            }
        }
        let obj: [String: Any] = ["courses": list]
        if let d = try? JSONSerialization.data(withJSONObject: obj), let str = String(data: d, encoding: .utf8) { return str }
        return "{\"courses\":[]}"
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
