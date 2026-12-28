# BT7274 开发文档 — Better TIM

> **历史文档说明（Flagship Evolution）**：本文后半仍保留早期 v1.9 / debug keystore / 旧模块计数等历史步骤，不能作为当前构建与发布依据。当前工程基线、构建/测试命令与未验证事项请以 `docs/engineering/QUALITY_BASELINE.md`、`docs/engineering/FLAGSHIP_EXECUTION_PLAN.md`、`docs/engineering/RELEASE_PIPELINE.md` 与 `docs/FLAGSHIP_RELEASE_ACCEPTANCE.md` 为准（当前源码版本 5.2.0 / versionCode 38）。

> 面向用户的简介见仓库根目录 [README](../README.md)；本文件保留完整的模块清单、Hook 依据、构建流水线与更新记录。

针对 **TIM 4.1.0.4050**（与 QQ 9.5.0.44475 同源 NT 底座）的 LSPosed 模块。
不破签名、不改包结构、不触碰 TIM 原生 UI 与广告策略。

> 原名 TIM Unlock；现改名 **BT7274（Better TIM）**，包名 `com.bt7274`，偏好文件 `bt7274`。
> 旧的 `com.timunlock` 若已安装请先卸载，避免两套模块同时 Hook TIM。

## 模块清单（十九个子模块彼此独立，失败互不影响）

| # | 文件 | 职责 | 默认 | 证据强度 |
|---|---|---|---|---|
| ① | `hooks/IdentityHook.kt` | QUA 伪装（`getQUA3` / `getCoreInQua` / `getQua` / `InitLoginConfig` 回写），可选 AppID（登录栈白名单） | 开 | 本次 dex 反编译 |
| ② | `hooks/FeatureUnlockHook.kt` | 小程序 SDK：`isTimApp()`→false（仅此一项；频道/空间软 Hook 在 4.1.0.4050 全部 `MISS`，v1.3 已移除） | 开 | 本次 dex 反编译 |
| ③ | `hooks/ArkClickHook.kt` | **Ark 卡片点击白名单绕过** | 开 | 归档任务实测 + 本次复核 |
| ④ | `hooks/YearReportHook.kt` | **WebView UA 去 TIM/MIT 标记 → 年度报告/H5 解禁** | 开 | 归档任务实机验证 + 本次复核 |
| ⑤ | `hooks/CardFallbackHook.kt` | Ark 未消费触摸时，从 `ArkMsgModel` 的 `meta`/`sourceUrl` 提取 http(s) 链接交系统浏览器 | 开 | 反编译源码 `com.tencent.qqnt.msg.a.b` + `AIOArkContentComponent$b.onTouch` |
| ⑥ | `hooks/AntiRecallHook.kt` | `MsgRecord.elements` 按**元素类型序列**比较并回填（识别 `Revoke`/`GrayTip` 替换）+ `QQMessageFacade.S1` 灰条改写；安装幂等 | 开 | 本次反编译源码 |
| ⑦ | `hooks/TimEntryHook.kt` | **TIM「我」页二维码旁注入 `BT7274` 入口**，点击打开模块面板（QAuxiliary `TimMineAddPdFunc` 移植） | 开 | QAux 移植 + TIM 4.1.0.4050 dex 复核 |
| ⑧ | `hooks/TimProfileSelectableHook.kt` | 资料卡文字可选中/复制（QAuxiliary `TimProfileSelectable` 移植） | 开 | QAux 移植 + dex 复核 |
| ⑨ | `hooks/AntiUpdateHook.kt` | 屏蔽 TIM 升级弹窗：`ConfigHandler` 的 `void(UpgradeDetailWrapper)` 方法 before `setResult(null)`（QAuxiliary `AntiUpdate` 子集） | 开 | QAux 移植 + dex 复核 |
| ⑩ | `hooks/UnlockLeftSlipHook.kt` | 允许各种消息左滑回复：`ArkHelperImpl.isSupportReply` → true | 开 | QAux 移植 + `classes10.dex` 方法复核 |
| ⑪ | `hooks/QZoneAdHook.kt` | 隐藏 QQ 空间/好友动态广告：`QZoneAdFeedDataExtKt.isShowingRecommendAd` → true | 开 | QAux 移植 + `classes4.dex` 复核 |
| ⑫ | `hooks/AutoSendOriginalPhotoHook.kt` | 聊天自动发送原图：`PhotoPanelVB.Q0`→`s(true)`、`qbasealbum.model.Config.z`→true | 开 | QAux 移植 + `classes8/17.dex` 复核 |
| ⑬ | `hooks/QZoneVipTipHook.kt` | 隐藏空间头像下“开通 VIP”提示（副作用：小眼睛动画消失） | **关** | QAux 移植 + 类名复核 |
| ⑭ | `hooks/ChannelProxyHook.kt` | 拦截 `trpc.o3.*` 环境检测上报（仅 `:MSF`；实验性，上游警告可能风控） | **关** | QAux 移植 + `classes5.dex` 方法复核 |
| ⑮ | `hooks/ShowAccurateGaggedTimeHook.kt` | 被禁言剩余时间精确到秒：`TroopGagUtils.remainingTimeToStringCountDown` | 开 | QAux 移植 + `classes17.dex` 复核 |
| ⑯ | `hooks/GalleryBgHook.kt` | 聊天看图透明背景：`RFWLayerAnimPart.updateBackgroundAlpha` 置 0 | 开 | QAux 移植 + `classes17.dex` 复核 |
| ⑰ | `hooks/ChatInputHintHook.kt` | 输入框提示改为“输入消息…”：`TimAIOInputSimpleUIVBDelegate.B` after | 开 | QAux 移植 + `classes18.dex` 复核 |
| ⑱ | `hooks/HideFrameTabUnreadHook.kt` | 隐藏底栏未读消息数：`TabFrameControllerImpl.updateRedTouch` 置空 + `FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)` 置空 | 开 | QAux 移植 + `classes3.dex` 复核 |
| ⑲ | `hooks/FlashPicHook.kt` | 以图片方式打开闪照：`AIOMsgItem.getMsgRecord` after 清除 `subMsgType` 的 8192 位 | 开 | QAux 移植 + `classes2.dex` 方法复核 |

