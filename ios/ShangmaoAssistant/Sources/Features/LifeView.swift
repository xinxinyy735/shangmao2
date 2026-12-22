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
    @State private var showCampusCard = false
    @EnvironmentObject var checkout:WashCheckout
    @State private var selectedPlan:WashPlan?
    @State private var confirmingPlan = false
    @State private var machineName = ""
    @State private var machineCode = ""
    @State private var idle = false
    @State private var querying = false
    @State private var pgCode = ""
    @State private var pgText = ""
    @EnvironmentObject var model: AppModel
    @State private var showScanner = false
    @State private var pgFavs: [String] = []
    @State private var pgSkus: [WashPlan] = []
    @State private var pgGoodsId = ""
    @State private var pgOrgId = ""
    @State private var showPgLogin = false
    @State private var laundryReady = PgWash.loggedIn
    @State private var sending = false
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
                tile("💳","一卡通","余额 · 消费记录 · 付款码") { showCampusCard = true }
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
        .alert("确认创建洗衣订单？",isPresented:$confirmingPlan) {
            Button("确认下单") {
                if let plan = selectedPlan, idle, machineCode == PgWash.normalizeCode(pgCode) {
                    checkout.create(plan,machine:machineName,goods:pgGoodsId,org:pgOrgId,code:machineCode)
                }
            }
            Button("取消",role:.cancel) {}
        } message: {
            if let plan = selectedPlan { Text("\(machineName) · \(plan.title) · ¥\(plan.price)\n下单后再选择支付方式。") }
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
        .sheet(isPresented:$showCampusCard) { CampusCardView() }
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
                    checkout.reset()
                    pgSkus = []
                    pgText = ""
                    machineCode = ""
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

    private func queryPg(_ raw:String) {
        let code = PgWash.normalizeCode(raw)
        guard !querying else { return }
        pgSkus = []
        machineCode = ""
        idle = false
        guard !code.isEmpty else { pgText = "先填机器码或扫码"; return }
        querying = true
        pgText = "查询中…"
        DispatchQueue.global(qos:.userInitiated).async {
            let r = PgWash.query(code)
            DispatchQueue.main.async {
                querying = false
                guard PgWash.normalizeCode(pgCode) == code else {
                    pgText = "机器码已更改，请重新查询"
                    return
                }
                pgText = Self.formatPg(r)
                guard r["ok"] as? Bool == true else { return }
                machineName = CampusValue.text(r["name"])
                if machineName.isEmpty { machineName = "洗衣机 " + code }
                machineCode = code
                idle = r["status"] as? String == "idle"
                Self.savePgFav(code:code,name:machineName)
                pgFavs = UserDefaults.standard.stringArray(forKey:"pg.favs") ?? []
                pgGoodsId = CampusValue.text(r["goodsId"])
                pgOrgId = CampusValue.text(r["orgId"])
                let rows = r["skus"] as? [[String:Any]] ?? []
                pgSkus = rows.compactMap { WashPlan($0) }
                if pgSkus.isEmpty {
                    let reason = CampusValue.text(r["skuError"])
                    pgText += "\n" + (reason.isEmpty ? "暂无有效套餐，请刷新设备状态。" : reason)
                }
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
        let error = CampusValue.text(r["errMsg"])
        if !error.isEmpty { lines.append(error) }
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
                if !pgText.isEmpty { Text(pgText).font(.system(size:13)).foregroundColor(.tguInk) }
                WashOrderPanel()
                if !pgSkus.isEmpty && machineCode == PgWash.normalizeCode(pgCode) {
                    Text("可选套餐").font(.subheadline).bold()
                    ForEach(pgSkus) { plan in
                        HStack {
                            VStack(alignment:.leading,spacing:3) {
                                Text(plan.title).font(.subheadline)
                                if !plan.feature.isEmpty { Text(plan.feature).font(.caption).foregroundColor(.secondary) }
                            }
                            Spacer()
                            Text("¥" + plan.price).font(.subheadline)
                            Button("下单") {
                                selectedPlan = plan
                                confirmingPlan = true
                            }.buttonStyle(.bordered)
                             .disabled(!idle || querying || checkout.order != nil || checkout.busy)
                        }
                    }
                    if !idle { Text("设备当前非空闲，暂不可下单").font(.caption) }
                }
                HStack(spacing: 12) {
                    Button("重新登录") { showPgLogin = true }.disabled(checkout.order != nil || checkout.busy)
                        .font(.system(size: 13)).foregroundColor(.tguBlue)
                    Text(PgWash.loggedIn ? "已登录，可下单支付" : "当前 guest（仅查询）")
                        .font(.system(size: 12)).foregroundColor(.tguSub)
                }

            }
            
            .onAppear { checkout.resume() }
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
