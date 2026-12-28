package com.unoworld.compat

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

internal const val RELEASE_URL = "https://rajmobile.shop/api/app/latest"
internal const val MAX_UPDATE_BYTES = 80L * 1024 * 1024
internal class UpdateProblem(message: String) : IOException(message)

private val releaseHosts = setOf(
    "rajmobile.shop", "github.com", "release-assets.githubusercontent.com",
    "objects.githubusercontent.com", "github-releases.githubusercontent.com"
)

internal fun trustedRelease(url: HttpUrl): Boolean =
    url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
        url.host in releaseHosts && when (url.host) {
            "rajmobile.shop" -> url.encodedPath == "/api/app/latest"
            "github.com" -> url.encodedPath.startsWith("/btweris-spec/ajay-mobile-shop-app/releases/download/")
            else -> true
        }

internal fun validRelease(update: UpdateManifest, installed: Int) =
    update.available && update.apkUrl == RELEASE_URL && update.versionCode > installed &&
        update.versionName.isNotBlank() &&
        (update.sha256.isBlank() || update.sha256.matches(Regex("[0-9a-fA-F]{64}")))

internal fun copyUpdate(
    input: InputStream, output: OutputStream, total: Long,
    progress: (Long, Long) -> Unit
) {
    if (total == 0L || total > MAX_UPDATE_BYTES) throw UpdateProblem("Invalid update size. Check for updates again.")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    var last = -1L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        bytes += count
        if (bytes > MAX_UPDATE_BYTES || (total > 0 && bytes > total))
            throw UpdateProblem("Unexpected update size. Try again.")
        output.write(buffer, 0, count)
        val step = if (total > 0) bytes * 100 / total else bytes / 131072
        if (step != last) {
            progress(bytes, total)
            last = step
        }
    }
    if (bytes == 0L || (total > 0 && bytes != total)) throw UpdateProblem("Download interrupted. Tap Retry.")
    progress(bytes, total)
}

// Hash as the private file is written so installation doesn't wait for another full disk pass.
internal fun downloadRelease(
    calls: Call.Factory, file: File, onCall: (Call) -> Unit, progress: (Long, Long) -> Unit
): String {
    var next = RELEASE_URL.toHttpUrl()
    repeat(6) {
        if (!trustedRelease(next)) throw UpdateProblem("Untrusted download link. Check for updates again.")
        val builder = Request.Builder().url(next).header("Accept-Encoding", "identity")
        if (next.host == "rajmobile.shop") builder.header("X-Combo-Update", "1")
        val call = calls.newCall(builder.build())
        onCall(call)
        call.execute().use { response ->
            if (response.isRedirect) {
                next = response.header("Location")?.let { next.resolve(it) }
                    ?: throw UpdateProblem("Invalid download link. Try again later.")
            } else {
                if (response.code != 200) throw UpdateProblem("Update unavailable (HTTP " + response.code + "). Try again later.")
                val body = response.body ?: throw UpdateProblem("Empty download. Tap Retry.")
                val total = body.contentLength()
                if (total > 0 && file.parentFile!!.usableSpace < total * 2 + 4L * 1024 * 1024)
                    throw UpdateProblem("Free some phone storage, then tap Retry.")
                val digest = MessageDigest.getInstance("SHA-256")
                DigestOutputStream(file.outputStream().buffered(64 * 1024), digest).use { output ->
                    copyUpdate(body.byteStream(), output, total, progress)
                }
                return digest.hex()
            }
        }
    }
    throw UpdateProblem("Too many redirects. Try again later.")
}

private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

internal fun matchesChecksum(file: File, expected: String, justDownloaded: String? = null): Boolean {
    if (expected.isBlank()) return true
    if (justDownloaded != null) return justDownloaded.equals(expected, ignoreCase = true)
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.hex().equals(expected, ignoreCase = true)
}

internal fun <T> releaseMatches(
    update: UpdateManifest, installedCode: Int, installedPackage: String, installedSigners: Set<T>,
    archivePackage: String, archiveVersionCode: Long, archiveVersionName: String?, archiveSigners: Set<T>
): Boolean = validRelease(update, installedCode) && archivePackage == installedPackage &&
    archiveVersionCode == update.versionCode.toLong() && archiveVersionName == update.versionName &&
    installedSigners.isNotEmpty() && archiveSigners == installedSigners
