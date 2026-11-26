# 鲜记 · 测试与上线验收报告（QA_RELEASE_AUDIT）

依据：`Claude_App_全面测试与上线验收提示词.md` v2.0
执行日期：2026-11-02
执行人：Claude（Claude Code 会话）。**注意：本轮审查者同时开发了其中两批功能（吃药提醒、「吃完了」点赞），不是独立审查，见第一节第 2 条。**

本报告分两轮：

- **第一轮（审查）**：没有修改业务代码，结论是 C。下面第一到第八节是第一轮的原始记录，保留不改。
- **第二轮（修复）**：你授权「修复阻断和安全项」后做的修复和回归，见第六节和文末的「第二轮结论」。

第二轮的代码改动已提交（`80e1892`）；第三轮（2026-11-23）的小修复见第六节末尾。

---

## 结论速览（第二轮修复后）

| 判定项 | 结论 |
| --- | --- |
| Android 模拟器阶段 | **未完成**。第一轮 34 个运行用例里 21 个通过；第二轮在最终构建上重跑了受修复影响的 9 个用例，全部通过。其余用例没在最终构建上重跑 |
| Android 正式上线 | **B：证据还不充分**。P1 阻断项（F-01、F-02）和安全项（F-03、F-04、F-05、F-06）都已修复并回归；还缺真机测试、隐私政策需要你审阅、发布渠道没定 |
| iOS 当前状态 | **未开发**：仓库里没有 iOS 代码，没有可检查、可构建、可运行的对象 |
| iOS 正式上线 | 不在本次范围；如果要做 iOS，结论是 B（没有任何证据） |
| 本次发布范围整体 | 只能考虑 Android 单独发布，当前结论 **B** |

第一轮的结论是 C（阻断），原因是版本号没更新、正式包用调试签名。

---

## 一、对验收文档的质疑与不合理之处

1. **文档默认有 iOS 端、后端和账号，本项目都没有。** 鲜记是纯安卓、无服务器、无账号的离线 App。按文档规定，iOS 功能必须记 NOT_RUN、不能记 N/A，统计里会多出一整列「未执行」，看起来像「还没测完」。实际上它们是「没开发」。本报告把 iOS 单列为「未开发，不在本次范围」，不进统计分母。账号、令牌、服务端鉴权、服务器压测这些项记 N/A。
2. **「独立质量负责人」这个前提不成立。** 本轮审查者写了吃药提醒、点赞和联调工具的点赞模式，自己测自己写的代码有盲区。附录 A 的独立复审应该交给没参与开发的人或另一个会话来做，本报告不能当作独立复审。
3. **被验收的代码不固定，证据没法追溯。** 工作区在 HEAD `8f97ba1` 之上有 4 批没提交的改动（49 个已跟踪文件，+2739/−541 行，另有若干新文件），版本号仍是 1.2.0 (versionCode 3)，和已发布的 1.2.0 一模一样。文档要求「证据能追溯到构建」，但事后无法分辨测的是哪份代码。正式验收前应该先提交并改版本号。本报告的基线只能写成「HEAD + 工作区 + 安装包的生成时间、大小和签名」。
4. **发布渠道没定，上线门禁就定不下来。** 文档附录只引用了 Google Play 和 App Store。项目现在是在 GitHub 上发 APK，目标用户在国内。如果上国内应用市场，需要满足的是隐私政策、首次启动征得同意、第三方 SDK 披露、App 备案、软著等要求，文档没有覆盖。如果只在 GitHub 发，商店审核相关的项都不适用。请先确定渠道。
5. **对这个 App 来说，「真机补测」不该排到上线前才做。** 拍照实时识别是第一卖点，到期提醒和吃药提醒是核心功能，蓝牙同步是宣传过的能力。这三样在模拟器上都测不出真实效果：虚拟相机、没有国产手机的后台限制、没有蓝牙对端。所以模拟器阶段通过，并不能说明核心价值成立。建议把「真机核心流程」列为当前阶段必测。
6. **性能没有阈值，这一项永远无法通过。** 文档承认这一点，但没给出处理办法。第七节给出了本次的测量值和建议阈值，需要你确认。
7. **「越权与绕过」在点对点同步里的含义不一样。** 这个项目没有服务端，家人手机之间互相同步，同步通道只能证明「对方是家庭成员」，不能证明「对方是哪一个成员」。所以任何一位家人都能改、删任何物品，也能以别人的名义发消息、点赞，代码里没有校验发送人。在「家人完全互信」的设计下这可以接受，但应该写进需求，而不是按服务端越权去测。本报告把它列为设计说明（F-13）。

---

## 二、基线与范围

| 项目 | 记录 |
| --- | --- |
| 需求依据 | `docs/产品方案.md` v0.1、`docs/开发说明.md`；之后新增的功能（中英文切换、头像、价格与月报、吃药提醒、点赞、识别规则修改）只有对话里的口头需求，没有写进文档 |
| 技术栈 | Kotlin 2.1.0、Jetpack Compose、Room（数据库 v7）、DataStore、WorkManager、AlarmManager、CameraX、ML Kit 中文识别（内置模型）、局域网 NSD+TCP 和蓝牙 RFCOMM 同步（ECDH + AES-GCM） |
| 代码版本 | HEAD `8f97ba1`，加上未提交改动（见第一节第 3 条） |
| App 版本 | versionName 1.2.0、versionCode 3（未更新）；minSdk 26 (Android 8.0)、targetSdk 35 |
| 被测构建 | `app/build/outputs/apk/release/app-release.apk`，23,387,112 字节，2026-11-02 07:50（UTC−5）生成；R8 混淆和资源压缩已开启；只含 arm64-v8a、armeabi-v7a 两种 ABI；签名证书 `CN=Android Debug`，SHA-256 `1ce0895d…7f15d2` |
| 升级起点 | `dist/xianji-1.2.0.apk`（同一张调试证书） |
| 模拟器 | AVD `xianjiprice`：Android 15 (API 35)、google_apis x86_64，带 ARM 转译 (libndk_translation)，1080×2400、420 dpi、3 GB 内存，系统语言英文 |
| 家人一方 | 电脑上的 `DesktopPeerHarness`（likes 模式）扮演「妈妈」，走真实同步协议；模拟器通过 10.0.2.2 加入，电脑再经 `adb forward tcp:47392 tcp:47391` 连回模拟器 |
| 账号、后端、第三方沙盒 | 都没有（N/A） |
| iOS 条件 | 没有 iOS 代码、没有 Mac 和 Xcode、没有苹果开发者账号 |
| 数据处理 | 只用测试数据；测试完卸载了被测 App，删掉了推进相册的测试图，并关闭模拟器。共用模拟器上原来的 `com.xianji.app` 及其数据没有动 |

