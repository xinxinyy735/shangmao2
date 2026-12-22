import SwiftUI

struct WelcomeView: View {
    @AppStorage("onboarding2171") var ready = false
    @AppStorage("nick") var nick = ""
    @State private var login = false
    @State private var setup = false
    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                Image(uiImage: UIImage(named:"school_crest") ?? UIImage()).resizable().scaledToFit().frame(width: 92,height: 92)
                Text("欢迎使用商贸助手").font(.system(size: 23,weight: .bold))
                Text("先给自己起个名字，首页会用它跟你打招呼").font(.system(size: 13.5)).foregroundColor(.tguSub)
                TextField("欢迎同学，写下你的名字",text: $nick).padding(16).background(Color.white).cornerRadius(14)
                Button {
                    nick = nick.trimmingCharacters(in: .whitespacesAndNewlines)
                    setup = true
                } label: {
                    Text("下一步 · 学期设置").bold().foregroundColor(.white).frame(maxWidth:.infinity,minHeight:46).background(Color.tguBlue).cornerRadius(14)
                }.disabled(nick.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button("先进入首页") { ready = true }.font(.system(size:14))
            }.padding(24).padding(.top,64)
        }
        .fullScreenCover(isPresented:$setup,onDismiss:{ login = true }) {
            SettingsView(initialSetup:true).interactiveDismissDisabled()
        }
        .fullScreenCover(isPresented:$login,onDismiss:{ ready = true }) { LoginScreen() }
    }
}
