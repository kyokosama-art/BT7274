# TIM 4.1.0.4050 × QQ 9.5.0.44475 逆向对比报告

> 样本：`tim_4.1.0.4050 (1).apk`（147 MB，24 dex，226 MB） / `9.5.0.44475_2d0c2ae3da7f5e18.apk`（390 MB，42 dex，451 MB）
> 工具：自建离线 dex 解析器（`scripts/dexlib.py` + `scripts/dexq.py`），无壳、明文 dex。
> 结论先行：**TIM 与 QQ 同源 NT 底座，功能围栏由三处决定 —— QUA 版本串、AppID、`isTimApp` 本地判定。**

---

## 1. 身份指纹对比（磁盘实证）

| 项 | TIM 4.1.0.4050 | QQ 9.5.0.44475 | 证据位置 |
|---|---|---|---|
| QUA | `V1_AND_SQ_9.0.95_4050_TIM_D` | `V1_AND_SQ_9.5.0_17430_YYB_D` | `classes.dex` → `Lcooperation/qzone/QUA;->getQUA3()` 字符串常量 |
| 主 AppID | `537298353` (`AppSetting->f`) | `537413087` (`AppSetting->e`) | `AppSetting.<clinit>` 的 `const` |
| 备 AppID | `537241756` (`AppSetting->g`) | `537412548` (`AppSetting->f`) | 同上（平板/HD 分支） |
| buildNum | `4050` | `44475` | `AppSetting.<clinit>` 字符串 |
| versionName | `4.1.0` / `V 4.1.0.` | `9.5.0` / `V 9.5.0.44475` | 同上 |
| 发布串 | `release/4.1.0_FaBu`, `2025-05-23` | `release/9.5.0_FaBu`, `2026-12-17` | 同上 |
| 签名/校验串 | `9A10EA44670CFD7A` / `4D711148F86B004F` | `206E58CE89D3F669` / `9CD629F4CF0BB3A7` | 同上 |
| 网络 AppID 来源 | `AppSetting->f()I` | `AppSetting->e()I` | `BaseApplicationImpl->getAppId()` 调用 |

**关键判断**：两包的 QUA 前缀同为 `V1_AND_SQ_`，TIM 只是把版本段写成 QQ 家族的 `9.0.95`、渠道写成 `TIM`、build 写成 `4050`。
服务端的"请使用最新版 QQ"降级判定几乎只看 **QUA 版本段 + build**，因此**不必动 AppID**即可越过版本墙 —— 这是"局部伪装"的安全基础。

---

## 2. 身份传递链（可 Hook 点）

```
[NT 内核] InitLoginConfig{ appid, qua, guid, bid }   ← 一次装配，交给 native
     ↑  Lcom/tencent/qqnt/kernel/api/impl/LoginServiceImpl;-><clinit>()V
         ├─ BaseApplication.getContext().getAppId():I   → AppSetting.f()   → 537298353
         └─ BaseApplication.getContext().getQua():String → QUA.getQUA3()   → V1_AND_SQ_9.0.95_4050_TIM_D

[经典层] BaseApplicationImpl.getQua()  → cooperation.qzone.QUA.getQUA3()
         BaseApplicationImpl.getAppId() → com.tencent.common.config.AppSetting.f()
```

- `Lcom/tencent/common/app/BaseApplicationImpl;->getQua()Ljava/lang/String;`（TIM `classes.dex` code=2185064）实现体只有一句 `invoke-static Lcooperation/qzone/QUA;->getQUA3()`。
- `Lcooperation/qzone/QUA;->getCoreInQua()` 对 QUA 做 `substring(3,25)`，供空间/图片域名使用，需一并伪装。
- `LoginServiceImpl.<clinit>` 在启动时把 qua/appid 灌进 native，**Hook 必须早于该类初始化**（在 `Application` 阶段安装即可）。

---

## 3. 本地功能围栏（TIM 判定点）

