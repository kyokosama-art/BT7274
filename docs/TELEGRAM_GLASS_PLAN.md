# BT7274 Telegram UI 规划（参考 Material3TIM）

> 目标：TIM 页面整体变成 Telegram 风格（聊天列表 / 聊天详情 / 联系人 / 我），底栏为 LSPosed 注入后的液态玻璃悬浮底栏，全应用支持莫奈取色（动态取色）。

## 0. 结论与边界

- **可行，但不是给现有 BT7274 再加几个 Hook 的量级。** 现有 BT7274 是「保留 TIM 原生界面 + 点状 Hook」；本需求是**接管整个 UI 层**，需要一个带 Compose 的独立 UI 工程。
- 最快路线：**fork `linx3141/Material3TIM`，加第三套主题 `UiMode.Telegram`**，复用它的 `TimBridge` 数据层和 `TimUiHook` 注入层，不改 TIM 内核与网络层。
- 不建议从零写数据桥：Material3TIM 的 `TimBridge` 约 25.7k 行 / 804 个函数，覆盖会话、消息、收发、联系人、资料、群管理、表情、图片、语音、红包、通知等。
- 许可：Material3TIM 是 GPL-3.0；BT7274 已是 AGPL-3.0（+ QAuxiliary EULA）。fork 后继续开源、保留版权与修改声明，新增 Telegram 主题与玻璃底栏同样开源。

## 1. Material3TIM 的架构（直接照搬的部分）

```
TIM 进程 (com.tencent.tim)
  └─ LSPosed 入口 MainModule
       └─ TimUiHook：在 TIM 启动/Activity 创建时挂接 UiHost
            └─ UiHost：用 Compose 的 MainActivity 接管 TIM 界面
                 ├─ ui/（Compose 页面：聊天列表、聊天详情、联系人、资料、设置…）
                 ├─ data/（AppDataSources / Repository / Model）
                 └─ xposed/TimBridge：反射 TIM 内核与 QRoute 取真实数据
```

- `xposed/TimUiHook.kt`：负责“何时接管 TIM 的哪个 Activity”。
- `xposed/UiHost.kt`：宿主模式与独立 App 模式的切换。
- `xposed/ModuleResources.kt`：把模块 APK 的资源（图标/字体）暴露给 TIM 进程。
- `ui/component/liquid/{CombinedBackdrop,InnerShadow,Lens,Vibrancy}.kt`：液态玻璃相关绘制，可直接改造为底栏使用。
- `ui/theme/{MonetContext,DynamicColorSchemeCompat,Theme,Colors,PaletteModels}.kt`：动态取色与主题层；Material3TIM 默认是 Material 3 Expressive / Miuix，新增 Telegram 只需加一个主题分支。

## 2. Telegram 风格设计 token（浅色 fallback；实际颜色由 Monet 覆盖）

| 角色 | 色值 | 用途 |
|---|---|---|
| primary | `#3390EC` | 选中态、未读角标、发送按钮、链接 |
| onPrimary | `#FFFFFF` | 主色上的文字/图标 |
| primaryContainer | `#D7E9FF` | 选中导航胶囊、自己气泡的 tint 参考 |
| onPrimaryContainer | `#0B2B4C` | container 上文字 |
| background | `#FFFFFF` | 列表/页面背景 |
| surface | `#FFFFFF` | 卡片、输入栏 |
| surfaceVariant | `#EEF3F8` | 搜索框、输入框底色 |
| onSurface | `#1A1F26` | 主文字 |
| onSurfaceVariant | `#5C6B7A` | 副标题、时间、预览 |
| outline | `#C9D6E3` | 分割线、描边 |
| bubbleIncoming | `#FFFFFF` | 对方气泡（浅色） |
| bubbleOutgoing | `#EEFFDE` | 自己气泡（Telegram 经典浅绿；可换成 primary tint） |
| chatWallpaper | `#D6E6F7 → #F2F7FC` + 低对比图案 | 聊天背景 |

深色：background `#0E1621`、surface `#17212B`、bubbleIncoming `#182533`、bubbleOutgoing `#2B5278`、文本 `#FFFFFF`、次级文本 `#8AA0B4`。最终全部由 `MaterialTheme.colorScheme` 的语义角色驱动，Telegram token 只做映射，不写死颜色。

形态 token：头像 54dp 圆形、列表行高 72dp、未读角标全圆角 primary/onPrimary、聊天气泡圆角 18dp（尾角 6dp）、日期 chip 圆角 999、输入栏 `surface` 圆角 24dp 悬浮 + 右侧圆形 primary 发送按钮、底栏玻璃胶囊（见下）。

## 3. 液态玻璃底栏（Liquid Glass Bottom Bar）

形态：4 个 tab（消息 / 联系人 / 发现 / 我），悬浮胶囊，距左右 16dp、距底部为 `navigationBars + 10dp`，高 68dp、全圆角 34dp。

