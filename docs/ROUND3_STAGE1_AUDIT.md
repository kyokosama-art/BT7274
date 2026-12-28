# BT7274 Round 3 — Stage 1 工程现状审计

> 审计性质：只读现状审计。**未修改任何业务源码、配置、现有文档或工作流；未生成 APK；未推送远端；未进入 Stage 2。**
> 审计基线：`round3/engineering-excellence` @ `8320b0cd309d222750a201b4b5c0125f8c72dfed`（Round 2 最终验收提交）。
> 本报告为 Stage 1 唯一新增交付文档；完整命令日志位于工作区 `work/round3/`（项目仓库外，不进入 Git）。

## 1. 审计环境

| 项目 | 实际值 |
|---|---|
| 工作目录 | `work/ui2_stage2/bt7274-ui20` |
| 主机/系统 | Windows 11 10.0 amd64（Gradle 输出） |
| Java | Eclipse Adoptium / Temurin `17.0.21.1+2`（`JAVA_HOME=C:\tools\jdk\jdk-17.0.21.1+2`） |
| Android SDK | `ANDROID_HOME=C:\tools\android-sdk`；compileSdk 35 / build-tools 35（AGP 配置） |
| Gradle 执行方式 | Git Bash（PortableGit `1.3.0\bin\bash.exe`）执行 `./gradlew`；`GRADLE_USER_HOME=work/gradle_clean`（隔离缓存；wrapper 8.11.1 发行包从既有用户缓存复制到该工作区缓存，不修改项目文件） |
| 设备/真机 | Stage 1 未连接/未操作真机、未安装 APK；真机验证不在本阶段范围 |
| 审计方式 | Git/文件树读取、Gradle wrapper 实际执行、源码静态审查；未构建/打包 APK |

环境说明：使用隔离 `GRADLE_USER_HOME` 是为了复现项目而避免用户级 Gradle 缓存状态影响；项目 Gradle 配置保持原样（`org.gradle.daemon=false`）。

## 2. Git 基线

执行时的原始输出：

```text
$ git status --short
（无输出）

$ git log -5 --oneline
8320b0c docs: record ASCII-strict IPv6 numeric validation and 47-test verification
b189e9b Round 2: reject Unicode digits in IPv6/IPv4/port literals with ASCII-only checks
d6fe372 docs: update Round 2 final verification for Bundle status and IPv6 syntax fixes
8fbbc9a Round 2 final review fixes: strict Bundle status type handling and real IPv6 literal validation
a785991 docs: add Round 2 final verification report

$ git branch --show-current
round3/engineering-excellence

$ git rev-parse HEAD
8320b0cd309d222750a201b4b5c0125f8c72dfed
```

- 基线检查通过：HEAD 与 Round 2 验收基线一致；审计开始时工作区 clean。
- 本报告写入后的最终状态：仅新增 `?? docs/ROUND3_STAGE1_AUDIT.md`（详见最终交付说明），不提交、不推送。

## 3. 工程结构

### 3.1 完整项目目录树

排除目录名：`.git`、`build`、`.gradle`、`.idea`。包含隐藏文件 `.gitignore` 及 `.kotlin/sessions/`。文件数：**165**（含 `app/libs/xposed-api-stub-1.5.jar`、文档与测试探针）。`[size]` 为字节数。

