import XCTest
@testable import ShangmaoCore

final class WashTimingTests: XCTestCase {
    let now = Date(timeIntervalSince1970: 1000)
    func testRefreshAndResume() throws {
        var clock = WashTiming()
        clock.update(minutes: 12, now: now)
        clock.update(minutes: 12, now: now.addingTimeInterval(40))
        let saved = try JSONDecoder().decode(WashTiming.self, from: JSONEncoder().encode(clock))
        XCTAssertEqual(saved.remaining(at: now.addingTimeInterval(92)), "10:28")
        XCTAssertNil(saved.remaining(at: now.addingTimeInterval(720)))
        clock.update(minutes:12,now:now.addingTimeInterval(730))
        XCTAssertNil(clock.remaining(at:now.addingTimeInterval(730)))
    }
    func testCorrectionAndUnknown() {
        var clock = WashTiming()
        clock.update(minutes: 12, now: now)
        clock.update(minutes: 3, now: now.addingTimeInterval(20))
        XCTAssertEqual(clock.remaining(at: now.addingTimeInterval(24)), "02:56")
        clock.update(minutes: 0, now: now)
        XCTAssertNil(clock.remaining(at: now))
    }
    func testTwoIndependentIdleSamples() {
        var clock = WashTiming()
        XCTAssertEqual(clock.confirmedStatus("completed",measured:now),"verifying")
        XCTAssertEqual(clock.confirmedStatus("completed",measured:now.addingTimeInterval(1)),"verifying")
        XCTAssertEqual(clock.confirmedStatus("running",measured:now.addingTimeInterval(12)),"running")
        XCTAssertEqual(clock.confirmedStatus("completed",measured:now.addingTimeInterval(25)),"verifying")
        XCTAssertEqual(clock.confirmedStatus("completed",measured:now.addingTimeInterval(37)),"completed")
        clock.clearConfirmation()
        XCTAssertEqual(clock.confirmedStatus("completed",measured:now.addingTimeInterval(50)),"verifying")
    }
    func testOrderEnd() {
        var clock = WashTiming()
        clock.setEnd(now.addingTimeInterval(25 * 60), now: now)
        XCTAssertEqual(clock.remaining(at: now), "25:00")
        // 同一订单的结束时间有小幅偏差时不重置
        clock.setEnd(now.addingTimeInterval(25 * 60 + 3), now: now.addingTimeInterval(30))
        XCTAssertEqual(clock.remaining(at: now.addingTimeInterval(30)), "24:30")
        // 已过期的订单结束时间 → 清空
        clock.setEnd(now.addingTimeInterval(-5), now: now)
        XCTAssertNil(clock.remaining(at: now))
    }
    func testSeparatePaymentAndDeviceIdentifiers() {
        XCTAssertEqual(WashOrderState.paymentNumber(["orderId":11,"tradeNo":"pay-11"]),"pay-11")
        XCTAssertEqual(WashOrderState.paymentNumber(["orderId":11,"orderNo":"pay-11"]),"pay-11")
        XCTAssertEqual(WashOrderState.paymentNumber(["orderId":11]),"11")
        XCTAssertEqual(WashOrderState.paymentNumber(["orderNo":NSNull()]),"")
        let state = WashOrderState(["id":11,"orderNo":"pay-11","orderStatus":2],order:"pay-11",goods:"82",now:now)
        XCTAssertEqual(state?.id,"11")
    }
    func testDelayedStartAndIdentity() throws {
        // 10:00 local. The estimated finish from creation would already be past.
        let instant = Date(timeIntervalSince1970:7200)
        var row:[String:Any] = ["id":"11","orderNo":"a","orderStatus":2,
          "lineItems":[["goodsId":82]],"createTime":"1970-01-01 09:20:00",
          "markMinutes":30,"completeTime":"1970-01-01 10:20:00"]
        func state(_ id:String = "11",_ goods:String = "82") -> WashOrderState? {
            WashOrderState(row,order:id,goods:goods,now:instant)
        }
        XCTAssertNil(state("12"))
        XCTAssertNil(state("11","83"))
        XCTAssertEqual(state("a")?.deadline,instant.addingTimeInterval(1200))
        XCTAssertEqual(state("")?.deadline,state()?.deadline)
        XCTAssertNil(state()?.estimatedEnd(minutes:40,measured:instant))
        XCTAssertEqual(state()?.estimatedEnd(minutes:20,measured:instant),state()?.deadline)
        row["completeTime"] = "1970-01-01 09:59:00"
        XCTAssertNil(state()?.deadline)
        XCTAssertTrue(try XCTUnwrap(state()).active)
        XCTAssertFalse(try XCTUnwrap(state()).completed)
        row["completeTime"] = nil
        XCTAssertNil(state()?.deadline)
        row["orderStatus"] = 3
        XCTAssertTrue(try XCTUnwrap(state()).completed)
        XCTAssertEqual(state()?.resolveStatus(machine:"running",observedZero:false),"verifying")
        XCTAssertEqual(state()?.resolveStatus(machine:"idle",observedZero:false),"verifying")
        XCTAssertEqual(state()?.resolveStatus(machine:"idle",observedZero:true),"completed")
        row["orderStatus"] = 5
        XCTAssertTrue(try XCTUnwrap(state()).closed)
        XCTAssertFalse(try XCTUnwrap(state()).completed)
        row["lineItems"] = nil
        XCTAssertNil(state(""))
        row["orderStatus"] = 99
        XCTAssertNil(state())
    }
}
