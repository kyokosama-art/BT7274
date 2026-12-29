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

    @Test fun acceptsIpv6WithEmptyOrValidPortOnly() {
        for (v in listOf("http://[::1]", "https://[::1]/a", "http://[::1]:80/a", "https://[2001:db8::1]:443/x?q=1", "http://[::ffff:192.0.2.1]:65535/a", "https://user@[::1]:8443/a")) {
            assertTrue("should accept $v", ResolveUrlValidator.validate(v).valid)
        }
    }

    @Test fun rejectsIpv6WithIllegalPortOrBracketsOrTrailingChars() {
        for (v in listOf(
            "http://[::1]:0/a", "http://[::1]:65536/a", "http://[::1]:abc/a", "http://[::1]:80x/a",
            "http://[::1]:80:90/a", "http://[::1]:/a", "http://[::1]x/a", "http://[::1]garbage",
            "http://[::1]]/a", "http://[::1][:80]/a", "http://[[::1]]/a", "http://[::1/a", "http://::1]/a",
            "http://[]/a", "http://[::1/a", "http://example.com]/a", "http://example[::1]/a",
            "http://[example.com]/a", "http://[gggg::1]/a", "http://[::1] :80/a"
        )) {
            assertFalse("should reject $v", ResolveUrlValidator.validate(v).valid)
        }
    }

    @Test fun ipv6LiteralAcceptsCompressedFullAndIpv4MappedForms() {
        val valid = listOf(
            "::", "::1", "1::", "2001:db8::1", "fe80::",
            "2001:0db8:0000:0000:0000:ff00:0042:8329", "1:2:3:4:5:6:7:8",
            "::ffff:192.0.2.128", "::ffff:0:192.0.2.128", "2001:db8::192.0.2.1",
            "1:2:3:4:5:6:192.0.2.1", "ABCD:EF01:2345:6789:ABCD:EF01:2345:6789"
        )
        for (addr in valid) {
            assertTrue("IPv6 literal should be valid: $addr", ResolveUrlValidator.isValidIpv6Literal(addr))
            assertTrue("URL with IPv6 should be valid: $addr", ResolveUrlValidator.validate("http://[$addr]/a").valid)
        }
    }

    @Test fun ipv6LiteralRejectsMultipleCompressionOverflowBadHexAndColonCombos() {
        val invalid = listOf(
            // 多个连续/重复压缩段
            "1::2::3", "2001:db8::1::2", "::1::", "::::",
            // 超过八组 / 压缩没有省略任何组
            "1:2:3:4:5:6:7:8:9", "1:2:3:4:5:6:7:8:9:10", "1:2:3:4:5:6:7::8", "1:2:3:4:5:6:7:8::",
            // 非法十六进制 / 超 4 位组
            "gggg::1", "2001:db8::zz", "12345::1", "2001:db8::1g",
            // 空地址段与错误冒号组合
            ":", ":::", "1:::2", ":1::2", "1::2:", ":1:2:3:4:5:6:7:8", "1:2:3:4:5:6:7:8:",
            "1:2:3:4:5:6:7", "1::2:3:4:5:6:7:8", "1:2:3:4:5:6:7:8::9",
            // IPv4-mapped/embedded 非法：地址越界、段数错、非末段、前导零、尾随压缩
            "::ffff:192.0.2.256", "::ffff:192.0.2", "::ffff:192.0.2.1.5", "192.0.2.1::",
            "1.2.3.4:1:2:3:4:5:6:7", "::ffff:192.168.001.1", "1:2:3:4:5:6:7:8:192.0.2.1",
            // 非 IPv6 字符/空
            "", "example.com", "fe80::1%eth0"
        )
        for (addr in invalid) {
            assertFalse("IPv6 literal should be invalid: $addr", ResolveUrlValidator.isValidIpv6Literal(addr))
        }
        // 非法端口/尾随字符在加入真正 IPv6 语法校验后仍拒绝
        for (v in listOf("http://[2001:db8::1]:0/a", "http://[2001:db8::1]:65536/a", "http://[2001:db8::1]:80x/a", "http://[2001:db8::1]junk", "http://[1::2::3]:80/a")) {
            assertFalse("should reject $v", ResolveUrlValidator.validate(v).valid)
        }
        // 解析器不做 DNS：随机不存在但语法合法的 IPv6 仍直接通过
        assertTrue(ResolveUrlValidator.isValidIpv6Literal("2001:db8:ffff:ffff:ffff:ffff:ffff:fffe"))
        assertTrue(ResolveUrlValidator.validate("https://[2001:db8:ffff:ffff:ffff:ffff:ffff:fffe]:443/x").valid)
    }

    @Test fun rejectsUnicodeDecimalDigitsInIpv6Ipv4MappedAndPorts() {
        // 这些字符 Char.isDigit() 都返回 true，但不是 ASCII 0-9，不能通过 URI 数字/十六进制字面量校验。
        val unicodeDigits = listOf('\u0660', '\u06F0', '\u0966', '\uFF10') // Arabic-Indic 0、Extended Arabic-Indic 0、Devanagari 0、Fullwidth 0
        for (d in unicodeDigits) {
            val hexGroup = "::${d}${d}${d}${d}"
            assertFalse("Unicode digit IPv6 group must be rejected: U+%04X".format(d.code), ResolveUrlValidator.isValidIpv6Literal(hexGroup))
            assertFalse("URL with Unicode digit IPv6 must be rejected: U+%04X".format(d.code), ResolveUrlValidator.validate("http://[$hexGroup]/a").valid)
            val mapped = "::ffff:192.0.2.$d"
            assertFalse("Unicode digit IPv4-mapped must be rejected: U+%04X".format(d.code), ResolveUrlValidator.isValidIpv6Literal(mapped))
            assertFalse("URL with Unicode digit IPv4-mapped must be rejected: U+%04X".format(d.code), ResolveUrlValidator.validate("http://[$mapped]/a").valid)
            assertFalse("Unicode digit port must be rejected: U+%04X".format(d.code), ResolveUrlValidator.validate("http://[::1]:${d}80/a").valid)
        }
        assertFalse(ResolveUrlValidator.isValidIpv6Literal("2001:db8::\uFF11"))
        assertFalse(ResolveUrlValidator.isValidIpv6Literal("::ffff:192.0.2.\u0661"))
        // 同一位置的 ASCII 数字仍必须正常通过
        assertTrue(ResolveUrlValidator.isValidIpv6Literal("::0000"))
        assertTrue(ResolveUrlValidator.validate("http://[::1]:8080/a").valid)
    }
}
