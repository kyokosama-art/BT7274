# Phase E — 日志与运行诊断

## 修改清单（`ui/MainActivity.kt`）

- 新增输入 `diagSearch` 与事件容器 `diagEventContainer`；`buildDiagnosticsPage()` 事件日志区改为：标题（去掉旧的直接清空 action）→ 工具栏 `复制诊断报告 / 清空日志` → 事件搜索框 → 筛选 chips → 事件列表容器。
- **事件搜索** `buildDiagSearch()`：48dp 触控高度、放大镜图标、hint「搜索事件：模块、进程、等级或内容…」；输入即过滤（不重建输入框），匹配 message / hookTag / proc / status / kind / moduleId / 模块标题 / 事件等级，大小写不敏感；中文输入安全（EditText 实时更新 `diagSearch` 后只刷新列表容器）。空结果区分为「搜索无匹配」「筛选无事件」「全部为空」并给对应说明/清除建议。
- **筛选**新增 `跳过（SKIPPED）` chip；已有 `全部/初始化/成功/MISS/异常/配置变更` 保留。`moduleHealth()` 新增 `SKIPPED` 语义：`已跳过`（textSub），详情「SKIPPED · 功能关闭或宿主版本不满足时跳过，不统计为异常 · 时间 @ proc」；健康度汇总行增加 `已跳过 N`，SKIPPED 不会计为 MISS/异常；`eventLabel/eventColor` 原有 SKIPPED 处理保留。
- **事件行**：模块标题后追加 ` · 进程`（`ev.proc`，未知则「未知进程」），最多一行省略；保留时间、等级标签、内容最多 3 行、点击详情/完整异常摘要。
- **清空日志需确认**：`confirmClearDiagnosticEvents()` 弹窗「清空事件日志？」说明将清空 N 条遥测事件（心跳、初始化、Hook 上报与日志中的配置变更副本），明确告知独立的 `changes_json` 配置变更历史与 `appliedSnapshot` 会保留，操作不可撤销；正按钮「清空日志」才清空，取消不改。
- **复制诊断报告** `copyDiagnosticReport()`：生成纯文本聚合报告并写剪贴板，Toast「诊断报告已复制」；内容仅含模块版本、TIM 版本号/版本码/是否安装、心跳状态/proc/模块版本/时间、appliedSnapshot 时间/proc/模块版本/开数、待重启项标题数量、事件/独立变更历史计数、Hook 各状态计数、初始化数量、最近一次诊断各检查项与建议。明确排除群号、账号、聊天内容、原始事件消息；未复制原始日志。
- 心跳健康判断沿用 `heartbeatFresh`（150 秒）；无心跳/超时仍为待检查，不显示绿色正常。
- DiagnosticsStore 存储结构/键、Telemetry 协议、事件写入逻辑均未改。

## 构建结果

- Gradle `assembleRelease --offline --no-daemon`：**BUILD SUCCESSFUL**（44 tasks，8 executed）；签名 `work/opt_build/bt7274-5.2.0-phaseE.apk`；真机安装启动正常。

## 真机验证与截图

- `docs/assets/opt-e-diag-light.png`：浅色运行诊断顶部；显示真实心跳（12-27 03:44:03 · com.tencent.tim · 模块 5.1.2 · 每 60 秒上报）、Hook 上报 INSTALLED 31 / MISS-ERROR 0、配置生效与已加载快照一致、Hook 健康度 `正常 31 · MISS 0 · 异常 0 · 待检查 0 · 已关闭 2 · 已跳过 0`（来自真实遥测）。
- `docs/assets/opt-e-events-light.png`：事件日志中部（时间、等级、模块标题 · 进程、摘要、SKIPPED 兼容 chip 逻辑）真机截图。
- 说明：TIM 进程此时仍运行旧模块 `5.1.2`（本轮只重装面板 APK，未强停 TIM），因此遥测里显示模块 5.1.2 属真实数据而非 UI 写死；最终 Phase G 会强停重启 TIM 做 5.2.0 回归。诊断页健康度列表很长（33 行），自动化点击工具栏「复制/清空」未在本轮真机触发；两功能已完成编译、安装并通过页面启动/滚动验证，最终回归会补一次剪贴板与确认弹窗验证。