## 新增 ③④ 的依据（来自归档任务，已在 TIM 4.1.0.4050 上复核）

### ③ Ark 卡片点击白名单

- 归档实现：`installArkClickBypass`（TIMWebViewCompat 2.2）
- TIM 4.1.0.4050 `classes9.dex` 复核存在：
  `Lcom/tencent/mobileqq/aio/msglist/holder/component/ark/d;->a(Ljava/lang/String;Ljava/lang/String;)Z`
  类内日志串：`ArkConfigModel` / `updateTimArkClickWhiteList` / `tim_ark_msg_valid_config` / `white_list`
- 行为：`(appName, bizSrc)` 不在 TIM 服务端白名单 → 直接弹"请使用最新版 QQ"通用 toast，到不了 TIM 已内置的 Ark 渲染器。
- Hook：`XposedBridge.hookAllMethods(ark.d, "a", XC_MethodReplacement → true)`，只放行点击判定。
- 安装进程：主进程（AIOMsgList 所在）。

### ④ 年度报告 / H5 UA 解禁

- 归档实现：`installUaSanitizer`（TIMWebViewCompat 1.0，实机验证：`ti.qq.com/qq-act/year2026/` 从"TIM 版本暂不支持"越过拦截进入报告页）
- TIM 4.1.0.4050 `classes14.dex` 复核存在：
  `Lcom/tencent/mobileqq/webview/swift/startup/step/UAStep$a;->a()Ljava/lang/String;`
  字符串池：`%s `、`V1_AND_SQ_9.0.95_0_RDM_B`、`QQ/`、`9.0.95`、` MIT/`、` MIT/AND_`、`AppId/`、`Pixel/`
