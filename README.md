# 商贸助手 2.0（原生 · 接口版）

- 全新包名 `cn.tgu.shangmao2`，可与 1.x（H5 版 `xinxinyy735/shangmao`）并存
- Android：`android/`（纯 View 原生绘制，无 WebView 壳）
- iOS：`ios/`（SwiftUI 原生 + ShangmaoCore）
- 所有校园功能走接口（CAS 纯 HTTP 登录 → 门户 JSON → 教务 jsxsd）
- CI：`.github/workflows/ios-build.yml` 输出未签名 IPA
