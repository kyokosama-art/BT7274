# Feature Registry 目录（草案，v5.0 UI 2.0）
> 由 `scripts/gen_ui2_registry_draft.py` 从 v4.1.1 源码审计生成，机器可读版本见 `feature-registry.draft.json`。
- Hook 模块：**33**
- 布尔开关：**41**（默认开启 38 / 默认关闭 3）
- 链接规则字符串配置：**3**
- 独立配置项：debugLog（不绑定 Hook）

## 1. 分类总览
| 分类 | 图标 | Hook 模块数 | 开关数 | 范围 |
|---|---|---:|---:|---|
| 身份与解锁 | `ic_shield` | 2 | 6 | QUA、AppID、小程序 SDK 与本地灰度解锁 |
| 消息增强 | `ic_chat` | 6 | 9 | 防撤回、左滑回复、闪照、输入框、禁言时间 |
| 卡片与链接 | `ic_link` | 6 | 6 | Ark、WebView UA、卡片兜底、小程序转链接、链接路由 |
| 界面净化 | `ic_tune` | 10 | 10 | 入口、广告、横幅、未读数、透明背景、关系标识 |
| 群组增强 | `ic_groups` | 3 | 3 | 入群时间、@ 排序、群头衔/成员等级 |
| 发送与分享 | `ic_send` | 3 | 3 | 原图、选图限制、转发限制 |
| 系统与隐私 | `ic_science` | 3 | 4 | 升级弹窗、崩溃上报、环境检测、调试日志 |
| **合计** | | **33** | **41** | |

## 2. 33 个 Hook 模块 → 41 个开关映射

### 身份与解锁 `ic_shield`（2 个模块，6 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `identity` | IdentityHook | 身份伪装 | `identity`(开)<br>`spoofQua`(开)<br>`spoofAppId`(关, HIGH)<br>`spoofOnlyOutsideAuth`(开) | HIGH | main / :MSF / :peak / :openSdk / :qzone / :qzonevideo / :mini* / :tool / :plugins | TIM_RESTART |
| `feature_unlock` | FeatureUnlockHook | 小程序 SDK 解锁 | `featureUnlock`(开)<br>`unlockMiniApp`(开) | LOW | main / :mini* / :tool / :plugins | TIM_RESTART |

### 消息增强 `ic_chat`（6 个模块，9 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `anti_recall` | AntiRecallHook | 消息防撤回 | `antiRecall`(开)<br>`keepRecallContent`(开)<br>`blockLegacyRevoke`(开)<br>`recallTipRewrite`(开) | LOW | main / :MSF / :peak / :openSdk | TIM_RESTART |
| `left_slip` | UnlockLeftSlipHook | 左滑回复 | `unlockLeftSlip`(开) | LOW | main | TIM_RESTART |
| `flash_pic` | FlashPicHook | 闪照以图片方式打开 | `flashPicAsImage`(开) | LOW | main | TIM_RESTART |
| `gag_time` | ShowAccurateGaggedTimeHook | 禁言剩余时间精确到秒 | `accurateGagTime`(开) | LOW | main | TIM_RESTART |
| `input_hint` | ChatInputHintHook | 输入框提示文字 | `chatInputHint`(开) | LOW | main | TIM_RESTART |
| `swipe_vibrate` | DisableLeftSwipeVibrateHook | 禁用左滑回复震动 | `disableLeftSwipeVibrate`(开) | LOW | main | TIM_RESTART |

### 卡片与链接 `ic_link`（6 个模块，6 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `webview_ua` | YearReportHook | 年度报告 / H5 解禁 | `fixWebViewUa`(开) | LOW | 所有进程尝试安装（类不存在时静默 MISS） | TIM_RESTART |
| `ark_click` | ArkClickHook | Ark 卡片点击放行 | `arkClickBypass`(开) | LOW | 所有进程尝试安装（主进程必有目标类） | TIM_RESTART |
| `card_fallback` | CardFallbackHook | 卡片外链兜底 | `cardFallback`(开) | LOW | main / :qzone / :qzonevideo | TIM_RESTART |
| `miniapp` | MiniAppHook | 小程序分享卡转链接 | `miniAppToLink`(开)<br>`miniAppBrowser`(开) | LOW | main | TIM_RESTART |
| `no_applet` | NoAppletHook | 分享跳转改文本 | `noApplet`(开) | LOW | main | TIM_RESTART |
| `link_jump` | LinkJumpHook | 链接跳转 APP | —（规则驱动，无布尔开关） | LOW | main | IMMEDIATE |