```text
ROOT: work/ui2_stage2/bt7274-ui20
FILES: 165

.gitignore  [574]
.kotlin/
.kotlin/sessions/
app/
app/build.gradle.kts  [996]
app/libs/
app/libs/xposed-api-stub-1.5.jar  [9234]
app/src/
app/src/main/
app/src/main/AndroidManifest.xml  [1781]
app/src/main/assets/
app/src/main/assets/xposed_init  [21]
app/src/main/java/
app/src/main/java/com/
app/src/main/java/com/bt7274/
app/src/main/java/com/bt7274/backup/
app/src/main/java/com/bt7274/backup/BackupManager.kt  [6673]
app/src/main/java/com/bt7274/Config.kt  [12233]
app/src/main/java/com/bt7274/ConfigProvider.kt  [11138]
app/src/main/java/com/bt7274/diagnostics/
app/src/main/java/com/bt7274/diagnostics/DiagnosticsStore.kt  [10431]
app/src/main/java/com/bt7274/HookEntry.kt  [10057]
app/src/main/java/com/bt7274/hooks/
app/src/main/java/com/bt7274/hooks/AntiRecallHook.kt  [14672]
app/src/main/java/com/bt7274/hooks/AntiUpdateHook.kt  [2202]
app/src/main/java/com/bt7274/hooks/ArkClickHook.kt  [2709]
app/src/main/java/com/bt7274/hooks/AutoSendOriginalPhotoHook.kt  [1947]
app/src/main/java/com/bt7274/hooks/CardFallbackHook.kt  [6894]
app/src/main/java/com/bt7274/hooks/ChannelProxyHook.kt  [1851]
app/src/main/java/com/bt7274/hooks/ChatInputHintHook.kt  [1937]
app/src/main/java/com/bt7274/hooks/DisableCrashReportHook.kt  [1881]
app/src/main/java/com/bt7274/hooks/DisableLeftSwipeVibrateHook.kt  [1592]
app/src/main/java/com/bt7274/hooks/FeatureUnlockHook.kt  [2493]
app/src/main/java/com/bt7274/hooks/FlashPicHook.kt  [2140]
app/src/main/java/com/bt7274/hooks/FullTroopJoinTimeHook.kt  [2454]
app/src/main/java/com/bt7274/hooks/GalleryBgHook.kt  [1367]
app/src/main/java/com/bt7274/hooks/HideFrameTabUnreadHook.kt  [2167]
app/src/main/java/com/bt7274/hooks/HideQZoneBannerHook.kt  [1327]
app/src/main/java/com/bt7274/hooks/IdentityHook.kt  [5234]
app/src/main/java/com/bt7274/hooks/LinkJumpHook.kt  [2178]
app/src/main/java/com/bt7274/hooks/LinkRouter.kt  [9899]
app/src/main/java/com/bt7274/hooks/MiniAppHook.kt  [12367]
app/src/main/java/com/bt7274/hooks/NoAppletHook.kt  [4042]
app/src/main/java/com/bt7274/hooks/OffRelationshipHook.kt  [2751]
app/src/main/java/com/bt7274/hooks/QZoneAdHook.kt  [1407]
app/src/main/java/com/bt7274/hooks/QZoneVipTipHook.kt  [1722]
app/src/main/java/com/bt7274/hooks/RemoveDotOneHook.kt  [1692]
app/src/main/java/com/bt7274/hooks/RemoveQbossAdHook.kt  [2953]
app/src/main/java/com/bt7274/hooks/RemoveSelectedMediaHook.kt  [1196]
app/src/main/java/com/bt7274/hooks/RemoveShareLimitHook.kt  [4069]
app/src/main/java/com/bt7274/hooks/ShowAccurateGaggedTimeHook.kt  [1966]
app/src/main/java/com/bt7274/hooks/SortAtListHook.kt  [2945]
app/src/main/java/com/bt7274/hooks/TimEntryHook.kt  [4803]
app/src/main/java/com/bt7274/hooks/TimProfileSelectableHook.kt  [1614]
app/src/main/java/com/bt7274/hooks/TroopTitleUnlockHook.kt  [23498]
app/src/main/java/com/bt7274/hooks/UnlockLeftSlipHook.kt  [1250]
app/src/main/java/com/bt7274/hooks/YearReportHook.kt  [2535]
app/src/main/java/com/bt7274/L.kt  [2273]
app/src/main/java/com/bt7274/rules/
app/src/main/java/com/bt7274/rules/RuleEngine.kt  [8037]
app/src/main/java/com/bt7274/security/
app/src/main/java/com/bt7274/security/ProviderAccessPolicy.kt  [3623]
app/src/main/java/com/bt7274/security/ReportProtocol.kt  [2193]
app/src/main/java/com/bt7274/security/ReportRateLimiter.kt  [1657]
app/src/main/java/com/bt7274/security/ResolveUrlValidator.kt  [6730]
app/src/main/java/com/bt7274/security/TelemetryPayloadValidator.kt  [11001]
app/src/main/java/com/bt7274/Telemetry.kt  [9065]
app/src/main/java/com/bt7274/ui/
app/src/main/java/com/bt7274/ui/Changelog.kt  [16077]
app/src/main/java/com/bt7274/ui/data/
app/src/main/java/com/bt7274/ui/data/FeatureRegistry.kt  [43392]
app/src/main/java/com/bt7274/ui/design/
app/src/main/java/com/bt7274/ui/design/ThemeManager.kt  [5630]
app/src/main/java/com/bt7274/ui/design/UiTokens.kt  [2961]
app/src/main/java/com/bt7274/ui/MainActivity.kt  [258268]
app/src/main/java/com/bt7274/update/
app/src/main/java/com/bt7274/update/GitHubUpdater.kt  [10216]
app/src/main/java/com/bt7274/update/UpdateFileProvider.kt  [1843]
app/src/main/res/
app/src/main/res/drawable/
app/src/main/res/drawable/ic_apps.xml  [411]
app/src/main/res/drawable/ic_arrow_back.xml  [338]
app/src/main/res/drawable/ic_arrow_up.xml  [353]
app/src/main/res/drawable/ic_auto_awesome.xml  [480]
app/src/main/res/drawable/ic_bug.xml  [668]
app/src/main/res/drawable/ic_chat.xml  [409]
app/src/main/res/drawable/ic_check_circle.xml  [410]
app/src/main/res/drawable/ic_chevron_right.xml  [324]
app/src/main/res/drawable/ic_close.xml  [379]
app/src/main/res/drawable/ic_error.xml  [374]
app/src/main/res/drawable/ic_expand_less.xml  [324]
app/src/main/res/drawable/ic_expand_more.xml  [322]
app/src/main/res/drawable/ic_groups.xml  [927]
app/src/main/res/drawable/ic_home.xml  [313]
app/src/main/res/drawable/ic_info.xml  [390]
app/src/main/res/drawable/ic_link.xml  [505]
app/src/main/res/drawable/ic_palette.xml  [826]
app/src/main/res/drawable/ic_refresh.xml  [480]
app/src/main/res/drawable/ic_restore.xml  [502]
app/src/main/res/drawable/ic_schedule.xml  [524]
app/src/main/res/drawable/ic_science.xml  [451]
app/src/main/res/drawable/ic_search.xml  [512]
app/src/main/res/drawable/ic_send.xml  [315]
app/src/main/res/drawable/ic_settings.xml  [1136]
app/src/main/res/drawable/ic_shield.xml  [409]
app/src/main/res/drawable/ic_tune.xml  [413]
app/src/main/res/drawable/ic_warning.xml  [328]
app/src/main/res/mipmap-anydpi-v26/
app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml  [273]
app/src/main/res/mipmap-hdpi/
app/src/main/res/mipmap-hdpi/ic_launcher.png  [11614]
app/src/main/res/mipmap-hdpi/ic_launcher_foreground.png  [27882]
app/src/main/res/mipmap-mdpi/
app/src/main/res/mipmap-mdpi/ic_launcher.png  [5596]
app/src/main/res/mipmap-mdpi/ic_launcher_foreground.png  [13506]
app/src/main/res/mipmap-xhdpi/
app/src/main/res/mipmap-xhdpi/ic_launcher.png  [19483]
app/src/main/res/mipmap-xhdpi/ic_launcher_foreground.png  [46847]
app/src/main/res/mipmap-xxhdpi/
app/src/main/res/mipmap-xxhdpi/ic_launcher.png  [40534]
app/src/main/res/mipmap-xxhdpi/ic_launcher_foreground.png  [96699]
app/src/main/res/mipmap-xxxhdpi/
app/src/main/res/mipmap-xxxhdpi/ic_launcher.png  [68089]
app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png  [161601]
app/src/main/res/values/
app/src/main/res/values/arrays.xml  [160]
app/src/main/res/values/colors.xml  [125]
app/src/test/
app/src/test/java/
app/src/test/java/com/
app/src/test/java/com/bt7274/
app/src/test/java/com/bt7274/security/
app/src/test/java/com/bt7274/security/ClockJumpHandlingTest.kt  [7578]
app/src/test/java/com/bt7274/security/ProviderAccessPolicyTest.kt  [5686]
app/src/test/java/com/bt7274/security/ReportProtocolTest.kt  [4717]
app/src/test/java/com/bt7274/security/ReportRateLimiterTest.kt  [1632]
app/src/test/java/com/bt7274/security/ResolveUrlValidatorTest.kt  [6907]
app/src/test/java/com/bt7274/security/TelemetryPayloadValidatorTest.kt  [11958]
build.gradle.kts  [213]
docs/
docs/analysis.md  [9089]
docs/assets/
docs/assets/icon.png  [399699]
docs/assets/opt-b-home-dark.png  [415643]
docs/assets/opt-b-home-light.png  [417112]
docs/assets/opt-c-detail-light.png  [485698]
docs/assets/opt-c-features-light.png  [996945]
docs/assets/opt-c-risk-confirm.png  [434570]
docs/assets/opt-d-rules-disabled-light.png  [393948]
docs/assets/opt-d-rules-light.png  [646131]
docs/assets/opt-e-diag-light.png  [718524]
docs/assets/opt-e-events-light.png  [397141]
docs/assets/opt-f-settings-light.png  [602931]
docs/assets/opt-f-settings-monet-off-light.png  [359615]
docs/assets/opt-g-home-dark.png  [418601]
docs/assets/screenshot-home.png  [375557]
docs/assets/screenshot-settings.png  [359873]
docs/DEVELOPMENT.md  [21995]
docs/ENGINEERING_AUDIT_ROUND1.md  [57158]
docs/OPTIMIZATION_AUDIT.md  [14375]
docs/OPTIMIZATION_FINAL_REPORT.md  [7616]
docs/OPTIMIZATION_PHASE_B.md  [5213]
docs/OPTIMIZATION_PHASE_C.md  [3797]
docs/OPTIMIZATION_PHASE_D.md  [2226]
docs/OPTIMIZATION_PHASE_E.md  [3792]
docs/OPTIMIZATION_PHASE_F.md  [2506]
docs/RELEASE_5.1.2.md  [9489]
docs/ROUND2_DESIGN.md  [7225]
docs/ROUND2_FINAL_VERIFICATION.md  [22372]
docs/ROUND2_REPORT.md  [17003]
docs/TELEGRAM_GLASS_PLAN.md  [8186]
docs/ui2/
docs/ui2/01-design-spec.md  [13768]
docs/ui2/02-feature-registry.md  [17993]
docs/ui2/03-wireframes.md  [36605]
docs/ui2/feature-catalog.generated.md  [20076]
docs/ui2/feature-registry.draft.json  [42069]
docs/ui2/README.md  [7774]
docs/UI_DESIGN_SYSTEM.md  [10743]
gradle/
gradle.properties  [172]
gradle/wrapper/
gradle/wrapper/gradle-wrapper.jar  [43583]
gradle/wrapper/gradle-wrapper.properties  [253]
gradlew  [8762]
gradlew.bat  [2966]
LICENSE  [34020]
LICENSE-QAUXILIARY.md  [12538]
NOTICE.md  [19186]
PUBLISHING.md  [7413]
README.md  [21354]
settings.gradle.kts  [326]
stub-src/
stub-src/de/
stub-src/de/robv/
stub-src/de/robv/android/
stub-src/de/robv/android/xposed/
stub-src/de/robv/android/xposed/callbacks/
stub-src/de/robv/android/xposed/callbacks/XC_LoadPackage.java  [445]
stub-src/de/robv/android/xposed/IXposedHookLoadPackage.java  [296]
stub-src/de/robv/android/xposed/IXposedHookZygoteInit.java  [366]
stub-src/de/robv/android/xposed/XC_MethodHook.java  [1296]
stub-src/de/robv/android/xposed/XC_MethodReplacement.java  [1054]
stub-src/de/robv/android/xposed/XposedBridge.java  [794]
stub-src/de/robv/android/xposed/XposedHelpers.java  [2427]
stub-src/de/robv/android/xposed/XSharedPreferences.java  [806]
tools/
tools/round2-probe/
tools/round2-probe/AndroidManifest.xml  [636]
tools/round2-probe/src/
tools/round2-probe/src/com/
tools/round2-probe/src/com/bt7274/
tools/round2-probe/src/com/bt7274/selftest/
tools/round2-probe/src/com/bt7274/selftest/ProbeActivity.java  [1563]
tools/round2-probe/src/com/bt7274/selftest/SelfCallInstrumentation.java  [3621]
```

> 说明：`app/build`、`build`、`.gradle`、`.idea` 按要求排除；`.kotlin/sessions/` 为空目录，保留在树中。`app/src/main/java/com/bt7274/hooks/` 含 34 个 `.kt` 文件（含 `LinkRouter.kt` 等），另有 `HookEntry.kt`/`L.kt`、`security/` 5 个源文件与 `test/` 6 个测试类。

### 3.2 Gradle Wrapper / 版本

| 项 | 实际值 | 证据 |
|---|---|---|
| Gradle Wrapper | **Gradle 8.11.1**（distributionUrl `https://services.gradle.org/distributions/gradle-8.11.1-bin.zip`） | `gradle/wrapper/gradle-wrapper.properties` |
| Gradle（实际执行） | Gradle 8.11.1 | wrapper 日志/`gradle --version` |
| AGP | **8.7.3** | 根 `build.gradle.kts` 插件版本 |
| Kotlin Gradle Plugin | **2.0.21** | 根 `build.gradle.kts` 插件版本 |
| JDK | **Temurin 17.0.21.1+2**（编译/运行 Gradle 均 JDK 17） | `java -version` / Gradle 输出 |
| Android compile/target/minSdk | compileSdk **35** / targetSdk **34** / minSdk **26** | `app/build.gradle.kts` |
| 应用版本 | versionCode **38** / versionName **5.2.0** / applicationId **com.bt7274** | `app/build.gradle.kts` |
| Kotlin JVM target / Java | 17 / Java 17 | `app/build.gradle.kts` |

