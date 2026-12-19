import Foundation
import CommonCrypto

struct CxCourse: Identifiable, Hashable {
    let id = UUID()
    let name: String
    let teacher: String
    let courseId: String
}

/// 学习通：登录 / 课程（对应 Android 的 CxClient.kt，移植自旧 Cx.java）
final class CxClient {
    static let shared = CxClient()

    private let passKey = "u2oh6Vu^HWe4_AES"
    private let ua = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/118.0.0.0 Mobile Safari/537.36"
    private let defaults = UserDefaults.standard

    var user: String { defaults.string(forKey: "cx.user") ?? "" }
    var pass: String { defaults.string(forKey: "cx.pass") ?? "" }

    private func enc(_ text: String) -> String {
        let keyData = passKey.data(using: .utf8)!
        let input = text.data(using: .utf8)!
        let cap = input.count + kCCBlockSizeAES128
        var out = Data(count: cap)
        var outLen = 0
        let n = input.count
        let keyLen = keyData.count
        let status = out.withUnsafeMutableBytes { outBytes -> CCCryptorStatus in
            input.withUnsafeBytes { inBytes -> CCCryptorStatus in
                keyData.withUnsafeBytes { keyBytes -> CCCryptorStatus in
                    CCCrypt(CCOperation(kCCEncrypt),
                            CCAlgorithm(kCCAlgorithmAES),
                            CCOptions(kCCOptionPKCS7Padding),
                            keyBytes.baseAddress, keyLen,
                            keyBytes.baseAddress,
                            inBytes.baseAddress, n,
                            outBytes.baseAddress, cap,
                            &outLen)
                }
            }
        }
        guard status == kCCSuccess else { return "" }
        return out.prefix(outLen).base64EncodedString()
    }

    private func urlEncoded(_ s: String) -> String {
        return s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s
    }

    func login(account: String, password: String) async -> (ok: Bool, msg: String) {
        let page = "https://passport2.chaoxing.com/login?fid=&refer=https%3A%2F%2Fi.chaoxing.com"
        if let u = URL(string: page) {
            var req = URLRequest(url: u)
            req.setValue(ua, forHTTPHeaderField: "User-Agent")
            _ = try? await URLSession.shared.data(for: req)
        }
        guard let url = URL(string: "https://passport2.chaoxing.com/fanyalogin") else { return (false, "地址无效") }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue(ua, forHTTPHeaderField: "User-Agent")
        req.setValue("application/x-www-form-urlencoded; charset=UTF-8", forHTTPHeaderField: "Content-Type")
        req.setValue(page, forHTTPHeaderField: "Referer")
        let body = [
            "fid=-1",
            "uname=\(urlEncoded(enc(account)))",
            "password=\(urlEncoded(enc(password)))",
            "refer=https%3A%2F%2Fi.chaoxing.com",
            "t=true", "forbidotherlogin=0", "validate=",
            "doubleFactorLogin=0", "independentId=0", "independentNameId=0"
        ].joined(separator: "&")
        req.httpBody = body.data(using: .utf8)
        do {
            let (data, _) = try await URLSession.shared.data(for: req)
            if let j = try JSONSerialization.jsonObject(with: data) as? [String: Any] {
                let ok = (j["status"] as? Bool) ?? false
                let msg = (j["msg2"] as? String) ?? (ok ? "登录成功" : "账号或密码错误")
                if ok {
                    defaults.set(account.trimmingCharacters(in: .whitespaces), forKey: "cx.user")
                    defaults.set(password, forKey: "cx.pass")
                    persistCookies()
                }
                return (ok, msg)
            }
            return (false, "返回无法解析")
        } catch {
            return (false, "登录失败：\(error.localizedDescription)")
        }
    }

    private func persistCookies() {
        guard let cookies = HTTPCookieStorage.shared.cookies else { return }
        let header = cookies.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
        defaults.set(header, forKey: "cx.cookieHeader")
    }

    func courses() async -> [CxCourse] {
        guard let url = URL(string: "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1") else { return [] }
        var req = URLRequest(url: url)
        req.setValue(ua, forHTTPHeaderField: "User-Agent")
        req.setValue("https://mooc1.chaoxing.com/", forHTTPHeaderField: "Referer")
        req.setValue("application/json, text/javascript, */*; q=0.01", forHTTPHeaderField: "Accept")
        req.setValue("XMLHttpRequest", forHTTPHeaderField: "X-Requested-With")
        do {
            let (data, _) = try await URLSession.shared.data(for: req)
            guard let j = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let chs = j["channelList"] as? [[String: Any]] else { return [] }
            var out: [CxCourse] = []
            for ch in chs {
                guard let content = ch["content"] as? [String: Any],
                      let course = content["course"] as? [String: Any],
                      let arr = course["data"] as? [[String: Any]] else { continue }
                for d in arr {
                    let name = (d["name"] as? String) ?? ""
                    let cid = "\(d["id"] ?? "")"
                    if name.isEmpty || cid.isEmpty { continue }
                    let teacher = (d["teacherfactor"] as? String) ?? ""
                    out.append(CxCourse(name: name, teacher: teacher, courseId: cid))
                }
            }
            return out
        } catch {
            return []
        }
    }
}
