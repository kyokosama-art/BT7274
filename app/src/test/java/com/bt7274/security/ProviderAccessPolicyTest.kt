package com.bt7274.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderAccessPolicyTest {
    private val selfUid = 10417
    private val timUid = 10416
    private val timPkgs = setOf("com.tencent.tim")
    private val signer = ProviderAccessPolicy.TIM_SIGNER_SHA256

    private fun caller(
        uid: Int,
        pkgs: Set<String> = timPkgs,
        timUid: Int? = this.timUid,
        signers: List<String> = listOf(signer),
        ownUid: Int = selfUid
    ) = ProviderAccessPolicy.CallerSnapshot(uid, ownUid, pkgs, timUid, signers)

    @Test fun ownUidAllowedForAllFourRealMethods() {
        val c = caller(selfUid, pkgs = setOf("com.bt7274"), timUid = timUid, signers = listOf(signer))
        for (m in listOf("config", "link", "resolve", "report")) {
            val d = ProviderAccessPolicy.authorize(c, m)
            assertTrue("self $m", d.allowed)
            assertEquals(ProviderAccessPolicy.Role.SELF, d.role)
        }
    }

    @Test fun boolAndUnknownRemovedEvenForSelfAndTim() {
        val self = caller(selfUid)
        val tim = caller(timUid)
        for (c in listOf(self, tim)) {
            val bool = ProviderAccessPolicy.authorize(c, "bool")
            assertFalse(bool.allowed)
            assertEquals("method_removed", bool.reason)
            assertEquals(null, bool.method)
            val unknown = ProviderAccessPolicy.authorize(c, "deleteEverything")
            assertFalse(unknown.allowed)
            assertEquals("method_not_allowed", unknown.reason)
            assertFalse(ProviderAccessPolicy.authorize(c, null).allowed)
        }
    }

    @Test fun validTimUidPackageAndSignerAllowed() {
        for (m in listOf("config", "link", "resolve", "report")) {
            val d = ProviderAccessPolicy.authorize(caller(timUid), m)
            assertTrue("tim $m", d.allowed)
            assertEquals(ProviderAccessPolicy.Role.TIM, d.role)
            assertEquals("tim_uid_package_signature", d.reason)
        }
    }

    @Test fun signerComparisonNormalizesCaseAndWhitespace() {
        val d = ProviderAccessPolicy.authorize(caller(timUid, signers = listOf("  " + signer.uppercase() + "  ")), "link")
        assertTrue(d.allowed)
    }

    @Test fun uidAloneIsNotEnoughWithoutPackageOwnership() {
        val d = ProviderAccessPolicy.authorize(caller(timUid, pkgs = emptySet()), "link")
        assertFalse(d.allowed)
        assertEquals(ProviderAccessPolicy.Role.REJECTED, d.role)
        assertEquals("caller_not_tim_or_self", d.reason)
    }

    @Test fun packageNameAloneIsNotEnoughWhenUidDoesNotMatchTimPackageUid() {
        val wrongTimUid = caller(10420, pkgs = timPkgs, timUid = timUid, signers = listOf(signer))
        assertFalse(ProviderAccessPolicy.authorize(wrongTimUid, "link").allowed)
        val nullTimUid = caller(timUid, pkgs = timPkgs, timUid = null, signers = listOf(signer))
        assertFalse(ProviderAccessPolicy.authorize(nullTimUid, "report").allowed)
    }

    @Test fun timPackagePresentButUidMismatchRejected() {
        // 模拟共享 UID 返回了 TIM 包名，但 timPackageUid 与 callingUid 不一致
        val c = caller(timUid, pkgs = timPkgs + "com.other", timUid = timUid + 1, signers = listOf(signer))
        assertFalse(ProviderAccessPolicy.authorize(c, "link").allowed)
    }

    @Test fun wrongOrMissingOrMultipleSignerRejected() {
        assertFalse(ProviderAccessPolicy.authorize(caller(timUid, signers = listOf("00".repeat(32))), "link").allowed)
        assertFalse(ProviderAccessPolicy.authorize(caller(timUid, signers = emptyList()), "link").allowed)
        val common = ProviderAccessPolicy.authorize(caller(timUid, signers = listOf(signer, signer)), "link")
        assertFalse(common.allowed)
        assertEquals("tim_signer_count", common.reason)
        val mismatch = ProviderAccessPolicy.authorize(caller(timUid, signers = listOf("AA".repeat(32))), "link")
        assertEquals("tim_signature_mismatch", mismatch.reason)
    }

    @Test fun shellUidRejected() {
        val shell = ProviderAccessPolicy.CallerSnapshot(2000, selfUid, setOf("com.android.shell"), timUid, listOf(signer))
        for (m in listOf("config", "link", "resolve", "report", "bool")) {
            val d = ProviderAccessPolicy.authorize(shell, m)
            assertFalse(d.allowed)
            assertEquals(ProviderAccessPolicy.Role.REJECTED, d.role)
            assertEquals(null, d.method)
        }
    }

    @Test fun ordinaryThirdPartyAppUidRejected() {
        val other = ProviderAccessPolicy.CallerSnapshot(10420, selfUid, setOf("com.example.other"), timUid, listOf(signer))
        val d = ProviderAccessPolicy.authorize(other, "report")
        assertFalse(d.allowed)
        assertEquals(ProviderAccessPolicy.Role.REJECTED, d.role)
        assertEquals("caller_not_tim_or_self", d.reason)
    }

    @Test fun invalidUidRejected() {
        val root = ProviderAccessPolicy.CallerSnapshot(0, selfUid, emptySet(), timUid, listOf(signer))
        assertFalse(ProviderAccessPolicy.authorize(root, "link").allowed)
        val negative = ProviderAccessPolicy.CallerSnapshot(-1, selfUid, emptySet(), timUid, listOf(signer))
        assertFalse(ProviderAccessPolicy.authorize(negative, "link").allowed)
    }

    @Test fun sha256HexKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ProviderAccessPolicy.sha256Hex("abc".toByteArray()))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", ProviderAccessPolicy.sha256Hex(ByteArray(0)))
        assertEquals(64, ProviderAccessPolicy.TIM_SIGNER_SHA256.length)
    }
}