### 界面净化 `ic_tune`（10 个模块，10 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `tim_entry` | TimEntryHook | TIM「我」页 BT7274 入口 | `timMineEntry`(开) | LOW | main | TIM_RESTART |
| `profile_selectable` | TimProfileSelectableHook | 资料卡文字可选中 | `profileSelectable`(开) | LOW | main | TIM_RESTART |
| `hide_tab_unread` | HideFrameTabUnreadHook | 隐藏底栏未读数 | `hideTabUnread`(开) | LOW | main | TIM_RESTART |
| `gallery_bg` | GalleryBgHook | 聊天看图透明背景 | `galleryTransparentBg`(开) | LOW | main / :peak | TIM_RESTART |
| `qzone_ad` | QZoneAdHook | 隐藏空间推荐广告 | `hideQZoneAd`(开) | LOW | main / :qzone / :qzonevideo | TIM_RESTART |
| `qzone_vip_tip` | QZoneVipTipHook | 隐藏空间 VIP 提示 | `hideQZoneVipTip`(关, MEDIUM) | MEDIUM | main / :qzone / :qzonevideo | TIM_RESTART |
| `qboss_ad` | RemoveQbossAdHook | 移除消息列表顶栏广告 | `removeQbossAd`(开) | LOW | main | TIM_RESTART |
| `qzone_banner` | HideQZoneBannerHook | 隐藏空间顶部横幅 | `hideQZoneBanner`(开) | LOW | main / :qzone / :qzonevideo | TIM_RESTART |
| `dot_one` | RemoveDotOneHook | 自动去掉 .1 文件后缀 | `removeDotOne`(开) | LOW | main | TIM_RESTART |
| `off_relationship` | OffRelationshipHook | 精简陌生人资料卡关系标识 | `offRelationship`(开) | LOW | main | TIM_RESTART |

### 群组增强 `ic_groups`（3 个模块，3 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `join_time` | FullTroopJoinTimeHook | 显示完整入群时间 | `fullTroopJoinTime`(开) | LOW | main | TIM_RESTART |
| `sort_at` | SortAtListHook | @ 列表身份优先排序 | `sortAtList`(开) | LOW | main | TIM_RESTART |
| `troop_titles` | TroopTitleUnlockHook | 群头衔 / 成员等级解锁 | `unlockTroopTitles`(开) | LOW | main | TIM_RESTART |

### 发送与分享 `ic_send`（3 个模块，3 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `original_photo` | AutoSendOriginalPhotoHook | 聊天自动发送原图 | `autoSendOriginalPhoto`(开) | LOW | main / :peak | TIM_RESTART |
| `media_limit` | RemoveSelectedMediaHook | 移除选图 20 张限制 | `removeSelectedMediaLimit`(开) | LOW | main | TIM_RESTART |
| `share_limit` | RemoveShareLimitHook | 去除转发 9 人限制 | `removeShareLimit`(开) | LOW | main | TIM_RESTART |

### 系统与隐私 `ic_science`（3 个模块，3 个开关）
| 模块 ID | Hook 类 / 入口标签 | 展示名 | 开关 key（默认值） | 风险 | 作用进程 | 生效 |
|---|---|---|---|---|---|---|
| `channel_proxy` | ChannelProxyHook | 环境检测上报拦截 | `channelProxyBlock`(关, HIGH) | HIGH | :MSF only | TIM_RESTART |
| `crash_report` | DisableCrashReportHook | 禁用崩溃日志上报 | `disableCrashReport`(开) | LOW | 所有进程 | TIM_RESTART |
| `anti_update` | AntiUpdateHook | 屏蔽 TIM 升级弹窗 | `suppressUpdateDialog`(开) | LOW | main | TIM_RESTART |
| `debug_log` | （无 Hook，仅配置） | 调试日志 | `debugLog`（开, LOW） | LOW | 模块日志 | TIM_RESTART |

