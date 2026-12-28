package com.bt7274.security

import java.security.MessageDigest

/**
 * ConfigProvider 调用方身份与方法的纯 Kotlin 策略（可 JVM 单测，不依赖 Android）。
 *
 * 身份不是单一条件：TIM 必须同时满足
 *   callingUid == TIM 包 UID && getPackagesForUid 包含 com.tencent.tim && TIM 签名证书 SHA-256 固定匹配。
 * 自身 App 以 ownUid 放行；其它 UID（shell、普通第三方 App）一律拒绝。
 */
object ProviderAccessPolicy {
    const val TARGET_PACKAGE = "com.tencent.tim"

    /** 官方 TIM 4.1.0/4050 证书指纹（CN=shiangzhang, OU=tencent, O=tim；设备已安装 base.apk 与官方 APK 一致，v2 单签名）。 */
    const val TIM_SIGNER_SHA256 = "aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36"

    enum class Role { SELF, TIM, REJECTED }

    enum class Method(val wireName: String) {
        CONFIG("config"),
        LINK("link"),
        RESOLVE("resolve"),
        REPORT("report")
    }

    data class CallerSnapshot(
        val callingUid: Int,
        val ownUid: Int,
        val packagesForCallingUid: Set<String>,
        val timPackageUid: Int?,
        val timSignerSha256s: List<String>
    )

    data class Decision(
        val allowed: Boolean,
        val role: Role,
        val method: Method?,
        val reason: String
    )

    /** SHA-256 hex 小写；纯 JVM 可用，Provider 用它把证书 DER 转成可比较指纹。 */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xff
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0f]
        }
        return String(out)
    }

    private val ALLOWED_METHODS: Map<Role, Set<Method>> = mapOf(
        Role.SELF to setOf(Method.CONFIG, Method.LINK, Method.RESOLVE, Method.REPORT),
        Role.TIM to setOf(Method.CONFIG, Method.LINK, Method.RESOLVE, Method.REPORT)
    )

    fun authorize(caller: CallerSnapshot, method: String?): Decision {
        val role: Role
        val identityReason: String
        if (caller.callingUid >= 0 && caller.callingUid == caller.ownUid) {
            role = Role.SELF
            identityReason = "self_uid"
        } else {
            val uidPositive = caller.callingUid > 0
            val uidMatchesTim = caller.timPackageUid != null && caller.callingUid == caller.timPackageUid
            val packageOwned = caller.packagesForCallingUid.contains(TARGET_PACKAGE)
            if (!uidPositive || !uidMatchesTim || !packageOwned) {
                return Decision(false, Role.REJECTED, null, "caller_not_tim_or_self")
            }
            val signers = caller.timSignerSha256s.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (signers.size != 1) {
                return Decision(false, Role.REJECTED, null, "tim_signer_count")
            }
            if (signers[0] != TIM_SIGNER_SHA256) {
                return Decision(false, Role.REJECTED, null, "tim_signature_mismatch")
            }
            role = Role.TIM
            identityReason = "tim_uid_package_signature"
        }

        val parsed = Method.values().firstOrNull { it.wireName == method }
            ?: return Decision(false, role, null, if (method == "bool") "method_removed" else "method_not_allowed")
        if (parsed !in ALLOWED_METHODS[role].orEmpty()) {
            return Decision(false, role, parsed, "method_not_allowed")
        }
        return Decision(true, role, parsed, identityReason)
    }
}
