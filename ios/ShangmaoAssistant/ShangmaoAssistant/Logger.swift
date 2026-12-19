//
//  Logger.swift
//  商贸助手 · iOS
//
//  运行日志 + 崩溃日志，位置：Documents/logs/
//      run-YYYYMMDD.log     每次启动、每次抓取结果
//      crash-YYYYMMDD.log   未捕获异常
//  两个前缀各保留最近 3 天，和安卓版策略一致。
//
import Foundation

final class Logger {

    static let shared = Logger()

    private let keep = 3
    private let queue = DispatchQueue(label: "tgu.log")

    var logDir: URL {
        let dir = FileManager.default.documentsDir.appendingPathComponent("logs", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir
    }

    private let dayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "yyyyMMdd"
        return f
    }()

    private let timeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "HH:mm:ss.SSS"
        return f
    }()

    func installCrashHandler() {
        NSSetUncaughtExceptionHandler { exception in
            Logger.shared.crash("\(exception.name.rawValue): \(exception.reason ?? "")")
        }
    }

    func i(_ msg: String) { write("I", msg) }
    func w(_ msg: String) { write("W", msg) }

    func crash(_ msg: String) {
        queue.async {
            let day = self.dayFormatter.string(from: Date())
            let url = self.logDir.appendingPathComponent("crash-\(day).log")
            let text = "==== \(Date()) ====\n\(msg)\n\(Thread.callStackSymbols.joined(separator: "\n"))\n"
            self.append(text, to: url)
            self.prune("crash-")
        }
    }

    private func write(_ level: String, _ msg: String) {
        queue.async {
            let day = self.dayFormatter.string(from: Date())
            let url = self.logDir.appendingPathComponent("run-\(day).log")
            let line = "\(self.timeFormatter.string(from: Date())) \(level) \(msg)\n"
            self.append(line, to: url)
            self.prune("run-")
        }
    }

    private func append(_ text: String, to url: URL) {
        guard let data = text.data(using: .utf8) else { return }
        if let handle = try? FileHandle(forWritingTo: url) {
            defer { try? handle.close() }
            try? handle.seekToEnd()
            try? handle.write(contentsOf: data)
        } else {
            try? data.write(to: url)
        }
    }

    /// 只保留最近 keep 个同前缀文件
    private func prune(_ prefix: String) {
        let fm = FileManager.default
        guard let files = try? fm.contentsOfDirectory(at: logDir, includingPropertiesForKeys: nil) else { return }
        let matched = files
            .filter { $0.lastPathComponent.hasPrefix(prefix) }
            .sorted { $0.lastPathComponent < $1.lastPathComponent }
        guard matched.count > keep else { return }
        for url in matched.prefix(matched.count - keep) {
            try? fm.removeItem(at: url)
        }
    }

    /// 给报告用：读最近 3 天的运行日志
    func dumpRunLogs() -> String {
        dump(prefix: "run-", limit: 200_000)
    }

    /// 给报告用：读崩溃日志
    func dumpCrashLogs() -> String {
        dump(prefix: "crash-", limit: 32_000)
    }

    private func dump(prefix: String, limit: Int) -> String {
        let fm = FileManager.default
        guard let files = try? fm.contentsOfDirectory(at: logDir, includingPropertiesForKeys: nil) else { return "" }
        let matched = files
            .filter { $0.lastPathComponent.hasPrefix(prefix) }
            .sorted { $0.lastPathComponent < $1.lastPathComponent }
        var out = ""
        for url in matched {
            out += "===== \(url.lastPathComponent) =====\n"
            if let text = try? String(contentsOf: url, encoding: .utf8) {
                out += text
            }
            if out.count > limit { break }
        }
        return String(out.prefix(limit))
    }
}
