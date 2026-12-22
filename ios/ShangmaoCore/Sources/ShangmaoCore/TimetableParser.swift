import Foundation
import CoreFoundation

public struct TimetableParser {
    public init() {}
    public static func queryValue(_ text: String) -> String {
        text.addingPercentEncoding(withAllowedCharacters:CharacterSet(charactersIn:"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? ""
    }
    public static func decode(_ bytes: Data) -> String {
        if let text = String(data:bytes,encoding:.utf8) { return text }
        let gb = String.Encoding(rawValue:CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GB_18030_2000.rawValue)))
        return String(data:bytes,encoding:gb) ?? String(decoding:bytes,as:UTF8.self)
    }
    public static func containsTable(_ html: String) -> Bool {
        tableStart(html) != nil
    }

    private static func tableStart(_ html: String) -> Range<String.Index>? {
        if let match = html.range(of:tableID,options:.regularExpression) { return match }
        // Some versions render the same grid without an id. Require course blocks and day labels.
        guard let block = html.range(of: #"(?i)class\s*=\s*["'][^"']*\bkbcontent1?\b"#,options:.regularExpression),
              let start = html.range(of:#"(?i)<table\b"#,options:[.regularExpression,.backwards],range:html.startIndex..<block.lowerBound),
              html[start.lowerBound..<block.lowerBound].range(of:#"(?:星期|周)[一二三四五六日天]"#,options:.regularExpression) != nil else { return nil }
        return start
    }

    public static func pageDescription(_ html:String) -> String {
        if html.isEmpty { return "空响应" }
        if containsTable(html) { return "课表页" }
        if html.range(of:#"(?i)<input\b[^>]*type\s*=\s*["']?password\b"#,options:.regularExpression) != nil { return "登录页" }
        if html.contains("无权访问") || html.contains("没有权限") { return "权限提示页" }
        if html.range(of:#"(?i)<iframe\b"#,options:.regularExpression) != nil { return "含内嵌页面的教务主页" }
        if html.range(of:#"(?i)location(?:\.href)?\s*="#,options:.regularExpression) != nil { return "跳转页" }
        return "未识别页面"
    }
    private static let tableID = #"(?i)\bid\s*=\s*["']?timetable\b"#
    /// 解析 table#timetable → {"courses":[...]} JSON（与 extract.js 同结构）
    private func ttStrip(_ s: String) -> String {
        var t = s.replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression)
        t = t.replacingOccurrences(of: "&nbsp;", with: " ")
        t = t.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        return t.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func splitByRegex(_ s: String, _ pattern: String) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return [s] }
        let ns = s as NSString
        var out: [String] = []
        var last = 0
        for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
            out.append(ns.substring(with: NSRange(location: last, length: m.range.location - last)))
            last = m.range.location + m.range.length
        }
        out.append(ns.substring(from: last))
        return out
    }

    private func ttDay(_ s: String) -> Int {
        guard let re = try? NSRegularExpression(pattern: "(?:星期|周)([一二三四五六日天])") else { return 0 }
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return 0 }
        var ch = ns.substring(with: m.range(at: 1))
        if ch == "天" { ch = "日" }
        let days = ["一", "二", "三", "四", "五", "六", "日"]
        return (days.firstIndex(of: ch) ?? -1) + 1
    }

    private func ttPairRange(_ s: String) -> [Int]? {
        guard let re = try? NSRegularExpression(pattern: "(\\d{1,2})\\s*[-~－—]\\s*(\\d{1,2})") else { return nil }
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return nil }
        guard let a = Int(ns.substring(with: m.range(at: 1))) else { return nil }
        let b = Int(ns.substring(with: m.range(at: 2))) ?? a
        return a > 0 ? [a, max(a, b)] : nil
    }

    private func ttJieci(_ wk: String) -> [Int]? {
        guard let re = try? NSRegularExpression(pattern: "\\[([0-9\\-]+)\\s*节\\]") else { return nil }
        let ns = wk as NSString
        guard let m = re.firstMatch(in: wk, range: NSRange(location: 0, length: ns.length)) else { return nil }
        let parts = ns.substring(with: m.range(at: 1)).split(separator: "-")
        guard let a = Int(parts.first ?? ""), let b = Int(parts.last ?? ""), a > 0 else { return nil }
        return [a, max(a, b)]
    }

    private func ttAttr(_ attrs: String, _ key: String) -> String {
        guard let re = try? NSRegularExpression(pattern: key + "=[\"']([^\"']*)[\"']") else { return "" }
        let ns = attrs as NSString
        guard let m = re.firstMatch(in: attrs, range: NSRange(location: 0, length: ns.length)) else { return "" }
        return ns.substring(with: m.range(at: 1))
    }

    public func coursesJSON(html: String) -> String {
        var list: [[String: Any]] = []
        guard let tiRange = Self.tableStart(html) else {
            return "{\"courses\":[]}"
        }
        let tail = html[tiRange.lowerBound...]
        let table = tail.range(of: "</table>").map { String(tail[..<$0.lowerBound]) } ?? String(tail)
        let rows = splitByRegex(table,"(?i)<tr\\b")

        var dayCol: [Int: Int] = [:]
        var headerRow = -1
        for i in 0..<min(3, rows.count) {
            let cs = splitByRegex(rows[i], "(?i)<t[hd]\\b[^>]*>")
            var mp: [Int: Int] = [:]
            if cs.count > 1 {
                for c in 1..<cs.count {
                    let d = ttDay(ttStrip(cs[c]))
                    if d > 0 { mp[c - 1] = d }
                }
            }
            if mp.count >= 3 { dayCol = mp; headerRow = i; break }
        }
        if headerRow < 0 { return "{\"courses\":[]}" }

        var seen = Set<String>()
        var lastStart = 0, lastEnd = 0
        for r in (headerRow + 1)..<rows.count {
            let row = rows[r]
            let td = Array(splitByRegex(row,"(?i)<t[hd]\\b[^>]*>").dropFirst())
            if td.isEmpty { continue }
            let first = ttStrip(td[0])
            if let pr = ttPairRange(first) { lastStart = pr[0]; lastEnd = pr[1] }
            else if let v = Int(first) { lastStart = v; lastEnd = v }
            let rowStart = lastStart, rowEnd = lastEnd

            for j in td.indices {
                guard let day = dayCol[j], day > 0 else { continue }
                let cell = td[j]
                var pairs: [[Int]] = []
                if let reP = try? NSRegularExpression(pattern: "(\\d{1,2}(?:\\s*[-~－—]\\s*\\d{1,2})+)\\s*节") {
                    let ns = cell as NSString
                    for m in reP.matches(in: cell, range: NSRange(location: 0, length: ns.length)) {
                        if let r2 = ttPairRange(ttStrip(ns.substring(with: m.range(at: 1)))) { pairs.append(r2) }
                    }
                }
                var blocks: [String] = []
                if let reB = try? NSRegularExpression(pattern: #"(?i)class\s*=\s*["'][^"']*\bkbcontent\b[^"']*["']"#) {
                    let ns = cell as NSString
                    for m in reB.matches(in: cell, range: NSRange(location: 0, length: ns.length)) {
                        guard let after = Range(m.range,in:cell)?.upperBound else { continue }
                        if let open = cell[after...].firstIndex(of: ">") {
                            var pos = cell.index(after: open)
                            var depth = 1
                            var endIdx = cell.endIndex
                            while pos < cell.endIndex {
                                let nd = cell.range(of: "<div", range: pos..<cell.endIndex)
                                let cd = cell.range(of: "</div>", range: pos..<cell.endIndex)
                                guard let close = cd else { break }
                                if let n = nd, n.lowerBound < close.lowerBound {
                                    depth += 1
                                    pos = n.upperBound
                                } else {
                                    depth -= 1
                                    if depth == 0 { endIdx = close.lowerBound; break }
                                    pos = close.upperBound
                                }
                            }
                            if endIdx > open { blocks.append(String(cell[cell.index(after: open)..<endIdx])) }
                        }
                    }
                }
                if blocks.isEmpty, let r1 = cell.range(of: "class=\"kbcontent1\"") {
                    let tail2 = cell[r1.upperBound...]
                    if let open = tail2.firstIndex(of: ">") { blocks.append(String(tail2[cell.index(after: open)...])) }
                }
                for (bi, blk) in blocks.enumerated() {
                    let segs = splitByRegex(blk, "-{6,}")
                    for segHtml in segs {
                        var name = "", teacher = "", wk = "", room = "", jxlmc = ""
                        if let reF = try? NSRegularExpression(pattern: "<font([^>]*)>([^<]*)</font>") {
                            let ns = segHtml as NSString
                            for m in reF.matches(in: segHtml, range: NSRange(location: 0, length: ns.length)) {
                                let attrs = ns.substring(with: m.range(at: 1))
                                let val = ttStrip(ns.substring(with: m.range(at: 2)))
                                if val.isEmpty { continue }
                                let title = ttAttr(attrs, "title").trimmingCharacters(in: .whitespaces)
                                let nm = ttAttr(attrs, "name").trimmingCharacters(in: .whitespaces)
                                if title.hasPrefix("教师") || title.hasPrefix("老师") { if teacher.isEmpty { teacher = val }; continue }
                                if title.contains("周次") { if wk.isEmpty { wk = val }; continue }
                                if title.hasPrefix("教室") { if room.isEmpty { room = val }; continue }
                                if title.hasPrefix("教学楼") || nm == "jxlmc" { if jxlmc.isEmpty { jxlmc = val }; continue }
                                if title.contains("课程名称") || nm == "kcmc" { name = val; continue }
                                if !title.isEmpty { continue }
                                if !nm.isEmpty && nm != "jxlmc" { continue }
                                if val.range(of: "^[（(]?\\s*(讲课|实验|上机|学时|理论).*", options: .regularExpression) != nil { continue }
                                if name.isEmpty && val.count <= 30 { name = val }
                            }
                        }
                        if name.isEmpty {
                            let line = splitByRegex(segHtml,"(?i)<br\\b[^>]*>|<font\\b").first ?? ""
                            name = ttStrip(line)
                        }
                        name = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        if name.isEmpty { continue }
                        if name.range(of: "^(通知单|班级|备注|讲课|实验|上机).*", options: .regularExpression) != nil { continue }
                        name = name.replacingOccurrences(of: "\\s*[（(]\\s*\\d+\\s*[）)]\\s*$", with: "", options: .regularExpression)
                        if name.isEmpty { continue }

                        wk = wk.replacingOccurrences(of:"（",with:"(").replacingOccurrences(of:"）",with:")").replacingOccurrences(of:"，",with:",")
                        let jr = ttJieci(wk)
                        var sp: [Int]
                        if let jr = jr { sp = jr }
                        else if pairs.isEmpty { sp = [rowStart, rowEnd] }
                        else { sp = pairs[min(bi, pairs.count - 1)] }
                        var start = sp[0], end = sp[1]
                        if start <= 0 { continue }
                        if end < start { end = start }

                        var ranges: [[Int]] = []
                        if let reW = try? NSRegularExpression(pattern: "([0-9,\\-]+)\\s*\\(周\\)") {
                            let ns = wk as NSString
                            if let m = reW.firstMatch(in: wk, range: NSRange(location: 0, length: ns.length)) {
                                for part in ns.substring(with: m.range(at: 1)).components(separatedBy: ",") {
                                    let pp = part.components(separatedBy: "-")
                                    if let a = Int(pp.first ?? ""), a > 0 {
                                        let b = Int(pp.last ?? "") ?? a
                                        ranges.append([a, b])
                                    }
                                }
                            }
                        }
                        let key = "\(name)|\(day)|\(start)|\(end)|\(teacher)|\(room)|\(ranges)"
                        if seen.contains(key) { continue }
                        seen.insert(key)
                        list.append(["name": name, "teacher": teacher,
                                     "room": room.isEmpty ? jxlmc : room,
                                     "day": day, "start": start, "end": end, "ranges": ranges])
                    }
                }
            }
        }
        let obj: [String: Any] = ["courses": list]
        if let d = try? JSONSerialization.data(withJSONObject: obj), let str = String(data: d, encoding: .utf8) { return str }
        return "{\"courses\":[]}"
    }

}
