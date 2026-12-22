import SwiftUI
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
                    action("充值","plus.circle",false) { panel = .recharge }
                    action("付款码","qrcode",true) { panel = .payment }
                }
            }
        }
        .onAppear { refresh() }
        .onDisappear { requestID = UUID(); busy = false }
        .sheet(item:$panel) { view in
            switch view {
            case .history: CampusCardView()
            case .payment: CampusCardView(startWithPayment:true)
            case .recharge: CardTopUpSheet()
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

    private func action(_ title:String,_ icon:String,_ primary:Bool,_ run:@escaping ()->Void) -> some View {
        Button(action:run) {
            Label(title,systemImage:icon).font(.system(size:15,weight:.semibold))
                .frame(maxWidth:.infinity,minHeight:44)
                .foregroundColor(primary ? .white : .tguBlue)
                .background(primary ? Color.tguBlue : Color.tguBlueSoft)
                .clipShape(Capsule())
        }.buttonStyle(.plain)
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
    @State private var amount = 10
    @State private var method = "支付宝"

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment:.leading,spacing:18) {
                    Text("充值金额").font(.headline)
                    HStack(spacing:10) {
                        ForEach(TopUpChoice.amounts,id:\.self) { value in
                            Button { amount = value } label: {
                                Text("\(value) 元").font(.system(size:16,weight:.semibold))
                                    .frame(maxWidth:.infinity,minHeight:54)
                                    .foregroundColor(value == amount ? .white : .tguBlue)
                                    .background(value == amount ? Color.tguBlue : Color.tguBlueSoft)
                                    .cornerRadius(14)
                            }.accessibilityAddTraits(amount == value ? .isSelected : [])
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
                                }.accessibilityAddTraits(method == name ? .isSelected : [])
                            }
                        }
                    }
                    Text("暂未接通学校的 App 支付服务。当前只能选择金额和支付方式，不会创建订单或扣款。")
                        .font(.footnote).foregroundColor(.tguSub)
                    Text("\(method) · ¥\(amount).00").font(.headline)
                        .frame(maxWidth:.infinity,minHeight:48).foregroundColor(.tguSub)
                        .background(Color.tguBlueSoft).clipShape(Capsule())
                }.padding(20)
            }
            .background(Color.tguBg)
            .navigationTitle("校园卡充值").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("关闭") { dismiss() } }
        }.navigationViewStyle(.stack)
    }
}
