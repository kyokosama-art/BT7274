package com.bt7274.update

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * 只读 APK 分享 Provider：把 filesDir/updates 下的已下载 APK 以 content://com.bt7274.update/<name>
 * 暴露给系统安装器（避免 Android 7+ 的 FileUriExposedException）。
 * exported=false + grantUriPermissions=true，仅通过 Intent.FLAG_GRANT_READ_URI_PERMISSION 临时授权。
 */
class UpdateFileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("no context")
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no file name")
        if (!name.matches(Regex("[A-Za-z0-9._-]+\\.apk"))) throw FileNotFoundException("bad file name")
        val updatesDir = File(ctx.filesDir, "updates").canonicalFile
        val file = File(updatesDir, name).canonicalFile
        if (file.parentFile != updatesDir || !file.exists()) throw FileNotFoundException(name)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
