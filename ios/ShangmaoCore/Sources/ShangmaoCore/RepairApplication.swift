import Foundation

public struct RepairOption: Identifiable {
    public let id: String
    public let title: String

    public static func leaves(_ rows: [[String:Any]], areas: Bool = false) -> [Self] {
        let key = areas ? "QYDM" : "id"
        let parent = areas ? "LS" : "pId"
        let name = areas ? "QYMC" : "name"
        var labels = [String:String]()
        var parents = [String:String]()
        for row in rows {
            let id = CampusValue.text(row[key])
            if !id.isEmpty {
                labels[id] = CampusValue.text(row[name])
                parents[id] = CampusValue.text(row[parent])
            }
        }
        let branches = Set(parents.values)
        var seen = Set<String>()
        return rows.compactMap { row in
            let id = CampusValue.text(row[key])
            guard !id.isEmpty, !branches.contains(id), !["1","true"].contains(CampusValue.text(row["isParent"])),
                  row["isParent"] as? Bool != true, CampusValue.text(row["SFSY"]) != "0",
                  var title = labels[id], !title.isEmpty, seen.insert(id).inserted else { return nil }
            var cursor = id
            var visited = Set([id])
            while let next = parents[cursor], let prefix = labels[next], visited.insert(next).inserted {
                if !title.hasPrefix(prefix) { title = prefix + " / " + title }
                cursor = next
            }
            return Self(id:id,title:title)
        }
    }
}

public enum RepairApplication {
    public static func validation(phone:String, type:String, area:String, place:String,
                                  detail:String, note:String, photos:Int) -> String? {
        guard phone.range(of:"^1[3-9][0-9]{9}$",options:.regularExpression) != nil else { return "请填写正确的 11 位手机号" }
        if type.isEmpty || area.isEmpty { return "请选择报修类型和区域" }
        if !type.contains("信息化类维修") && place.isEmpty { return "请填写详细地点" }
        if detail.isEmpty { return "请描述故障" }
        if place.utf16.count > 200 || max(detail.utf16.count,note.utf16.count) > 3000 {
            return "地点最多 200 字，描述和备注各最多 3000 字"
        }
        return (1...3).contains(photos) ? nil : "请选择 1 至 3 张故障照片"
    }

    public static func attachment(_ response:[String:Any]) -> String? {
        let code = CampusValue.text(response["code"])
        let rc = CampusValue.text(response["returnCode"])
        guard (code.isEmpty || code == "0"), (rc.isEmpty || rc == "#E000000000000"),
              response["success"] as? Bool != false else { return nil }
        let fields = response["data"] as? [String:Any] ?? response
        for key in ["GZTP","attachmentId","fileId","token","id","data"] {
            guard let id = fields[key] as? String, id.range(of:"^[a-zA-Z0-9_-]{1,40}$",options:.regularExpression) != nil else { continue }
            return id
        }
        return nil
    }

    public static func multipart(_ images:[Data], boundary:String, reference:String) -> Data {
        var body = Data()
        func add(_ value:String) { body.append(Data(value.utf8)) }
        add("--\(boundary)\r\nContent-Disposition: form-data; name=\"BXBM\"\r\n\r\n\(reference)\r\n")
        for (index,bytes) in images.enumerated() {
            add("--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"repair\(index).jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
            body.append(bytes)
            add("\r\n")
        }
        add("--\(boundary)--\r\n")
        return body
    }
}
