import Foundation

public enum CardServiceError {
    // Never display server-supplied descriptions, URLs, identifiers or raw bodies.
    public static func message(status: Int, body: String) -> String {
        if status == 0 { return "一卡通授权服务连接失败，请检查网络后重试。" }
        let suffix = "（HTTP \(status)）"
        if (200..<300).contains(status) { return "一卡通授权结果不完整" + suffix }
        if status == 429 { return "一卡通请求过于频繁，请稍后重试" + suffix }
        if (500..<600).contains(status) { return "一卡通服务暂时不可用，请稍后重试" + suffix }
        guard let object = try? JSONSerialization.jsonObject(with: Data(body.utf8)) as? [String:Any] else {
            return "一卡通授权失败，服务未返回可识别的错误信息" + suffix
        }
        let reason: String
        switch object["error"] as? String {
        case "invalid_request": reason = "一卡通服务报告请求参数有误"
        case "invalid_grant": reason = "一卡通服务未接受本次授权"
        case "invalid_client", "unauthorized_client": reason = "一卡通服务未认可当前应用，请联系应用维护者"
        case "invalid_scope", "unsupported_grant_type": reason = "一卡通服务不支持当前申请的权限或授权方式"
        case "access_denied": reason = "一卡通服务拒绝访问"
        case "temporarily_unavailable": reason = "一卡通服务暂时不可用，请稍后重试"
        default: reason = "一卡通授权失败，服务未说明可识别的原因"
        }
        return reason + suffix
    }
}