> 说明：`LinkJumpHook` 在 `HookEntry` 主进程无条件安装，开关不是布尔值而是 3 个规则字符串配置，属于规则驱动模块；在功能中心显示“已配置 / 未配置”，详情跳转规则中心。

## 3. 关联与依赖
| 父项（master） | 子项 | 行为 |
|---|---|---|
| `identity` | `spoofQua`, `spoofAppId`, `spoofOnlyOutsideAuth` | 父项关闭时 IdentityHook 不安装，子项显示为“父项已关闭”并置灰；重新开启父项不自动改写子项历史值 |
| `featureUnlock` | `unlockMiniApp` | 父项关闭时 FeatureUnlockHook 不安装，子项失效并置灰 |
| `antiRecall` | `keepRecallContent`, `blockLegacyRevoke`, `recallTipRewrite` | 父项关闭时 AntiRecallHook 不安装，子项失效并置灰；关闭父项前确认“将同时停用 N 个子项” |
| `miniAppToLink` / `miniAppBrowser` | 无 | 两个开关任一为 true 都会安装 MiniAppHook；彼此独立，详情页分别说明接收侧/点击侧 |

## 4. 41 个开关目录
| key | 展示名 | 说明 | 默认 | 风险 | 警告权重 | 分类 | 归属模块 | 生效方式 |
|---|---|---|---|---|---|---|---|---|
| `spoofAppId` | AppID → QQ（高风险） | 仅在非登录调用栈把 AppID 伪装成 QQ；涉及 wtlogin 票据派生，默认关闭 | 关 | HIGH | 是 | 身份与解锁 | `identity` | TIM_RESTART |
| `spoofOnlyOutsideAuth` | AppID 仅在非登录链路生效 | 开启 spoofAppId 时，登录/鉴权调用栈保留 TIM 原生 AppID（局部伪装） | 开 | LOW | 否 | 身份与解锁 | `identity` | TIM_RESTART |
| `spoofQua` | QUA 版本串 → QQ 9.5.0 | 对外上报 V1_AND_SQ_9.5.0_17430_YYB_D；QUA 是版本串，不参与登录票据 | 开 | LOW | 否 | 身份与解锁 | `identity` | TIM_RESTART |
| `featureUnlock` | 小程序解锁总开关 | 控制 FeatureUnlockHook 是否安装；关闭后 unlockMiniApp 也失效 | 开 | LOW | 否 | 身份与解锁 | `feature_unlock` | TIM_RESTART |
| `unlockMiniApp` | 解除 SDK 的 TIM 降级分支 | QUAUtil.isTimApp() 返回 false，不再走 TIM 的残缺分支；依赖 featureUnlock | 开 | LOW | 否 | 身份与解锁 | `feature_unlock` | TIM_RESTART |
| `identity` | 身份伪装总开关 | 控制 QUA / AppID 伪装是否生效；关闭后整个 IdentityHook 不安装 | 开 | LOW | 否 | 身份与解锁 | `identity` | TIM_RESTART |
| `flashPicAsImage` | 以图片方式打开闪照 | 清除 MsgRecord.subMsgType 的 8192 闪照位，不再销毁式查看 | 开 | LOW | 否 | 消息增强 | `flash_pic` | TIM_RESTART |
| `keepRecallContent` | 保留原消息内容（回填） | 按 elements 类型序列比较并回填被撤回消息；依赖 antiRecall | 开 | LOW | 否 | 消息增强 | `anti_recall` | TIM_RESTART |
| `unlockLeftSlip` | 允许各种消息左滑回复 | ArkHelperImpl.isSupportReply 返回 true | 开 | LOW | 否 | 消息增强 | `left_slip` | TIM_RESTART |
| `recallTipRewrite` | 灰条文案改为“对方尝试撤回此消息” | 收窄到短的撤回类字符串资源；依赖 antiRecall | 开 | LOW | 否 | 消息增强 | `anti_recall` | TIM_RESTART |
| `disableLeftSwipeVibrate` | 禁用左滑回复震动 | AIOConfigImpl / AIOConfigNtImpl.canSwipeReplyVibrate → false | 开 | LOW | 否 | 消息增强 | `swipe_vibrate` | TIM_RESTART |
| `blockLegacyRevoke` | 经典层直接阻断撤回 | 在 QQMessageFacade 经典层撤回处理器前 setResult(null)；依赖 antiRecall | 开 | LOW | 否 | 消息增强 | `anti_recall` | TIM_RESTART |
| `accurateGagTime` | 被禁言剩余时间精确到秒 | TroopGagUtils.remainingTimeToStringCountDown 自定义输出 | 开 | LOW | 否 | 消息增强 | `gag_time` | TIM_RESTART |
| `chatInputHint` | 输入框提示文字 | TimAIOInputSimpleUIVBDelegate.B 后把 EditText hint 设为“输入消息…” | 开 | LOW | 否 | 消息增强 | `input_hint` | TIM_RESTART |
| `antiRecall` | 防撤回总开关 | 控制 AntiRecallHook 是否安装；关闭后下面三项防撤回子项不再生效 | 开 | LOW | 否 | 消息增强 | `anti_recall` | TIM_RESTART |
| `arkClickBypass` | Ark 卡片点击白名单绕过 | ark.d.a(appName, bizSrc) 恒为 true，让 TIM 已内置的 Ark 渲染器接手 | 开 | LOW | 否 | 卡片与链接 | `ark_click` | TIM_RESTART |
| `cardFallback` | Ark 未处理触摸时打开卡片外链 | 从 ArkMsgModel 的 meta / sourceUrl 提取 jumpUrl / qqdocurl / url 等 http(s) 链接交给系统浏览器 | 开 | LOW | 否 | 卡片与链接 | `card_fallback` | TIM_RESTART |
| `fixWebViewUa` | WebView UA 去 TIM / MIT 标记 | 去掉 UA 里的 MIT/4.1.0、MIT/AND_4.1.0，年度报告与 H5 页面正常加载 | 开 | LOW | 否 | 卡片与链接 | `webview_ua` | TIM_RESTART |
| `miniAppToLink` | 小程序分享卡转为文本链接 | 接收侧：在 AIOMsgItem 构造前把非游戏小程序卡片转成「标题 + 链接」文本，elementType=1 | 开 | LOW | 否 | 卡片与链接 | `miniapp` | TIM_RESTART |
| `noApplet` | 小程序分享转链接（发送侧） | JumpActivity 收到分享跳转时把 mqqapi://share/to_fri 的 Base64 标题/描述/链接改写为 text/plain 文本分享 | 开 | LOW | 否 | 卡片与链接 | `no_applet` | TIM_RESTART |
| `miniAppBrowser` | 点击小程序卡片直接用外部浏览器打开 | 点击侧：取 meta 里的 http(s) 链接交给外部；游戏小程序与只有 mqqapi:// 的卡片保持原样 | 开 | LOW | 否 | 卡片与链接 | `miniapp` | TIM_RESTART |
| `timMineEntry` | TIM「我」页显示 BT7274 入口 | 在二维码图标旁注入 BT7274 胶囊入口，点击打开面板 | 开 | LOW | 否 | 界面净化 | `tim_entry` | TIM_RESTART |
| `removeQbossAd` | 移除消息列表顶栏横幅广告 | VasADBannerManager + RenewalsBannerProcessor 双拦截 | 开 | LOW | 否 | 界面净化 | `qboss_ad` | TIM_RESTART |
| `offRelationship` | 精简陌生人资料卡关系标识 | ProfileInStepComponent.onDataUpdate 后隐藏 RFWCardListView 及其容器 | 开 | LOW | 否 | 界面净化 | `off_relationship` | TIM_RESTART |
| `galleryTransparentBg` | 聊天看图透明背景 | RFWLayerAnimPart.updateBackgroundAlpha 参数置 0 | 开 | LOW | 否 | 界面净化 | `gallery_bg` | TIM_RESTART |
| `removeDotOne` | 自动移除 apk 文件后的 .1 | FileElement.getFileName 读到 .1 后缀时剥掉 | 开 | LOW | 否 | 界面净化 | `dot_one` | TIM_RESTART |
| `profileSelectable` | 资料卡文字可选中 / 复制 | ProfileCellView 的 mTvProfileContent 设为可选中 | 开 | LOW | 否 | 界面净化 | `profile_selectable` | TIM_RESTART |
| `hideQZoneAd` | 隐藏 QQ 空间 / 好友动态广告 | QZoneAdFeedDataExtKt.isShowingRecommendAd 返回 true | 开 | LOW | 否 | 界面净化 | `qzone_ad` | TIM_RESTART |
| `hideTabUnread` | 隐藏底栏未读消息数 | 隐藏消息列表底栏的未读数字角标 | 开 | LOW | 否 | 界面净化 | `hide_tab_unread` | TIM_RESTART |
| `hideQZoneVipTip` | 隐藏空间 VIP 提示（副作用） | 隐藏空间头像下的 VIP 提示；副作用：右侧小眼睛动画会消失，默认关闭 | 关 | MEDIUM | 是 | 界面净化 | `qzone_vip_tip` | TIM_RESTART |
| `hideQZoneBanner` | 隐藏空间动态顶部横幅 | QZoneGuidePublishMoodBanner.h 置空 | 开 | LOW | 否 | 界面净化 | `qzone_banner` | TIM_RESTART |
| `sortAtList` | @ 列表群主 / 管理员优先排序 | 群主排最前，其次管理员、机器人、普通成员 | 开 | LOW | 否 | 群组增强 | `sort_at` | TIM_RESTART |
| `fullTroopJoinTime` | 显示完整群成员入群时间 | 群成员资料卡入群时间从“xxxx年加入该群”补全为“yyyy年MM月dd日加入该群” | 开 | LOW | 否 | 群组增强 | `join_time` | TIM_RESTART |
| `unlockTroopTitles` | 显示群成员等级 / 群头衔标识 | 放行 isAllowDisplayInAIO / isNewRealLevelGrayTroop / extDBInfo 过滤，补全空头衔并强制 AIOTroopMemberLevelBlock 绑定 | 开 | LOW | 否 | 群组增强 | `troop_titles` | TIM_RESTART |
| `removeShareLimit` | 去除转发 9 名联系人限制 | 绕过 ForwardRecentActivity.add2ForwardTargetList 的 9 人上限 | 开 | LOW | 否 | 发送与分享 | `share_limit` | TIM_RESTART |
| `removeSelectedMediaLimit` | 移除选择媒体 20 张限制 | SelectedMediaViewModel.V() 恒为 true，可选更多图片/视频 | 开 | LOW | 否 | 发送与分享 | `media_limit` | TIM_RESTART |
| `autoSendOriginalPhoto` | 聊天自动发送原图 | 半屏相册自动勾选原图，全屏相册 Config.z() 返回 true | 开 | LOW | 否 | 发送与分享 | `original_photo` | TIM_RESTART |
| `suppressUpdateDialog` | 屏蔽 TIM 升级弹窗 | 跳过 ConfigHandler 的 void(UpgradeDetailWrapper) 升级弹窗处理；副作用：TIM 不再主动提示升级 | 开 | LOW | 否 | 系统与隐私 | `anti_update` | TIM_RESTART |
| `channelProxyBlock` | 拦截 trpc.o3.* 环境检测上报（实验性） | 只在 :MSF 进程拦截；上游警告新版启用可能导致账号异常下线或冻结，默认关闭 | 关 | HIGH | 是 | 系统与隐私 | `channel_proxy` | TIM_RESTART |
| `disableCrashReport` | 禁用崩溃日志上报 | 拦截 QQCrashReportManager 崩溃上报入口，避免日志携带模块信息 | 开 | LOW | 否 | 系统与隐私 | `crash_report` | TIM_RESTART |
| `debugLog` | 输出调试日志 | 在 LSPosed 日志输出 [BT7274][D] 详细日志；当前需重启 TIM 生效（Config 在进程启动时读取） | 开 | LOW | 否 | 系统与隐私 | 独立 | TIM_RESTART |

