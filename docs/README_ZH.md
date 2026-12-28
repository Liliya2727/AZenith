<p align="center">
  <img src="../mainfiles/module.banner.jpg" alt="AZenith 横幅" width="100%">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Status-Stable-green?style=for-the-badge" alt="状态">
  <img src="https://img.shields.io/badge/License-Apache%202.0-blue?style=for-the-badge" alt="许可证">
  <img src="https://img.shields.io/badge/Android-10+-blue?style=for-the-badge&logo=android" alt="Android 版本">
  <img src="https://img.shields.io/github/downloads/Liliya2727/AZenith/total?style=for-the-badge" alt="下载次数">
</p>

<p align="center">
  <strong>简体中文</strong> · <a href="../README.md">English</a> · <a href="README_RU.md">Русский</a>
</p>

---

## 概述

**AZenith** 是一款面向 Android 的全能（All-In-One，AIO）通用性能模块。它可在不同设备和 ROM 上运行，并尊重你的偏好：不强制启用任何优化，每项调整均由你选择开启，完全由你掌控。

它将两个 Rust 守护进程与一个支持 **84 种语言** 的 Material 3 Expressive 管理应用配合使用：**archdaemon** 负责性能配置、ThermalCore、待机充电（Standby Charge）、FPS 录制、录屏与触控宏，**sysdaemon** 负责纯 Binder 应用监控和多源 FPS 客户端。两者通过直接 Rust Binder IPC 协同工作，在游戏运行时自动切换性能配置、调整内核调度、记录真实的帧时间统计，并在屏幕上显示游戏内 AZenith Space 与侧边栏浮层，同时避免在热路径中反复启动 shell。

---

## 功能

### 游戏空间

基于 Material 3 Expressive 的横屏、优先支持游戏手柄的外壳界面。界面流畅而富有表现力，包含弹性动画、动态配色和通知样式卡片。从管理应用启动后，本次会话的其余部分交由浮层服务管理。为手柄用户设计：支持方向键／摇杆导航、A 确认、B 返回、L1/R1 切换标签页，无需触控操作。

- **一站式仪表盘**：横屏一页即可查看游戏库卡片、应用卡片、精选内容、带当前播放控制的 BGM 播放列表、壁纸、状态奖杯、电池、服务 PID、已跟踪游戏、FPS、CPU/GPU 负载和温度
- **环境音乐**：可自定义 BGM 播放列表（随机／重复／顺序播放），支持音量调节和长按快捷操作
- **趣味界面**：表现力丰富的形状、动态 Material You 主题、受 PS3 XMB 启发的动态波浪（Dynamic Waves）、弹性微动画与错层入场动画；可快速切换性能配置、刷新率和各项优化
- 设置：外观（侧边栏位置／长度／粗细／不透明度／模糊、动态波浪、自定义壁纸）、音频、常规（启动时增强、渲染器、刷新率、目标帧率、分辨率降采样）、优化（FPSGO、GED、WAL、SFL、温控、调度器）和关于
- 在游戏上方显示悬浮应用窗口（可从外壳内打开）
- 准星浮层

### 游戏助手侧边栏与 FPS 监视器

边缘触发条加可展开的 Material 3 Expressive 停靠栏，让你无需退出游戏会话，就能切换性能配置、查看电池、温度和实时帧率。

- 把手条：向内滑动可展开，纵向拖动可调整位置，可配置长度、粗细和所在侧；仅对你配置的应用列表显示，或强制开启侧边栏时显示
- **游戏内快捷控制**：在停靠栏中切换性能配置，查看电池和温度，实时观察帧率
- **实时监视器与 FPS 遥测**：可自定义布局的悬浮遥测 HUD，实时显示 FPS、帧时间（`1000 / fps` ms）、1% / 0.1% Low、CPU/GPU 负载、温度、ping 与电量
- **FPS 录制器**：一键开始／停止（带涟漪效果的录制按钮及会话计时器）；根据帧时间直方图写出包含真实 `ft_avg`／`ft_max`／`low1`／`low01`／`jank` 的 CSV 和 JSON 摘要
- **触控宏（Touch Macro）**：原生 evdev 触控录制与 uinput 回放，支持按应用绑定悬浮触发器、重命名、分享与导入
- **屏幕录制**：内置 MP4 录屏器，支持分辨率、帧率与码率预设、内录／麦克风／混合音频以及悬浮计时条
- **准星与单应用色彩方案**：可按应用自定义准星图层，并在游戏内调节色彩滤镜、RGB 平衡和饱和度
- **可自定义布局与悬浮应用**：支持拖拽／手柄排序组件、自定义横幅、快捷悬浮窗、亮度／音量滑块、待机充电开关、截屏、内存清理与勿扰模式

### 单应用优化

单应用优化会覆盖当前所选游戏的全局设置：每个参数只需按游戏设置一次，游戏获得焦点时生效，其他情况下回退到全局值。

