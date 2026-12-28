<div align="center">
  <h1 align="center">
    <a href="../../releases"><img src="docs/assets/icon.png" width="150" alt="BT7274"></a>
    <br/>
    <a href="../../releases">BT7274</a>
  </h1>
  <p><b>Better TIM</b> · 让官方 TIM 更好用</p>
  <p>面向 <b>TIM 4.1.0.4050</b> 的 LSPosed 模块 —— 不破签名、不改包体，把同源底座里被隐藏的能力还给你。</p>
</div>

<br/>

<div align="center">
  <img alt="Android" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square">
  <img alt="LSPosed" src="https://img.shields.io/badge/LSPosed-API%2093-1F6E66?style=flat-square">
  <img alt="TIM" src="https://img.shields.io/badge/TIM-4.1.0.4050-2A8C82?style=flat-square">
  <img alt="Version" src="https://img.shields.io/badge/version-v5.3.0-17635B?style=flat-square">
  <img alt="License" src="https://img.shields.io/badge/License-AGPL--3.0-orange?style=flat-square">
</div>

<br/>

<div align="center">
🌟 如果 BT7274 让你的 TIM 变得更好用，点一下右上角的 Star 支持一下～
</div>

<br/>

BT7274 · Better TIM，是一个基于 **LSPosed / Xposed** 的模块。TIM 与新版手机 QQ 共享同一套 NT 底座，却因为独立的 AppID、QUA 版本串和本地灰度开关被人为阉割。BT7274 保持 TIM 原生清爽的办公 UI，只在进程内做**点状放行**：不改安装包、不破签名、不动登录票据，也不开启开屏广告、短视频、小世界或花哨装扮。

> **当前版本 5.3.0（Flagship Evolution 正式版）**：在 5.2.0 UI 2.0 基础上完成 Flagship Evolution：Android 17 配置 Provider 同步修复、TDesign Icons（未选中描边/选中填充）、Hook Runtime、TIM 兼容引擎、安全 Updater、精确未读真机通过、NoSeq 用户自行验证、强制系统 Emoji 默认关闭原型及 99 项 JVM 测试基线；Hook/Config key/RuleEngine/备份/遥测协议保持兼容。详见 `docs/FLAGSHIP_RELEASE_ACCEPTANCE.md` 与 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`。
>
> **Flagship Evolution 工程阶段**：已加入 Hook Runtime 生命周期/ACTIVE 证据链、配置依赖归一化、TIM 兼容引擎、安全 Updater（SHA-256 + 固定发布证书）、首页/诊断兼容状态、NoSeq / 精确未读 / 强制系统 Emoji（D-07）默认关闭原型及阶段文档。2026-12-29 Android 17 真机修复了 LSPosed 新管理器偏好重定向导致的 Provider 配置同步问题（`a49284a`）；精确未读在已核实 `QUIBadge/widget.b.a` 路径上报 ACTIVE，NoSeq 真实 `sendStatus==3` 场景由用户自行验证（代理不再复测）。应用内图标已改用 TDesign Icons：未选中 outline/描边，选中 filled/填充。当前仍为候选状态，未正式发布；状态与未验证项见 `docs/FLAGSHIP_RELEASE_ACCEPTANCE.md`、`docs/testing/DEVICE_VERIFICATION_2026-12-29.md` 与 `docs/engineering/QUALITY_BASELINE.md`。

## ✨ 功能

* 🃏 **卡片与网页**
  * **Ark 卡片点击白名单绕过**：TIM 的 `ArkConfigModel` 只在 `(appName, bizSrc)` 命中服务端白名单时才放行点击；绕过该判定，让 TIM 已内置的 Ark 渲染器接手，不再弹“请使用最新版 QQ”。
  * **卡片外链兜底**：当 Ark 没有消费触摸时，从 `ArkMsgModel` 的 `meta / sourceUrl` 中提取 `jumpUrl / qqdocurl / url …` 的 http(s) 链接，交给系统浏览器打开。
  * **年度报告 / H5 UA 解禁**：去掉 WebView UA 中的 `MIT/4.1.0 MIT/AND_4.1.0` 标记，`ti.qq.com/qq-act/year2026/` 等被 TIM 标记拦住的页面正常加载。

* 🛡️ **消息防撤回**
* **推送层直接拦截（v3.0）**：在 `IQQNTWrapperSession$CppProxy.onMsfPush(cmd, pb, extra)` before 解析 `MsgPush` protobuf，识别 C2C 撤回（`type=528, sub_type=138`）与群撤回（`type=732, sub_type=17`），命中就丢弃这条推送，让 native 内核根本收不到撤回指令，原消息保留。
* **兜底恢复**：按 `MsgRecord.elements` 的元素类型序列比较并回填（文字撤回是 1 个 `TextElement` → 1 个 `RevokeElement`，条数不变，所以不能只看条数）。
  * **经典层直接阻断**：移植 QAuxiliary `RevokeMsgHook` 的做法，在 `QQMessageFacade` 的撤回处理器前 `setResult(null)` 并清空列表。
  * **克制的灰条提示**：文案显示为“对方尝试撤回此消息”。

* 🧩 **小程序增强**
* **分享卡变文本链接**：收到的小程序分享卡（`com.tencent.miniapp*`）若不是游戏小程序且带 http(s) 链接，会替换成“标题 + 链接”的普通文本消息，不再是 Ark 小程序卡片（含只有裸首页 `https://www.bilibili.com` 的泛 B 站卡片）。在 `MsgListUtil.f(MsgRecord,boolean)`（`createMsgItemByType`）构造 `AIOMsgItem` **之前**完成替换，文本 `MsgElement` 设 `elementType=1`，避免 TIM 二次刷新时落入 `AIOUnsuportContentComponent` 的“该消息类型暂不支持查看”。
  * **点击直接走系统浏览器**：拦截小程序卡片点击，从 `meta.detail_1.qqdocurl / url` 或 `meta.miniapp.jumpUrl` 取 http(s) 链接交给系统浏览器；游戏小程序与只有 `mqqapi://` 的卡片保持原样。
  * **发送侧分享转链接**：分享跳转时把 `mqqapi://share/to_fri` 的 Base64 标题 / 描述 / 链接改写成普通文本分享。

