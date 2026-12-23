import SwiftUI
import PhotosUI
import ShangmaoCore

private struct RepairFailure: LocalizedError {
    let text:String
    var errorDescription:String? { text }
    init(_ message:String) { text = message }
}

private struct RepairSession {
    let api:PortalApi
    let user:String
    let reference:String
    let phone:String
    let types:[RepairOption]
    let areas:[RepairOption]

    static let base = "/xsfw/sys/ssbxapp/modules/"
    static func load() throws -> Self {
        let creds = Creds()
        let user = creds.user(realm:.portal)
        let api = try PortalApi.signedInPortal(user:user,pass:creds.pass(realm:.portal))
        api.prepareRepair()
        func get(_ name:String) -> Any? {
            api.xgPost(base + "repairApply/" + name + ".do?enlink-vpn","data=%7B%7D")["data"]
        }
        let number = get("getInitBxbm") as? [String:Any]
        let reference = CampusValue.text(number?["BXBM"])
        guard !reference.isEmpty else { throw RepairFailure("未获取到报修编码，请重新登录融合门户后重试。") }
        let info = get("getCurUserPhone") as? [String:Any]
        let owner = CampusValue.text(info?["XGH"])
        guard owner.isEmpty || owner == user else { throw RepairFailure("报修身份不一致，请重新登录。") }
        let areaRows = get("getStudentCanRepairArea") as? [[String:Any]] ?? []
        let areas = RepairOption.leaves(areaRows,areas:true)
        let tree = api.xgPost("/xsfw/code/64bfd69f-dc69-413d-b2de-33b99c8861f9.do?enlink-vpn","data=%7B%7D")
        let datas = tree["datas"] as? [String:Any]
        let code = datas?["code"] as? [String:Any]
        let types = RepairOption.leaves(code?["rows"] as? [[String:Any]] ?? [])
        guard !areas.isEmpty, !types.isEmpty else { throw RepairFailure("学校未返回可选的报修类型或区域，请刷新。") }
        return Self(api:api,user:user,reference:reference,phone:CampusValue.text(info?["SJH"]),types:types,areas:areas)
    }

    func submit(_ values:[String:String], images:[Data]) throws -> String {
        func checkAccount() throws {
            guard user == Creds().user(realm:.portal) else { throw RepairFailure("账号已变更，请重新打开报修。") }
        }
        try checkAccount()
        let flag = api.xgPost(Self.base + "repairApply/getssbxpjkgInfo.do?enlink-vpn","data=%7B%7D")["data"] as? [String:Any]
        let gate = CampusValue.text(flag?["PJKG"])
        guard ["0","1"].contains(gate) else { throw RepairFailure("未能检查报修规则，请稍后重试。") }
        if gate == "1" {
            let result = api.xgPost(Self.base + "bxjl/bxjlcxbg.do?enlink-vpn",
                "BXR=" + TimetableParser.queryValue(user) + "&BXZT=4&pageSize=50&pageNumber=1")
            let data = result["datas"] as? [String:Any]
            let page = data?["bxjlcxbg"] as? [String:Any]
            guard let rows = page?["rows"] as? [[String:Any]] else { throw RepairFailure("未能检查待评价工单，请稍后重试。") }
            if rows.contains(where:{ CampusValue.text($0["BXZT"]) == "4" }) {
                throw RepairFailure("有已完成的报修尚未评价，请先完成评价。")
            }
        }
        try checkAccount()
        guard let token = api.uploadRepair(images,reference:reference) else {
            throw RepairFailure("学校没有返回有效的照片附件编号，报修未提交。请稍后重试。")
        }
        var form = values
        form["GZTP"] = token
        form["BXBM"] = reference
        form["BXR"] = user
        let data = try JSONSerialization.data(withJSONObject:form)
        try checkAccount()
        let result = api.xgPost(Self.base + "repairApply/repairApplyAdd.do?enlink-vpn",
                                "data=" + TimetableParser.queryValue(String(decoding:data,as:UTF8.self)))
        let code = CampusValue.text(result["code"])
        if code == "0" { return "报修已提交，可在「报修进度」查看。" }
        if code.isEmpty { return "提交结果未确认，请先查看「报修进度」，避免重复提交。" }
        let msg = CampusValue.text(result["msg"])
        throw RepairFailure(msg.isEmpty ? "学校未受理本次申请，请核对内容。" : String(msg.prefix(160)))
    }
}

