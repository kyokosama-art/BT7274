# BT7274 UI 2.0 — Stage 6: Pending Restart Snapshot, Change Log & Icon Fix

Status: **implemented, compiled, installed and verified on device** (2026-12-26). Build `versionCode 33`, `versionName 5.0.0-stage6`, kyokosama cert `9ac4b32d…43899498`.

## 1. Icon fix — why icons showed as solid squares

The Material SVG fetch script copied every `<path d="…">` as a white-filled Android vector path. Google's 24px SVGs usually include an invisible bounding path `M0 0h24v24H0z` (or `M0,0h24v24H0V0z`) with `fill="none"`/`fill-opacity="0"`; stripping the fill attribute made it a solid white 24×24 rectangle covering the real glyph — so most icons rendered as tinted squares.

Fix: removed the bounding-box path from **24 drawable XMLs** (all except `ic_groups`, `ic_palette`, `ic_science` which had no such path). Audited: all `ic_*` references exist; every vector now has only its real glyph paths (`scripts/audit_vector_paths.py`, `scripts/fix_vector_icons.py`).

## 2. Applied snapshot (`appliedSnapshot`)

- `Config.snapshot()` returns all 41 boolean switch values loaded by the TIM process (generated mapping, asserted 41 keys).
- `HookEntry.handleLoadPackage`: after `Config.init(null)` → `Telemetry.setProc(proc)` → `Telemetry.reportApplied(Config.snapshot())` → boot event. Queued and flushed once Context is available (Application.onCreate hook / LinkRouter fallback).
- `Telemetry.reportApplied` posts `{kind:"applied", ts, proc, moduleVersion, toggles:{41 booleans}}`.
- `ConfigProvider.call("report")` → `DiagnosticsStore.record`: stores `applied_json` in `bt7274_diag` and appends init event `TIM 已加载配置快照 · 开启 X / 41 项 · 模块 …`.
- `DiagnosticsStore.Snapshot` now includes `applied: Applied(ts, proc, moduleVersion, toggles)`.
- UI `pendingToggleDiffs(snapshot)` compares current `prefs.getBoolean(key, defaultOn)` with `applied.toggles[key]` for all 41 keys. No snapshot → no inferred pending list.

## 3. Home — real pending-restart banner

`buildHomePage`: after metrics, if `pendingToggleDiffs()` non-empty → `buildPendingBanner(diffs)` (warningContainer, schedule icon):
- Title: `配置已修改，需要重启 TIM`
- Body: `有 N 项配置发生变化。强制停止并重新启动 TIM 后生效。` + first 3 changed toggles (`标题：开 → 关`) + ellipsis
- Action `查看变更记录 →` / whole banner click → sets `logFilter="config"` and renders Diagnostics.
- Banner absent when snapshot missing or matches current values (verified initial and after clean TIM restart).

## 4. Configuration change log

`DiagnosticsStore.recordConfigChange(ctx,key,before,after,label,source)` writes a `kind="config", status="CHANGE", hookTag=key, proc=source, message="label：before → after"` event into the existing 300-event ring (bt7274_diag), no new storage/sensitive data.
- `setTogglePreference(key,value,source)` central helper: compares current, commits boolean, records change. Used by:
  - feature detail switches (`writeToggle` → source `ui`);
  - direct single-toggle rows in Feature Center (`buildModuleRow` → source `ui`);
  - record source in event proc.
- `commitPref(key,value)` for link rules records `linkPkgBili`/`linkPkgXhs`/`linkOpenRules` changes with labels and source `ui` (values abbreviated to 80 chars, newlines ` / `).
- `applyPreset` snapshots all 41 values before commit and records each changed toggle with source `preset`.
- `applyBackup` records changed toggles and link rules with source `import`.
- Logs UI: filter chip `配置变更` (`logFilter="config"` → events `kind=="config"`); event label `配置变更`, primary color; event dialog shows source in `proc` (ui/preset/import), key in hookTag, message old→new. Home 最近动态 also shows config events via existing eventLabel/eventColor.

## 5. Diagnostics — real config effectiveness

- Summary card adds a `配置生效` line:
  - no applied snapshot → `尚未收到 TIM 已加载配置快照…` (textSub)
  - pending empty → `当前 41 项开关与 TIM 已加载快照一致（快照时间 · proc）` (successColor)
  - pending non-empty → `待重启生效：N 项…` (warn) with first 3 titles.
- `runDiagnosis` config check now:
  - PASS: snapshot exists and pending empty (`当前 41 项布尔开关与 TIM 已加载快照一致…`);
  - WARN: pending list with titles and before→after;
  - INCONCLUSIVE: no snapshot.