验证层级：**代码**（代码或配置检查）、**单测**（JVM 单元测试）、**运行**（模拟器上安装真实 App 后实际操作）。

---

## 三、功能与测试矩阵

### 3.1 单元测试（单测层）

命令：`gradle --offline :app:testDebugUnitTest`，退出码 0。共 99 个：98 个通过、0 个失败，1 个跳过。跳过的是 `DesktopPeerHarness`，这是联调工具，按设计只在设置环境变量时运行。

覆盖的模块：识别规则（30 个）、保质期计算、吃药时间计算、金额、营养、月报、数据库 5→6→7 升级（用电脑上的 SQLite 逐列比对 Room 生成的表结构）、中英文字符串一一对应、同步协议（加入、同步、头像、价格、点赞、新旧版本兼容）、谁吃完的认定。

### 3.2 Android 模拟器运行用例（运行层，release 构建）

| 编号 | 用例 | 结果 | 证据或说明 |
| --- | --- | --- | --- |
| A-01 | 1.2.0 覆盖升级到当前版本：在用、已吃完、已扔掉的物品和提醒记录都保留，没有崩溃（数据库 3→7） | PASS | 升级前：在用 2 件，已处理 2 件；升级后一致；崩溃日志为空 |
| A-02 | 从相册选真实包装照片识别（样例 03） | PASS | 识别为「包装上写的到期日」2021-10-01 |
| A-03 | 快速连点 3 次「保存」不产生重复物品 | PASS | 只多了 1 条。代码层面仍有风险，见 F-07 |
| A-04 | 编辑：切到「生产日期 + 保质期」后推算并保存 | PASS | 11/2 + 7 天 → 11/8，「还剩 6 天」，详情页一致 |
| A-05 | 编辑页有未保存修改时按返回，不会误存 | PASS | 修改被丢弃，没有提示，见 F-10 |
| A-06 | 旋转屏幕后未保存的输入还在 | PASS | `qa/evidence/01-编辑页横屏.png` |
| A-07 | 在后台被系统杀掉进程后重新进入 | PASS | 回到原来的编辑页，返回栈正确；未保存的输入丢失（可以接受） |
| A-08 | 拒绝相机权限后的降级路径 | PASS | 显示原因说明，还能用相册和手动输入；`05-拒绝相机权限.png` |
| A-09 | 撤销通知权限后的提示 | PASS | 「我的」页显示「通知没打开…」和「打开通知」按钮 |
| A-10 | 搜索 | PASS | 输入「Rai」只剩 Raisins |
| A-11 | 删除物品：确认后消失，重启后仍不存在，吃药闹钟一并取消 | PASS | `dumpsys alarm` 中 DOSE 闹钟数为 0 |
| A-12 | 「现在检查一次」到期提醒 | PASS | 通知「2 件物品已过期」 |
| A-13 | 吃药提醒排成精确闹钟 | PASS | `origWhen=2026-11-03 08:00 window=0 exactAllowReason=policy_permission` |
| A-14 | 输错邀请码时的提示 | PASS | 「邀请码不对…（输错 5 次会换新邀请码）」 |
| A-15 | 输入地址和邀请码加入家庭，物品和照片同步给家人 | PASS | 「妈妈」一侧收到 5 件物品和 1 张照片；`family-harness-state.txt` |
| A-16 | 家人点赞后本机收到通知 | PASS | 「妈妈 给你点了赞 / 你吃完了「Milk」」 |
| A-17 | 给家人的「吃完了」点赞并同步过去 | PASS | 「妈妈」一侧记录 `like Amy -> 妈妈喝完的牛奶 liked=true` |
| A-18 | 恢复已扔掉的物品并同步 | PASS | 「妈妈」一侧 Yogurt 变为 ACTIVE |
| A-19 | 退出家庭后本机物品保留 | PASS | 退出后首页仍是 3 件在用物品 |
| A-20 | 深色模式加 130% 字体 | PASS | `02-首页深色大字体.png`、`03-吃药提醒深色大字体.png` |
| A-21 | 中英文：默认跟随系统英文，切换到中文 | PASS | 两种语言都显示正常 |
| A-22 | 吃药提醒到点弹通知、点「吃过了」收起 | NOT_RUN | 只在 2026-11-02 早些时候的调试构建上通过过，不算本构建的证据 |
| A-23 | 家庭群聊天和 @ 通知 | NOT_RUN | 本轮没有跑；以前的会话在旧构建上测过 |
| A-24 | 摇一摇加入 | NOT_RUN | |
| A-25 | 蓝牙同步 | BLOCKED | 模拟器上没有蓝牙对端 |
| A-26 | 用真实相机实时取景识别 | BLOCKED | 模拟器是虚拟相机，不等于真机效果 |
| A-27 | 每天 9:00 定时提醒实际触发 | NOT_RUN | 需要等到点或改系统时间 |
| A-28 | 每月 1 日自动生成家庭月报 | NOT_RUN | 只有单测覆盖 |
| A-29 | 录入价格，「我的」页金额统计 | NOT_RUN | |
| A-30 | 开封后另算保质期 | NOT_RUN | |
| A-31 | 清空本机数据 | NOT_RUN | |
| A-32 | 开机后重新排闹钟 | NOT_RUN | 升级后（MY_PACKAGE_REPLACED）重新排的路径在早些时候的调试构建上通过过 |
| A-33 | 最低支持版本 Android 8.0 到 12 | BLOCKED | 本机只有 API 35 的系统镜像 |
| A-34 | 小屏、平板 | NOT_RUN | |

