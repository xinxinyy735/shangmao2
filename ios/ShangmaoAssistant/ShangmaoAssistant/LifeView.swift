import SwiftUI
import UIKit
import CoreImage

struct LifeView: View {
    @State private var webTitle = ""
    @State private var webURL = ""
    @State private var showWeb = false
    @State private var dormText = ""
    @State private var showDormAlert = false
    @State private var dormSub = "接口获取 · 最近检查记录"
    @State private var repairText = ""
    @State private var showRepairAlert = false
    @State private var cardText = ""
    @State private var showCardAlert = false
    @State private var qrImage: UIImage?
    @State private var qrCode = ""
    @State private var showQr = false
    @State private var pgCode = ""
    @State private var pgText = ""
    @State private var showPg = false
    @State private var showScanner = false
    @State private var pgFavs: [String] = []
    @State private var pgSkus: [[String: Any]] = []
    @State private var pgGoodsId = ""
    @State private var pgOrgId = ""
    @State private var pgOrderNo = ""
    @State private var showPgLogin = false
    @State private var showPayChoice = false
    @State private var showPgAlert = false
    @State private var pgAlertText = ""
    @State private var pgPhone = ""
    @State private var pgVerify = ""
    @State private var showShower = false
    @State private var showerToken = ""
    @State private var showerText = ""
    @State private var showAuthQr = false
    @State private var showTokenHelp = false