- **Hook health now uses applied snapshot** for runtime enable/disable when available: a module disabled only in saved prefs (pending after toggle/preset) is still shown per TIM-loaded config until restart; detail `TIM 已加载配置为关闭（当前保存的修改待重启后生效）`. Without snapshot fallback to previous current-config behaviour.
- Event label/color handles `config`.

## 6. Version / changelog
- `app/build.gradle.kts`: `versionCode 33`, `versionName 5.0.0-stage6`.
- `Telemetry.MODULE_VERSION = 5.0.0-stage6`; HookEntry log uses it.
- `Changelog` entry code 33 `5.0.0-stage6` (icon fix, applied snapshot, pending banner, change log, config diagnosis, version); README badge/progress updated.
- Note: after installing a new build, force-stop and restart TIM so LSPosed loads the new module code; otherwise old heartbeat/snapshot remains (observed once while testing; second restart produced stage6 snapshot and proc).

## Device verification (2026-12-26)
- Installed Stage 6 over Stage 5; first clean launch with restored prefs: Home had **no pending banner**; metrics `33 / 41 / 已上报`, heartbeat `com.tencent.tim:MSF`, `已上报 31 个模块 INSTALLED`.
- Forced TIM restart: `applied_json` proc `com.tencent.tim:video`, moduleVersion `5.0.0-stage6`, toggles 41, enabled 38; events ring then 214 entries (166 `hook INSTALLED`, 28 `init`, 20 `config CHANGE` from minimal-preset test); no MISS/ERROR recorded.
- Applied **极简模式** (18/41) after snapshot: Home immediately showed:
  - `配置已修改，需要重启 TIM`
  - `有 20 项配置发生变化。强制停止并重新启动 TIM 后生效。身份伪装总开关：开 → 关；QUA 版本串 → QQ 9.5.0：开 → 关；AppID 仅在非登录链路生效：开 → 关；…`
  - `查看变更记录 →`
  - screenshot `docs/assets/stage6-pending.png`.
- Clicked `查看变更记录 →`: Diagnostics summary showed `待重启生效：20 项配置已保存但尚未被 TIM 加载：身份伪装总开关、QUA 版本串 → QQ 9.5.0、AppID 仅在非登录链路生效…`; `logFilter=config` event list includes preset change records (e.g. `preset | removeSelectedMediaLimit | 移除选择媒体 20 张限制：开 → 关`). Hook health before restart shows modules per applied snapshot (not current saved prefs).
- Restored clean prefs (daily defaults 38 on / 3 off, link rules Bili/Xhs retained, appearance miuix/system/monet true/themeSeed 0, lastRun 33), force-stopped/restarted TIM: new `applied_json` proc `com.tencent.tim:video`, moduleVersion `5.0.0-stage6`, 41 toggles / 38 on; heartbeat ts new. Reopened app: Home **no pending banner** (screenshot `docs/assets/stage6-home.png`).
- Ran 一键诊断 after restart: `配置生效：当前 41 项开关与 TIM 已加载快照一致（快照 12-26 23:14:46 · com.tencent.tim:video）。`；`诊断结果 · 通过`，`通过 6 · 警告 0 · 失败 0 · 待检查 0`（screenshot `docs/assets/stage6-diagnosis.png`）。
- Final prefs: 43 booleans (41 toggles + monet + autoUpdate), 5 strings (3 link rules + uiStyle + colorMode), 1 int themeSeed, lastRunVersionCode 33; linkPkgBili=com.example.piliplus, linkPkgXhs=com.xingin.xhs, linkOpenRules empty; toggles 38 on / 3 off (`spoofAppId`, `hideQZoneVipTip`, `channelProxyBlock`).
- Icon fix verified structurally: 24 icon XMLs now contain only glyph paths; no `M0 0h24v24H0z` bounding rectangles remain (`scripts/audit_vector_paths.py`).
- APK badging: versionCode 33 / 5.0.0-stage6, kyokosama cert.

## Known boundaries / next
- Heartbeat is still one-shot per TIM process at Application.onCreate (not periodic liveness).
- Config change history lives in the same 300-event ring as telemetry; heavy log volume can push older change records out. A dedicated persistent change-history store (e.g. last 100 config changes separate from logs) is the next refinement if needed.
- `Config.snapshot()` is generated manually from Config booleans; adding/removing toggles must update snapshot map + FeatureRegistry + sanity counts together (will add a build-time check later).
- Appearance changes, link rule validation and backup schema are local-only; no cloud sync/encryption.
- No Compose/AndroidX; no Hook behavior changes except telemetry/snapshot/version reporting.
