package com.bt7274.compat

import com.bt7274.security.ProviderAccessPolicy
import java.util.Locale

/**
 * TIM 环境识别与多版本兼容判定（纯 Kotlin，可 JVM 测试）。
 *
 * 当前只有 TIM 4.1.0 / 4050 + 官方签名证书经过本项目验证；其它版本只能报告 UNSUPPORTED/PARTIAL，
 * 不能因 versionName/versionCode 相似就当作已支持。
 */
enum class TimSupportStatus { SUPPORTED, PARTIAL, UNSUPPORTED }

enum class FeatureCompatibilityState { SUPPORTED, UNVERIFIED, UNSUPPORTED }

data class TimEnvironment(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signerSha256s: List<String>,
    val androidSdk: Int,
    val processName: String = ""
)

data class CompatibilityReport(
    val status: TimSupportStatus,
    val reason: String,
    val packageMatches: Boolean,
    val signerVerified: Boolean,
    val versionVerified: Boolean,
    val androidSdkSupported: Boolean
)

data class FeatureTarget(
    val moduleId: String,
    val supportedVersionCodes: Set<Long> = setOf(TimCompatibilityEngine.VERIFIED_VERSION_CODE),
    val minAndroidSdk: Int = TimCompatibilityEngine.MIN_ANDROID_SDK
)

data class FeatureEvaluation(
    val moduleId: String,
    val state: FeatureCompatibilityState,
    val reason: String
)

object TimCompatibilityEngine {
    const val TARGET_PACKAGE = "com.tencent.tim"
    const val VERIFIED_VERSION_NAME = "4.1.0"
    const val VERIFIED_VERSION_CODE = 4050L
    const val MIN_ANDROID_SDK = 26

    fun normalizedSigners(values: List<String>): List<String> =
        values.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.distinct().sorted()

    fun evaluate(env: TimEnvironment): CompatibilityReport {
        val packageMatches = env.packageName == TARGET_PACKAGE
        val androidSdkSupported = env.androidSdk >= MIN_ANDROID_SDK
        val versionVerified = env.versionName == VERIFIED_VERSION_NAME && env.versionCode == VERIFIED_VERSION_CODE
        val signers = normalizedSigners(env.signerSha256s)
        val signerVerified = signers.size == 1 && signers[0] == ProviderAccessPolicy.TIM_SIGNER_SHA256

        if (!packageMatches) {
            return CompatibilityReport(TimSupportStatus.UNSUPPORTED, "package_mismatch", false, signerVerified, versionVerified, androidSdkSupported)
        }
        if (!androidSdkSupported) {
            return CompatibilityReport(TimSupportStatus.UNSUPPORTED, "android_sdk_unsupported", packageMatches, signerVerified, versionVerified, false)
        }
        if (!versionVerified) {
            return CompatibilityReport(TimSupportStatus.UNSUPPORTED, "tim_version_unsupported", packageMatches, signerVerified, false, true)
        }
        if (!signerVerified) {
            // 版本碰巧相同但签名不是已核验的官方证书：只能视为未验证，不得宣称兼容。
            return CompatibilityReport(TimSupportStatus.PARTIAL, "tim_signer_unverified", packageMatches, false, true, true)
        }
        return CompatibilityReport(TimSupportStatus.SUPPORTED, "tim_4_1_0_4050_verified", true, true, true, true)
    }

    fun evaluateFeature(target: FeatureTarget, env: TimEnvironment): FeatureEvaluation {
        val report = evaluate(env)
        if (target.minAndroidSdk > env.androidSdk) {
            return FeatureEvaluation(target.moduleId, FeatureCompatibilityState.UNSUPPORTED, "android_sdk_below_feature_min")
        }
        return when (report.status) {
            TimSupportStatus.SUPPORTED -> {
                if (env.versionCode in target.supportedVersionCodes) {
                    FeatureEvaluation(target.moduleId, FeatureCompatibilityState.SUPPORTED, "verified_version")
                } else {
                    FeatureEvaluation(target.moduleId, FeatureCompatibilityState.UNSUPPORTED, "module_not_adapted_for_version")
                }
            }
            TimSupportStatus.PARTIAL -> FeatureEvaluation(target.moduleId, FeatureCompatibilityState.UNVERIFIED, report.reason)
            TimSupportStatus.UNSUPPORTED -> FeatureEvaluation(target.moduleId, FeatureCompatibilityState.UNSUPPORTED, report.reason)
        }
    }
}
