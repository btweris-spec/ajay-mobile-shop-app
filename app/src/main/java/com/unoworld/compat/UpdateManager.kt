package com.unoworld.compat

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import okhttp3.Call
import okhttp3.OkHttpClient
import java.io.File
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

internal enum class UpdatePhase {
    IDLE, DOWNLOAD, VERIFY, READY, ALLOW, STAGING, WAIT, CONFIRM, INSTALL, ERROR, DONE
}

internal data class UpdateUi(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val release: UpdateManifest? = null,
    val bytes: Long = 0L,
    val total: Long = -1L,
    val message: String = "",
    val prompt: Intent? = null
)

private const val INSTALL_ACTION = "com.unoworld.compat.UPDATE_RESULT"
private const val SESSION_KEY = "update_session"
private data class InstallResult(val id: Int, val status: Int, val confirmation: Intent?)
private val results = MutableStateFlow<InstallResult?>(null)

// Only a PackageInstaller callback sent through our explicit PendingIntent can enter here.
// Confirmation is launched by the foreground update screen, never by a background receiver.
class UpdateStatusReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != INSTALL_ACTION) return
        val id = intent.getIntExtra(SESSION_KEY, -1)
        if (id < 0 || intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, id) != id) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val prompt = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION)
            intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) else null
        results.value = InstallResult(id, status, prompt)
    }
}

internal fun installFailure(status: Int) = when (status) {
    PackageInstaller.STATUS_FAILURE_ABORTED -> "Update cancelled. Tap Retry when you’re ready."
    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked this update. Check install permissions or phone restrictions."
    PackageInstaller.STATUS_FAILURE_STORAGE -> "Free some phone storage, then tap Retry."
    PackageInstaller.STATUS_FAILURE_CONFLICT -> "Android found a conflicting app or signature. Keep your installed app and contact support."
    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This version is incompatible with your phone."
    PackageInstaller.STATUS_FAILURE_INVALID -> "Android rejected this file. Tap Retry to download it again."
    else -> "Android could not finish the update. Tap Retry."
}

