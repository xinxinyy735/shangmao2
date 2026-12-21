import SwiftUI

struct RootView: View {
    @EnvironmentObject var model: AppModel
    @State private var tab = 0
    @AppStorage("welcomeDone") private var welcomeDone = false
    @AppStorage("firstLoginDone") private var firstLoginDone = false

    var body: some View {
        if !welcomeDone {
            WelcomeView()
        } else if !firstLoginDone && model.creds.user(realm: .portal).isEmpty {
            LoginScreen().environmentObject(model)
        } else {
            main
        }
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
        ("课", "课程"), ("日", "日程"), ("学", "学习"), ("生", "生活"), ("我", "我的")
    ]

    var body: some View {
        HStack(spacing: 2) {
            ForEach(0..<items.count, id: \.self) { i in
                Button {
                    tab = i
                } label: {
                    VStack(spacing: 2) {
                        Text(items[i].0)
                            .font(.system(size: 15, weight: i == tab ? .bold : .regular))
                            .foregroundColor(i == tab ? .tguBlue : .tguSub)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 2)
                            .background(i == tab ? Color.tguBlueSoft : Color.clear)
                            .cornerRadius(14)
                        Text(items[i].1)
                            .font(.system(size: 10.5))
                            .foregroundColor(i == tab ? .tguBlue : .tguSub)
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.vertical, 6)
        .padding(.horizontal, 6)
        .background(Color.white.opacity(glassAlpha))
        .cornerRadius(26)
        .shadow(color: Color.black.opacity(0.12), radius: 10, x: 0, y: 4)
        .padding(.horizontal, 10)
        .padding(.bottom, 6)
    }
}
