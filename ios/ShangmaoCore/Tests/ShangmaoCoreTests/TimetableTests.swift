import XCTest
import ShangmaoCore

final class TimetableTests:XCTestCase {
    func testEncoding() {
        XCTAssertEqual(TimetableParser.queryValue("/xskb/xskb_list.do"),"%2Fxskb%2Fxskb_list.do")
        XCTAssertEqual(TimetableParser.decode(Data([0xbf,0xce,0xb1,0xed])),"课表")
        XCTAssertEqual(TimetableParser.decode(Data("高等数学".utf8)),"高等数学")
    }
    func testDaysAndPeriods() throws {
        let html = """
        <table id = 'timetable'><tr><th>节次</th><th>星期一</th><th>周二</th><th>星期三</th><th>星期四</th><th>星期五</th><th>星期六</th><th>周日</th></tr>
        <tr><td>1-2</td><td><div class='kbcontent'>英语<br><font title="教师">陈老师</font><font title="周次">1-8（周）</font></div></td>
        <td></td><td></td><td></td><td></td><td></td>
        <td><div class="kbcontent"><font>数学</font><font title="周次">2-9(周)[03-04节]</font></div></td></tr></table>
        """
        let list = Course.parse(json:TimetableParser().coursesJSON(html:html))
        XCTAssertEqual(list.map(\.day),[1,7])
        XCTAssertEqual(list.map(\.name),["英语","数学"])
        XCTAssertEqual(list.map(\.start),[1,3])
        XCTAssertEqual(list.map(\.end),[2,4])
        XCTAssertEqual(list.first?.teacher,"陈老师")
        XCTAssertTrue(list.last?.active(in:9) == true)
    }
    func testNoTimetable() {
        for html in ["","<html>请登录</html>","<table id='timetable'></table>"] {
            XCTAssertTrue(Course.parse(json:TimetableParser().coursesJSON(html:html)).isEmpty)
        }
    }
}