### 3.3 根 `settings.gradle.kts`（原文）

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "BT7274"
include(":app")
```

### 3.4 根 `build.gradle.kts`（原文）

```kotlin
// LSPosed 模块工程（AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.11.1）
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}
```

### 3.5 模块 `app/build.gradle.kts`（原文）

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// BT7274 — Better TIM
android {
    namespace = "com.bt7274"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bt7274"
        minSdk = 26
        targetSdk = 34
        versionCode = 38
        versionName = "5.2.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // 本地编译期桩（stub-src 由 javac 打成 jar）；运行期由 LSPosed 框架提供真实实现
    compileOnly(fileTree("libs") { include("xposed-api-stub*.jar") })
    // Round 2：纯 JVM 策略/校验器单元测试（不引入 AndroidX/Compose/运行时第三方依赖）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
```

`gradle.properties` 原文：

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
org.gradle.daemon=false
android.useAndroidX=false
android.nonFinalResIds=false
kotlin.jvm.target.validation.mode=warning
```

**Gradle 配置事实**：无 `signingConfig`、无 productFlavors、无 `testOptions`、无 lint 配置、无 ktlint/detekt/spotless 插件、无依赖锁定/校验；release 为 `isMinifyEnabled=false`，Gradle 产物是 unsigned APK（发布签名依赖外部脚本，不在工程内）。`compileOnly` 仅本地 Xposed API stub，无第三方运行时库；测试依赖只有 JUnit 4.13.2 和 org.json 20231013。

## 4. 测试与 CI 现状

### 4.1 目录/测试现状

| 检查项 | 结果 |
|---|---|
| `app/src/test/` | **存在**，6 个测试类，全部在 `com.bt7274.security` |
| `app/src/androidTest/` | **不存在** |
| GitHub Actions / workflows | **不存在**（`.github`、`.github/workflows` 均不存在） |
| 其他 CI | `.gitlab-ci.yml`、`Jenkinsfile`、`azure-pipelines.yml` 均不存在 |
| 静态检查配置 | 无 `.editorconfig`、无 ktlint/detekt/spotless 插件或配置；无自定义 lint 规则/基线 |
| 自动构建 | **无 CI 自动构建**；本地只有 Gradle task 定义，Stage 1 未调用 assemble 生成 APK |
| 自动单元测试 | **无 CI**；本地 `app:testReleaseUnitTest`/`testDebugUnitTest`/`test` 可用，已实际执行 |
| Lint | Gradle `app:lint`/`lintDebug`/`lintRelease`/`lintVitalRelease` 任务存在（AGP 默认），但无 CI/基线/强制门禁；Stage 1 未执行 lint |
| 静态检查 | Gradle tasks 输出中无 ktlint/detekt/spotless 任务；仅 Android Lint 默认任务 |

**当前 JVM 单元测试：47 项 / 6 类**（`app/build/test-results/testReleaseUnitTest/TEST-*.xml`）：

| 测试类 | 用例数 | 失败 | 错误 | 跳过 |
|---|---:|---:|---:|---:|
| `com.bt7274.security.ClockJumpHandlingTest` | 5 | 0 | 0 | 0 |
| `com.bt7274.security.ProviderAccessPolicyTest` | 12 | 0 | 0 | 0 |
| `com.bt7274.security.ReportProtocolTest` | 8 | 0 | 0 | 0 |
| `com.bt7274.security.ReportRateLimiterTest` | 3 | 0 | 0 | 0 |
| `com.bt7274.security.ResolveUrlValidatorTest` | 9 | 0 | 0 | 0 |
| `com.bt7274.security.TelemetryPayloadValidatorTest` | 10 | 0 | 0 | 0 |
| **TOTAL** | **47** | **0** | **0** | **0** |

覆盖范围仅限 Round 2 的安全纯逻辑：Provider 身份策略/证书指纹、Payload 校验、ReportProtocol、限频、时钟跳变、URL/IPv6 校验。**未覆盖**：RuleEngine、BackupManager、FeatureRegistry 完整性、DiagnosticsStore、Telemetry/Hook 状态机、GitHubUpdater、MainActivity/UI、Android Framework/Provider/Hook 真机行为。

### 4.2 实际执行：`./gradlew tasks --all`

- 执行环境：Git Bash；`JAVA_HOME`/`ANDROID_HOME` 如第 1 节；工作目录项目根。
- **退出码：`0`**；输出末尾：`BUILD SUCCESSFUL in 8s`，`1 actionable task: 1 executed`。
- 完整日志（345 行）：`work/round3/gradle_tasks_all.log`。

可执行的验证/构建相关任务（实际输出节选）：

```text
app:assemble - Assemble main outputs for all the variants.
app:build - Assembles and tests this project.
app:check - Runs all checks.
app:clean - Deletes the build directory.
app:compileDebugSources / app:compileReleaseSources
app:compileDebugUnitTestSources / app:compileReleaseUnitTestSources
app:compileDebugAndroidTestSources
app:connectedAndroidTest - Installs and runs instrumentation tests for all flavors on connected devices.
app:connectedCheck - Runs all device checks on currently connected devices.
app:lint - Runs lint on the default variant.
app:lintDebug / app:lintRelease / app:lintVitalRelease / app:lintFix
app:test - Run unit tests for all variants.
app:testDebugUnitTest / app:testReleaseUnitTest
app:assembleDebug / app:assembleRelease / app:assembleDebugAndroidTest
app:signingReport
app:dependencies
```

无 ktlint/detekt/spotless 任务（`tasks --all` 输出未出现）。`connectedAndroidTest`/`connectedCheck` 任务存在但 `app/src/androidTest` 无测试源。`assembleRelease`/`assembleDebug` 等会生成 APK 的任务**本阶段未执行**。

### 4.3 实际执行：`./gradlew testReleaseUnitTest`

- **退出码：`0`**；输出末尾：`BUILD SUCCESSFUL in 8s`，`23 actionable tasks: 23 up-to-date`；`:app:testReleaseUnitTest UP-TO-DATE`。
- 完整输出（同时保存于 `work/round3/testReleaseUnitTest.log`）：

```text
To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/8.11.1/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
> Task :app:buildKotlinToolingMetadata UP-TO-DATE
> Task :app:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :app:preBuild UP-TO-DATE
> Task :app:preReleaseBuild UP-TO-DATE
> Task :app:checkReleaseAarMetadata UP-TO-DATE
> Task :app:generateReleaseResValues UP-TO-DATE
> Task :app:mapReleaseSourceSetPaths UP-TO-DATE
> Task :app:generateReleaseResources UP-TO-DATE
> Task :app:mergeReleaseResources UP-TO-DATE
> Task :app:packageReleaseResources UP-TO-DATE
> Task :app:parseReleaseLocalResources UP-TO-DATE
> Task :app:createReleaseCompatibleScreenManifests UP-TO-DATE
> Task :app:extractDeepLinksRelease UP-TO-DATE
> Task :app:processReleaseMainManifest UP-TO-DATE
> Task :app:processReleaseManifest UP-TO-DATE
> Task :app:processReleaseManifestForPackage UP-TO-DATE
> Task :app:processReleaseResources UP-TO-DATE
> Task :app:compileReleaseKotlin UP-TO-DATE
> Task :app:javaPreCompileRelease UP-TO-DATE
> Task :app:compileReleaseJavaWithJavac NO-SOURCE
> Task :app:bundleReleaseClassesToRuntimeJar UP-TO-DATE
> Task :app:bundleReleaseClassesToCompileJar UP-TO-DATE
> Task :app:compileReleaseUnitTestKotlin UP-TO-DATE
> Task :app:preReleaseUnitTestBuild UP-TO-DATE
> Task :app:javaPreCompileReleaseUnitTest UP-TO-DATE
> Task :app:compileReleaseUnitTestJavaWithJavac NO-SOURCE
> Task :app:processReleaseUnitTestJavaRes UP-TO-DATE
> Task :app:testReleaseUnitTest UP-TO-DATE