* 🎭 **身份与兼容**
  * **QUA 版本串伪装**：对外上报 `V1_AND_SQ_9.5.0_17430_YYB_D`；QUA 是版本串，不参与登录票据。
  * **局部 AppID 伪装（可选，默认关）**：仅在非登录调用栈把 AppID 伪装成 QQ；wtlogin / A2 / D2 仍用 TIM 原生身份。
  * **小程序 SDK 解锁**：`QUAUtil.isTimApp()` 返回 `false`，不再走 TIM 的残缺分支。

* 🧩 **TIM 内部增强**
  * **「我」页胶囊入口**：在 TIM「我」页二维码图标旁注入青绿渐变的 `BT7274` 胶囊按钮，点击直接打开设置面板。
  * **资料卡文字可选中**：`ProfileCellView` 的 `mTvProfileContent` 可长按选中复制 QQ 号 / 昵称。
  * **屏蔽升级弹窗**：跳过 `ConfigHandler` 的 `void(UpgradeDetailWrapper)` 处理，避免 TIM 自动升级后 Hook 失效。
  * **输入框提示**：输入框 hint 显示为“输入消息…”。
  * **聊天看图透明背景**：大图预览背景 alpha 置 0。

* 🧰 **实用增强**
  * **左滑回复**：允许各种消息左滑引用回复（`ArkHelperImpl.isSupportReply` → true）。
  * **自动发送原图**：聊天选图时自动勾选“原图”。
  * **以图片方式打开闪照**：清除 `MsgRecord.subMsgType` 的 8192 闪照位，不再销毁式查看。
  * **被禁言剩余时间精确到秒**。
  * **隐藏底栏未读消息数**。
  * **隐藏 QQ 空间 / 好友动态广告**。
  * **放开数量限制**：移除选图 20 张限制、去除转发 9 名联系人限制。
  * **更多清洁项**：移除消息列表顶栏横幅广告、隐藏空间动态顶部横幅、禁用左滑回复震动、自动去掉 apk 文件名后的 `.1`、精简陌生人资料卡关系标识、禁用崩溃日志上报。
  * **群组增强**：群成员资料卡入群时间精确到日（`yyyy年MM月dd日加入该群`）；@ 列表按群主 → 管理员 → 机器人 → 普通成员排序。
  * **群头衔 / 成员等级标识解锁**：强制放行 `isAllowDisplayInAIO`、`isNewRealLevelGrayTroop`、`extDBInfo` 群等级开关；对普通成员仍为空的 `MemberLevelInfo` 补上 `rankTitle`（专属头衔 → `LV{newRealLevel}` → “群成员”，不再误用内部 `level=10315`）并强制 `AIOTroopMemberLevelBlock` 绑定；`c.i()` 缓存更新后补发 `sendMemberLevelUpdateEvent`，解决先绑定行漏刷新导致的“头衔时有时无”。

