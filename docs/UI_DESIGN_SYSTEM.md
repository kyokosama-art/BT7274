# BT7274 UI 2.0 — Design System

- Status: Stage 1 baseline + Stage 2 navigation/theme framework implemented
- Product: BT7274 (Better TIM)
- Visual direction: Miuix / HyperOS
- Color strategy: Android Monet dynamic color, with a fixed fallback seed
- Implementation: Kotlin + platform Android Views; no Compose or AndroidX UI dependency
- Compatibility floor: Android 8.0 (API 26)

## 1. Design principles

1. **System-native first.** Use familiar Android interaction patterns and restrained Miuix-like surfaces. Avoid decorative gradients, glass effects, and excessive icon tiles.
2. **Information before decoration.** Show module/target health, pending changes, and actionable errors before feature promotion.
3. **One semantic language.** Every screen uses the same color roles, spacing, typography, shape, and motion tokens.
4. **Progressive disclosure.** Feature lists show name, concise explanation, and state. Technical details, dependencies, risk notes, and diagnostics live in detail screens.
5. **No fabricated telemetry.** A preference being enabled is not proof that its Hook initialized successfully. Unknown runtime state must be displayed as unknown.
6. **Preserve behavior.** UI 2.0 must not rename SharedPreferences keys, change defaults, alter Hook registration, or silently change feature semantics.

## 2. Navigation model

The primary navigation has five destinations:

| Destination | Responsibility | Initial content |
|---|---|---|
| Home | Overview and actionable status | Module state, target app, pending restart, shortcuts, recent events |
| Features | All existing feature switches | Search, categories, feature rows, feature detail |
| Rules | Link routing configuration | Bilibili package, Xiaohongshu package, custom `domain=package` rules |
| Diagnostics | Runtime evidence | Initialization events, Hook success/MISS/error/unknown, filters |
| Settings | App-wide preferences | Appearance, Monet behavior, update, backup/restore, about |

Navigation state is independent of the feature configuration state. A destination change must not write feature preferences.

## 3. Feature inventory and migration mapping

The current `MainActivity.sectionSpecs()` defines **41 feature rows** across six existing groups. `Config.kt` additionally exposes three link-routing string values. The 41 rows are reorganized, not deleted:

| UI 2.0 category | Existing keys |
|---|---|
| Identity & compatibility | `identity`, `spoofQua`, `spoofAppId`, `spoofOnlyOutsideAuth`, `featureUnlock`, `unlockMiniApp` |
| Cards & links | `arkClickBypass`, `fixWebViewUa`, `cardFallback`, `miniAppToLink`, `miniAppBrowser`, `noApplet` |
| Messages & conversation | `antiRecall`, `keepRecallContent`, `blockLegacyRevoke`, `recallTipRewrite`, `unlockLeftSlip`, `autoSendOriginalPhoto`, `galleryTransparentBg`, `chatInputHint`, `hideTabUnread`, `flashPicAsImage`, `accurateGagTime`, `disableLeftSwipeVibrate` |
| Interface cleanup | `timMineEntry`, `profileSelectable`, `suppressUpdateDialog`, `hideQZoneAd`, `hideQZoneVipTip`, `removeQbossAd`, `hideQZoneBanner`, `removeDotOne`, `offRelationship`, `disableCrashReport`, `removeSelectedMediaLimit`, `removeShareLimit` |
| Groups & titles | `fullTroopJoinTime`, `sortAtList`, `unlockTroopTitles` |
| Experiments & diagnostics | `channelProxyBlock`, `debugLog` |

Rules screen owns the existing string keys `linkPkgBili`, `linkPkgXhs`, and `linkOpenRules`. They remain in the same preference file and retain their current meanings.

The following hierarchy relationships must remain visible in UI 2.0: `identity` controls the identity sub-options; `featureUnlock` controls mini-app SDK unlock; `antiRecall` controls the recall sub-options. UI must communicate parent/child dependency without deleting or rewriting child values when a parent is disabled.

Risk labels are required for `spoofAppId`, `hideQZoneVipTip`, and `channelProxyBlock`. Their current defaults and descriptions in `Config.kt` are authoritative. Do not silently change defaults during migration.

## 4. Color system

### 4.1 Source

- API 31+: resolve Android system accent palettes at runtime. Prefer tonal palette roles (accent 1/2/3) over hard-coded hue assumptions.
- API 26–30: generate a coordinated palette from `UiPalette.FALLBACK_SEED` (`#4B9B91`).
- Re-resolve on configuration changes, including wallpaper-driven system theme changes where the OS exposes updated resources.
- Miuix surfaces remain mostly neutral. Dynamic color is concentrated in primary actions, selected navigation, switches, status accents, and low-emphasis tonal containers.

### 4.2 Semantic roles

| Role | Usage | Dynamic? |
|---|---|---|
| `primary` / `onPrimary` | Main action, selected state | Yes |
| `primaryContainer` / `onPrimaryContainer` | Selected chip, prominent tonal surface | Yes |
| `secondary` / container | Secondary actions and category accents | Yes |
| `tertiary` / container | Supporting accent, not status severity | Yes |
| `background` | Window/page background | Neutralized |
| `surface` | Main cards and grouped lists | Neutralized |
| `surfaceVariant` | Secondary panels and input backgrounds | Neutralized |
| `outline` / `outlineVariant` | Dividers, subtle borders | Neutralized |
| `error` | Failure and destructive actions | Fixed semantic hue |
| `warning` | Risk and pending attention | Fixed semantic hue |
| `success` | Confirmed healthy state | Fixed semantic hue |

