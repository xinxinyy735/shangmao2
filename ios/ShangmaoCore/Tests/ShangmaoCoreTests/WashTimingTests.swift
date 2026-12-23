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
    }
    func testCorrectionAndUnknown() {
        var clock = WashTiming()
        clock.update(minutes: 12, now: now)
        clock.update(minutes: 3, now: now.addingTimeInterval(20))
        XCTAssertEqual(clock.remaining(at: now.addingTimeInterval(24)), "02:56")
        clock.update(minutes: 0, now: now)
        XCTAssertNil(clock.remaining(at: now))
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
}
