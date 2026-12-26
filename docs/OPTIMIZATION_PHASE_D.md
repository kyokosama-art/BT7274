# Phase D — 规则中心

## 修改清单（`ui/MainActivity.kt`）

- 新增 `UiCustomRule` 展示模型：兼容原 `linkOpenRules` 多行文本；停用规则以 `# domain=package` 注释行保存（`RuleEngine.parseExtraRules` 本就忽略 `#` 开头行，**未改 RuleEngine 语法/匹配顺序/存储格式**）。
- `buildCustomRulesCard()`：同时展示启用与停用规则；每行显示 `域名 → 包名 · 第 N 行 · 优先级 P（越小越先匹配）`，启停状态用文字胶囊「已启用/已停用」，停用行标「停用中 · 不参与 URL 匹配」；目标 APP 已安装/未安装说明；操作按钮「停用规则/启用规则」可切换（写入原 linkOpenRules 并立即生效，commitPref 会记录配置变更）；点击规则行仍可编辑，最小行高 48dp。
- `showCustomRuleDialog()`：
  - 删除由直接执行改为**二次确认**：弹窗显示要删除的域名、包名、行号、立即生效且不可撤销；确认「删除规则」才执行，取消不改。
  - 编辑已停用规则（`#` 前缀）保存后仍保持停用，避免一次编辑意外启用；保存/校验/错误提示沿用 RuleEngine.addRule/updateRule。
  - 说明文案补充停用规则恢复方式。
- 其余规则卡、URL 测试器、RuleEngine/LinkRouter/ConfigProvider 跳转逻辑未改。

## 构建结果

- Gradle `assembleRelease --offline --no-daemon`：**BUILD SUCCESSFUL**（44 tasks，8 executed）；签名 `work/opt_build/bt7274-5.2.0-phaseD.apk`；真机安装启动正常。

## 真机验证与截图

- `docs/assets/opt-d-rules-light.png`：浅色规则中心；可见默认浏览器兜底卡、应用规则（哔哩哔哩 / 小红书国际版 包名+安装状态+深链说明）、自定义规则 `coolapk.com → com.coolapk.market · 第 1 行 · 优先级 1`、规则测试区。
- `docs/assets/opt-d-rules-disabled-light.png`：真机点击「停用规则」后：`已停用`、`停用中 · 不参与 URL 匹配`、`启用规则`；再次点「启用规则」恢复，最终 prefs `linkOpenRules = coolapk.com=com.coolapk.market`（原格式、已启用）。
- URL 测试器与 TIM 实际跳转仍共享 RuleEngine；ConfigProvider.resolve 解析路径未改。
