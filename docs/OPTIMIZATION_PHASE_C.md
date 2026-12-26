# Phase C — 功能中心与功能详情

## 修改清单（`ui/MainActivity.kt`）

1. **分类计数口径明确**：`featureCategoryHeader(category,count,enabledCount)` 标题由 `分类 · N` 改为 `分类 · N 个模块（M 个已启用）`；M = 当前过滤结果里 `FeatureRegistry.moduleState != DISABLED` 的模块数（PARTIAL/CONFIGURED/ENABLED 记为已启用）。统计来自真实 registry/prefs，不写死。
2. **列表行防挤压**：`buildModuleRow()` 最小高度 `48dp`(Token touchTarget)；标题单行 + END 省略并 weight=1，风险标签固定右侧不被挤压；摘要仍最多两行；单开关模块仅 Switch 可切换，文字/箭头区域进详情，避免误触。
3. **风险不再只靠颜色**：列表行与详情开关行新增文字胶囊标签「高风险」/「中风险」（errorContainer/warnContainer + on* 文本色），不再只显示彩色图标；详情提示改为中文「高风险 · 开启前须二次确认；请先阅读上方『风险与兼容性』」/「中风险 · 有副作用，开启前需二次确认」。
4. **详情补全配置 key / 当前值 / 默认值**：每个开关行新增等宽小字 `identity · 当前 开 · 默认 开`（读取 `prefs.getBoolean(key, defaultOn)` 真实值），父开关关闭时仍显示原保存值，说明不清除。
5. **配置状态与运行状态分离**：详情摘要卡新增说明「配置状态只代表本地保存的开关；Hook 是否加载/是否 MISS/异常，以下方运行状态中 TIM 进程真实上报为准」。
6. **修复过时运行状态文案（重要）**：`buildRuntimeStatusCard()` 原来固定显示「待检查 / 当前版本尚未接入 Hook 运行遥测」——与 Stage 4 起的真实遥测不符。改为 `buildRuntimeStatusCard(module)`：
   - `DiagnosticsStore.snapshot` + `moduleHealth(snapshot,module)` 聚合真实 hook 事件；
   - 显示「运行状态：正常/异常/MISS/已关闭/待检查（来自 TIM 进程真实上报）」+ `health.detail`（INSTALLED 次数/最近时间/进程或异常摘要）；
   - 显示 appliedSnapshot：`TIM 已加载快照：时间 · proc · 模块版本；本模块配置为开启/关闭`；未收到快照则明确提示；
   - 规则驱动模块说明不参与布尔快照；保留「查看运行诊断 →」入口。
   - 实测 `身份伪装` 详情：`运行状态：正常（来自 TIM 进程真实上报）｜INSTALLED · 13 次上报 · 最近 03:23:28 @ com.tencent.tim｜TIM 已加载快照：12-27 03:39:57 · com.tencent.tim:video · 模块 5.2.0；本模块配置为开启`。

未改 `FeatureRegistry.kt` 的任何字段/默认值/风险等级/依赖，未改 Hook。

## 构建结果

- Gradle `assembleRelease --offline --no-daemon`：**BUILD SUCCESSFUL**（44 tasks，8 executed）。
- 签名 `work/opt_build/bt7274-5.2.0-phaseC.apk`，kyokosama 证书；真机 `adb install -r` Success，启动与页面切换无 FATAL。

## 真机验证与截图

- `docs/assets/opt-c-features-light.png`：浅色功能中心；首屏可见 `33 个 Hook 模块 · 41 个配置项`、搜索栏、分类 chips、`身份与解锁 · 2 个模块（2 个已启用）`、`消息增强 · 6 个模块（6 个已启用）`、高风险胶囊标签、单开关行内 Switch。
- `docs/assets/opt-c-detail-light.png`：身份伪装详情（高风险模块，部分启用）；可见 key/当前值/默认值、风险胶囊与中文二次确认提示。
- `docs/assets/opt-c-risk-confirm.png`：点击 `AppID → QQ（高风险）` 开关弹出二次确认「开启高风险功能？」含具体影响说明（登录/票据/风控）、开启后需重启 TIM；已点「保持关闭」未修改风险配置。
- 真机验证所有开关状态与风险配置未被测试改变（spoofAppId 保持关）。
