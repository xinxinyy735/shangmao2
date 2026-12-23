import SwiftUI
import UIKit
import ShangmaoCore

struct LifeCampusCard: View {
    private enum Panel: Int, Identifiable {
        case history, payment, recharge
        var id: Int { rawValue }
    }
    @State private var panel: Panel?
    @State private var balances: CardBalances?
    @State private var owner = ""
    @State private var busy = false
    @State private var status = ""
    @State private var stamp = ""
    @State private var requestID = UUID()

    var body: some View {
        TguCard {
            VStack(alignment:.leading,spacing:12) {
                HStack(spacing:8) {
                    Image(systemName:"creditcard.fill").foregroundColor(.tguBlue)
                    Text("一卡通").font(.system(size:16,weight:.bold))
                    Spacer()
                    Button("消费记录") { panel = .history }
                    Divider().frame(height:14)
                    Button(action:refresh) {
                        if busy { ProgressView().controlSize(.small) }
                        else { Label("刷新",systemImage:"arrow.clockwise") }
                    }.disabled(busy).accessibilityLabel("刷新余额")
                }.font(.system(size:13)).foregroundColor(.tguBlue)
                HStack(spacing:12) {
                    balance("校园卡余额",balances?.card)
                    Divider().frame(height:38)
                    balance("电子账户",balances?.electronic)
                }
                Text(busy ? "正在更新余额…" : status)
                    .font(.system(size:12)).foregroundColor(.tguSub)
                HStack(spacing:10) {
                    LifeCardAction("充值","plus.circle",false) { panel = .recharge }
                    LifeCardAction("付款码","qrcode",true) { panel = .payment }
                }
            }
        }
        .onAppear { refresh() }
        .onDisappear { requestID = UUID(); busy = false }
        .sheet(item:$panel) { view in
            switch view {
            case .history: CampusCardView()
            case .payment: CampusCardView(startWithPayment:true)
            case .recharge: CardTopUpSheet(onDone: { refresh() })
            }
        }
    }

    private func balance(_ name:String,_ value:String?) -> some View {
        VStack(alignment:.leading,spacing:4) {
            Text(name).font(.system(size:13)).foregroundColor(.tguSub)
            Text(value.map { "¥ " + $0 } ?? "—")
                .font(.system(size:23,weight:.semibold)).monospacedDigit()
                .foregroundColor(.tguInk).lineLimit(1).minimumScaleFactor(0.6)
        }.frame(maxWidth:.infinity,alignment:.leading)
    }

    private func refresh() {
        guard !busy else { return }
        let credentials = Creds()
        let user = credentials.user(realm:.portal), password = credentials.pass(realm:.portal)
        if owner != user || password.isEmpty { balances = nil; stamp = ""; owner = user }
        guard !user.isEmpty, !password.isEmpty else { status = "请先在「我的」登录融合门户"; return }
        let id = UUID()
        requestID = id
        busy = true
        DispatchQueue.global(qos:.userInitiated).async {
            let api = try? PortalApi.signedInPortal(user:user,pass:password)
            let result = api?.currentCardBalances()
            DispatchQueue.main.async {
                guard id == requestID else { return }
                busy = false
                guard Creds().user(realm:.portal) == user else {
                    balances = nil; stamp = ""; status = "账号已变更，请刷新"; return
                }
                if let result = result {
                    balances = result
                    let time = DateFormatter()
                    time.dateFormat = "HH:mm"
                    stamp = time.string(from:Date())
                    status = "更新于 " + stamp
                } else {
                    status = stamp.isEmpty ? "未能获取余额，请重试" : "刷新失败 · 上次更新于 " + stamp
                }
            }
        }
    }
}