* 🧼 **守住清爽底线**
  * 只做点状开关，不做全局 `returnConstant(true)`，**不开启**开屏广告、短视频 / 小世界入口、花哨气泡装扮。
  * 可选（默认关闭）：隐藏空间头像下 VIP 提示（副作用：小眼睛动画消失）、拦截 `trpc.o3.*` 环境检测上报（上游警告新版可能风控）。

* 🔄 **GitHub 自动更新**
  * **检测更新**：设置面板新增「更新 · GitHub Releases」卡片，显示当前版本与更新源；点击“检测更新”请求 `api.github.com/repos/kyokosama-art/BT7274/releases`，对比版本号，有新版时显示更新说明。
  * **自动更新（默认开启）**：打开设置面板时自动检测；只接受 HTTPS + GitHub 白名单域名的 Release 附件；必须提供有效 SHA-256（asset digest 或 `SHA256SUMS`/`checksums` 附件），下载后再校验包名、versionName/versionCode 与固定发布证书指纹，全部通过才拉起系统安装器确认安装（首次需允许“安装未知应用”）。缺摘要或不匹配会拒绝更新。
  * 只用 HTTPS 访问 GitHub，不发送本地数据；更新逻辑为纯平台 `HttpURLConnection + org.json`，不引入第三方库。

* 🔗 **链接跳转 APP（v3.4）**
  * 设置面板新增「⑫ 链接跳转 APP」输入区：填写**第三方哔哩哔哩包名**（匹配 `bilibili.com / b23.tv / bili2233.cn` 等域名）与**小红书国际版包名**（匹配 `xiaohongshu.com / xhslink.com / xhs.cn` 等域名），还支持额外 `domain=package` 规则。
  * TIM 中点击任意 http(s) 链接（文本消息链接、转链接后的小程序分享、卡片兜底）时，按域名匹配到已安装的配置 APP：APP 声明了该域名的 intent-filter 就直接深链进对应页面，否则回退打开该 APP 主界面；未配置/未安装则仍走系统浏览器。v3.4.1 起同时拦截 TIM 文本链接实际走的 `QQBrowserActivity / QQBrowserDelegationActivity` 显式 Intent（从 data/extras 中提取 URL），不再只拦 `ACTION_VIEW`。
  * TIM 进程通过只读 `ContentProvider`（`content://com.bt7274.config`）跨进程读取模块 App 保存的包名配置，避开 Android 17 / LSPosed 下偏好文件 0660 不可读的问题；修改后需强停 TIM 重启才生效。实现需要 `QUERY_ALL_PACKAGES` 权限才能查询并拉起用户填写的任意包名。

