package com.bt7274.compat

import com.bt7274.security.ProviderAccessPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimCompatibilityTest {
    private fun verifiedEnv(
        packageName: String = TimCompatibilityEngine.TARGET_PACKAGE,
        versionName: String = TimCompatibilityEngine.VERIFIED_VERSION_NAME,
        versionCode: Long = TimCompatibilityEngine.VERIFIED_VERSION_CODE,
        signers: List<String> = listOf(ProviderAccessPolicy.TIM_SIGNER_SHA256),
        androidSdk: Int = 35
    ) = TimEnvironment(packageName, versionName, versionCode, signers, androidSdk)

    @Test fun verifiedOfficialTimEnvironmentIsSupported() {
        val report = TimCompatibilityEngine.evaluate(verifiedEnv())
        assertEquals(TimSupportStatus.SUPPORTED, report.status)
        assertEquals("tim_4_1_0_4050_verified", report.reason)
        assertTrue(report.packageMatches)
        assertTrue(report.signerVerified)
        assertTrue(report.versionVerified)
        assertTrue(report.androidSdkSupported)
    }

    @Test fun mismatchedPackageOrOldAndroidIsUnsupported() {
        val wrongPackage = TimCompatibilityEngine.evaluate(verifiedEnv(packageName = "com.tencent.mobileqq"))
        assertEquals(TimSupportStatus.UNSUPPORTED, wrongPackage.status)
        assertEquals("package_mismatch", wrongPackage.reason)

        val old = TimCompatibilityEngine.evaluate(verifiedEnv(androidSdk = 25))
        assertEquals(TimSupportStatus.UNSUPPORTED, old.status)
        assertEquals("android_sdk_unsupported", old.reason)
    }

    @Test fun otherTimVersionIsNotClaimedSupported() {
        val newer = TimCompatibilityEngine.evaluate(verifiedEnv(versionName = "4.2.0", versionCode = 4200L))
        assertEquals(TimSupportStatus.UNSUPPORTED, newer.status)
        assertEquals("tim_version_unsupported", newer.reason) // versionName/code must both match verified tuple

        val onlyName = TimCompatibilityEngine.evaluate(verifiedEnv(versionCode = 4051L))
        assertEquals(TimSupportStatus.UNSUPPORTED, onlyName.status)
    }

    @Test fun sameVersionWithUnknownOrWrongSignerIsOnlyPartial() {
        val wrong = TimCompatibilityEngine.evaluate(verifiedEnv(signers = listOf("0".repeat(64))))
        assertEquals(TimSupportStatus.PARTIAL, wrong.status)
        assertEquals("tim_signer_unverified", wrong.reason)
        assertFalse(wrong.signerVerified)

        val multiple = TimCompatibilityEngine.evaluate(
            verifiedEnv(signers = listOf(ProviderAccessPolicy.TIM_SIGNER_SHA256, "1".repeat(64)))
        )
        assertEquals(TimSupportStatus.PARTIAL, multiple.status)

        val uppercase = TimCompatibilityEngine.evaluate(
            verifiedEnv(signers = listOf("  " + ProviderAccessPolicy.TIM_SIGNER_SHA256.uppercase() + "  "))
        )
        assertEquals(TimSupportStatus.SUPPORTED, uppercase.status)
    }

    @Test fun featureEvaluationRequiresMatchingVersionAndAndroidSupport() {
        val env = verifiedEnv()
        val supported = FeatureTarget("disable_big_emoji")
        assertEquals(FeatureCompatibilityState.SUPPORTED, TimCompatibilityEngine.evaluateFeature(supported, env).state)

        val futureOnly = FeatureTarget("future_feature", supportedVersionCodes = setOf(5000L))
        assertEquals(FeatureCompatibilityState.UNSUPPORTED, TimCompatibilityEngine.evaluateFeature(futureOnly, env).state)

        val highSdk = FeatureTarget("sdk_future", minAndroidSdk = 36)
        assertEquals(FeatureCompatibilityState.UNSUPPORTED, TimCompatibilityEngine.evaluateFeature(highSdk, env).state)

        val unverifiedSigner = verifiedEnv(signers = listOf("2".repeat(64)))
        assertEquals(FeatureCompatibilityState.UNVERIFIED, TimCompatibilityEngine.evaluateFeature(supported, unverifiedSigner).state)

        val old = verifiedEnv(androidSdk = 25)
        assertEquals(FeatureCompatibilityState.UNSUPPORTED, TimCompatibilityEngine.evaluateFeature(supported, old).state)
    }
}
