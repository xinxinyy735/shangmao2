import SwiftUI
import UIKit

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject var model: AppModel
    @AppStorage("nick") private var nick = ""
    @AppStorage("welcomeDone") private var welcomeDone = true
    @AppStorage("glass") private var glass: Double = 50
    @AppStorage("termLabel") private var termLabel = "2026-2027 学年 第 1 学期"
    @AppStorage("termStart") private var termStart = "2026-09-07"
    @AppStorage("termWeeks") private var termWeeks = "18"
    @AppStorage("modCourse") private var modCourse = true
    @AppStorage("modGpa") private var modGpa = true
    @AppStorage("modExam") private var modExam = true
    @State private var nameDraft = ""
    @State private var showRename = false
    @State private var showTerm = false
    @State private var showStats = false
    @State private var showGrades = false

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    TguCard {
                        VStack(alignment: .leading, spacing: 0) {
                            TguRow(icon: "🗓", title: "学期设置", sub: "\(termLabel) · 第 \(model.week) 周")
                                .onTapGesture { showTerm = true }
                            TguRow(icon: "✏️", title: "改名字", sub: nick.isEmpty ? "还没设置" : "当前：\(nick)")
                                .onTapGesture {
                                    nameDraft = nick
                                    showRename = true
                                }
                            TguRow(icon: "👋", title: "欢迎页", sub: "再看一次「欢迎同学」")
                                .onTapGesture { welcomeDone = false }
                        }
                    }
                    .padding(.horizontal, 16)

                    TguCard {
                        VStack(alignment: .leading, spacing: 0) {
                            TguRow(icon: "🔔", title: "提醒设置", sub: "系统通知")
                                .onTapGesture {
                                    if let url = URL(string: UIApplication.openSettingsURLString) {
                                        UIApplication.shared.open(url)
                                    }
                                }
                            TguRow(icon: "🔋", title: "后台运行权限", sub: "允许后台保持数据同步")
                                .onTapGesture {
                                    if let url = URL(string: UIApplication.openSettingsURLString) {
                                        UIApplication.shared.open(url)
                                    }
                                }
                            TguRow(icon: "📁", title: "存储权限", sub: "课表导出 / 导入")
                                .onTapGesture {
                                    if let url = URL(string: UIApplication.openSettingsURLString) {
                                        UIApplication.shared.open(url)
                                    }
                                }
                        }
                    }
                    .padding(.horizontal, 16)

                    TguCard {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text("🫧").font(.system(size: 16))
                                Text("玻璃液态效果").font(.system(size: 14.5, weight: .semibold)).foregroundColor(.tguInk)
                                Spacer()
                                Text("\(Int(glass))").foregroundColor(.tguSub).font(.system(size: 13))
                            }
                            Text("0 全透明 · 50 默认 · 100 纯白").font(.system(size: 11.5)).foregroundColor(.tguSub)
                            Slider(value: $glass, in: 0...100, step: 1).tint(.tguBlue)
                        }
                        .padding(.vertical, 12)
                    }
                    .padding(.horizontal, 16)

                    TguCard {
                        VStack(alignment: .leading, spacing: 0) {
                            TguRow(icon: "📊", title: "学业统计", sub: "学期进度 · 周课时 · 考试周")
                                .onTapGesture { showStats = true }
                            TguRow(icon: "🎓", title: "成绩与绩点", sub: "手动录入或从教务导入")
                                .onTapGesture { showGrades = true }
                        }
                    }
                    .padding(.horizontal, 16)

                    TguCard {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("🧩 模块").font(.system(size: 14.5, weight: .semibold)).foregroundColor(.tguInk).padding(.top, 10)
                            Toggle("课表", isOn: $modCourse).tint(.tguBlue)
                            Toggle("绩点", isOn: $modGpa).tint(.tguBlue)
                            Toggle("考试倒计时", isOn: $modExam).tint(.tguBlue)
                        }
                        .padding(.bottom, 10)
                    }
                    .padding(.horizontal, 16)

                    TguCard {
                        VStack(alignment: .leading, spacing: 0) {
                            TguRow(icon: "ℹ️", title: "关于商贸助手", sub: "v2.12.0")
                                .onTapGesture {
                                    if let url = URL(string: "https://github.com/xinxinyy735/shangmao") {
                                        UIApplication.shared.open(url)
                                    }
                                }
                            TguRow(icon: "🐞", title: "向开发者报告问题", sub: "去 GitHub 提 Issue")
                                .onTapGesture {
                                    if let url = URL(string: "https://github.com/xinxinyy735/shangmao/issues") {
                                        UIApplication.shared.open(url)
                                    }
                                }
                        }
                    }
                    .padding(.horizontal, 16)

                    Text("商贸助手 v2.12.0\n数据只存这台设备")
                        .font(.system(size: 11.5))
                        .foregroundColor(.tguSub)
                        .frame(maxWidth: .infinity)
                        .multilineTextAlignment(.center)
                        .padding(.vertical, 16)
                }
            }
            .background(Color.tguBg)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("返回") { dismiss() }
                }
                ToolbarItem(placement: .principal) {
                    Text("设置").font(.system(size: 17, weight: .bold)).foregroundColor(.tguInk)
                }
            }
        }
        .alert("改名字", isPresented: $showRename) {
            TextField("名字", text: $nameDraft)
            Button("保存") {
                let v = nameDraft.trimmingCharacters(in: .whitespaces)
                nick = v.isEmpty ? "同学" : v
            }
            Button("取消", role: .cancel) {}
        }
        .alert("学期设置", isPresented: $showTerm) {
            TextField("学期名", text: $termLabel)
            TextField("开学日期（yyyy-MM-dd）", text: $termStart)
            TextField("总周数", text: $termWeeks)
            Button("保存") {}
            Button("取消", role: .cancel) {}
        }
        .alert("学业统计", isPresented: $showStats) {
            Button("好") {}
        } message: {
            let total = max(1, Int(termWeeks) ?? 18)
            Text("学期进度：\(min(100, model.week * 100 / total))%（第 \(model.week) / \(total) 周）\n周课时：\(model.courses.count) 门课已保存\n考试周：第 \(total) 周")
        }
        .alert("成绩与绩点", isPresented: $showGrades) {
            Button("好") {}
        } message: {
            Text("当前还没有成绩数据。可手动录入或从教务导入（下一批接入）。")
        }
    }
}
