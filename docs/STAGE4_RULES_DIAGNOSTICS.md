# BT7274 UI 2.0 — Stage 4: Rules Center & Diagnostics

Status: **implemented, compiled, installed and verified on device** (Android 17 / 1200×2608, TIM 4.1.0 versionCode 4050, 2026-12-26). Build: `versionCode 31`, `versionName 5.0.0-stage4`, kyokosama certificate (SHA-256 `9ac4b32d…43899498`).

## Delivered

### 1. Shared RuleEngine — one matching implementation for UI + TIM
New `app/src/main/java/com/bt7274/rules/RuleEngine.kt`.
- Pure Kotlin/Android-Uri matching & validation shared by Rules Center, URL tester and TIM-process `LinkRouter.packageFor`.
- Storage unchanged: `linkPkgBili`, `linkPkgXhs`, `linkOpenRules` (newline `domain=package`; blank lines/`#` comments preserved).
- Precedence unchanged: custom rules in line order (first match) → built-in Bilibili domains (`bilibili.com`, `b23.tv`, `bili2233.cn`, `bili22.cn`, `bili33.cn`) → built-in Xiaohongshu domains (`xiaohongshu.com`, `xhslink.com`, `xhs.cn`, `xiaohongshu.net`) → default browser. Host equal or subdomain.
- `validateDomain` / `validatePackage` / `normalizeDomain`; `parseExtraRules` returns valid rules + `RuleError(lineIndex, rawLine, reason)` for invalid lines; invalid lines remain ignored by match (same behaviour as old LinkRouter) and are surfaced in Rules Center.
- CRUD helpers `addRule` / `updateRule` / `removeRule` over the legacy line storage, including duplicate-domain detection and preserving surrounding comments/blank lines.
- `LinkRouter` refactored to call `RuleEngine.match(...)`; link jump behaviour and precedence unchanged. It also calls `Telemetry.attach(ctx)` as a context fallback.

### 2. Rules Center (`renderDestination(2)`)
- Header: `规则中心` / “链接路由规则 · 保存后立即生效，无需重启 TIM”.
- **Default policy card**: default handling `系统浏览器` with explanation (no rule hit → system default browser / native link handling).
- **App rules card**:
  - 哔哩哔哩 and 小红书（国际版） rows; shows matching domains, target package name, and real status pill: `未配置` / `包名非法` / `未安装` / `已配置`（teal）.
  - Real installed status via `PackageManager.getApplicationInfo` (QUERY_ALL_PACKAGES already declared); installed hint states deep link first, otherwise app main screen.
  - Tap row opens edit dialog (prefilled package, matching domains, validation error line, Save / Cancel / Clear rule). Empty save clears; invalid package rejected with message; saves use synchronous `commit()` + world-readable prefs; page rebuilds immediately.
- **Custom domain rules**:
  - Empty state or list rows: domain (mono), installed/missing status, `→ package · 第 N 行`, chevron.
  - Add dialog: domain + package fields, both validated; duplicate domain rejected; Save writes legacy newline format.
  - Edit dialog: prefilled; Save via `RuleEngine.updateRule`; Delete via `RuleEngine.removeRule` (tested on device: deleting the test rule left `linkOpenRules=""`, other prefs intact).
  - Invalid lines card: warningContainer list with line number, raw line and reason (first 12 + count).
- **URL tester**:
  - Input + `测试` button; quick sample chips `b23.tv 示例`, `小红书示例`, `自定义示例` for one-tap verification.
  - Result: source (`内置规则 · 哔哩哔哩` / `内置规则 · 小红书` / `自定义规则 #N`), matched domain + URL host, target package + real installed status, final action:
    - not installed → 回退默认处理（系统浏览器）
    - installed & `resolveActivity(ACTION_VIEW + setPackage)` non-null → 深链打开 APP 页面
    - installed but no http filter, launch intent exists → 打开 APP 主界面（APP 未注册该 http 链接）
    - otherwise → 回退默认处理（系统浏览器）
  - Non-http(s) input prompts for a complete `http://`/`https://` link; no match shows `未命中任何应用规则 → 系统浏览器`.
  - Action decision mirrors `LinkRouter.resolveTarget` ordering; the same RuleEngine computes matching.
- Help card documents precedence and compatibility; original `linkOpenRules` format preserved.

