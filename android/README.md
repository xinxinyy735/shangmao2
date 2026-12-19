# 商贸助手 · 原生版 1.0.0

参照 [f3ngka0/youwu](https://github.com/f3ngka0/youwu) 与 [gulijushi-svg/nishi](https://github.com/gulijushi-svg/nishi)
的源码重写：**不再是 WebView 套 H5**，课表、导航、抽屉全部原生绘制/布局。

## 这一版的关键变化

1. **升级成同一个 App，不是并列的第二个**
   - 包名从 `cn.tgu.shangmao` 改回 **`cn.tgu.shangmao2`**（1.59.0 → 1.0.0，versionCode 121 → 122），
     装上去就是**覆盖升级**，桌面上只有一个「商贸助手」，旧版不会被留在旁边。
   - 首次启动自动**从旧版 H5 的 localStorage 迁移数据**（`Migrate.java`）：
     用同源的 `file:///android_asset/www/index.html` 打开一次隐藏 WebView，读出
     `tgu.h5.state.v1`，把 courses / dorm / scores / profile / semester / settings / courseNotes 并进原生数据层。
     实测迁移成功：29 门课、宿舍记录、账号、学期设置都过来了。
2. **新增「学习」页**（对齐 nishi 的 `LearningScreen`）
   - 成绩查询卡：52dp 圆形浅底图标 + 「绩点、学分与加权均分」+ 箭头；
   - 四级倒计时卡：右侧大号数字；
   - 学业工具 2×2：学业统计 / 成绩与绩点 / 已选课程 / 考试周；
   - 底部「最近成绩」列表。
   - 原「日程」不再是独立 tab，改成课程页状态卡点进去的子页（带「‹ 返回课程」），
     底部导航变成 **课程 / 学习 / 宿舍 / 生活 / 我的**。
3. **配色与课程色板直接照抄参考仓库**（`ui/theme/Colors.kt`）
   - 画布 `#F7F7F9` / 深色 `#08080B`，卡片 `#FFFFFF` / `#1C1C20`，分隔线 `#E0E0E0` / 白 14%；
   - 文字三级 `#1D1D1F` / `#3C3C43`(72%) / `#3C3C43`(42%)；
   - 品牌色 `#174B8E`，浅底 `#E8EDF4` / 深底 `#132C4F`；
   - **课程色板 = 12 个马卡龙色相**（`hsl(h, .68, .90)` 底 / `hsl(h, .52, .36)` 字，h ∈ 0/25/50/85/130/165/195/225/265/300/330/355），
     按课程名 hash 稳定取色 —— 同一门课在课表、详情、统计里颜色一致，且相邻课程不撞色。
4. 卡片圆角统一到 20–22dp，我的页分组标题 + 圆形头像，与参考的 iOS 风格一致。

## 模块清单

| 模块 | 说明 |
|---|---|
| 课程 | `ScheduleView` Canvas 课表：月份槽、周几+日期+今日红点、13 节时间轴、马卡龙课程块、左右滑切周、点块开详情、＋画布排课 |
| 学习 | 成绩查询 / 四级倒计时 / 学业工具 / 最近成绩 |
| 宿舍 | 最新卫生记录 + 获取最新数据 + 宿舍报修 + 记录列表 |
| 生活 | 四级、一卡通、图书馆、取件码（淘宝/拼多多/菜鸟 scheme） |
| 我的 | 改名字、换 Logo（相册+裁剪）、同步课表、学业统计、成绩与绩点、后台权限、存储权限、问题报告、关于 |
| 详情/抽屉 | 课程详情（+课程笔记）、手动排课、搜索、学业统计、成绩与绩点、录入成绩、已选课程 |
| 抓取 | `WebLoginActivity`（WebView + hook.js/extract.js）→ JSON → `NativeMain.mergeFetched` |
| 小组件 | `WidgetProvider` 2×2「下一节课」 |
| 报告/日志 | RSA 公钥加密报告 + `/Yxin助手/日志存放`（3 天滚动） |

## 构建

```powershell
cd F:\tgu\workspace
powershell -File tools/build-native.ps1
# → android-native\Tgu-Native-1.0.0-debug.apk（包名 cn.tgu.shangmao2，versionCode 122）
```

## 待办

1. 真机再点一次「同步课表」，确认门户抓取的 29 门课和迁移结果一致；
2. 欢迎页（原生版暂无，昵称从旧版迁移或「我的」里改）；
3. 宿舍报修的自动点按（旧版 tap.js 那套）还没移植；
4. 上课提醒（Notifier/Alarms 已带过来，还没接到新界面上）。
