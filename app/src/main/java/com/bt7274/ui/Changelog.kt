package com.bt7274.ui

/** 应用内更新日志：更新后首次打开 BT7274 面板时弹窗展示当前版本说明。 */
object Changelog {
    data class Entry(val versionCode: Long, val versionName: String, val title: String, val body: String)

    val entries: List<Entry> = listOf(
        Entry(
            39L, "5.3.0", "Flagship Evolution 正式版：Android 17 修复、TDesign 图标与运行时增强",
            """
            • 修复 Android 17 / LSPosed 新管理器偏好重定向：TIM 启动时先通过已认证 ConfigProvider 同步完整布尔快照，再按真实配置安装 Hook
            • TDesign Icons 全面替换应用内图标：未选中使用 outline 描边、选中使用 filled 填充；底部导航与 Miuix/Material 双风格同步适配
            • 精确未读数量在 Android 17 真机通过；NoSeq 用户已自行验证真实 sendStatus==3 场景；新增默认关闭的 D-07「强制系统 Emoji」原型
            • Hook Runtime / TIM 兼容引擎 / 安全 Updater / 配置依赖与冲突管理文档与测试基线；当前 99 项 JVM 测试、Lint 0 error
            • 版本 5.3.0（versionCode 39）；更新后请强制停止并重启 TIM
            """.trimIndent()
        ),
        Entry(
            38L, "5.2.0", "UI 2.0 优化版：首页/导航、功能、规则、诊断、设置精修",
            """
            • 首页：压缩全局品牌区/标题/TIM 目标卡；配置与运行状态分行显示；概览标题/摘要优雅截断；底部五栏 Dock 减重，统一图标 22dp/选中 primaryContainer 胶囊；显式 Insets 与 36dp 滚动底部留白
            • 功能：分类计数明确为「N 个模块（M 个已启用）」；列表行 48dp 触控；风险文字胶囊「高风险/中风险」；详情补 key/当前值/默认值；运行状态改为真实遥测（不再固定「待检查」），显示 INSTALLED 次数/进程/appliedSnapshot
            • 规则：自定义规则支持停用/启用（# 注释行保存，完全兼容原 linkOpenRules，RuleEngine 忽略 # 行）；显示优先级/行号/启停状态/安装状态；删除需二次确认；编辑停用规则保持停用
            • 诊断：事件搜索框、SKIPPED 跳过筛选与健康度语义（不计异常）、事件行显示进程、清空日志确认（保留独立变更历史/appliedSnapshot）、复制聚合诊断报告（不含敏感数据）
            • 设置：Monet 开启时主色调行明确禁用并提示自定义色板暂不生效，关闭后启用并恢复色板选择；精简风格/Monet 说明
            • 工程：补齐 app/libs xposed-api-stub 使 Gradle assembleRelease 可构建；版本 5.2.0（versionCode 38）；Hook/配置 key/默认值/RuleEngine/备份/遥测核心未改
            """.trimIndent()
        ),
        Entry(
            37L, "5.1.2", "二级页返回键居中 + 组件对齐审查",
            """
            • 修复二级页面（功能详情、群接龙）返回键图标贴在圆形遮罩左上角的问题：backButton 改用 FrameLayout.LayoutParams(22dp, 22dp, Gravity.CENTER) 显式居中；旧版图标偏移约 11dp
            • iconTile 同步改为显式 FrameLayout.LayoutParams + Gravity.CENTER，不再依赖 FrameLayout 对 LinearLayout.LayoutParams 的隐式转换
            • 审查全部 FrameLayout 子项、圆形/胶囊按钮、标签、底部 Dock 与悬浮 Dock：按钮文字统一 Gravity.CENTER；纯文字 pill 使用 wrap_content；页面风格选择卡补 Gravity.CENTER_VERTICAL
            • 保留 5.1.1：QQ 原生群接龙 TeamUp 入口（填 TIM 群号调起 mqqapi://group/group_teamup）、Coolapk 等自定义域名跳转修复（ConfigProvider.resolve 显式组件启动）、Dock 标签居中、周期心跳、独立变更历史、appliedSnapshot、图标修复
            • 版本 5.1.2（versionCode 37）；更新后请强制停止并重启 TIM
            """.trimIndent()
        ),
        Entry(
            36L, "5.1.1", "原生群接龙（QQ TeamUp）+ 酷安等自定义域名跳转修复",
            """
            • 群接龙改为对接 QQ 原生实现：QQ 中「群接龙」内部名 TeamUp（com.tencent.mobileqq.troop.teamup；Kernel applyTeamUp/getTeamUpList/getTeamUpDetail/postTeamUp 等）；TIM 4.1.0 保留了 TeamUp 页面、Kernel 接口与 mqqapi://group/group_teamup JumpAction，但没放入口
            • 「群接龙」页新增原生入口：填 TIM 群号后调起 TIM 内置 TeamUp 发布页（page_name=publish）或本群接龙列表（page_name=list）；原文本接龙保留为备用
            • 修复 coolapk.com → com.coolapk.market 不跳转：改由拥有 QUERY_ALL_PACKAGES 的模块 App 进程通过 ConfigProvider.resolve 解析目标包/深链/主 Activity，再以显式组件 Intent 启动（TIM 进程对酷安等仅声明 http 链接的包不可见）
            • 保留 Dock 标签居中、周期心跳、独立变更历史、appliedSnapshot、图标修复等 5.0.0 全部内容；版本 5.1.1（versionCode 36）
            """.trimIndent()
        ),
        Entry(
            35L, "5.1.0", "群接龙工具 + 自定义域名跳转修复",
            """
            • 新增「群接龙」工具：首页快捷操作进入；填写标题与成员/项目（每行一条），自动生成带编号的文本接龙草稿并实时预览；支持复制到剪贴板、发送到 TIM（系统分享选择群）、清空草稿；草稿本机保存
            • 修复自定义域名规则不能跳转酷安等第三方 APP：改为由模块 App 进程（拥有 QUERY_ALL_PACKAGES）解析目标 Activity，再以显式组件 Intent 启动；TIM 进程本身没有该权限，旧逻辑对 com.coolapk.market 这类仅声明 http 链接的包不可见，会误判未安装/无启动入口并留在 TIM 浏览器
            • 解析结果仍优先深链（ACTION_VIEW + data），其次 APP 主界面；Provider 不可用时回退旧本地解析；规则匹配仍由共享 RuleEngine 完成
            • 修复底部 Dock 文字与图标居中对齐（标签 WRAP_CONTENT + Gravity.CENTER）
            • 周期心跳（每 60 秒）+ 独立持久化配置变更历史（最近 100 条）+ 遥测投递失败重试
            • 版本 5.1.0（versionCode 35）；更新后请强制停止并重启 TIM 加载新模块
            """.trimIndent()
        ),
        Entry(
            34L, "5.0.0", "BT7274 5.0.0 正式版",
            """
            🎉 UI 2.0 正式版：首页、功能、规则、日志、设置五个一级页面全部完成
            • 周期心跳：TIM 进程启动后每 60 秒上报一次心跳；首页/诊断将超过 150 秒未更新视为“心跳超时/待检查”
            • 配置变更历史独立持久化：最近 100 条，不再与 300 条遥测事件共用环形缓冲；日志「配置变更」筛选使用独立历史
            • 修复底部 Dock 文字对齐：文字 TextView 改为 WRAP_CONTENT + Gravity.CENTER，与图标中心线对齐（之前填满整栏导致文字靠左）
            • 保留 Stage 6：appliedSnapshot 待重启横幅、真实配置生效诊断、Hook 健康度按已加载快照、图标方块修复（删除 SVG 透明边界框误填充）
            • 保留 Stage 5：Miuix/Material、浅色/深色/跟随系统、Monet、品牌青绿/预设色/自定义 Hex、备份导出/导入预览/风险确认、配置预设、更新日志与关于
            • 保留 Stage 4：共享 RuleEngine、规则管理/URL 测试、Hook 遥测、Hook 健康度、一键诊断；Stage 3：控制中心、功能搜索/7 分类/详情、风险与依赖确认
            • 版本 5.0.0（versionCode 34），kyokosama 签名；更新后请强制停止并重启 TIM 以加载正式版模块与快照/心跳
            """.trimIndent()
        ),
        Entry(
            33L, "5.0.0-stage6", "UI 2.0 Stage 6：待重启快照、变更记录与图标修复",
            """
            • 修复全部矢量图标显示成方块的问题：抓取 Material SVG 时误把 fill="none" 的 24×24 透明边界框填成白色，现已从 24 个 drawable 中删除该路径
            • TIM 进程启动读取配置后上报 appliedSnapshot（41 项布尔值快照），面板据此计算“已保存值 vs TIM 已加载值”的真实差异
            • 首页新增条件“配置已修改，需要重启 TIM”横幅：仅当快照存在差异时显示，列出数量与变化项，点击跳到变更记录
            • 配置变更记录：详情开关 / 功能列表直控 / 规则编辑 / 预设 / 导入 的修改写入事件日志（时间、项目、旧值→新值、来源 ui/preset/import）
            • 日志新增「配置变更」筛选；配置生效诊断从待检查改为真实判断（一致 PASS / 有差异 WARN / 未收到快照 INCONCLUSIVE）
            • 遥测版本 5.0.0-stage6（versionCode 33）；更新后需重启 TIM 让新快照/遥测版本生效
            """.trimIndent()
        ),
        Entry(
            32L, "5.0.0-stage5", "UI 2.0 Stage 5：设置、主题与备份",
            """
            • 设置页重做：外观 / 主题与动态取色 / 软件更新 / 数据与备份 / 配置预设 / 关于，一页完整管理
            • 真实主题引擎：Miuix（默认）与 Material 3 Expressive 可选；Miuix 中性留白，Material 更强 tonal 表面；切换立即重建界面
            • 颜色模式：跟随系统 / 浅色 / 深色；Monet 动态取色开关；主色调支持跟随壁纸、品牌青绿、冰川蓝、紫罗兰、琥珀橙、玫瑰红与自定义 #RRGGBB
            • 配置备份/恢复（schema=1）：导出 41 个开关、3 项链接规则、外观与自动更新策略为 JSON；不含账号、设备标识、诊断遥测/心跳、lastRunVersionCode 或运行态文件
            • 导入预览差异（开关/规则/外观/更新策略变更、未知 key 与类型错误）；HIGH/MEDIUM 警告项开启需再次明确确认；布尔开关重启 TIM 生效，链接规则即时生效
            • 配置预设：极简（18 项）/ 日常推荐（38 项）/ 完整增强（MEDIUM 项需二次确认；HIGH 项永不自动开启）；只改布尔开关，不改规则/外观/更新
            • 更新页保留自动更新与检测按钮；新增更新日志查看、关于与开源许可说明
            • 主题/版本：5.0.0-stage5（versionCode 32）；遥测模块版本同步更新，更新后需重启 TIM 让遥测识别新版本
            """.trimIndent()
        ),
        Entry(
            31L, "5.0.0-stage4", "UI 2.0 Stage 4：规则中心与运行诊断",
            """
            • 新增共享 RuleEngine：规则中心、URL 测试器与 TIM 内 LinkRouter 使用同一匹配/校验逻辑（自定义规则优先 → 内置 B 站 → 内置小红书 → 浏览器）
            • 规则中心高级页面：默认处理方式、哔哩哔哩/小红书应用规则卡（目标包名、匹配域名、真实已安装状态）、编辑/清除弹窗与包名格式校验
            • 自定义 domain=package 规则：添加、编辑、删除、重复域名检测、非法行原因列表；保持原 linkOpenRules 多行格式与注释
            • URL 测试器：输入链接显示命中来源/行号、匹配域名与 host、目标包名及安装状态、最终动作（深链 / 打开主界面 / 浏览器兜底）
            • 运行遥测接入：HookEntry 进程心跳 + Hook 安装 INSTALLED/MISS/ERROR 上报 + 初始化/事件日志，经 ConfigProvider 跨进程落盘（最多 300 条）
            • 运行诊断高级页面：心跳摘要、一键诊断（TIM 版本/模块注册表/心跳/Hook 健康/规则校验/配置生效说明）、33 个 Hook 健康度列表与详情、事件筛选/详情/清空
            • 首页同步真实遥测：Hook 运行状态显示 待检查/已连接/已上报/有异常，最近动态显示真实心跳与事件，不再只是空状态
            • 修复 TIM 版本识别：versionName 4.1.0 + versionCode 4050 均视为目标版本
            """.trimIndent()
        ),
        Entry(
            30L, "5.0.0-stage3", "UI 2.0 Stage 3：首页与功能中心",
            """
            • 新增 FeatureRegistry：33 个 Hook 模块 / 41 个配置项的唯一数据源（7 大分类、默认值、风险、依赖、生效方式）
            • 首页 Control Center 重做：目标应用状态（真实读取已安装 TIM 版本）、33/41/待检查 三格指标、运行概览、快捷操作、最近动态（诚实的空状态）、软件更新入口
            • 功能中心重做：搜索框支持名称/说明/key/机制关键词，7 分类筛选 chips，按分类分组卡片
            • 功能列表：单开关模块行尾直接切换；多开关/规则/风险模块显示状态 + chevron 进入详情
            • 新增功能详情页：功能说明、父/子开关与依赖置灰、风险与兼容性卡、工作机制（Hook 类/作用进程/日志标签）、生效方式、运行状态（待检查，不推断）
            • 高风险/副作用项开启前二次确认；关闭总开关时提示将停用子项且保留子项已保存值
            • 底部导航更新为悬浮 Dock：首页 / 功能 / 规则 / 日志 / 设置
            """.trimIndent()
        ),
        Entry(
            29L, "4.1.1", "界面质感修复",
            """
            • 用真正的 Material 图标矢量替换全部汉字字形方块（刷新 / 盾牌 / 链接 / 聊天 / 调节 / 群组 / 实验 / 信息 / 箭头 / 对勾 / 调色盘）
            • 设置行去掉每行重复的图标方块，改为小色点 + 标题/说明，界面更干净
            • Miuix Hero 改用 accent2 派生的 secondaryContainer 软色 + 官方 check_circle 大图标；Material Hero 去掉渐变改为纯 primary + 装饰环
            • Miuix 更新卡图标改为圆形图标块；底部 Dock 改用图标 + 标签（刷新 / 顶部 / 关于）
            • 修复浅色主题 primary 色调（改用 accent1_600），提升文字对比度
            """.trimIndent()
        ),
        Entry(
            28L, "4.1", "页面风格自选 + 更新日志",
            """
            • 新增「页面风格」选择：Miuix / Material 两套完整界面风格，点选后立即重载切换
            • Miuix：清爽留白、软色调 Hero 卡 + 大号对勾装饰、干净的 AppCard 分组列表、Miuix 底部 Dock
            • Material：Material 3 Expressive，动态取色 Hero 状态卡 + 装饰环、Tonal 更新卡、图标块 Segmented 列表、悬浮玻璃 Dock
            • 两种风格都支持浅色/深色自动切换与 Monet 动态取色（旧系统回退粉色 seed #FF9CA8）
            • 更新后首次打开面板自动弹出本更新日志；看过一次后同一版本不再重复弹出
            • 已有 41 项开关、链接跳转 APP、GitHub 检测/自动更新功能全部保留
            """.trimIndent()
        ),
        Entry(
            27L, "4.0", "全新设置面板",
            """
            • 设置面板重做为 Material 3 Expressive 风格：动态取色 Hero 状态卡、Tonal 更新卡、分段分组列表、悬浮 Dock
            • 41 项开关重新归组为：身份与伪装 / 卡片与链接 / 消息与防撤回 / 界面与清爽 / 群组与头衔 / 实验与调试
            • 新增「关于」弹窗与快捷 Dock（检测更新 / 回到顶部 / 关于）
            """.trimIndent()
        ),
        Entry(
            26L, "3.4.1", "链接跳转 APP 修复",
            """
            • 识别 TIM 文本链接实际启动的 QQBrowserActivity / QQBrowserDelegationActivity 显式 Intent
            • 新增只读 ConfigProvider，TIM 进程可跨进程读取面板里填写的第三方 B 站 / 小红书国际版包名
            • 点击 b23.tv 等链接可直接深链进配置 APP；支持额外 domain=package 规则
            """.trimIndent()
        ),
        Entry(
            24L, "3.3", "B 站分享卡片链接",
            """
            • 小程序卡片转换提前到 MsgListUtil.f（AIOMsgItem 构造前），修复二次刷新出现“该消息类型暂不支持查看”
            • 裸首页链接（如 https://www.bilibili.com）照常转文本链接，真实内容链接（b23.tv 等）继续转换
            """.trimIndent()
        ),
        Entry(
            21L, "3.0", "防撤回升级 + 小程序修复",
            """
            • 防撤回改为 MSF onMsfPush 推送层拦截：识别群撤回 732/17 与 C2C 召回 528/138，命中直接丢弃推送
            • 小程序文本元素补全 elementType=1
            """.trimIndent()
        )
    )

    fun forVersionCode(code: Long): Entry? = entries.firstOrNull { it.versionCode == code }
}
