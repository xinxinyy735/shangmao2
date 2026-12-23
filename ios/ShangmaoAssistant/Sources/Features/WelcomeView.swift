import SwiftUI

struct WelcomeView: View {
    @AppStorage("onboarding2171") var ready = false
    @AppStorage("nick") var nick = ""
    @State private var login = false
    @State private var setup = false
    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                Image(uiImage:UIImage(named:"school_crest") ?? UIImage()).resizable().scaledToFit().frame(width:94,height:94)
                Text("欢迎使用商贸助手").font(.largeTitle.bold()).minimumScaleFactor(0.75)
                Text("江苏商贸职业学院 · 校园生活一站管理").font(.subheadline).foregroundColor(.secondary)
                TguCard {
                    VStack(alignment:.leading,spacing:16) {
                        Label("课表与上课进度",systemImage:"calendar")
                        Label("成绩、考试与学习通",systemImage:"graduationcap")
                        Label("一卡通、洗衣与取件",systemImage:"square.grid.2x2")
                    }.font(.body.weight(.medium)).labelStyle(.titleAndIcon)
                }
                TextField("欢迎同学，写下你的名字",text: $nick).padding(16).background(Color.tguCard).cornerRadius(14)
                Button {
                    nick = nick.trimmingCharacters(in: .whitespacesAndNewlines)
                    setup = true
                } label: {
                    Text("开始设置 →").bold().foregroundColor(.white).frame(maxWidth:.infinity,minHeight:46).background(Color.tguBlue).cornerRadius(14)
                }.disabled(nick.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button("先进入首页") { ready = true }.font(.system(size:14))
            }.padding(24).padding(.top,32)
        }
        .fullScreenCover(isPresented:$setup,onDismiss:{ login = true }) {
            SettingsView(initialSetup:true).interactiveDismissDisabled()
        }
        .fullScreenCover(isPresented:$login,onDismiss:{ ready = true }) { LoginScreen() }
    }
}
