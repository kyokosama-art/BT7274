# BT7274 5.1.1 — 原生群接龙（QQ TeamUp）入口 + 自定义域名跳转修复

版本：**5.1.1（versionCode 36）**，kyokosama 签名（SHA-256 `9ac4b32d…43899498`）。本版替代未真机验证的 5.1.0。

> 构建/设备说明：打包时 adb 仍无设备（`adb devices` 为空），本版完成编译（165 class）、aapt2/d8/zipalign/签名与 APK 内容校验，**未真机运行验证**。下面关于 TIM 的结论来自对 TIM 4.1.0.4050 APK 与 QQ 9.5.0.44475 APK 的 dex/资源/manifest 静态比对。

## 1. 在 QQ 里找到的群接龙实现

不是小程序，也不是 Ark 卡片，而是 QQ 原生 **TeamUp** 功能：

- QQ APK `classes12.dex` 含群接龙业务字符串：`发起的接龙`、`接龙主题字数超上限`、`接龙字数超上限`、`将接龙结果导出到腾讯文档…`。
- QQ 类：`com.tencent.mobileqq.troop.teamup.*`（home / detail / member / publish / vm / adapter 等，主要位于 QQ `classes15.dex`，约 300+ 类）；Kernel 接口 `com.tencent.qqnt.kernel.api.impl.GroupService$applyTeamUp / getTeamUpList / getTeamUpDetail / postTeamUp / teamUpInviteToGroup / teamUpRequestToJoin / teamUpSubmitDeadline / updateTeamUp / deleteTeamUp / getTeamUpMembers / getTeamUpTemplateList`，native 方法 `native_applyTeamUp` 等；nativeinterface 模型 `TeamUpApplyReq / TeamUpTeamDetail / TeamUpContentItem / TeamUpTemplate / TeamUpCreateGroupReq …`。
- 入口跳转：QQ/TIM `classes10.dex` 的 `com.tencent.mobileqq.app.parser.ax` 注册了 `mqqapi://group/group_teamup` → `ITroopTeamUpApi.getParserClass()` → `TroopTeamUpApiImpl` → parser `com.tencent.mobileqq.troop.teamup.api.b` → JumpAction `com.tencent.mobileqq.troop.teamup.api.a`（`TroopTeamUpJumpAction`）。
- JumpAction 属性（来自 `api/a.<clinit>` 与 `a()/z()/A()` 反汇编）：
  - `page_name`：`list` / `publish` / `detail`
  - `group_code`：群号
  - `detail` 时读取 `template_id`（TeamUp 模板/接龙 ID）、`show_more` 等
  - `publish` → `TroopTeamUpPublishFragment$Companion.b(group_code, template, context, …)`
  - `list` → `TroopTeamUpHomeFragment$Companion.a(group_code)`
- **TIM 4.1.0.4050 也完整带有 TeamUp**：`classes13.dex` 包含 `com.tencent.mobileqq.troop.teamup.*`（261 个 TeamUp 类，含 Publish/Home/Detail/Member fragment 与 VM）、`classes2.dex` 含全部 `GroupService$…TeamUp… / native_…TeamUp`、`classes10.dex` 注册了同一个 `mqqapi://group/group_teamup` JumpAction，manifest 中 `com.tencent.mobileqq.activity.JumpActivity` 导出并声明 `mqqapi` scheme。QQ 有的 `TroopTeamUpApiImpl.getParserClass()` 在 TIM 中也返回同一个 parser `api/b`。
- 差别：TIM 的 dex/资源中搜不到群接龙中文文案（“接龙”仅出现在 classes19 的输入法词库/emoji 面板；QQ 的 TeamUp 中文提示在 TIM 里缺失），也没有 `TroopTeamUp` 的本地快捷入口/群应用项；即 **TIM 保留代码与跳转协议，但没有入口，且资源可能被裁剪**。

## 2. 本版怎么做

- 「首页 → 快捷操作 → 群接龙」页面增加 **原生群接龙（TeamUp）** 卡片：
  - 输入/TIM 群资料里的数字群号（5–15 位，草稿保存在 `solitaireGroupCode`）；
  - `发起群接龙（原生）` → `Intent(ACTION_VIEW, Uri.parse("mqqapi://group/group_teamup?page_name=publish&group_code=<群号>")).setPackage("com.tencent.tim").addFlags(FLAG_ACTIVITY_NEW_TASK)` → TIM `JumpActivity` → 原生 TeamUp `TroopTeamUpPublishFragment`；
  - `本群接龙列表` → 同上 `page_name=list` → `TroopTeamUpHomeFragment`；
  - 群号格式非法给出提示；无法调起时给出 URL 与错误信息；并注明若 TIM 内置 TeamUp 资源被裁剪导致空白/闪退，可使用文本接龙备用。
