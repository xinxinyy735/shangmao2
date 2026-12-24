import XCTest
import ShangmaoCore

final class StudyAITests:XCTestCase {
    func testEndpoints() throws {
        for url in ["https://example.org","https://example.org/v1/","https://example.org/v1/chat/completions"] {
            let request = try StudyAI(address:url,model:"demo",key:"test").request("题目")
            XCTAssertEqual(request.url?.absoluteString,"https://example.org/v1/chat/completions")
            XCTAssertFalse(request.httpShouldHandleCookies)
            XCTAssertEqual(request.value(forHTTPHeaderField:"Authorization"),"Bearer test")
            XCTAssertFalse(String(decoding:request.httpBody!,as:UTF8.self).contains("Bearer"))
        }
        for url in ["http://example.org","https://name@example.org","https://example.org?key=value","https://example.org#key"] {
            XCTAssertNil(StudyAI(address:url).endpoint)
        }
    }
    func testInputLimits() throws {
        let config = StudyAI(address:"https://example.org/custom", model:"demo", key:"test")
        XCTAssertEqual(config.endpoint?.path, "/custom/chat/completions")
        XCTAssertNil(StudyAI(address:"https://example.org:0").endpoint)
        XCTAssertThrowsError(try config.request("   "))
        XCTAssertThrowsError(try config.request(String(repeating:"a",count:12001)))
        XCTAssertThrowsError(try StudyAI(address:config.address,model:config.model,key:"bad\nkey").request("问题"))
    }
    func testResponses() throws {
        let data = Data(#"{"choices":[{"message":{"content":"解析"}}]}"#.utf8)
        XCTAssertEqual(try StudyAI.parse(data,status:200),"解析")
        for status in [302,401,429,500] { XCTAssertThrowsError(try StudyAI.parse(data,status:status)) }
        XCTAssertThrowsError(try StudyAI.parse(Data(),status:200))
        XCTAssertThrowsError(try StudyAI().request(""))
    }
}