## 5. 链接规则配置（3 个字符串）
| key | 名称 | 匹配域名 / 格式 | 生效方式 |
|---|---|---|---|
| `linkPkgBili` | 第三方哔哩哔哩包名 | bilibili.com, b23.tv, bili2233.cn, bili22.cn, bili33.cn | IMMEDIATE（点击时通过 ConfigProvider 同步，无需重启 TIM） |
| `linkPkgXhs` | 小红书国际版包名 | xiaohongshu.com, xhslink.com, xhs.cn, xiaohongshu.net | IMMEDIATE（点击时通过 ConfigProvider 同步，无需重启 TIM） |
| `linkOpenRules` | 自定义域名规则 | 每行一个 domain=package，优先于内置域名规则；# 开头为注释 | IMMEDIATE（点击时通过 ConfigProvider 同步，无需重启 TIM） |

匹配优先级：`linkOpenRules` 自定义规则 → `linkPkgBili` 内置 B 站域名 → `linkPkgXhs` 内置小红书域名；host 等于域名或为其子域名（`host.endsWith('.' + domain)`）。

## 6. 预设草案

### 极简模式（`minimal`）
- 规则：仅开启 消息增强 + 界面净化 中 defaultOn 且 LOW 风险的项；其余关闭
- 开启项（18）：`antiRecall`, `keepRecallContent`, `blockLegacyRevoke`, `recallTipRewrite`, `unlockLeftSlip`, `flashPicAsImage`, `accurateGagTime`, `chatInputHint`, `disableLeftSwipeVibrate`, `timMineEntry`, `profileSelectable`, `hideTabUnread`, `galleryTransparentBg`, `hideQZoneAd`, `removeQbossAd`, `hideQZoneBanner`, `removeDotOne`, `offRelationship`

