#if canImport(JavaScriptCore)
import XCTest
@testable import ShangmaoCore

final class StudyListTests: XCTestCase {
    private let list = "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1"
    private let sign = "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist?classId=10&courseId=42"
    private func rows(_ body:String, _ address:String) throws -> [[String:Any]]? {
        let root = URL(fileURLWithPath:#filePath).deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent()
        let script = try String(contentsOf:root.appendingPathComponent("ShangmaoAssistant/Sources/cx-list.txt"),encoding:.utf8)
        let endpoint = try XCTUnwrap(StudyListEndpoint(URL(string:address)!))
        guard let data = endpoint.parse(Data(body.utf8),script:script) else { return nil }
        return try JSONSerialization.jsonObject(with:data) as? [[String:Any]]
    }

    func testEnrolledClassFromSquareLink() throws {
        let raw = #"{"result":1,"channelList":[{"content":{"id":10,"course":{"data":[{"id":42,"name":"测试课","courseSquareUrl":"https://tsjy.chaoxing.com/plaza/app?personId=71&courseId=42&classId=10&userId=22"}]}}}]}"#
        let course = try XCTUnwrap(rows(raw,list)?.first)
        XCTAssertEqual(course["uid"] as? String,"22")
        XCTAssertEqual(course["classHome"] as? String,"https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/stu?courseid=42&clazzid=10&cpi=71&ut=s")
        let bad = raw.replacingOccurrences(of:"tsjy.chaoxing.com",with:"tsjy.chaoxing.com.example.org")
        XCTAssertEqual(try rows(bad,list)?.first?["classHome"] as? String,"")
    }

    func testActivityStaysInClass() throws {
        let raw = #"{"result":true,"activeList":[{"activePrimaryId":11,"classId":99,"status":1,"activeType":2},{"activeId":33,"status":1,"activeType":2}]}"#
        let items = try XCTUnwrap(rows(raw,sign))
        XCTAssertEqual(items.count,1)
        XCTAssertEqual(items.first?["url"] as? String,"https://mobilelearn.chaoxing.com/newsign/preSign?activePrimaryId=33&courseId=42&classId=10&general=1&sys=1&ls=1&appType=15&ut=s&tid=")
        XCTAssertNil(try rows(raw,list))
    }

    func testInvalidResponseIsDifferentFromEmpty() throws {
        XCTAssertNil(try rows("<html>登录</html>",list))
        XCTAssertNil(try rows(#"{"result":0,"channelList":[]}"#,list))
        XCTAssertNil(try rows("",sign))
        XCTAssertEqual(try rows(#"{"result":true,"data":{"activeList":[]}}"#,sign)?.count,0)
        XCTAssertEqual(try rows(#"{"result":1,"channelList":[]}"#,list)?.count,0)
    }

    func testOnlyRequestedListReceivesMatchingCookies() throws {
        for wrong in ["http://mooc1-api.chaoxing.com/mycourse/backclazzdata",
                      "https://mobilelearn.chaoxing.com/mycourse/backclazzdata",list + "#fragment",
                      list.replacingOccurrences(of:"mooc1-api",with:"user@mooc1-api"),
                      list.replacingOccurrences(of:".com/",with:".com.example.org/"),
                      sign.replacingOccurrences(of:".com/",with:".com:8000/")] {
            XCTAssertNil(StudyListEndpoint(URL(string:wrong)!))
        }
        func cookie(_ name:String, _ domain:String, _ path:String = "/") -> HTTPCookie {
            HTTPCookie(properties:[.name:name,.value:"sample",.domain:domain,.path:path,.secure:"TRUE"])!
        }
        let samples = [cookie("common",".chaoxing.com"),cookie("course","mooc1-api.chaoxing.com","/mycourse"),
                       cookie("otherpath","mooc1-api.chaoxing.com","/my"),cookie("signin","mobilelearn.chaoxing.com"),
                       cookie("foreign",".example.org"),cookie("suffix",".com")]
        let request = try XCTUnwrap(StudyListEndpoint(URL(string:list)!)).request(cookies:samples,userAgent:"client")
        let pairs = try XCTUnwrap(request.value(forHTTPHeaderField:"Cookie")).components(separatedBy:"; ")
        XCTAssertEqual(Set(pairs),Set(["common=sample","course=sample"]))
        XCTAssertFalse(request.httpShouldHandleCookies)
        XCTAssertEqual(request.value(forHTTPHeaderField:"User-Agent"),"client")
        XCTAssertEqual(request.httpMethod,"GET")
        XCTAssertEqual(request.url?.absoluteString,list)
    }
}
#endif