- 行为：TIM 的 Swift UA 构造器在 UA 末尾追加 `MIT/4.1.0 MIT/AND_4.1.0`，腾讯 H5 用 `qlib.isTIM()` 之类的 UA 判定识别 TIM 并禁用页面。
- Hook：`UAStep$a.a()` after，`Regex("\\s+(?:MIT|TIM)[/_][^\\s]*")` 去掉标记 token，其余 UA 原样保留。
- 安装进程：**所有进程**（WebView 渲染在 `:tool` 进程，归档日志实证 `UA marker stripped in com.tencent.tim:tool`）。

### 未纳入本次的归档功能（按需再加）

归档的 TIMWebViewCompat 还包含：超级表情缓存/资源热替换、QUA 版本字段探针、QZone 详情 `-11113` 回退 QQ 深链等试验项。
本次只按你的要求合并 Ark 点击白名单与年度报告 UA 两项；其余仍留在归档会话里可随时取回。

## 更新记录

- **v1.9**：UI 重做。
  - 设置面板 `MainActivity` 改写为 Material 3 Expressive 风格（纯平台 View，无 AndroidX/Compose 依赖）：墨绿/青绿强调色 `#1F6E66` + 暖白背景 `#F7FAF9`；顶部渐变 Hero 卡片（应用图标 + BT7274 大标题 + 状态胶囊）；各分组为 24dp 大圆角白色 tonal 卡片 + 1dp 描边 + 轻投影；每行「标题 + 说明 + Expressive 开关（青绿 track）」；危险/实验项（AppID 伪装、隐藏空间 VIP、环境检测拦截）用琥珀色标题提示；底部说明卡。
  - Activity 使用 `Theme.Material.Light.NoActionBar`，状态栏/导航栏设为浅色背景 + 深色图标。
  - TIM「我」页入口从纯文字 TextView 改为青绿渐变胶囊按钮（全圆角、白色粗体 `BT7274`、轻投影）。
  - 设计语言参考 `linx3141/Material3TIM`（Material 3 Expressive / KernelSU Manager 风格）；其为 Compose 整套 UI 替换，本模块未复制其代码，仅借鉴视觉风格，见 `NOTICE.md`。
- **v1.8**：继续补第二组（QAuxiliary 移植）：
  - ⑱ `HideFrameTabUnreadHook`：`TabFrameControllerImpl.updateRedTouch` 置空；`FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)` 置空。原版第二个方法靠 DexKit 生成类 `CFrameControllerInjectImpl` 定位，这里用 TIM 4.1.0.4050 已核实的真实类/签名直接定位。
  - ⑲ `FlashPicHook`：移植 NT / TIM≥4.0.95 分支——`AIOMsgItem.getMsgRecord()` after 把 `MsgRecord.subMsgType` 的 0x2000（闪照位）清掉，让闪照按普通图片展示；未移植其 QQ 旧版 DexKit 分支。
  - 第二组仍未移植：`Emoji2Sticker`、`SendPangu`、`ShowMsgCount`、`MultiActionHook`、`PromptForNoSeqMessage`、`GagInfoDisclosure`（依赖 QAux 生成式 DexKit 目标/专有框架）及 `Simplify*` 四项（多选偏好 UI），原因见 `NOTICE.md`。
