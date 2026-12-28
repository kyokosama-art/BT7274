package com.bt7274.compat

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.bt7274.security.ProviderAccessPolicy

/**
 * Android 侧 TIM 环境探测：只读取包信息/签名并组装 TimEnvironment，具体兼容判定交给纯 Kotlin 引擎。
 * 读取任何字段失败都返回空值/空签名集合（由引擎 fail-closed），不抛出到 UI。
 */
object TimEnvironmentDetector {
    fun detect(ctx: Context, processName: String = ""): TimEnvironment {
        val pkg = TimCompatibilityEngine.TARGET_PACKAGE
        val pm = ctx.packageManager
        var info: PackageInfo? = null
        val signers: List<String>
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                val pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                info = pi
                val si = pi.signingInfo
                signers = si?.apkContentsSigners?.map {
                    ProviderAccessPolicy.sha256Hex(it.toByteArray())
                } ?: emptyList()
            } else {
                @Suppress("DEPRECATION")
                val pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
                info = pi
                @Suppress("DEPRECATION")
                signers = pi.signatures?.map {
                    ProviderAccessPolicy.sha256Hex(it.toByteArray())
                } ?: emptyList()
            }
        } catch (_: Throwable) {
            return TimEnvironment("", "", 0L, emptyList(), Build.VERSION.SDK_INT, processName)
        }
        val pi = info ?: return TimEnvironment("", "", 0L, emptyList(), Build.VERSION.SDK_INT, processName)
        val code = try {
            if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
        } catch (_: Throwable) {
            0L
        }
        return TimEnvironment(
            packageName = pkg,
            versionName = pi.versionName ?: "",
            versionCode = code,
            signerSha256s = signers,
            androidSdk = Build.VERSION.SDK_INT,
            processName = processName
        )
    }
}
