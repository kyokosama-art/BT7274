package com.bt7274.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolveUrlValidatorTest {
    @Test fun acceptsNormalHttpAndHttps() {
        assertTrue(ResolveUrlValidator.validate("https://www.coolapk.com/feed/123?a=1#top").valid)
        assertTrue(ResolveUrlValidator.validate("http://example.com:8080/path").valid)
        assertTrue(ResolveUrlValidator.validate("https://b23.tv/RVdXTiv").valid)
        assertTrue(ResolveUrlValidator.validate("https://user@example.com/a").valid)
        assertTrue(ResolveUrlValidator.validate("http://[::1]:8080/a").valid)
    }

    @Test fun rejectsEmptyAndWhitespaceAndControl() {
        for (v in listOf(null, "", "   ", "https://exa mple.com", "https://example.com/\nnext", "https://example.com/\u0000", "https://example.com/\t")) {
            assertFalse("should reject $v", ResolveUrlValidator.validate(v).valid)
        }
    }

    @Test fun rejectsOversizeUrlAtBoundary() {
        val base = "https://example.com/"
        val max = base + "a".repeat(ResolveUrlValidator.MAX_URL_LENGTH - base.length)
        assertTrue(ResolveUrlValidator.validate(max).valid)
        assertFalse(ResolveUrlValidator.validate(max + "a").valid)
    }

    @Test fun rejectsUnsupportedSchemeAndMalformedAuthority() {
        for (v in listOf("ftp://example.com/a", "javascript:alert(1)", "mqqapi://group/group_teamup", "example.com/a", "https:///a", "https://", "https://:443/a", "https://example.com:0/a", "https://example.com:99999/a", "https://example.com:abc/a", "https://example.com\\@evil.com/a")) {
            assertFalse("should reject $v", ResolveUrlValidator.validate(v).valid)
        }
    }
}