- **v1.7**：接入用户设计的 BT7274 图标（1536×1536 原图 `Downloads/Image/抠取无水印1024_1024图标.png`）——生成 mdpi~xxxhdpi 五档 legacy `ic_launcher.png`、五档 108dp 自适应前景 `ic_launcher_foreground.png`、`mipmap-anydpi-v26/ic_launcher.xml` 与背景色 `#F8F8FA`；Manifest 增加 `android:icon` / `android:roundIcon`。
- **v1.6**：把"第一组"5 项与"第二组"中不依赖 QAuxiliary 生成式 DexKit 目标的 3 项移植进来（均在 TIM 4.1.0.4050 dex 中核实存在）：
  - 第一组全部：⑩ `UnlockLeftSlipHook`（左滑回复，`ArkHelperImpl.isSupportReply`）、⑪ `QZoneAdHook`（空间广告，`QZoneAdFeedDataExtKt.isShowingRecommendAd`）、⑫ `AutoSendOriginalPhotoHook`（自动原图，`PhotoPanelVB.Q0/s` + `Config.z`）、⑬ `QZoneVipTipHook`（空间 VIP 提示，默认关）、⑭ `ChannelProxyHook`（`trpc.o3.*` 环境检测拦截，仅 `:MSF`，默认关）。
  - 第二组可纯 Xposed 移植的：⑮ `ShowAccurateGaggedTimeHook`、⑯ `GalleryBgHook`、⑰ `ChatInputHintHook`。
  - 第二组其余项（`Emoji2Sticker`、`SendPangu`、`HideFrameTabUnreadMsgCount`、`ShowMsgCount`、`FlashPicHook`、`MultiActionHook`、`PromptForNoSeqMessage`、`GagInfoDisclosure`、`TimBarAddEssenceHook`、`Simplify*`）依赖 QAuxiliary 构建期生成的 DexKit 目标类或其专有框架，本期未移植，原因见 `NOTICE.md`。
- **v1.5**：继续移植 QAuxiliary 中明确面向 TIM 的 Hook，并把设置入口搬进 TIM：
  - ⑦ `TimEntryHook`：hook TIM「我」页 `com.tencent.mobileqq.activity.tim.mine.e` 构造，在二维码图标旁注入 `BT7274` 文字入口，点击启动 `com.bt7274.ui.MainActivity`（源自 `TimMineAddPdFunc`；改用反射调用 ConstraintSet，去掉 AndroidX 编译依赖）。
  - ⑧ `TimProfileSelectableHook`：hook `com.tencent.mobileqq.profilecard.ProfileCellView` 全部构造器，`mTvProfileContent.setTextIsSelectable(true)`（源自 `TimProfileSelectable`）。
  - ⑨ `AntiUpdateHook`：仅取 `AntiUpdate` 的 `ConfigHandler.void(UpgradeDetailWrapper)` 弹窗拦截部分，不 hook `UpgradeController` 全体方法。
  - 评估后未移植：仅适用于 TIM 3.x 的 `TimReplyMsgMenu` / `FxxkPasteHereForTIM` / `RemoveTIMOpenContactTip` / `FxxkGroupChangeNotificationTipsForTIM`；依赖 QAux 专有框架的 `TimBarAddEssenceHook`、`MiniAppToStruckMsg`；以及需要其 native 库的完整 NT 防撤回。
- **v1.4**：引入 QAuxiliary 的成熟实现（AGPL-3.0 + QAuxiliary 通用许可协议，见 `NOTICE.md`）：
  - 防撤回新增 `blockLegacyRevoke`：照搬 QAuxiliary `RevokeMsgHook.initOnce()` 的 legacy hook 做法——在 `QQMessageFacade` 的 `void(ArrayList, boolean)` 处理器（TIM 4.1 为 `S1`）前 `setResult(null)` 跳过原撤回并清空列表，经典层撤回从此不生效（v1.3 的 `getElements` 类型序列恢复仍保留，用于 NT 读取面）。
  - Ark 点击白名单钩点与 QAuxiliary `TIMCardShareClickable` 完全一致（`ark.d.a → true`）。
  - `CardFallbackHook` 的卡片 JSON 字段名参考 QAuxiliary `MiniAppToStruckMsg`（`meta.detail_1.qqdocurl/url`、`meta.miniapp.jumpUrl`）。
  - 许可证由 MIT 改为 **AGPL-3.0-only**，并附 `LICENSE-QAUXILIARY.md` 与 `NOTICE.md`。
