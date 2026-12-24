import Foundation

public struct StudyAI: Codable, Equatable {
    public var address: String
    public var model: String
    public var key: String

    public init(address: String = "", model: String = "", key: String = "") {
        self.address = address
        self.model = model
        self.key = key
    }

    public enum Failure: String, LocalizedError {
        case config = "请填写 HTTPS 接口地址、模型名和 API Key。地址不能带用户名、查询参数或片段。"
        case question = "请输入题目和选项，最多 12000 个字符。"
        case auth = "模型服务拒绝授权，请检查 API Key 和模型权限。"
        case limit = "调用受限，请检查账户额度或稍后再试。"
        case response = "没有收到文本答案，请检查模型和 Chat Completions 接口地址。"
        public var errorDescription: String? { rawValue }
    }

    public var endpoint: URL? {
        guard var c = URLComponents(string:address), c.scheme?.lowercased()=="https",
              let host = c.host, !host.isEmpty, (1...65535).contains(c.port ?? 443), c.user == nil, c.password == nil,
              c.query == nil, c.fragment == nil else { return nil }
        while c.path.hasSuffix("/") { c.path.removeLast() }
        if c.path.isEmpty { c.path = "/v1" }
        if !c.path.hasSuffix("/chat/completions") { c.path += "/chat/completions" }
        return c.url
    }

    public func request(_ text:String) throws -> URLRequest {
        let question = text.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !question.isEmpty, question.utf16.count <= 12000 else { throw Failure.question }
        guard let url = endpoint, !model.isEmpty, !key.isEmpty,
              key.utf8.allSatisfy({ (33...126).contains($0) }) else { throw Failure.config }
        var request = URLRequest(url:url,cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:60)
        request.httpMethod = "POST"
        request.httpShouldHandleCookies = false
        request.setValue("Bearer "+key,forHTTPHeaderField:"Authorization")
        request.setValue("application/json",forHTTPHeaderField:"Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject:[
            "model":model,"stream":false,"messages":[
                ["role":"system","content":"你是学习辅导老师。用中文给出参考答案和分步解析，选择题逐项说明。信息不完整时说明缺少的条件，不要编造。"],
                ["role":"user","content":question]
            ]
        ])
        return request
    }

    public static func parse(_ data:Data, status:Int) throws -> String {
        if [401,403].contains(status) { throw Failure.auth }
        if status == 429 { throw Failure.limit }
        guard (200..<300).contains(status),
              let obj = try? JSONSerialization.jsonObject(with:data) as? [String:Any],
              let list = obj["choices"] as? [[String:Any]], let message = list.first?["message"] as? [String:Any],
              let text = message["content"] as? String, !text.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty
        else { throw Failure.response }
        return text
    }
}