import XCTest
@testable import ShangmaoCore

final class RepairApplicationTests: XCTestCase {
    func testLeaves() {
        let rows:[[String:Any]] = [["id":"a","name":"信息化类维修","isParent":1],
                                   ["id":"b","pId":"a","name":"网络","isParent":0]]
        XCTAssertEqual(RepairOption.leaves(rows).map(\.title),["信息化类维修 / 网络"])
        XCTAssertEqual(RepairOption.leaves([["QYDM":"1","QYMC":"宿舍","SFSY":"0"]],areas:true).count,0)
    }
    func testRules() {
        func validation(_ kind:String, _ count:Int) -> String? {
            RepairApplication.validation(phone:"13800000000",type:kind,area:"A",place:"",detail:"网络断开",note:"",photos:count)
        }
        XCTAssertNil(validation("信息化类维修",3))
        XCTAssertNotNil(validation("信息化类维修",0))
        XCTAssertNotNil(validation("电工",1))
        XCTAssertNotNil(validation("信息化类维修",4))
    }
    func testAttachment() {
        XCTAssertNil(RepairApplication.attachment(["code":"1","data":"error"]))
        XCTAssertNil(RepairApplication.attachment(["code":"0"]))
        XCTAssertEqual(RepairApplication.attachment(["code":0,"data":["fileId":"test_01"]]),"test_01")
        let body = RepairApplication.multipart([Data([0,255,10]),Data([1,2])],boundary:"boundary",reference:"sample")
        XCTAssertNotNil(body.range(of:Data([0,255,10])))
        XCTAssertTrue(body.suffix(14) == Data("--boundary--\r\n".utf8))
    }
}
