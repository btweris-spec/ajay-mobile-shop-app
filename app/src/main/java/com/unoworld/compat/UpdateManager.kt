package com.unoworld.compat

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

object UpdateManager {
    private val client = OkHttpClient.Builder().followRedirects(true).build()

    fun resolveDownloadUrl(url: String): String {
        return try {
            val req = Request.Builder().url(url).head().build()
            client.newCall(req).execute().use { r ->
                r.request.url.toString()
            }
        } catch (e: Exception) { url }
    }

    fun startInAppUpdate(
        context: Context,
        apkUrl: String,
        versionName: String,
        expectedSha256: String = "",
        onProgress: (Int) -> Unit = {},
        onStatus: (String) -> Unit = {}
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(context, "Allow 'Install unknown apps' then tap update again", Toast.LENGTH_LONG).show()
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            return
        }

        onStatus("Preparing download…")

        Thread {
            val direct = resolveDownloadUrl(apkUrl)
            val fileName = "PRIME-$versionName.apk"
            val request = DownloadManager.Request(Uri.parse(direct))
                .setTitle("PRIME SUPPORT Update")
                .setDescription("Downloading $versionName")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
                .setMimeType("application/vnd.android.package-archive")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(request)

            var lastPct = -1
            val q = DownloadManager.Query().setFilterById(id)
            var done = false
            while (!done) {
                Thread.sleep(500)
                dm.query(q).use { c ->
                    if (c.moveToFirst()) {
                        val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val sofar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val pct = if (total > 0) ((sofar * 100) / total).toInt() else 0
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                            onStatus("Downloading… $pct%")
                        }
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            done = true
                            onProgress(100)
                            onStatus("Download complete — installing…")
                            val file = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
                            if (file.exists()) {
                                if (expectedSha256.isNotBlank()) {
                                    val actual = sha256(file)
                                    if (!actual.equals(expectedSha256, ignoreCase = true)) {
                                        onStatus("Checksum mismatch — cancelled")
                                        Toast.makeText(context, "APK checksum mismatch", Toast.LENGTH_LONG).show()
                                        return@Thread
                                    }
                                }
                                context.postToMain { installApk(context, file) }
                            }
                        } else if (status == DownloadManager.STATUS_FAILED) {
                            done = true
                            onStatus("Download failed")
                            Toast.makeText(context, "Update download failed", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }.start()
    }

    private fun Context.postToMain(block: () -> Unit) {
        android.os.Handler(android.os.Looper.getMainLooper()).post(block)
    }

    private fun sha256(file: File): String = try {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var n = input.read(buf)
            while (n > 0) { md.update(buf, 0, n); n = input.read(buf) }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) { "" }

    private fun installApk(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "com.unoworld.compat.fileprovider", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: Exception) {
            Toast.makeText(context, "Install failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
