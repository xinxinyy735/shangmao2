import SwiftUI

extension Color {
    static let tguBg = Color(red: 0xF4 / 255, green: 0xF4 / 255, blue: 0xF7 / 255)
    static let tguCard = Color.white
    static let tguCard2 = Color(red: 0xF7 / 255, green: 0xF7 / 255, blue: 0xFA / 255)
    static let tguInk = Color(red: 0x17 / 255, green: 0x17 / 255, blue: 0x1B / 255)
    static let tguSub = Color(red: 0x8A / 255, green: 0x8A / 255, blue: 0x93 / 255)
    static let tguBlue = Color(red: 0x2F / 255, green: 0x6B / 255, blue: 0xDD / 255)
    static let tguBlueSoft = Color(red: 0xE9 / 255, green: 0xEF / 255, blue: 0xFB / 255)
    static let tguRed = Color(red: 0xD1 / 255, green: 0x34 / 255, blue: 0x38 / 255)
}

struct TguPageHeader: View {
    let title: String
    var sub: String = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(title)
                .font(.system(size: 30, weight: .heavy))
                .foregroundColor(.tguInk)
            if !sub.isEmpty {
                Text(sub).font(.system(size: 13)).foregroundColor(.tguSub)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, 10)
        .padding(.bottom, 8)
    }
}

struct TguCard<Content: View>: View {
    @AppStorage("glass") private var glass: Double = 50
    private let content: Content

    private var glassAlpha: Double { 0.55 + 0.45 * (glass / 100) }

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        content
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.tguCard.opacity(glassAlpha))
            .cornerRadius(20)
            .shadow(color: Color.black.opacity(0.08), radius: 10, x: 0, y: 4)
    }
}

struct TguRow: View {
    let icon: String
    let title: String
    var sub: String = ""

    var body: some View {
        HStack(spacing: 10) {
            Text(icon)
                .font(.system(size: 15))
                .padding(.horizontal, 7)
                .padding(.vertical, 4)
                .background(Color.tguCard2)
                .cornerRadius(9)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.system(size: 14.5, weight: .semibold)).foregroundColor(.tguInk)
                if !sub.isEmpty {
                    Text(sub).font(.system(size: 11.5)).foregroundColor(.tguSub)
                }
            }
            Spacer()
        }
        .padding(.vertical, 11)
    }
}