### 3.3 发布配置与代码检查（代码层）

| 编号 | 检查项 | 结果 | 说明 |
| --- | --- | --- | --- |
| C-01 | 版本号已随改动更新 | FAIL | 仍是 1.2.0 / 3，见 F-01 |
| C-02 | 正式签名 | FAIL | 调试证书，见 F-02 |
| C-03 | release 构建（R8 加资源压缩）能构建并运行 | PASS | 已在 A 组用例里实际运行 |
| C-04 | 发布包里没有调试开关、演示字幕或日志 | PASS | release 源码集里 DemoCaptions 是空实现；主代码里没有 `Log.*` |
| C-05 | Lint（release） | FAIL | 1 个错误、4 个警告，见 F-09，原文在 `qa/evidence/lint-release.txt` |
| C-06 | Lint（debug） | BLOCKED | 离线环境缺测试依赖，模型生成失败 |
| C-07 | 备份配置 | FAIL | 见 F-04 |
| C-08 | 对外导出的组件 | PASS | 只有启动页导出；提醒接收器 `exported=false` |
| C-09 | 意见反馈邮箱 | FAIL | 是空的，见 F-08 |
| C-10 | 隐私政策、首次启动同意、第三方 SDK 披露 | FAIL | 都没有，见 F-06 |
| C-11 | 依赖漏洞扫描 | BLOCKED | 离线环境，没有扫描工具 |
| C-12 | 家庭加入协议能否抵御主动攻击 | FAIL | 见 F-03 |
| C-13 | 同步冲突规则能否抵御时钟偏差 | FAIL | 见 F-05 |

### 3.4 业务不变量

| 不变量 | 状态 |
| --- | --- |
| 一次保存只产生一条物品 | 运行 PASS（A-03）；代码有风险（F-07） |
| 已吃完或扔掉的物品不进每日提醒；恢复后重新提醒 | 运行 PASS（A-12 中恢复的 Yogurt 重新被提醒） |
| 删除、吃完、扔掉的药不再触发吃药提醒 | 运行 PASS（A-11）；单测覆盖 |
| 吃药提醒只在吃药那个人的手机上响 | 单测 PASS；没有在两台真实设备上验证 |
| 同一件物品两边都改过，以后改的为准，两台手机结果一致 | 单测 PASS；依赖设备时钟正确（F-05） |
| 不知道家庭密钥的设备拿不到家庭数据 | 被动窃听：代码 PASS；主动中间人：FAIL（F-03） |
| 升级不丢数据 | 1.2.0 → 当前：运行 PASS（A-01）；5→6→7：单测 PASS |
| 两人同时点赞不会互相覆盖 | 单测 PASS |

---

## 四、缺陷表

本轮没有修复任何缺陷。「根因」一列写的是根因有没有核实；「F-03 已核实」指已在代码里确认，但没有实际发动攻击。