层级（由下到上）：
1. 页面内容（列表/聊天）延伸到底栏下方；
2. **Backdrop 模糊层**：对底栏形状区域采样后做高斯模糊。Material3TIM 的 `CombinedBackdrop` 已实现该思路，直接复用/裁剪到 `LiquidGlassBar`。
   - API 31+ 可用 `RenderEffect.createBlurEffect(28dp, 28dp, TileMode.CLAMP)`，但注意 `Modifier.blur()`/`graphicsLayer{renderEffect}` 模糊的是**自身绘制内容**，要做“透出背后内容”的玻璃必须像 Material3TIM 那样先绘制一份背景副本再裁剪模糊；
   - API 26–30 降级：`RenderScript` 或半透明 tint + 渐变高光近似（不透明毛玻璃）。
3. 玻璃 tint：`colorScheme.surface.copy(alpha = 0.58f)`（浅）/ `0.46f`（深）；再叠一层 8% 的 `primary` 让玻璃随莫奈取色带色调；
4. 内阴影/边缘：1dp 圆角描边，垂直渐变 `white 0.55 → white 0.08`；顶部 1dp 高光，底部内阴影（`InnerShadow.kt`）营造厚度；
5. 内容层：图标 24dp + 11sp 标签；选中项用 `primary.copy(alpha = 0.16f)` 胶囊 + 图标/标签用 `primary`，未选中 `onSurfaceVariant`；
6. 可选透镜（`Lens.kt`）：点击/滑动时高光跟随，轻触反馈。

关键：不要对底栏直接 `Modifier.blur()` —— 那会把图标和文字一起糊掉。模糊作用于背景副本。若首版想简单：半透明 tint + 渐变描边 + 内阴影 + 轻阴影（无真实模糊）先上线，再替换成 `CombinedBackdrop`。

## 4. 莫奈取色（Monet）

- **Android 12+（API 31+）**：直接 `dynamicLightColorScheme(context)` / `dynamicDarkColorScheme(context)`，系统自动从壁纸生成 Material 3 调色板（Material3TIM 的 `MonetContext.kt` / `DynamicColorSchemeCompat.kt` 就是做兼容层）。
- **Android 8–11 降级**：`WallpaperManager.getInstance(context).drawable` → `Bitmap` → `androidx.palette.graphics.Palette` 提取主色/强调色 → 生成简化 ColorScheme（primary=主色、primaryContainer=主色 20% 混白、surface=中性色等）；或允许用户手动选一个 seed color。
- 语义映射：`primary` → Telegram 选中态/发送按钮/未读；`surface`/`surfaceContainer` → 列表/气泡；`primaryContainer` → 自己气泡淡色/选中胶囊；`onSurfaceVariant` → 时间/预览。**Telegram 的绿色自己气泡**在 Monet 模式下可改成 `primaryContainer` 的 tint，或保留绿色但边框/强调用 Monet primary（两种都可做成开关）。
- 深色模式：`isSystemInDarkTheme()` + `dynamicDarkColorScheme`，聊天壁纸与玻璃 alpha 同步切换。
- 动态切换：Activity `onConfigurationChanged` / `onResume` 时重新读取系统 palette（壁纸或主题变了自动跟）。

## 5. 分阶段落地计划

| 阶段 | 内容 | 产出 | 预计 |
|---|---|---|---|
| 0 | fork Material3TIM，加 `UiMode.Telegram`；设计 token、Telegram 字体/图标/形状 | 主题骨架，独立 App 模式可预览 | 1–2 天 |
| 1 | 聊天列表（头像、未读、时间、置顶、在线点）+ 液态玻璃底栏 + Monet 取色 | 主界面可看可用 | 3–5 天 |
| 2 | 聊天详情：进出气泡、日期 chip、输入栏、附件/表情面板、已读/未读、图片/语音 | 可真正聊天 | 5–10 天 |
| 3 | 联系人、我、设置页 Telegram 化；全局搜索、群管理、资料卡等二级页 | 完整 UI | 5–10 天 |
| 4 | 真机回归（TIM 4.1.0.4050）、性能（玻璃模糊耗电）、开机/旋转/深色、打包发布 | 可发布版本 | 3–5 天 |

**不建议**在现有 BT7274 里直接改 `MainActivity` 假装“Telegram 风”：那只改设置面板，不会改 TIM 的消息/聊天页面。真正要做就 fork Material3TIM 新建 Compose 工程，BT7274 的 Hook 能力可以以 `object : Xposed` 子模块的形式并进去。

## 6. 当前构建环境说明

- 本机没有 Compose BOM / AGP 9.5 / Kotlin 2.5 的离线依赖缓存（之前连 AGP 8.7 缓存都是空壳，BT7274 才改用 SDK 工具链手工构建），因此无法在当前离线环境直接编译 Compose 工程；
- 需要能联网的 Android Studio / Gradle 环境（或 WorkBuddy 可联网构建）来 fork 并编译 Material3TIM；
- BT7274 现有的 AGPL-3.0 代码可继续作为 Hook 子集并入新工程。
