import SwiftUI
import UIKit
import CoreImage
import ShangmaoCore

struct LifeView: View {
    @State private var webTitle = ""
    @State private var webURL = ""
    @State private var showWeb = false
    @State private var dormText = ""
    @State private var showDormAlert = false
    @State private var dormRows: [DormRecord] = []
    @State private var dormBusy = false
    private var dormSub:String {
        if dormBusy { return "正在获取宿舍卫生…" }
        return dormRows.first?.summary ?? "接口获取 · 最近检查记录"
    }
    @State private var repairText = ""
    @State private var showRepairAlert = false
    @State private var cardText = ""
    @State private var showCardAlert = false
    @State private var qrImage: UIImage?
    @State private var qrCode = ""
    @State private var showQr = false
    @State private var pgCode = ""
    @State private var pgText = ""
    @EnvironmentObject var model: AppModel
    @State private var showScanner = false
    @State private var pgFavs: [String] = []
    @State private var pgSkus: [[String: Any]] = []
    @State private var pgGoodsId = ""
    @State private var pgOrgId = ""
    @State private var pgOrderNo = ""
    @State private var showPgLogin = false
    @State private var laundryReady = PgWash.loggedIn
    @State private var sending = false
    @State private var showPayChoice = false
    @State private var showPgAlert = false
    @State private var pgAlertText = ""
    @State private var pgPhone = ""
    @State private var pgVerify = ""
    private let portal = "https://portal.casb.jsbc.edu.cn:5443/"

    @State private var exam = false
    private func tile(_ icon: String,_ title: String,_ sub: String,_ action: @escaping () -> Void) -> some View {
        Button(action: action) { TguCard { TguRow(icon: icon,title: title,sub: sub) } }.buttonStyle(.plain).padding(.horizontal,18)
    }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                TguPageHeader(title: "生活", sub: "江苏商贸职业学院 · 第 \(model.week) 周")
                    .padding(.horizontal, 18)

