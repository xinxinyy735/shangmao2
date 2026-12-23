import SwiftUI

extension Color {
    init(rgb: Int) {
        self.init(red: Double(rgb >> 16 & 255)/255, green: Double(rgb >> 8 & 255)/255, blue: Double(rgb & 255)/255)
    }
    static let tguBg = NishiTheme.canvasBackground
    static let tguCard = NishiTheme.cardBackground
    static let tguCard2 = NishiTheme.secondarySurface
    static let tguInk = NishiTheme.inkPrimary
    static let tguSub = NishiTheme.inkSecondary
    static let tguBlue = Color(uiColor: .systemBlue)
    static let tguBlueSoft = tguBlue.opacity(0.12)
    static let tguRed = NishiTheme.signalRed
}

struct TguPageHeader: View {
    let title: String
    var sub = ""
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.system(size: 34, weight: .bold)).foregroundColor(.tguInk)
            if !sub.isEmpty { Text(sub).font(.system(size: 12.5)).foregroundColor(.tguSub) }
        }.frame(maxWidth: .infinity, alignment: .leading).padding(.top, 22).padding(.bottom, 2)
    }
}

struct TguCard<Content: View>: View {
    @AppStorage("glass") var glass = 50.0
    let content: Content
    init(@ViewBuilder content: () -> Content) { self.content = content() }
    var body: some View {
        content.padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.tguCard.opacity(min(1, 0.8 + glass/250)))
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

struct TguRow: View {
    let icon: String
    let title: String
    var sub = ""
    var life = false
    var body: some View {
        HStack(spacing: 10) {
            NishiIconBadge(systemName: campusSymbol(icon), tint: .tguBlue, size: 32)
            VStack(alignment:.leading,spacing: 2) {
                Text(title).font(.system(size: life ? 15.5 : 15,weight:.bold)).foregroundColor(.tguInk)
                if !sub.isEmpty { Text(sub).font(.system(size: life ? 12 : 11.5)).foregroundColor(.tguSub) }
            }
            Spacer(minLength:0)
            if !life { Image(systemName:"chevron.right").font(.caption.bold()).foregroundColor(.tguSub) }
        }.padding(.vertical,life ? 0 : 8).contentShape(Rectangle())
    }
}

struct LifeCardAction: View {
    let title: String
    let icon: String
    let primary: Bool
    let run: () -> Void

    init(_ title: String, _ icon: String, _ primary: Bool, _ run: @escaping () -> Void) {
        self.title = title
        self.icon = icon
        self.primary = primary
        self.run = run
    }

    var body: some View {
        Button(action: run) {
            Label(title, systemImage: icon)
                .font(.system(size: 15, weight: .semibold))
                .lineLimit(1).minimumScaleFactor(0.8)
                .frame(maxWidth: .infinity, minHeight: 44)
                .foregroundColor(primary ? .white : .tguBlue)
                .background(primary ? Color.tguBlue : Color.tguBlueSoft)
                .clipShape(Capsule())
        }.buttonStyle(.plain)
    }
}

func campusSymbol(_ key:String) -> String {
    ["✏️":"pencil","🖼️":"photo","🔄":"arrow.triangle.2.circlepath","📊":"chart.bar","🎓":"graduationcap",
     "⚙️":"gearshape","🔔":"bell","🐞":"bubble.left","⬆️":"arrow.up.circle","ℹ️":"info.circle",
     "🎧":"headphones","🧹":"sparkles","🚿":"drop","📈":"chart.line.uptrend.xyaxis","📝":"list.bullet.rectangle",
     "📚":"books.vertical","🗓️":"calendar","📦":"shippingbox","🏅":"rosette","🔧":"wrench","🛠️":"wrench.and.screwdriver"][key] ?? "square.grid.2x2"
}