| 编号 | 级别 | 平台 | 问题 | 复现与证据 | 根因 | 建议 |
| --- | --- | --- | --- | --- | --- | --- |
| F-01 | P1（上线门禁） | Android | 版本号还是 1.2.0 / 3，和已发布的 1.2.0 相同，但数据库已经到 v7、新增了好几个功能 | `app/build.gradle.kts` 第 17、18 行；aapt 读出 versionCode=3 | 已核实 | 发布前至少升到 1.3.0 / 4 |
| F-02 | P1（上线门禁） | Android | 正式包用调试证书签名。1.2.0 已经用这张证书发出去了，以后改用正式证书时，老用户必须卸载重装；App 没有导出或备份功能，单机用户的数据会全部丢失 | apksigner 显示 `CN=Android Debug` | 已核实 | 先做决定：A）就把现在这把调试密钥当正式密钥长期用，并妥善备份 `~/.android/debug.keystore`；或 B）换新密钥，同时提供数据导出/导入（已加入家庭的用户可以靠家人同步把数据拉回来） |
| F-03 | P2 | Android | 加入家庭时邀请码可以被离线暴力破解。证明值是 `HMAC(6 位邀请码, 握手记录)`，同一 Wi-Fi 下的主动中间人（比如伪造同名的局域网服务）拿到加入方发出的证明后，试遍 100 万个邀请码只需约 1 秒，然后用正确的码向真正的家庭申请加入，拿到家庭密钥，之后能一直读取全家的物品、照片和聊天。这和产品方案里「不知道家庭密钥的设备拿不到数据」的说法不符；被动窃听仍然是安全的 | `SyncPeer.kt` 中 `proof()` 和 `checkCode()` | 已核实（代码分析，没有实际攻击） | 改用 PAKE（如 SPAKE2、CPace）；或者加入后在两台手机上显示一个短校验码让人工核对 |
| F-04 | P2 | Android | `allowBackup="true"` 且没有排除规则：系统自动备份或换机迁移时，会把家庭密钥和本机成员 id 一起带到新手机。旧手机还在用的话，两台手机共用同一个成员身份，同步和点赞会混在一起 | `AndroidManifest.xml` 第 38 行；`res/xml` 里没有备份规则 | 已核实（代码） | 用 `dataExtractionRules` / `fullBackupContent` 排除 family 设置文件，或者整体关闭备份 |
| F-05 | P2 | Android | 同步冲突按各手机自己的系统时间判断：一台手机时间调快了，它的修改会一直压过家人；删除和点赞也一样，而且撤销不了 | `ItemRepository.save` 等处用 `System.currentTimeMillis()`，`SyncMerge.remoteWins` 按它比较 | 已核实（代码） | 改用混合逻辑时钟（HLC），或同步时互相校正时间差 |
| F-06 | P2（上国内应用市场时是 P1） | Android | 没有隐私政策、首次启动征得同意的弹窗，也没有披露第三方 SDK（Google ML Kit） | 没有找到相关代码和文档 | 已核实 | 先定渠道；上国内应用市场的话，隐私政策、同意弹窗、SDK 清单是硬门槛。ML Kit 的数据收集情况以 Google 官方披露为准，本轮没有抓包核实 |
| F-07 | P3 | Android | 「保存」没有防重入：两次点击都会启动保存；模拟器上 3 连击没有复现 | `EditViewModel.save()` 里没有「保存中」标志 | 推断 | 加一个保存中状态，保存期间禁用按钮 |
| F-08 | P3 | Android | 意见反馈的收件邮箱是空的 | `FEEDBACK_EMAIL=""` | 已核实 | 发布前填上 |
| F-09 | P3 | Android | Lint 报错 CoarseFineLocation：定位权限只在 Android 11 及以下声明，实际影响很小，但会让 lint 门禁失败；另有 4 个警告（含 ChromeOS 缺 x86_64 支持） | `qa/evidence/lint-release.txt` | 已核实 | 补上 COARSE 权限（同样限 Android 11 及以下），或在 lint 配置里说明并忽略 |
| F-10 | P3 | Android | 体验问题：编辑页按返回时直接丢掉修改，不提示；拒绝相机权限后点「允许使用相机」直接跳到系统设置页，没有先再请求一次 | A-05、A-08 | 已核实 | 未保存时询问是否放弃；第一次拒绝后先再申请一次，被彻底拒绝后才跳设置 |
| F-11 | P3 | Android | 1.2.0 时期吃完或扔掉的记录没有记处理人，「已处理」里不显示头像、也不能点赞；1.2.0 时期的提醒记录切到英文后仍显示中文 | A-01、A-17 | 已核实，按设计如此 | 写进发布说明 |
| F-12 | P3（渠道相关） | Android | 用了 `USE_EXACT_ALARM`：Google Play 只允许闹钟、日历类应用使用。GitHub 和国内渠道不受影响 | `AndroidManifest.xml` | 已核实 | 上 Google Play 前改方案或准备说明 |
| F-13 | 设计说明 | Android | 同步时不校验消息、点赞的发送人是不是对方本人；任何家人都能以别人的名义发消息、点赞，也能改或删任何物品（家人完全互信） | `RoomSyncStore.mergeMessages` / `mergeLikes` | 已核实 | 写进需求；如果不接受，就要给每个成员一把签名密钥 |

已知限制（开发说明里已写明）：退出家庭后，其他家人那边仍显示你；国产手机的后台限制可能导致提醒延迟。

---

## 五、未验证与补测清单

| 缺少的条件 | 影响的结论 | 条件满足后要做的测试 |
| --- | --- | --- |
| 两台以上真实安卓手机，包括小米、华为、OPPO 或 vivo 中的至少一台 | Android 正式上线 | 真实相机识别（A-26）、蓝牙同步（A-25）、后台限制下的每日提醒和吃药提醒到点（A-22、A-27）、点赞和吃药提醒跨两台真实设备 |
| Android 8 到 12 的系统镜像或真机 | Android 正式上线 | A-33：通知权限、精确闹钟权限（Android 12 需要用户授权）、蓝牙定位权限 |
| 定下发布渠道 | 门禁项 C-10、F-06、F-12 | 按渠道核对隐私、备案、商店政策 |
| 确定签名方案（F-02） | Android 正式上线 | 用最终签名重新打包，验证能覆盖安装、数据不丢 |
| 性能阈值（第七节） | 性能门禁 | 真机测冷启动、识别耗时、内存，并按阈值判定 |
| 能联网的依赖漏洞扫描 | 安全门禁 | C-11 |
| 本轮没跑的模拟器用例 | Android 模拟器阶段 | A-22 到 A-24、A-27 到 A-32、A-34 |
| 独立审查人 | 结论可信度 | 按附录 A 做一轮独立复审 |
| iOS：先决定要不要做；做的话需要 Mac、Xcode、苹果开发者账号，并完成多平台改造 | iOS 全部结论 | 等有了 iOS 代码再按文档第五部分执行 |

---

## 六、修复记录

第一轮没有修改业务代码。

### 第二轮（2026-11-02，你授权「修复阻断和安全项」）

授权时确认的两项选择：

- 签名方案：「新密钥 + 签名轮换」。
- 隐私合规：「这次一起加」。

按文档第八部分执行：保留修复前的证据（第四节原表不改），尽量小范围修改，补自动化回归，在最终构建上重新验证。

#### 修复状态

