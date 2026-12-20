import Foundation

/// nct 校园生活服务（宿舍淋浴 / 浴室预约）接口客户端
enum NctApi {
    static let base = "https://nct.jsbc.edu.cn"

    static var token: String {
        get { UserDefaults.standard.string(forKey: "nct.token") ?? "" }
        set { UserDefaults.standard.set(NctApi.normalizeToken(newValue), forKey: "nct.token") }
    }

    /// 允许粘贴整串 "jwt=…; path=/"、"Authorization: Bearer …" 或裸 JWT
    static func normalizeToken(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let r = s.range(of: "Bearer ") { s = String(s[r.upperBound...]).trimmingCharacters(in: .whitespaces) }
        if let r = s.range(of: "jwt=") {
            var t = String(s[r.upperBound...])
            if let semi = t.firstIndex(of: ";") { t = String(t[..<semi]) }
            s = t.trimmingCharacters(in: .whitespaces)
        }
        if let r = s.range(of: "eyJ") { s = String(s[r.lowerBound...]) }
        if let sp = s.firstIndex(of: " ") { s = String(s[..<sp]) }
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    // ---------- SM3 ----------
    private static func rotl(_ x: UInt32, _ n: Int) -> UInt32 {
        let m = UInt32(n % 32)
        if m == 0 { return x }
        return (x << m) | (x >> (32 - m))
    }
    private static func p0(_ x: UInt32) -> UInt32 { x ^ rotl(x, 9) ^ rotl(x, 17) }
    private static func p1(_ x: UInt32) -> UInt32 { x ^ rotl(x, 15) ^ rotl(x, 23) }

    static func sm3(_ msg: [UInt8]) -> [UInt8] {
        var v: [UInt32] = [0x7380166f, 0x4914b2b9, 0x172442d7, 0xda8a0600,
                           0xa96f30bc, 0x163138aa, 0xe38dee4d, 0xb0fb0e4e]
        var data = msg
        let len = msg.count
        data.append(0x80)
        while data.count % 64 != 56 { data.append(0) }
        let bitLen = UInt64(len) * 8
        for shift in stride(from: 56, through: 0, by: -8) {
            data.append(UInt8((bitLen >> UInt64(shift)) & 0xff))
        }
        var offset = 0
        while offset < data.count {
            var w = [UInt32](repeating: 0, count: 68)
            var w1 = [UInt32](repeating: 0, count: 64)
            for i in 0..<16 {
                let o = offset + i * 4
                w[i] = (UInt32(data[o]) << 24) | (UInt32(data[o + 1]) << 16)
                    | (UInt32(data[o + 2]) << 8) | UInt32(data[o + 3])
            }
            for i in 16..<68 {
                let x = w[i - 16] ^ w[i - 9] ^ rotl(w[i - 3], 15)
                w[i] = p1(x) ^ rotl(w[i - 13], 7) ^ w[i - 6]
            }
            for i in 0..<64 { w1[i] = w[i] ^ w[i + 4] }
            var a = v[0], b = v[1], c = v[2], d = v[3], e = v[4], f = v[5], g = v[6], h = v[7]
            for j in 0..<64 {
                let tj: UInt32 = j < 16 ? 0x79cc4519 : 0x7a879d8a
                let ss1 = rotl(rotl(a, 12) &+ e &+ rotl(tj, j % 32), 7)
                let ss2 = ss1 ^ rotl(a, 12)
                let ff: UInt32 = j < 16 ? (a ^ b ^ c) : ((a & b) | (a & c) | (b & c))
                let gg: UInt32 = j < 16 ? (e ^ f ^ g) : ((e & f) | ((~e) & g))
                let tt1 = ff &+ d &+ ss2 &+ w1[j]
                let tt2 = gg &+ h &+ ss1 &+ w[j]
                d = c; c = rotl(b, 9); b = a; a = tt1
                h = g; g = rotl(f, 19); f = e; e = p0(tt2)
            }
            v[0] ^= a; v[1] ^= b; v[2] ^= c; v[3] ^= d
            v[4] ^= e; v[5] ^= f; v[6] ^= g; v[7] ^= h
            offset += 64
        }
        var out: [UInt8] = []
        for x in v {
            out.append(UInt8((x >> 24) & 0xff))
            out.append(UInt8((x >> 16) & 0xff))
            out.append(UInt8((x >> 8) & 0xff))
            out.append(UInt8(x & 0xff))
        }
        return out
    }

    private static func hexBytes(_ s0: String) -> [UInt8] {
        var s = s0
        if s.count % 2 == 1 { s = "0" + s }
        var out: [UInt8] = []
        var i = s.startIndex
        while i < s.endIndex {
            let j = s.index(i, offsetBy: 2)
            if let b = UInt8(s[i..<j], radix: 16) { out.append(b) }
            i = j
        }
        return out
    }

    private static func hex(_ b: [UInt8]) -> String {
        b.map { String(format: "%02X", $0) }.joined()
    }

    private static func rnd16() -> String {
        let chars = Array("0123456789ABCDEF")
        return (0..<16).map { _ in String(chars[Int.random(in: 0..<16)]) }.joined()
    }

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s
    }

