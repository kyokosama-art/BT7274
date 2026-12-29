# BT7274 UI 2.0 · 设计规格

> 状态：Phase 0 定稿草案（待实现确认）　目标版本：**BT7274 5.0（versionCode 30）**　实现约束：Kotlin + 原生 Android View，不引入 Compose / AndroidX。

## 1. 定位与原则

**BT7274 — Better TIM · System Enhancement**：一个成熟、克制、精密、轻量的 Android 系统增强工具，而不是把 41 个开关堆在一起的 LSPosed 模块。

五条硬原则：

1. **普通功能与高级配置分离**：列表只回答“这是什么、现在开没开”；机制、副作用、子开关、依赖放在功能详情页。
2. **状态必须真实**：`正常 / 待检查 / 未运行 / MISS` 只能来自 Hook 初始化报告与 TIM 进程心跳；没有报告就显示 `待检查`，不能由开关值推断。
3. **改动必须可预期**：修改配置后首页显示“待重启生效”及差异项；链接规则这类实时读取项不进入待重启列表。
4. **风险不隐藏在普通开关里**：HIGH 风险项（`spoofAppId`、`channelProxyBlock`）与带副作用的 MEDIUM 项（`hideQZoneVipTip`）在列表、详情、确认弹窗中使用独立的警告视觉权重，预设永不自动开启 HIGH。
5. **不做廉价装饰**：无赛博朋克、无霓虹、无大面积渐变、无滥用玻璃；靠留白、字重、色调层级与精确间距建立高级感。

## 2. 色彩系统（Dark First）

### 2.1 设计令牌

| 语义角色 | Dark（先设计） | Light | 用途 |
|---|---|---|---|
| `background` | `#0B0C0E` | `#F5F5F8` | 页面底色，动态中性色 |
| `surface` | `#17181B` | `#FFFFFF` | 卡片 / 列表容器 |
| `surfaceRaised` | `#222327` | `#F2F2F6` | 输入框、嵌套块、Dock |
| `outline` | `#34363B` | `#E4E4EA` | 1dp 分隔 / 低对比描边 |
| `textPrimary` | `#F3F3F5` | `#17171A` | 标题、正文 |
| `textSecondary` | `#A9AAB0` | `#707078` | 说明、元信息、微标签 |
| `brandTeal`（锚点） | `#5DD6C7` | `#0E9A8C` | 品牌识别、健康状态、成功提示、固定主题主色 |
| `brandSeed`（fallback） | — | `#0E9A8C` | 无 Monet 时的 primary 种子（替代旧粉色 `#FF9CA8`） |
| `primary`（Monet） | `system_accent1_500` 派生 | `system_accent1_600` 派生 | 交互主色、按钮、开关、选中态 |
| `onPrimary` | 按主色亮度取黑/白 | 同左 | 主色上的文字与图标 |
| `primaryContainer` | 主色压暗容器 | 主色混白浅容器 | 选中背景、Tonal 卡片 |
| `warning` | `#FFB86B` | `#9A5B13` | MEDIUM 风险、待重启提示 |
| `error` | `#FF8A80` | `#BA1A1A` | HIGH 风险、异常、MISS |
| `success` | `#5DD6C7` | `#0E9A8C` | 健康 / 已启用，与品牌青绿统一 |

**品牌色与 Monet 的关系**：

- 默认 **Monet 动态取色开启**（Android 12+ 从 `system_accent1/2/3_*` 与系统中性色派生；实现时优先使用系统色角色，不再手工混出脏灰粉彩）。
- 品牌青绿是 **fallback seed + 固定可选主色**；在 Monet 模式下保留为 `brandAnchor`：App 图标、`BT7274` 字标、健康状态点、成功反馈使用它；交互主色（开关、主按钮、选中导航）跟随 Monet primary，避免两套主色互相打架。
- 旧版粉色 fallback `#FF9CA8` 弃用。
- 用户可选项：`跟随壁纸（Monet）`（默认）/ `品牌青绿` / `自定义主色`；系统 < Android 12 自动回退品牌青绿。

### 2.2 状态与风险色使用规则

