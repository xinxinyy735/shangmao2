import SwiftUI
import ShangmaoCore

final class WashCheckout: ObservableObject {
    @Published var live: WashSession? = WashSession.restore() {
        didSet {
            if let value = live, let data = try? JSONEncoder().encode(value) {
                UserDefaults.standard.set(data, forKey:"wash.live")
            } else { UserDefaults.standard.removeObject(forKey:"wash.live") }
        }
    }
    @Published private(set) var order:WashOrder? {
        didSet {
            if let order = order, let bytes = try? JSONEncoder().encode(order) {
                UserDefaults.standard.set(bytes,forKey:"wash.pending")
            } else { UserDefaults.standard.removeObject(forKey:"wash.pending") }
        }
    }
    @Published private(set) var busy = false
    @Published var notice = ""
    @Published private(set) var checking = false
    private var operation = UUID()
    private var needsCheck = false
    init() {
        #if TGU_UI_TESTS && targetEnvironment(simulator)
        live = nil
        FlowFixture.prepareOrder()
        #endif
        if let bytes = UserDefaults.standard.data(forKey:"wash.pending") {
            order = try? JSONDecoder().decode(WashOrder.self,from:bytes)
            needsCheck = (order?.method ?? 0) != 0
        }
    }
    func reset() {
        operation = UUID()
        busy = false
        checking = false
        order = nil
        needsCheck = false
        notice = ""
    }
    func create(_ plan:WashPlan, machine:String, goods:String, org:String, code:String) {
        guard !busy, order == nil, PgWash.loggedIn, !goods.isEmpty, !plan.id.isEmpty else { return }
        busy = true
        notice = "正在创建订单…"
        let id = UUID()
        operation = id
        DispatchQueue.global(qos:.userInitiated).async {
            let response = PgWash.createTrade(goodsId:goods,skuId:plan.id,orgId:org)
            DispatchQueue.main.async {
                guard self.operation == id else { return }
                self.busy = false
                let number = CampusValue.text(response["orderNo"])
                guard response["ok"] as? Bool == true, !number.isEmpty else {
                    self.notice = response["msg"] as? String ?? "下单失败"
                    return
                }
                var newOrder = WashOrder(number:number,machine:machine,plan:plan,code:code,goods:goods)
                newOrder.orderID = CampusValue.text(response["orderId"])
                self.order = newOrder
                self.notice = "订单已创建，请核对设备和套餐后支付。"
            }
        }
    }
    func pay(_ method:Int) {
        guard !busy, var current = order, !needsCheck, [2,13].contains(method), PgWash.loggedIn else { return }
        current.method = method
        order = current
        let number = current.number
        let again = current.prepaid == true
        busy = true
        needsCheck = true
        notice = method == 2 ? "正在提交钱包支付…" : "正在请求支付宝…"
        let id = UUID()
        operation = id
        DispatchQueue.global(qos:.userInitiated).async {
            let response = method == 2 ? PgWash.walletPay(number) : PgWash.prePay(number,method,again:again)
            DispatchQueue.main.async {
                guard self.operation == id else { return }
                self.busy = false
                if method == 2 {
                    self.check()
                    return
                }
                guard response["ok"] as? Bool == true,
                      let url = CampusValue.alipayURL(CampusValue.text(response["prepayParam"])) else {
                    self.restoreChoice()
                    self.notice = "未获取到支付宝支付信息，订单已保留。"
                    return
                }
                self.order?.prepaid = true
                self.notice = "请在支付宝内确认，返回后将查询支付状态。"
                UIApplication.shared.open(url,options:[:]) { opened in
                    guard self.operation == id, !opened else { return }
                    self.restoreChoice()
                    self.notice = "无法打开支付宝，请确认已安装。订单已保留。"
                }
            }
        }
    }
    private func restoreChoice() {
        order?.method = 0
        needsCheck = false
    }
    var canPay:Bool { !busy && !needsCheck }
    func resume() {
        if needsCheck && !busy { check() }
    }
    func check() {
        guard !busy, let current = order, PgWash.loggedIn else { return }
        let id = UUID()
        operation = id
        busy = true
        checking = true
        notice = "正在核对支付状态…"
        verify(current,id:id,attempt:0)
    }

