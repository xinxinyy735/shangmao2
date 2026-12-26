import SwiftUI
import UIKit
import CoreImage
import ShangmaoCore

struct LifeView: View {
    @AppStorage("local.shower") private var shower = false
    @State private var webTitle = ""
    @State private var webURL = ""
    @State private var showShower = false
    @State private var showWeb = false
    @State private var dormText = ""
    @State private var showDormAlert = false
    @State private var dormRows: [DormRecord] = []
    @State private var dormBusy = false
    private var dormSub:String {
        if dormBusy { return "正在获取宿舍卫生…" }
        return dormRows.first?.summary ?? "接口获取 · 最近检查记录"
    }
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
        ScrollViewReader { proxy in
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                TguPageHeader(title: "校园服务", sub: "江苏商贸职业学院 · 第 \(model.week) 周")
                    .padding(.horizontal, 18)

                #if targetEnvironment(simulator)
                if UserDefaults.standard.bool(forKey:"previewWash") {
                    WashLiveCard(session:WashSession.preview).padding(.horizontal,18)
                }
                #endif
                if let session = checkout.live, laundryReady {
                    WashLiveCard(session:session).id(session.id).padding(.horizontal,18)
                }
                tile("🎧","四级倒计时","2026 年 12 月 · 还剩 \(daysToCet()) 天") { exam = true }
                LifeCampusCard().padding(.horizontal,18)
                tile("🧹","宿舍卫生",dormSub) {
                    if dormRows.isEmpty { fetchDorm() }
                    else { dormText = ""; showDormAlert = true }
                }.disabled(dormBusy)
                LifeRepairCard().padding(.horizontal,18)
                TguCard {
                    VStack(alignment:.leading,spacing:14) {
                        HStack(spacing:10) {
                            Image(systemName:"drop.fill").foregroundColor(.tguBlue)
                                .frame(width:36,height:36).background(Color.tguBlueSoft).clipShape(Circle())
                            VStack(alignment:.leading,spacing:2) {
                                Text("胖乖洗衣").font(.system(size:17,weight:.bold)).foregroundColor(.tguInk)
                                Text(laundryReady ? "扫码选机 · 查看洗衣进度" : "绑定手机号，开始洗衣").font(.caption).foregroundColor(.tguSub)
                            }
                            Spacer()
                            if laundryReady {
                                Button("重新登录") { showPgLogin = true }.font(.footnote)
                                    .disabled(checkout.order != nil || checkout.busy)
                            }
                        }
                        if laundryReady { laundry } else { pgLoginSheet }
                    }
                }.padding(.horizontal,18)
                if shower {
                    tile("🚿","宿舍淋浴","浴室预约 · 用水码 · 今日记录") {
                        showShower = true
                    }
                }
                TguCard {
                    VStack(alignment: .leading, spacing: 0) {
                        Label("取快递", systemImage:"shippingbox.fill").font(.system(size:16,weight:.bold)).foregroundColor(.tguBlue)
                            .padding(.top, 10).padding(.bottom, 4)
                        HStack(spacing: 8) {
                            shipButton("淘宝","淘",0xe85408) { openPickup(.taobao) }
                            shipButton("拼多多","拼",0xd92d42) { openPickup(.pinduoduo) }
                        }
                        .padding(.bottom, 10)
                    }
                }
                .padding(.horizontal, 18)
            }
            .padding(.bottom, 30)
        }
        .onChange(of:checkout.live?.id) { id in
            if let id = id {
                withAnimation { proxy.scrollTo(id,anchor:.top) }
                if checkout.live?.code == machineCode { pgText = ""; pgSkus = []; idle = false }
            }
        }
        }
        .background(Color.tguBg)
        .onAppear {
            pgFavs = UserDefaults.standard.stringArray(forKey: "pg.favs") ?? []
            dormRows = DormHistory.load(Creds().user(realm:.portal))
        }
        .alert("四级考试：2026-12-19",isPresented: $exam) { Button("好") {} }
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
        .sheet(isPresented: $showShower) { ShowerEntry() }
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
                    checkout.live = nil
                    pgCode = ""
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
        let prior = checkout.live
        let tracking = prior?.code == code && prior?.finished == false ? prior : nil
        guard !querying else { return }
        pgSkus = []
        machineCode = ""
        idle = false
        guard !code.isEmpty else { pgText = "先填机器码或扫码"; return }
        querying = true
        pgText = "查询中…"
        DispatchQueue.global(qos:.userInitiated).async {
            let r = PgWash.query(code,trackingID:tracking?.goods,orderID:tracking?.orderID ?? "")
            DispatchQueue.main.async {
                querying = false
                guard PgWash.normalizeCode(pgCode) == code else {
                    pgText = "机器码已更改，请重新查询"
                    return
                }
                guard prior?.id == checkout.live?.id else { pgText = ""; return }
                if let live = tracking, r["ok"] as? Bool == true, var current = checkout.live {
                    if current.synced == live.synced {
                        current.apply(r,at:Date())
                        checkout.live = current
                    }
                    pgText = "已查询，请在洗衣卡片查看最新状态。"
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
                if r["status"] as? String == "running" {
                    if checkout.live == nil || checkout.live?.code == code || checkout.live?.finished == true {
                        let item = checkout.live?.code == code && checkout.live?.finished == false ? checkout.live : nil
                        var session = item ?? WashSession(code:code,name:machineName,plan:"")
                        session.apply(r,at:Date())
                        checkout.live = session
                        pgText = ""
                    } else if let minutes = r["remain"] as? Int, minutes > 0 {
                        pgText += "\n预计剩余 \(minutes) 分钟"
                    }
                } else if idle && pgSkus.isEmpty {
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
        lines.append("状态：\(st)")
        let error = CampusValue.text(r["errMsg"])
        if !error.isEmpty { lines.append(error) }
        return lines.joined(separator: "\n")
    }

    private func shipButton(_ title:String,_ mark:String,_ rgb:Int,action:@escaping () -> Void) -> some View {
        let tint = Color(rgb:rgb)
        return Button(action:action) {
            VStack(spacing:8) {
                Text(mark).font(.system(size:20,weight:.heavy)).foregroundColor(.white)
                    .frame(width:38,height:38).background(tint).cornerRadius(13)
                HStack(spacing:3) {
                    Text(title).font(.system(size:14,weight:.semibold)).foregroundColor(.tguInk)
                    Image(systemName:"arrow.up.right").font(.system(size:10,weight:.bold)).foregroundColor(tint)
                }
            }.frame(maxWidth:.infinity).padding(.vertical,13).background(tint.opacity(0.08)).cornerRadius(17)
        }.buttonStyle(.plain).accessibilityLabel("打开" + title)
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

    /// 取件码直达：打开淘宝 / 拼多多 App 的「身份码」页。
    /// 参考 xianhe51920/handycode（2026-12）与 EidenLiu/pickup-code-launcher v2.1：
    /// 淘宝先用官方 https 入口（App 的 Universal Link 会直接接管），再退 old taobao:// tbopen 外壳；
    /// 拼多多只用最简 pinduoduo://…/mdkd/package?tab=ID_CODE（带 entry_source 长参数时页面不显示）。
    private enum Pickup {
        case taobao, pinduoduo

        /// 淘宝「身份码」实际页面：菜鸟 xn-h5 的 combined-pickup-code-relink
        /// （淘宝里 我的快递 → 身份码 的地址，含驿站 stationCode）
        static let taobaoIdentity =
            "https://page.cainiao.com/xiniao-web/xn-h5-earningsTab/#/combined-pickup-code-relink?_ariver_appid=3000000091151181&from=XY&stationCode=531263"

        /// 旧版淘宝身份码入口（备用）
        static let taobaoIdentityLegacy =
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code"

        var web: String {
            switch self {
            case .taobao: return Pickup.taobaoIdentity
            case .pinduoduo: return "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0"
            }
        }

        /// 依次尝试的候选地址（都是 App 自己的 scheme，装了才会 open）
        var candidates: [String] {
            switch self {
            case .taobao:
                var allowed = CharacterSet.alphanumerics
                allowed.insert(charactersIn: "-._~")
                func enc(_ s: String) -> String {
                    s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
                }
                return ["taobao://m.taobao.com/tbopen/index.html?h5Url=" + enc(Pickup.taobaoIdentity),
                        "tbopen://m.taobao.com/tbopen/index.html?h5Url=" + enc(Pickup.taobaoIdentity),
                        "taobao://m.taobao.com/tbopen/index.html?h5Url=" + enc(Pickup.taobaoIdentityLegacy),
                        "tbopen://m.taobao.com/tbopen/index.html?h5Url=" + enc(Pickup.taobaoIdentityLegacy)]
            case .pinduoduo:
                return ["pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE",
                        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package"]
            }
        }
    }

    private func openPickup(_ kind: Pickup) {
        for link in kind.candidates {
            guard let u = URL(string: link) else { continue }
            if UIApplication.shared.canOpenURL(u) {
                UIApplication.shared.open(u)
                return
            }
        }
        open("取快递", kind.web)
    }
    private var laundry: some View {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing:8) {
                    Image(systemName:"number").foregroundColor(.tguSub)
                    TextField("机器码或扫码链接", text:$pgCode)
                        .autocorrectionDisabled().textInputAutocapitalization(.never)
                        .onSubmit { queryPg(pgCode) }
                    if !pgCode.isEmpty {
                        Button { pgCode = ""; pgText = ""; pgSkus = []; idle = false } label: {
                            Image(systemName:"xmark.circle.fill").foregroundColor(.tguSub)
                        }.accessibilityLabel("清空机器码")
                    }
                }.padding(.horizontal,14).frame(height:46).background(Color.tguCard2).cornerRadius(15)
                HStack(spacing:10) {
                    LifeCardAction(querying ? "查询中" : "查询设备","magnifyingglass",false) { queryPg(pgCode) }
                    LifeCardAction("扫码洗衣","qrcode.viewfinder",true) { showScanner = true }
                }.disabled(querying)
                if !pgFavs.isEmpty {
                    ScrollView(.horizontal,showsIndicators:false) {
                        HStack(spacing:8) {
                            Text("最近").font(.caption).foregroundColor(.tguSub)
                            ForEach(Array(pgFavs.reversed()),id:\.self) { f in
                                Button(f.components(separatedBy:"|").first ?? f) {
                                    pgCode = f.components(separatedBy:"|").last ?? f
                                    queryPg(pgCode)
                                }.font(.footnote).padding(.horizontal,12).frame(height:34)
                                    .background(Color.tguBlueSoft).clipShape(Capsule())
                            }
                        }
                    }.disabled(querying)
                }
                if !pgText.isEmpty {
                    Text(pgText).font(.subheadline).lineSpacing(4).foregroundColor(.tguInk)
                        .frame(maxWidth:.infinity,alignment:.leading).padding(12).background(Color.tguCard2).cornerRadius(14)
                }
                WashOrderPanel()
                if idle && !pgSkus.isEmpty && machineCode == PgWash.normalizeCode(pgCode)
                    && (checkout.live?.code != machineCode || checkout.live?.finished == true) {
                    Text("可选套餐").font(.subheadline).bold()
                    ForEach(pgSkus) { plan in
                        HStack {
                            VStack(alignment:.leading,spacing:3) {
                                Text(plan.title).font(.subheadline)
                                if !plan.feature.isEmpty { Text(plan.feature).font(.caption).foregroundColor(.secondary) }
                            }
                            Spacer()
                            Text("¥" + plan.price).font(.headline).foregroundColor(.tguBlue)
                            Button("下单") {
                                selectedPlan = plan
                                confirmingPlan = true
                            }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
                             .disabled(!idle || querying || checkout.order != nil || checkout.busy)
                        }.padding(12).background(Color.tguCard2).cornerRadius(16)
                    }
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
