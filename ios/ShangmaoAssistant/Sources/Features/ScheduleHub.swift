import SwiftUI
import ShangmaoCore

struct ScheduleHub: View {
    @State private var mode = UserDefaults.standard.bool(forKey:"previewAgenda") ? 1 : 0
    var body: some View {
        VStack(spacing:10) {
            Text("课表").font(.headline).padding(.top,10)
            Picker("视图",selection:$mode) {
                Text("周表").tag(0)
                Text("日程").tag(1)
                Text("月历").tag(2)
            }.pickerStyle(.segmented).padding(.horizontal,16)
            switch mode {
            case 1: AgendaView()
            case 2: MonthGrid()
            default: ScheduleView()
            }
        }
    }
}

private struct MonthGrid: View {
    @EnvironmentObject var model:AppModel
    @State private var date = Date()
    @State private var editing:Course?
    let cal = AppModel.calendar
    var first:Date { cal.dateInterval(of:.month,for:date)!.start }
    var leading:Int { (cal.component(.weekday,from:first)+5)%7 }
    func rows(_ date:Date) -> [Course] { AppModel.teachingDay(date).courses(model.courses) }
    var body:some View {
        ScrollView {
            VStack(spacing:14) {
                HStack {
                    Button { shift(-1) } label: { Image(systemName:"chevron.left").frame(width:44,height:44) }
                    Spacer()
                    Button("\(String(cal.component(.year,from:date))) 年 \(cal.component(.month,from:date)) 月") { date = Date() }.font(.headline)
                    Spacer()
                    Button { shift(1) } label: { Image(systemName:"chevron.right").frame(width:44,height:44) }
                }
                LazyVGrid(columns:Array(repeating:GridItem(.flexible(),spacing:3),count:7),spacing:6) {
                    ForEach(["一","二","三","四","五","六","日"],id:\.self) { Text($0).font(.caption).foregroundColor(.secondary) }
                    ForEach(0..<leading,id:\.self) { _ in Color.clear.frame(height:40) }
                    ForEach(1..<(1 + (cal.range(of:.day,in:.month,for:date)?.count ?? 0)),id:\.self) { n in
                        let day = cal.date(byAdding:.day,value:n-1,to:first)!
                        let active = cal.isDate(day,inSameDayAs:date)
                        Button { date = day } label: {
                            VStack(spacing:4) {
                                Text("\(n)").bold()
                                Circle().fill(rows(day).isEmpty ? Color.clear : active ? .white : .tguBlue).frame(width:5,height:5)
                            }.frame(maxWidth:.infinity,minHeight:42)
                                .foregroundColor(active ? .white : .tguInk)
                                .background(active ? Color.tguBlue : cal.isDateInToday(day) ? .tguBlueSoft : .tguCard).cornerRadius(10)
                        }
                    }
                }
                let dayList = rows(date)
                if dayList.isEmpty { Text("当天没有课程").foregroundColor(.secondary).padding() }
                ForEach(dayList) { c in
                    Button { editing = c } label: {
                        TguCard { TguRow(icon:"📚",title:c.name,sub:SchoolPeriods.timeRange(c)+" · "+c.room,life:true) }
                    }.buttonStyle(.plain)
                }
            }.padding(.horizontal,16)
        }.sheet(item:$editing) { CourseEditor(course:$0) }
    }
    func shift(_ n:Int) { date = cal.date(byAdding:.month,value:n,to:first) ?? date }
}