- 低风险开关：正常 primary 强调，无警告徽标。
- MEDIUM（`hideQZoneVipTip`）：标题旁 `!` 琥珀色小徽标，详情页“副作用”块；默认关闭。
- HIGH（`spoofAppId`、`channelProxyBlock`）：标题使用 `warning/error` 色，详情页顶部风险卡（`errorContainer` 弱底），开启需二次确认；列表行尾显示 `HIGH RISK` 微标签，不用普通开关的同等权重掩盖。
- 任何状态不能只靠颜色区分：必须同时有文字（`正常 / 待检查 / MISS / 已关闭`）或图标。

## 3. 字体与排版

系统无衬线字体（`sans-serif` / `sans-serif-medium` / `sans-serif-black`），等宽 `monospace` 仅用于版本号、包名、域名、规则与日志 ID。

| 角色 | 字号 / 字重 | 行高 | 用途 |
|---|---|---|---|
| Display | 30–32sp / 600（不建议 36sp 黑体压屏） | 1.2 | 首页品牌 / 目标应用主标题 |
| Page Title | 24–26sp / 600 | 1.25 | 五个一级页面标题 |
| Section Title | 16–17sp / 600 | 1.3 | 卡片分组标题 |
| Card Title | 15–16sp / 500–600 | 1.35 | 功能行、设置行标题 |
| Body | 14–15sp / 400 | 1.5 | 说明、详情正文 |
| Caption | 12sp / 400 | 1.5 | 次要说明、风险描述、日志时间 |
| Micro Label | 10.5–11sp / 600，大写 + 0.08em 字距 | 1.2 | `ACTIVE`、`TARGET APPLICATION`、`HOOK STATUS` 等少量英文微标签 |
| Mono | 12–13sp / monospace | 1.4 | `4.1.0.4050`、`com.tencent.tim`、域名、日志 tag |

- 英文微标签只作为“精密感”的点缀，每个页面不超过 3–4 处；主体信息永远中文优先。
- 详情页正文最大行宽约为屏宽 − 40dp；长说明分段、配小标题。
- 支持系统字体缩放：布局必须随字体放大折行，不用固定高度裁切多行说明。

## 4. 形状、间距、阴影

| 元素 | 圆角 | 说明 |
|---|---|---|
| 大卡片 / 页面主容器 | 24dp | 设置分组、功能卡、规则卡 |
| 小卡片 / 状态块 / 输入框 | 16dp（输入框可 14dp） | 指标格、风险卡、TextField |
| 内嵌按钮 / chip | 12dp 或全胶囊 | 分类 chip、小操作按钮 |
| 图标按钮 / 圆形状态 | 圆形或 12dp | 仅用于页面标题、分类、机制说明，不给每个设置行配图标块 |
| 底部导航 Dock | 24dp 悬浮条（非全圆胶囊） | 五项均分，固定在底部 |

- **4dp 网格**：页面左右 20dp；卡片内边距 16–20dp；分组间距 24–28dp；卡片之间 12dp；行内上下 12–14dp。
- **阴影**：默认 0dp；需要层级时用 `surfaceRaised` 或 1dp outline 区分；Dock 最多 6dp；Material 风格可有轻微 state layer，不堆叠阴影。
- 卡片间距与内容宽度：内容区宽度 = 屏宽 − 40dp；横屏/大屏限制最大内容宽度 640dp 居中。

## 5. 图标

- 统一 **TDesign Icons**（<https://tdesign.tencent.com/icons>，24dp，可在 18/20/22dp 使用），由矢量 drawable 引入，不依赖图标字体；MIT 来源与映射见根目录 `NOTICE.md`。
- 可选中图标（底部导航 5 项）采用成对状态：未选中使用 outline/描边版本，选中使用同语义 filled/填充版本；不能只靠 tint 分辨选中态。
- 页面/分类图标仅出现在：底部导航（5 个）、功能分类标题、详情页机制块、空状态/诊断结果、风险提示。
- 设置行与功能行**默认无图标**；行尾是系统 Switch 或 chevron（>），单开关模块可在行尾直接切换，多开关模块必须进详情。
- 状态图标（TDesign 命名/项目 drawable）：`check-circle` / `ic_check_circle` 正常，`time` / `ic_schedule` 待重启，`info-circle` / `ic_info` 待检查，`error-circle` / `ic_error` 异常；不发明无法识别的自绘符号。

