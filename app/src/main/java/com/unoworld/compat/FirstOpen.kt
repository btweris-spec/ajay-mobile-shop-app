package com.unoworld.compat

import android.app.Application
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// This random receipt is for a single event, never a device or account identifier.
// Persist it before connecting so a lost response or an offline start is safe to retry.
internal fun sendFirstOpen(
    saved: String?, freshInstall: Boolean, persist: (String) -> Unit, deliver: (String) -> Boolean
): Boolean {
    if (saved == "done") return true
    if (saved == null && !freshInstall) {
        persist("done")
        return true
    }
    val receipt = saved ?: UUID.randomUUID().toString().also(persist)
    if (!deliver(receipt)) return false
    persist("done")
    return true
}

internal fun postOpen(client: OkHttpClient, receipt: String): Boolean {
    val request = Request.Builder().url("https://rajmobile.shop/api/app/first-open")
        .header("X-Combo-App", "android")
        .post("""{"receipt":"$receipt"}""".toRequestBody("application/json".toMediaType()))
        .build()
    return client.newBuilder().followRedirects(false).callTimeout(8, TimeUnit.SECONDS)
        .build().newCall(request).execute().use { it.code == 204 }
}

@Suppress("DEPRECATION")
@Synchronized
internal fun reportFirstOpen(app: Application, client: OkHttpClient): Boolean {
    if (BuildConfig.DEBUG) return true
    val state = AtomicFile(File(app.noBackupFilesDir, "first-open-v1"))
    val marker = try { state.readFully().decodeToString() } catch (_: FileNotFoundException) { null }
    if (marker == "done") return true
    val info = app.packageManager.getPackageInfo(app.packageName, 0)
    val fresh = info.firstInstallTime > 0 && info.firstInstallTime == info.lastUpdateTime
    return sendFirstOpen(marker, fresh, { value ->
        val output = state.startWrite()
        try {
            output.write(value.encodeToByteArray())
            state.finishWrite(output)
        } catch (e: Exception) {
            state.failWrite(output)
            throw e
        }
    }, { postOpen(client, it) })
}