| 位置 | 实现 | 影响 |
|---|---|---|
| `Lcom/tencent/qqmini/sdk/utils/QUAUtil;->isTimApp()Z` | `"tim".equals(MiniAppProxy.getAppName())` | 小程序 SDK 走 TIM 分支 → 组件残缺 |
| `Lcom/tencent/qqmini/sdk/launcher/core/proxy/MiniAppProxy;->getAppName()Ljava/lang/String;` | 返回 `"tim"` | 同上，上游源头 |
| `Lcom/tencent/common/config/AppSetting;->f()I` | 返回 TIM AppID | 所有以 AppID 判身份的本地分支 |
| QQ 独有 `Lcom/tencent/mobileqq/ark/api/impl/ArkConfigImpl;->isArkSupport()Z` | TIM **无此方法**（字符串表已证实不存在） | Ark 卡能力判定在 TIM 中缺位 |

代码层面 TIM **并非**删掉了频道/小程序：`Lcom/tencent/guild/**` 共 **2514 个类**、`Lcom/tencent/ark/open/ArkAppConfigMgr`、`Lcom/tencent/mobileqq/guild/guildtab/IGuildUserService` 均在包内。
→ 频道、Ark 容器具备"本地解锁"的物理条件；只有 QQ 独有的 *impl*（如 `GuildUserServiceImpl`、`GuildUtilApiImpl`）缺失，这部分靠浏览器兜底。

---

## 4. 消息撤回（NT + 经典层双实证，源码级）

上一轮已用 Jadx 反编译出下列类（`work/tim/out/code/`），撤回链有两条并行、都已挂点：

| 层 | 符号 | 证据 | Hook 用法 |
|---|---|---|---|
| 经典层汇合点 | `com.tencent.imcore.message.QQMessageFacade.S1(ArrayList<RevokeMsgInfo>, boolean)` | 反编译源码：`G(i2).j(arrayList, z)` 即真正应用撤回 | `before` 里遍历 list 改写灰条字段，必要时 `param.result = null` 阻断整条撤回 |
| 撤回参数对象 | `com.tencent.mobileqq.revokemsg.RevokeMsgInfo`：`f117929f`=frienduin、`f117931h`=msguid、`t`=showGrayTips、`u`=wordingId、`v`=grayTipsWording | `toString()` / Parcel 读写逐字段可见 | 反射 `setObjectField(o,"v","对方尝试撤回此消息")`、`setBooleanField(o,"t",true)` |
| AIO 灰条组件 | `com.tencent.mobileqq.aio.msglist.holder.component.graptips.revoke.RevokeGrayTipsComponent` + `RevokeGrayTipsUIState$SetRevokeText` + `I2(...)` | 反编译源码 | 兜底：灰条渲染入口，如需精确改文案可再挂 `I2` |
| NT 通知 | `onMsgRecall(ILjava/lang/String;J)V`（`MsgService$b`、`MsgService$getListener$1`、`com.tencent.qqnt.msg.h` 等实现） | dex 索引 | 仅做即时感知/日志 |
| 原生删除 | `MsgServiceImpl.deleteRecallMsg` / `deleteRecallMsgForLocal`；`IKernelMsgService$CppProxy.recallMsg` / `reeditRecallMsg` / `getRecallMsgsByMsgId` | dex 索引 | 参考：native 先写库再回调 Java，所以要在**读取面**恢复 |
| 消息模型 | `com.tencent.qqnt.kernel.nativeinterface.MsgRecord`：字段 `msgType` `elements` `msgId` `peerUid` `chatType`、`subMsgType`；getter 齐全 | dex 索引 | `getElements()` after 快照/回填；存档键 `msgId` |

**为什么必须在读取面恢复**：native 在回调 Java 前已改写 DB，`onMsgRecall` 只能"事后恢复"。模块以 `msgId` 为键缓存首次见到的 `elements`，同 msgId 条数变化即回填，不依赖 `msgType` 的撤回常量（该常量由运行日志 `recall:` 行校准）。

