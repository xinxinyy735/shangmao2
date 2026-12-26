import XCTest
@testable import ShangmaoCore

final class CommerceTests:XCTestCase {
    func testPlanTypes() throws {
        let p = try XCTUnwrap(WashPlan(["skuId":123,"price":"4.00","discountPrice":2.5,"name":"标准洗"]))
        XCTAssertEqual(p.id,"123")
        XCTAssertEqual(p.price,"2.50")
        XCTAssertNil(WashPlan(["skuId":"","price":4]))
        XCTAssertNil(WashPlan(["skuId":42,"price":"--"]))
        let order = WashOrder(number:"test",machine:"test",plan:p,code:"test")
        let saved = try JSONDecoder().decode(WashOrder.self,from:JSONEncoder().encode(order))
        XCTAssertEqual(saved.summary,order.summary)
    }
    func testOrderStatus() {
        XCTAssertEqual(CampusValue.text(NSNumber(value:9007199254740993 as Int64)),"9007199254740993")
        XCTAssertFalse(CampusValue.paid(["code":1,"data":true]))
        XCTAssertFalse(CampusValue.paid(["code":0,"data":false]))
        XCTAssertFalse(CampusValue.paid(["code":0,"data":2]))
        XCTAssertFalse(CampusValue.paid(["code":0,"data":["paid":true]]))
        XCTAssertTrue(CampusValue.paid(["code":0,"data":"1"]))
        XCTAssertTrue(CampusValue.paid(["code":"0","data":true]))
    }
    func testPaymentLinkEscaping() throws {
        let fake = "test=a+b&c=%20/#"
        let link = try XCTUnwrap(CampusValue.alipayURL(fake))
        let parts = try XCTUnwrap(URLComponents(url:link,resolvingAgainstBaseURL:false))
        XCTAssertEqual(parts.scheme,"alipays")
        XCTAssertEqual(parts.queryItems?.count,2)
        XCTAssertEqual(parts.queryItems?.last?.value,fake)
        XCTAssertNil(CampusValue.alipayURL(""))
    }
    func testCardObjectArrayFromLegacyApp() {
        XCTAssertEqual(CampusValue.cardCode([["barcode":"000123"]]),"000123")
        XCTAssertEqual(CampusValue.cardCode([["code":"000456"]]),"000456")
        XCTAssertEqual(CampusValue.cardCode([["barcode":"007","code":"123"]]),"007")
        XCTAssertNil(CampusValue.cardCode([["barcode":"invalid"]]))
        XCTAssertNil(CampusValue.cardCode([["other":"123"]]))
        XCTAssertNil(CampusValue.cardCode([["code":true]]))
    }
    func testCardData() {
        XCTAssertEqual(CampusValue.cardCode(["000123"]),"000123")
        XCTAssertEqual(CampusValue.cardCode([123]),"123")
        XCTAssertNil(CampusValue.cardCode([]))
        XCTAssertNil(CampusValue.cardCode(["invalid"]))
        XCTAssertNil(CampusValue.cardCode([1.2345]))
        XCTAssertEqual(CampusValue.amount("1250"),1250)
    }
}
