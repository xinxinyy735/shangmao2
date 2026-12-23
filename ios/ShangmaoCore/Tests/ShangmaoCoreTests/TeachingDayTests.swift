import XCTest
@testable import ShangmaoCore

final class TeachingDayTests: XCTestCase {
    private let start = ISO8601DateFormatter().date(from:"2026-09-07T00:00:00+08:00")!
    private func day(_ offset:Int, _ minute:Int = 0) -> TeachingDay {
        TeachingDay(date:start.addingTimeInterval(Double(offset*86400+minute*60)), monday:start,count:18)
    }
    private func course(_ week:Int) -> Course {
        Course(name:"Week \(week)",teacher:"",room:"",day:1,start:1,end:2,ranges:[[week,week]])
    }
    func testWeeklyIsolation() {
        let all = [course(1),course(2)]
        XCTAssertEqual(day(0).courses(all),[course(1)])
        XCTAssertEqual(day(6,1439).weekday,7)
        XCTAssertEqual(day(7).courses(all),[course(2)])
        XCTAssertNil(day(-1).week)
        XCTAssertNil(day(126).week)
        XCTAssertEqual(day(125).week,18)
    }
    func testHalfOpenPeriod() {
        let lesson = course(1)
        let a = SchoolPeriods.minutes(SchoolPeriods.winter[0].start)
        let b = SchoolPeriods.minutes(SchoolPeriods.winter[1].end)
        XCTAssertFalse(day(0,a-1).live(lesson))
        XCTAssertTrue(day(0,a).live(lesson))
        XCTAssertFalse(day(0,b).live(lesson))
        XCTAssertFalse(day(7,a).live(lesson))
    }
}
