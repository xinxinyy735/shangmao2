#if canImport(JavaScriptCore)
import Foundation
import JavaScriptCore

/// Only the two read-only list endpoints use native networking. Interactive pages stay in WebKit.
public struct StudyListEndpoint {
    private let url: URL
    private let host: String

    public init?(_ url:URL) {
        guard url.scheme == "https", let host = url.host, url.port == nil,
              url.user == nil, url.password == nil, url.fragment == nil else { return nil }
        switch (host, url.path) {
        case ("mooc1-api.chaoxing.com","/mycourse/backclazzdata"),
             ("mobilelearn.chaoxing.com","/v2/apis/active/student/activelist"): break
        default: return nil
        }
        self.url = url
        self.host = host
    }

    public func request(cookies:[HTTPCookie], userAgent:String) -> URLRequest {
        let now = Date()
        let matches = cookies.filter { cookie in
            let domain = cookie.domain.lowercased()
            guard domain == host || domain == "." + host || domain == ".chaoxing.com",
                  cookie.expiresDate.map({ $0 > now }) ?? true else { return false }
            let path = cookie.path
            return path == url.path || url.path.hasPrefix(path.hasSuffix("/") ? path : path + "/")
        }.sorted { $0.path.count > $1.path.count }
        var request = URLRequest(url:url,cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:18)
        request.httpShouldHandleCookies = false
        request.setValue(userAgent,forHTTPHeaderField:"User-Agent")
        request.setValue("application/json, text/plain, */*",forHTTPHeaderField:"Accept")
        if !matches.isEmpty {
            for (field,value) in HTTPCookie.requestHeaderFields(with:matches) {
                request.setValue(value,forHTTPHeaderField:field)
            }
        }
        return request
    }

    private static func query(_ parts:URLComponents) -> [String:String] {
        Dictionary((parts.queryItems ?? []).map { ($0.name,$0.value ?? "") },uniquingKeysWith:{ first,_ in first })
    }

    /// Only the bundled cx-list parser is executed. The response is a string value, never script source.
    public func parse(_ data:Data, script:String) -> Data? {
        guard !data.isEmpty, data.count <= 8 * 1024 * 1024, !script.isEmpty,
              let body = String(data:data,encoding:.utf8),
              let parts = URLComponents(url:url,resolvingAgainstBaseURL:false),
              let context = JSContext() else { return nil }
        let input:[String:Any] = ["origin":"https://" + host,"pathname":url.path,
                                  "params":Self.query(parts),"text":body]
        let parseLink: @convention(block) (NSString) -> NSDictionary = { value in
            guard let link = URLComponents(string:value as String), link.scheme?.lowercased() == "https",
                  let domain = link.host?.lowercased(), domain == "chaoxing.com" || domain.hasSuffix(".chaoxing.com"),
                  link.user == nil, link.password == nil, link.port == nil,
                  let href = link.url?.absoluteString else { return [:] }
            return ["href":href, "pathname":link.path, "params":Self.query(link)] as NSDictionary
        }
        context.setObject(input,forKeyedSubscript:"smInput" as NSString)
        context.setObject(parseLink,forKeyedSubscript:"smParseLink" as NSString)
        guard let output = context.evaluateScript(script), context.exception == nil, output.isArray,
              let rows = output.toArray(), JSONSerialization.isValidJSONObject(rows) else { return nil }
        return try? JSONSerialization.data(withJSONObject:rows)
    }
}
#endif
