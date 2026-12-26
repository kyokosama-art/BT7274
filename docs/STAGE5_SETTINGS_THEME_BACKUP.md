# BT7274 UI 2.0 — Stage 5: Settings, Theme & Backup

Status: **implemented, compiled, installed and verified on device** (Android 17 / 1200×2608, TIM 4.1.0 versionCode 4050, 2026-12-26). Build: `versionCode 32`, `versionName 5.0.0-stage5`, kyokosama cert (SHA-256 `9ac4b32d…43899498`).

## Delivered

### 1. Settings page — complete
Replaced the Stage-2 placeholder Settings destination with `buildSettingsPage()`:
- 外观 → `buildStyleSettingCard()`: Miuix / Material selector (real theme effect; commits `uiStyle` then `recreate()`).
- 主题与动态取色 → `buildThemeSettingCard()`: color mode (跟随系统/浅色/深色), Monet switch, accent row preview dot + picker.
- 软件更新 → existing `buildUpdateCard()` (auto-update switch, status, 检测更新, GitHub releases; safe lazy binding).
- 数据与备份 → `buildBackupCard()`: 导出备份 / 导入备份 + status line + schema/privacy note.
- 配置预设 → `buildPresetsCard()`: 极简 / 日常 / 完整增强 with preview + confirmation.
- 关于 → `buildAboutCard()`: version, 更新日志 viewer, 开源许可与致谢, license/project footer.
- New helper rows/buttons: `settingsActionButton`, `settingsInfoRow`, `settingsLinkRow`, `buildSettingsFooter`.
- Scroll position preserved across rerenders (e.g. after export/import dialogs/presets); style/theme changes deliberately recreate at top.

### 2. Real theme engine
`ThemeManager.kt` extended (while keeping `UiPalette` and all existing pages working):
- `isDark(context, colorMode)`: `system` / `light` / `dark`; MainActivity reads prefs **before** `setTheme(...)`.
- `resolve(context, dark, monetEnabled, seedColor)`:
  - `monetEnabled && API 31+` → system dynamic accent roles (`system_accent1/2/3_600/500`), as before.
  - Monet off / API < 31 → palette derived from `themeSeed` or built-in brand teal (`BRAND_SEED #4B9B91`); dark mode lightens primary; containers/secondary/tertiary mixed consistently; semantic error/warning/success remain fixed (not wallpaper-derived).
- `ACCENT_PRESETS`: 品牌青绿 `#4B9B91`, 冰川蓝 `#2F7FD8`, 紫罗兰 `#7C5CDB`, 琥珀橙 `#C77A12`, 玫瑰红 `#C2475F`; custom `#RRGGBB` dialog with regex validation; `accentName()` for display.
- **Miuix vs Material**: `miuix = prefs.getString("uiStyle","miuix") != "material"` (old `uiStyle` preference now effective again; device legacy `material` value rendered correctly before switching). Both styles share layout/IA; Material adds stronger primary tint on `background/surface/surfaceLow` (tonal surfaces) and uses the Stage-4 Material top-bar/update-card branches; Miuix keeps neutral HyperOS-style whitespace.
- `onCreate`: `prefs = Config.edit(this)` before `ThemeManager.isDark`, so color mode is honored on cold start/recreate. Status/navigation bar colors & icon appearance follow.

### 3. Theme settings behaviour
- **页面风格**: Miuix / Material option cards; tap saves `uiStyle` commit + `makePrefsWorldReadable` + `recreate()`.
- **颜色模式**: segmented chips `跟随系统 / 浅色 / 深色`; commit `colorMode` + recreate. Dark/light switch verified on device with prefs `colorMode=dark`, then `light`, then `system`.
- **Monet 动态取色**: switch; commit `monet` + recreate. Android <12 copy explains it only takes effect on 12+.
- **主色调**: row with live preview dot and current label:
  - When Monet on (API31+) shows `跟随壁纸（Monet）`; selecting a preset/custom turns Monet off and stores `themeSeed`.
  - Dialog list: 跟随壁纸（Monet 动态取色）/ 品牌青绿 #4B9B91 / 冰川蓝 #2F7FD8 / 紫罗兰 #7C5CDB / 琥珀橙 #C77A12 / 玫瑰红 #C2475F / 自定义 Hex….
  - Custom dialog validates 6 hex digits (`#RRGGBB`), stores ARGB int, turns Monet off, recreates.
  - Verified: selecting 品牌青绿 persisted `monet=false`, `themeSeed=-11822191`, `uiStyle=miuix`, `colorMode=system`; Settings displayed `当前：品牌青绿`; selecting 跟随壁纸 restored `monet=true`, `themeSeed=0`. Custom Hex dialog opened and showed validation hint; cancelled without change (WeType IME blocked automated typing, same as Stage 4).

