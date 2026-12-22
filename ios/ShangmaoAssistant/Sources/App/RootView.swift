import SwiftUI

struct RootView: View {
    @AppStorage("onboarding2171") private var ready = false
    #if targetEnvironment(simulator)
    @State private var tab = UserDefaults.standard.integer(forKey:"previewTab")
    #else
    @State private var tab = 0
    #endif
    @State private var direction: CGFloat = 1
    @Environment(\.accessibilityReduceMotion) var reduce
    var body: some View {
        ZStack {
            Color.tguBg.ignoresSafeArea()
            if ready {
                ZStack {
                Group {
                    switch tab {
                    case 0: ScheduleView()
                    case 1: AgendaView()
                    case 2: StudyView()
                    case 3: LifeView()
                    #if targetEnvironment(simulator)
                    case 5: SettingsView(initialSetup:true)
                    #endif
                    default: MeView()
                    }
                }.id(tab)
                .transition(.asymmetric(insertion: .offset(x: direction*18).combined(with: .opacity), removal: .opacity))
                }.frame(maxWidth:.infinity,maxHeight:.infinity)
                .safeAreaInset(edge: .bottom,spacing: 0) {
                    Dock(tab: tab) { next in
                        direction = next > tab ? 1 : -1
                        withAnimation(reduce ? nil : .easeOut(duration: 0.24)) { tab = next }
                    }
                }
            } else { WelcomeView() }
        }.tint(.tguBlue)
    }
}

private struct Dock: View {
    let tab: Int
    let select: (Int) -> Void
    @Environment(\.accessibilityReduceMotion) var reduce
    let labels = ["课程","日程","学习","生活","我的"]

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width / 5
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 20)
                    .fill(LinearGradient(colors: [.white.opacity(0.98),.white.opacity(0.62)], startPoint: .top,endPoint: .bottom))
                    .frame(width: min(70,width),height: 54)
                    .shadow(color: Color(rgb: 0x2f6bdd).opacity(0.22),radius: 3,y: 1.5)
                    .offset(x: (width-min(70,width))/2 + CGFloat(tab)*width)
                    .animation(reduce ? nil : .timingCurve(0.22,1.28,0.36,1,duration: 0.42), value: tab)
                HStack(spacing: 0) {
                    ForEach(0..<5) { i in
                        Button { select(i) } label: {
                            HStack(spacing: 5) {
                                DockIcon(index:i).stroke(style: StrokeStyle(lineWidth:1.7,lineCap:.round,lineJoin:.round)).frame(width:22,height:22)
                                Text(labels[i]).font(.system(size: 11.5,weight: tab == i ? .bold : .regular))
                                    .lineLimit(1).minimumScaleFactor(0.75)
                            }.foregroundColor(tab == i ? .tguBlue : .tguSub)
                                .frame(width: width,height: 64).contentShape(Rectangle())
                        }.buttonStyle(.plain).accessibilityAddTraits(i == tab ? .isSelected : [])
                    }
                }
            }.background(LinearGradient(colors: [.white.opacity(0.97),Color(rgb: 0xf4f6fa).opacity(0.90)],startPoint: .top,endPoint: .bottom))
                .cornerRadius(26).overlay(RoundedRectangle(cornerRadius: 26).stroke(Color.black.opacity(0.07)))
        }.frame(height: 64).padding(.horizontal,10).padding(.vertical,6)
    }
}