struct RepairApplyView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var session:RepairSession?
    @State private var phone = ""
    @State private var type = ""
    @State private var area = ""
    @State private var place = ""
    @State private var detail = ""
    @State private var note = ""
    @State private var message = ""
    @State private var photos:[Data] = []
    @State private var picking = false
    @State private var confirm = false
    @State private var busy = false
    @State private var finished = false
    @State private var showError = false

    private var typeName:String { session?.types.first { $0.id == type }?.title ?? "" }
    private var areaName:String { session?.areas.first { $0.id == area }?.title ?? "" }
    private func trim(_ text:String) -> String { text.trimmingCharacters(in:.whitespacesAndNewlines) }
    var body: some View {
        NavigationView {
            Form {
                if finished {
                    Section { Text(message); Button("返回生活页") { dismiss() } }
                } else if let form = session {
                    Section("报修信息") {
                        TextField("联系手机号",text:$phone).keyboardType(.phonePad)
                        Picker("报修类型",selection:$type) {
                            Text("请选择").tag("")
                            ForEach(form.types) { Text($0.title).tag($0.id) }
                        }
                        Picker("报修区域",selection:$area) {
                            Text("请选择").tag("")
                            ForEach(form.areas) { Text($0.title).tag($0.id) }
                        }
                        TextField(typeName.contains("信息化类维修") ? "详细地点（选填）" : "楼栋、门牌号及具体位置",text:$place)
                    }
                    Section("问题描述 · 请注明损坏物品和数量") {
                        TextEditor(text:$detail).frame(minHeight:84)
                        TextField("备注（选填）",text:$note)
                    }
                    Section("故障照片 · 必填，最多 3 张") {
                        HStack {
                            ForEach(photos.indices,id:\.self) { i in
                                if let image = UIImage(data:photos[i]) {
                                    Image(uiImage:image).resizable().scaledToFill().frame(width:70,height:70).clipped().cornerRadius(10)
                                }
                            }
                        }
                        Button(photos.isEmpty ? "选择照片" : "重新选择照片") { picking = true }
                    }
                    Button("提交报修") {
                        if let error = RepairApplication.validation(phone:trim(phone),type:typeName,area:areaName,
                            place:trim(place),detail:trim(detail),note:trim(note),photos:photos.count) {
                            message = error
                            showError = true
                        } else { confirm = true }
                    }.frame(maxWidth:.infinity)
                } else if !busy {
                    Text(message)
                    Button("重新加载",action:load)
                }
            }
            .disabled(busy)
            .overlay { if busy { ProgressView(session == nil ? "正在加载报修表单…" : "正在处理，请稍候…").padding().background(.regularMaterial).cornerRadius(16) } }
            .navigationTitle("申请报修").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement:.cancellationAction) { Button("关闭") { dismiss() }.disabled(busy && session != nil) } }
            .alert("确认提交报修？",isPresented:$confirm) {
                Button("确认提交",action:submit)
                Button("取消",role:.cancel) {}
            } message: { Text("\(typeName)\n\(areaName) \(place)\n\(phone) · \(photos.count) 张照片") }
            .alert("申请报修",isPresented:$showError) { Button("好") {} } message: { Text(message) }
            .sheet(isPresented:$picking) {
                RepairPhotos { photos in
                    picking = false
                    if let photos = photos {
                        if photos.isEmpty { message = "照片读取失败，请重新选择。"; showError = true }
                        else { self.photos = photos }
                    }
                }
            }
        }.navigationViewStyle(.stack).interactiveDismissDisabled(busy && session != nil)
        .onAppear { if session == nil { load() } }
    }

    private func load() {
        guard !busy else { return }
        busy = true
        DispatchQueue.global(qos:.userInitiated).async {
            let result = Result { try RepairSession.load() }
            DispatchQueue.main.async {
                busy = false
                switch result {
                case .success(let form): session = form; phone = form.phone
                case .failure(let error): message = error.localizedDescription
                }
            }
        }
    }

    private func submit() {
        guard !busy, !finished, let form = session else { return }
        busy = true
        let values = ["SJH":trim(phone),"XMDM":type,"QYDM":area,"GZDD":trim(place),"GZMS":trim(detail),
                      "BZ":trim(note),"BXXN":"","BXZT":"","SJLY":""]
        let images = photos
        DispatchQueue.global(qos:.userInitiated).async {
            let result = Result { try form.submit(values,images:images) }
            DispatchQueue.main.async {
                busy = false
                switch result {
                case .success(let text): message = text; finished = true; photos = []
                case .failure(let error): message = error.localizedDescription; showError = true
                }
            }
        }
    }
}

private struct RepairPhotos: UIViewControllerRepresentable {
    let completion: ([Data]?) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(completion) }
    func makeUIViewController(context:Context) -> PHPickerViewController {
        var config = PHPickerConfiguration()
        config.filter = .images
        config.selectionLimit = 3
        let picker = PHPickerViewController(configuration:config)
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ controller:PHPickerViewController,context:Context) {}
    final class Coordinator: NSObject, PHPickerViewControllerDelegate {
        let done:([Data]?) -> Void
        init(_ done:@escaping ([Data]?) -> Void) { self.done = done }
        func picker(_ picker:PHPickerViewController,didFinishPicking results:[PHPickerResult]) {
            if results.isEmpty { done(nil); return }
            picker.view.isUserInteractionEnabled = false
            read(results[...],[])
        }
        func read(_ rest:ArraySlice<PHPickerResult>,_ images:[Data]) {
            guard let first = rest.first else { done(images); return }
            first.itemProvider.loadObject(ofClass:UIImage.self) { object,_ in
                let bytes = (object as? UIImage)?.preparingThumbnail(of:CGSize(width:1920,height:1920))?.jpegData(compressionQuality:0.83)
                DispatchQueue.main.async {
                    guard let data = bytes, data.count <= 5242880 else { self.done([]); return }
                    self.read(rest.dropFirst(),images + [data])
                }
            }
        }
    }
}