### 4. Backup & restore
New `app/src/main/java/com/bt7274/backup/BackupManager.kt` + Settings SAF flow (`startBackupExport/Import`, `onActivityResult`, `exportBackupTo`, `importBackupFrom`, `planBackup`, `showImportPreview`, `showImportRiskConfirm`, `applyBackup`).
- **Export** (schema=1 JSON):
  ```json
  {"schema":1,"app":"BT7274","appVersion":"5.0.0-stage5","exportedAt":...,
   "toggles":{ ...41 booleans... },
   "linkRules":{"linkPkgBili":"...","linkPkgXhs":"...","linkOpenRules":"..."},
   "appearance":{"uiStyle":"miuix","colorMode":"system","monet":true,"themeSeed":0},
   "settings":{"autoUpdate":true}}
  ```
  via `ACTION_CREATE_DOCUMENT` (`application/json`, suggested name `BT7274-backup-v<ver>-yyyyMMdd-HHmm.json`), written with `contentResolver.openOutputStream("wt")`; UTF-8 byte count shown in success dialog and Settings status line.
- **Excluded from backup**: diagnostics events/heartbeat (`bt7274_diag`), `lastRunVersionCode`, pending install/APK, `appliedSnapshot` (not implemented), device IDs, accounts/tickets/cookies, file paths. Verified exported file keys exactly: schema, app, appVersion, exportedAt, toggles, linkRules, appearance, settings.
- **Import** via `ACTION_OPEN_DOCUMENT` type `application/json` (changed from `*/*` because ColorOS with `*/*` opened a fingerprint-gated file manager; JSON filter opens the normal file picker with a one-time “安全访问” confirmation).
  - Reads max 512KB, UTF-8, parses `BackupManager.parse`: requires schema=1 and app=BT7274; validates each whitelist field type; unknown keys collected as ignored list (`toggles` unknown, `linkRules` unknown, appearance/settings unknown); type errors collected and skipped. Invalid schema/app/JSON shows clear error dialog and writes nothing.
  - **Preview dialog** (`showImportPreview`): file appVersion, counts of toggle/link/appearance/update-strategy changes, on/off counts, first 10 toggle diff lines (title old→new), appearance diff lines, ignored unknown key count, type-error list (first 6), note that booleans need TIM restart / link rules immediate / appearance reloads UI; if backup contains warning/high toggles = true, lists them and requests extra confirmation.
  - **Extra risk confirmation** (`showImportRiskConfirm`) for `warning || risk != LOW` toggles that the backup wants true (e.g. `hideQZoneVipTip`, `spoofAppId`, `channelProxyBlock`): explains risk/side effects; positive `我了解风险，继续导入`; negative cancels. HIGH is never silently imported.
  - **Apply** (`applyBackup`): commits only whitelist fields; records diff summary in Settings status line; shows completion dialog (“开关变更 … · 链接规则变更 … · 外观变更 … · 更新策略变更 …”; booleans → restart TIM; link rules → immediate; appearance → UI reload). If appearance changed, tapping 知道了 triggers `recreate()`; otherwise Settings rerenders preserving scroll.
- **Verified on device**:
  - Export saved `/data/media/0/Download/BT7274-backup-v5.0.0-stage5-20261226-2257.json` (1572 bytes); parsed on host: schema=1, app=BT7274, appVersion=5.0.0-stage5, 41 toggles, `linkRules {linkPkgBili: com.example.piliplus, linkPkgXhs: com.xingin.xhs, linkOpenRules: ""}`, appearance `{uiStyle: miuix, colorMode: system, monet: true, themeSeed: 0}`, settings `{autoUpdate: true}`, no diagnostics/lastRun keys. Export success dialog shown (`已导出备份（1572 字节）…`).
  - Import test file `BT7274-import-test.json` (derived from export): `hideQZoneAd true→false`, `hideQZoneVipTip false→true` (MEDIUM warning), unknown `toggles.notARealToggle:true`, appearance `colorMode=light, monet=false, themeSeed=-11822191`, autoUpdate unchanged. Picker confirmed file (`预览(1/100)`), preview dialog reported `开关：将变更 2 项（开启 1 · 关闭 1）· 链接规则 0 · 外观 3 · 更新策略 0 · 忽略未知 key 1`; Continue → risk dialog listed `隐藏空间 VIP 提示（副作用）（中风险）` + side effect; confirm → completion dialog `开关变更 2 项 · 链接规则变更 0 项 · 外观变更 3 项 · 更新策略变更 0 项`; prefs showed `hideQZoneAd=false`, `hideQZoneVipTip=true`, `colorMode=light`, `monet=false`, `themeSeed=-11822191`, `uiStyle=miuix`; unknown key was not written; tapping 知道了 recreated UI and Settings showed `当前：品牌青绿`.
  - After test, prefs restored to clean recommended defaults + configured link rules; test backup/export/import files and temp files removed from device; appearance restored to `uiStyle=miuix, colorMode=system, monet=true, themeSeed=0`, toggles `38 true / 3 false` (`spoofAppId`, `hideQZoneVipTip`, `channelProxyBlock`), `linkPkgBili=com.example.piliplus`, `linkPkgXhs=com.xingin.xhs`, `linkOpenRules=""`, `lastRunVersionCode=32`, `autoUpdate=true`.
  - Note: one intermediate root-XML restore was malformed (`<int value=…>text</int>`) and SharedPreferences fell back to only `lastRunVersionCode`; fixed by rebuilding clean XML from the exported backup; final prefs verified 43 booleans (41 switches + monet + autoUpdate), 5 strings (3 link rules + uiStyle + colorMode), 1 int (themeSeed), file size unchanged across app launch. This was a test-harness mistake, not an app import bug.

