# BT7274 Flagship Evolution 阶段 G：发布流水线与更新安全设计

> **文档状态：阶段 G 设计 / 验收基线（按本文件核对的已提交基线，G1、G2、G3 均待验收）**  
> 本文只做设计与现状核对；本轮**只新增本文档**，不改源码、现有文档、测试、构建文件或工作流，不改变版本号，不签名、不发布、不执行 `git commit` / `git push`。  
> 核对日期：2026-12-28。核对时分支：`round3/engineering-excellence`，核对时 HEAD：`4198625`。  
> 当前发布版本：`5.3.0`（`versionCode 39`，以 `app/build.gradle.kts` 为准）；下文历史核对基线曾为 `5.2.0 / 38`。
> 状态用语：**已实现**＝按核对基线的代码/工作流可直接读到；**部分实现**＝只有其中一部分；**待实现**＝本文设计，该基线尚无代码；**未验证**＝没有对应执行证据；**外部待确认**＝需要用户提供或决定的外部条件。
>
> **基线边界（重要）**：本文“现状”章节仅以核对时读取的已提交基线 `4198625` 为准；之后分支/工作区中任何并行或未提交变更不纳入本文的“已实现/待实现”判定，也不代表已通过本文验收。合并前须以 review 后的实际 diff 与 Hosted Runner/设备证据更新状态表。
>
> **并行实现状态更新（2026-12-28 后续工作区；以此节覆盖第 2 章基线盘点中的“待实现”项）**：
> - 已新增 `app/src/main/java/com/bt7274/update/UpdaterSecurity.kt`（SHA-256 归一化/文件摘要/`sha256sum` 解析、HTTPS+GitHub 域名白名单、逐跳重定向解析、大小边界、locale 无关格式化、固定发布证书指纹常量），并用 `UpdaterSecurityTest` 8 项 JVM 测试覆盖（含 fixed signer 格式）。
> - 已改造 `GitHubUpdater.kt`：API/校验和请求与 APK 下载均手工限制重定向（最多 5 跳，每跳 HTTPS+白名单）、响应大小上限 2 MiB、APK 上限 100 MiB、`downloadApk` 要求 expected SHA-256 并校验、`.part` 失败清理；`checkLatest` 支持 asset `digest` 及 `SHA256SUMS`/`SHA256SUMS.txt`/`checksums.txt`/`<apk>.sha256` 附件；`validateDownloadedApk` 校验大小、SHA-256、包名、versionName、versionCode 和**固定发布证书指纹** `9ac4b32d...`（当前安装签名与下载 APK 签名都必须命中该指纹）。
> - `MainActivity` 更新流程已拒绝缺少摘要的 Release，下载/校验传入摘要，缺失或失败不进入安装器；下载/安装流程的 Android 真机验证仍**未完成**。
> - `.gitignore` 已增加 `*.jks`、`*.keystore`、`keystore.properties`；CI 新增检查拒绝被 Git 跟踪的签名密钥、`local.properties` 或 APK 文件。
> - **Hosted Runner 实证（2026-12-29）**：SSH origin 已配置并推送 `round3/engineering-excellence`；[run 52336815658](https://github.com/kyokosama-art/BT7274/actions/runs/52336815658)（head `7ba79bc`）成功，JVM 测试/计数、unsigned Release、APK 检查、Lint 全部通过并上传 artifact。首次因 setup-android v3/Node24 失败，已切至 v4 修复重跑。随后 [`2443b5d`](https://github.com/kyokosama-art/BT7274/commit/2443b5d5630a7d001a657ca9363f57a2572a7bea) 将工作流升级为 Node24 兼容主版本（`actions/checkout@v7`、`actions/setup-java@v6`、`gradle/actions/setup-gradle@v5`、`actions/upload-artifact@v7`，保留 `android-actions/setup-android@v4`），[run 52338712076](https://github.com/kyokosama-art/BT7274/actions/runs/52338712076) 成功且页面无 Node.js 20 弃用告警。正式签名/Release 发布 job 仍未实现。
> - 仍待完成：固定指纹更新/轮换流程的用户确认、Hosted Runner 上真实 Release 验证、Android 8–16/26–35 真机矩阵、签名发布 job（当前仍不签名/不发布）。本文件其余设计/验收矩阵保留作为完整验收依据。

## 0. 结论摘要

1. **在本文核对的已提交基线 `4198625` 中，P1-R1 尚未消除。**当时更新器只校验 APK 非空/≥1024 字节、包名为 `com.bt7274`、归档 `versionCode` 高于当前安装版本；**没有 SHA-256，没有 APK 签名证书校验，没有下载 URL 的 HTTPS/host 强制限制，没有最大体积限制，也没有可靠的失败 `.part` 清理**。系统安装器可能拒绝异签覆盖安装，但那是安装阶段的事后保护，不能算更新器的应用层供应链校验。
2. **现有发布签名身份应保持不变。**已签名 v5.2.0 样本经 `apksigner verify` 核对：单签名者，证书 DN 为 `CN=kyokosama, OU=BT7274, O=kyokosama, C=CN`，证书 SHA-256 为 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`，v2 与 v3 签名均验证通过，v1 未使用。该指纹是 **BT7274 自己的发布证书**，与 Round 2 用来认证 TIM 的证书指纹 `aa06629a...` 是两回事。G2 不得更换签名身份，不得把密钥提交到仓库或写进日志。
3. **该基线已有 CI，但只是只读的未签名验证 CI。**仓库已有 `.github/workflows/android-ci.yml`：JVM 测试、测试数量核对（47 项）、`lintRelease`、未签名 `assembleRelease`、包名/版本号和“必须仍为未签名”的检查、日志/报告归档。该工作流没有签名、没有 SHA-256 生成、没有 Release Notes 生成或校验、没有签名证书检查、没有发布步骤；且当前仓库**没有配置任何 git remote**，因此 GitHub Hosted Runner 从未在本项目上实际运行，不能声称“CI 已通过”。
4. **G1 的目标是失败即关闭（fail-closed）。**发布必须同时提供 APK 与 SHA-256（GitHub asset `digest`，或同一 Release 的 `SHA256SUMS.txt`）；应用先验证 HTTPS 与每一跳重定向、文件大小与流式 SHA-256，再验证包名、版本名/版本码和签名证书（当前安装签名 + 固定发布证书，API 26–27 与 API 28–35 双分支），全部通过才允许拉起系统安装器。缺少摘要、缺少附件、元数据冲突、证书不匹配，一律拒绝自动更新并给出 Releases 页面入口。
5. **G3 的签名工作应放在受保护的独立 release job 或本机离线步骤中。**PR CI 继续只产出未签名验证包且不接触密钥；签名后必须用 `apksigner` 检查指纹、单签名者和 v2/v3 方案，再生成 `SHA256SUMS.txt`、归档更新说明与验证报告。当前没有远程仓库和 Hosted Runner 证据，所有云端步骤标为**未验证**；本轮不执行推送、签名或发布。

---

## 1. 范围、基线与不可破坏项

### 1.1 本阶段范围

- **G1**：设计更新下载/校验/安装链路的安全要求，并给出可执行的验收矩阵（实现与测试不在本轮完成）。
- **G2**：设计发布签名身份、密钥与日志纪律，列出必须由用户提供或确认的外部条件（本轮不接触、不生成、不复制密钥）。
- **G3**：设计发布自动化门禁、发布前检查、产物归档、版本/渠道/tag 约定和回滚策略（本轮不修改工作流、不推送、不创建 Release）。
- 只创建本文件：`docs/engineering/RELEASE_PIPELINE.md`。

### 1.2 不能破坏的既有约束

1. **Round 2 Provider 安全协议不得回归。**`ConfigProvider` 的调用方身份快照、UID/包名/签名证书认证、方法白名单、Payload 校验、限频、三态投递、时钟跳变策略必须保持原样；不得为了更新器复用它而改动 Provider 协议或 `ProviderAccessPolicy`。
2. **两个证书指纹不要混用。**
   - TIM 调用方固定证书（Round 2，`ProviderAccessPolicy`）：`aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36`。
   - BT7274 发布签名固定证书（G1/G2 新增目标）：`9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`。
3. **不改既有用户配置契约。**`autoUpdate` 的 key 与默认值（默认 `true`）、备份 schema、`autoUpdate` 开关文案/行为含义不在 G 阶段偷偷修改。
4. **不改更新文件暴露边界。**`UpdateFileProvider` 保持 `exported=false`、`grantUriPermissions=true`、只读、只暴露 `filesDir/updates` 下匹配 `[A-Za-z0-9._-]+\.apk` 且 canonical parent 正确的文件；`.part` 不放行。Manifest 中 `INTERNET`、`REQUEST_INSTALL_PACKAGES` 及 Provider 声明不因 G 阶段被随意扩大。
5. **签名身份不轮换。**不生成新发布 key，不把 debug 签名当正式更新，不把密钥放进仓库、CI 日志或对话。现有 `app/build.gradle.kts` 的 `release` 没有 `signingConfig`，本阶段不自动改写它。
6. **版本号不擅自升级。**当前固定为 `5.2.0` / `38`；后续版本变更必须由用户明确决定，并同步更新 CI 中的版本断言。
7. **来源事实以代码为准。**现有 `README.md` 与 `PUBLISHING.md` 有历史漂移（例如 README 仍称最新为 v4.1.1/29，PUBLISHING 仍以 v1.9/debug 签名为例）；本轮不修改它们，发布规格以本文件与 `app/build.gradle.kts`、实际工作流为准。

---

## 2. 现状诚实盘点

### 2.1 当前更新链路（按读取到的代码）

入口与调用链：

```text
MainActivity.onCreate()
  ├─ showChangelogIfNeeded()                 // 本地 Changelog.kt，不等于 GitHub Release notes
  └─ autoUpdate 默认 true 且未显示更新日志
       └─ checkForUpdate(false)
            └─ GitHubUpdater.checkLatest()
                 └─ 发现版本 -> autoUpdate true 时直接 startDownload(rel)
                      ├─ GitHubUpdater.downloadApk(url, dest)
                      ├─ GitHubUpdater.validateDownloadedApk(ctx, dest)
                      └─ launchInstaller(dest)
                           └─ GitHubUpdater.installApk(ctx, file)
                                └─ 系统安装器（用户确认）
```

#### 2.1.1 元数据与候选版本

- `GitHubUpdater.checkLatest()` 固定请求 `https://api.github.com/repos/kyokosama-art/BT7274/releases?per_page=10`（`GitHubUpdater.kt:21-22, 101-153`）。
- `httpGet()` 使用 `HttpURLConnection`，`instanceFollowRedirects = true`，12 秒连接/20 秒读取超时，`User-Agent=BT7274-Updater`，读取完整响应体且无响应体字节上限（`GitHubUpdater.kt:79-95`）。API 常量本身是 HTTPS，但重定向的每一跳没有手工核对 scheme/host。
- 跳过 `draft`，优先选择非 `prerelease`；如果最近 10 条里没有正式版，会回退到最新 `prerelease`（`GitHubUpdater.kt:97-116`）。因此当前**没有稳定通道/预发布通道隔离**，稳定用户也可能收到 prerelease。
- 版本号比较是 `parseVersion()` 用正则提取所有数字、`isNewer()` 按数字数组逐位比较（`GitHubUpdater.kt:64-77`）。这不是严格语义版本：例如后缀中的数字会参与比较，预发布标签也没有单独的优先级规则。
- APK 资产选择遍历 `.apk` 结尾的资产，优先 `BT7274` 前缀（`GitHubUpdater.kt:123-137`）。注释写着“跳过明显的 unsigned/debug 包”，但实际代码**没有跳过** `unsigned`/`debug` 名称；如果第一个资产是 `BT7274-...-unsigned.apk`，仍会被选中。
- `ReleaseInfo` 保存 `version/tag/name/notes/htmlUrl/apkUrl/apkName/apkSize`（`GitHubUpdater.kt:25-34`）；**没有读取 asset `digest`，没有解析 `SHA256SUMS`，没有保存期望摘要**。
- `checkForUpdate()` 发现远程版本高于当前 `versionName` 且存在 APK 时，若 `autoUpdate` 为 true 直接下载；只有 `autoUpdate` 为 false 且为手动检测时才弹 `showUpdateDialog` 展示 Release notes（`MainActivity.kt:4971-5013`）。自动下载路径不会先展示 Release notes。

#### 2.1.2 下载、暂存与失败清理

- `downloadApk(url, dest, onProgress)`（`GitHubUpdater.kt:155-203`）：
  - 直接 `(URL(url).openConnection() as HttpURLConnection)`，**不检查 scheme/host**；`instanceFollowRedirects = true`，**不限制重定向次数/host/scheme**；
  - 没有最大体积限制、没有最小发布体积限制、没有磁盘剩余空间检查；`Content-Length` 只用于计算进度（`GitHubUpdater.kt:170-184`）；
  - 临时文件是 `dest.name + ".part"`（`GitHubUpdater.kt:159`）；下载成功后删除旧 `dest` 并 `renameTo`，失败时尝试 `copyTo` 再删临时文件；没有流式 SHA-256，也没有下载后的摘要比对；
  - `.part` 并非完全没有：**已有 .part 机制**。`downloadApk()` 在输出流打开时写入/覆盖现有 `.part`；正常读完但结果为空时会删 `.part`（`GitHubUpdater.kt:192-195`）。但异常路径（网络中断、写盘失败、非 2xx 在写文件前失败、线程被杀、取消）没有 `finally` 清理，**半截 `.part` 可能残留**。`MainActivity` 在校验失败时只删除最终 `dest`，不删除 `dest.part`（`MainActivity.kt:5035-5040`）。
  - 下载成功后先删旧 `dest` 再改名；如果后续校验失败，代码会删掉 `dest`；若改名/复制失败会抛异常，UI 显示“下载失败”。
- `startDownload()` 用文件名白名单 `[A-Za-z0-9._-]+\.apk`，写入 `filesDir/updates`，通过 `downloadingUpdate` 防止 Activity 内重复启动；没有持久化下载状态，没有断点续传（`MainActivity.kt:5015-5057`）。

#### 2.1.3 APK 校验与安装

- `validateDownloadedApk(ctx, file)` **实际只做**（`GitHubUpdater.kt:209-220`）：
  1. 文件存在且长度 ≥ 1024 字节；
  2. `getPackageArchiveInfo(file.absolutePath, 0)` 能解析出 APK；
  3. `info.packageName == ctx.packageName`；
  4. `versionCodeOf(info) > currentVersionCode(ctx)`。
- 它**不检查**：SHA-256、APK 签名证书/签名方案、当前安装签名一致性、`versionName`、Release tag/version/文件名一致性、Release 声明的 asset 大小、未签名/多签名/轮换证书、APK 内容结构之外的安全属性。`GET_SIGNING_CERTIFICATES` / `GET_SIGNATURES` 在该文件中完全不存在。
- 安装：`installApk()` 在 API 26+ 检查 `canRequestPackageInstalls()`；未授权则跳 `ACTION_MANAGE_UNKNOWN_APP_SOURCES` 并返回 false，授权返回后由 `MainActivity.onResume()` 重试；已授权则用 `content://com.bt7274.update/<name>` + `ACTION_VIEW` + `FLAG_GRANT_READ_URI_PERMISSION` + `ClipData` 唤起系统安装器（`GitHubUpdater.kt:226-240`、`MainActivity.kt:3934-3948, 5059-5073`）。
- `UpdateFileProvider` 当前实现（`UpdateFileProvider.kt:16-36`）：只读 `openFile()`；文件名校验 `[A-Za-z0-9._-]+\.apk`；`canonicalFile` 后要求父目录必须是 `filesDir/updates`；`exported=false`、`grantUriPermissions=true`（`AndroidManifest.xml:27-31`）。
- **安装恢复的现状边界**：`pendingApk` / `pendingInstall` 只是 `MainActivity` 的内存字段（`MainActivity.kt:84-88`）。同一 Activity 实例内，授权页返回后可通过 `onResume()` 重试；但 `onSaveInstanceState()` 只保存页面目的地，不保存待安装 APK/状态；Activity 重建、主题切换触发重建或进程被回收后，待安装状态会丢失。`ACTION_VIEW` 没有安装结果回调，应用只知道“安装器已打开”，不能知道“用户已安装/已取消/失败”。
- 更新日志：`showUpdateDialog()` 只在手动且 `autoUpdate=false` 路径显示 Release notes，并对 notes `take(900)` 截断（`MainActivity.kt:4957-4969`）；`showChangelogIfNeeded()` 读取本地静态 `Changelog.kt`（按 `lastRunVersionCode`，安装后首次启动弹一次），与 GitHub Release notes 是两套来源（`MainActivity.kt:3908-3932`、`Changelog.kt:7-18, 164`）。

### 2.2 能力盘点表

| 能力 | 当前状态 | 代码/证据 | 缺口（G1/G2/G3 目标） |
|---|---|---|---|
| Apache/GitHub API 元数据走固定 HTTPS 地址 | 已实现 | `GitHubUpdater.kt:21-22` | 读取 API 响应无体积上限；重定向无逐跳校验 |
| 跳过 draft，优先正式 Release | 已实现 | `GitHubUpdater.kt:108-116` | 无正式版时回退 prerelease，无渠道隔离 |
| APK 文件名校验 | 已实现 | `MainActivity.kt:5021` | 不保证唯一候选，不绑定 tag/version |
| 包名校验 | 已实现 | `GitHubUpdater.kt:216` | — |
| 归档 `versionCode` 更大 | 已实现 | `GitHubUpdater.kt:217-218` | 未同时要求 `versionName` 更大；无版本名/tag/资产名绑定 |
| 最小文件大小 1024 字节 | 部分实现 | `GitHubUpdater.kt:210` | 仅有很低下限，不是有效发布尺寸守卫 |
| Release asset SHA-256（`digest`） | **待实现** | `checkLatest()` 未读取 digest | 必须读取、校验格式，缺失拒绝自动更新 |
| 同 Release `SHA256SUMS` | **待实现** | 无解析代码 | 严格格式/冲突处理/同文件名校验 |
| 下载时流式 SHA-256 | **待实现** | `downloadApk()` 无 `MessageDigest` | 边下边算，完成后常量时间比对 |
| APK 签名证书校验 | **待实现** | `validateDownloadedApk()` 仅用 flags=0 | 当前安装签名 + 固定发布指纹 + 单签名者 |
| API 28+ / API 26–27 证书读取分支 | **待实现（更新器内）** | Round 2 Provider 有独立分支，但更新器没有 | 更新器自己实现并测试两条分支，不复用 TIM 指纹 |
| 下载 URL 仅 HTTPS | **待实现** | `downloadApk()` 直接打开任意 `url` | 连接前及每一跳重定向都强制 HTTPS |
| 重定向 host 允许列表/次数上限 | **待实现** | `instanceFollowRedirects=true` | 禁自动跟随，手工逐跳校验、限制跳数与 host |
| 最大 APK/响应体大小 | **待实现** | `Content-Length` 仅用于进度 | 发布大小 + 上限 50 MiB；API 响应体上限 |
| `.part` 暂存 | 已实现 | `GitHubUpdater.kt:159, 171-200` | 失败/异常/取消时不一定清理；无启动清理 |
| 文件损坏/摘要错误时删除文件 | 部分实现 | `MainActivity.kt:5039-5042` 校验失败删 dest | 哈希/大小/签名校验接入后统一删除临时与最终文件 |
| 防降级 | 部分实现 | 归档 `versionCode > 当前` | 还要 `versionName > 当前`、tag/资产版本一致；拒绝两者任一不满足 |
| 未知来源授权跳转 | 已实现 | `GitHubUpdater.kt:227-232` | — |
| 同 Activity 授权返回后重试安装 | 已实现 | `MainActivity.kt:3936-3947` | — |
| Activity 重建/进程死亡后的待安装恢复 | **待实现** | 字段只在内存 | 持久化待安装记录，恢复前重验哈希/签名/版本 |
| 系统安装器结果回调 | **待实现** | 使用 `ACTION_VIEW`，无 `PackageInstaller` 回调 | 设计为不声称“已安装”；可选会话回调另行确认 |
| Release notes 展示 | 部分实现 | 仅手动 + 关闭自动更新时弹窗，截断 900 字 | 自动路径与手动路径统一来源/入口；不把本地 Changelog 冒充 Release notes |
| 本机 CI：JVM 测试、Lint、unsigned Release 构建、APK 检查 | 已实现（配置） | `.github/workflows/android-ci.yml:59-151` | Hosted Runner 未运行验证；无签名/哈希/Notes/发布 |
| 签名证书生成/检查、SHA-256 生成 | **待实现** | 工作流仅检查 unsigned 预期失败 | 独立受保护签名步骤或在用户本机离线签名后检查 |
| Release Notes 生成/校验/归档 | **待实现** | 工作流只归档 CI 日志/报告 | 需有受审的版本说明来源并校验版本一致性 |
| 静态检查 | 部分实现 | 只有 `lintRelease`；无 ktlint/detekt/spotless | G3 增加发布守卫；代码风格工具另行引入，不冒充已存在 |
| Git remote / Hosted Runner 证据 | **未验证** | `git remote -v` 为空 | 用户在可推送环境配置 remote 后实际运行并留存日志 |

### 2.3 签名与发布事实（只读核对）

- `app/build.gradle.kts:11-23`：`applicationId=com.bt7274`、`minSdk=26`、`targetSdk=34`、`compileSdk=35`、`versionCode=38`、`versionName=5.2.0`；`release { isMinifyEnabled=false }`；没有 `signingConfig`，Gradle `assembleRelease` 产出 `app-release-unsigned.apk`。
- 对既有已签名 v5.2.0 样本（工作区中的构建产物，不是仓库跟踪文件）执行：
  `apksigner verify --verbose --print-certs --min-sdk-version 26 --max-sdk-version 35 --Werr ...` 的结果为：v2=true、v3=true、v3.1=false、v4=false、v1=false、单签名者，证书 DN `CN=kyokosama, OU=BT7274, O=kyokosama, C=CN`，证书 SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`。这说明现有发布身份是 kyokosama 发布证书，而非 debug 证书；证书身份必须保持。
- 仓库内当前未发现被跟踪的 `.jks/.keystore/.p12/.pfx/.pem/.key` 文件；但这些文件不在 `.gitignore` 的明确排除规则里（`git check-ignore` 对 `release.jks`、`test.keystore` 等无命中，退出码 1）。`PUBLISHING.md` 中“`.gitignore` 已排除 `.jks`/keystore”的表述与当前 `.gitignore` 不一致。**G2 必须依靠发布前扫描和纪律，不能依赖当前忽略规则已经防住密钥误提交**；本轮不修改 `.gitignore`。
- 发布签名脚本/凭据不在本仓库跟踪范围内（Stage 1 审计记录其为工程外本机脚本/凭据）；本文件不保存也不引用任何密钥口令。

### 2.4 CI 与文档的当前状态

- Stage 1 审计（较早快照）记录“无 CI”；这已被后续提交 `3b25741` 的 `.github/workflows/android-ci.yml` 改变。**以当前文件为准：已有只读 CI，但没有远程、没有 Hosted Runner 运行记录。**
- 本地工作区中间日志显示 `lintRelease` 在当前分支曾修复 `BigInteger#longValueExact` 的 NewApi 错误后通过；当前最终本地记录为 **0 errors、184 warnings**。这只是本地记录，**不是** GitHub Hosted Runner 结果；warnings 不阻断当前 `lintRelease` 的退出码。
- `README.md:79-82` 的“只用 HTTPS 访问 GitHub”是宣传性概括，不能用来证明 `downloadApk()` 已强制 HTTPS 或重定向安全；当前代码不做该保证。
- `README.md:161` 仍是 v4.1.1/versionCode 29 的旧下载说明；本阶段不改，只记录为后续文档债务。

---

## 3. G1：更新完整性、签名验证与下载边界设计

### 3.1 目标与信任边界

**G1 目标：**更新器在任何“拉起系统安装器”或“把下载文件留在可安装路径”的动作之前，完成以下全部校验，任一失败即 fail-closed：

1. Release 元数据来自固定仓库与固定 API；
2. 候选版本为允许渠道（默认稳定版），版本一致且严格高于当前版本；
3. 资产选择唯一且规范；
4. 存在可信 SHA-256 期望值，且下载内容与期望逐字节一致；
5. 下载链路每一跳都满足 HTTPS + 允许 host；
6. 文件大小、APK 包名、versionName、versionCode 与 Release 声明一致；
7. APK 的当前签名者恰好一个，等于当前安装签名，也等于固定发布证书；
8. 校验失败时删除临时/最终文件，不启动安装器；允许用户手动前往 Releases 页面。

**信任边界：**

- SHA-256 解决“下载是否与 Release 资产一致”，签名证书固定解决“该资产是否由 BT7274 发布密钥签发”。二者必须同时存在，不能互相替代。
- GitHub API 的 HTTPS、固定仓库和发布资产 `digest`/`SHA256SUMS.txt` 是发布侧信任入口；固定发布证书指纹是应用内的第二道锚点。
- 系统安装器的同签名检查是最后一道系统保护，但更新器自身仍必须完成校验；不能把系统安装器拒绝异签当作更新器已校验。
- 任何元数据缺失、解析异常、证书读取异常、API 版本分支不支持，均按“拒绝”处理，不静默降级为只看包名/版本码。
- 不改变 `autoUpdate` key/默认值；不新增旁路开关来绕过校验。

### 3.2 Release 元数据契约

G1 实现时，`ReleaseInfo` 至少需要新增：

- `apkSha256: String`：64 位小写十六进制（内部规范形式），并记录来源（`asset.digest` 或 `SHA256SUMS.txt`）；
- `apkAssetId`（可选但建议）：GitHub asset id，用于绑定发布对象；
- 若要在下载前做一致性检查，可保留 `apkSize` 并严格校验；`version` 必须是严格解析后的规范版本名；
- 继续保留 `htmlUrl`，用于校验失败时的人工入口。

#### 3.2.1 SHA-256 来源优先级

1. **首选**：同一 Release 中被选中 APK asset 的 GitHub API `digest` 字段，格式必须严格为 `sha256:<64位hex>`（大小写归一为小写）。
2. **回退**：同一 Release 内名为 `SHA256SUMS.txt`（名字大小写按发布约定固定）的资产，内容每行严格为：
   ```text
   <64位hex><两个空格>BT7274-v<version>.apk
   ```
   只接受目标 APK 文件名对应的唯一一条记录；每行最多 80 字节；文件总大小上限 64 KiB；拒绝 MD5/SHA-1、未知文件名、重复条目、缺失目标条目和非法空白。
3. **冲突处理**：如果 asset `digest` 与 `SHA256SUMS.txt` 同时存在且不一致，直接拒绝；不能任选其一“继续更新”。
4. **缺失处理**：两者都不存在，或格式不合法时，不下载、不启动安装器；显示“Release 缺少/包含无效 SHA-256，已拒绝自动更新”，提供 `htmlUrl` 让用户手动前往 GitHub Releases。该项属于产品/安全策略，需用户在 G1 实施前确认；建议保持 fail-closed。
5. 获取 `SHA256SUMS.txt` 的请求同样走固定 API/HTTPS、允许 host 与响应体上限规则，不能直接信任任意 URL。

#### 3.2.2 资产选择

- 目标 Release 必须包含且仅包含一个规范名 `BT7274-v<规范版本>.apk` 的候选资产（大小写按发布约定精确匹配；不得把 `.idsig`、`SHA256SUMS.txt` 当作候选）。
- 忽略并明确拒绝（至少不作为候选）`unsigned`、`debug`、`test`、`-unaligned` 等名称的 APK；如果同时存在多个候选 APK 或候选名与 tag/version 不一致，拒绝并提示用户到 Release 页面手动确认。
- 当前“第一个 `.apk` 或 `BT7274` 前缀优先”的启发式必须替换为上述确定性规则；当前注释所称 `unsigned/debug` 过滤并未实现，G1 测试必须覆盖。
- `apkSize` 必须 > 0，且满足发布体积边界：最小值建议 100 KiB（102400 字节），最大值建议 50 MiB（52428800 字节，与现有 CI 的 unsigned APK 上限一致）；具体常量在实现前评审确认。若 `apkSize` 缺失或越界，拒绝。
- 校验 tag/version：tag 规范化后必须等于 `v` + `version`；后续还要与 APK 的 `versionName` 逐字一致。对无法解析的旧 tag/资产，走人工 Releases 页面，不自动降级处理。

### 3.3 下载传输、重定向、大小与哈希

实现 `downloadApk` 的目标行为（G1 后续实现，当前均未存在）：

1. **连接前校验 URL**：
   - scheme 必须为 `https`；
   - 只允许默认 443 端口或显式 `:443`；禁止 userinfo、非预期片段；
   - 初始资产 URL 必须位于 `https://github.com/kyokosama-art/BT7274/releases/download/...`（与固定仓库/Release 资产对应），不能接受任意 `browser_download_url`；
   - 不允许 cleartext HTTP。targetSdk 34 在 Android 9+ 默认禁明文，但 API 26–27 不能只靠平台默认，更新器必须在代码层拒绝。
2. **重定向手工处理**：
   - 对 API 元数据、校验和文件、APK 下载都关闭自动重定向（`instanceFollowRedirects=false`）；遇到 301/302/303/307/308 时读取 `Location`，按 `URL(base, location)` 解析下一跳；
   - 每一跳重新执行 scheme/端口/userinfo 检查；仅允许精确允许列表内的 host，例如元数据用的 `api.github.com`（仅 API/校验和请求）、资产用的 `github.com`、`objects.githubusercontent.com`、`release-assets.githubusercontent.com`；其他 GitHub CDN host（如 `github-releases.githubusercontent.com`）只有在实测抓包/评审后加入，不能使用宽泛的 `*.githubusercontent.com` 或任意 host；
   - 最大重定向次数建议 5 次，超过即失败；禁止 HTTPS→HTTP 降级；
   - 当前网络环境未验证 GitHub 当前 CDN 跳转的精确 host 序列，实施前需在受控测试中抓取一次并冻结允许列表；未验证前不得声称某个 host 一定可接受。
3. **大小守卫**：
   - 下载前要求期望大小存在、>0 且不超过 50 MiB（具体常量评审确认）；如果响应带 `Content-Length`，必须与期望大小相等，否则在写盘前/写盘时失败；
   - 实际读取字节数边下边计数，超过期望大小或全局上限立即中止；EOF 后必须等于期望大小；
   - 响应不带 `Content-Length` 时仍按全局上限与期望大小截断，不能信任服务器声明。
4. **流式 SHA-256 与临时文件**：
   - 写入 `dest` 同目录的唯一临时名（如 `dest.name + ".part"` 或随机后缀 `.part`），每读一块同时更新 `MessageDigest("SHA-256")`；
   - 仅在 EOF、字节数正确、流式摘要与期望摘要常量时间比较一致后，才原子替换为最终 `dest`；最终文件复制/改名要么成功，要么不发布半成品；
   - 用 `try/finally` 保证：任何异常、HTTP 非 2xx、超限、摘要不匹配、取消或线程终止时删除 `.part`；必要时在启动/重试前清理残留 `.part`；
   - 校验失败时删除最终 `dest` 和临时文件，绝不把失败文件交给安装器；`UpdateFileProvider` 继续只匹配 `.apk`，不会暴露 `.part`。
5. **元数据响应体**：
   - API Releases JSON 与 `SHA256SUMS.txt` 也需要读取上限（例如 JSON 2 MiB、校验和 64 KiB）与逐跳 URL 校验；当前 `httpGet` 读取整个响应体无上限，G1 一并收紧。

### 3.4 APK 校验顺序与签名证书分支

**目标校验顺序（每一步失败即停止并清理）：**

1. 文件存在、常规文件，大小在 `[100 KiB, 50 MiB]`（常量待评审）且等于 Release 声明大小；
2. 重新计算最终文件 SHA-256（或复用下载阶段结果并再次从文件核对），必须等于 Release 期望摘要；
3. `PackageManager.getPackageArchiveInfo`（带签名查询 flags，不能只用 `0`）：
   - 包名必须严格等于 `com.bt7274`；
   - 归档 `versionName` 必须严格等于规范化的 Release `version`；
   - 归档 `versionCode` 必须严格大于当前安装 `versionCode`；
4. 签名者验证见下表；必须**恰好一个**当前签名者；无签名、多签名、读取异常或任何历史证书轮换声明均拒绝；
5. 只有以上全部通过才允许 `installApk()`。

#### 3.4.1 固定发布证书

- 固定指纹常量（建议命名为 `BT7274_RELEASE_CERT_SHA256`，与 `ProviderAccessPolicy.TIM_SIGNER_SHA256` 分离）：
  `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`
- 指纹算法：取签名者证书 DER 字节（`Signature.toByteArray()`）做 SHA-256，输出小写 hex；与 `apksigner --print-certs` 的 `certificate SHA-256 digest` 对齐。
- 当前已安装 BT7274 的签名也被读取并与固定发布证书比较。若用户安装的是 debug 签名或第三方重签版，则拒绝自动更新，并明确提示“当前安装签名与官方发布证书不一致，请手动前往 Releases 页面按签名迁移说明处理”；不得偷偷按新证书安装，也不得自动卸载旧版。
- 本阶段不实现证书轮换。将来若确需轮换，必须有独立安全评审与用户迁移方案；不能靠更新流水线自动更换 pin。

#### 3.4.2 API 26–35 分支

| 系统范围 | 使用的 PackageManager 查询 | 读取方式 | 必须满足 |
|---|---|---|---|
| API 28–35 | `GET_SIGNING_CERTIFICATES` | `PackageInfo.signingInfo` → `apkContentsSigners`（归档 APK 与当前已安装包均读取） | `signingInfo != null`；`apkContentsSigners` 恰有 1 个；`hasMultipleSigners == false`；`hasPastSigningCertificates == false`；证书 DER SHA-256 == 固定指纹，且归档与当前安装一致 |
| API 26–27 | `GET_SIGNATURES`（已废弃但低于 28 可用） | `PackageInfo.signatures`（归档 APK 与当前已安装包均读取） | `signatures != null` 且恰有 1 个；证书 DER SHA-256 == 固定指纹，且归档与当前安装一致 |

补充：

- API 28+ 的查询常量可在运行时按 `Build.VERSION.SDK_INT >= 28` 分支；不要使用只在新系统存在的 API 而不做版本分支。
- 如果归档 APK 的签名者多于一个、为空，或 `signingInfo` 指示历史轮换证书，按严格策略拒绝；允许列表不放宽到“取第一个签名者”或“任意一个匹配即可”。
- 两条分支都必须覆盖 API 26、27、28、35 的边界；推荐完整矩阵覆盖 API 26–35，至少必须真机/模拟器执行 26/27/28/34/35。`ROUND2_FINAL_VERIFICATION.md` 中仅验证了 Android 17（API 36 级）设备上的 Provider 路径，不能替代更新器 API 26–35 的证据。
- 这一套读取逻辑可在实现时抽取成纯函数 + 小型 Platform 辅助类，用夹具证书测试摘要比较与多签名/空签名规则；不要把 TIM 的 `ProviderAccessPolicy` 直接改成通用更新证书校验器。

### 3.5 版本号、防降级与渠道

1. **严格版本解析**：稳定版 tag 采用 `v<MAJOR>.<MINOR>.<PATCH>`（三段十进制、无前导零/多余尾随）；预发布候选采用 `v<MAJOR>.<MINOR>.<PATCH>-beta.<N>` 或 `-rc.<N>`，仅用于明确标记的 beta 渠道。无法解析的旧 tag 不自动安装，退回 Releases 页面。
2. **双重新版本条件**：候选必须同时满足：
   - 规范化 `release.version`（tag）数字比较严格大于当前 `versionName`；
   - APK `versionName == release.version`；
   - APK `versionCode > current versionCode`。
   任一不满足即拒绝，不存在“版本名更低但 versionCode 更高可装”或反过来的旁路。
3. **防降级/防重复**：版本码相同或更低一律拒绝；已安装更高版本时，旧 Release 不出现在可更新候选中。发布标签/资产不重用。
4. **渠道**：
   - `stable`：只接受 GitHub `prerelease=false` 且 tag 无预发布后缀的 Release；默认仅此通道允许自动更新；
   - `beta`/`rc`：GitHub `prerelease=true` 且 tag 带后缀，更新说明必须明确风险；稳定通道不得自动选择。当前代码没有独立渠道设置且会回退选择 prerelease（`GitHubUpdater.kt:110-116`），G1 实施前必须修复并补测试；未实现渠道配置前，不要将预发布版作为唯一最新 Release 发布。
   - 该渠道规则属于产品/安全策略，需用户确认；不能通过 UI 绕开签名与摘要校验。
5. **版本号约定**：沿用 README 的大版本（UI 整体重做/大改版）、次版本（新功能）、修订号（修复/兼容/性能/打包调整）；`versionCode` 每次发布严格递增，不复用。当前基线 `5.2.0/38`；本文不升级；任何升级由用户决定并由发布检查同时更新 workflow 断言。

### 3.6 失败处理、安装恢复与更新日志展示

#### 3.6.1 状态与失败处理（G1 待实现）

建议把更新流程拆成可测试状态（名称供实现评审，不强制类名）：

```text
IDLE → CHECKING → CANDIDATE → DOWNLOADING → VERIFYING → READY_TO_INSTALL
                      │            │            │              ├─ WAIT_UNKNOWN_SOURCES → READY_TO_INSTALL
                      │            │            │              └─ LAUNCHED（仅表示安装器已打开）
                      └────────────┴────────────┴──────────────→ FAILED
```

- 错误必须可读、分类明确：网络/HTTP 错误、尺寸/响应异常、SHA-256 不匹配、签名不匹配、包名/版本不符、Release 缺摘要/缺资产、未知来源权限未授予。不要把完整异常堆栈、绝对路径或带查询参数的下载 URL 打印到用户界面/日志。
- 失败路径统一清理 `.part` 和未通过校验的 `dest`；不得把失败文件留在 `filesDir/updates` 供后续误装。
- 失败后保留手动“前往 GitHub Releases”入口；不自动循环重试、不自动绕过校验。必要时允许用户手动再次点“检测更新”，重新走完整流程。
- 当前 `startDownload()` 的 catch 只设置错误状态、`validate` 失败只删 `dest`；G1 接入后应统一由下载/校验层负责清理，UI 不重复擦除不属于它的临时文件。

#### 3.6.2 安装恢复（G1 目标，当前仅部分实现）

- **保留现有能力**：API 26+ 未授权“安装未知应用”时跳转 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`；用户授权返回后继续拉起系统安装器；`UpdateFileProvider` 的只读 URI 授权保持不变。
- **需要新增**：在进入 `WAIT_UNKNOWN_SOURCES` 或 `READY_TO_INSTALL` 时，把待安装信息持久化到应用私有状态（至少：最终文件名、SHA-256、versionCode/versionName；可加 `apkSize`；不要存密钥或完整 URL 查询串）。Activity 重建或进程重启后，在 `onCreate`/`onResume` 恢复时先检查：
  1. 文件仍位于 `filesDir/updates` 且为合法 `.apk`；
  2. 重新核对 SHA-256、包名、versionName、versionCode、签名（以及 Release 元数据是否仍适用）；
  3. 若已安装版本 ≥ 待安装版本，清理过期记录/文件；
  4. 若校验失败，清理记录并提示，不启动安装器；
  5. 仅当权限已授予且状态为待安装时拉起一次安装器，随后标记“已交给系统安装器”，不可在每次 `onResume` 自动重复打开。
- **不把“安装器已打开”当安装成功**：`ACTION_VIEW` 没有结果回调。若后续产品要求精确获知安装完成/取消，需要另设计 `PackageInstaller` 会话与结果监听，不属于当前 G1 的默认最小实现；在此之前 UI 只能如实显示“已打开系统安装器，请确认安装”。
- **用户取消**：不自动重开安装器循环；保留可手动重试的入口，或提示重新检测更新。成功升级后（下次启动版本码 ≥ 待安装版本）清理旧文件和待安装记录；启动清理时只清理 `filesDir/updates` 下陈旧 `.part`/过期文件，不碰 Provider 规则。

#### 3.6.3 更新日志展示

- Release notes 必须来自本次选中的同一 Release 的 `name` / `notes`，并与 tag、version 绑定；当前 `showUpdateDialog()` 的 `take(900)` 截断是现状，G1 将其收敛为统一格式化函数（截断上限由实现评审，长文本应有可滚动/可展开方式，至少保留版本、兼容性提示和发布页入口）。
- 手动更新（`autoUpdate=false` 后点击检测）继续在安装前显示候选 Release notes。
- 自动更新路径至少要在下载/安装前让用户能看见同一 Release 的版本与说明入口（例如状态行/可点击“查看更新日志”或下载完成后的确认摘要）；不得把 `Changelog.kt` 的本地启动日志当作 GitHub Release notes。若产品要求自动路径也强制弹窗确认，应在 G1 评审时明确决定，不默默改变 `autoUpdate` 默认值。
- 更新说明不得声称更新器已实现摘要/签名校验；提示文案要在 G1 代码落地并验证后再更新。

### 3.7 G1 验收矩阵（可执行）

> 以下每一行都是**待实现**验收项，不是当前已具备的能力。实现时建议把纯策略放进可 JVM 测试的函数，把 PackageManager/系统安装器放入仪器测试或真机夹具。占位符测试夹具不得使用、提交或暴露真实发布 keystore；正向夹具使用受控的已签名候选包，负向夹具使用一次性测试证书/篡改文件。

| ID | 场景 / 输入 | 必须结果（断言） | 验收层 / 证据 |
|---|---|---|---|
| G1-A01 | 合法三段 tag（如 `v9.8.7`）、非法 `v5.3`、`5.2.0-beta.1`、前导零等版本字符串 | 合法稳定版严格解析；非法格式拒绝自动更新并给 Release 页面入口；不把预发布后缀数字当稳定版排序 | JVM：版本解析/比较测试（建议 `UpdateReleasePolicyTest`） |
| G1-A02 | 远程 `versionName` 更高但归档 `versionCode` 相等/更低 | 拒绝，不启动安装器；证明防降级不只看版本名 | JVM/仪器夹具（元数据 + APK badging） |
| G1-A03 | 远程/ tag 更低但归档 `versionCode` 更高 | 拒绝；要求两个维度都严格更新 | JVM/夹具 |
| G1-A04 | Release 同时含候选、`unsigned`、`debug`、`.idsig`、`SHA256SUMS.txt` | 只选唯一规范名 `BT7274-v<version>.apk`；含多个候选 APK 时拒绝；不把 unsigned/debug 作为候选 | JVM：资产选择测试 |
| G1-A05 | asset `digest=sha256:<正确hex>` | 解析为规范小写 SHA-256，来源记录 `asset.digest` | JVM |
| G1-A06 | 无 `digest`，同 Release 有合法 `SHA256SUMS.txt` | 回退解析成功，且只接受目标文件名对应行 | JVM |
| G1-A07 | 无 `digest` 且无 `SHA256SUMS.txt`，或只有 SHA-1/MD5/非法格式 | 拒绝自动更新；不下载、不启动安装器；显示 Releases 页面入口 | JVM + UI 测试/评审 |
| G1-A08 | `digest` 与 `SHA256SUMS.txt` 数值冲突 | 拒绝；不能任选其一通过 | JVM |
| G1-A09 | `https://github.com/kyokosama-art/BT7274/releases/download/vX/BT7274-vX.apk` | 初始 URL 通过；实际请求只在允许 host 列表内跳转 | JVM URL 策略测试 + 本地 TLS/重定向夹具 |
| G1-A10 | `http://github.com/...`、`https://evil.example/...`、带 userinfo/非 443 端口 | 连接前拒绝；不发起下载 | JVM 策略测试；本地假服务器无收到请求 |
| G1-A11 | HTTPS 302→`https://objects.githubusercontent.com/...` / `release-assets.githubusercontent.com/...`（核对后允许的 host） | 每跳校验通过，跳数不超过 5，成功下载 | 网络夹具；GitHub 实际 host 序列另做一次受控验证 |
| G1-A12 | HTTPS→HTTP 降级、跳转到未允许 host、循环重定向、超过 5 跳 | 任一情况拒绝并清理 `.part`；不启动安装器 | 本地重定向夹具 + JVM 跳数测试 |
| G1-A13 | `apkSize=0`、<100 KiB、>50 MiB、缺失，或 `Content-Length` 不等于 `apkSize` | 拒绝；不写最终文件；清理临时文件 | JVM + 本地 HTTP 服务器夹具 |
| G1-A14 | 流在预期大小之后继续发送、或提前 EOF/断网 | 超限立即中止；截断则 EOF 大小不符失败；`.part` 被清理、dest 不存在 | 本地 HTTP 夹具 |
| G1-A15 | 正常下载到临时文件但网络异常/写盘异常/取消 | `try/finally` 清理 `.part`；旧的有效 `dest`（如存在）不被破坏；下次重试可重新下载 | 夹具/故障注入测试 |
| G1-A16 | 正确下载后修改 APK 任意 1 字节（保持大小） | SHA-256 校验失败；删除临时/最终文件；不启动安装器 | JVM hash 策略 + 仪器/人工夹具 |
| G1-A17 | 正确摘要但 APK 包名为 `com.evil` | 拒绝；清理文件；不启动安装器 | 仪器/真机夹具 |
| G1-A18 | 包名/版本码正确，但 APK `versionName` 与 Release tag/version 不一致 | 拒绝；要求 tag/versionName 一致 | 仪器/夹具 |
| G1-A19 | 包名/版本正确且版本更高，但 APK 签名者为一次性测试证书 | 拒绝“签名证书不匹配”；不启动安装器 | 仪器/真机夹具（测试证书与应用 pin 不同） |
| G1-A20 | 未签名 APK、多签名者 APK、带签名轮换历史的 APK | 全部拒绝；不能只取第一个 signer；失败原因明确 | 仪器/真机夹具；API 28+ 重点覆盖 `SigningInfo` 字段 |
| G1-A21 | 当前已安装是 debug/第三方重签版，候选为 kyokosama 正式签名版 | 拒绝自动更新并提示签名不一致/手动迁移；不自动卸载或绕过 | 真机/仪器人工验收 |
| G1-A22 | API 26、27 上验证当前安装与归档 APK 签名 | 走 `GET_SIGNATURES`，单签名者指纹匹配；换测试证书/多签名拒绝 | Android 8.0/8.1 真机或模拟器仪器测试 |
| G1-A23 | API 28、29、30、31、32、33、34、35 上验证 | 走 `GET_SIGNING_CERTIFICATES`，单签名者、无多签名/历史轮换；指纹匹配 | 各 API 真机/模拟器矩阵（最低须含 28/34/35 边界） |
| G1-A24 | 首次未授权未知来源：点击安装 → 跳系统授权 → 返回且已授权 | 返回后先重验文件，再只启动一次安装器；不得重复循环弹出 | 真机交互测试 |
| G1-A25 | 等待授权期间旋转/重建 Activity 或杀进程后再进入 | 生效实现后能恢复待安装记录，重验哈希/签名/版本，再按权限状态继续；当前会丢失，标为失败直到修复 | 真机/仪器 + 状态持久化单测 |
| G1-A26 | 用户取消系统安装器、或已打开安装器后回到应用 | 不自动无限重开；不声称“已安装”；允许手动重试或重新检测；过期记录按版本清理 | 真机人工验收 |
| G1-A27 | 更新日志超长/为空/含 Markdown/含危险链接字符 | 统一格式化、截断规则稳定；自动和手动路径有同一来源的说明入口；不执行 notes 中的内容 | JVM 格式化测试 + UI 测试 |
| G1-A28 | 合法且全部校验通过的更高版本 | 下载 → 摘要/大小/包名/版本/签名全部通过 → 安装器收到正确 URI；系统可正常覆盖升级 | 真机端到端（需受控签名候选，生产 key 不入库） |
| G1-A29 | 回归：Round 2 Provider 47 项基线测试、`autoUpdate` 默认值与备份 schema | 既有测试不下降、Provider 身份校验仍生效、`autoUpdate` key/默认值未变、备份字段兼容 | `./gradlew :app:testReleaseUnitTest --rerun-tasks` + 代码评审 |
| G1-A30 | 校验失败/网络错误/取消时的日志与 UI 文本 | 不含 keystore/密码/token/带查询串的下载 URL/绝对敏感路径；错误可操作且不误报成功 | 日志审查 + UI 测试/人工走查 |

**执行与证据约定（实现阶段使用）：**

```powershell
# 仅示意；G1 实现后由项目维护者执行；当前这些新测试尚不存在
Set-Location "<REPO_ROOT>"
.\gradlew.bat :app:testReleaseUnitTest --rerun-tasks --no-daemon --console=plain
.\gradlew.bat :app:lintRelease --no-daemon --console=plain
\.\gradlew.bat :app:assembleRelease --no-daemon --console=plain
```

- 当前既有基线：6 个 security 测试类、47 项 JVM 测试；G1 新增测试后必须更新 `.github/workflows/android-ci.yml` 的 `EXPECTED_JVM_TESTS`（须明确评审后再改，不能静默删测试/降数量）。
- 设备矩阵至少覆盖 API 26、27、28、34、35；完整执行 26–35 更佳。MUST 保存每项的真实命令、设备 API、结果、夹具类型；无执行记录的项目标为**未验证**，不得写成“通过”。
- 本地假服务、TLS/重定向夹具不得依赖公网；正向真机升级候选与发布证书相同但由发布人本机签名，测试证书不得提交仓库。

### 3.8 后续实现落点（仅设计，本轮不修改）

- `GitHubUpdater.kt`：严格版本/资产/digest/SHA256SUMS 解析；URL/重定向策略；下载上限、流式摘要、失败清理；`validateDownloadedApk` 接入摘要、包名/版本名/版本码与 API 分支签名校验。
- 新增纯 Kotlin 策略文件（名称建议 `update/UpdatePolicy.kt` 或拆分为 `UpdateUrlPolicy`/`UpdateMetadataPolicy`）：便于 JVM 测试；固定 `BT7274_RELEASE_CERT_SHA256` 放这里，**不要**改 `ProviderAccessPolicy.TIM_SIGNER_SHA256`。
- `MainActivity.kt`：统一错误模型、持久化待安装状态、授权返回/重建后恢复、统一 Release notes 展示；保留 `autoUpdate` 的 key/默认值与现有 UI 入口。
- `GitHubUpdater.ReleaseInfo`/`downloadApk()`/`validateDownloadedApk()` 的公开签名可按实现重构，但要保持调用方一致并补全测试；不触碰 Provider。

---

## 4. G2：发布签名管理

### 4.1 当前事实与原则

- **当前发布身份**：kyokosama 发布证书（单签名者，DN `CN=kyokosama, OU=BT7274, O=kyokosama, C=CN`，证书 SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`，v2+v3 签名，v1 未使用；RSA 4096 位）。
- **兼容性**：Android 覆盖安装要求同一包名与同一签名证书（或符合轮换策略的受信签名历史）。因此要保持现有用户升级兼容，必须继续使用同一 keystore/cert 身份签名；不得在 G 阶段生成或切换到新发布 key。
- **旧签名用户**：此前 debug/第三方重签版与本发布证书不同，不能靠正常覆盖升级迁移；应用层校验应按 fail-closed 拒绝自动更新，并在文案中说明需要手动卸载旧版/重装（用户自行承担本地数据清空风险）；不得静默卸载或改用 debug 包。
- **构建配置**：`app/build.gradle.kts` 当前 `release` 没有 `signingConfig`，`assembleRelease` 输出 unsigned。G2 **不自动覆盖**现有构建配置；若未来配置签名，必须由环境变量/受保护 secrets 注入，且在本阶段范围之外另行评审。
- **密钥不提交**：keystore、口令、私钥、CI token 不进入 Git、不进入 Actions artifact、不写进文档/终端日志/对话。当前仓库未发现被跟踪 keystore，但 `.gitignore` 未明确排除这些后缀，发布前检查必须主动扫描。

### 4.2 签名身份保留策略（G2 必守）

1. **固定指纹**：发布前检查签名 APK 的 signer 证书 SHA-256 是否等于上面的固定指纹；不相等就停止发布、不得修改 pin 或自动生成新 key 来“修复”。
2. **不更换签名身份**：不在流水线里生成新 release key；不使用 debug keystore/临时测试 key 作为正式资产；不把旧版与新证书混在同一个包名的普通更新通道。
3. **单签名者与方案**：要求一个 signer、v2 与 v3 签名验证通过（与现有样本一致；v1 未使用，签名命令显式关闭 v1）。不得用 v1-only；不得多签名者；带签名轮换历史（API 28+ 的 `hasPastSigningCertificates`）在本策略下拒绝/另行确认。
4. **不自动覆盖签名配置**：保持 Gradle release 产出 unsigned；签名由受控的 release job 或本机离线步骤完成。任何 Gradle `signingConfig`/CI secrets 接入改动必须单独评审，并保持无 secrets 的 PR CI 永远不能签名。
5. **记录指纹而非秘密**：可以记录证书 DN、证书 SHA-256、APK SHA-256 这些公开校验信息；不得记录 keystore 路径之外的敏感信息，不得记录口令/token。

### 4.3 日志与密钥卫生

- 签名步骤关闭 shell 调试（禁止 `set -x`），不打印 secret 环境变量、base64 密钥内容或带口令的命令行。
- 临时 keystore（例如 CI 解码后的文件）只写 `$RUNNER_TEMP`，用 `trap`/`finally` 无论成功失败都删除；本机离线方式也不要把 keystore 复制到仓库目录。
- 环境变量/文件口令通过工具的 `env:`/受保护输入传递，不在命令行直接拼接口令；上传 artifact 前确认不包含密钥文件、shell 历史或含 secret 的日志。
- GitHub Actions 签名 job 只允许 `workflow_dispatch` + 受保护 environment（要求人工审批），不让 fork PR/普通 pull_request 获得 secrets；PR 验证 workflow 权限保持 `contents: read`。
- 应用更新错误/日志不得输出带签名查询参数的 GitHub 下载 URL、token、keystore 路径或异常中可能泄露的原始 secret 值。

### 4.4 需要用户提供/确认的外部条件

下表中的条件没有满足前，G2/G3 的**签名发布路径保持未启用**；不得代填密钥、代猜口令或擅自换 key。

| 序号 | 需要用户提供或确认的事项 | 影响 | 建议/阻断规则 |
|---:|---|---|---|
| 1 | 正式发布 keystore 的可用位置、alias 与口令（只在本机/受保护 secret 中输入，不在仓库/聊天中传递） | 无它无法生成保留升级兼容性的签名 APK | **阻塞实际签名发布**；本轮不索取明文口令 |
| 2 | 确认 keystore 对应证书 SHA-256 仍为 `9ac4b32d...899498` | 任何差异都会使现有用户无法覆盖升级 | 不匹配即停止；不得自动换 pin/换 key |
| 3 | 确认签名执行方式：本机离线签名（当前推荐、无远程也可做）还是 GitHub 受保护 environment secrets | 决定 G3 工作流形态与权限边界 | 未确认前只做 unsigned CI；CI secrets 方案另评审 |
| 4 | 确认未来是否有意做签名身份轮换/迁移；当前阶段是否承诺不轮换 | 影响固定证书 pin 与用户迁移 | 默认不轮换；轮换需独立方案与公告 |
| 5 | 确认 GitHub 仓库 remote、推送/发布权限、Actions 启用状态及受保护分支/环境负责人 | 当前无 remote，Hosted Runner 未运行；无法验证 G3 云端门禁 | 用户提供 remote URL 与权限后由用户执行 push；本代理不 push |
| 6 | 确认目标 Release 都有 `digest`/`SHA256SUMS.txt`；确认缺摘要时的自动更新策略（建议拒绝并给 Release 页面） | G1 摘要策略与现有旧 Release 兼容性 | 建议 fail-closed；需用户确认后实现 |
| 7 | 确认渠道策略：稳定版是否完全忽略 prerelease；是否保留 beta/rc 渠道及命名 | 当前代码会回退选 prerelease；影响自动更新对象 | 默认仅稳定版自动更新；预发布不作为唯一最新 Release |
| 8 | 确认下一次实际发布的版本号/versionCode 与发布说明文件（本轮维持 5.2.0/38 不变） | 影响 CI 版本断言、tag/APK 文件名/摘要文件名 | 由用户明确版本后再改；本文不升级 |
| 9 | 确认发布说明的最终审阅人、存放位置与是否允许写入动态 SHA-256 区块 | G3 Release Notes 门禁与产物归档 | 建议由同一 Release 的已审说明生成，并附校验和 |
| 10 | 确认是否允许将签名产物作为 GitHub Actions artifact 归档（仓库公开时的可见性） | 产物访问范围；密钥绝不可入库/入 artifact | 产物只保留签名 APK/校验和/公开报告；密钥永不归档 |
| 11 | 确认发布/回滚审批人及紧急下架权限（删除/下架 GitHub Release/资产） | 事故处置时效 | 必须明确负责人；本代理不执行发布/下架操作 |
| 12 | 确认是否接受新增打包/签名工具配置或发布脚本另开工程变更 | 本阶段只允许新增本文档 | 另开 PR/评审，不与 G 文档混改 |

---

## 5. G3：发布自动化设计

### 5.1 当前 `.github/workflows/android-ci.yml` 清单

| 项目 | 当前实现 | 评估 |
|---|---|---|
| 触发 | `pull_request`；push 仅 `round3/engineering-excellence`；`workflow_dispatch` | 合并到 `main` 后需另行调整触发范围；当前无 tag 发布触发 |
| 权限 | `contents: read` | 不能创建 Release；这是当前 PR CI 的正确最小权限 |
| Runner/环境 | `ubuntu-latest`、JDK 17、Android SDK platform 35/build-tools 35.0.0/platform-tools；动作版本为 checkout v7 / setup-java v6 / setup-android v4 / setup-gradle v5 / upload-artifact v7 | 已在 Hosted Runner 实跑通过（run 52338712076，head `2443b5d`）；仅只读 unsigned CI |
| Stub | 检查并验证仓库内 `app/libs/xposed-api-stub-1.5.jar` | 已配置；stub/本地 jar 的跟踪策略另行处理 |
| JVM 测试 | `./gradlew testReleaseUnitTest --rerun-tasks`，强制重跑；Python 检查 XML 总数 `97` 且 failures/errors/skips 为 0 | 已配置并在 Hosted Runner 通过；新测试后必须明确更新数量 |
| Release 构建 | `./gradlew assembleRelease` | 已配置，只产出 unsigned 验证包 |
| APK 检查 | 大小 100 KiB–50 MiB；`aapt2 dump badging` 必须匹配 `com.bt7274`、`versionCode=38`、`versionName=5.2.0`；`apksigner verify` 必须失败且输出 `DOES NOT VERIFY` | 已配置；版本断言硬编码，版本升级时必须同步修改；只检查“期望未签名”，没有验证任何正式签名 |
| Lint | `./gradlew lintRelease` | 已配置；仅 Android Lint；无 ktlint/detekt/spotless/依赖锁定 |
| 签名 | 无 | **待实现**；不能在无 secrets 的 PR CI 中实现 |
| SHA-256 / `SHA256SUMS.txt` | 无 | **待实现** |
| 签名证书检查 | 无（只断言 unsigned 验证失败） | **待实现**（签名后的 release job 或本机离线环节） |
| Release Notes 校验/归档 | 无 | **待实现**；当前归档只包含 CI 日志/测试报告/Lint 报告/unsigned APK |
| 产物归档 | `actions/upload-artifact@v7`，`if: always()`，保留 14 天，包含 `ci-logs/`、测试 XML/报告、Lint 报告、unsigned APK | 已配置并在 Hosted Runner 成功上传；不含签名产物、校验和、发布说明 |
| Hosted Runner 实测 | run 52338712076（head `2443b5d`）成功 | 已验证只读 unsigned CI；正式签名/Release 发布仍未实现/未验证 |

补充说明：

- 核对已提交基线 `4198625` 时，工作流 `EXPECTED_JVM_TESTS: "47"`；当前并行工作区已按实际 JVM 测试更新为 **99**（见顶部实现状态），第 128 行版本三元组断言保持 38/5.2.0，未升级版本。后续新增测试或用户决定升级版本时，必须在同一变更中经过评审更新这些期望值，不能沿用旧断言而让 CI 假绿/假红。
- 本地记录显示 `lintRelease` 在修复 `BigInteger#longValueExact` 的 NewApi 后通过；当前工作区 `lintRelease` 为 **0 errors / 184 warnings**（见 `QUALITY_BASELINE.md`）；warnings 当前不阻止构建。若未来把 `abortOnError`、基线或 warning 门禁收紧，需要单独评审，不混入本阶段。
- 当前 Hosted CI 只覆盖 JVM/构建层，不覆盖真机安装器、签名 secrets 或真实 Release 发布。

### 5.2 G3 目标流水线（门禁）

保持**PR/分支 CI 只读、无密钥**，另设受保护的候选发布流程（可在现有 workflow 增加 `workflow_dispatch` job，或新增工作流；实施前需用户确认）：

| 门禁 | 内容 | 当前 | 目标失败策略 |
|---|---|---|---|
| 1. 洁净构建 | 干净 checkout、JDK 17、Android SDK 35、仓库内 stub 可验证 | 当前 CI 已配置（未 hosted 验证） | 失败即阻断 |
| 2. JVM 回归 | 强制重跑 `testReleaseUnitTest`，校验测试数/失败/错误/跳过 | 当前 CI 47 项；G1 后更新期望 | 失败即阻断 |
| 3. Lint 与发布静态守卫 | `lintRelease`；`git diff --check`；版本/说明/密钥误跟踪扫描；无 secrets 的 PR 不签名 | 当前仅 lint；其余待实现 | 失败即阻断 |
| 4. Unsigned Release 构建 | `assembleRelease`，确认 `app-release-unsigned.apk`、大小、包名/版本、确为 unsigned | 当前 CI 已配置 | 失败即阻断 |
| 5. 签名 | 受保护 environment 或本机离线：只签第 4 步的 unsigned 包；保留原 unsigned 供审计；不生成/替换 key | 待实现 | 未签名/用户未确认 key 就不产出正式发布包 |
| 6. 签名证书检查 | `apksigner verify --verbose --print-certs --min-sdk-version 26 --max-sdk-version 35 --Werr`；单 signer、指纹固定、v2/v3 验证、badging 包名/版本一致 | 待实现 | 任一不符即废弃该产物，不覆盖旧 Release |
| 7. 校验和 | 对最终签名的规范 APK 计算 SHA-256；写 `SHA256SUMS.txt`（两空格格式）；可用 `sha256sum -c`/PowerShell 重算复核 | 待实现 | 不一致即阻断；归档校验和 |
| 8. Release Notes | 审阅过的版本说明文件必须存在、含版本号；生成含 SHA-256 的归档说明；不允许空/未知版本 | 待实现 | 缺失/版本不符即阻断 |
| 9. 归档 | 归档 unsigned（开发验证）、signed APK、`SHA256SUMS.txt`、签名验证/指纹报告、badging、测试/Lint 报告、Release Notes（永久排除 keystore/secret/log） | 当前已归档 unsigned/测试/Lint 日志（14 天） | 归档缺失/包含密钥即阻断；建议候选产物保留 30 天（评审决定） |
| 10. 发布 | 人工审阅后在 GitHub 创建 Release/上传资产并粘贴校验和；是否允许自动发布另行确认 | 不在当前 CI；本代理不执行 | 未审批不发布；发布后不改旧 tag/资产 |

### 5.3 发布前检查命令（用户可执行；不推送）

以下命令仅是**核对模板**，不是已创建脚本，也未在本轮执行。PowerShell 路径占位符 `<REPO_ROOT>`、`<JDK17_HOME>`、`<ANDROID_SDK>`、`<KEYSTORE_PATH>`、`<KEY_ALIAS>`、`<VERSION_NAME>`、`<VERSION_CODE>`、`<RELEASE_NOTES_FILE>` 需由用户替换；当前版本示例值仍是 `5.2.0` / `38`，不要因为套用模板而升级版本。请在可信本机执行，签名口令只在本机会话环境变量中输入，不写入命令记录/仓库。

```powershell
# 发布前本机预检（模板，不执行 push/release）
$ErrorActionPreference = "Stop"
$repo = "<REPO_ROOT>"
$versionName = "<VERSION_NAME>"       # 当前基线：5.2.0
$versionCode = "<VERSION_CODE>"       # 当前基线：38
if ($versionName -notmatch '^\d+\.\d+\.\d+(-(beta|rc)\.\d+)?$') { throw "versionName 格式非法" }
if ($versionCode -notmatch '^\d+$') { throw "versionCode 必须为十进制整数" }
$apkName = "BT7274-v$versionName.apk"
$notesFile = "<RELEASE_NOTES_FILE>"   # 后续由用户审阅的版本说明文件
$buildTools = Join-Path $env:ANDROID_HOME "build-tools\35.0.0"
Set-Location $repo
$env:JAVA_HOME = "<JDK17_HOME>"

# 0) 版本与说明来源一致性；禁止密钥文件被跟踪
$gradleText = Get-Content "app\build.gradle.kts" -Raw
if ($gradleText -notmatch "versionCode\s*=\s*$versionCode\b") { throw "versionCode 与 app/build.gradle.kts 不一致" }
$vn = [regex]::Escape("versionName = `"$versionName`"")
if ($gradleText -notmatch $vn) { throw "versionName 与 app/build.gradle.kts 不一致" }
if (-not (Test-Path -LiteralPath $notesFile -PathType Leaf)) { throw "缺少 Release Notes 文件: $notesFile" }
if (-not (Select-String -LiteralPath $notesFile -SimpleMatch $versionName -Quiet)) { throw "Release Notes 未出现版本 $versionName" }
$trackedFiles = git ls-files
if ($LASTEXITCODE -ne 0) { throw "git ls-files 失败" }
$trackedKeys = $trackedFiles | Where-Object { $_ -match '\.(jks|keystore|p12|pfx|pem|key)$' }
if ($trackedKeys) { throw "发现被跟踪的密钥/签名相关文件: $($trackedKeys -join ', ')" }
git diff --check
if ($LASTEXITCODE -ne 0) { throw "git diff --check 失败" }

# 1) 强制重跑 JVM 测试 + Lint + unsigned Release 构建（不签名）
.\gradlew.bat :app:testReleaseUnitTest --rerun-tasks :app:lintRelease :app:assembleRelease --no-daemon --console=plain
if ($LASTEXITCODE -ne 0) { throw "Gradle 预检失败" }

$unsigned = "app\build\outputs\apk\release\app-release-unsigned.apk"
if (-not (Test-Path $unsigned -PathType Leaf)) { throw "缺少 unsigned Release APK" }

# 2) APK badging：包名/版本必须一致
$aapt2 = Join-Path $buildTools "aapt2.exe"
$badging = & $aapt2 dump badging $unsigned
if ($LASTEXITCODE -ne 0) { throw "aapt2 dump badging 失败" }
$pkgLine = ($badging | Select-String '^package:' | Select-Object -First 1).Line
if ($pkgLine -notmatch "^package: name='com\.bt7274' versionCode='$([regex]::Escape($versionCode))' versionName='$([regex]::Escape($versionName))'") {
    throw "APK 包名/版本与预期不一致: $pkgLine"
}

# 3) unsigned 必须仍是 unsigned（apksigner 失败且报告 DOES NOT VERIFY）
$apksigner = Join-Path $buildTools "apksigner.bat"
$unsignedOut = & $apksigner verify --verbose --print-certs $unsigned 2>&1 | Out-String
$unsignedRc = $LASTEXITCODE
if ($unsignedRc -eq 0 -or $unsignedOut -notmatch 'DOES NOT VERIFY') {
    throw "预期 unsigned APK 但 apksigner 未表现为未签名"
}

# 4) 本机离线签名（只有用户确认 keystore 后执行；口令通过会话环境变量提供，不打印）
$env:BT7274_KEYSTORE = "<KEYSTORE_PATH>"
$env:BT7274_KEY_ALIAS = "<KEY_ALIAS>"
if (-not $env:BT7274_KS_PASS -or -not $env:BT7274_KEY_PASS) { throw "请先在本次会话中设置签名口令环境变量" }
$outDir = "release-out"
New-Item -ItemType Directory -Force $outDir | Out-Null
$aligned = Join-Path $outDir "aligned-unsigned.apk"
$signed = Join-Path $outDir $apkName
& (Join-Path $buildTools "zipalign.exe") -f -p 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }
& $apksigner sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --min-sdk-version 26 --ks $env:BT7274_KEYSTORE --ks-key-alias $env:BT7274_KEY_ALIAS --ks-pass env:BT7274_KS_PASS --key-pass env:BT7274_KEY_PASS --out $signed $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner sign 失败" }