| 编号 | 状态 | 怎么修的 | 回归证据 |
| --- | --- | --- | --- |
| F-01 版本号 | **已修复** | 版本号改为 1.3.0 / versionCode 4 | aapt：`versionCode='4' versionName='1.3.0'`；关于页显示「Version 1.3.0」 |
| F-02 调试签名 | **已修复（有保留）** | 生成正式密钥（RSA 3072，`CN=Xianji, O=hxl-make`）；用签名轮换（APK 签名方案 v3）证明它和旧的调试证书同属一个开发者；`assembleRelease` 打包后自动签名。密钥放在 `F:\claude_env\keys`，不进仓库；`local.properties` 指向这个目录 | `apksigner verify`：Android 9 及以上认新密钥，Android 8 认旧证书。模拟器上从 1.2.0 覆盖安装 1.3.0 成功，数据保留，系统记录为 `signatures:[新] past signatures:[旧, 新]` |
| F-03 邀请码可离线破解 | **已修复** | 邀请码加入改用 SPAKE2（P-256，新文件 `sync/Spake2.kt`）：截下的数据没法离线试码。尝试次数在握手开始时就扣除，并发连接也只有 5 次机会，用完立即换码。新版本和 1.3 之前的版本之间，邀请码加入双向拒绝，提示两边都升级；日常同步不受影响 | 单测 `JoinSecurityTest` 8 个：点运算和 Java 自带 EC 实现交叉核对；中间人截下请求后离线试码（猜错时连真码也解不开）；并发猜码共享 5 次机会；旧版本加入被拒；不把码交给旧版本。模拟器：错误邀请码有提示，正确邀请码加入成功 |
| F-04 备份带走家庭身份 | **已修复** | 新增 `res/xml/backup_rules.xml`（Android 11 及以下）和 `data_extraction_rules.xml`（Android 12 起，云备份和换机迁移都排除），排除 `datastore/family.preferences_pb` | 单测 `BackupRulesTest` 3 个。模拟器上用系统本地备份（`bmgr backupnow`）实测：备份里有设置、数据库和照片，没有 `family.preferences_pb`（手机上这个文件是存在的） |
| F-05 设备时钟偏差 | **已修复** | 新增同步时钟 `data/SyncClock.kt`（混合逻辑时钟）：本机修改时间取「系统时间」和「见过的最大修改时间 + 1」中大的一个；同步收到家人数据时记下对方的时间；重启后从数据库里最大的修改时间接着往上走。只影响同步比较用的 updatedAt，显示给人看的时间不变 | 单测 `SyncClockTest` 3 个（含「快一小时的手机不再一直压过家人」）。模拟器：吃完、同步、点赞的流程正常 |
| F-06 隐私合规 | **已修复，待你审阅** | 首次启动（以及政策版本更新后）弹出同意页：不同意就退出；同意前不显示内容，也不开始和家人同步。「关于」页加了隐私政策全文。政策按代码实际行为起草，写明了 Google ML Kit | 模拟器：不同意 → 退出，重开再问；能读全文；同意后旧数据都在；重启后不再询问。备份里能看到 ML Kit 的 `datatransport` 事件队列，说明它确实会排队上报数据，政策里必须写明 |
| F-09 Lint 报错 | **已修复** | 补上只在 Android 11 及以下声明的 COARSE 定位权限 | `lintRelease`：0 个错误，4 个警告（都是第一轮就有的） |
| F-07、F-08、F-10、F-11、F-12、F-13 | 未修复 | 不属于这次授权的「阻断和安全项」 | — |

#### 改动的文件

- 构建与配置：
  - `app/build.gradle.kts`：版本号、签名任务
  - `app/src/main/AndroidManifest.xml`：备份规则、COARSE 定位权限
  - `res/xml/backup_rules.xml`、`res/xml/data_extraction_rules.xml`（新文件）
  - `local.properties`：签名目录，这个文件不进 git
  - `docs/开发说明.md`：签名说明
- 同步：
  - `sync/Spake2.kt`（新文件）
  - `SyncPeer.kt`、`SyncModels.kt`、`RoomSyncStore.kt`、`FamilyManager.kt`
- 数据：
  - `data/SyncClock.kt`（新文件）
  - `AppDatabase.kt`：只新增了读取最大修改时间的查询，表结构不变，所以不需要数据库迁移
  - `ItemRepository.kt`、`LikeRepository.kt`、`SettingsRepository.kt`
- 界面：
  - `ui/privacy/PrivacyScreens.kt`（新文件）
  - `MainActivity.kt`、`XianjiApp.kt`、`ui/AppNav.kt`、`ui/me/AboutScreen.kt`、`ui/family/JoinScreen.kt`
  - 两份 `strings.xml`：同意页、隐私政策、「请升级」提示
- 测试（新文件）：`JoinSecurityTest`、`SyncClockTest`、`BackupRulesTest`

#### 最终构建与回归

被测构建：`app/build/outputs/apk/release/xianji-1.3.0.apk`，23,448,895 字节，2026-11-02 11:15（UTC−5）生成，R8 混淆开启，签名方式见 F-02。

| 检查 | 结果 |
| --- | --- |
| 单元测试 `testDebugUnitTest` | 113 个：112 通过、0 失败、1 跳过（联调工具，按设计跳过） |
| `lintRelease` | 0 个错误、4 个警告 |
| 在最终构建上重跑的模拟器用例 | 共 9 项，全部通过：<br>R2-01 从 1.2.0 覆盖升级（签名轮换），数据保留<br>R2-02 首次启动同意页<br>R2-03 不同意就退出，重开再问<br>R2-04 阅读政策全文，系统返回键正常<br>R2-05 同意后数据都在，重启后不再询问<br>R2-06 关于页显示版本号和政策入口<br>R2-07 输错邀请码有提示<br>R2-08 用正确邀请码通过 SPAKE2 加入，物品同步给家人<br>R2-09 吃完后同步、收到家人点赞通知 |
| 系统备份排除家庭身份 | 用 bmgr 本地传输实测通过 |
| 没在最终构建上重跑的 | 第一轮的 A-02 到 A-13、A-16 到 A-21（相册识别、编辑、旋转、权限、搜索、删除、提醒、深色模式等）。这些功能的代码这次没改，但按文档要求，它们不能算作最终构建通过 |

#### 修复后剩下的风险