* 🎨 **全新设置面板（v4.0，UI/UX 设计语言参考 SukiSU-Nova）**
  * **Monet 动态取色**：Android 12+ 从系统壁纸主色（`system_accent1/2/3_500`）派生主色、容器色与中性背景；旧系统回退到 SukiSU-Nova 的 fallback seed `#FF9CA8` 粉色系；浅色/深色双主题自动切换。
  * **Expressive Hero 状态卡**：28dp 大圆角 primary 渐变卡片 + 同心装饰环 + 状态胶囊 + “Better TIM” 黑体大标题 + 等宽版本信息。
  * **Tonal 更新卡片**：`primaryContainer` 底色的 GitHub 更新卡片，内含描边胶囊按钮、状态文案和自动更新开关。
  * **Segmented 分组列表**：大圆角卡片内按功能分组（身份与伪装 / 卡片与链接 / 消息与防撤回 / 界面与清爽 / 群组与头衔 / 实验与调试），每行带圆角字形 Icon Tile、标题+说明、inset 分割线与 Expressive 风格开关。
  * **悬浮玻璃 Dock**：底部悬浮胶囊（半透明渐变 surface + 高光描边 + 大阴影），三个快捷操作：更新 / 回到顶部 / 关于。
  * 设计语言参考 [SukiSU-Nova](https://github.com/SukiSU-Nova/SukiSU-Nova)（Material 3 Expressive / Miuix、动态取色、Hero/Tonal 卡片、悬浮 Dock）；仅参考设计语言，UI 仍由纯平台 View 实现，未引入 Compose/AndroidX，也未复制其代码或资源，详见 NOTICE.md。

* 🎛️ **页面风格自选 + 更新日志（v4.1）**
  * **双界面风格**：设置面板顶部新增「页面风格」选择卡片，可在 **Miuix** 与 **Material** 两套完整界面之间切换，点选后立即重载生效（默认 Miuix）：
    - **Miuix**：SukiSU-Nova Miuix 壳设计语言——更干净的中性留白背景、软色调 `secondaryContainerVariant` Hero 卡 + 右下大号圆环对勾装饰 + 状态胶囊、36sp 黑体标题/等宽副标题、无描边 AppCard 分组列表（无彩色图标块）、圆形图标更新卡、Miuix 悬浮 Dock。
    - **Material**：SukiSU-Nova Material 3 Expressive 壳——Monet 主色渐变 Hero 状态卡 + 同心装饰环、`primaryContainer` Tonal 更新卡、带圆角字形 Icon Tile 的 Segmented 分组列表、悬浮玻璃 Dock。
    - 两套风格都跟随系统浅色/深色并支持 Monet 动态取色（旧系统回退 `#FF9CA8`）。
  * **更新后首次启动显示更新日志**：打开新版本面板时自动弹窗展示当前版本更新说明（v4.1 起），点“开始使用”后记录 `lastRunVersionCode`，同一版本不再重复弹出；首次安装同样会展示。

* 🔧 **界面质感修复（v4.1.1）**
  * 历史版本改用 Material 图标矢量（[Google Material Icons](https://github.com/google/material-design-icons)，Apache-2.0）；当前版本已由下方 TDesign Icons 升级替代。
  * 设置行去掉每行重复的图标方块，改为小色点 + 标题/说明；Material Hero 去掉渐变改为纯 primary + 装饰环；Miuix Hero 改用 accent2 派生的 `secondaryContainer` 软色 + 官方 `check_circle` 大图标。
  * 浅色主色改用 `system_accent1_600` 提升对比度；修复点击 Material 风格时 `apply()` 异步写偏好导致 `recreate()` 仍读到旧 `miuix` 的切换 Bug（改为同步 `commit()`）。

* 🎨 **图标体系升级（Flagship Evolution）**
  * 应用内 32 个图标（27 个基础 + 5 个底部导航选中态）全部改为 [TDesign Icons](https://tdesign.tencent.com/icons)（`tdesign-icons-svg@0.4.8`，MIT）的 24px SVG 转换矢量；MIT 许可、完整映射见 `NOTICE.md`。
  * 底部导航 5 项使用成对状态：未选中为 outline/描边版本，选中为同语义 filled/填充版本，保留主题 tint 与无障碍标签；Miuix / Material 两套风格共用同一套图标资源。

<details>
<summary><b>📦 查看 Hook 模块（当前注册 37 个，完整列表以功能中心/FeatureRegistry 为准）</b></summary>

| # | 模块 | 作用 | 默认 |
|---|---|---|---|
| ① | `IdentityHook` | QUA / 可选 AppID 局部伪装 | 开 |
| ② | `FeatureUnlockHook` | 小程序 SDK `isTimApp → false` | 开 |
| ③ | `ArkClickHook` | Ark 卡片点击白名单绕过 | 开 |
| ④ | `YearReportHook` | WebView UA 去 TIM/MIT 标记 | 开 |
| ⑤ | `CardFallbackHook` | Ark 未处理触摸时打开卡片外链 | 开 |
| ⑥ | `AntiRecallHook` | 消息防撤回（元素回填 + 经典层阻断） | 开 |
| ⑦ | `TimEntryHook` | TIM「我」页胶囊入口 | 开 |
| ⑧ | `TimProfileSelectableHook` | 资料卡文字可选中 | 开 |
| ⑨ | `AntiUpdateHook` | 屏蔽升级弹窗 | 开 |
| ⑩ | `UnlockLeftSlipHook` | 允许各种消息左滑回复 | 开 |
| ⑪ | `QZoneAdHook` | 隐藏空间推荐广告 | 开 |
| ⑫ | `AutoSendOriginalPhotoHook` | 聊天自动发送原图 | 开 |
| ⑬ | `QZoneVipTipHook` | 隐藏空间 VIP 提示 | 关 |
| ⑭ | `ChannelProxyHook` | 拦截 `trpc.o3.*` 环境检测 | 关 |
| ⑮ | `ShowAccurateGaggedTimeHook` | 禁言剩余时间精确到秒 | 开 |
| ⑯ | `GalleryBgHook` | 聊天看图透明背景 | 开 |
| ⑰ | `ChatInputHintHook` | 输入框提示文字 | 开 |
| ⑱ | `HideFrameTabUnreadHook` | 隐藏底栏未读消息数 | 开 |
| ⑲ | `FlashPicHook` | 以图片方式打开闪照 | 开 |
| ⑳ | `MiniAppHook` | 小程序卡片转文本链接 / 点击用系统浏览器打开（游戏小程序除外） | 开 |
| ㉑ | `NoAppletHook` | 发送侧小程序分享转文本链接（`JumpActivity`） | 开 |
| ㉒ | `RemoveSelectedMediaHook` | 移除选图 20 张限制 | 开 |
| ㉓ | `RemoveShareLimitHook` | 去除转发 9 名联系人限制 | 开 |
| ㉔ | `RemoveDotOneHook` | 自动移除 apk 文件后的 `.1` | 开 |
| ㉕ | `DisableCrashReportHook` | 禁用崩溃日志上报 | 开 |
| ㉖ | `RemoveQbossAdHook` | 移除消息列表顶栏横幅广告 | 开 |
| ㉗ | `DisableLeftSwipeVibrateHook` | 禁用左滑回复震动 | 开 |
| ㉘ | `HideQZoneBannerHook` | 隐藏空间动态顶部横幅 | 开 |
| ㉙ | `OffRelationshipHook` | 精简陌生人资料卡关系标识 | 开 |
| ㉚ | `FullTroopJoinTimeHook` | 显示完整群成员入群时间（精确到日） | 开 |
| ㉛ | `SortAtListHook` | @ 列表群主 / 管理员优先排序 | 开 |
| ㉜ | `TroopTitleUnlockHook` | 强制显示群成员等级 / 群头衔标识（灰度/过滤器/`extDBInfo` 全放行 + 空 `MemberLevelInfo` 补头衔 + 强制 Block 绑定） | 开 |
| ㉝ | `LinkJumpHook` | 链接按域名规则交给已配置第三方 APP / 系统浏览器 | 开 |
| ㉞ | `DisableBigEmojiHook` | 关闭普通发送中的大号 Emoji（Prototype 1，用户已真机验收） | 关 |
| ㉟ | `NoSeqHintHook` | 对 `sendStatus==3` 消息显示“这条消息可能未成功发送”本地提示（真实场景由用户自行验证） | 关 |
| ㊱ | `ExactUnreadCountHook` | 对已核实 `QUIBadge/widget.b.a` 路径显示完整未读整数（代理 Android 17 真机通过） | 关 |
| ㊲ | `SystemEmojiHook` | 强制系统 Emoji：文本渲染阶段让 QQ 表情编码走系统字形 fallback（D-07，默认关闭；真机视觉矩阵待补） | 关 |

</details>

<div align="center">
  <img src="docs/assets/screenshot-home-current.png" width="250" alt="BT7274 首页"/>
  <img src="docs/assets/screenshot-functions-current.png" width="250" alt="BT7274 功能中心"/>
  <img src="docs/assets/screenshot-settings-current.png" width="250" alt="BT7274 设置"/>
  <p>Android 17 真机截图（2026-12-29，TDesign Icons；底部导航未选中描边、选中填充）</p>
</div>

## 📥 下载

> [!NOTE]
> 下载地址：[⚡ BT7274 v5.3.0 正式版](https://github.com/kyokosama-art/BT7274/releases/tag/v5.3.0) · [全部 GitHub Releases](https://github.com/kyokosama-art/BT7274/releases)
>
> 第一次使用？请看下面的[使用方法](#-使用方法)；遇到问题先看 [FAQ](#-faq)。

当前源码版本 **v5.3.0**（`versionCode 39`）；APK 请从 Releases 页面获取与版本/校验和匹配的签名包。需要已 root 并安装 **LSPosed** 的 Android 8.0+ 设备。v2.9 起使用 `kyokosama` 专属签名（CN=kyokosama）；如手机里装的是此前的 debug 签名版本，首次需先卸载旧版再安装，之后可覆盖升级并自动更新。

## 🚀 使用方法

环境要求：

* Android 8.0+，已 root 并启用 LSPosed（API 93+）
* 官方 **TIM 4.1.0.4050**（其他版本类名可能不同，日志会打印 `MISS`）

步骤：

1. 安装与当前源码版本匹配的 `BT7274-v5.3.0` 签名 APK（如装过旧的 `com.timunlock` 或 debug 签名版本，先卸载它）。
2. 打开 LSPosed 管理器 → 模块 → 启用 **BT7274**；作用域**只勾选** `com.tencent.tim`。
3. 强制停止 TIM 后重新打开（身份配置与大部分 Hook 只在 TIM 启动时装配）。
4. 打开设置面板有两种方式：
   * 桌面上的 **BT7274** 应用图标；
   * TIM →「我」→ 二维码图标旁的青绿色 **BT7274** 胶囊入口。
5. 在面板里打开 / 关闭开关后，需要再次强制停止并重启 TIM 才会生效。

**⚠️ 注意：**

1. 默认关闭的三项：`AppID → QQ`、隐藏空间 VIP 提示、`trpc.o3.*` 环境检测拦截。它们有票据 / 动画 / 风控副作用，请确认了解后再开。
2. 本模块只针对 TIM 4.1.0.4050 做过真机验证；TIM 自动升级后类名可能变化。建议保持“屏蔽升级弹窗”开启。
3. 不要同时启用其它会改 TIM 身份的模块（例如 QAuxiliary / TIMWebViewCompat 的相关功能），以免 Hook 冲突。

## ❓ FAQ

* **需要 root 吗？**
  * 需要。BT7274 是 LSPosed 模块，必须运行在已 root 且启用 LSPosed 的设备上。

* **会不会导致 TIM 掉线 / 登录异常？**
  * 默认只伪装 QUA（版本串），不动 AppID 与登录票据。`AppID → QQ` 默认关闭；如果开启，也只会在登录 / 鉴权调用栈之外生效（局部伪装）。`ChannelProxyHook` 属实验性功能，默认关闭，上游明确警告新版启用可能导致账号异常。

* **为什么有些功能没有做？**
  * 频道 / QQ 空间新动态的拦截在服务端（如 `-11113`），不是本地 Hook 能解决的；完整小程序运行时、新版表情引擎等重型组件 TIM 并未打包，无法凭几个 Hook 变出来。防撤回的 NT 原生方案需要 QAuxiliary 的 native 库与 protobuf 生成类，目前没有完整移植。
  * 第二组中剩余的 `Emoji2Sticker`、`SendPangu`、`ShowMsgCount`、`MultiActionHook`、`PromptForNoSeqMessage`、`GagInfoDisclosure` 需要进一步定位 QAuxiliary 的生成式 DexKit 目标，详见 [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) 与 [NOTICE.md](NOTICE.md)。

* **为什么设置面板的风格和 Material3TIM 不完全一样？**
  * Material3TIM 是用 Jetpack Compose 整套重写 TIM 界面的项目；BT7274 是零 AndroidX / Compose 依赖的纯平台 View 模块。我们借鉴了它的 Material 3 Expressive 设计语言（大圆角、色调卡片、强调色、胶囊入口），没有复制其代码。

* **模块会联网 / 收集数据吗？**
  * 不会。BT7274 没有网络权限，所有开关保存在本机 SharedPreferences 里，不采集、不上报。

* **怎么参与贡献？**
  * 欢迎 Issue / PR。仓库含 [PUBLISHING.md](PUBLISHING.md)（发布到 GitHub 的步骤）、[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)（模块清单、构建流水线、Hook 细节）与 [docs/analysis.md](docs/analysis.md)（TIM × QQ 逆向对比报告）。

## 🛠️ 构建

```bash
cd BT7274
./gradlew :app:assembleDebug        # 需要 JDK 17 + Android SDK platform 35 / build-tools 35
```

离线环境（无 AGP 缓存）的完整 SDK 工具链构建流水线、各模块的 Hook 目标与 dex 依据，见 [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)。

## 🏷️ 版本号约定

- **大版本 X（如 4.0）**：仅用于 UI 页面整体重做/大幅改版；
- **次版本 Y（如 3.5）**：新增功能；
- **修订号 Z（如 3.4.1）**：Bug 修复、兼容性修复、性能/稳定性改进、打包/签名调整等不增加新功能的改动。
- `versionCode` 每次发布仍递增。

## 🙏 致谢

本项目的完成离不开以下开源项目：

* [QAuxiliary](https://github.com/cinit/QAuxiliary) —— 大量 Hook 思路与实现来源（反撤回经典层阻断、TIM 卡片点击、左滑回复、原图、空间广告、内部入口、资料卡可选中、升级弹窗等）
* [Material3TIM](https://github.com/linx3141/Material3TIM) —— Material 3 Expressive 界面风格灵感
* [KernelSU Manager](https://github.com/tiann/KernelSU) —— UI 与交互参考（Material 3 Expressive 风格）
* [LSPosed](https://github.com/LSPosed/LSPosed) —— 模块运行框架

以及归档任务中 TIMWebViewCompat 等前期实验的积累。

## 📄 许可

本项目以 **AGPL-3.0-only** 发布，见 [LICENSE](LICENSE)。

其中防撤回经典层阻断、部分 TIM 增强等移植自 QAuxiliary，其适用 **AGPL-3.0-or-later + QAuxiliary 通用许可协议 v2（非商业）**；来源、提交号与修改说明见 [NOTICE.md](NOTICE.md)，协议副本见 [LICENSE-QAUXILIARY.md](LICENSE-QAUXILIARY.md)。

## ⚠️ 免责声明

* 本项目仅用于学习、研究与个人设备上的互操作实验，与腾讯、QAuxiliary、Material3TIM 均无关联。
* 本项目不包含、不分发任何腾讯专有代码、APK 或反编译产物；「TIM」「QQ」为其权利人的商标。
* 修改客户端行为可能违反 TIM / QQ 的用户协议，并可能因版本更新而失效或带来账号风险；是否安装、使用及后果由使用者自行承担。