- **v1.3**：
  - 防撤回重写：`getElements` 恢复条件从“条数变化”改为“类型序列变化 / 出现 Revoke·GrayTip 元素”（修复文字消息撤回 1→1 条数不变时不恢复的问题）；`install()` 幂等，不再重复挂钩；灰条 `Resources.getString` 改写收窄到短且含“撤回+消息/一条”的串。
  - `CardFallbackHook` 从“发现模式”改为真实实现：hook `AIOArkContentComponent$b.onTouch`，当 Ark 未消费触摸（返回 false）时读取 `ArkMsgModel`（`m()`=meta、`k()`=sourceUrl、`r()`=整体 JSON），按 `jumpUrl/qqdocurl/url/...` 优先提取 http(s) 链接并用系统浏览器打开。
  - 清理无效开关：移除 `unlockChannel` / `unlockQzone` 两个恒 MISS 的软 Hook 及面板开关；移除对抽象方法 `MiniAppProxy.getAppName` 的无效 Hook。频道/空间仍属未实现能力。
- **v1.2**：修复 v1.1 入口 `initZygote` 调用了真实 Xposed API 不存在的 `StartupParam.getModulePath()`（真实 API 只有公开字段 `modulePath`），导致模块入口抛 `NoSuchMethodError`、所有 Hook 都没装上的问题。现在只实现 `IXposedHookLoadPackage`，不依赖 `StartupParam`；Ark 白名单绕过改为所有进程都尝试挂载（与归档模块一致）。另将 `returnConstant(int)` 改为装箱的 `Object` 重载。
- **v1.1**：合并归档任务的 Ark 卡片点击白名单绕过与年度报告 WebView UA 清理；模块改名 BT7274。

## 仓库结构

```
BT7274/
├── app/
│   ├── build.gradle.kts            # AGP 8.7.3 / Kotlin 2.0.21 / compileSdk 35 / minSdk 26
│   └── src/main/
│       ├── AndroidManifest.xml     # xposedmodule / xposeddescription / xposedscope
│       ├── assets/xposed_init      # com.bt7274.HookEntry（无 BOM）
│       ├── res/values/arrays.xml   # xposed_scope = com.tencent.tim
│       └── java/com/bt7274/
│           ├── HookEntry.kt        # 入口 + 进程过滤
│           ├── Config.kt           # 各模块开关（XSharedPreferences）
│           ├── L.kt                # 统一日志 + safe{} + 登录栈识别
│           ├── hooks/              # 六个独立子模块
│           └── ui/MainActivity.kt  # 极简开关面板（纯代码布局）
├── stub-src/                       # Xposed/LSPosed API 的编译期桩源码
├── docs/analysis.md                # TIM × QQ 逆向对比报告（证据、调用链）
├── gradle/wrapper/ + gradlew*      # Gradle 8.11.1 wrapper
├── LICENSE                         # AGPL-3.0-only
├── LICENSE-QAUXILIARY.md           # QAuxiliary 通用许可协议 v2（移植部分适用）
├── NOTICE.md                       # 第三方来源、提交号与修改说明
├── README.md
└── .gitignore                      # 忽略构建产物、APK、jar、分析目录
```

源码树内**不包含**任何 TIM/QQ 的 APK、反编译产物或运行日志；这些只存在于本地分析目录（已被 `.gitignore` 排除）。

## 构建

### 0. 生成编译期 Xposed API 桩（必须，首次执行一次）

`app/libs/*.jar` 不入库，需要从 `stub-src/` 现场生成：

```powershell
cd BT7274
javac --release 8 -encoding UTF-8 -d stub-out (Get-ChildItem -Recurse stub-src -Filter *.java | % FullName)
jar cf app/libs/xposed-api-stub.jar -C stub-out .
```

> 它只是 Xposed/LSPosed API 的签名桩（`compileOnly`），不打进 APK；运行时由 LSPosed 框架提供真实实现。

### 路线 A：标准 Gradle（推荐，仓库已带 wrapper）

```bash
cd BT7274
./gradlew :app:assembleDebug        # 产物 app/build/outputs/apk/debug/app-debug.apk
```

要求：JDK 17、Android SDK（platform 35 / build-tools 35）。首次构建需要联网下载 Gradle 8.11.1、AGP 8.7.3、Kotlin 2.0.21。
`local.properties` 里的 `sdk.dir` 是机器相关的，已被忽略，请按本机 SDK 路径自行创建（或设 `ANDROID_HOME`）。

