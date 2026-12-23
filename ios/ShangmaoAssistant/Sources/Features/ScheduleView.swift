import SwiftUI
import ShangmaoCore

struct ScheduleView: View {
    @EnvironmentObject var model: AppModel
    @AppStorage("nick") var nick = ""
    @AppStorage("termLabel") var term = "2026-2027学年 第1学期"
    @AppStorage("lastSync") var sync = ""
    @State private var arranging = false
    @State private var search = false
    @State private var login = false
    @State private var settings = false
    @State private var query = ""
    @State private var selected: Course?
    @State private var draft: Course?
    @State private var selection: Course?
    private var week: Int { model.displayedWeek }
    private var page: Binding<Int> {
        Binding(get:{ week }, set:{ model.previewWeek = $0 })
    }
    private func turn(_ target:Int) {
        guard (1...AppModel.total).contains(target) else { return }
        selection = nil
        withAnimation(.easeOut(duration:0.26)) { model.previewWeek = target }
    }
    private var greeting: String {
        let hour = AppModel.calendar.component(.hour, from: Date())
        return (5..<9).contains(hour) ? "早上好" : hour < 11 ? "上午好" : hour < 13 ? "中午好" : hour < 18 ? "下午好" : "晚上好"
    }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 8) {
                    Text("🍃").font(.system(size: 24))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(greeting)，\(nick)同学").font(.system(size: 25,weight: .bold)).lineLimit(1).minimumScaleFactor(0.64)
                        Text("\(AppModel.dayLabel) · 南通市").font(.system(size: 12.5)).foregroundColor(.tguSub)
                    }
                    Spacer(minLength:4)
                    Button { settings = true } label: {
                        Label("设置",systemImage:"gearshape").font(.system(size:14)).foregroundColor(.tguBlue).frame(minHeight:44)
                    }.fixedSize()
                }.padding(.bottom,14)
                TodayCard(school:model.day,courses:model.courses).padding(.bottom,16)
                HStack(spacing: 7) {
                    Button { turn(model.week) } label: {
                        Text("第 \(week) 周" + (week == model.week ? "" : " ↩")).font(.system(size:15,weight:.bold)).fixedSize()
                    }.accessibilityLabel("第 \(week) 周，返回本周")
                    Text(term).font(.system(size: 11.5)).foregroundColor(.tguSub).lineLimit(2).minimumScaleFactor(0.7)
                    Spacer(minLength: 0)
                    control("⌕","搜索课程") { search = true }
                    control(arranging ? "✓" : "＋","排课") { arranging.toggle() }
                    control("‹","上一周") { turn(week-1) }
                    control("›","下一周") { turn(week+1) }
                }
                if arranging {
                    Text("在网格上按住往上下拖，圈出节次；松手后填课程名").font(.system(size: 11.5)).padding(.top,6)
                }
                Button { login = true } label: {
                    Text("⟳ " + (sync.isEmpty ? "同步课表" : sync)).font(.system(size: 11.5,weight: .bold))
                        .padding(.horizontal,10).padding(.vertical,5).background(Color.tguBlueSoft).cornerRadius(9)
                }.frame(maxWidth: .infinity,alignment: .trailing).padding(.top,6)
                if arranging {
                    weekGrid(week).frame(height:840)
                } else {
                    TabView(selection:page) {
                        ForEach(1...AppModel.total,id: \.self) { number in
                            weekGrid(number).tag(number)
                        }
                    }.tabViewStyle(.page(indexDisplayMode:.never)).frame(height:840)
                }
            }.padding(.horizontal,18).padding(.top,22).padding(.bottom,30)
        }.foregroundColor(.tguInk)
        .sheet(item: $selected) { CourseEditor(course: $0) }
        .sheet(item: $draft) { CourseEditor(course: $0) }
        .sheet(isPresented:$settings) { SettingsView() }
        .sheet(isPresented: $login) { LoginScreen(syncOnOpen:true) }
        .sheet(isPresented: $search) {
            NavigationView {
                List(model.courses.filter { query.isEmpty || [$0.name,$0.teacher,$0.room].joined().localizedCaseInsensitiveContains(query) }) { c in
                    NavigationLink(destination: CourseEditor(course: c)) { Text("\(c.name) · 周\(c.day) · \(c.room)") }
                }.navigationTitle("搜索课程").searchable(text: $query)
            }.navigationViewStyle(.stack)
        }
    }
    private func control(_ title: String,_ label: String,action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).font(.system(size:16)).foregroundColor(.tguInk).frame(width:34,height:34).background(Color.white).cornerRadius(14).overlay(RoundedRectangle(cornerRadius:14).stroke(Color(rgb:0xe0e0e0)))
        }.accessibilityLabel(label)
    }
    private func period(_ y: CGFloat) -> Int { max(1,min(13,1+Int((y-52)/60))) }
    private func weekGrid(_ week:Int) -> some View {
        GeometryReader { proxy in
            let w = max(1,(proxy.size.width-34)/7)
            ZStack(alignment: .topLeading) {
                grid(w,week:week)
                ForEach(Array(model.courses.filter { $0.active(in:week) }.enumerated()),id: \.offset) { _, course in
                    cell(course,w).onTapGesture { selected = course }
                }
                if arranging {
                    if let c = selection { cell(c,w) }
                    Rectangle().fill(Color.clear).contentShape(Rectangle())
                        .gesture(DragGesture(minimumDistance: 0).onChanged { event in
                            guard event.startLocation.y >= 52, event.startLocation.x >= 34 else { return }
                            let day = min(7,1+Int((event.startLocation.x-34)/w))
                            let a = period(event.startLocation.y), b = period(event.location.y)
                            selection = Course(name: "",teacher: "",room: "",day: day,start: min(a,b),end: max(a,b),ranges: [[week,week]])
                        }.onEnded { _ in
                            draft = selection
                            selection = nil
                            arranging = false
                        })
                }
            }.frame(width: proxy.size.width,height: 832,alignment: .topLeading)
        }
    }
    private func grid(_ w: CGFloat,week:Int) -> some View {
        HStack(alignment: .top,spacing: 0) {
            VStack(spacing: 0) {
                VStack(alignment:.leading,spacing:0) {
                    let month = AppModel.calendar.component(.month,from:AppModel.date(week:week,day:1))
                    Text("\(month)").font(.system(size:17,weight:.bold)).foregroundColor(.tguInk)
                    Text(["JAN","FEB","MAR","APR","MAY","JUN","JUL","AUG","SEP","OCT","NOV","DEC"][month-1])
                        .font(.system(size:8.5))
                }.frame(height:52)
                ForEach(SchoolPeriods.winter,id: \.index) { item in
                    VStack(spacing: 2) {
                        Text("\(item.index)").font(.system(size: 12,weight: .bold))
                        Text(item.start).font(.system(size: 8.5))
                        Text(item.end).font(.system(size: 8.5))
                    }.frame(height: 60)
                }
            }.frame(width: 34)
            ForEach(1...7,id: \.self) { day in
                let date = AppModel.date(week: week,day: day)
                let today = AppModel.calendar.isDateInToday(date)
                VStack(spacing: 0) {
                    VStack(spacing: 3) {
                        Text(today ? "今" : ["一","二","三","四","五","六","日"][day-1]).font(.system(size: 10.5))
                        Text("\(AppModel.calendar.component(.day,from: date))").font(.system(size: 13,weight: .bold))
                    }.frame(height: 52).foregroundColor(today ? .tguRed : .tguInk)
                    ForEach(0..<13) { _ in
                        Rectangle().stroke(Color.black.opacity(0.055),lineWidth: 0.5).frame(width: w,height: 60)
                    }
                }.background(today ? Color.tguBlue.opacity(0.04) : .clear)
            }
        }.foregroundColor(.tguSub)
    }
    private func cell(_ c: Course,_ w: CGFloat) -> some View {
        let span = max(1,c.end-c.start+1)
        return VStack(spacing: 2) {
            Text(c.name.isEmpty ? "\(c.start)-\(c.end)" : c.name)
                .font(.system(size: span == 1 ? 10.6 : 12,weight: .bold))
                .lineLimit(span == 1 ? 4 : 6).minimumScaleFactor(0.68).multilineTextAlignment(.center)
            if span > 1 {
                Spacer(minLength: 0)
                VStack(spacing: 1) {
                    if !c.teacher.isEmpty { Text(c.teacher) }
                    if !c.room.isEmpty { Text(c.room) }
                }.font(.system(size: 9.4)).lineLimit(1).minimumScaleFactor(0.65)
                    .frame(maxWidth: .infinity).padding(.vertical,2).background(Color.white.opacity(0.5)).cornerRadius(6)
            }
        }.padding(3).frame(width: max(1,w-3),height: CGFloat(span*60-4),alignment: .top)
            .foregroundColor(c.tint(false)).background(c.tint(true)).cornerRadius(11)
            .offset(x: 35.5+CGFloat(c.day-1)*w,y: 54+CGFloat(c.start-1)*60)
    }
}