# 5) 签名后验证：单签名者、固定证书指纹、v2/v3、包名/版本、API 26–35 验证范围
$verifyOut = & $apksigner verify --verbose --print-certs --min-sdk-version 26 --max-sdk-version 35 --Werr $signed 2>&1 | Out-String
if ($LASTEXITCODE -ne 0) { throw "签名后 apksigner verify 失败:`n$verifyOut" }
$pin = "9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498"
if ($verifyOut -notmatch "Number of signers: 1(\r?\n|$)") { throw "签名者数量不是 1" }
if ($verifyOut -notmatch "Signer #1 certificate SHA-256 digest: $pin") { throw "签名证书指纹不匹配固定发布证书" }
if ($verifyOut -notmatch "Verified using v2 scheme \(APK Signature Scheme v2\): true") { throw "v2 签名未验证通过" }
if ($verifyOut -notmatch "Verified using v3 scheme \(APK Signature Scheme v3\): true") { throw "v3 签名未验证通过" }
$signedBadging = & $aapt2 dump badging $signed
if ($LASTEXITCODE -ne 0) { throw "签名 APK badging 失败" }
$signedPkgLine = ($signedBadging | Select-String '^package:' | Select-Object -First 1).Line
if ($signedPkgLine -notmatch "^package: name='com\.bt7274' versionCode='$([regex]::Escape($versionCode))' versionName='$([regex]::Escape($versionName))'") {
    throw "签名 APK 包名/版本与预期不一致: $signedPkgLine"
}

