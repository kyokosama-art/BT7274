# BT7274 UI 2.0 — Stage 3: Home & Feature Center

Status: **implemented, compiled and verified on device** (Android 17 / 1200×2608, TIM 4.1.0 versionCode 4050, 2026-12-26). Build: `versionCode 30`, `versionName 5.0.0-stage3`, signed with kyokosama certificate (SHA-256 `9ac4b32d…43899498`).

## Delivered

### 1. FeatureRegistry — single source of truth
- New `app/src/main/java/com/bt7274/ui/data/FeatureRegistry.kt` (generated from the source-audited registry, checked by counts).
- **33 Hook installation modules** (`HookEntry` has 33 `*Hook.install` sites — v3.4 added `LinkJumpHook`, so the old “32” copy was stale) and **41 boolean toggles** (38 default on / 3 default off: `spoofAppId`, `hideQZoneVipTip`, `channelProxyBlock`).
- 7 categories: 身份与解锁 (2/6), 消息增强 (6/9), 卡片与链接 (6/6), 界面净化 (10/10), 群组增强 (3/3), 发送与分享 (3/3), 系统与隐私 (3/4 incl. standalone `debugLog`).
- Each toggle: title, summary, risk (LOW/MEDIUM/HIGH), warning flag, default, category, owning module, parent dependencies, apply mode. Each module: hook class, mechanism, scopes, log tag, toggle keys, rule-driven flag.
- `debugLog` is not tied to a Hook; exposed in Features as a standalone config card in 系统与隐私, still counted in 41.
- APIs: `modules`, `toggles`, `searchModules(query, category)`, `moduleState(prefs, module)`, `isEffectivelyEnabled`, `blockingParent`, `childrenByParent`, `enabledPreferenceCount`, `hasLinkRules`.
- `LinkJumpHook` is a rule-driven module: status = 已配置 / 未配置 based on the 3 existing link string prefs; not a boolean toggle. Its detail links to Rules.

### 2. Home — Control Center
Rebuilt `MainActivity` Home destination (no giant colored Hero):
- Header: `BT7274` app bar + page title 控制中心 / `BETTER TIM · CONTROL CENTER`.
- **Target Application card**: reads the real installed `com.tencent.tim` via `PackageManager`; resolves compatibility by `versionCode == 4050` **or** `versionName == 4.1.0` (device reports `versionName=4.1.0`, `versionCode=4050`; earlier string compare against `4.1.0.4050` falsely warned). Status pill: `目标已识别` (teal) / `版本不匹配` (warning) / `TIM 未安装` (error). Shows actual `4.1.0 (4050) · com.tencent.tim`.
- **Three metric cards**: 33 Hook 模块 (registry), 41 配置项目 (registry), 待检查 Hook 运行状态; caption `当前偏好已启用 X / 41 项 · 配置状态不代表 Hook 已成功加载`.
- **运行概览**: 消息防撤回 / 链接跳转 APP / 小程序 SDK 解锁 / 群头衔·成员等级解锁, each showing effective configuration state and opening the module detail.
- **快捷操作**: 管理功能 → Features, 链接规则 → Rules, 运行诊断 → Diagnostics.
- **最近动态**: honest empty state — runtime telemetry/event stream is not wired yet; no fabricated “Hook 初始化完成”.
- **软件更新 row**: shows last update-check status, version and opens Settings; update workflow itself remains in Settings (Stage 2 behavior, now safe when Settings has not been built yet: update status/button callbacks are guarded).
- **Pending restart banner is intentionally absent**: there is no `appliedSnapshot` yet, and the UI must not infer pending restart from a switch toggle.

### 3. Feature Center
- Header subtitle from registry: `33 个 Hook 模块 · 41 个配置项`.
- **Search**: real EditText with search icon + clear button; filters module title, summary, hook class, module id and child toggle key/title/summary; debounced by direct text watcher; shows `找到 N 个匹配模块`; empty state `没有找到相关功能` with `清除筛选`.
- **Category chips**: horizontal scrolling chips `全部` + 7 categories; selected uses `primaryContainer`, persisted across destination switches in Activity fields.
- **Grouped list**: category header (`iconTile` + title + count) + white Miuix card (20dp radius, minimal elevation), divider between rows.
- **Row behavior**:
  - Single non-warning toggle → trailing platform Switch directly toggles the pref (e.g. 左滑回复、输入框提示文字、调试日志).
  - Multi-toggle modules → status `已启用 / 部分启用 / 已关闭` + chevron → detail (e.g. 消息防撤回、身份伪装、小程序分享卡转链接).
  - Single warning/high-risk toggle or rule-driven module → status + warning/high icon + chevron → detail (high-risk cannot be toggled directly from list).
  - Risk icon: `ic_warning` (MEDIUM) or `ic_error` (HIGH) next to module title.
- **34 feature entries shown**: 33 Hook modules + standalone 调试日志 config card.
- Existing `uiStyle` preference is preserved but UI 2.0 remains Miuix-only (per Stage 2 doc); no Compose/AndroidX dependency added.

