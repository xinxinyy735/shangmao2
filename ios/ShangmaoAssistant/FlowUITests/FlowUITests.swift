import XCTest

final class FlowUITests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    func testCampusLinks() {
        let app = XCUIApplication()
        app.launchArguments = ["-onboarding2171","YES","-remind.on","NO","-previewTab","4","-AppleLanguages","(zh-Hans)","-AppleLocale","zh_CN"]
        app.launch()
        tap("campus.leave", app)
        XCTAssertTrue(app.textFields.firstMatch.waitForExistence(timeout:12))
        tap("campus.close", app)
        tap("campus.hub", app)
        XCTAssertTrue(app.secureTextFields.firstMatch.waitForExistence(timeout:12))
        tap("campus.close", app)
    }

    func testCampusConsoleStaysInApp() {
        let app = XCUIApplication()
        let dummy = Data(repeating:0,count:32).base64EncodedString()
        app.launchArguments = ["-onboarding2171","YES","-remind.on","NO","-previewTab","4","-AppleLanguages","(zh-Hans)","-AppleLocale","zh_CN","-campus.connection","https://127.0.0.1:9#"+dummy]
        app.launch()
        tap("campus.hub", app)
        for entry in ["campus.feedback","campus.admin"] {
            tap(entry, app)
            let back = app.buttons["campus.console.back"]
            XCTAssertTrue(back.waitForExistence(timeout:25))
            XCTAssertEqual(app.state,.runningForeground)
            back.tap()
            let hub = app.buttons[entry]
            XCTAssertTrue(hub.waitForExistence(timeout:12))
        }
    }

    private func launch(_ scenario:String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchEnvironment["TGU_TEST_SCENARIO"] = scenario
        app.launchArguments = ["-onboarding2171","YES","-remind.on","NO","-previewTab",
            scenario.hasPrefix("wash") ? "3" : "2","-AppleLanguages","(zh-Hans)","-AppleLocale","zh_CN"]
        app.launch()
        return app
    }

    private func tap(_ id:String, _ app:XCUIApplication) {
        let button = app.buttons[id].firstMatch
        XCTAssertTrue(button.waitForExistence(timeout:35), "找不到按钮 " + id)
        button.tap()
    }
    private func expectPage(_ label:String, _ app:XCUIApplication) {
        XCTAssertTrue(app.webViews.staticTexts[label].firstMatch.waitForExistence(timeout:30),label)
        XCTAssertFalse(app.staticTexts["错误的默认章节"].exists)
    }

    func testCourseSelectionAndLesson() {
        let app = launch("study")
        tap("cx.module.刷课",app)
        tap("cx.course",app)
        tap("cx.apply",app)
        XCTAssertTrue(app.buttons["cx.chapter.2"].waitForExistence(timeout:30))
        XCTAssertFalse(app.buttons["cx.chapter.2"].isEnabled)
        tap("cx.chapter.0",app)
        expectPage("演示章节详情",app)
    }
    func testStartSelectedCourseFromPicker() {
        let app = launch("study")
        tap("cx.module.刷课",app)
        tap("cx.course",app)
        tap("cx.start",app)
        expectPage("演示待学章节",app)
        tap("cx.back",app)
        XCTAssertTrue(app.buttons["cx.startFromList"].waitForExistence(timeout:30))
        XCTAssertFalse(app.webViews.staticTexts["演示待学章节"].exists)
    }
    func testStartFromFilteredChapterList() {
        let app = launch("study")
        tap("cx.module.刷课",app)
        tap("cx.course",app)
        tap("cx.toggleAll",app)
        XCTAssertFalse(app.buttons["cx.start"].firstMatch.isEnabled)
        tap("cx.filter.0",app)
        tap("cx.apply",app)
        tap("cx.startFromList",app)
        expectPage("演示章节详情",app)
    }
    func testRecognizeAndReviewChoices() {
        let app = launch("solve")
        for name in ["作业","考试"] {
            tap("cx.module." + name,app)
            tap("cx.course",app)
            let entry = app.webViews.links["打开试题"].firstMatch
            XCTAssertTrue(entry.waitForExistence(timeout:25))
            entry.tap()
            expectPage("尚未选择",app)
            tap("cx.solve",app)
            let fill = app.buttons["cx.fill"].firstMatch
            XCTAssertTrue(fill.waitForExistence(timeout:30))
            if !fill.isHittable { app.swipeUp() }
            fill.tap()
            tap("确认填入",app)
            expectPage("首题已选二",app)
            XCTAssertTrue(app.staticTexts["已填入 2 道选择题，请逐题核对。未交卷。"].waitForExistence(timeout:15))
            tap("cx.close",app)
        }
    }
    func testWorkExamSignAndNotifications() {
        let app = launch("study")
        for (name,page) in [("作业","演示作业列表"),("考试","演示考试列表"),("签到","演示签到验证"),("通知","演示通知中心")] {
            tap("cx.module." + name,app)
            if name != "通知" { tap("cx.course",app) }
            if name == "签到" { tap("cx.activity",app) }
            expectPage(page,app)
            if name == "签到" { XCTAssertTrue(app.buttons["cx.openOfficialSign"].exists) }
            tap("cx.close",app)
        }
    }

    func testLegacyMenuAndRetryEmptySign() {
        let app = launch("legacy")
        for (name,page) in [("作业","旧版作业列表"), ("考试","演示考试列表"), ("签到","演示签到验证")] {
            tap("cx.module." + name,app)
            tap("cx.course",app)
            if name == "签到" {
                tap("cx.activity",app)
                tap("cx.retryPage",app)
            }
            expectPage(page,app)
            if name == "签到" {
                tap("cx.back",app)
                XCTAssertTrue(app.buttons["cx.activity"].waitForExistence(timeout:20))
            }
            tap("cx.close",app)
        }
    }

    func testLoginResponseCanRetryWithoutShowingRawData() {
        let app = launch("retryList")
        tap("cx.module.作业",app)
        XCTAssertTrue(app.staticTexts["未取得课程，请登录学习通，完成验证后点「课程列表」。"].waitForExistence(timeout:15))
        XCTAssertFalse(app.webViews.firstMatch.exists)
        XCTAssertFalse(app.buttons["cx.course"].exists)
        tap("cx.refreshCourses",app)
        tap("cx.course",app)
        expectPage("演示作业列表",app)
    }

    func testMissingWorkStaysOutOfChapters() {
        let app = launch("wrongClass")
        tap("cx.module.作业",app)
        tap("cx.course",app)
        XCTAssertTrue(app.buttons["cx.retryPage"].waitForExistence(timeout:35))
        XCTAssertFalse(app.staticTexts["错误的默认章节"].exists)
        XCTAssertFalse(app.buttons["cx.solve"].exists)
        tap("cx.retryPage",app)
        XCTAssertTrue(app.buttons["cx.retryPage"].waitForExistence(timeout:45),app.debugDescription)
        XCTAssertFalse(app.staticTexts["错误的默认章节"].exists)
        tap("cx.back",app)
        XCTAssertTrue(app.buttons["cx.course"].waitForExistence(timeout:20))
    }

    func testWorkChecksLaterNavigation() {
        let app = launch("followWork")
        tap("cx.module.作业",app)
        tap("cx.course",app)
        expectPage("演示作业列表",app)
        let detail = app.webViews.links["本班作业详情"].firstMatch
        XCTAssertTrue(detail.waitForExistence(timeout:15))
        detail.tap()
        expectPage("演示作业详情",app)
        tap("cx.back",app)
        expectPage("演示作业列表",app)
        let wrong = app.webViews.links["其他班级作业"].firstMatch
        XCTAssertTrue(wrong.waitForExistence(timeout:15))
        wrong.tap()
        XCTAssertTrue(app.buttons["cx.retryPage"].waitForExistence(timeout:25))
        XCTAssertTrue(app.staticTexts["此页无法确认为本班作业，请重试或返回课程列表。"].exists)
        XCTAssertFalse(app.webViews.links["本班作业详情"].exists)
        XCTAssertFalse(app.buttons["cx.solve"].exists)
        tap("cx.retryPage",app)
        expectPage("演示作业列表",app)
    }

    private func expectWash(_ scenario:String,_ expectedStatus:String) {
        let app = launch(scenario)
        let timer = app.staticTexts["wash.timer"].firstMatch
        XCTAssertTrue(timer.waitForExistence(timeout:45))
        XCTAssertEqual(app.staticTexts["wash.status"].firstMatch.label,expectedStatus)
        // Each accessibility read takes a fresh snapshot. The clock can tick
        // from 20:00 to 19:59 between the two sides of a comparison.
        let displayed = timer.label
        XCTAssertNotNil(displayed.range(of: #"^(20:00|19:[0-5][0-9])$"#, options:.regularExpression), displayed)
        XCTAssertFalse(app.staticTexts["洗衣完成"].exists)
    }
    func testConfirmMachineIdleTwice() {
        let app = launch("washFinished")
        let complete = app.staticTexts["洗衣完成"].firstMatch
        XCTAssertTrue(app.staticTexts["等待同步"].firstMatch.waitForExistence(timeout:35))
        XCTAssertFalse(complete.waitForExistence(timeout:2))
        XCTAssertTrue(complete.waitForExistence(timeout:45))
        XCTAssertEqual(app.staticTexts["wash.status"].firstMatch.label,"订单已完成")
    }
    func testDelayedPaymentRestore() { expectWash("washDelayed","洗衣中") }
    func testOrderDeviceConflict() { expectWash("washConflict","正在核对订单") }
}