BUILD SUCCESSFUL in 8s
23 actionable tasks: 23 up-to-date
```

**说明**：精确命令退出码 0，但测试任务为 `UP-TO-DATE`（复用上次成功结果）；未产生失败信息。为确认当前源码实际执行，另执行了补充命令 `./gradlew testReleaseUnitTest --rerun-tasks`（只运行单测，不打包 APK）：

- **退出码：`0`**；`BUILD SUCCESSFUL in 24s`；`23 actionable tasks: 23 executed`；`:app:testReleaseUnitTest` 实际执行。
- 完整补充日志：`work/round3/testReleaseUnitTest_rerun.log`。
- 47 项测试全部通过（失败 0、错误 0、跳过 0），各测试 XML 位于 `app/build/test-results/testReleaseUnitTest/`（构建产物，已被 `.gitignore` 忽略，不属于源码提交）。

## 5. 核心模块分析

### 5.1 `MainActivity.kt`

- **规模**：**5,106 行**，258,268 字节（项目最大源码文件）；`fun` 声明行 **203**（其中 `private fun` 175、`override fun` 28；部分 override 是匿名 TextWatcher 回调）；**`@Composable` 0 个，Compose import 0 个**——项目仍是纯平台 View 程序化布局，不是 Jetpack Compose（尽管类头注释称“参考 Compose 实现/资源”）。
- **入口/生命周期**：`onCreate` L147-186 初始化 `Config.edit(this)`、主题/风格、根 LinearLayout、顶部栏、`pageHost`、底部导航、`renderDestination`、`makePrefsWorldReadable`、Changelog 对话框与自动更新检查；`onSaveInstanceState` 保存当前页；`onBackPressed` 处理九宫格工具/模块详情返回；`onActivityResult` 处理备份导入导出 SAF URI；`onResume` L3934 重新读取配置/刷新。
- **主要职责（按区域分布）**：
  - L147-340：Activity 生命周期、UI 根布局/顶部栏/导航、`renderDestination` 五页路由。
  - L321-746：**首页**（目标卡、指标、概览行、快捷操作、最近事件、更新行）与 `buildHomePage`。
  - L747-1436：**功能中心**（搜索/分类/模块列表）、模块详情、开关风险确认、写入 prefs、机制/应用方式/运行状态卡。
  - L1437-2186：**设置页**（Miuix/Material 风格切换、Monet/主题色/自定义种子、备份导出/导入/预览/高风险确认/应用、预设、关于、更新日志、页脚）。
  - L2187-2580：群接龙工具、通用格式化/事件颜色/`moduleHealth` 前置 helper、待重启差异 banner。
  - L2594-3222：**规则中心**（默认规则、三包名/自定义规则卡片、规则编辑/启停、错误展示、URL 测试器、帮助）。
  - L3223-3908：**运行诊断**（摘要、心跳/快照、运行诊断检查、模块健康度卡、事件筛选/列表/详情、复制诊断报告、清空事件、debugLog 开关）。
  - L3909-4251：颜色工具、`applyPalette`、顶部栏、Hero（Material/Miuix）、状态栏/背景绘制。
  - L4252-4956：更新卡片（Material/Miuix）、设置分组/输入行/开关/行渲染、Dock、关于/简单对话框。
  - L4957-5106：**更新检查/下载/安装器/辅助函数/`makePrefsWorldReadable`**。
- **依赖关系**：只 import 平台 `android.*`（无 AndroidX/Compose）和项目内 `Config`、`Telemetry`、`BackupManager`、`DiagnosticsStore`、`RuleEngine`、`GitHubUpdater`、`FeatureRegistry`、`ThemeManager`、`UiTokens`、`XSharedPreferences`。布局/交互/业务调用全部混在一个 Activity 中（直接操作 SharedPreferences、调用更新器/备份/诊断/规则引擎）；没有 ViewModel/Repository/导航库。
- **与核心模块的耦合**：`moduleHealth` L3603-3632 直接读取 `DiagnosticsStore.Snapshot` + `FeatureRegistry.moduleState`；备份逻辑 L1738-1940 直接调 `BackupManager` 并 `prefs.edit().commit()`；规则页直接写 `linkOpenRules` 等 prefs 字符串并调 `RuleEngine`；更新 L4957-5073 直接启动线程调用 `GitHubUpdater` 与系统安装器；主题修改立即 recreate/写 prefs。任何 UI 修复需要在大文件中回归这些流程（P2 维护风险）。

### 5.2 `ConfigProvider.kt`（Round 2 修复后现状）

- **定位**：跨进程/同进程 ContentProvider，authority `com.bt7274.config`，与面板同进程；`onCreate` 仅返回 true；`getType/query/insert/delete/update` 均为空/0，仅 `call()` 提供受控 RPC。
- **接口（当前真实）**：
  - `link`（L74-81）：读取 `bt7274` 私有 prefs 的 `linkPkgBili` / `linkPkgXhs` / `linkOpenRules` 原值返回；调用方 `Config.syncLinkConfig(ctx)`（Config.kt L191-202），由 TIM 进程 `LinkRouter.ensureConfig` 1.5s 节流调用（LinkRouter.kt L29-41），`LinkJumpHook` 链接拦截触发。
  - `resolve`（L83-132）：先经 `ResolveUrlValidator`（纯 Kotlin，≤4096、http/https、host/port/IPv6 严格校验）；非法返回 `mode=none,error=...`；合法调用 `RuleEngine.match`，再用模块 App 的 `PackageManager` 计算 `not_installed/deep/main/no_entry/none`、component/action/flags/source 返回。调用方 `LinkRouter.resolveTarget`（L56-126，Provider 不可用才回退 TIM 本地解析）。
  - `report`（L134-161）：先按 callingUid 的 `ReportRateLimiter`（单调 `elapsedRealtime`，一般 600/60s、状态 120/60s）；`TelemetryPayloadValidator`（≤32KiB、kind/字段/已知模块/41 开关/时间窗口、历史事件与状态快照不同策略）校验；通过后仅将 `normalized` JSON 交 `DiagnosticsStore.record`；返回 `accepted/rejected/retry` Bundle。`retryable` 的时间窗口错误经 `ReportProtocol.rejectionOutcome` 返回 `retry`；非法结构/超大/未知键返回 `rejected`。调用方 `Telemetry.deliver/flush`（Telemetry.kt L97-150）。
  - `bool` 已删除；`call` 中未知方法对合法调用方返回 rejected Bundle。
- **身份/权限设计**：Manifest `exported="true"`（跨 UID TIM 必需；不能改成 exported=false 或仅 signature 权限）；`call()` 入口先 `callerSnapshot`（Binder.callingUid、Process.myUid、getPackagesForUid、TIM 包 UID、TIM 签名证书摘要）→ `ProviderAccessPolicy.authorize`。TIM 必须同时满足 UID==TIM 包 UID、包列表包含 `com.tencent.tim`、TIM 签名证书集合恰为一个且 SHA-256 == `aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36`；自身 UID 允许；其他 UID 返回 `SecurityException`。方法白名单 `link/resolve/report`；签名读取 API 28+ `GET_SIGNING_CERTIFICATES.apkContentsSigners`，API 26-27 `GET_SIGNATURES`；读取失败 fail-closed。
- **依赖**：`Config`（prefs 名/链接字段）、`FeatureRegistry`（33 module/41 toggle 已知集合）、`RuleEngine`、`DiagnosticsStore`、`security/*`。`UpdateFileProvider` 独立：`com.bt7274.update` exported=false、grantUriPermissions、只读、文件名校验+canonical 目录校验（UpdateFileProvider.kt L22-29）。
- **已验收事实（不重复认定为未修复）**：Round 2 真机已拒绝 shell/普通 App/伪造心跳与 Hook，合法 TIM 主进程/:MSF 与自身 UID 路径通过；本轮审计确认代码仍保留此实现并新增 47 项中的相应单测。残余边界：固定 TIM 指纹需随 TIM 换签维护；Android 8–11 旧 API 分支未实机验证（见第 8 节）。

### 5.3 `Telemetry`（事件状态/队列/重试/错误）

- `object Telemetry`（Telemetry.kt）：`MODULE_VERSION="5.2.0"`；状态 `app/proc/heartbeatSent/periodicHeartbeatScheduled` 使用 `@Volatile`；`queue=ConcurrentLinkedQueue<String>`（L32）；单线程 daemon `executor`（telem flush）与单线程 daemon `scheduler`（60s 心跳，L34-39、L54-67）。
- 事件生成：
  - `buildHeartbeat` L71-89：kind=heartbeat、wall-clock ts、proc（first-wins 或 app 包名）、pid、moduleVersion、TIM versionName/Code。
  - `reportHook` L152-164：kind=hook、moduleId、hookTag、proc、status、message（`.take(800)`）。
  - `info` L192-203：kind=init、moduleId=""、hookTag、proc、status=INFO、message（`.take(800)`）。
  - `reportApplied` L206-215：kind=applied、proc、moduleVersion、toggles JSON。
- 安装结果语义（关键）：`runHook` L170-183 设 ThreadLocal `currentModule`，执行 block 正常返回即 `reportHook(...,"INSTALLED","Hook 安装流程完成")`；仅 block 抛出未捕获异常才 `ERROR`；finally 恢复 prev。`L.safe`（L.kt L19-28）捕获所有 `Throwable`，只 log 并经 `reportMiss` 上报；`reportMiss` L186-189 只看 `currentModule.get()`，为空直接 return。`L.hookReturn` 和大量 Hook 内部回调使用 `L.safe`/`try-catch L.dbg`。
- 队列/投递（Round 2 后）：`enqueue` L91-95 超过 400 丢最旧；`flush` L97-121 单线程 poll 队列，`deliver` L125-150 分类：ACCEPTED 继续；REJECTED（Bundle status=rejected、非法/结构错误、SecurityException、status 类型错误/null）丢弃不重排；RETRYABLE（null/Throwable except SecurityException、status=retry/未知非空 status/status 缺失且 ok null）重新入队尾并 break；`Bundle` status 仅缺失 key 才允许旧 ok 兼容。失败静默保底（catch Throwable 不向宿主抛）；但**无持久化队列**，TIM 进程被杀会丢失未投递内存事件（设计边界）。
- 依赖：`HookEntry` 调 setProc/reportApplied/info/runHook；`L.safe` 调 reportMiss；`LinkRouter.ensureConfig` 兜底 attach；跨进程调用 `ConfigProvider.report` → `DiagnosticsStore`（App 进程）。
- 可观测语义问题：见风险 P1-R2 / P1-R3（`runHook` 正常返回仍报 INSTALLED、内部 MISS 另记、异步回调丢归因、`SKIPPED` 无生产者、`moduleHealth` 历史聚合等）。

### 5.4 Hook 安装逻辑（HookEntry / L / 代表 Hook）

- **入口**：`HookEntry.handleLoadPackage`（L53-163）只处理 `Config.TARGET_PKG = com.tencent.tim`；`Config.init(null)` → `Telemetry.setProc` → `reportApplied(Config.snapshot())` → `info("boot", ...)` → 在 `Application.onCreate` after 中 `Telemetry.attach`（L64-72）；按 `Config.*` 开关与进程类型（main / :MSF / :peak / :openSdk / :qzone / :mini* / :tool / :plugins 等）调用 `Telemetry.runHook(moduleId, tag, proc) { XHook.install(...) }`。33 个模块 id 与 FeatureRegistry 33 个 module 匹配（已核对）。
- **判断/误报证据**：
  - `ArkClickHook.install`（L33-54）：`hooks = XposedBridge.hookAllMethods`；`hooks.isEmpty()` 时只有 `L.log("ark: bypass MISS ...")`（L48-49），不抛异常、不调用 reportMiss；`L.safe` 正常返回，`runHook` 随后发 **INSTALLED**。即目标方法不存在时 UI/遥测仍可能“正常”。
  - `LinkJumpHook.install`（L21-50）：L23 先 `installed=true`，L24 `L.safe("linkjump")` 包住安装；安装异常时 `L.safe` 报 MISS（ThreadLocal 有模块）后正常返回，`runHook` 再报 INSTALLED（同一 run 双事件）；回调 `beforeHookedMethod` 内异常仅 `L.dbg`（L35-37），不进遥测；失败后 `installed=true` 使同进程后续不再重试。
  - `AntiRecallHook.install`（L56-68）：`installed=true` 后调用多个安装方法；`HookEntry` L151-162 对 `anti_recall` 有两个 `Telemetry.runHook`（`mod:recall-boot` 只注册 Application.onCreate hook，L153-160 的回调里 `L.safe("mod:recall") { AntiRecallHook.install(cl) }`；`mod:recall-direct` 直接 install）；boot 回调执行时 `runHook` 已返回、ThreadLocal 通常为空，`L.safe` 失败只 logcat，无遥测；boot runHook 本身仍报 INSTALLED。
  - `TimEntryHook.install`（L48-58）：注册构造器 hook 后即返回；真正注入在 `afterHookedMethod` 中 `L.safe("entry:inject") { inject(p, cl) }`（L53-54），回调失败无当前模块上下文；只读代码可见 `inject` 中多处 `?: return`（L62-65）不抛异常、也不上报。
  - `HookEntry` L64-72 `L.safe("telemetry-attach")` 安装 Application.onCreate hook；L69 `runCatching { Telemetry.attach(...) }` 吞掉异常。大量 Hook 的回调/内部使用 `L.safe` 或 `try/catch + L.dbg`。
- **结论**：`INSTALLED` 语义仅为“安装 block 正常返回”，不是“目标 Hook 已实际挂载/每次回调成功”；`MISS/ERROR` 存在但会被同次 INSTALLED 稀释/覆盖，异步失败丢失。详情见 P1-R2。

### 5.5 `GitHubUpdater.kt`（下载/校验/签名/更新流程）

- **版本检查**：`checkLatest()` L101-153 请求固定 HTTPS API `https://api.github.com/repos/kyokosama-art/BT7274/releases?per_page=10`（L22）；`httpGet` L79-95 `instanceFollowRedirects=true`、12/20s 超时，读取完整响应体（无大小上限）；跳过 draft，优先非 prerelease；选 asset 名 `.apk`、优先 `BT7274` 开头；记录 `apkUrl/apkName/apkSize`，未解析/保存任何 digest/sha256；`parseVersion` L65-66 用正则抓数字，`isNewer` L68-77 数字数组比较；prerelease tag 的数字可能参与比较（无预发布语义）。
- **下载**：`downloadApk(url,dest,onProgress)` L156-203：`URL(url).openConnection()` 为 `HttpURLConnection`，**未检查 url scheme/host**；`instanceFollowRedirects=true` 任意跟随；无最大体积/磁盘限制；Content-Length 只用于进度（L170-184）；写 `dest.part`，成功后删除旧 dest/rename/copy；失败不会删除半截 `.part`（L189-191 只有 disconnect，192-195 才在空文件时删；异常路径可能残留 `.part`）；没有流式 SHA-256、没有期望摘要/大小比对。
- **APK 校验**：`validateDownloadedApk(ctx,file)` L209-220：只检查存在且 ≥1024 字节 → `getPackageArchiveInfo(file,0)` → `packageName == ctx.packageName` → `versionCode > currentVersionCode`。**不校验签名证书/签名方案、不校验 SHA-256、不校验 Release 期望大小/版本名/tag、不限制 APK 解析输入大小**。
- **安装/触发**：MainActivity `onCreate` L185 若 `autoUpdate` 默认 true 且非首次状态/未显示 changelog 会自动 `checkForUpdate(false)`；`checkForUpdate` L4971-5013 发现更新后若 `autoUpdate` true 直接 `startDownload`（L5006-5007）；`startDownload` L5015-5057 在后台线程下载 → `validateDownloadedApk` → err==null 才 `pendingApk/pendingInstall` 并 `launchInstaller`；`GitHubUpdater.installApk` L226-240 检查 `canRequestPackageInstalls`（未授权跳系统设置），通过 `content://com.bt7274.update/<name>` + `ACTION_VIEW` + `FLAG_GRANT_READ_URI_PERMISSION` 启动系统安装器。系统安装器通常会在覆盖安装时校验同包签名，但更新器自身没有完整性/证书门禁；不能把系统安装阶段当作应用层供应链校验。
- **已有保护**：HTTPS API 常量/固定 GitHub 仓库、12/20s 超时、跳过 draft、优先正式版、APK 文件名白名单（`[A-Za-z0-9._-]+\.apk`，MainActivity L5021）、下载到 `filesDir/updates`、包≥1024/包名/更高 versionCode、`UpdateFileProvider` 只读/exported=false/canonical 路径、需系统安装确认/未知来源授权、`autoUpdate` 默认 true 可关闭。

### 5.6 配置读写、备份恢复、规则管理

- **`Config.kt`**（208 行）：LSPosed 进程侧配置对象；`init(modulePath)` L130-182 从 `XSharedPreferences("com.bt7274", "bt7274")` 读 41 bool + 3 link 字符串，并对 XSharedPreferences 调用 `makeWorldReadable`（L133）；`reload()` L184；`snapshot()` L84-126 返回 41 个 key→Boolean map（含 debugLog）；`syncLinkConfig(ctx)` L191-202 从 `ConfigProvider.link` 拉最新 3 个链接字段；`edit(ctx)` L205 返回 App 侧私有 SharedPreferences（UI 写入）。键/默认值仅由此处/FeatureRegistry 定义；本轮未改。
- **`ConfigProvider`/`LinkRouter`**：见 5.2/5.4；TIM 进程配置优先 provider 实时同步 > XSharedPreferences 启动值/默认值；`LinkRouter.resolveTarget` 先 provider 解析（deep/main），Provider 不可用回退本地 `RuleEngine`+`PackageManager`；`ensureConfig` 的 1.5s 节流用 `System.currentTimeMillis()`（L27-33，见 P2-R3）。
- **`BackupManager.kt`**（140 行）：`SCHEMA=1`、`APP="BT7274"`；导出 `toggles`(41) + `linkRules`(3) + `appearance`(uiStyle/colorMode/monet/themeSeed) + `settings`(autoUpdate) + appVersion/exportedAt；`parse` L73-135 校验 JSON/schema/app，白名单忽略未知 key、类型错误记 errors、外观值枚举校验；`warningToggles` L138-139 标记高风险/带副作用项。不包含诊断/心跳/applied/安装包/账号/票据/Cookie/设备标识。MainActivity `importBackupFrom` L1782-1805 限 512KiB，先预览（计划 diff/高风险），高风险需二次确认，`applyBackup` L1918-1940 逐项写回并 `commit`、记录 config 变更；原配置不改 schema。
- **`RuleEngine.kt`**（185 行）：纯 Kotlin 链接路由逻辑，与规则中心 UI/URL 测试器/LinkRouter/TIM Provider resolve 共用。`BILI_DOMAINS/XHS_DOMAINS`、包名/域名正则、`normalizeDomain`、`parseExtraRules`（domain=package；空行/# 注释；非法行进 errors 不生效；首 = 或 , 分隔）、`match`（http/https 且 host；自定义规则优先→内置 Bili→XHS→null）、`addRule/updateRule/removeRule`（保留注释/行序）。`hostMatches` 为精确或子域名后缀；`LinkRouter.resolveTarget`/Provider `resolve` 都调用它；规则编辑在 MainActivity `buildRulesPage`/`showCustomRuleDialog` 写 `linkOpenRules`。
- **`DiagnosticsStore.kt`**（192 行）：App 私有 `bt7274_diag` prefs；key `events_json`/`heartbeat_json`/`applied_json`/`changes_json`；`MAX_EVENTS=300`、`MAX_CHANGES=100`（L20-21）；`record` L61-123 解析 JSON，applied 存快照并 append init 事件，heartbeat 存单槽并 append init（仅 proc/pid 改变），其他 append event（kind=config 同时 appendChange）；`snapshot` L125-166 读取并兼容旧 events 中 config；`clearEvents` 只清 events（保留心跳/快照/变更历史）；`recordConfigChange` L180-191 写 kind=config（UI/预设/导入/规则编辑）。Provider 验证来自 TIM 的外部 report；`record` 本身不校验（内部可信调用）。
- **`FeatureRegistry.kt`**（43KB）：UI 2.0 唯一数据源/真正计数 **33 个 `ModuleSpec` + 41 个 `ToggleSpec`**（`ModuleSpec(` 33 行、`ToggleSpec(` 41 行实测；debugLog 是独立配置项不绑定 Hook）；`moduleState` L691 依据 prefs 推导已启用/部分/关闭/已配置/未配置；注释 L8-10 声称 `FeatureRegistrySanity` 保持 33/41 校验，但仓库中**找不到 FeatureRegistrySanity 文件**（见 P3）。`MainActivity`/备份/`ConfigProvider` 校验均依赖该 registry。
- **UI 设计/主题**：`ThemeManager.kt`（BRAND_SEED `#4B9B91` 青绿、system/light/dark、Monet 取色/fallback、UiPalette）；`UiTokens.kt`（间距/圆角/字号 tokens）；`Changelog.kt` 数据；MainActivity 负责渲染；README 旧描述与当前实现不一致（P2-R2）。

## 6. 风险清单及优先级

> P0 结论：**当前未发现尚未修复的 P0 级问题**。Round 2 已验收的 ConfigProvider 身份认证/方法白名单/`bool` 删除/Payload 校验/限频/flush 三态修复在基线代码中存在且测试通过；不将其重新列为未修复。P1 侧重供应链和可观测语义；本地配置权限放宽列为 P2-R5，另行安排兼容性验证与迁移评估。

### P1（影响核心功能、稳定性或更新安全）

#### P1-R1 更新器缺少 APK 完整性/签名证书验证，且下载来源/体积无边界

- **位置**：`app/src/main/java/com/bt7274/update/GitHubUpdater.kt` L79-95（`httpGet`）、L156-203（`downloadApk`）、L209-220（`validateDownloadedApk`）；触发方 `MainActivity.kt` L185、L4971-5013、L5015-5057、L5059-5073；Manifest L6 `INTERNET`。
- **代码证据**：`validateDownloadedApk` 只做 `file.length() < 1024`、`getPackageArchiveInfo(file.absolutePath, 0)`、`info.packageName != ctx.packageName`、`code <= currentVersionCode(ctx)` 检查（L209-220），没有 SHA-256、没有 `GET_SIGNING_CERTIFICATES`/签名比较；`downloadApk` 直接 `(URL(url).openConnection() as HttpURLConnection)`，`instanceFollowRedirects = true`（L160-166），按 Content-Length 只算进度（L170-184），无大小上限/最终 host/scheme 校验；`checkLatest` 不读取 asset `digest`/checksum（L123-137）。MainActivity 在 `autoUpdate` 默认 true 时自动启动下载（L185、L5006-5007）。
- **触发条件**：GitHub 账号/Release 被篡改、资产被替换、下载链路被重定向到非 GitHub HTTP/恶意 host、下载损坏/被部分替换、恶意超大文件；任何满足包名/更高 versionCode 的 APK 都会通过 `validateDownloadedApk` 并进入系统安装器（系统覆盖安装的同签名检查属于安装阶段事后保护）。
- **影响范围**：APK 供应链完整性、自动更新安全、磁盘/流量（无大小上限）、用户被诱导安装恶意包；不是 Round 2 Provider 问题。
- **建议修复方向（Stage 4）**：发布流程为 APK 提供 SHA-256（GitHub API `digest` 或受控 `SHA256SUMS` asset，缺失则拒绝自动更新）；下载流式摘要并校验发布期望，限制 HTTPS/允许的 GitHub host 重定向/大小上限/失败清理 `.part`；`getPackageArchiveInfo` 加 `GET_SIGNING_CERTIFICATES`（API28+）/`GET_SIGNATURES`（旧系统），校验 signer 证书 SHA-256 与当前安装包/固定 kyokosama 指纹（轮换策略单独定义）；绑定 Release tag/versionName/APK size；补 JVM + 夹具 APK 测试。不改 `autoUpdate` key/默认值。

#### P1-R2 Hook 安装结果可能误报：`INSTALLED` ≠ 目标 Hook 实际成功，异步/内部 MISS 丢失

- **位置/证据**：
  - `Telemetry.kt` L170-183：`runHook` 在 `block()` 正常返回后无条件 `reportHook(..., "INSTALLED", ...)`；仅未捕获异常才 `ERROR`；`L.safe` 捕获的异常被吞掉（`L.kt` L19-28）。
  - `hooks/ArkClickHook.kt` L33-54：`L.safe("ark:bypass")` 内 `hooks.isEmpty()` 只 `L.log("ark: bypass MISS ...")`（L48-49），不抛错、不 reportMiss → `runHook` 仍发 INSTALLED。
  - `hooks/LinkJumpHook.kt` L21-50：L23 先 `installed=true`；L24 `L.safe("linkjump")` 包安装流程，内部异常会 `reportMiss` 后正常返回，外层 `runHook` 再发 INSTALLED；回调异常仅 `L.dbg`（L35-37），未来调用失败不可见；失败后 `installed=true` 阻止重试。
  - `HookEntry.kt` L151-162 + `AntiRecallHook.kt` L56-68：`anti_recall` 两个 `runHook`（boot/direct）；boot 注册的 `Application.onCreate` 回调中 `L.safe("mod:recall") { AntiRecallHook.install(cl) }` 在 runHook 返回后执行，ThreadLocal 已清空，`reportMiss` 直接 return（L186-189），失败只进 logcat；boot runHook 自身仍报 INSTALLED。
  - `hooks/TimEntryHook.kt` L48-58：真正注入在构造器 `afterHookedMethod` 的 `L.safe("entry:inject")`（L53-54），回调时无当前模块；`inject` 多处空值 `return`（L62-65）不上报。
  - `MainActivity.kt` L3603-3632：`moduleHealth` 取该模块全部历史 hook 事件，优先级 ERROR > MISS > INSTALLED > SKIPPED；`hook` 事件没有 moduleVersion/runId/时间窗口过滤；同 run MISS+INSTALLED 会优先 MISS，但 `evs.count { INSTALLED }`/首页“已上报 INSTALLED 模块数”仍被虚高；历史旧 MISS 会持续压过新进程 INSTALLED，`heartbeatFresh` 也不参与模块健康度；`SKIPPED` 只有 UI 读取，Telemetry 没有生产方法（L202-215 无 reportSkipped）。
- **触发条件**：TIM 版本/方法签名变化、目标类/方法不存在、Hook API 抛异常、构造器/回调触发异常、模块在非作用进程被尝试安装、重复安装（`installed` 幂等 early return 仍报告）、关闭模块（无 SKIPPED 事件，UI 靠 applied/prefs 显示已关闭）。
- **影响范围**：诊断中心/首页“正常/已上报”被误报，真实功能失效只留 logcat；故障排查困难，可能把未挂载成功的模块当成已生效；多个 TIM 进程 heartbeat/applied 单槽覆盖旧状态，健康度无法反映当前进程/版本。
- **建议修复方向（Stage 3，不改 Hook 行为只改结果判定/上报）**：`runHook` 追踪本 run 的 MISS；有 MISS 时不再追加纯 INSTALLED（或显式 PARTIAL 并让 UI 识别）；为安装函数提供 `Installed(n)/Skipped/Failed` 显式结果，`hooks.isEmpty()`/零目标/回调 `?: return` 作为 FAIL/MISS；对延迟/异步入口提供模块上下文 `L.safeFor(moduleId, tag)`/`Telemetry.withModule`，避免 ThreadLocal 丢失；定义 SKIPPED 生产者（仅启用但不适用时，不把配置关闭当故障）；健康度按 moduleVersion/run 窗口过滤或标注“最近一次上报”，heartbeat/applied 按 proc 保留；补纯 reducer/状态机单测与真机矩阵。

#### P1-R3 遥测/健康度历史与多进程状态语义不完整

- **位置/证据**：`Telemetry.kt` L41-43（`proc` first-wins）、L71-89（heartbeat）、L186-189（reportMiss 丢无上下文）；`DiagnosticsStore.kt` L83-101（单槽 `heartbeat_json`，仅同 proc/pid 保持否则 append init）、L68-82（单槽 `applied_json` 最新写入覆盖）、L43-59/125-166（300/100 环形、无 moduleVersion/时间过滤）；`MainActivity.kt` L2477 `heartbeatFresh`（仅首页 150s 判断）、L3603-3632 `moduleHealth`（不查新鲜度/版本/进程，取全部历史）；`HookEntry.kt` L60-61、L69（各进程独立 reportApplied/info/attach）。
- **触发条件**：多个 TIM 进程（main/:MSF/:peak/:video/:qzone 等）启动/死亡/交替上报；某个模块旧版本曾 ERROR/MISS 后被修复；`moduleHealth` 查看旧事件；heartbeat 过期但旧 INSTALLED 仍在事件环；`applied` 被另一进程/旧快照覆盖；`reportMiss` 在 runHook 外调用。
- **影响范围**：UI 健康度/心跳“正常”结论可能不代表当前所有进程；故障历史长期残留；诊断证据可信度下降（功能运行本身未必损坏，但判断错误）。
- **建议修复方向**：健康度按当前 moduleVersion/runId 或时间窗过滤（无字段的旧事件兼容标注历史）；heartbeat/applied 可选 per-proc map（保留旧 key 兼容），UI 明确“最近一次（任意进程）”；补充 `SKIPPED` 明确语义；`reportMiss` 无上下文记录为 unattributed 或有显式 moduleId 重载。与 P1-R2 同属 Stage 3 设计，但不要混入 Round 2 已验收的 Provider 协议/时钟策略改动。

### P2（工程维护成本、测试覆盖不足）

#### P2-R1 测试覆盖与 CI/静态检查基线缺位

- **位置**：`app/src/test`（6 类/47 用例，全部 `security` 纯逻辑）；无 `app/src/androidTest`；无 `.github`/`.github/workflows`/其他 CI 文件；`app/build.gradle.kts` 无 lint/testOptions/ktlint/detekt；`gradle_tasks_all.log` 只有 AGP 默认 `lint*`/`test*`/`connected*` 任务。
- **触发条件**：修改 Hook/Telemetry/Updater/Backup/RuleEngine/UI/Config 时无自动回归；只在本地手动跑过或依赖 `UP-TO-DATE` 缓存；`./gradlew testReleaseUnitTest` 可以是 `UP-TO-DATE`，不强制重跑。
- **影响范围**：回归风险、发布质量不一致；无 CI 记录可追溯；Android 组件/Hook 行为没有任何自动覆盖。
- **建议修复方向（Stage 2）**：优先建立 GitHub Actions CI（JDK17/Android SDK35/生成或确认 stub → 现有 `testReleaseUnitTest` + `lintRelease` + `assembleRelease` unsigned/校验和 + 测试/日志工件归档；签名 secret 另行审批）；明确测试重跑与报告，不改变业务功能。RuleEngine/Backup/FeatureRegistry/Diagnostics/Updater 的补测及 ktlint/detekt 等更广门禁可随后续阶段逐步补齐（不在 Stage 1 新增）。

#### P2-R2 文档、构建可复现性与版本事实漂移

- **位置/证据**：
  - `README.md` 244 行：L110 “全部 32 个 Hook 模块” vs 实际 `FeatureRegistry` 33 模块/41 开关；L161/L172 仍写最新 v4.1.1/versionCode 29/`BT7274-v4.1.1.apk` vs 实际 5.2.0/38；L87 称 Provider 只读且修改后需强停 TIM 重启（现 Provider 有 `report/resolve`，链接配置 1.5s 节流实时同步）；L90/L101 fallback `#FF9CA8` 粉色 vs `ThemeManager.BRAND_SEED=#4B9B91`；L202 “没有网络权限/不会联网/不上报” vs Manifest `INTERNET` + GitHubUpdater + 本地诊断；L211 只给 `./gradlew :app:assembleDebug`；L150 截图 caption 与当前 Miuix 默认/最新 `opt-*` 截图不一致。
  - `docs/DEVELOPMENT.md` 239 行：L109 “hooks 六个独立子模块”、L110 “MainActivity 极简开关面板”仍是早期结构；L132 生成 `xposed-api-stub.jar`；L141 `assembleDebug`；L147-168 路线 B 使用 `BT7274\`、`versionCode 10`、`versionName 1.9`、`debug.keystore`、`BT7274-v1.9.apk`；L178/L185/L197 发布/安装/日志示例仍是 v1.9。
  - `.gitignore` L19 `app/libs/*.jar` 被忽略，但当前 Git 已跟踪 `app/libs/xposed-api-stub-1.5.jar`（`git ls-files app/libs` 返回该文件）；README/DEVELOPMENT 仍说 jar 不入库/需生成，文件名 `xposed-api-stub.jar` vs 实际 `xposed-api-stub-1.5.jar` 不一致。
  - `app/build.gradle.kts` 无 signingConfig；发布签名靠工程外脚本（workspace `scripts/` 被 `.gitignore` 忽略），工程内无签名 CI/校验说明。
- **触发条件**：新维护者按 README/DEVELOPMENT 构建/发布、升级依赖或使用新的 clone/CI、升级 stub；旧文档误导用户对权限/Provider/版本/主题的认知。
- **影响范围**：构建可复现性、发布产物签名可信度、用户隐私说明准确性、维护成本；不改变当前运行时逻辑。
- **建议修复方向**：在后续文档/工程阶段统一：README/DEVELOPMENT 对 5.2.0+ 版本/架构/构建/stub/签名/权限/网络/Provider 安全策略重写；决定 stub jar 入库策略并同步 `.gitignore`/文档/CI；补签名/校验说明与脚本可移植路径；不要在本阶段改。

#### P2-R3 `LinkRouter.ensureConfig` 的 1.5s 节流使用 wall clock

- **位置/证据**：`hooks/LinkRouter.kt` L27 `lastConfigSync=0L`、L30-33 `val now = System.currentTimeMillis(); if (now - lastConfigSync < 1500) return; lastConfigSync = now`。
- **触发条件**：系统时间回拨/校时后 `now - lastConfigSync` 为负或小于 1500，节流被长时间命中，`Config.syncLinkConfig` 不再调用 Provider 拉新规则；或首次 `lastConfigSync=0` 与当前 wall 时间比较（正常通过）。
- **影响范围**：时钟回拨后 TIM 链接路由可能继续使用旧包名/规则，直到时间追上/重启；不涉及数据损坏/权限。
- **建议修复方向**：与 Round 2 限频同样用 `android.os.SystemClock.elapsedRealtime()` 作为节流时基（仅此一处后续修复，本轮不改）；明确只在 `sync` 成功后设置时间或保留节流语义测试。

#### P2-R4 `MainActivity` 单体过大且所有功能直连 prefs/网络/存储

- **位置/证据**：`MainActivity.kt` 5,106 行/258,268 字节/203 个 fun 声明行，5 个页面 + 详情 + 群接龙 + 更新/备份/规则/诊断/主题全部在一个 Activity；0 个 Composable，纯 View 程序化构建；直接调用 `prefs.edit()`、`GitHubUpdater`、`BackupManager`、`DiagnosticsStore`、`RuleEngine`、`Config.edit`。`MainActivity` 顶部类注释仍以 UI2.0 前设计语言描述（含 `#FF9CA8` fallback，实际 `ThemeManager` 为 `#4B9B91`）。
- **触发条件**：任何 UI 改动/主题调整/备份或更新交互修改；需要全文件回归；review/冲突成本高。
- **影响范围**：维护成本、回归定位、测试不可及（没有 UI 测试）；非即时功能 bug。
- **建议修复方向（Stage 5）**：按职责渐进拆分（不重构 Hook/Config）：主题/组件 helper、页面 builder、更新/备份/规则/诊断 controller/repository、状态 holder；先补测试/截图基线再拆；不在本阶段重构。

#### P2-R5 旧版 XSharedPreferences 配置通过 `setReadable(true, false)` / `makeWorldReadable()` 放宽权限

- **位置/证据**：`MainActivity.kt` L5088-5104 `makePrefsWorldReadable()`：先 `XSharedPreferences("com.bt7274", Config.PREFS_NAME).makeWorldReadable()`，再反射取 SharedPreferences 路径 `f.setReadable(true, false)`、`f.parentFile?.setExecutable(true, false)`；在 `onCreate` L183、主题/规则/开关写入后多处调用；`Config.kt` L132-133 亦调用 `p.makeWorldReadable()`。
- **触发条件与事实边界**：上述逻辑确实将配置文件权限放宽（`setReadable(true, false)` / `makeWorldReadable`）。正常 SELinux 环境下，其他普通 App 通常仍无法直接跨应用读取该文件；特殊 OEM、root 或 SELinux permissive 环境存在额外风险。**尚无普通第三方 App 成功读取 `bt7274` 配置的实证**，因此不是已确认的实机泄露/P0，本轮由 P1 调整为 P2。
- **影响范围**：模块全部开关、链接包名/自定义域名规则（prefs）在权限/策略不设防的特殊环境下可被本地读取；削弱文件权限边界；正常环境下通常受 SELinux 保护。迁移时需确保 TIM 配置读取不回归。
- **建议修复方向（独立安全改进事项）**：不得直接删除 `makeWorldReadable()` / `setReadable(true, false)` 逻辑；先验证 LSPosed XSharedPreferences 在 Android 8–17 实际兼容性与 TIM 配置读取路径，再决定是否将必要字段迁移到 Round 2 已加固的认证 Provider（按最小字段/快照同步）以及迁移后的移除方案。先做 Android 兼容性验证，再根据结果决定具体实施阶段；此项不塞入 Stage 2，不在 Stage 1 改动。

### P3（代码整洁度/非必要优化）

#### P3-R1 注释/校验引用与当前实现漂移

- **位置/证据**：
  - `ui/data/FeatureRegistry.kt` L10 注释称“在 FeatureRegistrySanity 中保持 33 / 41 校验”，全仓 `app/src` 搜索仅此一处出现，**没有 FeatureRegistrySanity 文件**（当前也没有对应单测）。
  - `Telemetry.kt` L22 类注释仍写“失败静默丢弃”，而现实现是 rejected 丢弃/retryable 重排队/限频重试（Round 2 已改变）；`Telemetry.kt` L18 注释只描述 INSTALLED/ERROR，未反映 MISS 双事件/时钟时间窗口重试细节。
  - `MainActivity.kt` L51 附近类注释仍描述 fallback `#FF9CA8` 粉色、旧玻璃渐变 Dock 等；实际 `ThemeManager.kt` L22 `BRAND_SEED=0xFF4B9B91`，当前 UI 已多轮优化。
  - `Config.kt` L187 注释称 Provider “只读”，实际 `ConfigProvider.report` 写诊断（`link` 读取语义仅指该方法）——易误导维护者。
- **触发条件**：新维护者按注释理解校验/状态/主题；修改 FeatureRegistry 时误以为有自动 Sanity 校验。
- **影响范围**：维护理解成本、潜在回归；不影响当前运行逻辑。
- **建议修复方向**：后续代码/文档整理时同步注释；FeatureRegistry 33/41 加纯 JVM 校验单测或移除表述；更新 Telemetry/Config 注释；不改变业务行为。

## 7. 建议的 Round 3 阶段实施方案（仅建议，未执行）

恢复 Round 3 原定阶段边界。各阶段由负责人确认范围/验收标准后独立推进；不得把 Updater、Hook 状态机或配置读取迁移塞进 Stage 2。

1. **Stage 2：GitHub Actions CI 建设**：目标是建立可重复、可追溯的自动化工程验证，**不改变任何业务功能**。在 `.github/workflows/` 增加 CI：checkout → JDK 17 / Android SDK 35 → 确认/生成 Xposed stub → 强制重跑现有 47 项 `testReleaseUnitTest` → `lintRelease`（先记录/处理基线告警）→ `assembleRelease` unsigned 与 `apksigner verify`（仅校验未签名构建产物特征，不生成发布 APK、不推远端）→ 上传测试/Lint/构建日志工件。签名 secrets 另行审批；CI 失败应阻断后续合并。验收：干净 runner 可重复通过；失败测试/Lint 能阻断；日志可追溯；无业务代码/Hook/Config/Updater 改动。
2. **Stage 3：Hook 安装状态与 Telemetry 可信度**：处理 P1-R2、P1-R3——先文档化状态枚举/UI 聚合规则；`runHook` MISS 聚合、零 hook/回调失败显式 MISS/FAIL、异步 `L.safeFor(moduleId)`；`SKIPPED` 生产者；健康度按当前版本/窗口、heartbeat/applied 多进程语义（兼容旧 JSON key）；纯 reducer/状态机单测 + 真机正常/关闭/缺目标/超时/多进程矩阵。**不改 Hook 条件、注册顺序、Config key/默认值。**
3. **Stage 4：GitHubUpdater 下载完整性及 APK 签名验证**：处理 P1-R1——Release SHA-256 发布约定/解析（asset `digest` 或 `SHA256SUMS`）→ 流式 hash + HTTPS/allowed-host redirect/最大体积 + `.part` 失败清理 → APK signer 证书校验（当前安装签名 + 固定 kyokosama 指纹，API 26–35 分支）→ 绑定 release versionName/tag/size → 测试矩阵（正确/改字节/错签名/低版本/错包名/超大/缺摘要；JVM + 夹具 APK；真机系统安装器回归）。更新文档/发布流程与 `autoUpdate` 兼容策略需先确认“缺摘要拒绝自动更新”。不改 `autoUpdate` key/默认值。
4. **Stage 5：MainActivity 渐进式模块化**：处理 P2-R4——先补测试/截图基线，再按职责渐进拆分（主题/组件 helper、页面 builder、更新/备份/规则/诊断 controller/repository、状态 holder）；保持 UI 行为、配置格式与 RuleEngine/Hook 语义不变，不做一次性大重构。
5. **独立安全改进事项：world-readable prefs 收敛（P2-R5）**：先验证 LSPosed XSharedPreferences 在 Android 8–17 的兼容性与 TIM 配置读取路径，再决定是否迁移至认证 Provider/最小快照及具体实施阶段；**不得直接删除 `makeWorldReadable()`/`setReadable(true,false)`**，不纳入 Stage 2；迁移需单独设计、Android 8–17 真机/模拟回归与回滚方案。
6. **其他 P2/P3 后续事项**：`LinkRouter` 单调节流、README/DEVELOPMENT/stub 跟踪策略/签名脚本说明、注释同步等按独立工程任务排期，不与 Stage 2 CI 建设混改。

## 8. 未能验证的项目及原因

| 未验证项 | 原因/说明 |
|---|---|
| 真机 TIM Hook 实际安装/运行/链接点击/遥测/诊断全链路 | Stage 1 只读审计，未生成/安装 APK、未操作设备；Round 2 真机验收记录见既有 `ROUND2_REPORT.md`/`ROUND2_FINAL_VERIFICATION.md`，本轮未重跑 |
| GitHub Release 实际检查/下载/APK 安装与签名拦截 | 无新 APK、无真实 Release 变更；更新器风险为静态代码审计结论；需后续真机/假服务夹具验证 |
| Android 8–11（API 26–30）兼容性 | 当前项目无对应真机/模拟器执行记录；`GET_SIGNATURES` 旧分支、旧系统 Bundle/XSharedPreferences/Provider 调度、`elapsedRealtime` 深睡等未实机覆盖；已在风险与后续验收计划中标注 |
| Android Lint / ktlint / detekt 结果 | 工程未配置 ktlint/detekt；Lint 默认任务存在但 Stage 1 未执行（不生成 APK/不改配置）；无基线结果 |
| CI 自动构建/测试 | 仓库不存在任何 CI 工作流；仅本地 Gradle wrapper 实际执行 |
| UI 回归/截图/Theme 真实渲染 | 无设备 UI 操作/截图复核；只读源码与现有 docs/assets 参考 |
| Backup SAF 真实文件导入导出与高风险确认交互 | 只读审查 BackupManager/MainActivity 代码；未在设备上操作 SAF |
| 独立构建签名发布 | `app/build.gradle.kts` 无 signingConfig；workspace `scripts/` 发布脚本不在项目 Git 中；Stage 1 未生成 APK/未验证发布签名 |
| 全量 `./gradlew check` / `connectedCheck` | 未执行：会触发 lint/设备检查等超出本阶段只读/不生成 APK 的验证范围；仅执行用户指定 tasks/test 及单测强制重跑 |

## 9. 测试日志与最终 Git 状态索引

- `work/round3/gradle_tasks_all.log` — `./gradlew tasks --all` 完整 345 行输出，退出码 0。
- `work/round3/testReleaseUnitTest.log` — 精确 `./gradlew testReleaseUnitTest` 完整输出，退出码 0（任务 UP-TO-DATE）。
- `work/round3/testReleaseUnitTest_rerun.log` — 补充 `./gradlew testReleaseUnitTest --rerun-tasks` 完整输出，退出码 0（23 tasks executed，47 tests 通过）。
- `work/round3/stage1_tree.txt` — 目录树原始生成结果（218 行）。
- 测试 XML：`app/build/test-results/testReleaseUnitTest/TEST-com.bt7274.security.*.xml`（6 个文件，合计 47 tests / 0 failures / 0 errors / 0 skipped）。
- 写入本报告后的最终实际状态：

```text
$ git status --short
?? docs/ROUND3_STAGE1_AUDIT.md

$ git diff --stat
（无输出；无已跟踪文件修改）
```

   commit、未 push；除新增本审计报告外无任何工作区变更。