## 6. 动效

| 交互 | 动效 |
|---|---|
| 导航切换 | 180–220ms fade + 8dp 水平/垂直轻移，无弹跳夸张 |
| 进入详情 | 200–240ms 共享轴平移 + 轻微 fade |
| 开关 | 系统 Switch 自带弹性；状态文字与摘要 120ms 交叉淡入 |
| 待重启横幅出现/消失 | 180ms 高度 + fade；只对真实差异出现 |
| Dialog / BottomSheet | 系统默认或无超 220ms 的轻量滑动 |
| 列表刷新 | 不闪烁、不自动滚动到顶部；保持用户滚动位置 |

尊重系统“移除动画 / 动画时长缩放 0”；所有动效都可关闭，不用动效承载唯一信息。

## 7. 双壳：Miuix 与 Material

两套风格**共享同一信息架构、同一组件语义、同一间距骨架**，只在外观令牌和表达程度上不同；用户在「设置 → 外观」切换，立刻重建界面。

| 维度 | Miuix（默认，推荐） | Material 3 Expressive（可选） |
|---|---|---|
| 气质 | HyperOS 系统设置：柔和背景、低对比卡片、留白、轻量交互 | 动态颜色、Tonal 层级、更有表现力的状态容器 |
| 表面 | 背景 `#F5F5F8`（浅）/ `#0B0C0E`（深）；卡片纯 `surface`；描边极弱或 0 | 背景动态中性色；卡片 `surfaceContainer` / `primaryContainer` tonal；可选 1dp outline |
| 主色使用 | 克制：仅开关、主按钮、选中态、状态点、健康青绿；大面积不用彩色 | 更活跃：选中卡片、指标格底色、导航指示、状态胶囊使用 primary/secondary/tertiary 容器 |
| 顶栏 | 左对齐大标题 + 小版本号（或图标 + 标题），无胶囊堆叠 | 标题 + 状态胶囊 / 右侧图标按钮，可带小色块 |
| 卡片 | 24dp 圆角、无/极浅描边、0–1dp 阴影 | 24dp 圆角、Tonal 色面、可选细描边 |
| 导航 Dock | 白/近白胶囊条，当前项仅图标 + 文字主色 + 浅灰底 | 半透明 surface + 1dp 高光描边 + 8dp 阴影，当前项 primaryContainer 药丸 |
| Material Symbols | Rounded 为主，线性、轻 | Rounded/Outlined 混用，填充更积极 |
| 风险表达 | 琥珀文字 + 小警告徽标，保持克制 | 同样语义色，可用 errorContainer 弱底风险卡 |

## 8. 组件清单（Phase 1 实现口径）

1. **AppBar**：返回箭头（详情）、标题、右侧操作（搜索图标/更多）；Miuix 无胶囊版本号，Material 可显示版本胶囊。
2. **StatusStrip**：首页顶部状态条，`ACTIVE` 小胶囊（成功青绿）+ 目标应用主标题 + 等宽包名/版本；不是大彩色 Hero。
3. **MetricTile**：三等宽小卡（24dp 高 72–84dp）：大号等宽/半粗数字 + 小标签；`33 Hook 模块 / 41 配置项 / 正常`，数据由 registry 与诊断结果计算。
4. **SectionHeader**：16–17sp 标题 + 右侧可选操作（“全部/查看”）；Miuix 纯文字，Material 可带 20dp 类别图标。
5. **ListCard / SettingRow**：卡片内多行，行间 1dp inset 分割线（从文字起点 16dp 缩进）；标题 15.5sp、摘要 12sp、右侧 Switch/chevron；warn 行有独立徽标。
6. **StatusBadge**：`已启用 / 部分启用 / 已关闭 / 待检查 / 待生效` 小胶囊或文字 + 状态点；颜色语义固定。
7. **PendingBanner**：warningContainer 弱底，左侧 `schedule` 图标，标题“配置已修改，需要重启 TIM”，说明“有 N 项配置发生变化…”，右侧/下方“查看变更 →”；仅应用内对比出差异时显示。
8. **BottomNav（5 项）**：`首页 / 功能 / 规则 / 日志 / 设置`，图标 + 10.5–11sp 标签；始终固定底部；详情页隐藏 Dock，用返回箭头。
9. **PrimaryButton / TextButton / DangerButton**：主按钮胶囊，次按钮文本，高风险确认按钮用 error 色；最小触控高度 44–48dp。
10. **RuleRow**：域名（等宽）+ 目标应用/包名 + 已安装/未安装状态 + 编辑/删除菜单；默认浏览器作为固定行。
11. **LogEventRow**：时间（等宽、次要）+ 级别点 + tag + 消息；可展开堆栈；MISS/ERROR 用错误色。
12. **Dialog / BottomSheet**：简单确认用系统 AlertDialog；选择/编辑用底部 Sheet（规则编辑、预设预览、备份选择）。
13. **EmptyState**：简洁图标 + 一句原因 + 一个动作；不写空洞鼓励语。