- 原来的文本接龙保留为「文本接龙（备用）」：标题+名单自动编号、复制、发送到 TIM、草稿保存（不再声称 TIM 没有群接龙实现）。

### 使用步骤
1. 在 TIM 群里打开群资料，复制群号；
2. 打开 BT7274 → 首页 → 快捷操作 → 群接龙 → 填入群号；
3. 点「发起群接龙（原生）」，TIM 应跳到 QQ 同款 TeamUp 发布页（标题、模板、截止时间、参与方式等）；点「本群接龙列表」查看该群已有接龙。
4. 如果 TIM 弹出异常/空白：说明该 TIM 版本裁剪了 TeamUp 的 strings/layout 资源；把 `adb logcat | grep -E 'TeamUp|JumpActivity|AndroidRuntime'` 发我，再评估是否需要把 QQ 对应资源/类补进 Hook（工作量大），或直接使用文本接龙。

## 3. coolapk.com → com.coolapk.market 跳转修复（同 5.1.0）

- 根因：旧 `LinkRouter` 在 TIM 进程（TIM UID）里用 `PackageManager` 查 `com.coolapk.market`；模块的 `QUERY_ALL_PACKAGES` 不改变 TIM 的包可见性，酷安对 TIM 不可见 → `getApplicationInfo / resolveActivity / getLaunchIntentForPackage` 全为空 → 返回 null 留在 TIM 浏览器。
- 修复：`ConfigProvider.call("resolve", url)` 在模块 App 进程（有 `QUERY_ALL_PACKAGES`）用共享 `RuleEngine.match` 求目标包名，判断安装/深链（`ACTION_VIEW + setPackage(pkg) + CATEGORY_BROWSABLE`，`resolveActivity(MATCH_DEFAULT_ONLY)`）/主 Activity（`getLaunchIntentForPackage`），返回 `mode=deep|main|not_installed|no_entry|none` + `component` + `action`。`LinkRouter.resolveTarget` 优先按返回的显式 `ComponentName` 启动（`ACTION_VIEW+data` 或 `ACTION_MAIN+CATEGORY_LAUNCHER`），Provider 不可用时回退旧本地逻辑。
- 日志：`linkjump: … (deep link via provider)` / `(launch app main via provider)` / `not installed (provider)` / `no launchable activity`。
- 安装后请强停并重启 TIM；在规则中心确认 `coolapk.com=com.coolapk.market` 仍在（`linkOpenRules` 保留原格式）。

## 4. 保留项
- 5.0.0：五页 UI、Miuix/Material、主题/Monet/主色、备份/恢复/预设、RuleEngine/URL 测试器、Hook 遥测/健康度/一键诊断、appliedSnapshot 待重启横幅、独立变更历史（100 条）、周期心跳（60s）、图标边界框修复、Dock 标签居中。
- 5.1.1 版本：`versionCode 36 / versionName 5.1.1`；`Telemetry.MODULE_VERSION = 5.1.1`；`Changelog` 条目 36；README 徽章更新。

## 5. 验证记录
- Kotlin 2.0.20 编译通过（165 class）；aapt2 link / d8 / zipalign / 签名成功；`aapt2 dump badging`：`com.bt7274 versionCode 36 versionName 5.1.1`；`apksigner verify --print-certs`：kyokosama cert。
- APK dex 字符串确认包含 `mqqapi://group/group_teamup`、`page_name=`、`TeamUp`、`launch app main via provider`、`群接龙` 等。
- **未真机验证**（adb 无设备）。设备恢复在线后待确认项：
  1. 原生 TeamUp 发布页/列表页是否能在 TIM 4.1.0.4050 正常显示（可能因资源裁剪失败）；
  2. 酷安链接点击是否出现 `via provider` 日志并打开 `com.coolapk.market`（深链或主界面）；
  3. 新版本安装后需强停重启 TIM，否则 TIM 仍运行旧 5.0.0 模块代码。
