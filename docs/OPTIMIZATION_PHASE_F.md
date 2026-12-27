# Phase F — 设置、备份与全局打磨

## 修改清单（`ui/MainActivity.kt`）

- `buildStyleSettingCard()`：说明精简为「Miuix：HyperOS 式柔和留白与中性表面（默认推荐）。Material：Expressive tonal 表面，仅外观变体，不改变功能结构与交互。」；选项副文案改为「默认推荐 · 柔和留白」/「Expressive 取色 · 仅外观变体」，降低 Material 与 Miuix 的视觉竞争、明确只是外观变体。
- `buildThemeSettingCard()`：
  - Monet 说明缩短为「开启时跟随壁纸主色（Android 12+ 系统动态色）；关闭后启用下方主色调。」；Android <12 文案明确始终用下方主色调。
  - 新增 `dynamicAccent = monet && SDK>=31`：开启时主色调行 `isClickable=false`、alpha=0.62、隐藏右箭头、不弹选择器；文字显示「当前：跟随壁纸（Monet）· 自定义色板暂不生效，关闭 Monet 后可选」。
  - Monet 关闭（或 <12）时恢复可点击，文字「当前：品牌青绿（默认）· 点击选择预设色或自定义 Hex」，弹出原选择器（跟随壁纸/品牌青绿/冰川蓝/紫罗兰/琥珀橙/玫瑰红/自定义 Hex）。
- 全局：Phase B 的页面头部/顶部品牌区/底部 Dock、Phase C 风险标签与详情、Phase D 删除确认/启停、Phase E 清空确认均沿用统一的 surface/underline/胶囊/对话框规范；未改备份 schema/导入预览/风险确认/预设/更新/Changelog 机制（保留已验证的 Stage5 实现与 compatibility）。

## 构建结果

- Gradle `assembleRelease --offline --no-daemon`：**BUILD SUCCESSFUL**（44 tasks，8 executed）；签名 `work/opt_build/bt7274-5.2.0-phaseF.apk`；真机安装启动正常。

## 真机验证与截图

- `docs/assets/opt-f-settings-light.png`：Monet 开启时的浅色设置页：主色调行显示「跟随壁纸（Monet）· 自定义色板暂不生效，关闭 Monet 后可选」，无右箭头、不可点；页面风格/颜色模式/Monet 说明精简；软件更新分组可见。
- 真机点击 Monet 开关关闭 → 重载后主色调行变为「当前：品牌青绿（默认）· 点击选择预设色或自定义 Hex」，点击成功弹出色板对话框（跟随壁纸/品牌青绿#4B9B91/冰川蓝/紫罗兰/琥珀橙/玫瑰红/自定义 Hex）；截图 `opt-f-settings-monet-off-light.png`。取消对话框后再次打开 Monet，最终 prefs：`monet=true`、`colorMode=system`、`themeSeed=0`、`uiStyle=miuix`（默认状态已恢复）。