### 3. Runtime Telemetry (real evidence, not inferred)
New `app/src/main/java/com/bt7274/Telemetry.kt`, `app/src/main/java/com/bt7274/diagnostics/DiagnosticsStore.kt`; extended `ConfigProvider` + `HookEntry` + `L.safe`.
- **Heartbeat**: every TIM process hooks `Application.onCreate` (after) and calls `Telemetry.attach(app, proc)`; queued events flush on a background daemon thread. Heartbeat JSON: ts, proc, pid, moduleVersion, TIM versionName/versionCode.
- **Hook reports**: each of the 34 `L.safe("mod:…")` install sites in `HookEntry` now calls `Telemetry.runHook(moduleId, tag, proc) { ... }`; normal return → `INSTALLED`; thrown exception → logs `MISS` + `ERROR` report. Inner `L.safe` misses caught inside an installer are attributed to the current module via ThreadLocal and reported as `MISS`.
- **Events**: boot info per process (`BT7274 v5.0.0-stage4 加载 · proc=…`), heartbeat connection event on new proc/pid, hook reports.
- **Cross-process storage**: `Telemetry` posts JSON via `ContentResolver.call("content://com.bt7274.config", "report", payload)`; `ConfigProvider` routes to `DiagnosticsStore.record` in the BT7274 App process. Queue drops silently if provider unavailable; never blocks/affects TIM. Telemetry queue capped 400, history capped `MAX_EVENTS=300`.
- **Privacy**: diagnostics prefs (`bt7274_diag`) contain only process names/pids, module version, TIM version, hook tags/module ids, status and error messages; no account/ticket/cookie/chat content/device identifiers.
- Heartbeat is a **process-start heartbeat**, not a periodic liveness probe; UI wording says “已收到心跳” and notes it is reported at process start, not that TIM is currently foreground.

### 4. Diagnostics page (`renderDestination(3)`)
- Header: `运行诊断` / “Hook 运行遥测、进程心跳与事件日志”.
- **Summary card**:
  - Heartbeat badge: `已收到心跳` (successContainer) or `待检查 · 未收到` (warnContainer); details: last heartbeat time, proc, PID, module version, TIM versionName/versionCode.
  - Hook report summary: `INSTALLED N 个模块 · MISS/ERROR M 个模块 · 事件 T 条`.
  - Buttons `一键诊断` and `刷新` (scroll position preserved).
- **One-click diagnosis** (`runDiagnosis`) — real checks, four statuses PASS/WARN/FAIL/INCONCLUSIVE:
  1. TIM installed & version (versionCode 4050 / versionName 4.1.0 compatibility).
  2. Module version & registry (33 modules / 41 configs, compares reported module version to `Telemetry.MODULE_VERSION`).
  3. TIM process heartbeat (missing → INCONCLUSIVE with LSPosed scope + restart instructions; version mismatch → WARN; present → PASS with timestamp/pid caveat).
  4. Hook health (no reports → INCONCLUSIVE/WARN; MISS/ERROR modules listed → WARN; only INSTALLED → PASS with “仅代表已上报的安装流程结果”).
  5. Rule validation (app rule package format + custom invalid lines).
  6. Config apply mode (`配置生效`): honestly INCONCLUSIVE — boolean switches need TIM restart; `appliedSnapshot` not implemented yet, so pending diff is not judged.
  - Result card shows overall status, counts, each check with icon/label/detail. On device: overall `待检查`（通过 5 · 警告 0 · 失败 0 · 待检查 1）, the only INCONCLUSIVE being `配置生效`.
- **Hook health list** for all 33 registry Hook modules:
  - `已关闭`（config off, not an error）; `待检查`（no report for this module）; `异常`（ERROR, shows latest message/proc/tag）; `MISS`（warn, latest message）; `正常`（only INSTALLED reports; detail shows count/time/proc）.
  - Summary counts: `正常 31 · MISS 0 · 异常 0 · 待检查 0 · 已关闭 2` on current device.
  - Row tap opens module report dialog: config state, health detail, heartbeat, last up to 10 hook reports (time/proc/status/tag/message), hook class/scopes.
- **Event log**:
  - Filter chips: 全部 / 初始化 / 成功 / MISS / 异常; selected tonal chip.
  - `清空日志` action clears event array but keeps heartbeat; shows empty state with restart hint.
  - Rows: time, colored label, module title/tag, message (3 lines), hookTag + proc monospace; tap opens full event dialog.
  - Footer: `显示 n 条 / 当前筛选共 m 条（最多保留 300 条历史事件）`.

### 5. Home integration
- `buildHomeMetrics` now reads `DiagnosticsStore.snapshot`:
  - no heartbeat → `待检查`（warn） + “未收到 TIM 进程心跳；请在 LSPosed 确认作用域并重启 TIM”；
  - heartbeat + any MISS/ERROR module → `有异常`（error）with counts；
  - heartbeat + installed modules only → `已上报`（success, observed: `心跳 com.tencent.tim:MSF · 已上报 31 个模块 INSTALLED`）；
  - heartbeat but no hook reports yet → `已连接`.
- `buildHomeRecentCard` now shows the latest 3 real telemetry events (time/label/message) or honest empty state; card and `查看日志` open Diagnostics.
- Target app card unchanged (real TIM 4.1.0 (4050), 目标已识别).

