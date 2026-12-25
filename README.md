<div align="center">

# 小栩 HIIT

**围绕 Polar H10 胸带的深度心率训练 Android App —— 轻量、专注、本地优先**

[![Release](https://img.shields.io/badge/release-v1.14.1-2C2C2A.svg)](https://github.com/hualala666123/xiaoxu-hiit/releases/tag/v1.14.1) [![Download APK](https://img.shields.io/badge/download-APK%20v1.14.1-639922.svg)](https://github.com/hualala666123/xiaoxu-hiit/releases/download/v1.14.1/Xiaoxu-HIIT-1.14.1.apk) [![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF.svg)](https://kotlinlang.org/) [![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84.svg)](https://www.android.com/) [![Jetpack Compose](https://img.shields.io/badge/Jetpack-Compose-4285F4.svg)](https://developer.android.com/jetpack/compose) [![BLE Heart Rate](https://img.shields.io/badge/BLE-Heart%20Rate%200x180D-E24B4A.svg)](#设备兼容性) [![ECG: Polar H10](https://img.shields.io/badge/ECG-Polar%20H10%20only-0E9384.svg)](#心电图-ecg实验性仅支持博能-polar-h10)

</div>

小栩 HIIT 是一款通过 BLE 直连心率设备的原生 Android 应用。**常规心率训练不绑定品牌**：任何遵循标准蓝牙心率服务（Heart Rate Service `0x180D`）的设备都能用——包括各类**心率带**，以及支持**心率广播**的**手表、手环**。它不做臃肿的通用健身功能，而是把「心率训练」这一件事做深：阶段化心率区间训练、HIIT 间歇与稳态有氧模板、实时心率反馈、训练后复盘、**AI 跟练**（AI 根据前几轮和剩余计划现场调整强度）与 **AI 教练**。

只有实验性的**单导联心电图（ECG）**依赖 Polar PMD 私有协议，**仅支持博能 Polar H10** 胸带；其余功能对所有标准 BLE 心率设备开放。

> **一句话**：一个没有账号、没有广告、数据只存在手机里的 Polar H10 训练器——心率测得准、区间看得懂、AI 能真的调整接下来的训练。

## 目录

- [界面预览](#界面预览)
- [它和普通健身 App 有什么不同](#它和普通健身-app-有什么不同)
- [核心功能](#核心功能)
- [设备兼容性](#设备兼容性)
- [三档训练模式](#三档训练模式)
- [AI 跟练：让模型看完整局面](#ai-跟练让模型看完整局面)
- [AI 教练：可对话、可导入模板](#ai-教练可对话可导入模板)
- [心电图 ECG（实验性，仅支持博能 Polar H10）](#心电图-ecg实验性仅支持博能-polar-h10)
- [隐私与数据](#隐私与数据)
- [下载与安装](#下载与安装)
- [构建](#构建)
- [目录结构](#目录结构)
- [来源与致谢](#来源与致谢)
- [免责声明](#免责声明)
- [许可证](#许可证)

## 界面预览

以下截图按 **v1.13.4 实际界面与文案** 还原，原图位于 [`docs/screenshots/`](docs/screenshots)，完整图文介绍见 [`docs/index.html`](docs/index.html)。

| 首页 · 一屏开始 | 训练中 · AI 跟练 | 训练完成 · 复盘 | AI 教练 · 可对话 |
|:--:|:--:|:--:|:--:|
| <img src="docs/screenshots/01-home.png" width="190" alt="首页"> | <img src="docs/screenshots/02-workout.png" width="190" alt="AI 跟练训练中"> | <img src="docs/screenshots/03-finish.png" width="190" alt="训练完成"> | <img src="docs/screenshots/04-ai-coach.png" width="190" alt="AI 教练"> |
| 心率带连接与当前心率、当前模板阶段、标准 / 智能 / AI 跟练三档模式切换、AI 教练入口 | 阶段倒计时与有效累计、实时心率与区间、AI 在线状态与现场调整说明，随时「问 AI」 | 总时长、完成轮数、平均 / 最高心率、高强度达标率、每轮用时与 AI 调整轨迹 | 确认后发送训练数据，分析趋势、给建议；训练模板以 JSON 卡片一键导入 |

| 更多功能 · 实验区 | 心电图 · 实时记录 | 心电图 · 详情与 AI | 历史记录 · 趋势 |
|:--:|:--:|:--:|:--:|
| <img src="docs/screenshots/05-more-features.png" width="190" alt="更多功能"> | <img src="docs/screenshots/06-ecg-record.png" width="190" alt="心电图记录"> | <img src="docs/screenshots/07-ecg-detail.png" width="190" alt="心电图详情"> | <img src="docs/screenshots/08-history.png" width="190" alt="历史记录"> |
| 实验性功能统一收纳：心电图 ECG、呼吸训练 / HRR / 静息心率（规划中）、传感器调试日志 | 实时 130 Hz 波形、当前心率与 RR 间期、信号质量与电极接触提示，后台 / 锁屏继续记录 | 波形回看、平均 / 最低 / 最高心率、RMSSD、噪声占比；一次性「AI 总结」或「问 AI 教练」 | 近 7 天汇总、按时间 / 模式筛选、单次复盘，可把最近 5 次一键发给 AI 看趋势 |

## 它和普通健身 App 有什么不同

- **只围绕心率做文章**：没有饮食记账、没有体重腰围、没有排行榜和社交、不做通用力量动作库；只把 HIIT、稳态有氧和心率复盘做到专业。
- **AI 是现场主判，不是固定阈值**：AI 跟练模式下，模型会看前几轮完成情况与剩余计划，判断「这是偶发一轮没练顺，还是后面几轮都该改」，并直接调整**尚未开始**的轮次；本地只负责安全边界、预算、状态校验与故障兜底。
- **重要决定由你点头**：加时、提前结束整场、AI 请求确认的操作，都会弹确认框；发送给 AI 的内容在发送前可预览。
- **本地优先**：训练记录、模板、心率区间、心电原始波形与 AI 对话都存在手机本地；唯一的外部请求是你主动触发的 DeepSeek API 调用。
- **不绑定品牌**：常规训练支持任何标准 BLE 心率设备（`0x180D`）——心率带、能广播心率的手表与手环；ECG 仅支持博能 Polar H10。

## 核心功能

### 心率训练
- **通用 BLE 心率设备直连**：连接任何提供标准心率服务（`0x180D`）的设备，包括心率带与支持心率广播的手表 / 手环；支持自动重连、电量显示（设备提供电量服务时），Polar H10 还可与 Polar Beat 同时连接（双连接）
- **心率区间**：自定义区间名称、颜色、百分比范围
- **训练模板**：阶段 + 重复块（如 `6×[高强度 → 恢复]`）、HIIT 与稳态有氧模板、AI 定制 / 导入模板
- **训练执行**：实时心率、阶段倒计时、区间越界提醒（视觉 / 声音 / 震动）、手动跳段、息屏保持、前台服务与常驻通知
- **训练历史与复盘**：本地 Room 存储、心率曲线、区间停留、高强度达标率、每轮用时、CSV / TCX 导出；历史记录保留当时的心率区间快照

### 训练中的 AI 跟练
- 实时显示 AI 在线状态、当前阶段的 AI 判断与调整说明（如「原目标 01:00 → 本轮终点 01:15，AI +15 秒」）
- 训练中可随时打开「问 AI」对话，支持语音播报
- 训练结束后展示 AI 对每一轮的现场调整轨迹

### 更多功能（实验区）
- **心电图 ECG**（实验性，仅支持博能 Polar H10）
- **呼吸训练 / 训练后心率恢复 HRR / 静息心率测量**（规划中）
- **传感器调试日志**：查看 BLE 与 Polar PMD 通信日志，便于排查连接问题

## 设备兼容性

**常规心率训练（区间 / 模板 / 实时反馈 / AI 跟练 / AI 教练 / 历史复盘）不挑设备**：只要设备提供标准蓝牙心率服务（Heart Rate Service `0x180D`，Heart Rate Measurement `0x2A37`），App 就能扫描并连接。

| 设备类型 | 常规心率训练 | 心电图 ECG | 说明 |
| --- | :--: | :--: | --- |
| 标准 BLE 心率带（Polar H10 及其他品牌） | ✅ | 仅 Polar H10 | 胸带式心率带读数稳定，推荐用于 HIIT |
| 支持心率广播的手表 / 手环 | ✅ | ❌ | 在手表 / 手环上开启「心率广播」后，App 会把它当作标准心率设备连接 |
| Polar H10（胸带） | ✅ | ✅ | 唯一支持 Polar PMD 130 Hz 原始心电波形的设备；支持与 Polar Beat 双连接 |
| 仅支持私有协议、不提供 `0x180D` 的设备 | ❌ | ❌ | 无法连接 |

- 扫描时会按标准心率服务过滤，只列出真正在广播心率的设备；手表 / 手环需要先在设备端开启心率广播
- 电量显示取决于设备是否提供标准电量服务（`0x180F`）；不提供时只显示连接状态
- AI 跟练、智能心率模式依赖连续、可信的实时心率；心率带（尤其 Polar H10）的连续性是手表 / 手环无法比拟的，追求训练质量时建议优先使用心率带

## 三档训练模式

同一个模板，可以用三种方式执行——从纯计时到 AI 现场接管。

| 模式 | 高强度怎么算 | 恢复怎么切 | 适合 |
| --- | --- | --- | --- |
| **标准计时** | 按模板固定时长，到点切换；心率只做显示和越界提醒 | 固定时长 | 熟悉流程、不想被干预 |
| **智能心率** | 心率进入有效区间才开始累计有效秒数，达到目标才进恢复；最长到上限 | 最短时长后心率回落达标可提前，否则到模板时长 | 想要「按心率算完成度」的标准 HIIT |
| **AI 跟练** | AI 根据前几轮和剩余计划现场判断：收下 / 追加 / 提前收；可调整未开始轮次的目标与恢复上限 | AI 按恢复回落情况延长或缩短上限 | 想有人盯场、动态调整强度 |

## AI 跟练：让模型看完整局面

短间歇按时间切段；长间歇和稳态有氧时，AI 会拿到已完成的轮次、当前心率与恢复情况、剩余计划，一起判断接下来该怎么练。

- 可调整本重复块中**尚未开始**的轮次：轮数、单轮目标时长、强度区间、恢复上限
- 高强度到达目标后：建议收下或再追加；心率偏高 / 掉速时建议提前收
- 恢复阶段：按回落速度延长或缩短上限，减少无效等待
- 稳态有氧：累计有效在区时间，到目标后由 AI 建议是否加时；**加时和提前结束都需要你确认**
- 训练中可随时打开「问 AI」对话，也可以查看 AI 现场判断轨迹；支持语音播报
- 本地只负责安全边界、预算、状态校验与故障兜底；AI 不可用时自动退回本地规则

## AI 教练：可对话、可导入模板

内置 DeepSeek API 客户端（自己填 Key，费用走自己的账号）。可以分析单次训练、总结最近 5 次趋势，或按你的年龄、最大心率、现有模板定制训练方案。

- 每次发送前显示确认框，列出将发送的内容与完整提示词
- 回复里的模板以 JSON 代码块给出，App 校验后渲染成卡片，一键导入模板库
- 可选联网搜索（DeepSeek 内置工具）和本地训练记录查询（本机工具调用）
- 对话保存在本机（最多 20 个会话），支持思考过程展示与 token 用量统计
- 训练中也可随时「问 AI」，结合当前训练上下文继续追问

## 心电图 ECG（实验性，仅支持博能 Polar H10）

通过 Polar PMD 私有 GATT 服务直接读取 H10 的单导联原始波形（µV），本地完成 R 波检测、心率、RMSSD / SDNN、噪声 / 伪差与节律不齐比例、信号质量分级。

- 实时波形预览与平滑滚动；记录支持暂停 / 继续，单次最长 10 分钟，后台 / 锁屏继续记录
- 原始波形存为应用私有二进制文件（130 Hz × 2 字节 ≈ 260 B/s），Room 只存元数据
- 详情页波形回看（10 秒窗口 / 整段总览）、CSV 导出、历史记录可删除
- **一次性 AI 总结**：标题 + 结论 + 要点，存在记录里，可重新总结
- **问 AI 教练**：可追问的对话式解读；首条消息附带本地指标、前 20 秒逐点波形（约 65 Hz 抽取）与逐拍 RR 间期；完整 130 Hz 文件不上传
- 仅支持博能 Polar H10 胸带；**不构成医疗诊断**

## 隐私与数据

- 训练记录、模板、心率区间、心电原始文件与 AI 对话全部保存在设备本地（Room SQLite + 应用私有目录）
- 没有账号体系、没有后端、没有云同步
- 唯一的外部请求是你主动触发的 DeepSeek API 调用；API Key 也只存在本机
- 支持多语言界面

**技术栈**：Kotlin 2.0 · Jetpack Compose（Material 3）· Room · Navigation Compose · Accompanist Permissions · Coroutines / Flow。BLE 与 Polar PMD 协议、DeepSeek 客户端（HttpURLConnection + SSE）、波形绘制均为自实现，无重型第三方库。

**测试**：63 项 JVM 单元测试覆盖 Polar PMD 协议、心率区间与训练统计、AI 跨轮适配、模板校验与导入、心电分析与提示词构建等核心逻辑。

## 下载与安装

- 最新安装包：[Release v1.14.1 · Xiaoxu-HIIT-1.14.1.apk](https://github.com/hualala666123/xiaoxu-hiit/releases/download/v1.14.1/Xiaoxu-HIIT-1.14.1.apk)
- 运行要求：Android 8.0+（minSdk 26），需要蓝牙 BLE 与一台标准 BLE 心率设备（心率带，或开启心率广播的手表 / 手环）；心电图 ECG 仅支持博能 Polar H10；AI 功能需要自备 DeepSeek API Key 和网络
- 版本变更见 [CHANGELOG.md](CHANGELOG.md)

## 构建

环境要求：JDK 21、Android SDK（API 35）、Android 设备或模拟器（API 26+）。

```bash
./gradlew :app:assembleDebug
./gradlew :app:installDebug
./gradlew :app:testReleaseUnitTest
```

Release 构建通过环境变量读取签名信息：`KEYSTORE_FILE`、`ANDROID_KEY_ALIAS`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_PASSWORD`（未设置时生成未签名包）。

## 目录结构

```
polar-bear/
├── app/src/main/java/dev/bri/polarbear/
│   ├── ai/              # DeepSeek 客户端、提示词、AI 跟练与 AI 教练
│   ├── ble/             # BLE 连接、Polar PMD 心电协议、调试日志
│   ├── data/            # Room 数据库、实体、模板存储
│   ├── ecg/             # 心电录制、分析、文件存储、AI 总结
│   ├── service/         # 训练 / 心电前台服务
│   ├── ui/              # Compose 页面、组件、主题
│   ├── viewmodel/       # 各页面 ViewModel
│   └── workout/         # 训练执行、区间、模板校验
├── app/src/test/        # JVM 单元测试
├── docs/                # 需求与设计文档、界面截图（screenshots/）、图文介绍页（index.html）
├── CHANGELOG.md
├── LICENSE
├── NOTICE
└── README.md
```

## 来源与致谢

本项目是基于开源项目 **[bri-b-dev/polar-bear](https://github.com/bri-b-dev/polar-bear)** 二次开发的衍生作品，感谢原作者 **bri-b-dev** 开源了这份扎实的 Polar H10 训练 App 骨架。

**沿用的基础**（部分文件原样保留，部分在原有基础上重构扩展）：

- **BLE 连接与心率采集**：GATT 连接、自动重连、HR Measurement（0x2A37）解析、电量读取（适配标准 0x180D 心率设备）
- **心率区间与训练模板**：自定义区间、阶段与重复块模板、模板编辑 / 复制 / 排序
- **训练执行引擎**：阶段计时、区间提醒、手动跳过、重复块退出、前台服务与常驻通知
- **训练历史与数据层**：Room 数据库、区间快照、历史记录与导出
- **需求文档与实现规划**：`docs/requirements-spec.md`、`docs/plan/`
- 原项目包名 `dev.bri.polarbear` 与整体工程结构

**在此基础上新增 / 重构**：

- 重做界面与交互（Compose Material 3，统一设计语言）
- AI 跟练：跨轮判断、未开始轮次调整、加时 / 结束由用户确认、现场判断轨迹、语音播报
- AI 教练：DeepSeek 对话、训练数据确认后发送、模板 JSON 卡片一键导入、联网搜索与本地记录查询
- 训练后心率复盘与最近 5 次趋势总结
- 多语言支持
- 心电图：Polar PMD 130 Hz 原始波形采集、本地 HR / HRV 分析、波形回看、CSV 导出、历史删除、一次性 AI 总结与可追问解读

原项目 README 标注 MIT 许可（原仓库当时未附 LICENSE 文件），本项目同样以 MIT 许可发布，原版权与修改说明见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。

## 免责声明

本应用仅用于个人训练与恢复参考，不构成医疗诊断或治疗建议。心电图（单导联）与 AI 解读不能替代医生或医院检查；如有胸痛、心悸、晕厥等不适，请及时就医。

Polar H10 为 Polar Electro Oy 的商标，本项目与 Polar 无关联。

## 许可证

[MIT](LICENSE) © 2026 bri-b-dev（原 Polar Bear 项目）与 hualala666123（小栩 HIIT 修改）
