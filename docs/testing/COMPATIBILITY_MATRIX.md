# BT7274 兼容性矩阵（Flagship Evolution）

> 本文件只记录已验证事实；空白/未执行项明确标为“未验证”，不得把静态分析当作真机通过。
> 基线：Android minSdk 26 / compileSdk 35 / targetSdk 34；TIM 官方验证环境为 4.1.0 / 4050 + 官方签名证书。

## 1. Android 版本矩阵

| Android 版本（API） | 构建/编译 | JVM 逻辑测试 | Lint | 真机 Hook/运行时 | 说明 |
|---|---:|---:|---:|---:|---|
| Android 8.0 (26) | 通过（minSdk 配置） | 纯 JVM 覆盖 | 通过（本地 lintRelease） | **未验证** | API 26–27 使用 GET_SIGNATURES；Updater 签名分支需真机验证 |
| Android 8.1 (27) | 通过 | 纯 JVM | 通过 | **未验证** | 同上 |
| Android 9 (28) | 通过 | 纯 JVM | 通过 | **未验证** | API 28+ 使用 GET_SIGNING_CERTIFICATES |
| Android 10 (29) | 通过 | 纯 JVM | 通过 | **未验证** | 分区存储/后台行为未实测 |
| Android 11 (30) | 通过 | 纯 JVM | 通过 | **未验证** | 包可见性/安装权限未实测 |
| Android 12 (31) | 通过 | 纯 JVM | 通过 | **未验证** | 动态颜色/通知行为未实测 |
| Android 13 (32) | 通过 | 纯 JVM | 通过 | **未验证** | 运行时权限/媒体权限未实测 |
| Android 14 (34) | 通过 | 纯 JVM | 通过 | **未验证** | targetSdk 34 编译配置 |
| Android 15 (35) | 通过（compileSdk 35） | 纯 JVM | 通过 | **未验证** | 未做真机运行测试 |
| Android 16 (36) | 未验证 | 纯 JVM（不依赖 API 分支） | 通过 | **未验证** | 当前无对应设备/模拟器验证记录 |
| Android 17 (37) | 通过（compileSdk 35） | 97 项通过 | 通过（0 errors / 184 warnings） | **部分通过** | Xiaomi 25102RKBEC / LSPosed 2.2.3 / KernelSU：官方 TIM 识别、Provider 配置同步、精确未读 ACTIVE + 完整徽标、底栏隐藏优先；NoSeq 真实 status=3 由用户自行验证（代理未复测）；Updater 未测。见 `DEVICE_VERIFICATION_2026-12-29.md` |

“构建/编译通过”仅表示 Gradle 编译/Lint 配置层面；不等于真机运行通过。

## 2. LSPosed 与进程矩阵

| 环境/进程 | 目标安装范围 | 已实现行为 | 验证状态 |
|---|---|---|---|
| LSPosed 主进程 `com.tencent.tim` | 大多数 UI/AIO Hook | `HookEntry` 在 `isMain` 块按 Provider 同步后的配置安装；`Telemetry.runHook` 记录安装/失败 | Android 17 真机：`providerConfig=true`，快照 41/44；`no_seq_hint`/`exact_unread_count`/`disable_big_emoji` INSTALLED，`exact_unread_count` ACTIVE；Prototype 1 保持用户已验收 |
| `:MSF` / `:peak` / `:openSdk` | 身份、开关等子集 | 按 `isNet` 条件安装 | Android 17 真机：`:MSF` 的 `providerConfig=true`，Hook 安装日志正常；`:peak` 未复测 |
| `:qzone` / `:qzonevideo` | 身份、卡片兜底等子集 | 按 `isQzone` 条件安装 | 未在本轮真机复测 |
| `:mini*` / `:tool` / `:plugins` | 身份/UA 等子集 | 按 `isMini` 条件安装 | Android 17 真机 `:video` 的 `providerConfig=true`；`:mini*` 未复测 |
| 未注入环境（无 LSPosed） | 不安装 Hook | 仅 App UI/配置/Updater 使用 | 未验证跨 ROM/OEM 行为 |

## 3. 目标应用版本矩阵

| TIM 版本 | 识别结果（`TimCompatibilityEngine`） | 功能状态 | 验证状态 |
|---|---|---|---|
| 4.1.0 / 4050 + 官方签名 `aa0662…` | `SUPPORTED` | 已核实的目标/Prototype 1 可用 | Android 17 真机 UI 显示“TIM 4.1.0/4050 + 官方签名已核验 / 目标已验证”；Prototype 1 用户已验收，精确未读代理真机通过，NoSeq 真实 status=3 由用户自行验证 |
| 4.1.0 / 4050 + 未知/非官方签名 | `PARTIAL` | 版本匹配但签名未验证；功能不得显示为已支持 | 纯 JVM 测试验证判定 |
| 其它 versionName/versionCode | `UNSUPPORTED` | 逐 Hook 隔离/不声称兼容 | 纯 JVM 测试验证判定；未做真机 |
| 缺少 TIM 或包信息读取失败 | `UNSUPPORTED`（fail-closed） | 不启用 | Android detector 代码静态检查；未真机 |

## 4. 未验证矩阵项（必须补齐后才能宣称完整兼容）

1. Android 8–16 各版本的真实 LSPosed 安装、Hook 命中、TIM 发送/草稿/转发/调试面板（Android 17 已做部分真机验证，见上表）。
2. API 26–27 与 28+ 的签名证书读取/Updater APK 签名比对。
3. TIM 4.2+ / 其它 TIM 版本的类/方法目标缺失隔离与兼容报告。
4. 多 ROM/OEM、无 root、不同 LSPosed 版本。
5. 性能：TIM 冷启动、Hook 安装耗时、消息发送延迟、滚动 FPS/内存/CPU、长时间运行。
6. 精确未读超长数字裁切/高频/其它路径（NoSeq 真实 `sendStatus==3` 已由用户自行验证，代理不再复测）。
