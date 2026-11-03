# 鲜记 · 保质期提醒

拍一下保质期，快过期时提醒你，全家一起不浪费。安卓 App（Android 8.0 及以上）。

**下载安装包：** 在右侧 [Releases](../../releases) 里下载最新的 `xianji-x.y.z.apk`，发到手机上点开安装。

| 首页 | 拍照识别 | 家庭 | 摇一摇加入 | 家庭群 |
|---|---|---|---|---|
| ![首页](docs/screenshots/home.png) | ![识别](docs/screenshots/ocr-confirm.png) | ![家庭](docs/screenshots/family.png) | ![摇一摇](docs/screenshots/shake-approve.png) | ![家庭群](docs/screenshots/chat.png) |

## 功能

- **拍照识别保质期**：本机离线识别，支持「有效期至 / EXP」和「生产日期 + 保质期 N 个月」等写法，自动算出到期日
- **快过期提醒**：每天定时合并成一条通知，提前天数按分类设置
- **一键处理**：吃完了 / 扔掉了，可撤销；开封后另算保质期
- **家人共享（不需要服务器）**：同一个 Wi-Fi 或蓝牙下自动同步物品和照片；摇一摇、邀请码或手动地址加入；有人加入时全家收到通知
- **家庭群**：聊天、@家人 / @所有人
- 数据只在家人的手机之间加密传输

## 文档

- [产品方案](docs/产品方案.md)
- [开发说明](docs/开发说明.md)：编译方法、代码结构、已知限制
- [1.3.0 构建、单测和上线验收记录](QA_RELEASE_AUDIT.md)

## 技术栈

Kotlin · Jetpack Compose · CameraX · ML Kit 中文文字识别 · Room · WorkManager · NSD / 蓝牙 RFCOMM
