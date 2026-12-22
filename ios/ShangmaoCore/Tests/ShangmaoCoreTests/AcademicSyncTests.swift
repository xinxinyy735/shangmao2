import XCTest
@testable import ShangmaoCore

final class AcademicSyncTests:XCTestCase {
    let api = AcademicSync(origin:"https://example.invalid",academicPath:"/school",casPath:"/identity")
    let redirect = #"<script>window.location.href='https://example.invalid/login?lang=zh&amp;service=https%3A%2F%2Fjwglqz.jsbc.edu.cn%2Fjsxsd%2Fmain%3Fa%3D1%26b%3D2'</script>"#
    func testSSOAndTermPOST() throws {
        var calls:[String] = []
        let result = try api.load(term:"2026-2027-1",get:{ url in
            calls.append(url)
            return .init(200,calls.count == 1 ? self.redirect : "教务主页")
        },post:{ url,headers,body in
            calls.append(url)
            XCTAssertEqual(headers["Origin"],"https://example.invalid")
            XCTAssertTrue(headers["Referer"]!.hasSuffix("/framework/xsMainV.htmlx?jumpUrl=/xskb/xskb_list.do"))
            XCTAssertEqual(body,"xnxq01id=2026-2027-1&zc=&kbjcmsid=A86BE84C51154F1A871A5D3E80EF2AB2&sfFD=1&wkbkc=1")
            return .init(200,"<table id='timetable'></table>")
        })
        XCTAssertEqual(calls,["https://example.invalid/school/jsxsd/sso.jsp?jumpUrl=%2Fxskb%2Fxskb_list.do",
            "https://example.invalid/identity/authserver/login?service=https%3A%2F%2Fjwglqz.jsbc.edu.cn%2Fjsxsd%2Fmain%3Fa%3D1%26b%3D2",
            "https://example.invalid/school/jsxsd/xskb/xskb_list.do"])
        XCTAssertTrue(TimetableParser.containsTable(result))
    }
    func testUnauthorizedStopsBeforeQuery() {
        for body in ["<input type='password'>","window.location.href='/login'",""] {
            XCTAssertThrowsError(try api.load(term:"2026-2027-1",get:{_ in .init(200,body)},post:{_,_,_ in
                XCTFail("unexpected query"); return .init(500,"")
            }))
        }
    }
    func testUnknownResponseDoesNotRetryWithGET() {
        var requests = 0
        XCTAssertThrowsError(try api.load(term:"2026-2027-1",get:{_ in requests += 1; return .init(200,"教务主页")},post:{_,_,_ in
            requests += 1
            return .init(200,String(repeating:"x",count:11412))
        })) { error in XCTAssertTrue(error.localizedDescription.contains("11412")) }
        XCTAssertEqual(requests,2)
    }
}
