import SwiftUI
import CoreImage
import ShangmaoCore

struct CampusCardView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    var startWithPayment = false
    @State private var presenting = false
    @State private var cardClient: (owner:String, api:PortalApi)?
    @State private var busy = false
    @State private var message = ""
    @State private var code = ""
    @State private var requestID = UUID()

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing:18) {
                    if busy { ProgressView(presenting ? "正在获取付款码…" : "正在查询一卡通…") }
                    if !code.isEmpty && phase == .active {
                        if let qr = image("CIQRCodeGenerator") {
                            Image(uiImage:qr).interpolation(.none).resizable().scaledToFit()
                                .frame(maxWidth:270).padding(20).background(Color.white)
                        } else { Text("二维码生成失败，请刷新") }
                        if let bar = image("CICode128BarcodeGenerator") {
                            Image(uiImage:bar).interpolation(.none).resizable().frame(height:76)
                                .padding(12).background(Color.white)
                        }
                        Text("仅向收款设备出示，请勿截图或转发").font(.footnote).foregroundColor(.secondary)
                    }
                    if !message.isEmpty {
                        Text(message).frame(maxWidth:.infinity,alignment:.leading).lineSpacing(6)
                    }
                    Button(presenting ? "刷新付款码" : "出示付款码") { load(true) }
                        .buttonStyle(.borderedProminent).disabled(busy)
                    Button(presenting ? "返回消费记录" : "刷新消费记录") { load(false) }.disabled(busy)
                }.padding(22)
            }.navigationTitle(presenting ? "一卡通付款码" : "一卡通")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("关闭") { dismiss() } }
        }.navigationViewStyle(.stack)
        .onAppear { load(startWithPayment) }
        .onDisappear { cardClient = nil; requestID = UUID(); code = "" }
        .onChange(of:phase) { state in
            if state == .background { cardClient = nil }
            if state != .active && presenting {
                requestID = UUID()
                code = ""
                busy = false
                message = "付款码已隐藏，请刷新。"
            }
        }
    }

    private func image(_ type:String) -> UIImage? {
        guard let filter = CIFilter(name:type) else { return nil }
        filter.setValue(Data(code.utf8),forKey:"inputMessage")
        if type == "CIQRCodeGenerator" { filter.setValue("M",forKey:"inputCorrectionLevel") }
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by:CGAffineTransform(scaleX:8,y:8))
        guard let result = CIContext().createCGImage(scaled,from:scaled.extent) else { return nil }
        return UIImage(cgImage:result)
    }

    private func load(_ payment:Bool) {
        let id = UUID()
        requestID = id
        presenting = payment
        message = ""
        code = ""
        busy = true
        let creds = Creds()
        let user = creds.user(realm:.portal), pass = creds.pass(realm:.portal)
        guard !user.isEmpty, !pass.isEmpty else {
            busy = false
            message = "请先在「我的」登录教务账号。"
            return
        }
        let existing = cardClient?.owner == user ? cardClient?.api : nil
        cardClient = nil
        DispatchQueue.global(qos:.userInitiated).async {
            let result: (String,String)
            let client: PortalApi?
            do {
                let api = try existing ?? PortalApi.signedInPortal(user:user, pass:pass)
                if payment { result = (try api.oneBarcode(),"") }
                else { result = ("",Self.summary(api,user:user)) }
                client = api.cardReady ? api : nil
            } catch {
                result = ("",error.localizedDescription)
                client = nil
            }
            DispatchQueue.main.async {
                guard id == requestID else { return }
                busy = false
                guard Creds().user(realm:.portal) == user else {
                    code = ""
                    message = "当前账号已变更，请重新打开一卡通。"
                    return
                }
                if let client = client, phase == .active { cardClient = (owner:user,api:client) }
                message = result.1
                code = result.0
                if !code.isEmpty {
                    DispatchQueue.main.asyncAfter(deadline:.now()+60) {
                        guard id == requestID else { return }
                        code = ""
                        message = "为保护付款码，已停止展示。请刷新获取新码。"
                    }
                }
            }
        }
    }

    private static func summary(_ api:PortalApi,user:String) -> String {
        let cal = AppModel.calendar
        guard let interval = cal.dateInterval(of:.month,for:Date()) else { return "日期读取失败" }
        let fmt = DateFormatter()
        fmt.timeZone = cal.timeZone
        fmt.dateFormat = "yyyy-MM-dd"
        let sum = api.onecardSummary(from:fmt.string(from:interval.start),to:fmt.string(from:interval.end.addingTimeInterval(-1)))
        guard sum["available"] as? Bool == true else {
            let reason = sum["failure"] as? String ?? "未获取到消费记录，可刷新或单独查询付款码。"
            if let amount = api.portalCardBalance(user:user) {
                return "我的校园卡余额 \(amount)（融合门户）\n\n" + reason
            }
            return reason
        }
        let records = sum["records"] as? [[String:Any]] ?? []
        func money(_ input:Any?) -> String {
            guard let amount = CampusValue.amount(input) else { return "—" }
            return String(format:"%.2f 元",amount/100)
        }
        var lines = ["本月收入 \(money(sum["income"])) · 支出 \(money(sum["expenses"]))"]
        if let first = records.first { lines.append("最近余额 \(money(first["cardBalance"]))") }
        for row in records.prefix(6) {
            lines.append([CampusValue.text(row["jndatetimeStr"]),CampusValue.text(row["turnoverType"]),money(row["tranamt"]),CampusValue.text(row["resume"])].joined(separator:" "))
        }
        return lines.joined(separator:"\n\n")
    }
}