### 4. Feature detail
- Back arrow (44dp target; hidden app bar + navigation bar while in detail; hardware back closes detail).
- Title, `分类 · HookClass` caption, `配置状态` in summary card.
- **开关与子功能**: every toggle of the module as a switch row with summary and warning badge (`HIGH RISK · 开启前需二次确认` / `MEDIUM RISK · 有副作用，开启前需确认`).
- **Dependencies**: `blockingParent` detects disabled parent (`identity` → spoofQua/spoofAppId/spoofOnlyOutsideAuth; `featureUnlock` → unlockMiniApp; `antiRecall` → keepRecallContent/blockLegacyRevoke/recallTipRewrite). Child switch shows stored checked value but is disabled (alpha 0.45), with note “依赖「父项」已关闭；开启父项后此子项才会生效（已保存的值会保留）”.
- **Closing a parent with children**: confirmation dialog lists the 3 children and explains stored values are preserved; confirming writes only the parent key to false. Re-enabling the parent restores children from their stored values. (Verified on device: master false/enabled true, 3 children checked true/disabled false; then master re-enabled → all true/enabled true; prefs restored.)
- **Risk confirmation**: HIGH (`spoofAppId`, `channelProxyBlock`) → error-styled dialog “开启高风险功能？” with risk explanation + “我了解风险，仍然开启” / “保持关闭”; MEDIUM warning (`hideQZoneVipTip`) → warning dialog with side-effect text. Cancel restores switch state; pref is not written until confirmation. (Verified with ChannelProxyBlock: dialog shown, kept off.)
- **风险与兼容性**: errorContainer (HIGH) or warningContainer (MEDIUM) card listing risky toggles and reasons.
- **工作机制**: module.mechanism prose + mono metadata `Hook 类`, `作用进程`, `日志标签`.
- **生效方式**: `重启 TIM 后生效` + master/children preservation note; rule-driven LinkJump explains immediate link rules and provides `打开规则中心 →`.
- **运行状态**: honest `待检查`: “当前版本尚未接入 Hook 运行遥测，无法确认本模块是否成功加载；这里不以开关状态推断健康度。” + `查看运行诊断 →` (jumps Diagnostics). No fake healthy state.

### 5. Navigation polish
- Floating Miuix bottom dock (5 tabs: 首页/功能/规则/日志/设置), selected tonal pill, 54dp item height in 26dp radius container; destination preserved across Activity recreation (`ui2_destination`).
- Detail pages hide app bar + dock and own their back arrow.
- Feature search query & selected category are preserved while switching tabs and returning from detail.

### 6. Icons
Added Apache-2.0 Material Icons vectors: `ic_send` (发送与分享 category), `ic_search`, `ic_arrow_back`, `ic_chevron_right`, `ic_schedule`, `ic_warning`, `ic_error`, `ic_close`, `ic_expand_more`, `ic_expand_less`, `ic_settings`, `ic_restore`, `ic_home`, `ic_apps`.

## Device verification (2026-12-26)
- `adb install -r` over v4.1.1 succeeded (same kyokosama key); first launch showed **更新日志 · v5.0.0-stage3** and recorded `lastRunVersionCode=30`.
- Home hierarchy showed: `● 目标已识别`, `TIM`, `4.1.0 (4050) · com.tencent.tim`, `33 Hook 模块`, `41 配置项目`, `待检查 Hook 运行状态`, `当前偏好已启用 38 / 41 项`, overview rows, quick actions, bottom dock.
- Features: subtitle `33 个 Hook 模块 · 41 个配置项`; category chips; identity module shows `部分启用` (spoofAppId default off), others enabled; single-switch rows direct; warning rows (`隐藏空间 VIP 提示` 已关闭) and multi rows chevron.
- Search `recall` → `找到 1 个匹配模块` / 消息增强 · 1 / 消息防撤回. Search `o3` → 系统与隐私 · 1 / 环境检测上报拦截.
- AntiRecall detail: title, 4 switches, mechanism, metadata, apply mode, runtime status; disable-master confirmation, disabled children note, then re-enabled; prefs restored (`antiRecall=true`).
- ChannelProxyBlock detail: HIGH RISK badge + error risk card; switch → `开启高风险功能？` dialog; “保持关闭” leaves pref absent/default false.
- Screenshots: `docs/assets/stage3-home.png`, `docs/assets/stage3-features.png`, `docs/assets/stage3-feature-detail.png`.

## Known boundaries / next stage
- Runtime Hook telemetry is still not wired: Home/Details show `待检查`, Diagnostics stays `UNKNOWN`; no heartbeat, no `appliedSnapshot`, no pending-restart banner, no ChangeLog yet. These require structured reporting from `HookEntry` + extended `ConfigProvider` (documented in `docs/ui2/02-feature-registry.md`).
- Rules / Diagnostics / Settings remain the functional Stage 2 minimal pages (Rules still uses inline input cards; rule manager CRUD + URL tester + backup/restore + presets are next).
- `debugLog` remains TIM-restart-effective, same as v4.1.1; no prefs keys/defaults or Hook code changed.
- `docs/UI_DESIGN_SYSTEM.md` Stage 1 baseline references 6 legacy groups; registry implementation uses the 7 UI 2.0 categories from `FeatureRegistry`.
