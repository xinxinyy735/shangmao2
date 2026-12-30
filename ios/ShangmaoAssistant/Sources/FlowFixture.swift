#if TGU_UI_TESTS && targetEnvironment(simulator)
import Foundation
import ShangmaoCore

/// Exercises the native list transport without making any requests to real accounts.
final class CxFixtureProtocol: URLProtocol {
    override class func canInit(with request:URLRequest) -> Bool { true }
    override class func canonicalRequest(for request:URLRequest) -> URLRequest { request }
    override func startLoading() {
        guard let url = request.url, request.httpMethod == "GET", let data = FlowFixture.listData(for:url),
              let response = HTTPURLResponse(url:url,statusCode:200,httpVersion:nil,
                                             headerFields:["Content-Type":"application/json"]) else {
            client?.urlProtocol(self,didFailWithError:URLError(.unsupportedURL))
            return
        }
        client?.urlProtocol(self,didReceive:response,cacheStoragePolicy:.notAllowed)
        client?.urlProtocol(self,didLoad:data)
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

/// Only compiled into the separate simulator UI test application.
enum FlowFixture {
    static let scenario = ProcessInfo.processInfo.environment["TGU_TEST_SCENARIO"] ?? ""
    private static var emptySign = true
    static var isWash:Bool { scenario.hasPrefix("wash") }

    static func solve(_ question:String) -> String {
        guard question.contains("【第1题】1 + 1"), question.contains("【第2题】选择偶数"),
              question.contains("C. 四"), !question.contains("模拟") else { return "识题内容有误" }
        return "【第1题】A\n【第2题】AC"
    }
    private static var firstRead = true
    static func listData(for url: URL) -> Data? {
        let page:String
        switch url.lastPathComponent {
        case "backclazzdata" where scenario == "retryList" && firstRead:
            firstRead = false
            page = "<html>登录页面</html>"
        case "backclazzdata" where scenario == "legacy":
            page = #"{"result":1,"channelList":[{"content":{"classId":10,"cpi":"71","course":{"data":[{"name":"兼容性课程","id":42}]}}}]}"#
        case "backclazzdata":
            page = #"{"result":1,"channelList":[{"content":{"id":10,"course":{"data":[{"name":"演示数据库课程","id":42,"teacherfactor":"测试教师","courseSquareUrl":"https://tsjy.chaoxing.com/plaza/app?courseId=42&classId=10&personId=71&userId=22"}]}}}]}"#
        case "activelist" where scenario == "legacy":
            page = #"{"result":true,"activeList":[{"status":1,"activeType":2,"activePrimaryId":"600","nameOne":"课堂签到"}]}"#
        case "activelist":
            page = #"{"result":1,"data":{"activeList":[{"status":1,"activeType":2,"id":555,"nameOne":"测试签到"}]}}"#
        default: return nil
        }
        return Data(page.utf8)
    }

    static func html(for url: URL) -> String {
        let page:String
        switch url.lastPathComponent {
        case "stu" where scenario == "wrongClass", "studentcourse" where scenario == "wrongClass":
            page = """
            <div id="cur99"><a class="clicktitle">错误的默认章节</a></div>
            <a href="https://mooc1.chaoxing.com/mooc2/work/list?courseId=42&amp;classId=99">作业</a>
            """
        case "studentcourse":
            page = """
            <p>已完成任务点 1/3</p>
            <div id="cur11"><a class="clicktitle" onclick="document.body.innerHTML='<p>演示章节详情</p>'">视频示范</a><span class="bntHoverTips">已完成</span></div>
            <div id="cur12"><a class="clicktitle" onclick="document.body.innerHTML='<p>演示待学章节</p>'">章节测验</a><span class="bntHoverTips">进行中</span></div>
            <div id="cur13"><a class="clicktitle">课件</a><span class="bntHoverTips">未解锁</span></div>
            """
        case "stu" where scenario == "legacy":
            page = """
            <h4 id="cur99"><a class="clicktitle">错误的默认章节</a></h4>
            <nav><a href="https://mooc1.chaoxing.com/mooc-ans/work/getAllWork?classId=10&amp;courseId=42&amp;enc=fixture">我的作业</a></nav>
            <iframe src="about:blank" data-url="https://mooc1.chaoxing.com/exam-ans/mooc2/exam/exam-list?classId=10&amp;courseId=42"></iframe>
            """
        case "stu":
            page = """
            <div id="cur99"><a class="clicktitle">错误的默认章节</a></div>
            <button class="zy" onclick="later('/mooc2/work/list?courseId=42&amp;classId=10&amp;enc=fixture')">作业</button>
            <button class="ks" onclick="later('/exam-ans/mooc2/exam/exam-list?courseid=42&amp;clazzid=10')">考试</button>
            <a id="target"></a>
            <script>
              function later(path){
                setTimeout(function(){document.querySelector('#target').setAttribute('data-url','https://mooc1.chaoxing.com'+path)},250);
              }
            </script>
            """
        case "list" where scenario == "solve":
            page = #"<a href="https://mooc1.chaoxing.com/mooc2/work/view?workId=1">打开试题</a>"#
        case "exam-list" where scenario == "solve":
            page = #"<a href="https://mooc1.chaoxing.com/exam-ans/mooc2/exam/preview?examId=1">打开试题</a>"#
        case "view" where scenario == "solve", "preview" where scenario == "solve":
            page = """
            <div>模拟账号（不得传给模型）</div>
            <section class="questionBox">
            <div class="TiMu"><p>1 + 1 等于几？</p>
            <label><input type="radio" name="one" onchange="document.getElementById('result').textContent='首题已选二'">A. 二</label>
            <label><input type="radio" name="one">B. 三</label>
            <div class="analysis">模拟解析</div></div>
            <div class="questionBox"><div class="noSplitBx"><p>选择偶数</p>
            <label><input type="checkbox" name="two">A. 零</label>
            <label><input type="checkbox" name="two">B. 一</label>
            <label><input type="checkbox" name="two">C. 四</label></div></div>
            </section>
            <p id="result">尚未选择</p>
            """
        case "list" where scenario == "followWork":
            page = """
            <p>演示作业列表</p>
            <a href="https://mooc1.chaoxing.com/mooc2/work/view?workId=1">本班作业详情</a>
            <a href="https://mooc1.chaoxing.com/mooc2/work/list?courseId=42&amp;classId=99">其他班级作业</a>
            """
        case "view" where scenario == "followWork": page = "<p>演示作业详情</p>"
        case "getAllWork": page = "<p>旧版作业列表</p>"
        case "preSign" where scenario == "legacy" && emptySign:
            emptySign = false
            page = "<div id='app'></div>"
        case "list": page = "<p>演示作业列表</p>"
        case "exam-list": page = "<p>演示考试列表</p>"
        case "preSign": page = "<p>演示签到验证</p>"
        case "myNotice": page = "<p>演示通知中心</p>"
        default: page = "<p>未知测试路由</p>"
        }
        return "<!doctype html><meta name='viewport' content='width=device-width'><body>" + page + "</body>"
    }

    static func prepareOrder() {
        guard isWash else { return }
        let plan = WashPlan(["name":"标准洗","skuId":"demo","price":"2.00"])!
        var order = WashOrder(number:"demo-trade",machine:"演示洗衣机",plan:plan,code:"DEMO",goods:"82")
        order.orderID = "demo-order"
        order.method = 13
        UserDefaults.standard.set(try! JSONEncoder().encode(order),forKey:"wash.pending")
    }

    private static var reads = 0
    private static var synced = false
    private static let lock = NSLock()
    static func wash(_ path:String,_ fields:[String:String]) -> [String:Any]? {
        lock.lock()
        defer { lock.unlock() }
        guard isWash else { return nil }
        switch path {
        case "/order/pay_status":
            guard fields["orderNo"] == "demo-trade", fields["payType"] == "13" else { return nil }
            reads += 1
            return ["code":0,"data":reads > 1]
        case "/order/detail":
            guard fields["orderId"] == "demo-order" else { return nil }
            let state = ["washConflict","washFinished"].contains(scenario) ? 3 : (synced ? 2 : 0)
            let detail:[String:Any] = ["orderStatus":state,"id":"demo-order","orderNo":"demo-trade","goodsId":82,
                "completeTime":Int(Date().timeIntervalSince1970 + 1200)]
            return ["code":0,"data":detail]
        case "/order/sync":
            precondition(reads > 1 && !synced && fields["orderNo"] == "demo-trade")
            synced = true
            return ["code":0,"data":true]
        case "/goods/normal/details":
            guard fields["goodsId"] == "82" else { return nil }
            let done = scenario == "washFinished"
            let machine:[String:Any] = ["name":"演示洗衣机","remainTime":done ? 0 : 20,"deviceErrorCode":done ? "0" : "2"]
            return ["code":0,"data":machine]
        default: fatalError("Unexpected request in offline wash test")
        }
    }
}
#endif
