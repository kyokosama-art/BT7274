# BT7274 UI 2.0 设计包（Phase 0）

> 目标版本：**BT7274 5.0（versionCode 30）**　状态：**Phase 0 完成（设计规格 / 映射表 / 五页线框），尚未修改功能代码**。

## 已定稿的方向

| 决策项 | 结论 |
|---|---|
| 整体风格 | **Miuix 为默认主壳**（HyperOS 式柔和、留白、系统设置感）+ **Material 3 Expressive 可选**；两套共享同一信息架构与组件语义，不做三味乱炖 |
| 重构范围 | **完整 UI 2.0**：首页 / 功能 / 规则 / 日志 / 设置 五页全部重做；保留 Kotlin + 原生 Android View，不引入 Compose/AndroidX；不改 Hook 实现，不破坏原有 41 个配置 key |
| 主色调 | **品牌青绿 + Monet 动态取色**：Monet 默认开，负责交互主色与动态表面；品牌青绿作为 fallback seed、固定主题选项、图标/字标/健康状态锚点；弃用旧粉色 `#FF9CA8` |
| 视觉基调 | **Dark First**；克制、精密、现代、轻量、系统感；大卡片 24dp / 小卡片 16dp；几乎无阴影，靠色面与留白分层；少量英文 Micro Label + 等宽版本/包名点缀 |
| 首页 | 紧凑 **Control Center**，不再用大彩色 Hero；状态条 + 三格指标 + 条件“待重启”横幅 + 运行概览 + 最近动态 + 更新小条 |
| 功能中心 | 7 个分类 + 实时搜索；以 **33 个 Hook 模块**为列表单元，不把 41 个开关平铺；多开关模块进详情看机制/子开关/风险/生效方式/日志 |
| 规则中心 | 链接路由独立页面：默认浏览器兜底、哔哩哔哩 / 小红书规则、自定义 `domain=package` 规则 CRUD、URL 测试器 |
| 日志中心 | 初始化 / 成功 / MISS / 异常 / 配置变更 + **Hook 健康度** + 一键诊断；所有状态来自真实初始化报告与 TIM 进程心跳，不靠开关推断 |
| 设置 | 外观（风格/浅深色/Monet/主色）、更新策略、备份恢复、配置预设入口、更新日志、关于 |
| 数据真实性 | 新增 `FeatureRegistry`、`RuleEngine`、`DiagnosticsStore`、`HookHealth`、`appliedSnapshot`（跨进程走扩展后的 `ConfigProvider`） |

## 重要审计纠正

v4.1.1 实际源码（`HookEntry.kt` / `Config.kt`）审计结果：

- **Hook 安装模块：33 个**（含 v3.4 新增的 `LinkJumpHook`；旧文案/界面写“32”已过时）→ 首页与功能中心由 registry 动态统计，不再写死。
- **布尔开关：41 个**（默认开启 38 / 默认关闭 3：`spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`，三者同时是警告项）。
- **链接规则字符串配置：3 个**（`linkPkgBili`、`linkPkgXhs`、`linkOpenRules`），规则驱动，**点击时实时读取，无需重启 TIM**，不计入待重启。
- `debugLog` 是独立配置项（不绑定 Hook），计入 41 项；当前也需重启 TIM 生效。
- 41 个布尔开关当前全部是 `TIM_RESTART`（Hook 是否安装/Config 读取都在 TIM 进程启动时确定）。

## 交付物

| 文件 | 内容 |
|---|---|
| [01-design-spec.md](01-design-spec.md) | 完整视觉与交互规格：Dark First 色板、品牌青绿 + Monet 规则、字体层级、圆角/间距/动效、Miuix/Material 双壳映射、组件清单、五页导航骨架、可访问性 |
| [02-feature-registry.md](02-feature-registry.md) | Registry 数据模型、生效方式与已加载快照、Hook 健康度/心跳/一键诊断的真实数据设计、RuleEngine 匹配优先级、预设/备份/变更记录规格、旧文档待修正项 |
| [03-wireframes.md](03-wireframes.md) | 五页 ASCII 线框 + 多开关详情 / 高风险确认 / 规则编辑 / URL 测试 / 诊断结果 / 导入预览 / 关于页 + 待重启交互流程 + 空状态 |
| [feature-catalog.generated.md](feature-catalog.generated.md) | **33 个 Hook 模块 → 41 个开关完整映射表**：分类、Hook 类、开关 key、默认值、风险、作用进程、生效方式；另有 41 个开关逐项目录、链接规则、预设草案 |
| [feature-registry.draft.json](feature-registry.draft.json) | 机器可读的同一份 registry 草案（模块、开关、分类、依赖、预设、链接规则配置），可直接作为 Phase 1 `FeatureRegistry.kt` 的输入 |

