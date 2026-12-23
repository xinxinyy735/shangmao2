import SwiftUI

struct RootView: View {
    @AppStorage("onboarding2171") private var ready = false
    #if targetEnvironment(simulator)
    @State private var tab = UserDefaults.standard.integer(forKey:"previewTab")
    #else
    @State private var tab = 0
    #endif
    @AppStorage("appearance") private var appearance = 0
    var body: some View {
        Group {
            if ready {
                #if targetEnvironment(simulator)
                if tab == 5 { SettingsView(initialSetup:true) } else { tabs }
                #else
                tabs
                #endif
            } else { WelcomeView().background(Color.tguBg.ignoresSafeArea()) }
        }.tint(.tguBlue)
        .preferredColorScheme(appearance == 0 ? nil : appearance == 1 ? .light : .dark)
    }

    private var tabs: some View {
        TabView(selection:$tab) {
            HomeView(tab:$tab).background(Color.tguBg.ignoresSafeArea())
                .tabItem { Label("首页",systemImage:"house") }.tag(0)
            ScheduleHub().background(Color.tguBg.ignoresSafeArea())
                .tabItem { Label("课表",systemImage:"calendar") }.tag(1)
            StudyView().background(Color.tguBg.ignoresSafeArea())
                .tabItem { Label("学习",systemImage:"graduationcap") }.tag(2)
            Group { if tab == 3 { LifeView() } else { Color.tguBg } }
                .tabItem { Label("服务",systemImage:"square.grid.2x2") }.tag(3)
            MeView().background(Color.tguBg.ignoresSafeArea())
                .tabItem { Label("我的",systemImage:"person") }.tag(4)
        }
    }
}