# 6) 生成并复核 SHA256SUMS.txt（两空格格式）
$sha = (Get-FileHash -Algorithm SHA256 -LiteralPath $signed).Hash.ToLowerInvariant()
$sumsPath = Join-Path $outDir "SHA256SUMS.txt"
"$sha  $apkName" | Set-Content -Encoding ascii -LiteralPath $sumsPath
$expected = (Get-Content -Raw -LiteralPath $sumsPath).Trim()
$actual = "$((Get-FileHash -Algorithm SHA256 -LiteralPath $signed).Hash.ToLowerInvariant())  $apkName"
if ($expected -ne $actual) { throw "SHA256SUMS.txt 复核失败" }

# 7) 归档公开验证报告和带校验和的 Release Notes 候选
$verifyOut | Set-Content -Encoding utf8 -LiteralPath (Join-Path $outDir "signature-verify.txt")
$badging | Set-Content -Encoding utf8 -LiteralPath (Join-Path $outDir "apk-badging.txt")
$notesBody = Get-Content -Raw -LiteralPath $notesFile
$notesOut = Join-Path $outDir "RELEASE_NOTES.md"
@(
    $notesBody.TrimEnd(),
    "",
    "## 校验值",
    "",
    "APK：$apkName",
    "",
    "SHA-256：$sha"
) | Set-Content -Encoding utf8 -LiteralPath $notesOut
Write-Host "PRE_RELEASE_OK: $signed"
Write-Host "SHA256: $sha"
```

> 说明：脚本中的 `zipalign -p`、`apksigner sign` 参数与 `apksigner verify --Werr` 均需在本机 Android SDK 35 build-tools 上实际跑通；本轮未执行或修改该模板。离线命令之间不要插入 `git push`、`gh release create` 或自动上传步骤。

GitHub Actions 中的只读 PR 检查可继续保持：

```bash
./gradlew :app:testReleaseUnitTest --rerun-tasks --no-daemon --console=plain
./gradlew :app:lintRelease --no-daemon --console=plain
./gradlew :app:assembleRelease --no-daemon --console=plain
APK="app/build/outputs/apk/release/app-release-unsigned.apk"
"$ANDROID_HOME/build-tools/35.0.0/aapt2" dump badging "$APK"
```

### 5.4 建议的候选发布工作流（示意，不在本轮提交）

原则：**PR CI 与签名分离**。下面只是建议骨架，落库前需用户确认 keystore/受保护 environment/审批人和 artifact 规则；本轮不给 `.github/workflows` 增减任何文件。签名 job 只通过 `workflow_dispatch` 触发并绑定受保护 environment；没有任何 `contents: write` 权限，因此它只能归档产物，不能自行创建 Release。

```yaml
name: BT7274 Release Candidate

