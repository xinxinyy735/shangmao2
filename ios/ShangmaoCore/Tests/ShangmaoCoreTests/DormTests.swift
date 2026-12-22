import XCTest
import ShangmaoCore

final class DormTests:XCTestCase {
    func testRecordsSurviveReopenAndEmptyResponse() throws {
        let suite = "DormTests."+UUID().uuidString
        let store = UserDefaults(suiteName:suite)!
        defer { store.removePersistentDomain(forName:suite) }
        let rows:[[String:Any]] = (1...30).map { i in
            ["JCRQ": String(format:"2026-11-%02d",i),"SSLMC":"A","FJH":102,"FS":i == 30 ? "99.5" : "100"]
        }
        let records = try DormHistory.parse(["datas":["sswsxs_sswsxsbg":["rows":rows]]])
        XCTAssertEqual(records.count,30)
        XCTAssertEqual(records.first?.score,99.5)
        XCTAssertEqual(records.first?.room,"A-102")
        try DormHistory.save(records,user:"A",defaults:store)
        try DormHistory.save([],user:"A",defaults:store)
        XCTAssertEqual(DormHistory.load("A",defaults:UserDefaults(suiteName:suite)!),records)
        XCTAssertTrue(DormHistory.load("B",defaults:store).isEmpty)
    }
    func testBadResponseDoesNotBecomeZeroScore() {
        XCTAssertThrowsError(try DormHistory.parse([:]))
        XCTAssertThrowsError(try DormHistory.parse(["datas":["sswsxs_sswsxsbg":["rows":[["FS":"--"]]]]]))
    }
}
