# Flagship 原型说明 — 强制系统 Emoji（D-07）

> 默认关闭、`TIM_RESTART` 生效。当前只有静态目标证据、JVM 策略测试与代理安装/构建验证；**尚未做代理真机视觉/性能矩阵验证**，不得写成已全面生效。

## 1. 目标

- 模块/开关：`system_emoji` / `systemEmoji`，默认 `false`，`Risk.MEDIUM`，分类 `message`。
- 目标类：`com.tencent.mobileqq.text.EmotcationConstants`。
- 静态目标：
  - `getSingleEmoji(I)I`（基础 classes.dex smali L1354）；
  - `getDoubleEmoji(II)I`（基础 classes.dex smali L1237）。
- 调用点：`QQEmoticonSpanProcessor` 在文本处理链调用这两个映射方法（smali L518 / L595），下游用 `-1` 判断未匹配 QQ 内置映射。
- 参考：QAuxiliary `SystemEmoji.kt` 的 before 思路：把两个映射方法结果置 `-1`，让文本走系统 Emoji 字形。BT7274 以独立 Kotlin 实现，不移植 QAux 框架代码。

## 2. 实现

- `SystemEmojiHook.install(cl)`：
  - 仅 `Config.systemEmoji == true` 时安装；
  - `XposedHelpers.findMethodExact` 定位两个静态方法；
  - `beforeHookedMethod` 中再次检查开关，置 `param.result = -1`；
  - 首次实际命中时调用 `Telemetry.noteHookHit("system_emoji")`（每进程最多一次）；
  - 不修改 `MsgRecord`、输入文本、资源、网络请求或消息数据库。
- 与 Prototype 1「关闭大号 Emoji」的区别：
  - Prototype 1 改发送时 `aio.utils.t.b(String)` 的大号 Emoji 判定；
  - 本 Hook 改文本渲染阶段的 QQ 表情编码 → 系统字形 fallback，两者方法不重叠，可组合但需要回归矩阵。

## 3. 测试与证据

- 纯策略：`SystemEmojiPolicyTest` 2 项通过（关闭保持原映射、开启返回 `-1`）。
- JVM/构建：见 `docs/engineering/QUALITY_BASELINE.md`；当前 `EXPECTED_JVM_TESTS=99`。
- 代理真机：尚未开启本功能做视觉/字体/输入法/双码点/性能验证；不能把静态证据当作真机通过。
- 需要验证的场景：单/双编码 Emoji、普通 QQ 表情、彩色肤色/修饰符、连续 Emoji、聊天显示、输入框预览、引用/转发/复制、深浅色、Android 8–17、不同厂商字体。

## 4. 风险与回滚

- 影响经过 `QQEmoticonSpanProcessor` 的全部文本展示，可能改变 QQ 付费表情、贴纸资源、输入预览的视觉；
- 默认关闭；回滚只需关闭 `systemEmoji` 或回退 `SystemEmojiHook.kt`、配置 key 与 FeatureRegistry 条目；
- 首次命中会推进 Runtime ACTIVE，但不代表视觉矩阵通过；验收必须单独记录真机场景。
