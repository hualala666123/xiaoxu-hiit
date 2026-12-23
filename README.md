# 小栩 HIIT（Xiaoxu HIIT）

**围绕 Polar H10 胸带的深度心率训练 Android App —— 轻量、专注、本地优先**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-blue.svg)](https://kotlinlang.org/)
[![Android API 28+](https://img.shields.io/badge/Android-API%2028%2B-green.svg)](https://www.android.com/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack-Compose-4285F4.svg)](https://developer.android.com/jetpack/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

小栩 HIIT 是一款通过 BLE 直连 Polar H10 胸带的原生 Android 应用：支持基于阶段的心率区间训练、HIIT 间歇与稳态有氧模板、实时心率反馈与区间提醒、训练历史与复盘、AI 跟练与 AI 教练，以及实验性的单导联心电图（ECG）记录与分析。不做臃肿的通用健身功能，把心率训练做深。

## 来源与致谢

本项目是基于开源项目 **[bri-b-dev/polar-bear](https://github.com/bri-b-dev/polar-bear)** 二次开发的衍生作品，感谢原作者 **bri-b-dev** 开源了这份扎实的 Polar H10 训练 App 骨架。

我们直接沿用了原项目的包名 `dev.bri.polarbear`、整体工程结构，以及以下核心基础（部分文件原样保留，部分在原有基础上重构扩展）：

- **BLE 连接与 Polar H10 心率采集**：GATT 连接、自动重连、HR Measurement（0x2A37）解析、电量读取
- **心率区间与训练模板**：自定义区间、阶段与重复块模板、模板编辑/复制/排序
- **训练执行引擎**：阶段计时、区间提醒、手动跳过、重复块退出、前台服务与常驻通知
- **训练历史与数据层**：Room 数据库、区间快照、历史记录与导出
- **需求文档与实现规划**：`docs/requirements-spec.md`、`docs/plan/`

在原作者工作的基础上，本仓库重做了界面与交互，并新增/重构了 AI 跟练（跨轮调整、加时/结束由用户确认）、AI 教练对话、训练后心率复盘、多语言、心电图（Polar PMD 原始波形采集、HRV 分析、AI 总结与可追问解读）等功能。原项目 README 标注为 MIT 许可（原仓库当时未附 LICENSE 文件），本项目同样以 MIT 许可发布，详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。

## 功能

- **Polar H10 直连**：BLE-GATT 连接、自动重连、电量显示；支持与 Polar Beat 同时连接（双连接）
- **心率区间**：自定义区间名称、颜色、百分比范围
- **训练模板**：阶段 + 重复块（如 6×[高强度 → 恢复]）、HIIT 与稳态有氧模板、AI 定制/导入模板
- **训练执行**：实时心率、阶段倒计时、区间越界提醒（视觉/声音/震动）、手动跳段、息屏保持
- **AI 跟练**：AI 观察前几轮与剩余计划，调整未开始轮次；有氧加时与提前结束由 AI/本地给出建议、用户确认后生效
- **AI 教练**：DeepSeek 驱动的对话式教练，可分析单次/近期训练、定制模板、按需联网搜索与查询本地训练记录
- **训练历史与复盘**：本地 Room 存储、心率曲线、区间停留、高强度达标率、CSV/TCX 导出
- **心电图（实验，仅支持博能 Polar H10）**：Polar PMD 130 Hz 原始波形采集、本地 HR/HRV 分析、波形回看、CSV 导出、历史记录可删除、一次性 AI 总结 + AI 教练可追问解读（发送原始波形与逐拍 RR 间期）；不构成医疗诊断
- **更多功能**：呼吸训练、训练后心率恢复 HRR、静息心率测量（规划中）；传感器调试日志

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
│   ├── service/         # 训练/心电前台服务
│   ├── ui/              # Compose 页面、组件、主题
│   ├── viewmodel/       # 各页面 ViewModel
│   └── workout/         # 训练执行、区间、模板校验
├── app/src/test/        # JVM 单元测试
├── docs/                # 需求与设计文档
├── CHANGELOG.md
├── LICENSE
├── NOTICE
└── README.md
```

## 免责声明

本应用仅用于个人训练与恢复参考，不构成医疗诊断或治疗建议。心电图（单导联）与 AI 解读不能替代医生或医院检查；如有胸痛、心悸、晕厥等不适，请及时就医。

## 许可证

[MIT](LICENSE) © 2026 bri-b-dev（原 Polar Bear 项目）与 hualala666123（小栩 HIIT 修改）
