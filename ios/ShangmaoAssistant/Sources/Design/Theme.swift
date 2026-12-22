import SwiftUI

extension Color {
    init(rgb: Int) {
        self.init(red: Double(rgb >> 16 & 255)/255, green: Double(rgb >> 8 & 255)/255, blue: Double(rgb & 255)/255)
    }
    static let tguBg = Color(rgb: 0xf7f7f9)
    static let tguCard = Color.white
    static let tguCard2 = Color(rgb: 0xf3f4f7)
    static let tguInk = Color(rgb: 0x1d1d1f)
    static let tguSub = Color(rgb: 0x3c3c43).opacity(0.72)
    static let tguBlue = Color(rgb: 0x174b8e)
    static let tguBlueSoft = Color(rgb: 0xe8edf4)
    static let tguRed = Color(rgb: 0xd9534f)
}

struct TguPageHeader: View {
    let title: String
    var sub = ""
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.system(size: 28, weight: .bold)).foregroundColor(.tguInk)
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
            .cornerRadius(21)
            .overlay(RoundedRectangle(cornerRadius: 21).stroke(Color.black.opacity(0.05)))
            .shadow(color: .black.opacity(0.06), radius: 1.5, y: 1)
    }
}

struct TguRow: View {
    let icon: String
    let title: String
    var sub = ""
    var life = false
    var body: some View {
        HStack(spacing: 10) {
            Text(icon).font(.system(size: life ? 20 : 17)).frame(width:24)
            VStack(alignment:.leading,spacing: 2) {
                Text(title).font(.system(size: life ? 15.5 : 15,weight:.bold)).foregroundColor(.tguInk)
                if !sub.isEmpty { Text(sub).font(.system(size: life ? 12 : 11.5)).foregroundColor(.tguSub) }
            }
            Spacer(minLength:0)
            if !life { Text("›").font(.system(size:18)).foregroundColor(.tguSub) }
        }.padding(.vertical,life ? 0 : 11).contentShape(Rectangle())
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
