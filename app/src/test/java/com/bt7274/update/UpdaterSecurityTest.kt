package com.bt7274.update

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterSecurityTest {
    private val abcHash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun sha256NormalizationAcceptsDigestAndPlainHexOnly() {
        assertEquals(abcHash, UpdaterSecurity.normalizeSha256("sha256:$abcHash"))
        assertEquals(abcHash, UpdaterSecurity.normalizeSha256(abcHash.uppercase()))
        assertEquals(abcHash, UpdaterSecurity.normalizeSha256("  $abcHash  "))
        assertNull(UpdaterSecurity.normalizeSha256(null))
        assertNull(UpdaterSecurity.normalizeSha256(""))
        assertNull(UpdaterSecurity.normalizeSha256("abc123"))
        assertNull(UpdaterSecurity.normalizeSha256("g".repeat(64)))
        assertNull(UpdaterSecurity.normalizeSha256(abcHash + "0"))
    }

    @Test fun sha256OfBytesAndFileMatchesKnownVector() {
        assertEquals(abcHash, UpdaterSecurity.sha256Hex("abc".toByteArray()))
        val tmp = Files.createTempFile("bt7274-updater", ".bin").toFile()
        try {
            tmp.writeText("abc")
            assertEquals(abcHash, UpdaterSecurity.sha256Hex(tmp))
        } finally {
            tmp.delete()
        }
    }

    @Test fun pinnedReleaseSignerIsAValidNormalizedSha256() {
        val pinned = UpdaterSecurity.EXPECTED_RELEASE_SIGNER_SHA256
        assertEquals(64, pinned.length)
        assertEquals(pinned, UpdaterSecurity.normalizeSha256(pinned))
    }

    @Test fun checksumParserHandlesStandardLinesAndAssetLookup() {
        val text = """
            # generated checksums
            $abcHash  BT7274-v5.3.0.apk
            ${"f".repeat(64)} *BT7274-v5.3.0.apk.sha256
            not-a-hash  ignored.apk
            ${"1".repeat(64)}  subdir/other.apk
        """.trimIndent()
        val parsed = UpdaterSecurity.parseChecksums(text)
        assertEquals(abcHash, parsed["bt7274-v5.3.0.apk"])
        assertEquals("f".repeat(64), parsed["bt7274-v5.3.0.apk.sha256"])
        assertEquals("1".repeat(64), parsed["other.apk"])
        assertEquals(abcHash, UpdaterSecurity.checksumForAsset(text, "BT7274-v5.3.0.apk"))
        assertNull(UpdaterSecurity.checksumForAsset(text, "missing.apk"))
        assertNull(UpdaterSecurity.checksumForAsset(null, "BT7274-v5.3.0.apk"))
    }

    @Test fun downloadUrlRequiresHttpsAndAllowedGitHubHost() {
        assertTrue(UpdaterSecurity.isAllowedDownloadUrl("https://github.com/kyokosama-art/BT7274/releases/download/v5.3.0/BT7274.apk"))
        assertTrue(UpdaterSecurity.isAllowedDownloadUrl("https://api.github.com/repos/kyokosama-art/BT7274/releases"))
        assertTrue(UpdaterSecurity.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/abc"))
        assertTrue(UpdaterSecurity.isAllowedDownloadUrl("https://objects.githubusercontent.com/abc"))
        assertFalse(UpdaterSecurity.isAllowedDownloadUrl("http://github.com/kyokosama-art/BT7274/releases/download/v5.3.0/BT7274.apk"))
        assertFalse(UpdaterSecurity.isAllowedDownloadUrl("https://github.com.evil.example/BT7274.apk"))
        assertFalse(UpdaterSecurity.isAllowedDownloadUrl("https://evilgithubusercontent.com/BT7274.apk"))
        assertFalse(UpdaterSecurity.isAllowedDownloadUrl("https://github.com:8443/BT7274.apk"))
        assertFalse(UpdaterSecurity.isAllowedDownloadUrl("https://user@github.com/BT7274.apk"))
        assertFalse(UpdaterSecurity.isAllowedDownloadUrl("file:///sdcard/BT7274.apk"))
    }

    @Test fun redirectResolutionRejectsUnsafeTargetsAndSupportsRelativeLocation() {
        val base = "https://github.com/kyokosama-art/BT7274/releases/download/v5.3.0/BT7274.apk"
        assertEquals(
            "https://github.com/kyokosama-art/BT7274/releases/download/v5.3.0/BT7274.apk.sha256",
            UpdaterSecurity.resolveRedirect(base, "BT7274.apk.sha256")
        )
        assertEquals(
            "https://release-assets.githubusercontent.com/abc",
            UpdaterSecurity.resolveRedirect(base, "https://release-assets.githubusercontent.com/abc")
        )
        assertNull(UpdaterSecurity.resolveRedirect(base, "http://github.com/other.apk"))
        assertNull(UpdaterSecurity.resolveRedirect(base, "https://evil.example/other.apk"))
        assertNull(UpdaterSecurity.resolveRedirect(base, null))
        assertNull(UpdaterSecurity.resolveRedirect(base, ""))
    }

    @Test fun apkSizeBoundsAreEnforced() {
        assertFalse(UpdaterSecurity.isApkSizeAcceptable(0))
        assertFalse(UpdaterSecurity.isApkSizeAcceptable(1023))
        assertTrue(UpdaterSecurity.isApkSizeAcceptable(1024))
        assertTrue(UpdaterSecurity.isApkSizeAcceptable(20L * 1024 * 1024))
        assertTrue(UpdaterSecurity.isApkSizeAcceptable(UpdaterSecurity.MAX_APK_BYTES))
        assertFalse(UpdaterSecurity.isApkSizeAcceptable(UpdaterSecurity.MAX_APK_BYTES + 1))
    }

    @Test fun formatSizeUsesLocaleIndependentOutput() {
        assertEquals("未知大小", UpdaterSecurity.formatSize(0))
        assertEquals("2 KB", UpdaterSecurity.formatSize(2048))
        assertEquals("2.00 MB", UpdaterSecurity.formatSize(2L * 1024 * 1024))
    }
}
