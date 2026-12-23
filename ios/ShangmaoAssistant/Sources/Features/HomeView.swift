import SwiftUI
import ShangmaoCore

struct HomeView:View {
    @Binding var tab:Int
    @EnvironmentObject var model:AppModel
    @AppStorage("nick") var nick = ""
    @AppStorage("termLabel") var term = "2026-2027学年 第1学期"
    @AppStorage("gradeBook.v1") private var grades = Data()
    @State private var route:Route?
    @State private var selected:Course?
    private enum Route:String,Identifiable {
        case login,settings,grades,cx,agenda
        var id:String { rawValue }
    }
    private var point:String {
        let items = (try? JSONDecoder().decode([GradeBook.Entry].self,from:grades)) ?? []
        let sum = items.reduce(0.0) { $0+$1.credit }
        return sum>0 ? String(format:"%.2f",items.reduce(0.0) { $0+$1.credit*$1.point }/sum) : "—"
    }
    var body:some View {
        let today = model.day.courses(model.courses)
        let hour = AppModel.calendar.component(.hour,from:Date())
        let greeting = hour < 6 ? "夜深了" : hour < 12 ? "早上好" : hour < 18 ? "下午好" : "晚上好"
        ScrollView {
            VStack(alignment:.leading,spacing:16) {
                HStack {
                    Text("商贸助手").font(.largeTitle.bold())
                    Spacer()
                    Button { route = .login } label: { Image(systemName:"arrow.triangle.2.circlepath").frame(width:40,height:44) }.accessibilityLabel("同步课表")
                    Button { route = .settings } label: { Image(systemName:"gearshape").frame(width:40,height:44) }.accessibilityLabel("设置")
                }
                VStack(alignment:.leading,spacing:4) {
                    Text(greeting + (nick.isEmpty ? "" : "，"+nick)).font(.title3.bold())
                    Text(AppModel.dayLabel+" · "+(model.day.week.map { "第 \($0) 周" } ?? "学期外")).font(.subheadline).foregroundColor(.secondary)
                }
                Button { tab = 1 } label: { TodayCard(school:model.day,courses:model.courses) }.buttonStyle(.plain)
                HStack(spacing:9) {
                    metric("平均绩点",point,"graduationcap.fill",.orange) { route = .grades }
                    metric("今日课程","\(today.count) 节","calendar",.blue) { route = .agenda }
                    metric("本周课程","\(model.courses.filter { $0.active(in:model.week) }.count) 节","books.vertical.fill",.teal) { tab = 1 }
                }
                if !today.isEmpty {
                    Text("今日课程").font(.headline)
                    TguCard {
                        VStack(spacing:12) {
                            ForEach(today) { course in
                                Button { selected = course } label: {
                                    HStack {
                                        Capsule().fill(course.tint(false)).frame(width:4,height:40)
                                        VStack(alignment:.leading,spacing:4) {
                                            Text(course.name).font(.body.bold())
                                            Text(course.room).font(.caption).foregroundColor(.secondary)
                                        }
                                        Spacer()
                                        if model.day.live(course) { NishiStatusPill(text:"上课中",tint:.green) }
                                        Text(SchoolPeriods.timeRange(course)).font(.caption.monospacedDigit())
                                    }.contentShape(Rectangle())
                                }.buttonStyle(.plain)
                            }
                        }
                    }
                }
                Text("快捷入口").font(.headline)
                Button { route = .cx } label: { TguCard { TguRow(icon:"📚",title:"学习通",sub:"我的课程、章节与通知") } }.buttonStyle(.plain)
                Button { tab = 3 } label: { TguCard { TguRow(icon:"📦",title:"校园服务",sub:"一卡通、报修、洗衣与快递取件") } }.buttonStyle(.plain)
            }.padding(16)
        }.sheet(item:$selected) { CourseEditor(course:$0) }
        .sheet(item:$route) { target in
            switch target {
            case .settings: SettingsView()
            case .login: LoginScreen(syncOnOpen:true)
            case .grades: GradeBook()
            case .cx: CxStudyView()
            case .agenda: AgendaView().background(Color.tguBg.ignoresSafeArea())
            }
        }
    }
    private func metric(_ title:String,_ value:String,_ icon:String,_ tint:Color,_ tap:@escaping () -> Void) -> some View {
        Button(action:tap) {
            VStack(alignment:.leading,spacing:10) {
                NishiIconBadge(systemName:icon,tint:tint,size:28)
                Text(value).font(.title3.bold().monospacedDigit())
                Text(title).font(.caption).foregroundColor(.secondary)
            }.lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth:.infinity,alignment:.leading)
                .padding(12).background(Color.tguCard).cornerRadius(16)
        }.buttonStyle(.plain)
    }
}
