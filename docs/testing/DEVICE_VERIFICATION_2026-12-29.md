# Android 17 真机验证记录（2026-12-29）

> 代码基线：`a49284a317e558ee062e35f8d060b1ba1120ace3`（`fix: sync config provider before hook install on Android 17`）。
> 本轮只记录真实设备证据；未修改版本号，不把未触发的路径写成已验证。
> 注：本记录完成于 D-07 `systemEmoji` 默认关闭原型加入之前，当时注册表为 36 个 Hook / 44 个配置项；当前注册表已扩展为 37/45，新增项默认关闭，不影响本记录中的历史快照。

## 1. 环境

- 设备：Xiaomi `25102RKBEC`，Android 17 / API 37，`arm64-v8a`，构建 `CP2A.260605.016`。
- Root：KernelSU（`su` 可用）；LSPosed `v2.2.3 (7982)`，Zygisk 方式加载。
- LSPosed 中 BT7274 模块已启用，作用域仅 `com.tencent.tim`。
- TIM：`4.1.0` / `4050`；`apksigner` 核验单签名证书 SHA-256
  `aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36`（官方 TIM 签名）。
- BT7274：`5.2.0` / `38`，安装包与此前发布测试证书一致；
  证书 SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`。
- 测试 APK：`work/round3/flagship_release_signed_devicefix.apk`
  - 大小 1,416,576 字节
  - SHA-256 `CF16C0E4FB4CE108A6954AF19495FAD273C00136416A0F6067C72B5CB2E6A295`
  - `apksigner verify`：v1=false、v2=true、v3=true 单签名者。

## 2. 真机抓到的问题（已修复）

在未包含 `a49284a` 的安装包上：

- App 面板显示 `TIM 4.1.0/4050 + 官方签名已核验`、`Android 17 (API 37)`、36 个 Hook / 44 个配置项、已启用 39/44。
- 但 TIM 进程实际读到的 `applied` 快照为默认值：开启 **38/44**，
  `disableBigEmoji=false`、`noSeqHint=false`、`exactUnreadCount=false`，只有默认开启项为 true。
- LSPosed 日志显示 `XSharedPreferences` 读到的是旧偏好路径；App 在 Android 17 / LSPosed 新管理器下实际写入
  `/data/misc/apexdata/189cb7c6-d771-42fd-9792-27700faf10c1/prefs/com.bt7274/bt7274.xml`。
- 因此用户界面已保存的开关没有作用到 TIM Hook 安装，包括已验收 Prototype 1 的启用值在该环境下也会回落为默认 false。

修复内容（提交 `a49284a`）：

1. `ConfigProvider` 在原有 `link/resolve/report` 外新增只读 `config` 方法，只返回 `FeatureRegistry` 已知的 44 个布尔开关；
   仍走原有 `ProviderAccessPolicy`：仅自身 UID 或 TIM（UID + 包归属 + 官方签名）可调用，`bool` 仍移除，认证/载荷/限频逻辑不变。
2. `Config.syncConfigFromProvider(ctx)` 要求完整、类型正确、带版本标记的快照后一次性应用；任何异常/缺项保留原值。
3. `HookEntry` 将模块安装延后到 `Application` 的 `attachBaseContext`（hook `ContextWrapper.attachBaseContext` 后），
   先用真实 TIM Context 同步 Provider 配置，再按真实开关安装 Hook。
4. 不依赖 early `ActivityThread` 反射上下文（system context 的 calling package 是 `android`，会被 Android 17 拒绝）。

修复后真机结果：

- LSPosed 日志：`providerConfig=true` 出现在 `com.tencent.tim`、`:MSF`、`:video` 进程。
- `applied` 快照：开启 **41/44**，`disableBigEmoji=true`、`noSeqHint=true`、`exactUnreadCount=true`、`hideTabUnread=true`。
- 事件：三个模块均为 `INSTALLED`；其中 `exact_unread_count` 出现 `runtime:hit` → `ACTIVE`（首次真实命中）。
- 日志确认安装：`bigemoji` 发送门控、`noseq` `AIOBubbleMsgItemVB.Y1 after`、`unreadcount` `QUIBadge.updateNum after + widget.b.a before`。

## 3. 功能验证

### 3.1 精确未读数量（D-02）

- 结果：**真机 PASS（已验证的 QUIBadge/widget.b.a 路径）**。
- `exact_unread_count` 上报 `ACTIVE`（首次真实命中），不是仅安装成功。
- TIM 消息首页的会话徽标在 UI 树中出现独立节点 `contentDescription`：
  `1356`、`327`、`387`、`561`、`835`、`334`、`182`、`219`、`224` 等完整整数，不再显示 `99+`。
- `hideTabUnread=true` 时底栏未读角标仍不显示，说明隐藏底栏优先；精确未读仅作用于实际到达 `QUIBadge.updateNum` 的徽标。
- 尚未验证：超长数字（如 5 位以上）宽度/裁切、滚动高频掉帧、私聊/小程序/隐藏会话等其它路径、长时性能。

### 3.2 NoSeq 发送状态提示（D-01）

- 代理侧结果：仅安装验证；后续用户已自行完成真实 `sendStatus==3` 场景的提示测试，并明确要求不再由代理复测。
- 启用 `noSeqHint=true` 后，日志确认 `AIOBubbleMsgItemVB.Y1 after` Hook 安装成功，`no_seq_hint` 为 `INSTALLED`。
- 真机上打开一个群聊并向上滚动 8 屏历史消息，UI 树未发现文案“这条消息可能未成功发送”的节点；
  诊断事件也未出现 `no_seq_hint` 的 `ACTIVE` 命中。
- 该 Hook 只在真实消息 `sendStatus == 3` 时显示提示；代理本轮没有构造出/遇到 status=3 消息，不通过发真实群消息的方式制造副作用。
- **用户确认（2026-12-29）**：用户已自行测试 NoSeq 的真实 `sendStatus==3` 提示布局/复用/视觉，并明确不需要代理再验证；本报告按用户确认记录为**用户已验证**，不再把 NoSeq 列为代理待验证项。代理侧不追加未经提供的布局/截图细节结论。

### 3.3 Prototype 1（关闭大号 Emoji）

- 保持用户已真机验收的结论，不重新标记待验证；本轮修复后配置快照中 `disableBigEmoji=true`，
  日志确认 `bigemoji` 发送门控 Hook 已安装。未重复开发该功能。

### 3.4 Updater 真机安装流程（2026-12-29）

- 起点：设备已安装 BT7274 `5.2.0 / versionCode 38`。
- 发布端：GitHub Release `v5.3.0`（tag `fa3f1df`），资产 `BT7274-v5.3.0.apk` 与 `SHA256SUMS.txt`；GitHub asset digest 为 `sha256:0bf4c409476b35ad140ad28a83e6699b8457f55ecca1cf7ca2da590a99216ce8`。
- 真机流程：App 检查到更新并下载校验后，系统弹出“BT7274 想要打开 InstallerX Revived，是否允许？”；选择“本次允许”后 InstallerX 完成安装，应用重启显示“更新日志 · v5.3.0”。
- 结果：`dumpsys package com.bt7274` 确认 `versionCode=39 versionName=5.3.0`，`lastUpdateTime=2026-12-29 02:32:55`。
- 覆盖范围：真实 GitHub Release、asset digest、固定发布证书校验、下载校验、Android 17 系统安装器确认流程（InstallerX Revived）。

### 3.5 性能基线（Android 17，v5.3.0）

- BT7274 冷启动（`am force-stop` + `am start -W` 连续 5 次）：248、279、254、266、278 ms，平均 **265 ms**，范围 248–279 ms。
- 内存快照（单次，非长时观测）：BT7274 `TOTAL PSS=91,656 KB`（约 89.5 MiB），`TOTAL RSS=239,732 KB`；TIM `TOTAL PSS=502,531 KB`（约 490.8 MiB），`TOTAL RSS=559,604 KB`。
- 该数据只是 Android 17 单设备基线，不是 Android 8–16 矩阵或长时稳定性结论。

## 4. 已知限制与后续

1. Android 17 + LSPosed 新管理器偏好重定向下，TIM 不能读取 App 的 `XSharedPreferences` 旧路径；
   必须由 Provider 配置快照兜底。若 BT7274 安装/更新后从未启动过，系统可能把 Provider 所在包视为 stopped，
   TIM 首次重启会出现 `Unknown authority com.bt7274.config`，此时回落旧路径/默认值；
   用户打开一次 BT7274（正常改开关流程必然打开）后重启 TIM 即可同步。后续可评估在不牺牲安全前提下改善该时序。
2. `no_seq_hint`：用户已确认自行完成真实 `sendStatus==3` 的布局/复用/视觉测试，不再由代理复测；代理侧保留安装、静态目标与 JVM 策略证据。
3. 仅覆盖 Android 17 / API 37 一台设备；Android 8–16、不同厂商 ROM、不同 LSPosed 版本仍未验证（本机 SDK 未安装 system-images，只有一台真机）。
4. 精确未读只验证了实际到达 `QUIBadge.widget.b.a` 的会话徽标路径；其它路径未覆盖。
5. 性能仅取得 BT7274 冷启动 5 次和单次内存快照；未做长时间驻留、滚动 FPS、Hook 安装耗时或 Android 8–16 对比。

## 5. 证据文件

以下文件保存在工作区 `work/round3/device_evidence/`（不提交二进制/截图到 Git）：

- `bt_home_1.xml`：修复前 App 首页（Android 17、官方签名核验、36/44）。
- `bt7274_diag_providerfix.xml`：修复前 TIM 实际加载默认快照（38/44、新增三开关 false）。
- `lsp_modules_after_bootstrap3.log`：修复后 `providerConfig=true` 与 Hook 安装日志。
- `bt7274_diag_bootstrap_success.xml`：修复后 `applied` 41/44，`no_seq_hint`/`exact_unread_count`/`disable_big_emoji` 安装事件与 `exact_unread_count` ACTIVE 事件。
- `tim_home_after_bootstrap.xml`：TIM 首页 UI 树，含精确未读 contentDescription 节点。
- `tim_chat2.xml`、`tim_chat_scroll_1..8.xml`：代理侧 NoSeq 安装后检查（未发现提示节点；真实 status=3 场景由用户另行验证）。
- `bt_update_pre.xml`：Updater 触发的 InstallerX 系统确认提示。
- `bt_installer_1.xml`、`bt_after_update.xml`：更新后应用显示“更新日志 · v5.3.0”的 UI 树。