生成脚本：`scripts/gen_ui2_registry_draft.py`（修改数据后可重新生成 catalog 与 JSON）。

## 预设草案（详见 catalog）

- **极简模式**：只开「消息增强 + 界面净化」中默认开且 LOW 风险的 18 项，其余关闭。
- **日常模式（推荐）**：开所有默认开且 LOW 风险的 38 项；三个默认关项保持关闭。
- **完整增强**：日常模式 + `hideQZoneVipTip`（MEDIUM）经二次确认后可开；`spoofAppId`、`channelProxyBlock`（HIGH）永不自动开启，只能去详情页单独确认。
- **自定义**：不修改，只看当前。
- 预设只改布尔开关，不改规则/外观/更新设置；不绕过风险确认。

## 后续实施阶段与验收

### Phase 1 · 壳与真实数据（下一步）
- 五栏底部导航（首页/功能/规则/日志/设置）+ 全屏详情子页栈；Miuix/Material 两套壳共享 IA；Dark First + 外观设置（浅/深/跟随系统、Monet、品牌青绿/自定义）。
- `FeatureRegistry.kt`（从 draft JSON 固化）、`ConfigProvider` 扩展（heartbeat / reportHook / markApplied / reportEvent）、`ChangeLog`、`appliedSnapshot` 差异。
- 首页 Control Center（状态条/指标格/PendingBanner/运行概览/最近动态/更新小条）+ 设置页（外观/更新策略/备份入口/更新日志/关于）。
- 验收：首页数字来自 registry（33/41）；真实 TIM 心跳/报告可显示正常/待检查；修改开关后 PendingBanner 出现，重启 TIM 后消失；链接规则不进入待重启；Miuix/Material 可切换并保持；真机截图。

### Phase 2 · 功能中心
- 搜索、7 分类 chips、33 模块列表（单开关直控 / 多开关进详情）；功能详情页（父/子开关、机制、风险、生效方式、相关日志）；依赖置灰与关闭父项确认；预设 UI（预览 diff + 二次确认 + 写入 ChangeLog）。
- 验收：41 项均能在功能中心找到且键名/默认值/风险与 registry 一致；搜索 title/key/keywords 命中；父项关闭子项置灰但不丢原值；HIGH 项所有入口都需二次确认；预设不自动开 HIGH。

### Phase 3 · 规则中心 + 备份恢复
- `RuleEngine` 抽取并与 `LinkRouter` 共用；应用规则编辑、自定义规则 CRUD、校验冲突、URL 测试器（匹配规则/包名/安装状态/动作）。
- `BackupManager` 导出/导入 JSON（schema=1、白名单、差异预览、风险确认、忽略未知 key）。
- 验收：旧 `linkOpenRules` 原样可用并可在 UI 编辑；测试结果与 TIM 内实际跳转一致（同一 RuleEngine）；导入导出往返一致；备份中不含敏感/运行态数据。

### Phase 4 · 日志中心 + 诊断 + 打磨
- 真实 HookHealth 上报接入各 installer；日志环形存储（300 条）与分类/搜索/进程过滤；健康度聚合；一键诊断 7 项（含作用域只能由心跳推断的诚实提示）；发布 5.0。
- 验收：关闭开关 → SKIPPED 不算异常；目标方法缺失 → MISS/ERROR 显示；无 TIM 心跳 → 待检查与指引；诊断结果可复制；真机完成五页截图与回归（原有 41 开关、链接跳转、防撤回、小程序转链接、GitHub 更新、更新日志弹窗）。

## 说明

- 本阶段**未改动** `app/src/main` 功能代码、APK 或 v4.1.1 发布包；设备上仍是 v4.1.1。
- 部分设计细节（如 Material Symbols 的最终图标集、预设“完整增强”的 MEDIUM 项范围、日志保留条数 300）以本文件与 catalog 为草案，Phase 1 开始前如有调整会先更新设计包。