### 日常模式（推荐）（`daily`）
- 规则：所有 defaultOn 的 LOW 风险项；默认关闭/中高风险保持关闭
- 开启项（38）：`identity`, `spoofQua`, `spoofOnlyOutsideAuth`, `featureUnlock`, `unlockMiniApp`, `antiRecall`, `keepRecallContent`, `blockLegacyRevoke`, `recallTipRewrite`, `unlockLeftSlip`, `flashPicAsImage`, `accurateGagTime`, `chatInputHint`, `disableLeftSwipeVibrate`, `fixWebViewUa`, `arkClickBypass`, `cardFallback`, `miniAppToLink`, `miniAppBrowser`, `noApplet`, `timMineEntry`, `profileSelectable`, `hideTabUnread`, `galleryTransparentBg`, `hideQZoneAd`, `removeQbossAd`, `hideQZoneBanner`, `removeDotOne`, `offRelationship`, `fullTroopJoinTime`, `sortAtList`, `unlockTroopTitles`, `autoSendOriginalPhoto`, `removeSelectedMediaLimit`, `removeShareLimit`, `suppressUpdateDialog`, `disableCrashReport`, `debugLog`

### 完整增强（`full`）
- 规则：日常模式 + 经用户二次确认后启用 MEDIUM 项；HIGH 项永不自动启用
- 开启项（38）：`identity`, `spoofQua`, `spoofOnlyOutsideAuth`, `featureUnlock`, `unlockMiniApp`, `antiRecall`, `keepRecallContent`, `blockLegacyRevoke`, `recallTipRewrite`, `unlockLeftSlip`, `flashPicAsImage`, `accurateGagTime`, `chatInputHint`, `disableLeftSwipeVibrate`, `fixWebViewUa`, `arkClickBypass`, `cardFallback`, `miniAppToLink`, `miniAppBrowser`, `noApplet`, `timMineEntry`, `profileSelectable`, `hideTabUnread`, `galleryTransparentBg`, `hideQZoneAd`, `removeQbossAd`, `hideQZoneBanner`, `removeDotOne`, `offRelationship`, `fullTroopJoinTime`, `sortAtList`, `unlockTroopTitles`, `autoSendOriginalPhoto`, `removeSelectedMediaLimit`, `removeShareLimit`, `suppressUpdateDialog`, `disableCrashReport`, `debugLog`
- 需二次确认后才开启（MEDIUM）：`hideQZoneVipTip`
- 永不自动开启（HIGH）：`spoofAppId`, `channelProxyBlock`

> 预设只修改 41 个布尔开关；不修改链接规则、外观、更新设置。应用前展示 diff 与将关闭的子项；应用后进入“待重启”统计。导入配置与预设同样不能绕过 HIGH 项确认。