on:
  workflow_dispatch:
    inputs:
      version:
        description: "Version name, e.g. 5.2.0 (not bumped by this workflow)"
        required: true
      notes_file:
        description: "Reviewed release notes markdown path in the repo"
        required: true

permissions:
  contents: read

jobs:
  verify-unsigned:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with: { distribution: temurin, java-version: "17" }
      - uses: android-actions/setup-android@v4
      - run: |
          set -euo pipefail
          printf 'y\ny\ny\ny\ny\ny\ny\ny\ny\ny\n' | sdkmanager --licenses >/dev/null
          sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"
      - uses: gradle/actions/setup-gradle@v5
      - run: |
          set -euo pipefail
          test -s app/libs/xposed-api-stub-1.5.jar
          chmod +x gradlew
          ./gradlew :app:testReleaseUnitTest --rerun-tasks --no-daemon --console=plain
          ./gradlew :app:lintRelease --no-daemon --console=plain
          ./gradlew :app:assembleRelease --no-daemon --console=plain
      - name: Verify unsigned artifact and version
        run: |
          set -euo pipefail
          APK="app/build/outputs/apk/release/app-release-unsigned.apk"
          test -f "$APK"
          test -f "${{ inputs.notes_file }}"
          grep -Fq "${{ inputs.version }}" "${{ inputs.notes_file }}"
          AAPT2="$ANDROID_HOME/build-tools/35.0.0/aapt2"
          "$AAPT2" dump badging "$APK" | tee apk-badging.txt
          # 这里应使用与 build.gradle.kts 及 inputs.version 一致的版本断言；
          # 具体版本号由用户在发版评审时确认，不在此示例中自动升级。
          if "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify "$APK" >/dev/null 2>&1; then
            echo "ERROR: unsigned candidate unexpectedly verifies"; exit 1
          fi
      - uses: actions/upload-artifact@v7
        with:
          name: bt7274-unsigned-${{ github.run_id }}
          path: |
            app/build/outputs/apk/release/app-release-unsigned.apk
            app/build/test-results/testReleaseUnitTest/
            app/build/reports/lint-results-release.*
            apk-badging.txt
          retention-days: 7

  sign-verify:
    needs: verify-unsigned
    if: github.event_name == 'workflow_dispatch'
    runs-on: ubuntu-latest
    environment: release-signing   # 需用户配置受保护 environment/审批人
    steps:
      - uses: actions/checkout@v7
      # 为简化示意省略 JDK/Android SDK 安装；实际应固定 JDK 17 + SDK 35/build-tools 35.0.0
      - uses: actions/download-artifact@v4
        with: { name: "bt7274-unsigned-${{ github.run_id }}", path: rc }
      - name: Sign and verify (secrets must be configured by the user)
        env:
          KEYSTORE_BASE64: ${{ secrets.BT7274_RELEASE_KEYSTORE_BASE64 }}
          KEYSTORE_PASSWORD: ${{ secrets.BT7274_RELEASE_KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.BT7274_RELEASE_KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.BT7274_RELEASE_KEY_PASSWORD }}
        run: |
          set -euo pipefail
          umask 077
          KS="$RUNNER_TEMP/bt7274-release.jks"
          trap 'rm -f "$KS"' EXIT
          printf '%s' "$KEYSTORE_BASE64" | base64 -d > "$KS"
          BT="$ANDROID_HOME/build-tools/35.0.0"
          APK_NAME="BT7274-v${{ inputs.version }}.apk"
          mkdir -p release-out
          "$BT/zipalign" -f -p 4 rc/app/build/outputs/apk/release/app-release-unsigned.apk release-out/aligned.apk
          "$BT/apksigner" sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --min-sdk-version 26 --ks "$KS" --ks-key-alias "$KEY_ALIAS" --ks-pass env:KEYSTORE_PASSWORD --key-pass env:KEY_PASSWORD --out "release-out/$APK_NAME" release-out/aligned.apk
          "$BT/apksigner" verify --verbose --print-certs --min-sdk-version 26 --max-sdk-version 35 --Werr "release-out/$APK_NAME" | tee release-out/signature-verify.txt
          grep -Fq "Number of signers: 1" release-out/signature-verify.txt
          grep -Fq "Signer #1 certificate SHA-256 digest: 9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498" release-out/signature-verify.txt
          grep -Fq "Verified using v2 scheme (APK Signature Scheme v2): true" release-out/signature-verify.txt
          grep -Fq "Verified using v3 scheme (APK Signature Scheme v3): true" release-out/signature-verify.txt
          sha="$(sha256sum "release-out/$APK_NAME" | awk '{print $1}')"
          printf '%s  %s\n' "$sha" "$APK_NAME" > release-out/SHA256SUMS.txt
          (cd release-out && sha256sum -c SHA256SUMS.txt)
          {
            cat "${{ inputs.notes_file }}"
            printf '\n## 校验值\n\n```text\n%s  %s\n```\n' "$sha" "$APK_NAME"
          } > release-out/RELEASE_NOTES.md
      - uses: actions/upload-artifact@v7
        with:
          name: bt7274-release-candidate-${{ github.run_id }}
          path: release-out/
          retention-days: 30
