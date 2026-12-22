import Foundation

/// The portal identity and the academic system are separate stages.
public struct AcademicSync {
    public struct Page {
        public let status: Int
        public let text: String
        public init(_ status:Int, _ text:String) { self.status = status; self.text = text }
    }
    public struct Failure: LocalizedError {
        public let errorDescription: String?
        init(_ message:String) { errorDescription = message }
    }
    let origin: String
    let root: String
    let login: String
    public init(origin:String, academicPath:String, casPath:String) {
        self.origin = origin
        root = origin + academicPath + "/jsxsd"
        login = origin + casPath + "/authserver/login?service="
    }

    private func check(_ page: Page, _ stage: String) throws {
        guard page.status > 0 else { throw Failure("\(stage)连接失败。") }
        guard (200..<300).contains(page.status) else {
            throw Failure("\(stage)返回 HTTP \(page.status)。")
        }
        let kind = TimetableParser.pageDescription(page.text)
        if kind == "登录页" || kind == "权限提示页" {
            throw Failure("\(stage)返回\(kind)，请在学校端确认登录状态。")
        }
    }

    // Decode a form field exactly once, then re-encode it for the CAS request.
    static func service(in html: String) throws -> String? {
        let pattern = #"(?i)(?:window\.)?location(?:\.href)?\s*=\s*['"]([^'"]+)['"]"#
        let regex = try NSRegularExpression(pattern:pattern)
        let matches = regex.matches(in:html,range:NSRange(html.startIndex...,in:html))
        for match in matches {
            guard let r = Range(match.range(at:1),in:html) else { continue }
            let address = String(html[r]).replacingOccurrences(of:"&amp;",with:"&")
            guard let query = URLComponents(string:address)?.percentEncodedQuery else { continue }
            for item in query.split(separator:"&") where item.hasPrefix("service=") {
                let value = String(item.dropFirst(8)).replacingOccurrences(of:"+",with:" ")
                guard let service = value.removingPercentEncoding,
                      let url = URL(string:service), let host = url.host?.lowercased(),
                      host.hasSuffix(".jsbc.edu.cn"), ["https","http"].contains(url.scheme ?? ""),
                      url.user == nil, url.password == nil else {
                    throw Failure("教务授权地址格式不符。")
                }
                return service
            }
        }
        if !matches.isEmpty && !TimetableParser.containsTable(html) &&
            !html.contains("xsMainV.htmlx") && !html.contains("/jsxsd/framework/") {
            throw Failure("教务入口返回了未识别的跳转，尚未完成授权。")
        }
        return nil
    }

    public func load(term:String, get:(String)->Page,
                     post:(String,[String:String],String)->Page) throws -> String {
        let target = "/xskb/xskb_list.do"
        let entry = get(root + "/sso.jsp?jumpUrl=" + TimetableParser.queryValue(target))
        try check(entry,"教务入口")
        let service = try Self.service(in:entry.text)
        if let service = service {
            let authorization = get(login + TimetableParser.queryValue(service))
            try check(authorization,"教务授权")
            guard !authorization.text.isEmpty else { throw Failure("教务授权未返回内容。") }
        } else if !TimetableParser.containsTable(entry.text) &&
                    !entry.text.contains("xsMainV.htmlx") &&
                    !entry.text.contains("/jsxsd/") && !entry.text.contains("教务") {
            throw Failure("教务入口未确认授权（\(entry.status)，\(entry.text.utf8.count) 字节）。")
        }
        let form = "xnxq01id=" + TimetableParser.queryValue(term)
            + "&zc=&kbjcmsid=A86BE84C51154F1A871A5D3E80EF2AB2&sfFD=1&wkbkc=1"
        let headers = ["Content-Type":"application/x-www-form-urlencoded",
                       "Referer":root + "/framework/xsMainV.htmlx?jumpUrl=" + target,
                       "Origin":origin]
        let result = post(root + target,headers,form)
        try check(result,"课表查询")
        guard TimetableParser.containsTable(result.text) else {
            let page = TimetableParser.pageDescription(result.text)
            let step = service == nil ? "教务入口直达" : "教务授权返回后"
            throw Failure("\(step)，\(term) 查询返回\(page)（\(result.status)，\(result.text.utf8.count) 字节）。")
        }
        return result.text
    }
}
