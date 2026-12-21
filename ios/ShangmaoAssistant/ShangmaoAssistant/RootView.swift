import SwiftUI

struct RootView: View {
    @EnvironmentObject var model: AppModel
    @State private var tab = 0
    @AppStorage("welcomeDone") private var welcomeDone = false

    var body: some View {
        if welcomeDone { main } else { WelcomeView() }
    }

    private var main: some View {
        ZStack(alignment: .bottom) {
            Color.tguBg.ignoresSafeArea()
            Group {
                switch tab {
                case 0: ScheduleView()
                case 1: AgendaView()
                case 2: StudyView()
                case 3: LifeView()
                default: MeView()
                }
            }
            .id(tab)
            .transition(.asymmetric(insertion: .opacity.combined(with: .move(edge: .trailing)),
                                    removal: .opacity))
            .animation(.easeOut(duration: 0.24), value: tab)
            .padding(.bottom, 72)
            TguTabBar(tab: $tab)
        }
    }
}

struct TguTabBar: View {
    @Binding var tab: Int
    @AppStorage("glass") private var glass: Double = 50

    private var glassAlpha: Double { max(0.72, 0.55 + 0.45 * (glass / 100)) }
    private let items: [(String, String)] = [
        ("calendar", "课程"), ("clock", "日程"), ("book", "学习"), ("bag", "生活"), ("person", "我的")
    ]

    var body: some View {
        HStack(spacing: 2) {
            ForEach(0..<items.count, id: \.self) { i in
                Button {
                    tab = i
                } label: {
                    HStack(spacing: 3) {
                        Image(systemName: items[i].0)
                            .font(.system(size: 15, weight: i == tab ? .semibold : .regular))
                        Text(items[i].1)
                            .font(.system(size: 11, weight: i == tab ? .semibold : .regular))
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                    .foregroundColor(i == tab ? .tguBlue : .tguSub)
                    .padding(.vertical, 9)
                    .padding(.horizontal, 4)
                    .frame(maxWidth: .infinity)
                    .background(i == tab ? Color.tguBlueSoft : Color.clear)
                    .cornerRadius(18)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.vertical, 5)
        .padding(.horizontal, 6)
        .background(Color.white.opacity(glassAlpha))
        .cornerRadius(26)
        .shadow(color: Color.black.opacity(0.12), radius: 10, x: 0, y: 4)
        .padding(.horizontal, 10)
        .padding(.bottom, 6)
    }
}