- 单应用轻量模式（CPU 频率上限约为 90%，使用中间频率档）
- 单应用渲染器覆盖：默认／SkiaVulkan／SkiaGLES／软件渲染
- 单应用刷新率（目标值取自设备支持的模式列表）
- 单应用降采样（分辨率降采样 0–100%，以及目标 FPS 滑块）
- 单应用免打扰（游戏期间开启勿扰模式）
- 应用优先级（提高进程优先级）
- 游戏预加载（预加载库和页缓存，并设有预算）
- 单应用色彩方案（色彩预设、RGB 平衡与饱和度）
- 分辨率降采样标识始终显示当前实际倍率

### 性能配置

AZenith 会根据需求自动切换配置：游戏在前台时使用「性能」，开启省电模式时使用「ECO」，其余情况使用「均衡」。从游戏切走后，会在 10 秒息屏宽限期或 30 秒离开前台宽限期结束后回退。

你也可以手动控制：在设置中关闭 **自动模式**，然后随时自行选择 **性能**、**均衡** 或 **ECO**。

### 自定义调速器

AZenith 允许 **按性能配置** 指定自定义 CPU 调速器：可为「性能」「均衡」和「ECO」分别选择你自己的调速器，而不使用默认配置。

- 按配置自定义 CPU 调速器（`custom_*_cpu_gov`）
- 按配置自定义 I/O 调度器（`custom_*_IO`）
- 按配置自定义 Mali GPU 调速器（`custom_*_maligpu_gov`）
- 未覆盖时保留原有默认配置；`balanced` 还可恢复已保存的基准调速器
- `disabletweak` 总开关

### ThermalCore

自适应温控管理：结合 RC/RLS 预测器与有界 Bandit 策略监测 CPU/GPU/SoC 温度，并与厂商温控安全共存，帮助稳定帧率下限，避免因过热而骤降。

### 待机充电（Standby Charge）

取代旧版旁路充电，适用于受支持的设备：

- 游戏开始时锁定当前电量百分比（到达目标暂停充电，下降 2% 时恢复）
- 内置 **20% 安全下限**，电量低于 20% 时绝不暂停充电
- 支持硬件节点兼容性诊断，并可在侧边栏中按会话一键开关

### 偏好优化

AZenith 还提供可按需开关的附加优化。在优化页面逐项开启或关闭后，设置会立即生效：

- schedtunes、WALT 调校
- FPSGO 和 GED 参数（MediaTek）、Mali 调度器
- SFL 延迟、显示色彩预设

---

## 安装

> **要求：** Android 10（API 29）或更高版本，且已安装 Magisk／KernelSU／APatch。
> **弃用通知：** Android 10–11（API 29–30）的支持已 **弃用**，未来版本可能取消。建议使用 Android 12+（API 31+），以完整体验 Material You、模糊效果并获得长期支持。

本模块通过你的 root 管理器（KernelSU／Magisk）安装：

1. 刷入发行版 ZIP 包。
2. 重启设备。
3. Enjoy

---

## 开发者（ROM 集成）

**ROM 集成的 AZenith**：面向自定义 ROM 的系统级服务，提供单个 `vendor.azenith-service` 二进制、AIDL 接口、init rc 和 sepolicy。详情见 [RomIntegratedAZenith](https://github.com/Liliya2727/RomIntegratedAZenith) 仓库。

---

## 贡献与问题反馈

欢迎贡献！

- **报告问题：** 提交 Issue，并附上日志。
- **功能建议：** 提交 Issue 进行讨论。
- **合并请求：** Fork 仓库，创建分支，提交 PR，并附上清晰说明。

---

## 致谢

| 角色 | 开发者 |
| :--- | :--- |
| **作者** | [@Zexshia](https://github.com/Liliya2727) |
| **协作者** | [@rianixia](https://github.com/ryanistr)、[@kanaochar](https://github.com/kanaodnd) |

| 领域 | 致谢 |
| :--- | :--- |
| 应用翻译与国际化 | @YIDYIF |
| 优化来源 | @Rem01Gaming、@MiAzami、@KanagawaYamadaVTeacher、@ShiraXblood、@Laynsb、@Koneko_dev |
| 游戏预加载 | @HoyoSlave、@KutuMoba、@Feravolt、@iamlooper |

---

## 关注更新

<p align="left">
  <a href="https://t.me/ZeshArch">
    <img src="https://img.shields.io/badge/Telegram-Channel-blue?style=for-the-badge&logo=telegram" alt="Telegram 频道">
  </a>
  <a href="https://t.me/Zexshia">
    <img src="https://img.shields.io/badge/Support-Author-red?style=for-the-badge&logo=telegram" alt="支持作者">
  </a>
</p>

---

## 许可证

本项目采用 **Apache License, Version 2.0** 许可证。完整条款见 [LICENSE](../LICENSE)，第三方声明见 [NOTICE.md](../NOTICE.md) 。
