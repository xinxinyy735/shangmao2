import XCTest
@testable import ShangmaoCore

final class CardServiceErrorTests: XCTestCase {
    func testRequestAndGrantAreDistinct() {
        let request = CardServiceError.message(status:400,body:#"{"error":"invalid_request"}"#)
        let grant = CardServiceError.message(status:400,body:#"{"error":"invalid_grant","error_description":"private"}"#)
        XCTAssertTrue(request.contains("参数"))
        XCTAssertTrue(grant.contains("未接受本次授权"))
        XCTAssertFalse(grant.contains("private"))
        XCTAssertTrue(grant.contains("HTTP 400"))
    }

    func testUntrustedContentIsNeverDisplayed() {
        for body in ["<html>private</html>",#"{"error":"private","message":"private"}"#,"", "[]"] {
            let message = CardServiceError.message(status:400,body:body)
            XCTAssertFalse(message.contains("private"))
            XCTAssertTrue(message.contains("HTTP 400"))
        }
    }

    func testStatusTakesPrecedence() {
        XCTAssertTrue(CardServiceError.message(status:429,body:"").contains("频繁"))
        XCTAssertTrue(CardServiceError.message(status:503,body:"").contains("暂时"))
        XCTAssertTrue(CardServiceError.message(status:0,body:"").contains("连接失败"))
        XCTAssertTrue(CardServiceError.message(status:200,body:"").contains("不完整"))
    }
}
