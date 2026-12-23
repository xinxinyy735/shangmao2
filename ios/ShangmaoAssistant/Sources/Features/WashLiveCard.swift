import SwiftUI
import ShangmaoCore

struct WashSession: Codable, Identifiable {
    private(set) var id = UUID()
    let code: String
    let name: String
    let plan: String
    var goods = ""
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
              let session = try? JSONDecoder().decode(Self.self, from:data),
              Date().timeIntervalSince(session.started) < 86400 else { return nil }
        return session
    }

    mutating func apply(_ result: [String:Any], at now: Date) {
        goods = CampusValue.text(result["goodsId"])
        let next = CampusValue.text(result["status"])
        if let end = result["endAt"] as? Date, end > now {
            // 已支付且未到结束时间的订单：官方倒计时 = 订单 createTime + markMinutes
            state = "running"
            timing.setEnd(end, now: now)
            synced = now
            return
        }
        if next == "idle" && state == "waiting" && now.timeIntervalSince(started) < 180 {
            synced = now
            return
        }
        state = next
        timing.update(minutes: next == "running" ? (result["remain"] as? Int ?? 0) : 0, now:now)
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
                Text(status).font(.subheadline.bold())
                Spacer()
                Button { refresh() } label: {
                    Label(fetching ? "同步中" : "刷新",systemImage:"arrow.clockwise")
                        .font(.footnote.bold()).padding(.horizontal,12).frame(height:34)
                        .background(Color.white.opacity(0.15)).clipShape(Capsule())
                }.disabled(fetching).opacity(session.state == "idle" ? 0 : 1)
            }
            TimelineView(.periodic(from:.now,by:1)) { tick in
                HStack(spacing:12) {
                    VStack(alignment:.leading,spacing:4) {
                        if let time = session.timing.remaining(at:tick.date), let end = session.timing.end {
                            Text("预计剩余 · 分钟 / 秒").font(.caption)
                            Text(time).font(.system(size:44,weight:.bold,design:.rounded)).monospacedDigit()
                                .lineLimit(1).minimumScaleFactor(0.65)
                            Text("预计 \(end.formatted(date:.omitted,time:.shortened)) 结束").font(.subheadline)
                        } else {
                            Text(session.state == "idle" ? "请核对衣物" : "等待同步").font(.title2.bold())
                            Text(session.state == "idle" ? "请确认设备状态后取衣" : "设备暂未确认剩余时间").font(.footnote)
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
        .onAppear { if Date().timeIntervalSince(session.synced ?? .distantPast) > 5 { refresh() } else { nextCheck = Date().addingTimeInterval(45) } }
        .onChange(of:phase) { if $0 == .active { refresh() } }
        .onReceive(poll) { now in
            if phase == .active && session.state != "idle" && now >= nextCheck { refresh() }
        }
    }

    private func refresh() {
        guard !session.code.isEmpty, !fetching, PgWash.loggedIn, session.state != "idle" else { return }
        fetching = true
        let item = session
        DispatchQueue.global(qos:.utility).async {
            let result = PgWash.query(item.code,trackingID:item.goods)
            DispatchQueue.main.async {
                fetching = false
                guard var current = checkout.live, current.id == item.id else { return }
                failed = result["ok"] as? Bool != true
                if !failed {
                    current.apply(result,at:Date())
                    checkout.live = current
                }
                nextCheck = Date().addingTimeInterval(failed ? 60 : (current.state == "waiting" ? 15 : 45))
            }
        }
    }
}