class UpdateManager(app: Application) : AndroidViewModel(app) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.MINUTES).build()
    private val pm = app.packageManager
    private val directory = File(app.cacheDir, "prime-updates")
    private val current = MutableStateFlow(UpdateUi())
    internal val state = current.asStateFlow()
    @Volatile private var call: Call? = null
    private var task: Job? = null
    private var timeout: Job? = null
    private var sessionId = -1
    private fun apk(update: UpdateManifest) = File(directory, "release-" + update.versionCode + ".apk")

    init {
        viewModelScope.launch {
            results.filterNotNull().collect { event ->
                if (event.id == sessionId) handleResult(event)
                results.compareAndSet(event, null)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            directory.listFiles()?.forEach { file ->
                val code = file.name.removePrefix("release-").removeSuffix(".apk").toIntOrNull()
                if (code != null && code <= BuildConfig.VERSION_CODE) file.delete()
            }
        }
    }

    private fun phase(next: UpdatePhase, message: String = "", prompt: Intent? = null) {
        current.update { it.copy(phase = next, message = message, prompt = prompt) }
    }

    private fun fail(message: String) {
        timeout?.cancel()
        sessionId = -1
        phase(UpdatePhase.ERROR, message)
    }

    internal fun download(release: UpdateManifest) {
        if (task?.isActive == true || current.value.phase !in setOf(UpdatePhase.IDLE, UpdatePhase.ERROR)) return
        if (BuildConfig.DEBUG || !validRelease(release, BuildConfig.VERSION_CODE)) {
            fail("The release changed. Check for updates again.")
            return
        }
        current.value = UpdateUi(UpdatePhase.VERIFY, release)
        task = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (!directory.isDirectory && !directory.mkdirs()) throw UpdateProblem("Cannot save this update. Check free storage.")
                    val file = apk(release)
                    if (file.exists() && verified(file, release)) return@withContext
                    file.delete()
                    directory.listFiles()?.forEach { if (it.name.endsWith(".part")) it.delete() }
                    val temp = File.createTempFile("fetch-", ".part", directory)
                    try {
                        phase(UpdatePhase.DOWNLOAD)
                        downloadRelease(client, temp, { active ->
                            call = active
                            ensureActive()
                        }) { bytes, total ->
                            ensureActive()
                            current.update { it.copy(bytes = bytes, total = total) }
                        }
                        ensureActive()
                        phase(UpdatePhase.VERIFY)
                        if (!temp.renameTo(file)) throw UpdateProblem("Cannot save the update. Check free storage.")
                        if (!verified(file, release)) {
                            file.delete()
                            throw UpdateProblem("APK verification failed. Check for the latest version and try again.")
                        }
                    } finally {
                        temp.delete()
                    }
                }
                phase(UpdatePhase.READY)
            } catch (e: Exception) {
                if (!isActive || e is CancellationException) current.value = UpdateUi()
                else fail(when (e) {
                    is UpdateProblem -> e.message ?: "Download failed. Tap Retry."
                    is SocketTimeoutException -> "Download timed out. Check your connection and tap Retry."
                    else -> "Unable to download the update. Check your internet and free storage."
                })
            } finally {
                call = null
            }
        }
    }

    internal fun cancelDownload() {
        if (current.value.phase != UpdatePhase.DOWNLOAD) return
        task?.cancel()
        call?.cancel()
    }

    @Suppress("DEPRECATION")
    private fun verified(file: File, release: UpdateManifest): Boolean {
        if (!file.isFile || file.length() !in 1L..MAX_UPDATE_BYTES || !matchesChecksum(file, release.sha256)) return false
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        val installed = pm.getPackageInfo(getApplication<Application>().packageName, flags)
        fun PackageInfo.signers(): Set<Signature> =
            (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures)?.toSet().orEmpty()
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        return releaseMatches(release, BuildConfig.VERSION_CODE, installed.packageName, installed.signers(),
            archive.packageName, code, archive.versionName, archive.signers())
    }

    internal fun permissionReturned() {
        if (current.value.phase != UpdatePhase.ALLOW) return
        if (canInstall()) phase(UpdatePhase.READY)
        else phase(UpdatePhase.ALLOW, "Install permission is still off. Allow Combo Solution, then come back here.")
    }

    internal fun settingsFailed() = fail("Open the phone’s Install unknown apps settings and allow Combo Solution, then retry.")
    internal fun promptFailed() = fail("Android could not open its install confirmation. Tap Retry.")
    private fun canInstall() = Build.VERSION.SDK_INT < 26 || pm.canRequestPackageInstalls()

    internal fun beginInstall() {
        if (current.value.phase != UpdatePhase.READY) return
        val release = current.value.release ?: return
        if (!canInstall()) {
            phase(UpdatePhase.ALLOW, "Android needs permission to update Combo Solution. Allow this app, then return here.")
            return
        }
        phase(UpdatePhase.STAGING)
        task = viewModelScope.launch {
            val installer = pm.packageInstaller
            var created = -1
            var committed = false
            try {
                withContext(Dispatchers.IO) {
                    val file = apk(release)
                    if (!file.isFile) throw UpdateProblem("The phone cleared the download. Tap Retry.")
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                        val app = getApplication<Application>()
                        setAppPackageName(app.packageName)
                        setAppLabel(app.getString(R.string.app_name))
                        setAppIcon(android.graphics.BitmapFactory.decodeResource(app.resources, R.mipmap.ic_launcher))
                        setSize(file.length())
                        if (Build.VERSION.SDK_INT >= 31)
                            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                    }
                    created = installer.createSession(params)
                    installer.openSession(created).use { session ->
                        session.openWrite("base.apk", 0, file.length()).use { output ->
                            file.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
                            session.fsync(output)
                        }
                        ensureActive()
                        val context = getApplication<Application>()
                        val target = Intent(context, UpdateStatusReceiver::class.java)
                            .setAction(INSTALL_ACTION).putExtra(SESSION_KEY, created)
                        // Android fills in status extras. Use one explicit, private receiver per session.
                        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                        val callback = PendingIntent.getBroadcast(context, created, target, flags)
                        withContext(Dispatchers.Main.immediate) {
                            sessionId = created
                            phase(UpdatePhase.WAIT)
                            watch(created)
                        }
                        session.commit(callback.intentSender)
                        committed = true
                    }
                }
            } catch (e: Exception) {
                if (isActive && !committed) fail(when (e) {
                    is SecurityException -> "Android did not allow installation. Check permission and tap Retry."
                    is UpdateProblem -> e.message ?: "Update file unavailable. Tap Retry."
                    else -> "Could not prepare the update. Check free storage and tap Retry."
                })
            } finally {
                if (!committed && created >= 0) withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { installer.abandonSession(created) }
                }
            }
        }
    }

    private fun watch(id: Int) {
        timeout?.cancel()
        timeout = viewModelScope.launch {
            delay(120_000)
            if (sessionId == id) {
                sessionId = -1
                phase(UpdatePhase.ERROR, "No result from Android. Check for updates again before retrying.")
            }
        }
    }

    internal fun confirm(): Intent? {
        val intent = current.value.prompt ?: return null
        if (current.value.phase != UpdatePhase.CONFIRM) return null
        phase(UpdatePhase.INSTALL)
        watch(sessionId)
        return intent
    }

    private fun handleResult(result: InstallResult) {
        timeout?.cancel()
        when (result.status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val intent = result.confirmation ?: return promptFailed()
                phase(UpdatePhase.CONFIRM, prompt = intent)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                sessionId = -1
                phase(UpdatePhase.DONE)
            }
            else -> {
                if (result.status == PackageInstaller.STATUS_FAILURE_INVALID)
                    current.value.release?.let { apk(it).delete() }
                fail(installFailure(result.status))
            }
        }
    }

    internal fun reset() {
        if (current.value.phase in setOf(UpdatePhase.ERROR, UpdatePhase.ALLOW)) current.value = UpdateUi()
    }

    override fun onCleared() {
        call?.cancel()
        super.onCleared()
    }
}
