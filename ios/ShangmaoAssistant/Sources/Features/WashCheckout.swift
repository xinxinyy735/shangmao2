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
                self.order = WashOrder(number:number,machine:machine,plan:plan,code:code)
                self.notice = "订单已创建，请核对设备和套餐后支付。"
            }
        }
    }
    func pay(_ method:Int) {
        guard !busy, var current = order, !needsCheck, [2,13].contains(method), PgWash.loggedIn else { return }
        current.method = method
        order = current
        let number = current.number
        busy = true
        needsCheck = true
        notice = method == 2 ? "正在提交钱包支付…" : "正在请求支付宝…"
        let id = UUID()
        operation = id
        DispatchQueue.global(qos:.userInitiated).async {
            let response = method == 2 ? PgWash.walletPay(number) : PgWash.prePay(number,method)
            DispatchQueue.main.async {
                guard self.operation == id else { return }
                self.busy = false
                if method == 2 {
                    self.check()
                    return
                }
                guard response["ok"] as? Bool == true,
                      let url = CampusValue.alipayURL(CampusValue.text(response["prepayParam"])) else {
                    self.needsCheck = false
                    self.notice = "未获取到支付宝支付信息，订单已保留。"
                    return
                }
                self.notice = "请在支付宝内确认，返回后将查询支付状态。"
                UIApplication.shared.open(url,options:[:]) { opened in
                    guard self.operation == id, !opened else { return }
                    self.needsCheck = false
                    self.notice = "无法打开支付宝，请确认已安装。订单已保留。"
                }
            }
        }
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
        DispatchQueue.global(qos:.userInitiated).async {
            let r = PgWash.payStatus(current.number,current.method == 0 ? 13 : current.method)
            DispatchQueue.main.async {
                guard self.operation == id else { return }
                self.busy = false
                self.checking = false
                guard r["ok"] as? Bool == true, r["known"] as? Bool == true else {
                    self.notice = "支付状态尚未确认，请稍后查询，避免重复支付。"
                    return
                }
                self.needsCheck = false
                if r["paid"] as? Bool == true {
                    self.live = WashSession(code:current.code, name:current.machine, plan:current.plan)
                    self.order = nil
                    self.notice = "支付成功，正在同步设备状态。"
                } else {
                    self.notice = "暂未确认到账。如已扣款，请稍后再查询，勿重复付款。"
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
