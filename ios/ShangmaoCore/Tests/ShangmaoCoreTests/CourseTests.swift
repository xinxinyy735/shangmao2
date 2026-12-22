import XCTest
import ShangmaoCore

final class CourseTests: XCTestCase {
    func testRanges() throws {
        let c = try XCTUnwrap(Course.parse(json: #"{"courses":[{"name":"英语","day":1,"start":1,"end":2,"ranges":[[1,3],[5,6]]}]}"#).first)
        XCTAssertTrue(c.active(in:1))
        XCTAssertFalse(c.active(in:4))
        XCTAssertTrue(c.active(in:6))
        XCTAssertEqual(SchoolPeriods.timeRange(c),"07:50-09:20")
    }
    func testInvalidPeriods() {
        XCTAssertTrue(Course.parse(json: #"{"courses":[{"name":"A","day":8,"start":0,"end":15,"ranges":[[1,3]]}]}"#).isEmpty)
    }
    func testLegacyWeeks() {
        XCTAssertEqual(Course.parse(json: #"{"courses":[{"name":"A","day":7,"start":13,"end":13,"weeks":[2,18]}]}"#).first?.ranges,[[2,18]])
    }
}
