# 商贸助手校园服务

Android 和 iOS 在「我的 → 校园服务」提供两个入口。今日校园请假独立工作。公告、反馈和审查共用一个 HTTPS 域名。本目录是独立服务，使用新版接口和独立数据库，不会读取或覆盖之前两个实验服务的数据。

## 请假

「申请请假与查询记录」在系统浏览器打开本校新版辅导猫学生入口。登录、申请、审批结果和销假均由校方处理。入口若要求在今日校园内访问，请在今日校园搜索“请假”。也可以使用学校服务大厅。学生端已验证到校方登录跳转，登录后的页面和业务权限需要学校账号实测。

「查看分享的假条」只接受本校新版分享路径，按假条编号和类型重新构造校方链接。商贸助手不保存链接，也不会把学校账号、假条或登录凭证传给本服务。系统浏览器可能保留访问历史。

## 服务器安装

下列示例使用 Linux、Node.js 24.22、systemd、ClamAV 和 Caddy。准备一个独立域名指向服务器，开放 HTTPS 所需端口。按系统实际情况调整 node 路径和服务名。无需 npm 安装。

1. 安装并启动 clamav-daemon、clamav-freshclam 和提供 sigtool 的软件包。在 clamd.conf 中设置 TCPSocket 3310 和 TCPAddr 127.0.0.1，重启 clamd。确保病毒库已更新且 clamd 监听本机。不要将 3310 或 8790 暴露到公网。
2. 建立低权限系统用户 campus，将本目录内容放在 /opt/campus，确保 campus 用户可以读取 ClamAV 数据库、写入服务目录。在此目录运行下列命令。

~~~sh
sudo -u campus node init.mjs
sudo -u campus sh refresh.sh
sudo -u campus node --test test.mjs
sudo install -m 644 campus.service /etc/systemd/system/campus.service
sudo systemctl daemon-reload
sudo systemctl enable --now campus.service
~~~

3. 在 campus 用户的 crontab 中加入下面两行。刷新任务从已由 freshclam 校验的病毒库提取完整文件指纹，临时解包需要约 1 GB 空间。若数据库目录不同，设置 CLAM_DB。

~~~text
PATH=/usr/local/bin:/usr/bin:/bin
23 */6 * * * /bin/sh /opt/campus/refresh.sh
~~~

4. 把 Caddyfile 中的示例域名改为实际域名，将这个站点合并进已有配置，验证后重载 Caddy。反向代理需覆盖 X-Real-IP，禁止记录 Authorization、请求体及响应体。若使用其他反代，限制请求为 5 MB，并禁用反馈请求体的磁盘缓存。
5. 确认域名下 /admin、/feedback 均可打开。管理员使用 .env 的 ADMIN_KEY 登录 /admin，展开「获取客户端连接码」。只把连接码交给客户端使用者。请勿分享 .env 或管理员密钥。客户端打开「我的 → 公告与反馈」粘贴连接码。管理员同样从这里进入手机控制台。iOS 在 App 内打开控制台和反馈，Android 使用浏览器标签页，如果默认浏览器不支持该功能则打开独立浏览器。首次在服务器反代后登录，连接码应以 https:// 开头。

## 公告和反馈

- 控制台发布一条当前公告，支持启停、双端定向、构建号范围、起止时间、每次发布展示一次或每天一次、可选 HTTPS 按钮。按版本发布时，请填入目标安装包的构建号。以 2.18.14 为例，iOS 和 Android 的构建号都是 22244。仅向该版发布时，将最小和最大构建号都设为 22244。保存会生成新公告编号。手动检查可重复预览。每天按北京时间计算。
- App 在前台启动、恢复及约每分钟检查一次，用系统原生弹窗展示。后台或退出时不会唤醒手机。iOS 与 Android 用连接码中的 APP_KEY 解密传输内容。STORE_KEY 加密数据库里的公告、反馈及附件。均为 AES-256-GCM，12 字节随机 nonce、密文、16 字节标签。连接码是共享的应用密钥，不能授予管理权限，持有者可读取公告，公告不应包含个人信息。更换 APP_KEY 后须重新分发连接码。妥善保存 STORE_KEY，遗失将导致历史数据无法解密。
- 用户自愿提交问题、UTF-8 日志（512 KB 内）和截图（PNG/JPEG，2 MB 内）。不自动收集手机文件，不自动脱敏。勾选同意后，本机先做格式检查、可疑内容筛查和 ClamAV 完整文件指纹比对。首次需下载约 8 MB 指纹表，一小时内可缓存。指纹表超过 72 小时未刷新会拒绝新的下载。手机初筛只覆盖已知文件指纹和有限规则，无法替代完整查毒。
- 服务器分别把说明、日志和截图送入本地 clamd 复检。查毒失败、超时或不可用都不会写入反馈库。管理端查看原文、截图和状态，支持待审查、处理中、已解决和已拒绝。七天从服务器接收并检查完成时起算，状态变更不延期。到期停止读取，每分钟及启动时清理，SQLite 开启 secure_delete。服务器停机期间无法物理删除，恢复时补清。请将数据库排除在长期备份之外。
- 服务默认监听 127.0.0.1:8790，使用当前目录的 campus.sqlite 和 signatures.bin。可用 PORT、DB、SIGNATURES、CLAM_HOST、CLAM_PORT 调整。ADMIN_KEY、APP_KEY、STORE_KEY 必须为三把不同的 32 字节随机密钥，init.mjs 仅首次生成。

## 验证与依赖

node --test test.mjs 在临时数据库验证加密、公告筛选、同意上传、审查、过期删除及查毒协议。准备好 signatures.bin、可用的 clamd、Playwright 和 Edge 后，在服务目录运行 REAL_CLAM=1 node browser.cjs 做手机宽度测试。浏览器测试使用内存库及无害的 EICAR 标准测试标记。不要在生产库提交测试数据。

参考 [Firebase Android 示例](https://github.com/firebase/quickstart-android) 的前台展示时机和 [ClamAV](https://github.com/Cisco-Talos/clamav) 的 INSTREAM 协议。public/md5.mjs 来自 [js-md5 0.8.3](https://github.com/emn178/js-md5)，MIT 许可见 LICENSE-js-md5.txt，仅用于兼容病毒库已有文件指纹。
