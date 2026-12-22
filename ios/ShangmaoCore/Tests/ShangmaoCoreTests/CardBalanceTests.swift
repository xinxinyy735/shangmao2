import XCTest
@testable import ShangmaoCore

final class CardBalanceTests: XCTestCase {
    private func sample(_ cards:[[String:Any]], account:String? = nil) -> CardBalances? {
        var data:[String:Any] = ["card":cards,"retcode":0]
        data["account"] = account
        return CardBalances(["data":data])
    }

    func testLedgersStaySeparate() {
        let result = sample([["db_balance":0,"elec_accamt":425,
                              "accinfo":[["name":"补贴","balance":900],["name":"电子账户","balance":425]]]])
        XCTAssertEqual(result?.card,"0.00")
        XCTAssertEqual(result?.electronic,"4.25")
    }

    func testNoGuessingBetweenCards() {
        let cards = [["account":"A","db_balance":"304"],["account":"B","db_balance":"5210"]]
        XCTAssertNil(sample(cards))
        XCTAssertNil(sample(cards,account:"X"))
        XCTAssertEqual(sample(cards,account:"B")?.card,"52.10")
        XCTAssertNil(sample([]))
    }

    func testInvalidBalanceIsNotZero() {
        XCTAssertNil(sample([["db_balance":true]]))
        XCTAssertNil(sample([["db_balance":NSNull()]]))
        XCTAssertNil(sample([["db_balance":"9.01"]]))
        XCTAssertNil(CardBalances(["data":["retcode":1,"card":[["db_balance":1000]]]]))
        let result = sample([["elec_accamt":"5"]])
        XCTAssertNil(result?.card)
        XCTAssertEqual(result?.electronic,"0.05")
    }

    func testAllowedTopUpChoices() {
        XCTAssertEqual(TopUpChoice.amounts,[10,50,100])
        XCTAssertEqual(TopUpChoice.channels,["支付宝","微信支付"])
    }
}