    // ---------- HTTP ----------
    static func call(_ method: String, _ path: String, _ params: [String: Any] = [:]) -> [String: Any] {
        let cap = rnd16()
        let pre = String(cap.dropFirst(8)) + "300248" + String(cap.prefix(8))
        let sign = hex(sm3(hexBytes(pre)))
        var all: [String: Any] = ["hostFlag": "weCom", "hostAngent": "", "aliUid": ""]
        for (k, v) in params { all[k] = v }
        var urlStr = base + path
        var body: Data? = nil
        if method == "GET" {
            let q = all.map { "\(enc($0.key))=\(enc("\($0.value)"))" }.joined(separator: "&")
            urlStr += "?" + q
        } else {
            body = try? JSONSerialization.data(withJSONObject: all)
        }
        guard let url = URL(string: urlStr) else { return ["code": -1, "msg": "bad url"] }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 20
        req.setValue(cap, forHTTPHeaderField: "Captcha")
        req.setValue(sign, forHTTPHeaderField: "Signdata")
        req.setValue("", forHTTPHeaderField: "dpCode")
        if !token.isEmpty { req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if let b = body {
            req.httpBody = b
            req.setValue("application/json;charset=UTF-8", forHTTPHeaderField: "Content-Type")
        }
        let sem = DispatchSemaphore(value: 0)
        var out: [String: Any] = ["code": -2, "msg": "timeout"]
        URLSession.shared.dataTask(with: req) { data, _, err in
            if let d = data, let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                out = o
            } else if let e = err {
                out = ["code": -2, "msg": e.localizedDescription]
            }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 25)
        return out
    }

    static func bathRooms() -> [String: Any] { call("GET", "/api/v1/app/base-bath-room") }
    static func applyWaterCode() -> [String: Any] { call("POST", "/api/v1/app/base-bath-room/applyWaterCode") }
    static func todayRecord() -> [String: Any] { call("POST", "/api/v1/app/base-bath-room/todayRecord") }
    static func bathRecords() -> [String: Any] {
        call("POST", "/api/v1/app/base-bath-room/allRecord", ["queryType": 0, "pageSize": 10, "pageIndex": 1])
    }
    static func bookTime(_ roomId: String) -> [String: Any] {
        call("POST", "/api/v1/app/base-bath-room/bookTime", ["roomId": roomId])
    }
    static func cancelBook(_ bookId: String) -> [String: Any] {
        call("POST", "/api/v1/app/base-bath-room/cancelBook", ["bookId": bookId])
    }
    private static var nctTimer: Timer?

    /// App 启动/回前台时调一次，并在前台每 20 分钟续期一次
    static func refreshIfNeeded() {
        guard !token.isEmpty else { return }
        DispatchQueue.global(qos: .utility).async {
            _ = refreshToken()
            DispatchQueue.main.async {
                nctTimer?.invalidate()
                nctTimer = Timer.scheduledTimer(withTimeInterval: 20 * 60, repeats: true) { _ in
                    guard !token.isEmpty else { return }
                    DispatchQueue.global(qos: .utility).async { _ = refreshToken() }
                }
            }
        }
    }

    static func refreshToken() -> [String: Any] {
        let r = call("GET", "/api/v1/refresh_token", ["token": token])
        var nt = r["token"] as? String ?? ""
        if nt.isEmpty, let d = r["data"] as? [String: Any] { nt = d["token"] as? String ?? "" }
        if !nt.isEmpty { token = nt }
        return r
    }
}