- **签名：** 为了让 Android 8 的老用户也能升级，v2 签名仍然是旧的调试证书。只看 v2 签名的地方（比如 Google Play，部分应用市场可能也是）仍会认为是调试签名。要完全去掉旧证书，得把最低系统提到 Android 9。
- **密钥备份：** `F:\claude_env\keys` 里的四个文件一旦丢失，以后的版本就不能覆盖安装了，请马上另外备份。不要放进 git。
- **新旧版本加入：** 1.2.0 的手机不能用邀请码加入 1.3.0 的家庭，反过来也不行（会提示升级）。已经在同一个家庭里的手机，日常同步不受影响。
- **摇一摇加入：** 仍然没有密码学保护。主人只凭对方的称呼点同意，同一 Wi-Fi 下有人冒充或中间人拦截都可能骗过去。建议同意弹窗里再显示一个双方都能核对的短码。这次没有修。
- **隐私政策：** 是按代码实际行为起草的，没有经过法务审阅。「联系我们」指向「意见反馈」，而反馈邮箱（F-08）还是空的，上架前必须填上。
- **同步时钟：** 一台时间严重超前（比如调到 2099 年）的手机，会把全家同步用的修改时间都带到那个时间。比较结果仍然一致、正确，只是这个时间戳不再接近真实时间。这个时间戳不会显示给用户。

### 第三轮（2026-11-23，小修复）

#### 修复状态

| 编号 | 状态 | 怎么修的 | 回归证据 |
| --- | --- | --- | --- |
| F-08 意见反馈邮箱 | **已修复** | `app/build.gradle.kts` 填入 `2621393277@proton.me`，两份 `strings.xml` 隐私政策第九条同步写明该邮箱 | 构建产物 `BuildConfig.FEEDBACK_EMAIL` 已包含 `2621393277@proton.me`；模拟器点「Send feedback」可调起 Gmail 客户端（因未登录账号未能进写信页，记 BLOCKED） |
| F-07 保存防重入 | **已修复** | `EditState` 加 `saving` 标志，`canSave` 排除 `saving`/`saved`，`save()` 同步置位并在异常时复位；保存期间按钮禁用且忽略返回 | 模拟器上快速连点 3 次「Save」只生成 1 条物品（`qa/evidence/09-triple-tap-save-one-item.png`） |
| F-10 体验问题 | **部分修复** | `EditViewModel` 记录初始快照并提供 `hasChanges()`；编辑页有未保存改动时按系统返回键或顶部返回箭头均弹出「放弃修改？」确认弹窗。拒绝相机权限后的再次申请未修改 | 模拟器：有改动返回弹窗、点「Keep editing」保留内容、顶部返回箭头弹窗、点「Discard」放弃不保存、无改动直接返回均 PASS（`qa/evidence/08-discard-dialog.png`） |

#### 构建与回归

被测构建：`app/build/outputs/apk/release/xianji-1.3.0.apk`（已复制为 `dist/xianji-1.3.0.apk`），23,452,991 字节，2026-11-23 10:34（UTC−5）生成，R8 混淆开启；`aapt` 显示 `versionCode='4' versionName='1.3.0'`；`apksigner` 验证 v2/v3 签名通过，v3 签名者 `CN=Xianji, O=hxl-make`（RSA 3072，证书 SHA-256 `2de48ae9b3aadffefb1907f273ffab2d9801ea8f0b7046c81bc799ba31e51e82`）。

测试环境：模拟器 `xianjiprice`（Android 15 / API 35，系统语言英文，全新安装 `com.xianji.app`，未升级旧数据）。

| 检查 | 结果 |
| --- | --- |
| 单元测试 `testDebugUnitTest` | 113 个：112 通过、0 失败、0 错误、1 跳过（`DesktopPeerHarness`） |
| `lintRelease` | 0 个错误、4 个警告（`AppBundleLocaleChanges`、`ChromeOsAbiSupport`、`ObsoleteSdkInt`、`TypographyDashes`），证据见 `qa/evidence/lint-release-1.3.0-r3.txt` |
| 模拟器回归（全新安装） | R3-01 有改动按系统返回键弹「Discard changes?」：PASS（`qa/evidence/08-discard-dialog.png`）<br>R3-02 点「Keep editing」留在编辑页且保留输入：PASS<br>R3-03 点顶部返回箭头弹出「Discard changes?」：PASS<br>R3-04 点「Discard」返回首页且未保存：PASS<br>R3-05 无改动直接按系统返回键不弹窗返回：PASS<br>R3-06 快速连点 3 次「Save」仅保存 1 条物品：PASS（`qa/evidence/09-triple-tap-save-one-item.png`）<br>R3-07 「Me → Send feedback」核对收件人：BLOCKED（已验证调起 Gmail 客户端，但模拟器未登录邮箱账号，停在添加邮箱页无法进入写信界面） |

#### 改动的文件

- `app/build.gradle.kts`
- `app/src/main/java/com/xianji/app/ui/edit/EditViewModel.kt`
- `app/src/main/java/com/xianji/app/ui/edit/EditScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values-en/strings.xml`

### 第四轮（2026-11-24，重拍/换图择优识别与必填提示）

#### 改动内容