extension Course {
    func tint(_ fill: Bool) -> Color {
        let hash = name.utf16.reduce(Int32(0)) { ($0 &* 31) &+ Int32($1) }
        let hues: [Double] = [0,25,50,85,130,165,195,225,265,300,330,355]
        let h = hues[Int(hash.magnitude)%12]/360
        let l = fill ? 0.90 : 0.36
        let v = l + (fill ? 0.68 : 0.52)*min(l,1-l)
        return Color(hue: h,saturation: 2*(1-l/v),brightness: v)
    }
}

extension AppModel {
    static var dayLabel: String {
        todayText() + " 周" + ["一","二","三","四","五","六","日"][todayWeekday()-1]
    }
    static var total: Int { min(52,max(1,Int(UserDefaults.standard.string(forKey:"termWeeks") ?? "") ?? 18)) }
}

struct TodayCard: View {
    let school: TeachingDay
    let courses: [Course]
    var body: some View {
        let day = school.weekday
        let today = school.courses(courses)
        let now = school.minute
        let next = today.first { SchoolPeriods.minutes(SchoolPeriods.winter[$0.end-1].end) > now }
        let start = next.map { SchoolPeriods.minutes(SchoolPeriods.winter[$0.start-1].start) } ?? 0
        let end = next.map { SchoolPeriods.minutes(SchoolPeriods.winter[$0.end-1].end) } ?? 0
        let gap = start-now
        let tag = next == nil ? "今天" : gap <= 0 ? "上课中" : gap <= 45 ? "马上上课" : "下一节课"
        let ahead = courses.filter { $0.day > day && $0.active(in:school.week ?? -1) }.sorted { ($0.day,$0.start) < ($1.day,$1.start) }.first
        let remaining = gap <= 0 ? "还剩 \(end-now) 分钟" : gap >= 60 ? "还有 \(gap/60) 小时 \(gap%60) 分" : "还有 \(gap) 分钟"
        return TguCard {
            VStack(alignment: .leading,spacing: 4) {
                HStack(spacing: 8) {
                    Text(tag).padding(5).background(Color.tguBlueSoft).cornerRadius(8)
                    Text("今天 \(today.count) 节").foregroundColor(.tguSub)
                    Spacer()
                    Text(next == nil ? (today.isEmpty ? "没有课" : "已上完") : remaining).bold()
                }.font(.system(size: 12)).foregroundColor(.tguBlue)
                Text(next?.name ?? (today.isEmpty ? "今天没有课" : "今天的课都上完了")).font(.system(size: 17,weight: .bold)).padding(.top,5)
                Text(next.map { [$0.teacher,$0.room].filter { !$0.isEmpty }.joined(separator:" · ") } ?? ahead.map { "周\($0.day) \($0.name)" } ?? "本周暂无后续课程")
                    .font(.system(size: 12.5)).foregroundColor(.tguSub)
            }
        }
    }
}