### 6. Version / changelog
- `app/build.gradle.kts`: `versionCode 31`, `versionName 5.0.0-stage4`; `HookEntry` logs `Telemetry.MODULE_VERSION = 5.0.0-stage4`.
- `Changelog` entry code 31 `5.0.0-stage4` with Stage 4 notes; first launch after update records `lastRunVersionCode=31`.
- README badge/progress updated; this doc added; screenshots in `docs/assets/stage4-*.png`.

## Device verification (2026-12-26)
- Installed Stage 4 APK over Stage 3 (same kyokosama key). Forced TIM restart; TIM pid came back and telemetry arrived:
  - `heartbeat_json`: proc `com.tencent.tim:MSF`, pid 504, moduleVersion `5.0.0-stage4`, TIM `4.1.0` / `4050`.
  - `bt7274_diag` events: **42** total — 38 `hook INSTALLED` + 4 `init`; procs: main 34, `:MSF` 8; **0 MISS, 0 ERROR**; 31 distinct modules reported INSTALLED.
- Home (after telemetry): `已上报 Hook 运行状态`, caption `心跳 com.tencent.tim:MSF · 已上报 31 个模块 INSTALLED`; target `4.1.0 (4050)`.
- Diagnostics summary: `已收到心跳`, `最近心跳：12-26 22:42:59 · com.tencent.tim:MSF · PID 504`, `INSTALLED 31 个模块 · MISS/ERROR 0 个模块 · 事件 42 条`; health counts `正常 31 · MISS 0 · 异常 0 · 待检查 0 · 已关闭 2`.
- 一键诊断: `诊断结果 · 待检查`, `通过 5 · 警告 0 · 失败 0 · 待检查 1`; checks shown: TIM 安装与版本通过, 模块版本与注册表通过, TIM 进程心跳通过, Hook 健康通过, 规则校验通过, 配置生效待检查 (appliedSnapshot 未接入).
- Event log displayed real entries (boot / heartbeat / mod:recall-direct / mod:qzonebanner / …) with time labels and filter chips.
- Rules Center device setup (test data written via root because WeType IME blocked adb package typing): `linkPkgBili=com.example.piliplus`, `linkPkgXhs=com.xingin.xhs`, `linkOpenRules=example.com=com.example.piliplus`.
  - App rules showed `已配置`, real `已安装 ✓` for both packages; custom rule `example.com → com.example.piliplus · 第 1 行` listed with 已安装.
  - URL test sample `b23.tv 示例` (`https://b23.tv/RVdXTiv`) → `命中：内置规则 · 哔哩哔哩`, `匹配域名：b23.tv（URL host：b23.tv）`, `目标包名：com.example.piliplus（已安装 ✓）`, `最终动作：深链打开 APP 页面`.
  - URL test `自定义示例` (`https://example.com/demo`) → `命中：自定义规则 #1`, `匹配域名：example.com`, `com.example.piliplus（已安装 ✓）`, `最终动作：打开 APP 主界面（APP 未注册该 http 链接）`.
  - App-rule edit dialog displayed domains, package field, Save/Cancel; invalid input (`。`) produced inline error `包名格式不合法（如 com.example.app；仅字母/数字/下划线/点，不能有空格）` and was not saved. (Valid package typing through adb was blocked by the device's WeType IME, so valid values were seeded via prefs for test; save/clear/delete paths are implemented with commit + rebuild.)
  - Custom rule edit dialog showed prefilled domain/package + 删除 button; tapping 删除 removed the test rule and prefs showed `linkOpenRules=""` while `linkPkgBili=com.example.piliplus`, `linkPkgXhs=com.xingin.xhs` remained. Test rule was cleaned up; Bilibili/Xiaohongshu packages remain configured on device.
- APK badging: `com.bt7274` versionCode 31 versionName 5.0.0-stage4; signed by kyokosama cert SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`.

## Known boundaries / next
- **appliedSnapshot / pending restart banner / ChangeLog** still not implemented: `配置生效` diagnosis is INCONCLUSIVE; a switch change is not yet diffed against TIM-loaded values. Config change log not present.
- **Presets / backup & restore / update log screen** not yet implemented (Settings still Stage 2 minimal + Changelog first-launch dialog).
- Heartbeat is one-shot per TIM process at Application.onCreate; no periodic liveness; “正常” for a module means install flow reported INSTALLED without MISS/ERROR from reporting processes, not a guarantee every process/feature invocation works. Modules whose scope wasn't launched (or disabled) show 已关闭/待检查.
- Telemetry version mismatch can persist until TIM is force-stopped/restarted after installing a newer module build.
- WeType IME prevented fully automated valid-package typing through adb in dialogs; manual keyboard entry remains to be sanity-checked by user.
- Event history max 300; displayed max 100 per filter; clear logs keeps last heartbeat.