```

> 该 YAML 只是工作流建议，存在简化（未完整展开 JDK/SDK 初始化、artifact 路径、版本断言和环境审批设置），不应直接当成本轮已落库的可用流水线。签名 secrets 必须由用户配置在受保护 environment；artifact 不应包含 keystore/隐藏文件。最终 GitHub Release 发布由人工依据归档产物完成，或另行增加经过安全评审的发布 job。

### 5.5 版本号、渠道、tag、资产与 Release Notes 约定

| 项目 | 约定 | 当前基线/状态 |
|---|---|---|
| 当前版本 | `versionName=5.2.0`，`versionCode=38`；本文与 G 阶段不擅自升级 | 已核对 `app/build.gradle.kts:15-16`；CI 断言也是 38/5.2.0 |
| 版本名规则 | 大版本 = UI/整体大幅重做；次版本 = 新功能；修订号 = 修复/兼容/性能/打包调整；`versionCode` 每次严格递增、不复用 | 与 README:216-221 一致 |
| 稳定版 tag | `v<versionName>`（如当前对应 `v5.2.0`）；不得移动/重指已发布 tag | 当前仓库无 tag（`git tag --list` 为空） |
| 预发布 tag | `v<versionName>-beta.<N>` / `-rc.<N>`，同时把 GitHub Release 标为 prerelease | 当前稳定通道会回退选择 prerelease；G1 修复前不要以 prerelease 作为唯一最新版 |
| 稳定资产名 | `BT7274-v<versionName>.apk`；唯一候选 | 既有命名惯例；当前选择器未严格绑定 |
| 校验文件 | `SHA256SUMS.txt`，一行 `<64hex>  BT7274-v<versionName>.apk` | 待 G3 生成；同时建议 GitHub asset `digest` 保留 |
| Release 标题/说明 | 建议 `BT7274 v<versionName>`；说明由用户审阅的 `<RELEASE_NOTES_FILE>` 产生，包含版本、更新内容、兼容性/签名迁移提示、已知问题；归档时附 SHA-256 | 当前没有自动生成/校验；现有 GitHub Release 由人工维护 |
| 渠道 | 默认 stable 只自动接收非 prerelease；beta/rc 未实现独立渠道设置前不自动进入稳定通道 | 当前实现会 fallback prerelease，需在 G1 修复 |
| 不覆写规则 | 已发布 tag、资产、校验和、Release 说明不原地覆盖；修复必须递增版本号/versionCode 并新建 Release | 发布纪律，需用户确认执行 |
| 版本与 tag 一致 | Release tag `v<versionName>`、APK `versionName`、资产名、说明版本四者一致；不满足就拦截 | G1/G3 目标 |
| API/版本范围 | `minSdk=26`、`targetSdk=34`、`compileSdk=35`，JDK 17，build-tools 35.0.0 | 当前配置；更新测试矩阵覆盖 API 26–35 |

### 5.6 人工发布前检查清单（全部为待执行项）

- [ ] 用户已确认本次版本名/versionCode（当前基线不改；发版时同步 `app/build.gradle.kts` 与 CI 断言）。
- [ ] G1 已实现并验证：摘要/大小/HTTPS/重定向/签名/防降级/安装恢复/更新说明；G1 验收矩阵逐项有证据。
- [ ] G2 外部条件已确认：固定证书指纹匹配、密钥保管人/口令输入方式、不轮换签名身份。
- [ ] 审查 Release notes 文件：版本一致、包含用户可见变更、兼容性/签名迁移提示、无密钥/token。
- [ ] `git status` 干净（除已评审变更）；`git diff --check` 无空白错误；没有 `.jks/.keystore` 被跟踪。
- [ ] 强制重跑 JVM 测试全通过；测试数量与 CI 期望一致。
- [ ] `lintRelease` 通过；新增静态守卫（若有）通过。
- [ ] `assembleRelease` 重新构建 unsigned；badging 显示包名 `com.bt7274` 与目标 versionName/versionCode；大小在范围内；apksigner 报告 unsigned。
- [ ] 用正式 keystore 签名（受控环境）；签名后 `apksigner verify --min-sdk-version 26 --max-sdk-version 35 --Werr` 通过 v2/v3、单签名者、指纹固定；人工确认 badging。
- [ ] `SHA256SUMS.txt` 和 GitHub asset `digest`（发布后/上传时）一致；签名 APK 名规范唯一；未上传 `.part`/`.idsig` 干扰候选。
- [ ] 工作流/归档包含全部公开报告，不含 keystore、password、token、带查询串的下载 URL。
- [ ] 在 GitHub 上填写 Release notes/tag/资产；由审批人人工发布稳定版或预发布版；发布后复核资产 SHA-256 和指纹。
- [ ] 记录发布证据：commit、workflow run、版本/tag、APK SHA-256、证书 SHA-256、产物归档链接；未在 Hosted Runner 跑过的项目明确标“未验证”。

### 5.7 回滚与事故处置策略

#### 5.7.1 发错版/坏包（已发布但尚未扩散）

1. **先止损，不原地换包**：从 GitHub Release 移除/下架错误 APK 资产（或删除该 Release；按 GitHub 实际可用操作执行）。不要仅把 Release 改为 prerelease 就认为安全：当前 `GitHubUpdater.checkLatest()` 在没有正式版时会回退选择 prerelease（`GitHubUpdater.kt:110-116`），旧客户端仍可能拿到它。
2. **不覆盖已发布资产/复用 tag**：删除或下架后不要用同一 tag/同一文件名重新上传不同字节；G1 的摘要/签名校验会让旧元数据与新资产不一致，且破坏审计。修复版用新的递增 `versionCode`/versionName/tag 新 Release。
3. **修复必须走同一门禁**：紧急修复也跑测试、Lint、unsigned/签名/证书/摘要/Notes 检查；不能跳过签名校验或手工降低版本断言。若修复版正在准备中，可在项目渠道发布“请暂勿更新/使用”的说明。
4. **已安装错误版的用户**：更新器防降级（`versionCode` 必须递增）意味着不能用旧版自动回滚；应尽快发布同一发布证书签名的更高版本修复包。若必须让用户回到旧版，只能由用户手动卸载/重装旧签名 APK（会清应用私有数据），不得修改更新器绕过防降级；需在公告中明确数据影响。
5. **旧客户端限制**：当前已发布客户端没有摘要/证书校验，已经下载/排队中的文件无法在服务端即时撤回；下架 Release/资产只阻止新下载，不能“远程卸载”已装版本。G1 落地前的发布必须更谨慎、优先尽快完成 G1。

#### 5.7.2 签名/密钥事故

- 发现密钥可能泄露：立即停止签名/发布，撤销 GitHub token/受保护 environment secrets，检查日志/artifact；不要使用新 key 直接同一包名静默“更新”（旧用户无法覆盖，且会破坏身份预期）。
- 保留公开证据（cert fingerprint、artifact hash、时间和操作记录），但不得公开口令/私钥；由用户决定独立的安全迁移方案（可能需要新签名/新包名/重新安装指引）。G2 默认不授权任何签名轮换。

#### 5.7.3 CI/文档/流程回退

- 本阶段文档与后续工作流改动应可审查、可 revert；工作流无写权限，回退不会影响已发布资产。后续若要修改/撤销 workflow，先停用发布触发，再按变更评审回退（由维护者执行 `git revert` 等；本代理不执行 commit/push）。
- 回退文档或 CI 失败不得回退/覆盖已经发布的 APK、tag、校验和；发布记录必须保留可追溯性。
- 失败恢复检查：坏 Release 下架后，客户端 `checkLatest` 不应选择该资产（无 APK 时仅提示并给 Release 页面）；新版本发布后先验证 SHA-256/证书/安装包信息，再恢复推广。

---

## 6. 实施顺序与阶段 G 退出条件

| 顺序 | 事项 | 当前状态 | 完成证据 |
|---:|---|---|---|
| 0 | 本设计/现状基线文档（`docs/engineering/RELEASE_PIPELINE.md`） | 本次新增 | 文件存在且仅新增此文件 |
| 1 | 用户确认 G2 外部条件（keystore 身份、签名执行方式、渠道/缺摘要策略、发布审批人） | 外部待确认 | 用户书面确认；不改仓库/不泄露密钥 |
| 2 | G1 纯策略：严格版本/资产/期望摘要/URL/大小/证书摘要规则 + JVM 测试 | 待实现 | 测试通过；不触碰 Provider/autoUpdate 默认值 |
| 3 | G1 集成：下载重定向/限容/流式摘要/失败清理 + APK 校验（API 分支）+ 安装恢复/更新说明 | 待实现 | G1-A01…A30 矩阵有证据 |
| 4 | G1 真机/模拟器矩阵 API 26–35（至少边界 26/27/28/34/35） | 未验证 | 记录设备/API/夹具/结果；无证据项标未验证 |
| 5 | G3 发布守卫与受保护签名流程（先本机或受保护 workflow；不改 PR 只读 CI 边界） | 待实现/未验证 | Hosted Runner 实跑日志、签名证书/摘要/Notes 归档 |
| 6 | 发布前证据复核与正式发布（用户授权；本代理本轮不做） | 未执行 | Release 资产/校验和/指纹可追溯 |

**阶段 G 当前完成度（按本文核对的已提交基线）：设计文档完成；G1/G2/G3 实现均未完成，不能宣称更新安全已达标或发布流水线已自动化。** 并行工作区中的未提交改动须另行 review、验证并在后续文档修订中登记。只有以下条件同时满足才可勾选阶段 G 退出：

- G1 验收矩阵全部有执行证据（JVM + API 26–35 分支真机/模拟器 + 可选安装流程）；
- 现有 47 项安全测试不回归，新测试纳入 CI，无测试数量静默削减；
- 发布前未发现被跟踪密钥/泄露日志，固定证书指纹经用户确认并写入应用校验；
- Hosted GitHub Actions 实际上运行并归档成功证据；无 remote 时只能标“未验证”，不得写“CI 已通过”；
- 版本仍按用户决定管理；本阶段文档不改版本。

---

## 7. 未验证事项与证据边界

| 未验证/未执行项 | 原因 | 后续如何验证 |
|---|---|---|
| GitHub Hosted Runner 运行当前 CI | 当前 `git remote -v` 为空，未推送到 GitHub | 用户配置 remote/push 后观察 Actions 实际运行并保存日志 |
| 真实 GitHub Releases API 的 asset `digest` 当前字段表现、CDN 重定向 host 序列 | 本次仅静态读代码/文档，未联网访问 GitHub；允许 host 列表是设计建议 | 在受控环境请求固定仓库 API/Release，抓取重定向链并记录；未验证前不得声称 host 已实测 |
| G1 新校验/清理/恢复代码 | G1 仅设计，当前代码没有这些能力 | 实现后按 G1-A01…A30 执行，逐项标注 |
| API 26–35 更新器签名分支 | 仅 `ROUND2_FINAL_VERIFICATION.md` 有 Android 17 设备上的 Provider 证据，非更新器矩阵 | API 26/27 + 28–35 真机/模拟器夹具验收 |
| 当前签名 APK 的更新端到端安装（含 API 26/27） | 本轮未构建/未安装；只对既有样本运行了 `apksigner verify` | 用受控的更高版本签名候选做系统安装器验收 |
| G3 签名 job/secret 流程 | 未配置 secrets、未改 workflow，无法执行 | 用户确认 keystore/environment 后另开受保护 release workflow 实跑 |
| 真实 Release 发布/下架/回滚演练 | 本轮禁止发布/推送 | 发布审批时按回滚策略在测试仓库或草稿流程演练 |
| 真实 GitHub Release Notes 展示的端到端 UI | G1 仅设计，当前仅手动路径弹窗/本地 Changelog | 实现后做 UI/仪器测试与真机走查 |
| 当前工作树中其他并行改动（如原型 Hook） | 不属于本文件范围，未修改 | 由对应任务负责人验证；阶段 G 验收只看其自身/既有基线不回归 |

**本次未执行的命令/动作**：未运行 Gradle 测试/Lint/assemble，未修改 `.github/workflows/android-ci.yml`，未修改任何源码/现有文档/测试/构建文件，未创建签名/发布脚本，未执行 `git commit`/`git push`/`gh release`，未上传任何资产。仅进行了只读代码、文档、git 状态与既有签名 APK 样本的 `apksigner` 核对。

---

## 8. 参考文件与关键证据

| 文件/证据 | 用途 |
|---|---|
| [GitHubUpdater.kt](../../app/src/main/java/com/bt7274/update/GitHubUpdater.kt) | 当前版本检查、资产选择、`downloadApk`（L155-203）、`validateDownloadedApk`（L209-220）、安装器（L226-240）的直接证据 |
| [UpdateFileProvider.kt](../../app/src/main/java/com/bt7274/update/UpdateFileProvider.kt) | 只读 provider、文件名校验、canonical 目录约束（L22-30） |
| [MainActivity.kt](../../app/src/main/java/com/bt7274/ui/MainActivity.kt) | 自动检测（L184-185）、更新日志弹窗（L3908-3932）、授权返回恢复（L3934-3948）、更新检查/下载/安装（L4957-5073） |
| [AndroidManifest.xml](../../app/src/main/AndroidManifest.xml) | `INTERNET`/`REQUEST_INSTALL_PACKAGES`（L6-7）、`UpdateFileProvider` 声明（L27-31） |
| [app/build.gradle.kts](../../app/build.gradle.kts) | 当前版本 `5.2.0/38`（L11-16）、release 没有 `signingConfig`（L19-23） |
| [android-ci.yml](../../.github/workflows/android-ci.yml) | 当前只读 CI：测试数量 47、unsigned 验证、包名/版本断言、Lint、artifact 归档（L17-167） |
| [Changelog.kt](../../app/src/main/java/com/bt7274/ui/Changelog.kt) | 本地更新日志及当前 38/5.2.0 条目（L7-18, 164） |
| [PUBLISHING.md](../../PUBLISHING.md) | 历史发布说明；其中 debug/旧版本示例不代表当前发布规范，且 `.gitignore` 的 keystore 排除说明与实际不一致 |
| [README.md](../../README.md) | 历史版本/下载说明及“只用 HTTPS”表述；与当前下载器实现存在文档漂移（L79-82, L161） |
| [ROUND3_STAGE1_AUDIT.md](../ROUND3_STAGE1_AUDIT.md) | P1-R1 当前更新器的静态审计依据（约 L537-567）、Stage 4 修复方向及历史 CI 快照（约 L375-479）；其“无 CI”早于当前 `android-ci.yml` 提交 |
| [ROUND2_FINAL_VERIFICATION.md](../ROUND2_FINAL_VERIFICATION.md) | Round 2 Provider 时钟/状态/IPv6 安全协议和旧 API 未验证边界（L45-70, L167-176）；G 阶段不得回归 |
| [OPTIMIZATION_FINAL_REPORT.md](../OPTIMIZATION_FINAL_REPORT.md) | 既有 5.2.0 构建的签名证书指纹记录（L18） |
| 既有已签名 v5.2.0 样本的 `apksigner verify --print-certs` 输出 | 本次只读核对：单签名者、v2/v3=true、v1/v3.1/v4=false、证书指纹 `9ac4...899498`；样本不在仓库跟踪范围内 |

---

**一句话结论：**阶段 G 的设计基线已经明确，但当前仍是“能检查/能下载/能装”的旧更新器 + 只读未签名 CI；在 G1 的摘要/签名/传输/恢复实现与测试、G2 的签名身份确认、G3 的受保护签名/校验和/发布说明/Hosted Runner 实证完成之前，不能宣称 P1-R1 已修复或发布流水线已自动化。