## 9. 五页导航与页面骨架

- 底部五栏：**首页 / 功能 / 规则 / 日志 / 设置**；单 Activity + 页面容器 + 自定义返回栈（详情页全屏覆盖，隐藏 Dock）。
- 全局状态由 `Ui2Store` / `FeatureRegistry` / `DiagnosticsStore` 驱动；页面只订阅数据，不各自维护一份开关列表。
- 页面切换不重建整棵树（除外观风格切换外）；搜索输入防抖 150–200ms。

| 页面 | 核心问题 | 主数据源 |
|---|---|---|
| 首页 | 三秒内知道：模块是否正常、TIM 是否识别、哪些功能启用、是否有异常/新版本/待重启 | 诊断心跳、Hook 报告、registry、更新状态、appliedSnapshot 差异 |
| 功能 | 按分类和搜索找到功能、看状态、进详情调开关 | FeatureRegistry + prefs |
| 规则 | 管理链接路由：默认策略、应用规则、自定义域名规则、测试 URL | linkPkgBili / linkPkgXhs / linkOpenRules + RuleEngine |
| 日志 | 查看真实初始化/成功/MISS/异常/配置变更，检查 Hook 健康度、一键诊断 | DiagnosticsStore + ChangeLog |
| 设置 | 外观/更新策略/备份恢复/更新日志/关于 | prefs + GitHubUpdater + BackupManager |

## 10. 可访问性与健壮性

- 文本对比度：正文 ≥ 4.5:1；次要说明 ≥ 3:1（小字号时提升到 4.5:1）。
- 触控目标 ≥ 48dp（Switch 行整行可点或 Switch 自身可点区域 ≥ 48dp）；相邻可点项间距 ≥ 8dp。
- 所有 ImageView 图标在有语义处提供 `contentDescription`；装饰图形 `importantForAccessibility=no`。
- 不依赖颜色传达状态：颜色 + 文案/图标至少两种编码。
- 适配 `fontScale` 最大 1.3 倍不裁切关键文本；横屏/折叠屏内容最大宽度 640dp；底部导航与系统手势条保持安全边距。
- 无网络时更新状态显示“无法连接 GitHub”，不阻塞首页其他内容；所有 Hook 列表与配置本地可用。
- 数据库/日志不含账号、Cookie、票据、设备标识；备份不含运行态诊断数据。

## 11. 与 v4.1.1 的关系

- 保留：Kotlin、原生 View、零 Compose/AndroidX、现有 41 个配置 key、33 个 Hook 实现、链接规则存储、GitHub 更新器、icon、许可与归属。
- 替换：单页长列表设置面板 → 五栏导航 + 五页信息架构；大彩色 Hero → 紧凑 Control Center；设置行技术说明 → 功能详情页；系统设置与功能开关混排 → 彻底分离。
- 外观偏好：`uiStyle`（`miuix` / `material`）保留；新增 `colorMode`、`monet`、`themeSeed` 规划；旧 `uiStyle=miuix` 原样兼容。
- 版本：完整 UI 2.0 交付为 **5.0 / versionCode 30**；修复走 5.0.x。