    // A return URL is a wake-up signal only. Never repeat a charge on resume.
    private func verify(_ current:WashOrder, id:UUID, attempt:Int) {
        guard operation == id, order?.number == current.number else { return }
        guard PgWash.loggedIn, UIApplication.shared.applicationState != .background else {
            busy = false
            checking = false
            return
        }
        DispatchQueue.global(qos:.userInitiated).async {
            let result = current.method == 0 ? nil : PgWash.payStatus(current.number,current.method)
            let paid = result?["paid"] as? Bool == true
            let orderID = current.orderID ?? current.number
            let state = PgWash.detail(orderID.isEmpty ? current.number : orderID,
                                      goods:current.goods ?? "",byNumber:orderID.isEmpty)
            let trackingID = state?.id ?? orderID
            DispatchQueue.main.async {
                guard self.operation == id, self.order?.number == current.number else { return }
                if state?.closed == true || state?.completed == true {
                    if state?.completed == true {
                        var live = WashSession(code:current.code,name:current.machine,plan:current.plan)
                        live.goods = current.goods ?? ""
                        live.orderID = trackingID
                        self.live = live
                    }
                    self.reset()
                    self.notice = state?.completed == true ? "正在核对设备状态，请以机器显示为准。" : "订单已关闭或退款，请在胖乖核对。"
                    return
                }
                if paid || state?.active == true || current.syncRequested == true {
                    // Record the one-shot sync before dispatch so a second callback,
                    // view recreation or cold launch cannot send it twice.
                    let shouldSync = paid && current.syncRequested != true && state?.active != true
                    if shouldSync { self.order?.syncRequested = true }
                    self.notice = "已确认付款，正在同步设备…"
                    DispatchQueue.global(qos:.userInitiated).async {
                        let synced = !shouldSync || PgWash.syncPaid(current.number,method:current.method)
                        DispatchQueue.main.async {
                            guard self.operation == id else { return }
                            var live = WashSession(code:current.code,name:current.machine,plan:current.plan)
                            live.goods = current.goods ?? ""
                            live.orderID = trackingID
                            self.live = live
                            self.reset()
                            self.notice = synced ? "付款已确认，请以设备运行状态为准。" : "已付款，设备同步未确认，请在胖乖查看，勿重复付款。"
                        }
                    }
                    return
                }
                let delays = [2.0,4.0,8.0,12.0]
                if current.method != 0 && attempt < delays.count {
                    self.notice = "正在等待支付结果（\(attempt+1)/\(delays.count)），请勿重复付款。"
                    DispatchQueue.main.asyncAfter(deadline:.now()+delays[attempt]) { [weak self] in
                        self?.verify(current,id:id,attempt:attempt+1)
                    }
                    return
                }
                self.busy = false
                self.checking = false
                if state?.status == "0" && result?["ok"] as? Bool == true && result?["known"] as? Bool == true {
                    self.restoreChoice()
                    self.notice = "平台显示未支付。如已扣款，请先核对订单，勿重复付款。"
                } else {
                    self.notice = "暂未确认到账，订单已保留，请稍后查结果。"
                }
            }
        }
    }
}

struct WashOrderPanel: View {
    @EnvironmentObject var checkout:WashCheckout
    @State private var confirmBalance = false
    @State private var discard = false
    var body: some View {
        VStack(alignment:.leading,spacing:10) {
            if let order = checkout.order {
                Text("洗衣订单").font(.headline)
                Text(order.summary).bold()
                Text("订单号 " + order.number).font(.caption).foregroundColor(.secondary)
                HStack {
                    Button("钱包余额支付") { confirmBalance = true }
                    Button("支付宝") { checkout.pay(13) }
                }.buttonStyle(.borderedProminent).disabled(!checkout.canPay)
                HStack {
                    Button("我付好了 · 查结果") { checkout.check() }
                    Spacer()
                    Button("移除记录") { discard = true }
                }.disabled(checkout.busy).font(.footnote)
            }
            if !checkout.notice.isEmpty { Text(checkout.notice).font(.footnote).foregroundColor(.tguBlue) }
        }
        .alert("确认用钱包余额支付？",isPresented:$confirmBalance) {
            Button("确认支付") { checkout.pay(2) }
            Button("取消",role:.cancel) {}
        } message: { Text(checkout.order?.summary ?? "") }
        .alert("仅移除本机订单记录？",isPresented:$discard) {
            Button("移除",role:.destructive) { checkout.reset() }
            Button("取消",role:.cancel) {}
        } message: { Text("这不会取消胖乖中的订单。请先在胖乖核对订单状态。") }
    }
}