                tile("🎧","四级倒计时","2026 年 12 月 · 还剩 \(daysToCet()) 天") { exam = true }
                tile("💳","一卡通","余额与消费记录（接口）",fetchOnecard)
                tile("🧹","宿舍卫生",dormSub) {
                    if dormRows.isEmpty { fetchDorm() }
                    else { dormText = ""; showDormAlert = true }
                }.disabled(dormBusy)
                tile("🛠️","我的报修","接口获取 · 报修记录",fetchRepair)
                VStack(alignment:.leading,spacing:6) {
                    Text("洗衣（胖乖）").font(.system(size:12,weight:.bold)).foregroundColor(.tguSub)
                    TguCard {
                        if laundryReady { laundry } else { pgLoginSheet }
                    }
                }.padding(.horizontal,18)
                tile("🚿","宿舍淋浴","浴室预约 · 用水码 · 今日记录") {
                    open("宿舍淋浴","https://nct.jsbc.edu.cn/user/?hostFlag=weCom&isWanxiaoBind=0&redirectFlag=User&state=login#/")
                }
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
                .padding(.horizontal, 18)
            }
            .padding(.bottom, 30)
        }
        .background(Color.tguBg)
        .onAppear {
            pgFavs = UserDefaults.standard.stringArray(forKey: "pg.favs") ?? []
            dormRows = DormHistory.load(Creds().user(realm:.portal))
        }
        .alert("四级考试：2026-12-19",isPresented: $exam) { Button("好") {} }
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
        .sheet(isPresented:$showDormAlert) {
            NavigationView {
                List {
                    if !dormText.isEmpty { Text(dormText).foregroundColor(.secondary) }
                    if !dormRows.isEmpty {
                        Section("已保存 · 最近 \(dormRows.count) 条") {
                            ForEach(dormRows.indices,id: \.self) { i in
                                Text(dormRows[i].summary).font(.subheadline)
                            }
                        }
                    }
                }
                .navigationTitle("宿舍卫生").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.cancellationAction) {
                        Button("好") { showDormAlert = false }
                    }
                    ToolbarItem(placement:.confirmationAction) {
                        Button(dormBusy ? "更新中…" : "刷新") { fetchDorm() }.disabled(dormBusy)
                    }
                }
            }.navigationViewStyle(.stack)
        }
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
                Button("关闭") { showQr = false }
                    .padding(.top, 6)
            }
            .padding(24)
        }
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
        VStack(alignment:.leading,spacing:10) {
            Text("首次使用请绑定手机号，用于查询洗衣设备和下单。")
                .font(.system(size:13)).foregroundColor(.tguSub)
            TextField("手机号",text:$pgPhone).keyboardType(.phonePad)
                .padding(.horizontal,14).frame(height:42).background(Color.tguCard2).cornerRadius(14)
            HStack(spacing:8) {
                TextField("短信验证码",text:$pgVerify).keyboardType(.numberPad).textContentType(.oneTimeCode)
                    .padding(.horizontal,14).frame(height:42).background(Color.tguCard2).cornerRadius(14)
                Button("发送验证码") { authenticateLaundry(sendCode:true) }
                    .foregroundColor(.tguInk).font(.system(size:14,weight:.bold))
                    .padding(.horizontal,12).frame(height:42).background(Color.tguCard2).cornerRadius(14)
            }
            Button { authenticateLaundry(sendCode:false) } label: {
                Text(sending ? "处理中…" : "登录胖乖").font(.system(size:16,weight:.bold))
                    .foregroundColor(.white).frame(maxWidth:.infinity,minHeight:46).background(Color.tguBlue).cornerRadius(14)
            }
        }.disabled(sending)
    }
    private func authenticateLaundry(sendCode:Bool) {
        let phone = pgPhone.trimmingCharacters(in:.whitespaces)
        let code = pgVerify
        guard !phone.isEmpty, sendCode || !code.isEmpty else { pgAlertText = "请填写手机号和验证码"; showPgAlert = true; return }
        sending = true
        DispatchQueue.global().async {
            let response = sendCode ? PgWash.sendCode(phone) : PgWash.login(phone,code)
            DispatchQueue.main.async {
                sending = false
                if !sendCode && response["ok"] as? Bool == true {
                    laundryReady = true
                    pgVerify = ""
                    showPgLogin = false
                } else {
                    pgAlertText = response["msg"] as? String ?? "请稍后再试"
                    showPgAlert = true
                }
            }
        }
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
        guard !dormBusy else { return }
        let creds = Creds()
        let user = creds.user(realm:.portal)
        let password = creds.pass(realm:.portal)
        guard !user.isEmpty, !password.isEmpty else {
            dormText = "请先在「我的」登录教务账号。"
            showDormAlert = true
            return
        }
        dormBusy = true
        dormText = ""
        let alreadyOpen = showDormAlert
        DispatchQueue.global(qos:.userInitiated).async {
            let message: String
            do {
                let api = PortalApi(forTimetable:true)
                let name = try api.login(user:user,pass:password)
                guard !name.isEmpty else { throw DormLoginError() }
                let rows = try api.dormList()
                try DormHistory.save(rows,user:user)
                message = rows.isEmpty ? "本次没有新记录，已保留本机数据。" : ""
            } catch {
                message = error.localizedDescription
            }
            DispatchQueue.main.async {
                dormBusy = false
                guard Creds().user(realm:.portal) == user else { return }
                dormRows = DormHistory.load(user)
                dormText = message
                if !alreadyOpen { showDormAlert = true }
            }
        }
    }

    private struct DormLoginError: LocalizedError {
        var errorDescription:String? { "教务登录未完成，请在「我的」重新登录。" }
    }

    private func fetchBarcode() {
        let creds = Creds()
        let u = creds.user(realm: .portal)
        let p = creds.pass(realm: .portal)
        if u.isEmpty || p.isEmpty { return }
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                _ = try PortalApi.shared.login(user: u, pass: p)
                let code = PortalApi.shared.oneBarcode()
                if code.isEmpty { return }
                let img = LifeView.qrImage(from: code)
                DispatchQueue.main.async {
                    qrCode = code
                    qrImage = img
                    showQr = true
                }
            } catch { }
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
    private var laundry: some View {
            VStack(alignment: .leading, spacing: 12) {
                Text("查询洗衣机").font(.system(size: 16, weight: .bold))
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

            }
            
            .sheet(isPresented: $showPgLogin) { pgLoginSheet.padding(20) }
            .sheet(isPresented: $showScanner) {
                QRScannerView { code in
                    showScanner = false
                    pgCode = code
                    queryPg(code)
                }
            }
        }
}