Do not use wallpaper-derived primary color to communicate success, warning, or error. Status meaning must remain stable across wallpapers.

### 4.3 Dark and light surfaces

Dark mode uses a neutral graphite base (`#101113` reference) with gently lifted surfaces. Light mode uses a soft neutral background (`#F5F5F7` reference) and white primary cards. Avoid pure black/white as large page fills. Dynamic accent tint on neutral surfaces should be subtle and must not reduce text contrast.

## 5. Shape, spacing, and sizing

The source of truth is `ui/design/UiTokens.kt`.

| Token | Value |
|---|---:|
| Spacing scale | 2 / 4 / 8 / 12 / 16 / 20 / 24 / 32 dp |
| Section separation | 28 dp |
| Compact radius | 12 dp |
| Control radius | 14 dp |
| Card radius | 20 dp |
| Prominent radius | 24 dp |
| Hero radius | 28 dp |
| Pill radius | 999 dp |
| Minimum touch target | 48 dp |
| Bottom navigation target height | 76 dp (excluding system insets) |
| Divider | 1 dp |

Use 20 dp for grouped Miuix cards by default. Reserve 24–28 dp for prominent surfaces. Do not wrap every icon in a colored square; use standalone icons for ordinary rows.

## 6. Typography

Use platform sans-serif families and Android font scaling. Avoid custom fonts in Stage 1.

| Role | Size | Weight |
|---|---:|---|
| Label / metadata | 12 sp | Regular / Medium |
| Secondary body | 13 sp | Regular |
| Body | 15 sp | Regular |
| Row title | 16 sp | Medium |
| Page title | 20 sp | Medium / Bold |
| Headline | 24 sp | Medium |
| Display | 30 sp | Bold |

Avoid letter-spacing on Chinese body text. Use tabular numerals for versions, counts, and timestamps where available.

## 7. Component rules

- **Top app bar:** title + optional contextual action; no duplicate settings affordance on every page.
- **Hero/status card:** one per Home page at most. It reports module and target status only when supported by real evidence.
- **Feature row:** title, one-line summary, state control, optional risk/dependency indicator. Row height should comfortably support a 48 dp touch target.
- **Feature detail:** full description, current preference state, dependency explanation, risk note, effective-time note, and related diagnostics.
- **Rule editor:** explicit domain and package fields, validation, duplicate detection, and a preview/test action. Preserve the existing newline-delimited `domain=package` storage format until a separate migration is approved.
- **Status chip:** always includes text or an accessible content description; color alone must not convey state.
- **Bottom navigation:** five destinations, selected state uses primary tonal treatment; inactive destinations stay neutral.
- **Pending restart banner:** show only when a persisted value differs from the last applied snapshot, if such a snapshot is implemented. Until then, do not infer pending restart merely from a switch interaction.
- **Diagnostics:** distinguish `SUCCESS`, `MISS`, `ERROR`, `NOT_RUN`, and `UNKNOWN`. Do not derive Hook health from preference values.

## 8. Motion and feedback

Use the motion durations in `UiTokens.Motion`: micro 100 ms, standard 180 ms, emphasized 260 ms, page transition 300 ms. Prefer opacity/translation/scale changes with restrained amplitude. Respect system animator duration scale and reduced-motion expectations. No looping decorative animations.

All toggles must provide immediate visual feedback, but any runtime effect requiring a TIM process restart must be described accurately. Avoid success toasts unless the write operation has actually completed.

## 9. Accessibility and responsive behavior

- All interactive controls have at least a 48 dp touch target.
- Text contrast must meet WCAG AA where practical (4.5:1 for normal text; 3:1 for large text and essential UI graphics).
- Support font scaling without clipping labels or hiding switches.
- Provide content descriptions for icon-only actions.
- Respect display cutouts, status/navigation bar insets, gesture navigation, and edge-to-edge layout.
- On narrow screens, stack dashboard metrics rather than compressing text. On wide screens, constrain content width and avoid stretched list rows.

## 10. Compatibility and migration constraints

1. Keep `applicationId`, Xposed entry points, scope, Hook classes, and target package unchanged.
2. Keep every existing SharedPreferences key and default value unchanged.
3. Do not change the meaning of `uiStyle` until migration code is ready; UI 2.0 may remove the user-facing Material selector while safely reading old values.
4. Keep the three link settings and their current serialization format intact.
5. Do not add Compose, AndroidX UI, or third-party UI dependencies in this redesign.
6. Keep minSdk 26 support. Monet is an enhancement on API 31+, not a requirement for launch.
7. Existing update, changelog, installer, and world-readable preference behavior must continue working.

## 11. Stage 1 exit criteria

- [x] Product direction and five destinations defined.
- [x] Existing feature keys mapped to the new categories.
- [x] Monet/fallback color roles specified.
- [x] Shared spacing, shape, typography, size, and motion tokens added.
- [x] Compatibility constraints documented.
- [ ] Visual component review against the supplied Miuix screenshot.
- [x] Stage 2 navigation skeleton and theme resolver implementation.
