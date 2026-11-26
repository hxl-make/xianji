# 鲜记 · 视频素材库（Video Asset Library）

本目录集中归档「鲜记 · 保质期提醒」项目的**全部宣传成片、历史版本草稿、通用风格样片、实机功能演示录屏、配音与界面源素材，以及可一键复用的自动化渲染脚本**。

详细的配色、排版、HUD 动效、音效设计与实机字幕录制规范见 **[视频风格说明（STYLE_GUIDE.md）](STYLE_GUIDE.md)**。

---

## 目录结构

```text
videos/
├── README.md                          # 素材库总览与目录索引（本文档）
├── STYLE_GUIDE.md                     # 视频视觉、动效、音频与实机录屏风格规范说明
├── promo/                             # 横屏宣传视频（1920×1080 · 30fps）
│   ├── xianji-promo-1.4.0.mp4         # 【最新成片】v1.4.0 完整介绍宣传片（69秒 · 中文配音 + 赛博音效 + 字幕）
│   ├── xianji-promo-1.2.0-draft.mp4   # 【历史初稿】v1.2.0 宣传片草稿（35秒 · 带转场/按键音效，未合入人声）
│   └── cyber-style-sample.mp4         # 【风格样片】通用赛博 HUD 动效模板参考（NEON.SYS v1.0 · 13秒）
├── clips/                             # 竖屏分功能实机录屏（1080×2400 · 带顶部蓝底演示字幕）
│   ├── clip1-拍照识别.mp4              # 拍照实时识别与确认保存（52秒）
│   ├── clip2-首页.mp4                  # 首页状态统计、位置筛选与一键吃完/扔掉（45秒）
│   ├── clip3-开封.mp4                  # 开封后另算保质期演示（34秒）
│   ├── clip4-提醒.mp4                  # 到期合并提醒通知与提醒记录页（46秒）
│   ├── clip5-邀请家人.mp4              # 摇一摇申请与同意加入家庭同步（72秒）
│   ├── clip6-家庭群.mp4                # 家庭群聊天与 @家人 提醒（48秒）
│   └── clip7-深色模式.mp4              # 系统深色模式界面演示（28秒）
├── scripts-and-copy/                  # 旁白文稿与分镜时间轴
│   ├── 旁白稿-1.4.0.md                 # v1.4.0 九大章节完整分镜表与旁白台词（69秒）
│   ├── 旁白稿-1.2.0.md                 # v1.2.0 初始分镜旁白稿与录音建议（35秒）
│   └── timeline-1.4.0.json            # 逐句毫秒级语音起止时间与双色字幕配置数据
├── assets/                            # 原始制作素材（界面图、配音音频、分镜预览图）
│   ├── screens/                       # v1.4.0 新增功能高清中文界面图（1080×2400）及可编辑 HTML 源
│   │   ├── screen_medicine_zh.png     # 吃药提醒与价格设置界面
│   │   ├── screen_invite_qr_zh.png    # 邀请家人（摇一摇 + 6位码 + 一键复制 + 二维码）
│   │   ├── screen_family_feed_zh.png  # 家庭页（成员添加件数 + 家庭动态时间线）
│   │   ├── screen_me_backup_zh.png    # 我的页 + 本地 .zip 备份与恢复弹窗
│   │   └── html/                      # 上述 4 张界面图对应的离线 HTML 原型源码
│   ├── voiceover/                     # 中文配音与混音音轨
│   │   ├── 01_hook.mp3 ~ 13_outro.mp3 # 13 段独立中文神经网络配音分句（XiaoxiaoNeural）
│   │   └── final_mix.m4a              # 完整 69 秒立体声混音母带（人声 + 赛博音效 + 自动闪避氛围底乐）
│   └── storyboards/                   # 13 张 1080p 关键分镜定妆图（便于在网页端快速浏览全片画面）
│       └── 01_hook.jpg ~ 13_outro.jpg
└── generator/                         # 自动化视频生成管线（Python + Pillow + Edge-TTS + FFmpeg）
    ├── prepare_assets.py              # 自动合成配音、裁切静音计算时间轴，并用无头 Edge 渲染界面图
    └── render_promo_video.py          # 渲染赛博 HUD 动画帧、程序化合成音效并调用 FFmpeg 输出 MP4
```

---

## 已收录视频清单

| 文件路径 | 类型 | 分辨率 | 时长 | 说明 |
|---|---|---|---|---|
| [promo/xianji-promo-1.4.0.mp4](promo/xianji-promo-1.4.0.mp4) | 主宣传片（最新） | `1920×1080` | `01:09` | 覆盖 `v1.4.0` 全部核心功能，含中文旁白、双色字幕与赛博音效 |
| [promo/xianji-promo-1.2.0-draft.mp4](promo/xianji-promo-1.2.0-draft.mp4) | 宣传片历史初稿 | `1920×1080` | `00:35` | `v1.2.0` 阶段四模块初稿（带音效与字幕，未配人声） |
| [promo/cyber-style-sample.mp4](promo/cyber-style-sample.mp4) | 视觉风格样片 | `1920×1080` | `00:13` | 赛博科技 HUD 通用宣传模板样片，可作为新项目短片参考 |
| [clips/clip1-拍照识别.mp4](clips/clip1-拍照识别.mp4) | 功能实机录屏 | `1080×2400` | `00:52` | 包装日期识别、自动推算到期日与保存 |
| [clips/clip2-首页.mp4](clips/clip2-首页.mp4) | 功能实机录屏 | `1080×2400` | `00:45` | 首页统计卡片、按存放位置筛选、吃完/扔掉处理与撤销 |
| [clips/clip3-开封.mp4](clips/clip3-开封.mp4) | 功能实机录屏 | `1080×2400` | `00:34` | 设置开封后保质期与点击「我开封了」自动提前到期日 |
| [clips/clip4-提醒.mp4](clips/clip4-提醒.mp4) | 功能实机录屏 | `1080×2400` | `00:46` | 每日定时合并通知与提醒历史记录 |
| [clips/clip5-邀请家人.mp4](clips/clip5-邀请家人.mp4) | 功能实机录屏 | `1080×2400` | `01:12` | 局域网摇一摇发出申请、弹窗同意加入与双机同步 |
| [clips/clip6-家庭群.mp4](clips/clip6-家庭群.mp4) | 功能实机录屏 | `1080×2400` | `00:48` | 家庭群即时聊天与 `@` 提醒通知 |
| [clips/clip7-深色模式.mp4](clips/clip7-深色模式.mp4) | 功能实机录屏 | `1080×2400` | `00:28` | 跟随系统切换深色模式视觉效果 |

---

## 快速重新生成或改版

后续版本升级（如 `v1.5.0`）需要更新宣传片时，只需安装 Python 依赖并按顺序执行 `generator/` 下的两个脚本：

```powershell
pip install pillow numpy scipy imageio-ffmpeg edge-tts

# 1. 修改文案或 HTML 界面后，重新生成分句配音、时间轴与 1080×2400 界面图
python videos/generator/prepare_assets.py

# 2. 渲染 1080p 30fps 全片并自动混音输出 promo/xianji-promo-1.4.0.mp4
python videos/generator/render_promo_video.py
```
