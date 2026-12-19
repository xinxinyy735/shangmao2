import SwiftUI

struct WelcomeView: View {
    @AppStorage("welcomeDone") private var welcomeDone = false
    @AppStorage("nick") private var nick = ""
    @State private var name = ""

    var body: some View {
        ZStack {
            Color.tguBg.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 10) {
                Text("👋").font(.system(size: 44))
                Text("欢迎使用商贸助手")
                    .font(.system(size: 26, weight: .heavy))
                    .foregroundColor(.tguInk)
                Text("先给自己起个名字，首页会用它跟你打招呼")
                    .font(.system(size: 15))
                    .foregroundColor(.tguSub)
                TextField("欢迎同学，写下你的名字", text: $name)
                    .textFieldStyle(.roundedBorder)
                    .padding(.top, 8)
                Button {
                    let v = name.trimmingCharacters(in: .whitespaces)
                    nick = v.isEmpty ? "同学" : v
                    welcomeDone = true
                } label: {
                    Text("开始使用")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(Color.tguBlue)
                        .cornerRadius(14)
                }
                .buttonStyle(.plain)
                .padding(.top, 6)
                Spacer()
            }
            .padding(24)
        }
    }
}
