import SwiftUI
import ShangmaoCore

struct WashSession: Codable, Identifiable {
    private(set) var id = UUID()
    let code: String
    let name: String
    let plan: String
    var goods = ""
    var orderID:String?
    var finished:Bool { ["idle","completed","closed"].contains(state) }
    var state = "waiting"
    var timing = WashTiming()
    var started = Date()
    var synced: Date?

    #if targetEnvironment(simulator)
    static let preview: WashSession = {
        var value = WashSession(code:"",name:"洗衣房 · 03 号机",plan:"标准洗 · 模拟数据")
        value.apply(["status":"running","remain":24],at:Date())
        return value
    }()
    #endif

    static func restore() -> WashSession? {
        guard PgWash.loggedIn, let data = UserDefaults.standard.data(forKey:"wash.live"),
              var session = try? JSONDecoder().decode(Self.self, from:data),
              Date().timeIntervalSince(session.started) < 86400 else { return nil }
        // Discard old estimates until the first fresh observation.
        session.timing = WashTiming()
        session.synced = nil
        return session
    }

    mutating func apply(_ result: [String:Any], at now: Date) {
        goods = CampusValue.text(result["goodsId"])
        let number = CampusValue.text(result["orderNo"])
        if !number.isEmpty { orderID = number }
        let measured = result["measured"] as? Date ?? now
        var next = timing.confirmedStatus(CampusValue.text(result["status"]),measured:measured)
        if next == "idle" && state == "waiting" && now.timeIntervalSince(started) < 180 { next = "waiting" }
        state = next
        if next == "running", let end = result["endAt"] as? Date, end > now {
            timing.setEnd(end,now:now)
        } else {
            timing.update(minutes: (next == "running" || next == "verifying") ? (result["remain"] as? Int ?? 0) : 0, now:measured)
        }
        synced = now
    }
}

struct WashLiveCard: View {
    @EnvironmentObject var checkout: WashCheckout
    @Environment(\.scenePhase) var phase
    let session: WashSession
    @State private var fetching = false
    @State private var failed = false
    @State private var nextCheck = Date.distantPast
    private let poll = Timer.publish(every: 5, on: .main, in: .common).autoconnect()

    private var status: String {
        switch session.state {
        case "waiting": return "等待设备启动"
        case "running": return "洗衣中"
        case "idle": return "设备已空闲"
        default: return PgWash.statusText(session.state)
        }
    }

    var body: some View {
        VStack(alignment:.leading,spacing:14) {
            HStack(spacing:8) {
                Circle().fill(Color(rgb:0x79efdc)).frame(width:8,height:8)
                Text(status).font(.subheadline.bold()).accessibilityIdentifier("wash.status")
                Spacer()
                Button { refresh() } label: {
                    Label(fetching ? "同步中" : "刷新",systemImage:"arrow.clockwise")
                        .font(.footnote.bold()).padding(.horizontal,12).frame(height:34)
                        .background(Color.white.opacity(0.15)).clipShape(Capsule())
                }.disabled(fetching).opacity(session.finished ? 0 : 1)
            }
            TimelineView(.periodic(from:.now,by:1)) { tick in
                HStack(spacing:12) {
                    VStack(alignment:.leading,spacing:4) {
                        if let time = session.timing.remaining(at:tick.date), let end = session.timing.end {
                            Text(session.state == "verifying" ? "设备预计剩余 · 分钟 / 秒" : "预计剩余 · 分钟 / 秒").font(.caption)
                            Text(time).font(.system(size:44,weight:.bold,design:.rounded)).monospacedDigit().accessibilityIdentifier("wash.timer")
                                .lineLimit(1).minimumScaleFactor(0.65)
                            Text("预计 \(end.formatted(date:.omitted,time:.shortened)) 结束").font(.subheadline)
                        } else {
                            Text(session.state == "completed" ? "洗衣完成" : session.finished ? "跟踪结束" : "等待同步").font(.title2.bold())
                            Text(session.state == "completed" ? "订单已完成，请核对设备后取衣" : session.finished ? "请以订单记录和设备状态为准" : "暂未确认结束时间，请以设备为准").font(.footnote)
                        }
                    }
                    Spacer()
                    ZStack {
                        Circle().fill(Color.white.opacity(0.11))
                        Circle().stroke(Color.white.opacity(0.36),lineWidth:2).padding(7)
                        Image(systemName:"drop.fill").font(.system(size:32)).foregroundColor(Color(rgb:0x92f1ef))
                    }.frame(width:80,height:80)
                }
            }
            Divider().overlay(Color.white.opacity(0.24))
            HStack {
                VStack(alignment:.leading,spacing:4) {
                    Text(session.name).font(.subheadline.bold())
                    if !session.plan.isEmpty { Text(session.plan).font(.caption) }
                    if failed { Text("同步失败，保留上次数据").font(.caption) }
                    else if let date = session.synced {
                        Text("更新于 " + date.formatted(date:.omitted,time:.shortened)).font(.caption).opacity(0.83)
                    }
                }
                Spacer()
                Button("停止跟踪") { checkout.live = nil }.font(.footnote).frame(minHeight:40)
                    .accessibilityHint("停止跟踪，不影响机器运行")
            }
        }.foregroundColor(.white).padding(18)
        .background(LinearGradient(colors:[Color(rgb:0x103d78),Color(rgb:0x136797),Color(rgb:0x087e85)],
                                   startPoint:.topLeading,endPoint:.bottomTrailing))
        .clipShape(RoundedRectangle(cornerRadius:22,style:.continuous))
        .onAppear { if Date().timeIntervalSince(session.synced ?? .distantPast) > 5 { refresh() } else { nextCheck = Date().addingTimeInterval(30) } }
        .onChange(of:phase) { if $0 == .active { refresh() } }
        .onReceive(poll) { now in
            if phase == .active && !session.finished && now >= nextCheck { refresh() }
        }
    }

    private func refresh() {
        guard !session.code.isEmpty, !fetching, PgWash.loggedIn, !session.finished else { return }
        fetching = true
        let item = session
        DispatchQueue.global(qos:.utility).async {
            let result = PgWash.query(item.code,trackingID:item.goods,orderID:item.orderID ?? "")
            DispatchQueue.main.async {
                fetching = false
                guard var current = checkout.live, current.id == item.id else { return }
                failed = result["ok"] as? Bool != true
                if !failed {
                    guard current.synced == item.synced else { return }
                    current.apply(result,at:Date())
                    checkout.live = current
                } else if current.state == "verifying" {
                    current.timing.clearConfirmation()
                    checkout.live = current
                }
                nextCheck = Date().addingTimeInterval(failed ? 60 : (current.state == "waiting" || current.state == "verifying" ? 12 : 30))
            }
        }
    }
}