private struct CardTopUpSheet: View {
    @Environment(\.dismiss) private var dismiss
    var onDone: () -> Void = {}
    @State private var amounts: [Int] = TopUpChoice.amounts
    @State private var amount = TopUpChoice.amounts.first ?? 10
    @State private var method = TopUpChoice.channels.first ?? "支付宝"
    @State private var busy = false
    @State private var status = ""
    @State private var pay: PayRequest?
    @State private var requestID = UUID()

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment:.leading,spacing:18) {
                    Text("充值金额").font(.headline)
                    HStack(spacing:10) {
                        ForEach(amounts,id:\.self) { value in
                            Button { amount = value } label: {
                                Text("\(value) 元").font(.system(size:16,weight:.semibold))
                                    .frame(maxWidth:.infinity,minHeight:54)
                                    .foregroundColor(value == amount ? .white : .tguBlue)
                                    .background(value == amount ? Color.tguBlue : Color.tguBlueSoft)
                                    .cornerRadius(14)
                            }.buttonStyle(.plain)
                            .accessibilityAddTraits(amount == value ? .isSelected : [])
                            .disabled(busy)
                        }
                    }
                    Text("支付方式").font(.headline)
                    TguCard {
                        VStack(spacing:8) {
                            ForEach(TopUpChoice.channels,id:\.self) { name in
                                Button { method = name } label: {
                                    HStack {
                                        Text(name).foregroundColor(.tguInk)
                                        Spacer()
                                        Image(systemName:method == name ? "checkmark.circle.fill" : "circle")
                                            .foregroundColor(method == name ? .tguBlue : .tguSub)
                                    }.frame(minHeight:44).contentShape(Rectangle())
                                }.buttonStyle(.plain)
                                .accessibilityAddTraits(method == name ? .isSelected : [])
                                .disabled(busy)
                            }
                        }
                    }
                    Text("充值金额将进入校园卡账户，支付由支付宝 / 微信完成。")
                        .font(.footnote).foregroundColor(.tguSub)
                    if !status.isEmpty {
                        Text(status).font(.system(size:13)).foregroundColor(.tguSub)
                            .frame(maxWidth:.infinity,alignment:.leading)
                    }
                    Button { start() } label: {
                        HStack {
                            Spacer()
                            if busy { ProgressView().tint(.white) }
                            Text(busy ? "正在创建充值订单…" : "确认充值 ¥\(amount).00")
                                .font(.system(size:16,weight:.semibold)).foregroundColor(.white)
                            Spacer()
                        }
                        .frame(minHeight:50)
                        .background(busy ? Color.tguSub : Color.tguBlue)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .disabled(busy)
                }.padding(20)
            }
            .background(Color.tguBg)
            .navigationTitle("校园卡充值").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("关闭") { dismiss() } }
        }.navigationViewStyle(.stack)
        .onAppear { loadFee() }
        .onDisappear { requestID = UUID(); busy = false }
        .onReceive(NotificationCenter.default.publisher(for: .tguPayReturn)) { _ in
            // 支付完成回到助手：关掉支付页/充值页，回到生活页并刷新余额
            pay = nil
            status = "支付已完成，正在刷新余额…"
            onDone()
            dismiss()
        }
        .sheet(item:$pay, onDismiss: { onDone() }) { request in
            PaymentWebSheet(urlString: request.url, html: request.html, baseURLString: request.base)
        }
    }

    private func loadFee() {
        let creds = Creds()
        let user = creds.user(realm:.portal), pass = creds.pass(realm:.portal)
        guard !user.isEmpty, !pass.isEmpty else { status = "请先在「我的」登录融合门户"; return }
        DispatchQueue.global(qos:.userInitiated).async {
            let api = try? PortalApi.signedInPortal(user:user, pass:pass)
            let fee = api?.rechargeFee()
            DispatchQueue.main.async {
                if let fee = fee, !fee.amounts.isEmpty {
                    amounts = fee.amounts
                    if !fee.amounts.contains(amount) { amount = fee.amounts[0] }
                }
            }
        }
    }

    private func start() {
        guard !busy else { return }
        let creds = Creds()
        let user = creds.user(realm:.portal), pass = creds.pass(realm:.portal)
        guard !user.isEmpty, !pass.isEmpty else { status = "请先在「我的」登录融合门户"; return }
        let id = UUID()
        requestID = id
        busy = true
        status = "正在创建充值订单…"
        let chosen = amount, channel = method
        DispatchQueue.global(qos:.userInitiated).async {
            do {
                let api = try PortalApi.signedInPortal(user:user, pass:pass)
                let result = try api.startRecharge(amount:chosen, method:channel)
                DispatchQueue.main.async {
                    guard id == requestID else { return }
                    busy = false
                    status = ""
                    if let link = result.weixinUrl, let u = URL(string: link) {
                        // 微信 H5 支付：直接打开 weixin://wap/pay 深链（与 checkmweb 页面 onload 的跳转一致），
                        // 不再依赖网页 JS 跳转（WKWebView 里常停在空白页）
                        UIApplication.shared.open(u, options: [:]) { ok in
                            DispatchQueue.main.async {
                                if ok {
                                    status = "已跳转到微信支付，付款完成后返回点「刷新」"
                                    onDone()
                                } else {
                                    pay = PayRequest(url: result.webUrl, html: result.paysubmit,
                                                     base: "http://onecard.jsbc.edu.cn:28992/payment/?name=result&orderid=\(result.orderid)&payid=\(result.payid)")
                                }
                            }
                        }
                        return
                    }
                    pay = PayRequest(url: result.webUrl, html: result.paysubmit,
                                     base: "http://onecard.jsbc.edu.cn:28992/payment/?name=result&orderid=\(result.orderid)&payid=\(result.payid)")
                }
            } catch {
                DispatchQueue.main.async {
                    guard id == requestID else { return }
                    busy = false
                    status = error.localizedDescription
                }
            }
        }
    }
}

private struct PayRequest: Identifiable {
    let id = UUID()
    let url: String?
    let html: String?
    let base: String
}
