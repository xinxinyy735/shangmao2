import XCTest
@testable import ShangmaoCore

final class RepairRecordTests: XCTestCase {
    private func parse(_ rows: [[String:Any]]) -> [RepairRecord]? {
        RepairRecord.list(from:["datas":["bxjlcxbg":["rows":rows]]])
    }
    func testStatusAndLocation() throws {
        let row = try XCTUnwrap(parse([["BXZT_DISPLAY":"处理中","BXZT":2,"GZDD":"宿舍",
                                       "BXSJ":"周一","BXNR":"灯不亮"]])?.first)
        XCTAssertEqual(row.status, "处理中")
        XCTAssertEqual(row.location, "宿舍")
        XCTAssertEqual(row.date, "周一")
        XCTAssertEqual(row.detail, "灯不亮")
    }
    func testAlternativeFields() throws {
        let row = try XCTUnwrap(parse([["BXZT_DISPLAY":NSNull(),"BXZT":1,
                                       "SQSJ":"周二","BXMC":"门锁","BZ":"锁芯故障"]])?.first)
        XCTAssertEqual(row.status, "1")
        XCTAssertEqual(row.date, "周二")
        XCTAssertEqual(row.category, "门锁")
        XCTAssertEqual(row.detail, "锁芯故障")
    }
    func testEmptyAndInvalidResponses() {
        XCTAssertEqual(parse([])?.count,0)
        XCTAssertNil(RepairRecord.list(from:[:]))
        XCTAssertEqual(parse(Array(repeating:["BXZT":"已完成"], count:13))?.count,12)
    }
}
