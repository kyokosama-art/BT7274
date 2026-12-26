# BT7274 5.0.0 — UI 2.0 正式版发布说明

版本：**5.0.0（versionCode 34）**　签名：kyokosama 证书 SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`　目标：TIM 4.1.0 (versionCode 4050)　Android 8.0+ / LSPosed API 93+　实现：Kotlin + 原生 Android View（零 Compose / AndroidX UI 依赖）。

## 正式版完整范围

| 页面 | 交付内容 |
|---|---|
| 首页 | Control Center：真实 TIM 识别（4.1.0/4050）、33 Hook 模块 / 41 配置项 / Hook 运行状态三格、条件“待重启生效”横幅、运行概览、快捷操作、真实最近动态、软件更新入口 |
| 功能 | 搜索（名称/说明/Hook 类/key/机制）、7 分类 chips、33 Hook 模块 + 独立调试日志共 34 条目；单开关行内直控，多开关/风险/规则模块进详情 |
| 功能详情 | 父子开关、依赖置灰与保留原值、关闭父项确认、HIGH/MEDIUM 二次确认、风险与兼容性、工作机制、Hook 类/作用进程/日志标签、生效方式、运行状态、规则驱动跳转规则中心 |
| 规则 | 共享 RuleEngine；默认系统浏览器；哔哩哔哩/小红书应用规则卡（真实安装状态、编辑/清除、格式校验）；自定义 domain=package 增删改与非法行提示；URL 测试器（命中来源/域名/包名/安装状态/深链/主界面/浏览器） |
| 日志/诊断 | 心跳摘要、一键诊断（TIM 版本/模块注册表/心跳/Hook 健康/规则校验/配置生效 6 项）；33 Hook 健康度（以 appliedSnapshot 为准）；事件日志筛选（全部/初始化/成功/MISS/异常/配置变更）；事件详情、清空事件 |
| 设置 | Miuix/Material 真实主题；跟随系统/浅色/深色；Monet 开关；品牌青绿/冰川蓝/紫罗兰/琥珀橙/玫瑰红/自定义 Hex；软件更新；配置备份导出/导入（schema=1、差异预览、风险二次确认、未知 key 忽略）；配置预设（极简/日常/完整增强）；更新日志；关于 |

## 正式版新增/修复（相对 5.0.0-stage6）

1. **Dock 文字与图标居中对齐**
   - 根因：底部导航项内标签 `TextView` 默认拿到 `MATCH_PARENT` 宽度且 `gravity` 为默认左对齐，文字贴左；图标由父布局居中，所以文字/图标中心线不一致。
   - 修复：标签 `TextView` 设置 `gravity = Gravity.CENTER` 且 `layoutParams = WRAP_CONTENT`。
   - 真机几何验证：五个标签 bounds 宽度 62px（内容宽），中心 x = 163 / 381 / 599 / 817 / 1036，分别等于各自导航项中心；图标也由 `item.gravity = Gravity.CENTER` 居中。
2. **周期心跳（每 60 秒）**
   - `Telemetry.attach` 在首次心跳后使用守护调度线程每 60 秒追加一次 heartbeat；同 proc/pid 的周期心跳只刷新 `heartbeat_json` 时间戳/状态，不重复写初始化事件。
   - 新鲜度阈值 150 秒：首页“待检查/心跳超时”、诊断摘要“心跳超时”、一键诊断 WARN 并给出重启 TIM 指引；正常时诊断 PASS 说明“每 60 秒上报一次，最近一次在 150 秒内视为在线”。
   - 真机观察心跳 ts 从 1798298517993 推进到 1798298576903（最新来自 `com.tencent.tim:MSF`，周期心跳轮换到最新进程）。
3. **配置变更历史独立持久化（最近 100 条）**
   - `bt7274_diag` 新增 `changes_json`；`recordConfigChange` 同时写事件（供最近动态/遥测日志）与独立历史（不会被 300 条遥测事件挤出）。
   - 日志页「配置变更」筛选与 `all` 合并视图改用独立 changes 历史；`clearEvents` 只清遥测事件，不清配置变更历史。
   - 兼容 Stage 6 旧数据：changes_json 为空时从事件里的 config 事件回退生成。
4. **遥测投递重试**
   - 当 TIM 启动时 BT7274 App 被 force-stop、Provider 暂不可用，失败的 payload 不再丢弃而是保留在队列中（上限 400），下一次心跳/LinkRouter.flush 重试；避免 appliedSnapshot 永久丢失。验证方式：先启动面板 App，再强停重启 TIM，遥测/快照立即到达。
5. **正式版本/日志**
   - `versionCode 34 / versionName 5.0.0`；`Telemetry.MODULE_VERSION = 5.0.0`；`Changelog` 新增 5.0.0 正式版条目（首次启动弹出，确认后 lastRunVersionCode=34）。

## 保留的之前阶段要点

- Stage 6：appliedSnapshot（41 布尔值）、首页真实待重启横幅与差异标题、配置生效真实诊断、Hook 健康度按 TIM 已加载快照、24 个矢量图标删除误填充的透明边界框（修复“图标显示成方块”）。
- Stage 5：ThemeManager 主题引擎、BackupManager schema=1、预设、更新/关于。
- Stage 4：RuleEngine 共享匹配、HookEntry 遥测（34 个安装入口 INSTALLED/MISS/ERROR）、事件环 300。
- Stage 3：FeatureRegistry 33 模块/41 开关、首页/功能中心/详情。
- 旧数据兼容：所有原 SharedPreferences key/默认值保留；`uiStyle` 重新生效（miuix/material）；旧 linkOpenRules 多行格式保留。

## 最终设备状态（2026-12-26 验证）

- 安装：`BT7274-v5.0.0.apk`（versionCode 34，kyokosama cert）覆盖 Stage 6；`aapt2 dump badging` 确认 com.bt7274 / 5.0.0 / 34。
- 首启：`更新日志 · v5.0.0` 弹出（正式版说明），确认后写入 lastRunVersionCode=34。
- 配置：`uiStyle=miuix`、`colorMode=system`、`monet=true`、`themeSeed=0`；41 开关 38 开 / 3 关（`spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`）；`linkPkgBili=com.example.piliplus`、`linkPkgXhs=com.xingin.xhs`、`linkOpenRules=""`；`autoUpdate=true`。
- 遥测：最终 TIM 重启后 heartbeat / applied_json 模块版本 `5.0.0`；applied proc `com.tencent.tim:video`，41 toggles / 38 on；事件 279 条（215 `hook INSTALLED`、42 `init`、22 `config` — 含历史 20 条 preset 测试与 2 条左滑开关测试；0 MISS/ERROR）。周期心跳后续刷新为 `com.tencent.tim:MSF` 新时间戳。
- 独立变更历史：`changes_json` 2 条：
  - `unlockLeftSlip`：允许各种消息左滑回复：开 → 关（source ui）
  - `unlockLeftSlip`：允许各种消息左滑回复：关 → 开（source ui）
  测试后开关已恢复 true；独立历史与事件环中的 config 事件相互独立。
- 首页最终：`● 目标已识别` / `4.1.0 (4050)` / `33` / `41` / `已上报` / `当前偏好已启用 38 / 41 项` / 心跳 `com.tencent.tim:peak` · `已上报 31 个模块 INSTALLED`；无待重启横幅（快照一致）。
- Dock 几何：五个标签中心 x 与导航项中心一致（见上）；截图 `docs/assets/stage6-final-home.png`。
- 图标：`scripts/audit_vector_paths.py` 审计 0 个 BAD；全部 icons 只剩真实 glyph 路径。

## 仍属可选后续优化（不影响正式版使用）

- 多进程心跳最新值轮换到最近上报进程是预期行为；诊断只表示“最近 150 秒内有任意 TIM 进程心跳”，不区分具体哪个进程当前存活。
- 独立变更历史当前仅记录布尔开关与链接规则（ui/preset/import）；外观变更不进入该历史（外观本身即时生效，不需要待重启）。
- 备份导入依赖系统文档选择器；ColorOS 首次需确认“安全访问”，类型过滤为 `application/json`。
- WeType 输入法导致 adb 无法自动键入带 `.`/Hex 的字符串；相关弹窗的校验/按钮/逻辑通过代码与部分输入验证（非法包名校验、预设/导入/删除/测试按钮均真机实测）。

## 产物

- `BT7274-v5.0.0.apk`（正式签名安装包）
- `BT7274-UI2-v5.0.0.zip`（完整源码）
- 本文件 + `docs/STAGE3_HOME_FEATURES.md` … `docs/STAGE6_APPLIED_SNAPSHOT_CHANGELOG.md` + `docs/assets/stage*-*.png`