**灰条文案**：`"撤回了一条消息"` 在两包 dex 字符串表中均不存在 —— 来自 `RevokeMsgInfo.v`（服务端下发的 wording）或资源串。所以两处都改：`QQMessageFacade.S1` 里改写 `RevokeMsgInfo.v`，`Resources.getString` 兜底改写任何含"撤回"的短串。

---

## 4b. 消息撤回（原始 dex 索引，保留备查）

| 环节 | 符号 | dex |
|---|---|---|
| 内核 → Java 通知 | `onMsgRecall(ILjava/lang/String;J)V`，实现者含 `MsgService$b`、`MsgService$getListener$1`、`Lcom/tencent/qqnt/msg/h` | 多 dex |
| 删除接口 | `Lcom/tencent/qqnt/msg/api/impl/MsgServiceImpl;->deleteRecallMsg(...)` / `deleteRecallMsgForLocal(...)` | classes16 等 |
| 内核代理 | `IKernelMsgService$CppProxy;->recallMsg` / `reeditRecallMsg` / `getRecallMsgsByMsgId` | classes16 |
| 消息模型 | `Lcom/tencent/qqnt/kernel/nativeinterface/MsgRecord`：字段 `msgType` `elements` `msgId` `peerUid` `chatType`；getter 全部存在（`getMsgType()I` code=6412368） | classes16 |

**要点**：native 在回调前已改写 DB，因此 `onMsgRecall` 只能"事后恢复"，不能"阻止删除"。
恢复策略：以 `MsgRecord` 为唯一读写面 —— 收消息时缓存 `msgId → elements`，撤回后把被替换的 `elements` 顶回去。

撤回提示文案 `"撤回了一条消息"` 在**两个 APK 的 dex 字符串表中均不存在** → 属于资源/服务端文案，改用 `Resources.getString()` 层改写即可做到"克制的灰色小字"。

---

## 4c. 归档任务已实现并复核的两项（已并入 BT7274）

从归档会话 `~/.dsh/sessions/…-69fbf837…`（TIMWebViewCompat 模块）恢复的实现，并已在本次 TIM 4.1.0.4050 的 dex 中逐一复核存在：

| 功能 | 归档实现 | 本次复核（dex 实证） |
|---|---|---|
| Ark 卡片点击白名单 | `installArkClickBypass`：hook `…aio.msglist.holder.component.ark.d#a(String,String)` 恒返回 true | `classes9.dex`：`ark/d->a(Ljava/lang/String;Ljava/lang/String;)Z` 存在；类内日志串含 `ArkConfigModel`、`updateTimArkClickWhiteList`、`tim_ark_msg_valid_config`、`white_list` |
| 年度报告 / H5 解禁 | `installUaSanitizer`：hook `…webview.swift.startup.step.UAStep$a#a()` after，正则 `\s+(?:MIT\|TIM)[/_][^\s]*` 去标记 | `classes14.dex`：`UAStep$a->a()Ljava/lang/String;` 存在；字符串池含 ` MIT/`、` MIT/AND_`、`QQ/`、`AppId/`、`Pixel/` |

归档实机结论：UA 去掉 `MIT/4.1.0 MIT/AND_4.1.0` 后，`ti.qq.com/qq-act/year2026/` 从"TIM 版本暂不支持"越过拦截进入报告页；`:tool`（WebView 渲染进程）也必须挂 UA Hook。

---

## 5. 剩余待确认项（下一步只需补这一条）

Ark/空间"请使用最新版QQ"的**客户端判断**不存在（文案不在 dex），已判定为**服务端下发拦截**，只能靠 QUA 伪装解除 —— 此项无需再挖。

唯一待运行时校准的常量：`MsgRecord.msgType` 的"已撤回"取值。模块内置日志会把收到消息前后的 `msgType` 打印出来，撤一次即可读到（一般为 `5` 类灰条类型）。代码已按"内容被替换即恢复"的差异检测实现，不依赖该常量的先验值。