### 5. Presets
`presetOnKeys(id)`, `showPresetPreview`, `showPresetMediumConfirm`, `applyPreset`.
- **极简模式**: only 消息增强 + 界面净化 with `defaultOn && LOW` → 18 keys enabled; all other toggles false.
- **日常模式（推荐）**: all `defaultOn && LOW` → 38 keys enabled; 3 default-off keys (incl. HIGH) remain false.
- **完整增强**: daily + optional `hideQZoneVipTip` (MEDIUM) requiring second confirmation (`开启带副作用项？` with `确认开启并应用` / `仅应用 LOW 风险项` / cancel); HIGH (`spoofAppId`, `channelProxyBlock`) never auto-enabled. (Full-enhancement medium branch implemented/compiled; device exercised minimal and daily; MEDIUM confirmation logic shares same dialog pattern as import warning which was device-verified.)
- Presets only write the 41 boolean toggles; never link rules/appearance/update strategy. Previews show 将开启/将关闭 counts vs current prefs; apply shows enabled count and “link rules/appearance/update strategy unchanged; restart TIM for switches”.
- Verified: 极简 preview `将开启 0 项 · 将关闭 20 项`; apply dialog `当前启用偏好：18 / 41 项`; daily preview `将开启 20 项 · 将关闭 0 项`; apply `38 / 41 项`; stored false keys exactly `spoofAppId`, `channelProxyBlock`, `hideQZoneVipTip`; link rules preserved.

### 6. Update / changelog / about
- Update card on Settings shows current version + check/auto-update; auto-check observed `已是最新版本 v5.0.0-stage5`.
- 更新日志 row shows `Changelog.entries` in a scrollable dialog (v5.0.0-stage5 stage notes + previous entries). First launch of Stage 5 after update popped `更新日志 · v5.0.0-stage5` with `开始使用`, then `lastRunVersionCode=32`.
- 关于 includes version, design references (SukiSU-Nova design language only / QAuxiliary port / Material Icons Apache-2.0), AGPL-3.0 + QAuxiliary license note, updater repo, non-affiliation.
- Version bump: `app/build.gradle.kts` versionCode 32 / 5.0.0-stage5; `Telemetry.MODULE_VERSION = 5.0.0-stage5`; `Changelog` entry code 32.

## Device verification (2026-12-26)
- APK built manually (Kotlin 2.0.20, SDK build-tools 35.0.0, javac/d8/zipalign/kyokosama signing), installed over Stage 4; badging: `com.bt7274` versionCode 32 versionName 5.0.0-stage5.
- Settings screenshots in `docs/assets/`: `stage5-settings-material.png` (legacy uiStyle=material honored and rendered), `stage5-settings-miuix.png`, `stage5-settings-light.png`, `stage5-settings-teal.png`, `stage5-settings-imported.png`.
- TIM force-stopped/restarted after Stage 5 install; telemetry heartbeat: `com.tencent.tim:MSF`, PID 30877, `moduleVersion=5.0.0-stage5`, TIM 4.1.0/4050; events total 94 — 84 `hook INSTALLED`, 10 `init`; processes main 68 / :MSF 16 / :peak 10; **0 MISS / 0 ERROR**; 31 distinct modules reported INSTALLED.
- Final Home restored: `● 目标已识别`, `4.1.0 (4050)`, `已上报`, `当前偏好已启用 38 / 41 项`, heartbeat `com.tencent.tim:peak` (latest reported process) · `已上报 31 个模块 INSTALLED`.
- Final prefs: 43 booleans (41 switches + monet + autoUpdate), 5 strings (linkPkgBili/linkPkgXhs/linkOpenRules/uiStyle/colorMode), 1 int (themeSeed), lastRunVersionCode=32.

## Known boundaries / next
- `appliedSnapshot` / pending-restart banner / ChangeLog still not implemented → Diagnostics “配置生效” remains INCONCLUSIVE; boolean changes after presets/import/import UI still require manual TIM restart with no diff list yet.
- Heartbeat is one-shot per TIM process at Application.onCreate (not periodic liveness); “正常” means reported install flow completed without MISS/ERROR from reporting processes.
- Backup import relies on system document picker; on ColorOS first open shows a “安全访问” prompt, and `*/*` was avoided in favor of `application/json` to prevent a fingerprint-gated file manager. Very old `.json` with other MIME might be greyed; standard exported backups work.
- Custom Hex/preset/full-enhancement medium confirmation paths were compiled and UI-opened/tested where possible; WeType IME prevented automated typing of hex/package strings (validation/display logic verified otherwise).
- No Compose/AndroidX added; all new code is platform Views + Kotlin/org.json. Hook implementations unchanged except Stage-4 telemetry and version constant.