- **全入口拍照/选图自动识别与统一择优**：`ScanScreen` 新增 `ScanMode.RESCAN`（编辑页日期卡片「重拍识别 / 拍照识别日期」），且 `DATE` / `PHOTO` / `RESCAN` 三种模式均启用实时预览与成片 OCR；从相册选图不混入预览帧。`DateParser.pickBest` 按可靠度分档择优（`LABELED > COMPUTED > GUESSED(双日期) > GUESSED(单日期) > PRODUCTION_ONLY > 仅保质期/开封天数 > 空`）、同档精确到日优先于只到月、同精度选新结果，并在两张均无到期日时自动将「生产日期 + 保质期」互补合并推算到期日，同时补充任一方的「开封后 N 天」。
- **保护已确认日期**：已有保存日期或用户手动修改过日期后，点击照片「换图」不再静默覆盖原日期，而是在识别到不同日期时展示一键「使用」建议条；点击「重拍识别」或新建尚未手改日期时自动更新。
- **全应用必填提示与交互**：统一新增必填 `*` 标记、`FieldError` 就近红字提示与底部 `BottomActionBar` 缺失汇总（`还差：…`）；编辑页与加入家庭页提交按钮保持可点，未填完整时点击即标红框并自动滚动/聚焦首个缺失项，填完即时消错；创建家庭弹窗与修改称呼弹窗确认时同样就近提示。
- **资源清理**：移除未使用的 `scan_saving` 中英文字符串。

#### 构建与回归

被测构建：`app/build/outputs/apk/release/xianji-1.3.0.apk`（已同步覆盖 `dist/xianji-1.3.0.apk`），`23,457,087` 字节，2026-11-24 11:17:48（UTC−5）生成，R8 混淆开启；`aapt` 显示 `versionCode='4' versionName='1.3.0'`；`apksigner` 验证 v2/v3 签名通过，v3 签名者 `CN=Xianji, O=hxl-make`（RSA 3072，证书 SHA-256 `2de48ae9b3aadffefb1907f273ffab2d9801ea8f0b7046c81bc799ba31e51e82`）。

测试环境：模拟器 `xianjiprice`（Android 15 / API 35，系统语言英文，`adb install -r` 覆盖安装）。

| 检查 | 结果 |
| --- | --- |
| 单元测试 `testDebugUnitTest` | 118 个：117 通过、0 失败、0 错误、1 跳过（`DesktopPeerHarness`），含 `DateParserTest` 新增 5 个择优/互补/精度用例 |
| `lintRelease` | 0 个错误、4 个警告（`AppBundleLocaleChanges`、`ChromeOsAbiSupport`、`ObsoleteSdkInt`、`TypographyDashes`），`UnusedResources` 已消除，证据见 `qa/evidence/lint-release-1.3.0-r4.txt` |
| 模拟器回归（`xianjiprice`） | R4-01 空表单直接点「Save」弹出红框、就近提示、`Name *` 与底部「Missing: Expiry date, Name」：PASS（`qa/evidence/10-required-hints.png`）<br>R4-02 编辑页点「Scan date」从相册选葡萄干样图，识别为「Oct 1, 2021」，日期报错消退仅剩「Missing: Name」：PASS（`qa/evidence/11-rescan-date-found.png`）<br>R4-03 编辑页点照片「Change」换巧克力样图，自动识别并更新到期日为「Dec 13, 2014」：PASS（`qa/evidence/12-photo-replace-date.png`）<br>R4-04 输入名称「Raisin」后红框、`Please enter an item name` 与「Missing: Name」均消失，返回放弃不留脏数据：PASS |

### 第五轮（2026-11-26，1.4.0 原型功能补齐）

#### 改动内容

- **本地备份与恢复（对应 F-02 补充能力与原型 `Me` 页）**：新增 `data/BackupManager.kt` 与 `SettingsRepository.restoreBackup`，在「我的 → 物品与设置 → 备份与恢复」中通过系统文件选择器（SAF `CreateDocument` / `OpenDocument`）将未删除物品（含在用与已处理记录）、照片、点赞、家庭群消息与提醒设置打包导出为 `.zip` 或合并恢复。严格校验条目数量、体积上限与照片文件名（`SyncMerge.safePhotoName` 防路径穿越），且**不导出家庭身份与家庭密钥**（与 F-04 一致）。
- **邀请二维码 + 一键复制/分享 + 扫码加入（对应原型 `Invite` / `Join` 页）**：引入纯 Java 离线库 `com.google.zxing:core:3.5.3`（无原生库膨胀、无联网与遥测，隐私政策第四条保持准确），新增 `sync/InviteQr.kt`。邀请家人页实时渲染邀请二维码，并新增「复制邀请码」与「分享邀请」按钮；加入家庭页新增「扫码加入 / 扫一扫二维码」（`ScanMode.QR`，支持相机实时取景与相册选图），自动填入地址与 6 位邀请码，已填称呼时直接发起加入。
- **提醒页内直接一键处理（对应原型 `Alerts` 页）**：`DueItem` 新增向后兼容字段 `uid`（默认空串），`AlertsScreen` 对单件物品的快过期/已过期提醒匹配在用物品（优先 `uid`，兼容旧记录按名称+位置回退匹配），直接展示「吃完了/用完了」与「扔掉了」快捷按钮，处理后即时切换为「已标记吃完了 / 已标记用完了 / 已标记扔掉了」并标为已读。
- **家庭动态时间线与成员贡献数（对应原型 `Family` 页）**：新增 `ui/family/FamilyFeed.kt` 与 `ItemDao.observeAllNonDeleted()`（数据库仍为 v7，无需迁移），家庭页成员卡片右侧展示每人「添加了 N 件」，下方新增「家庭动态」时间线（按时间倒序汇总加入家庭、添加物品、吃完/用完/扔掉与点赞记录）。
- **工作区清理**：移除根目录遗留的未跟踪导出清单文件 `manifest-*.json`。

#### 构建与回归

被测构建：`app/build/outputs/apk/release/xianji-1.4.0.apk`（已同步复制为 `dist/xianji-1.4.0.apk`），`23,539,007` 字节，2026-11-26 05:58:21（UTC−5）生成，R8 混淆与资源压缩开启；`aapt` 显示 `versionCode='5' versionName='1.4.0'`；`apksigner` 验证 v2/v3 签名通过，v3 签名者 `CN=Xianji, O=hxl-make`（RSA 3072，证书 SHA-256 `2de48ae9b3aadffefb1907f273ffab2d9801ea8f0b7046c81bc799ba31e51e82`）。