    private let portal = "https://portal.casb.jsbc.edu.cn:5443/"

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                TguPageHeader(title: "生活", sub: "宿舍 · 洗衣 · 校园 · 快递")
                    .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        TguRow(icon: "🎧", title: "四级倒计时", sub: "2026 年 12 月 · 还剩 \(daysToCet()) 天")
                        TguRow(icon: "💳", title: "一卡通", sub: "余额与消费记录（接口）")
                            .onTapGesture { fetchOnecard() }
                        TguRow(icon: "🧹", title: "宿舍卫生", sub: dormSub)
                            .onTapGesture { fetchDorm() }
                        TguRow(icon: "🛠️", title: "我的报修", sub: "接口获取 · 报修记录")
                            .onTapGesture { fetchRepair() }
                        TguRow(icon: "🧺", title: "洗衣（胖乖）", sub: "输机器码查设备状态")
                            .onTapGesture { showPg = true }
                        TguRow(icon: "🚿", title: "宿舍淋浴", sub: "浴室预约 · 用水码 · 今日记录（nct 接口）")
                            .onTapGesture {
                                showerToken = NctApi.token
                                showShower = true
                            }
                    }
                }
                .padding(.horizontal, 16)

                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("快递").font(.system(size: 13, weight: .bold)).foregroundColor(.tguSub)
                            .padding(.top, 10).padding(.bottom, 4)
                        HStack(spacing: 8) {
                            shipButton("菜鸟") { openApp("cainiao://", fallback: "https://m.cainiao.com") }
                            shipButton("淘宝") { openApp("taobao://", fallback: "https://m.taobao.com") }
                            shipButton("拼多多") { openApp("pinduoduo://", fallback: "https://mobile.yangkeduo.com") }
                        }
                        .padding(.bottom, 10)
                    }
                }
                .padding(.horizontal, 16)
            }
            .padding(.bottom, 20)
        }
        .background(Color.tguBg)
        .onAppear {
            pgFavs = UserDefaults.standard.stringArray(forKey: "pg.favs") ?? []
            dormSub = UserDefaults.standard.string(forKey: "dorm.latest") ?? "接口获取 · 最近检查记录"
        }
        .alert("我的报修", isPresented: $showRepairAlert) {
            Button("好", role: .cancel) { }
        } message: { Text(repairText) }
        .confirmationDialog("选择支付方式", isPresented: $showPayChoice, titleVisibility: .visible) {
            Button("钱包余额支付") { pgPay(2) }
            Button("支付宝") { pgPay(13) }
            Button("微信支付") { pgPay(32) }
            Button("取消", role: .cancel) { }
        }
        .alert("洗衣（胖乖）", isPresented: $showPgAlert) {
            Button("好", role: .cancel) { }
        } message: { Text(pgAlertText) }
        .sheet(isPresented: $showWeb) {
            WebSheet(title: webTitle, urlString: webURL)
        }
        .alert("宿舍卫生", isPresented: $showDormAlert) {
            Button("好", role: .cancel) { }
        } message: { Text(dormText) }
        .alert("一卡通", isPresented: $showCardAlert) {
            Button("出示付款码") { fetchBarcode() }
            Button("关闭", role: .cancel) { }
        } message: { Text(cardText) }
        .sheet(isPresented: $showQr) {
            VStack(spacing: 14) {
                Text("一卡通付款码").font(.system(size: 18, weight: .bold))
                if let img = qrImage {
                    Image(uiImage: img).interpolation(.none).resizable().scaledToFit()
                        .frame(width: 280, height: 280)
                }
                if let bar = LifeView.barcodeImage(from: qrCode) {
                    Image(uiImage: bar).interpolation(.none).resizable().scaledToFit()
                        .frame(width: 280, height: 72)
                }
                Text(qrCode).font(.system(size: 13)).foregroundColor(.tguSub)
                Button("刷新付款码") { fetchBarcode() }
                    .padding(.top, 6)
                Button("关闭") { showQr = false }
            }
            .padding(24)
        }
        .sheet(isPresented: $showPg) {
            VStack(alignment: .leading, spacing: 12) {
                Text("洗衣（胖乖）").font(.system(size: 18, weight: .bold))
                if !pgFavs.isEmpty {
                    Text("常用机器").font(.system(size: 12, weight: .bold)).foregroundColor(.tguSub)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(pgFavs, id: \.self) { f in
                                Button(f.components(separatedBy: "|").first ?? f) {
                                    pgCode = f.components(separatedBy: "|").last ?? f
                                    queryPg(pgCode)
                                }
                                .font(.system(size: 12))
                                .foregroundColor(.tguBlue)
                            }
                        }
                    }
                }
                HStack(spacing: 8) {
                    TextField("机器码 / 扫码链接（NQT=…）", text: $pgCode)
                        .textFieldStyle(.roundedBorder)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    Button("扫码") { showScanner = true }
                        .font(.system(size: 13))
                        .foregroundColor(.tguBlue)
                }
                HStack(spacing: 14) {
                    Button("查这台机器") { queryPg(pgCode) }
                    Button("刷新状态") { queryPg(pgCode) }
                }
                .font(.system(size: 13))
                .foregroundColor(.tguBlue)
                ScrollView {
                    Text(pgText).font(.system(size: 13)).foregroundColor(.tguInk)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                if !pgSkus.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(Array(pgSkus.enumerated()), id: \.offset) { _, sk in
                            HStack {
                                Text("\(sk["name"] as? String ?? "套餐")  ¥\(sk["discountPrice"] as? String ?? sk["price"] as? String ?? "")")
                                    .font(.system(size: 13))
                                Spacer()
                                Button("下单") { pgOrder(sk) }
                                    .font(.system(size: 13)).foregroundColor(.tguBlue)
                            }
                        }
                    }
                }
                HStack(spacing: 12) {
                    Button("登录胖乖") { showPgLogin = true }
                        .font(.system(size: 13)).foregroundColor(.tguBlue)
                    Text(PgWash.loggedIn ? "已登录，可下单支付" : "当前 guest（仅查询）")
                        .font(.system(size: 12)).foregroundColor(.tguSub)
                }
                Button("关闭") { showPg = false }
            }
            .padding(24)
            .sheet(isPresented: $showPgLogin) { pgLoginSheet }
            .sheet(isPresented: $showScanner) {
                QRScannerView { code in
                    showScanner = false
                    pgCode = code
                    queryPg(code)
                }
            }
        }
        .sheet(isPresented: $showShower) {
            VStack(alignment: .leading, spacing: 12) {
                Text("宿舍淋浴（nct）").font(.system(size: 18, weight: .bold))
                TextField("nct JWT Token（企业微信授权后拿到，可留空）", text: $showerToken)
                    .textFieldStyle(.roundedBorder)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                HStack(spacing: 10) {
                    Button("浴室列表") { runShower("浴室列表") { NctApi.bathRooms() } }
                    Button("用水码") { runShower("用水码") { NctApi.applyWaterCode() } }
                    Button("今日记录") { runShower("今日记录") { NctApi.todayRecord() } }
                    Button("我的预约") { runShower("我的预约") { NctApi.bathRecords() } }
                }
                .font(.system(size: 13))
                .foregroundColor(.tguBlue)
                HStack(spacing: 10) {
                    Button("企业微信授权码") { showAuthQr = true }
                    Button("刷新 Token") { runShower("刷新 Token") { NctApi.refreshToken() } }
                    Button("怎么拿 Token") { showTokenHelp = true }
                    Button("粘贴剪贴板") { pasteTokenFromClipboard() }
                }
                .font(.system(size: 13))
                .foregroundColor(.tguBlue)
                ScrollView {
                    Text(showerText).font(.system(size: 12)).foregroundColor(.tguInk)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                Button("关闭") { showShower = false }
            }
            .padding(24)
        }
        .alert("怎么拿 Token", isPresented: $showTokenHelp) {
            Button("知道了", role: .cancel) { }
        } message: {
            Text("1. 企业微信/微信扫码进入「校园生活服务」页面（已授权登录）\n2. 用抓包工具（Reqable/Stream/Thor）或电脑 mitmproxy 抓任意 /api/v1/app/ 请求\n3. 复制请求头 Authorization 里 Bearer 后面那串（eyJ 开头）或 Set-Cookie 的 jwt 值\n4. 粘到 Token 输入框点「刷新 Token」，之后自动续期\n\n安卓免工具：企业微信打开 http://debugx5.qq.com 勾「WebView 调试」，电脑 Chrome 开 chrome://inspect/#devices，inspect 到 nct 页面 Console 输入 document.cookie")
        }
        .sheet(isPresented: $showAuthQr) {
            VStack(spacing: 12) {
                Text("企业微信授权").font(.system(size: 18, weight: .bold))
                if let img = LifeView.qrImage(from: "https://nct.jsbc.edu.cn/user/?hostFlag=weCom&isWanxiaoBind=0&redirectFlag=User&state=login#/") {
                    Image(uiImage: img).interpolation(.none).resizable().scaledToFit()
                        .frame(width: 250, height: 250)
                }
                Text("用企业微信/微信扫码完成授权，之后从抓包或 cookie 里复制 jwt 值填入 Token 输入框；点「刷新 Token」可续期")
                    .font(.system(size: 12)).foregroundColor(.tguSub).multilineTextAlignment(.center)
                Button("关闭") { showAuthQr = false }
            }
            .padding(24)
        }
    }

    private func pasteTokenFromClipboard() {
        let raw = UIPasteboard.general.string ?? ""
        let tok = NctApi.normalizeToken(raw)
        if tok.isEmpty {
            showerText = "剪贴板里没有 JWT（eyJ 开头）"
            return
        }
        showerToken = tok
        NctApi.token = tok
        showerText = "已从剪贴板写入 Token（长度 \(tok.count)）"
    }

    private func runShower(_ label: String, _ work: @escaping () -> [String: Any]) {
        NctApi.token = showerToken.trimmingCharacters(in: .whitespacesAndNewlines)
        showerText = "\(label) 查询中…"
        DispatchQueue.global().async {
            let r = work()
            let t = LifeView.nctText(r)
            DispatchQueue.main.async { showerText = label + "\n" + t }
        }
    }

    private static func nctText(_ r: [String: Any]) -> String {
        let code = r["code"] as? Int ?? -1
        let msg = r["msg"] as? String ?? ""
        if code == 401 { return "未登录（JWT 为空）：" + msg }
        if code != 200 { return "失败(\(code))：" + msg }
        guard let data = r["data"], !(data is NSNull) else { return "OK" }
        if JSONSerialization.isValidJSONObject(data),
           let d = try? JSONSerialization.data(withJSONObject: data, options: [.prettyPrinted, .sortedKeys]),
           let s = String(data: d, encoding: .utf8) {
            return s.count > 1500 ? String(s.prefix(1500)) + "…" : s
        }
        return "\(data)"
    }

    private static func barcodeImage(from code: String) -> UIImage? {
        guard let f = CIFilter(name: "CICode128BarcodeGenerator") else { return nil }
        f.setValue(code.data(using: .utf8), forKey: "inputMessage")
        f.setValue(6.0, forKey: "inputQuietSpace")
        guard let out = f.outputImage else { return nil }
        let img = out.transformed(by: CGAffineTransform(scaleX: 6, y: 6))
        if let cg = CIContext().createCGImage(img, from: img.extent) { return UIImage(cgImage: cg) }
        return nil
    }

    private var pgLoginSheet: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("登录胖乖").font(.system(size: 18, weight: .bold))
            TextField("手机号", text: $pgPhone)
                .keyboardType(.phonePad).textFieldStyle(.roundedBorder)
            TextField("短信验证码", text: $pgVerify)
                .keyboardType(.numberPad).textFieldStyle(.roundedBorder)
            HStack(spacing: 14) {
                Button("发验证码") {
                    let ph = pgPhone
                    DispatchQueue.global().async {
                        let r = PgWash.sendCode(ph)
                        DispatchQueue.main.async {
                            pgAlertText = r["msg"] as? String ?? ""
                            showPgAlert = true
                        }
                    }
                }
                Button("登录") {
                    let ph = pgPhone, cd = pgVerify
                    DispatchQueue.global().async {
                        let r = PgWash.login(ph, cd)
                        DispatchQueue.main.async {
                            pgAlertText = r["msg"] as? String ?? ""
                            showPgAlert = true
                            if r["ok"] as? Bool ?? false { showPgLogin = false }
                        }
                    }
                }
            }
            .font(.system(size: 14)).foregroundColor(.tguBlue)
            Button("关闭") { showPgLogin = false }
                .padding(.top, 6)
        }
        .padding(24)
    }

    private func pgOrder(_ sku: [String: Any]) {
        if !PgWash.loggedIn { showPgLogin = true; return }
        let skuId = sku["skuId"] as? String ?? ""
        let gid = pgGoodsId, oid = pgOrgId
        pgText = "下单中…"
        DispatchQueue.global().async {
            let tr = PgWash.createTrade(goodsId: gid, skuId: skuId, orgId: oid)
            DispatchQueue.main.async {
                if tr["ok"] as? Bool ?? false {
                    pgOrderNo = tr["orderNo"] as? String ?? ""
                    showPayChoice = true
                } else {
                    pgAlertText = tr["msg"] as? String ?? "下单失败"
                    showPgAlert = true
                }
            }
        }
    }

    private func pgPay(_ payType: Int) {
        let orderNo = pgOrderNo
        pgText = "支付中…"
        DispatchQueue.global().async {
            let r = payType == 2 ? PgWash.walletPay(orderNo) : PgWash.prePay(orderNo, payType)
            let extra = r["prepayParam"] as? String ?? ""
            let msg = (r["msg"] as? String ?? "") + (extra.isEmpty ? "" : "\n" + extra)
            DispatchQueue.main.async {
                pgAlertText = msg
                showPgAlert = true
            }
        }
    }

    private func queryPg(_ raw: String) {
        let c = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if c.isEmpty { pgText = "先填机器码或扫码"; return }
        pgText = "查询中…"
        DispatchQueue.global().async {
            let r = PgWash.query(c)
            let t = LifeView.formatPg(r)
            if r["ok"] as? Bool ?? false {
                let nm = r["name"] as? String ?? ""
                let skus = r["skus"] as? [[String: Any]] ?? []
                let gid = r["goodsId"] as? String ?? ""
                let oid = r["orgId"] as? String ?? ""
                DispatchQueue.main.async {
                    LifeView.savePgFav(code: c, name: nm)
                    pgFavs = UserDefaults.standard.stringArray(forKey: "pg.favs") ?? []
                    pgSkus = skus
                    pgGoodsId = gid
                    pgOrgId = oid
                    pgText = t
                }
            } else {
                DispatchQueue.main.async { pgText = t }
            }
        }
    }

    private static func savePgFav(code: String, name: String) {
        var list = UserDefaults.standard.stringArray(forKey: "pg.favs") ?? []
        list.removeAll { ($0.components(separatedBy: "|").last ?? "") == code }
        list.append((name.isEmpty ? code : name) + "|" + code)
        if list.count > 8 { list = Array(list.suffix(8)) }
        UserDefaults.standard.set(list, forKey: "pg.favs")
    }

    private static func formatPg(_ r: [String: Any]) -> String {
        if !(r["ok"] as? Bool ?? false) { return r["msg"] as? String ?? "查询失败" }
        var lines: [String] = []
        lines.append("设备：\(r["name"] as? String ?? "")")
        let org = r["orgName"] as? String ?? ""
        if !org.isEmpty { lines.append("位置：\(org)") }
        let st = PgWash.statusText(r["status"] as? String ?? "")
        let remain = r["remain"] as? Int ?? 0
        lines.append("状态：\(st)" + (remain > 0 ? "（还剩 \(remain) 分钟）" : ""))
        let skus = r["skus"] as? [[String: Any]] ?? []
        if !skus.isEmpty {
            lines.append("")
            lines.append("可选套餐：")
            for s in skus.prefix(6) {
                let price = (s["discountPrice"] as? String) ?? (s["price"] as? String) ?? ""
                let name = s["name"] as? String ?? "套餐"
                let f = s["feature"] as? String ?? ""
                lines.append("· \(name)  ¥\(price)" + (f.isEmpty ? "" : "（\(f)）"))
            }
        }
        return lines.joined(separator: "\n")
    }

    private func shipButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).font(.system(size: 13, weight: .semibold))
                .foregroundColor(.tguBlue)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .background(Color.tguBlueSoft)
                .cornerRadius(12)
        }
        .buttonStyle(.plain)
    }

    private func fetchRepair() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        if u.isEmpty { repairText = "先在「我的」登录教务账号"; showRepairAlert = true; return }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: creds.pass(realm: .portal))
                let rows = PortalApi.shared.repairList(userId: u)
                let txt = rows.isEmpty ? "暂无报修记录" : rows.prefix(6).map { r -> String in
                    let t = r["BXRQ"] as? String ?? ""
                    let k = (r["BXLXMC"] as? String) ?? (r["BXMC"] as? String) ?? ""
                    let s = (r["BXNR"] as? String) ?? (r["BZ"] as? String) ?? ""
                    return "\(t) · \(k) · \(s)".trimmingCharacters(in: .whitespaces)
                }.joined(separator: "\n")
                DispatchQueue.main.async { repairText = txt; showRepairAlert = true }
            } catch {
                DispatchQueue.main.async {
                    repairText = "报修接口失败：\(error.localizedDescription)"
                    showRepairAlert = true
                }
            }
        }
    }

    private func daysToCet() -> Int {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        var c = DateComponents(); c.year = 2026; c.month = 12; c.day = 19
        guard let exam = cal.date(from: c) else { return 0 }
        let d = cal.dateComponents([.day], from: cal.startOfDay(for: Date()), to: cal.startOfDay(for: exam)).day ?? 0
        return max(0, d)
    }

    private func fetchDorm() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        if u.isEmpty || p.isEmpty {
            dormText = "先在「我的」登录教务账号"
            showDormAlert = true
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: p)
                let rows = PortalApi.shared.dormList()
                let top = rows.prefix(5).map { r -> String in
                    let room = "\(r["SSLMC"] as? String ?? "")-\(r["FJH"] as? String ?? "")"
                    let score = r["FS"] as? Double ?? 0
                    let date = r["JCRQ"] as? String ?? ""
                    return "\(room)  \(Int(score)) 分  \(date)"
                }.joined(separator: "\n")
                DispatchQueue.main.async {
                    dormText = rows.isEmpty ? "暂无宿舍卫生记录" : "最新 \(rows.count) 条：\n" + top
                    if let f = rows.first {
                        let room = "\(f["SSLMC"] as? String ?? "")-\(f["FJH"] as? String ?? "")"
                        let score = f["FS"] as? Double ?? 0
                        let date = f["JCRQ"] as? String ?? ""
                        dormSub = "\(date) · \(room) · \(Int(score)) 分"
                        UserDefaults.standard.set(dormSub, forKey: "dorm.latest")
                    }
                    showDormAlert = true
                }
            } catch {
                DispatchQueue.main.async {
                    dormText = "接口失败：\(error.localizedDescription)"
                    showDormAlert = true
                }
            }
        }
    }

    private func fetchBarcode() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        if u.isEmpty || p.isEmpty {
            cardText = "先在「我的」登录教务账号"
            showCardAlert = true
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: p)
                let code = PortalApi.shared.oneBarcode()
                if code.isEmpty {
                    DispatchQueue.main.async {
                        cardText = "付款码为空（一卡通接口没返回条码）"
                        showCardAlert = true
                    }
                    return
                }
                let img = LifeView.qrImage(from: code)
                DispatchQueue.main.async {
                    qrCode = code
                    qrImage = img
                    showQr = true
                }
            } catch {
                DispatchQueue.main.async {
                    cardText = "付款码失败：\(error.localizedDescription)"
                    showCardAlert = true
                }
            }
        }
    }

    private static func qrImage(from code: String) -> UIImage? {
        let data = code.data(using: .utf8)
        if let f = CIFilter(name: "CIQRCodeGenerator") {
            f.setValue(data, forKey: "inputMessage")
            f.setValue("M", forKey: "inputCorrectionLevel")
            if let out = f.outputImage {
                let scale: CGFloat = 12
                let img = out.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
                if let cg = CIContext().createCGImage(img, from: img.extent) {
                    return UIImage(cgImage: cg)
                }
            }
        }
        return nil
    }

    private func fetchOnecard() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        if u.isEmpty || p.isEmpty {
            cardText = "先在「我的」登录教务账号"
            showCardAlert = true
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: p)
                let sum = PortalApi.shared.onecardSummary(from: "2026-12-01", to: "2026-12-31")
                let recs = sum["records"] as? [[String: Any]] ?? []
                let income = sum["income"] as? Double ?? 0
                let expenses = sum["expenses"] as? Double ?? 0
                var lines: [String] = []
                lines.append("当月收入 \(String(format: "%.2f", income / 100)) 元 · 支出 \(String(format: "%.2f", expenses / 100)) 元")
                if let r0 = recs.first {
                    let bal = r0["cardBalance"] as? Double ?? 0
                    lines.append("最近余额 \(String(format: "%.2f", bal / 100)) 元")
                }
                for r in recs.prefix(6) {
                    let date = r["jndatetimeStr"] as? String ?? ""
                    let type = r["turnoverType"] as? String ?? ""
                    let amt = (r["tranamt"] as? Double ?? 0) / 100
                    let note = r["resume"] as? String ?? ""
                    lines.append("\(date) \(type) \(String(format: "%.2f", amt)) 元 | \(note)")
                }
                DispatchQueue.main.async {
                    cardText = lines.joined(separator: "\n")
                    showCardAlert = true
                }
            } catch {
                DispatchQueue.main.async {
                    cardText = "接口失败：\(error.localizedDescription)"
                    showCardAlert = true
                }
            }
        }
    }

    private func open(_ title: String, _ url: String) {
        webTitle = title
        webURL = url
        showWeb = true
    }

    private func openApp(_ scheme: String, fallback: String) {
        if let u = URL(string: scheme), UIApplication.shared.canOpenURL(u) {
            UIApplication.shared.open(u)
        } else if let u = URL(string: fallback) {
            UIApplication.shared.open(u)
        }
    }
}
