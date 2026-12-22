import Foundation
import Network
import ShangmaoCore

/// 最小 HTTP/1.1 客户端（NWConnection + TLS），用于绕开 URLSession 的 cookie 管理行为。
/// 只在 URLSession 返回 401 时兜底使用（CAS 登录 POST 曾因 URLSession 不带 Cookie 头而 401）。
final class RawHttp {
    struct Result {
        let status: Int
        let headers: [String: String]   // 全部小写 key；多个 set-cookie 用 ", " 合并
        let body: String
    }

    static func send(_ urlString: String, method: String, headers: [String: String], body: String?, timeout: TimeInterval = 25) -> Result {
        guard let url = URL(string: urlString), let host = url.host else {
            return Result(status: 0, headers: [:], body: "")
        }
        let isTls = url.scheme?.lowercased() == "https"
        let port = UInt16(url.port ?? (isTls ? 443 : 80))
        let tcpOpts = NWProtocolTCP.Options()
        let params: NWParameters = isTls
            ? NWParameters(tls: NWProtocolTLS.Options(), tcp: tcpOpts)
            : NWParameters(tls: nil, tcp: tcpOpts)
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            return Result(status: 0, headers: [:], body: "")
        }
        let conn = NWConnection(host: NWEndpoint.Host(host), port: nwPort, using: params)
        let q = DispatchQueue(label: "rawhttp.serial")

        let sem = DispatchSemaphore(value: 0)
        var status = 0
        var hdrs: [String: String] = [:]
        var buf = Data()
        var finished = false
        var seenHead = false

        let pathQ = (url.path.isEmpty ? "/" : url.path) + (url.query.map { "?" + $0 } ?? "")
        var req = "\(method) \(pathQ) HTTP/1.1\r\nHost: \(host)\(port == 443 ? "" : ":" + String(port))\r\nConnection: close\r\nAccept-Encoding: identity\r\n"
        for (k, v) in headers where !k.isEmpty { req += "\(k): \(v)\r\n" }
        if let b = body, method != "GET" { req += "Content-Length: \(b.utf8.count)\r\n" }
        req += "\r\n"
        if let b = body, method != "GET" { req += b }
        let reqData = req.data(using: .utf8) ?? Data()

        func parseHead() -> Bool {
            guard let r = buf.range(of: Data([13, 10, 13, 10])) else { return false }
            let headData = buf.subdata(in: 0..<r.lowerBound)
            buf.removeSubrange(0..<r.upperBound)
            let head = String(data: headData, encoding: .utf8) ?? ""
            let lines = head.components(separatedBy: "\r\n")
            if let f = lines.first {
                let ps = f.components(separatedBy: " ")
                if ps.count >= 2 { status = Int(ps[1]) ?? 0 }
            }
            for l in lines.dropFirst() {
                guard let i = l.firstIndex(of: ":") else { continue }
                let k = l[..<i].trimmingCharacters(in: .whitespaces).lowercased()
                let v = l[l.index(after: i)...].trimmingCharacters(in: .whitespaces)
                if let old = hdrs[k], !old.isEmpty {
                    hdrs[k] = old + (k == "set-cookie" ? ", " : " ") + v
                } else {
                    hdrs[k] = v
                }
            }
            return true
        }

        func finish() {
            if finished { return }
            finished = true
            sem.signal()
        }

        func readMore() {
            conn.receive(minimumIncompleteLength: 1, maximumLength: 65536) { chunk, _, isComplete, error in
                guard !finished else { return }
                if let c = chunk, !c.isEmpty { buf.append(c) }
                if !seenHead { seenHead = parseHead() }
                if isComplete || error != nil { finish(); return }
                if seenHead, let clS = hdrs["content-length"], let cl = Int(clS), buf.count >= cl {
                    finish(); return
                }
                readMore()
            }
        }

        conn.stateUpdateHandler = { st in
            switch st {
            case .ready:
                conn.send(content: reqData, completion: .contentProcessed { _ in readMore() })
            case .failed, .waiting, .cancelled:
                finish()
            default:
                break
            }
        }
        conn.start(queue: q)
        let timedOut = sem.wait(timeout:.now() + timeout) == .timedOut
        q.sync { finished = true }
        conn.cancel()
        if timedOut { return Result(status:0,headers:[:],body:"") }

        if !seenHead { seenHead = parseHead() }
        var bodyData = buf
        if let te = hdrs["transfer-encoding"], te.lowercased().contains("chunked") {
            bodyData = dechunk(bodyData)
        } else if let clS = hdrs["content-length"], let cl = Int(clS), bodyData.count > cl {
            bodyData = bodyData.prefix(cl)
        }
        if let expected = hdrs["content-length"].flatMap(Int.init), bodyData.count < expected {
            return Result(status:0,headers:[:],body:"")
        }
        let text = TimetableParser.decode(bodyData)
        return Result(status: status, headers: hdrs, body: text)
    }

    private static func dechunk(_ d: Data) -> Data {
        var out = Data()
        var i = d.startIndex
        while i < d.endIndex {
            guard let lineRange = d[i...].range(of: Data([13, 10])) else { break }
            let line = String(data: d[i..<lineRange.lowerBound], encoding: .utf8) ?? ""
            let sizeStr = line.split(separator: ";").first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? "0"
            guard let size = Int(sizeStr, radix: 16), size > 0 else { break }
            let start = lineRange.upperBound
            let end = d.index(start, offsetBy: size, limitedBy: d.endIndex) ?? d.endIndex
            out.append(d[start..<end])
            i = d.index(end, offsetBy: 2, limitedBy: d.endIndex) ?? d.endIndex
        }
        return out
    }
}