测试环境：模拟器 `xianjiprice`（Android 15 / API 35，系统语言英文，从 `1.3.0` 执行 `adb install -r` 覆盖升级，测试后已恢复原有单机物品状态并安全关机）。

| 检查 | 结果 |
| --- | --- |
| 单元测试 `testDebugUnitTest` | 127 个：126 通过、0 失败、0 错误、1 跳过（`DesktopPeerHarness`），新增 `BackupManagerTest`、`InviteQrTest`、`FamilyFeedTest`、`AlertMatchTest` |
| `lintRelease` | 0 个错误（业务代码仅原有的 `AppBundleLocaleChanges`、`ChromeOsAbiSupport`、`ObsoleteSdkInt`、`TypographyDashes` 警告，无 `UnusedResources`），证据见 `qa/evidence/lint-release-1.4.0.txt` |
| 模拟器回归（`xianjiprice`） | R5-01 `1.3.0 → 1.4.0` 覆盖升级成功，原有物品（Yogurt）与未读提醒保留，关于页显示 `1.4.0`，零崩溃：PASS<br>R5-02 提醒页单件过期提醒直接显示「Ate it / Tossed it」按钮，点击「Ate it」即时变为「Marked as eaten」并消去未读红点：PASS（`qa/evidence/13-alerts-inline-actions.png`、`qa/evidence/14-alerts-marked-eaten.png`）<br>R5-03 「Me → Backup & restore」展示导出/恢复说明与入口弹窗：PASS（`qa/evidence/15-me-backup-dialog.png`）<br>R5-04 「Join a family」展示「Scan QR code」卡片与入口：PASS（`qa/evidence/16-join-qr-card.png`）<br>R5-05 创建家庭后成员列表显示「Added 1」，下方展示「Family activity」时间线；「Invite family」渲染实时二维码，点「Copy code」将 6 位邀请码写入系统剪贴板：PASS（`qa/evidence/18-family-feed-and-counts.png`、`qa/evidence/19-invite-qr-and-copied.png`） |

---

## 七、性能（只供参考，不作上线判断）

| 指标 | 测量值 | 环境 | 建议阈值（待你确认） |
| --- | --- | --- | --- |
| 冷启动（`am start -W` TotalTime） | 694 ms，只测了 1 次 | 模拟器、release 构建、刚升级完 | 中端真机 ≤ 1.5 秒 |
| 内存（`dumpsys meminfo` TOTAL PSS） | 约 103 MB（105,196 KB） | 模拟器，跑完多个流程后 | 真机长时间使用不持续上涨 |
| 安装包大小 | 23.4 MB | 只含 ARM ABI | — |
| 相册识别耗时 | 没有计时 | | 真机从拍照到出结果 ≤ 2 秒 |

模拟器数据不代表真机性能、耗电和发热，这些都还没验证。

---

## 八、分平台门禁与结论

### Android 模拟器阶段：未完成

运行层统计（第 3.2 节）：

| 状态 | 数量 |
| --- | --- |
| PASS | 21 |
| FAIL | 0 |
| BLOCKED | 3 |
| NOT_RUN | 10 |
| 适用合计 | 34 |

执行覆盖率 =（21 + 0）/ 34 = 62%；通过率 = 21 / 21 = 100%。已执行的用例都通过，但还有 13 个没执行或受阻，所以不能判定这一阶段通过。

### Android 正式上线：C（阻断）

| 门禁 | 状态 |
| --- | --- |
| 核心功能和业务不变量 | 部分通过（不变量依赖设备时钟，F-05） |
| 没有未解决的 P0/P1 | **不满足**：F-01、F-02 |
| 边界、权限、生命周期、升级迁移 | 模拟器上主要项目通过；低版本系统没测 |
| 真机和真实硬件 | 未验证 |
| 安全与隐私 | **不满足**：F-03、F-04、F-06 |
| 发布包构建、签名、版本、配置 | **不满足**：F-01、F-02、F-08、F-09 |
| 渠道要求 | 渠道未定 |
| 应急处置 | 没有方案。APK 直接分发没有分阶段发布，也没有远程开关；数据库迁移不可逆（v7 的 App 不能降级回 1.2.0）。出了问题只能尽快发修复版本 |

### iOS：未开发

没有代码、没有构建、没有运行。iOS 正式上线不在本次范围。

### 整体

本次只能考虑 Android 单独发布，当前结论 **C**。建议按下面顺序推进：

1. 决定签名方案（F-02），改版本号（F-01）。
2. 提交代码，固定验收基线。
3. 决定发布渠道；如果上国内应用市场，补隐私政策和同意弹窗（F-06）。
4. 决定要不要修 F-03、F-04、F-05，修的话补回归测试。
5. 两台真机补测核心流程。
6. 补跑本轮没执行的模拟器用例。
7. 由独立审查人复审。

---

## 证据

- 证据文件放在 `qa/evidence/`：截图 01–05、`lint-release.txt`，以及联调工具日志 `family-harness-log.txt`、`family-harness-state.txt`。
- 命令和输出（都在本轮执行）：
  - `gradle --offline :app:testDebugUnitTest`：99 个测试，0 失败，退出码 0。
  - `:app:assembleRelease`：BUILD SUCCESSFUL。
  - `:app:lintRelease`：Lint found 1 errors, 4 warnings。
  - `apksigner verify --print-certs`：两份 APK 都是 `CN=Android Debug`。
  - `dumpsys alarm`、`dumpsys notification`：输出摘录写在用例表的「证据或说明」列。
- 报告里没有密钥、密码或真实个人数据。