### 路线 B：离线 SDK 工具链（无 AGP 缓存时用；本机即以此构建出 v1.9）

```powershell
$glib='C:\tools\gradle-8.11.1\lib'; $java='C:\tools\jdk\jdk-17.0.21.1+2\bin\java.exe'
$cp="$glib\kotlin-compiler-embeddable-2.0.20.jar;$glib\kotlin-stdlib-2.0.20.jar;$glib\kotlin-reflect-2.0.20.jar;$glib\kotlin-script-runtime-2.0.20.jar;$glib\kotlinx-coroutines-core-jvm-1.6.4.jar;$glib\kotlinx-metadata-jvm-0.5.0.jar;$glib\trove4j-1.0.20200330.jar;$glib\annotations-24.0.1.jar"
& $java -cp $cp org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 `
  -classpath "C:\tools\android-sdk\platforms\android-35\android.jar;BT7274\app\libs\xposed-api-stub.jar;$glib\kotlin-stdlib-2.0.20.jar" `
  -d BT7274\build_manual\classes (Get-ChildItem -Recurse BT7274\app\src\main\java -Filter *.kt | % FullName)
```

手工流水线（本机实际执行的命令）：

```powershell
$bt='C:\tools\android-sdk\build-tools\35.0.0'; $android='C:\tools\android-sdk\platforms\android-35\android.jar'; $bm='BT7274\build_out'
& "$bt\aapt2.exe" compile --dir BT7274\app\src\main\res -o "$bm\res.zip"
& "$bt\aapt2.exe" link -o "$bm\base.apk" -I $android --manifest BT7274\app\src\main\AndroidManifest.xml -R "$bm\res.zip" -A BT7274\app\src\main\assets --auto-add-overlay --min-sdk-version 26 --target-sdk-version 34 --version-code 10 --version-name 1.9
jar cf "$bm\classes.jar" -C BT7274\build_manual\classes .
& "$bt\d8.bat" --lib $android --min-api 26 --output "$bm\dex" "$bm\classes.jar" 'C:\tools\gradle-8.11.1\lib\kotlin-stdlib-2.0.20.jar'
# python 把 dex\classes.dex 写入 base.apk 副本 -> unsigned.apk
& "$bt\zipalign.exe" -f -p 4 "$bm\unsigned.apk" "$bm\aligned.apk"
& "$bt\apksigner.bat" sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-pass pass:android --key-pass pass:android --v2-signing-enabled true --v3-signing-enabled true --out 'BT7274\BT7274-v1.9.apk' "$bm\aligned.apk"
& "$bt\apksigner.bat" verify --verbose 'BT7274\BT7274-v1.9.apk'
```

> 手工路线下 `AndroidManifest.xml` 保留 `package="com.bt7274"`（aapt2 link 要求）；Gradle 路线由 `namespace` 接管，两者同值不冲突。
> `assets/xposed_init` 必须是**无 BOM** 的纯文本 `com.bt7274.HookEntry`。

> 路线 B 的命令里写死了本机路径（`C:\tools\...`、`BT7274\...`），换机器请自行替换。

### 发布物

- GitHub **Releases** 附件：`BT7274-v1.9.apk`（`com.bt7274`，versionCode 10 / versionName 1.9，v2+v3 签名，debug keystore）。
  APK 不进源码树（`.gitignore` 已排除 `*.apk`）。
- 正式发布时建议改用你自己的发布签名（`apksigner sign --ks release.jks ...`），并妥善保管 keystore；升级包必须同签名才能覆盖安装。

## 安装与启用

1. 若装过旧 `com.timunlock`：`adb uninstall com.timunlock`
2. `adb install -r BT7274-v1.9.apk`（从 Releases 下载的同名文件）
3. LSPosed 管理器 → 模块 → 启用「BT7274」→ 作用域只勾 **com.tencent.tim** → 强制停止 TIM 后重启
4. 打开 BT7274 面板确认开关（全部默认开），之后每次改开关都要强停 TIM 再启动

## 日志抓取

```bash
adb logcat -s LSPosed-Bridge | grep BT7274
```

