import XCTest
@testable import ShangmaoCore

final class CampusCardDataTests: XCTestCase {
    func testDistinctResources() {
        XCTAssertEqual(Set(CardResource.allCases.map(\.rawValue)).count, 5)
        XCTAssertTrue(CardResource.allCases.allSatisfy {
            $0.rawValue.hasPrefix("/") && !$0.rawValue.contains("?") && !$0.rawValue.contains("://")
        })
        XCTAssertTrue(CardResource.totals.rawValue.contains("/turnover/"))
    }

    func testPortalReadOnlyOrder() {
        var calls = [String]()
        let amount = CampusCardData.readBalance(user:"TEST",open:{ path in
            calls.append(path)
            return (200,"<html>我的校园卡</html>")
        },post:{ path in
            calls.append(path)
            return (200,#"{"data":{"rows":[{"XH":"TEST","余额（元）":"45.06"}]}}"#)
        })
        XCTAssertEqual(calls,[CampusCardData.mobileEntry,CampusCardData.information])
        XCTAssertEqual(amount,"45.06 元")
    }

    func testNoRequestAfterFailedEntry() {
        for status in [0,302,401,403,500] {
            let response = CampusCardData.readBalance(user:"TEST",open:{ _ in (status,"error") },
                post:{ _ in XCTFail("Unexpected call"); return (0,"") })
            XCTAssertNil(response)
        }
    }

    func testRejectDataInsideError() {
        let sample = #"{"data":{"balanceYuan":10}}"#
        for status in [0,302,400,401,403,500] {
            XCTAssertNil(CampusCardData.response(status:status,text:sample))
        }
        for body in [#"{"success":false,"data":{"balanceYuan":10}}"#,
                     #"{"status":403,"data":{}}"#, #"{"error":"rejected","data":{}}"#,
                     "<html>登录</html>", "[]"] {
            XCTAssertNil(CampusCardData.response(status:200,text:body))
        }
        XCTAssertNotNil(CampusCardData.response(status:200,text:sample))
    }

    func testBalanceUnitsAndAccountBoundaries() {
        func amount(_ data:[String:Any]) -> String? {
            CampusCardData.balance(["data":data],user:"TEST")
        }
        XCTAssertEqual(amount(["balanceFen":207]),"2.07 元")
        XCTAssertEqual(amount(["balance":"0.50元"]),"0.50 元")
        XCTAssertEqual(amount(["balance":"￥18"]),"18.00 元")
        XCTAssertEqual(amount(["balance":0,"unit":"元"]),"0.00 元")
        XCTAssertNil(amount(["balance":9800]))
        XCTAssertNil(amount(["balanceYuan":true]))
        XCTAssertNil(amount(["balanceFen":"3.45元"]))
        XCTAssertNil(amount(["balanceYuan":10,"XH":"OTHER"]))
        XCTAssertNil(amount(["rows":[["balanceYuan":1],["balanceYuan":2]]]))
        XCTAssertNil(amount(["error":"denied","balanceYuan":10]))
    }
}