关注：

- `BT7274 v1.9 load proc=… ark=true ua=true` —— 入口加载
- `ark: click whitelist bypass OK (1 hook) in com.tencent.tim` —— Ark 点击绕过生效
- `ark: bypass MISS` —— 类/方法不在该版本（理论上不会；已复核存在）
- `ua: TIM/MIT marker stripped in <proc>`（调试日志会打印 before/after UA）—— UA 清理生效
- `card: 外链兜底已挂载（onTouch 未被 Ark 消费时打开 meta 中的 http(s) 链接）` —— 卡片外链兜底挂载
- `recall: MsgRecord.getElements 类型序列恢复钩子已挂` / `recall: QQMessageFacade.S1 已挂` —— 防撤回挂载（每个进程只出现一次）
- `recall: restore msgId=… types=[…TextElement…] -> […RevokeElement…]` —— 防撤回实际恢复
- `MISS` 行：该版本不存在对应类/方法，仅记录，不影响其它模块

## 验证建议

- 年度报告：TIM 内打开 `https://ti.qq.com/qq-act/year2026/`，日志出现 `ua: TIM/MIT marker stripped in com.tencent.tim:tool` 后页面应不再弹"TIM 版本暂不支持"。
- Ark 卡片：点一张此前提示"请使用最新版 QQ"的卡片，日志出现 `ark: allow app=… bizSrc=…` 即进入渲染；若 Ark 未消费触摸，会看到 `card: Ark 未处理触摸，转系统浏览器 http…`。
- 防撤回：用另一个账号发一条文字消息，再撤回；日志应出现 `recall: restore msgId=… types=[…TextElement…] -> […RevokeElement…]`，消息内容应保留。
- 回退：任一功能异常，在面板关掉对应开关（`arkClickBypass` / `fixWebViewUa`）→ 强停 TIM → 重启即可，不影响其余模块。

## 安全边界

1. **AppID 默认不改**。QUA 是版本串不是鉴权材料；AppID 参与 wtlogin/A2/D2 票据派生，单列开关并默认关闭。
2. **局部伪装**：若开启 AppID，`L.inAuthStack()` 检查栈内是否命中 `oicq.wlogin_sdk` / `…msf.core.auth` / `LoginServiceImpl` 等 9 个前缀，命中则返回 TIM 原生 AppID。
3. **不做全局 `returnConstant(true)`**：Ark 只放行 `(String,String)Z` 白名单判定；UA 只去标记 token。
4. 所有 Hook 包在 `L.safe{}` 里，类/方法缺失只写日志，不抛异常、不影响宿主启动。

## 分级验证顺序（掉线就回退上一级）

```
spoofQua 开 → 观察是否正常收发
  ↓
arkClickBypass / fixWebViewUa 开 → 验证卡片点击、年度报告
  ↓
unlockMiniApp 开 → 打开小程序验证组件是否完整
  ↓
spoofAppId（最后一步，且保持 spoofOnlyOutsideAuth = true）
```

> 说明：频道 / QQ 空间新动态仍未实现（原软 Hook 全部 MISS，已从面板移除）；超级表情增量资源、小程序完整运行时仍属未支持范围。

## 开源协议与声明

- 代码以 **AGPL-3.0-only** 发布（见 [LICENSE](../LICENSE)）；其中防撤回经典层阻断等部分移植自 **QAuxiliary**（GPL/AGPL + 通用许可协议 v2，非商业），来源、提交号与修改说明见 [NOTICE.md](../NOTICE.md)，其协议副本见 [LICENSE-QAUXILIARY.md](../LICENSE-QAUXILIARY.md)。
- 本项目仅用于学习、研究与个人设备上的互操作实验；不包含、不分发任何腾讯专有代码、APK 或反编译产物。
- 修改客户端行为可能违反 TIM/QQ 的用户协议，并可能因版本更新而失效或带来账号风险；是否安装、使用及后果由使用者自行承担。
- 「TIM」「QQ」为其权利人的商标；本项目与腾讯无任何关联。
