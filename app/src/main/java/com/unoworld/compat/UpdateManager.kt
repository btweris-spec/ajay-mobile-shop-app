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
import android.os.SystemClock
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
    IDLE, DOWNLOAD, VERIFY, READY, ALLOW, STAGING, WAIT, CONFIRM, INSTALL, PENDING, ERROR, DONE
}

internal data class UpdateUi(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val release: UpdateManifest? = null,
    val bytes: Long = 0L,
    val total: Long = -1L,
    val message: String = "",
    val prompt: Intent? = null,
    val installProgress: Float? = null,
    val canCheck: Boolean = false,
    val canResetPrompt: Boolean = false,
    val stalled: Boolean = false,
    val canCancelIdle: Boolean = false,
    val lastCheck: Long = 0
)

private const val INSTALL_ACTION = "com.unoworld.compat.UPDATE_RESULT"
private const val SESSION_KEY = "update_session"
private const val TARGET_KEY = "target_code"
private const val PROMPT_KEY = "prompt_opened"
private class AlreadyInstalling : Exception()
private val setupLock = Any()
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
    PackageInstaller.STATUS_FAILURE_TIMEOUT -> "Android timed out. Tap Retry to use the saved download."
    else -> "Android could not finish the update. Tap Retry."
}

internal enum class InstallAction { FINISHED, WAIT, CHECK, CLOSED, LOST_PROMPT }

// A missing session is not proof of success. Allow the final callback to arrive
// before offering another attempt. Never time out a running system installation.
internal fun installAction(
    target: Int, installed: Long?, sessionExists: Boolean?, missingTwice: Boolean,
    waitingForPrompt: Boolean, elapsed: Long
): InstallAction = when {
    target > 0 && installed != null && installed >= target -> InstallAction.FINISHED
    sessionExists == false && missingTwice && installed != null -> InstallAction.CLOSED
    waitingForPrompt && elapsed >= 30_000 && sessionExists == true -> InstallAction.LOST_PROMPT
    elapsed >= 8_000 -> InstallAction.CHECK
    else -> InstallAction.WAIT
}

class UpdateManager(app: Application) : AndroidViewModel(app) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.MINUTES).build()
    private val pm = app.packageManager
    private val directory = File(app.cacheDir, "prime-updates")
    private val tracking = app.getSharedPreferences("combo-install", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(UpdateUi())
    internal val state = current.asStateFlow()
    @Volatile private var call: Call? = null
    private var task: Job? = null
    private var observer: Job? = null
    private var sessionId = -1
    private var startedAt = 0L
    private val monitor = InstallProgress()
    private var inForeground = false
    private fun apk(update: UpdateManifest) = File(directory, "release-" + update.versionCode + ".apk")

    init {
        // Android can recreate the process while the installer is in front.
        // Reattach to our committed session instead of starting another download.
        val previous = tracking.getInt(SESSION_KEY, -1)
        val target = tracking.getInt(TARGET_KEY, 0)
        if (previous >= 0 && target > BuildConfig.VERSION_CODE && !BuildConfig.DEBUG) {
            sessionId = previous
            val pending = UpdateManifest(
                tracking.getString("version","").orEmpty(), target, RELEASE_URL,
                sha256 = tracking.getString("digest","").orEmpty(), available = true
            )
            current.value = UpdateUi(
                if (tracking.getBoolean(PROMPT_KEY,false)) UpdatePhase.INSTALL else UpdatePhase.WAIT,
                release = pending.takeIf { validRelease(it, BuildConfig.VERSION_CODE) }
            )
            startedAt = SystemClock.elapsedRealtime()
        } else if (previous >= 0) {
            tracking.edit().clear().apply()
        }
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
        current.update { it.copy(phase = next, message = message, prompt = prompt,
            installProgress = null, canCheck = false, canResetPrompt = false, lastCheck = 0,
            stalled = false, canCancelIdle = false) }
    }

    private fun clearSession() {
        observer?.cancel()
        monitor.reset()
        if (sessionId >= 0) tracking.edit().clear().apply()
        sessionId = -1
    }

    private fun fail(message: String) {
        clearSession()
        phase(UpdatePhase.ERROR, message)
    }

    private fun guardInstall(installer: PackageInstaller) {
        if (hasPendingInstall(installer, getApplication<Application>().packageName)) throw AlreadyInstalling()
    }

    private fun showPending() {
        current.update { it.copy(phase = UpdatePhase.PENDING, canCheck = true,
            installProgress = null, lastCheck = System.currentTimeMillis()) }
    }

    // Rechecking an earlier or browser-initiated install must never trigger another download.
    private fun checkPending() {
        if (task?.isActive == true) return
        task = viewModelScope.launch {
            val target = current.value.release?.versionCode ?: return@launch
            val next = withContext(Dispatchers.IO) {
                runCatching {
                    when {
                        installedVersion() >= target -> UpdatePhase.DONE
                        hasPendingInstall(pm.packageInstaller, getApplication<Application>().packageName) -> UpdatePhase.PENDING
                        else -> UpdatePhase.IDLE
                    }
                }.getOrDefault(UpdatePhase.PENDING)
            }
            when (next) {
                UpdatePhase.DONE -> phase(next)
                UpdatePhase.IDLE -> current.value = UpdateUi()
                else -> showPending()
            }
        }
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
                    guardInstall(pm.packageInstaller)
                    if (!directory.isDirectory && !directory.mkdirs()) throw UpdateProblem("Cannot save this update. Check free storage.")
                    val file = apk(release)
                    if (file.exists() && verified(file, release)) return@withContext
                    file.delete()
                    directory.listFiles()?.forEach { if (it.name.endsWith(".part")) it.delete() }
                    val temp = File.createTempFile("fetch-", ".part", directory)
                    try {
                        phase(UpdatePhase.DOWNLOAD)
                        val digest = downloadRelease(client, temp, { active ->
                            call = active
                            ensureActive()
                        }) { bytes, total ->
                            ensureActive()
                            current.update { it.copy(bytes = bytes, total = total) }
                        }
                        ensureActive()
                        phase(UpdatePhase.VERIFY)
                        if (!temp.renameTo(file)) throw UpdateProblem("Cannot save the update. Check free storage.")
                        if (!verified(file, release, digest)) {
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
                else if (e is AlreadyInstalling) showPending()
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
    private fun verified(file: File, release: UpdateManifest, digest: String? = null): Boolean {
        if (!file.isFile || file.length() !in 1L..MAX_UPDATE_BYTES ||
            !matchesChecksum(file, release.sha256, digest)) return false
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        val installed = pm.getPackageInfo(getApplication<Application>().packageName, flags)
        fun PackageInfo.signers(): Set<Signature> =
            (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures)?.toSet().orEmpty()
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        return releaseMatches(release, BuildConfig.VERSION_CODE, installed.packageName, installed.signers(),
            archive.packageName, code, archive.versionName, archive.signers())
    }

    internal fun permissionReturned(fromSettings: Boolean = true) {
        if (current.value.phase != UpdatePhase.ALLOW) return
        if (canInstall()) phase(UpdatePhase.READY)
        else if (fromSettings) phase(UpdatePhase.ALLOW, "Install permission is still off. Allow Combo Solution, then come back here.")
    }

    internal fun settingsFailed() = fail("Open the phone’s Install unknown apps settings and allow Combo Solution, then retry.")
    internal fun promptFailed(onlyIfIdle: Boolean = false) {
        val id = sessionId
        if (id < 0 || current.value.phase !in setOf(UpdatePhase.INSTALL,UpdatePhase.WAIT)) return
        // This path is only used before Android has displayed a confirmation.
        observer?.cancel()
        current.update { it.copy(canCheck = false, canResetPrompt = false) }
        viewModelScope.launch {
            val closed = withContext(Dispatchers.IO) {
                runCatching {
                    val installer = pm.packageInstaller
                    val session = installer.getSessionInfo(id) ?: return@runCatching true
                    val appId = getApplication<Application>().packageName
                    if (session.installerPackageName != appId || session.appPackageName != appId ||
                        tracking.getInt(SESSION_KEY,-1) != id ||
                        (onlyIfIdle && (session.isActive || tracking.getBoolean(PROMPT_KEY,false)))) {
                        return@runCatching false
                    }
                    installer.abandonSession(id)
                    installer.getSessionInfo(id) == null
                }.getOrDefault(false)
            }
            if (sessionId != id || current.value.phase == UpdatePhase.CONFIRM) return@launch
            if (closed) fail("Installation setup stopped. Tap Retry to use the saved APK.")
            else {
                tracking.edit().putBoolean(PROMPT_KEY,false).apply()
                phase(UpdatePhase.WAIT)
                watch(id)
            }
        }
    }
    internal fun resetPrompt() {
        if (current.value.phase == UpdatePhase.WAIT && current.value.canResetPrompt &&
            !tracking.getBoolean(PROMPT_KEY,false)) promptFailed(onlyIfIdle = true)
    }

    // Only by explicit tap, only after a sustained idle period. Don't interfere with
    // an active Android installer, a different package, or a browser's install.
    internal fun cancelIdleInstall() {
        val id = sessionId
        if (current.value.phase != UpdatePhase.INSTALL || !current.value.canCancelIdle ||
            tracking.getInt(SESSION_KEY,-1) != id || id < 0 || task?.isActive == true) return
        observer?.cancel()
        current.update { it.copy(canCancelIdle = false, canCheck = false) }
        task = viewModelScope.launch {
            val appId = getApplication<Application>().packageName
            withContext(Dispatchers.IO) {
                runCatching {
                    val installer = pm.packageInstaller
                    val info = installer.getSessionInfo(id) ?: return@runCatching
                    if (info.installerPackageName == appId && info.appPackageName == appId &&
                        tracking.getInt(SESSION_KEY,-1) == id &&
                        monitor.mayCancel(id,info.progress,info.isActive,SystemClock.elapsedRealtime())) {
                        installer.abandonSession(id)
                    }
                }
            }
            // Wait for a callback or a confirmed closed session before allowing Retry.
            if (sessionId == id && current.value.phase == UpdatePhase.INSTALL) {
                monitor.reset()
                checkInstall()
            }
        }
    }
    private fun canInstall() = Build.VERSION.SDK_INT < 26 || runCatching { pm.canRequestPackageInstalls() }.getOrDefault(false)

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
                        if (Build.VERSION.SDK_INT >= 31) {
                            setInstallScenario(PackageManager.INSTALL_SCENARIO_FAST)
                            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                        }
                    }
                    synchronized(setupLock) {
                        guardInstall(installer)
                        created = installer.createSession(params)
                    }
                    installer.openSession(created).use { session ->
                        session.openWrite("base.apk", 0, file.length()).use { output ->
                            val length = file.length()
                            file.inputStream().use { input ->
                                copyUpdate(input, output, length) { bytes, total ->
                                    ensureActive()
                                    current.update { it.copy(installProgress = bytes.toFloat() / total) }
                                }
                            }
                            session.fsync(output)
                        }
                        session.setStagingProgress(1f)
                        ensureActive()
                        val context = getApplication<Application>()
                        val target = Intent(context, UpdateStatusReceiver::class.java)
                            .setAction(INSTALL_ACTION).putExtra(SESSION_KEY, created)
                        // Android fills in status extras. Use one explicit, private receiver per session.
                        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                        val callback = PendingIntent.getBroadcast(context, created, target, flags)
                        tracking.edit().putInt(SESSION_KEY,created).putInt(TARGET_KEY,release.versionCode)
                            .putString("version",release.versionName).putString("digest",release.sha256)
                            .putBoolean(PROMPT_KEY,false).apply()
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
                if (e is AlreadyInstalling) showPending()
                else if (isActive && !committed) fail(when (e) {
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

    @Suppress("DEPRECATION")
    private fun installedVersion(): Long {
        val info = pm.getPackageInfo(getApplication<Application>().packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    private fun watch(id: Int, now: Boolean = false) {
        observer?.cancel()
        if (!now) {
            startedAt = SystemClock.elapsedRealtime()
            monitor.reset()
        }
        if (!inForeground) return
        observer = viewModelScope.launch {
            val target = tracking.getInt(TARGET_KEY,0)
            var previouslyMissing = false
            if (!now) delay(1200)
            while (isActive && sessionId == id) {
                val (installed, session) = withContext(Dispatchers.IO) {
                    runCatching { installedVersion() }.getOrNull() to
                        runCatching { pm.packageInstaller.getSessionInfo(id) }
                }
                if (sessionId != id) return@launch
                val own = session.getOrNull()?.takeIf {
                    it.installerPackageName == getApplication<Application>().packageName &&
                        (it.appPackageName == null || it.appPackageName == getApplication<Application>().packageName)
                }
                val exists = if (session.isSuccess) own != null else null
                val waiting = current.value.phase == UpdatePhase.WAIT
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                when (val action = installAction(target,installed,exists,previouslyMissing,waiting,elapsed)) {
                    InstallAction.FINISHED -> { clearSession(); phase(UpdatePhase.DONE); return@launch }
                    InstallAction.CLOSED -> { fail("Android closed the installer. Tap Retry to use the saved APK."); return@launch }
                    InstallAction.CHECK, InstallAction.WAIT, InstallAction.LOST_PROMPT -> {
                        val progress = own?.progress?.takeIf { it > 0f && it <= 1f }
                        val time = SystemClock.elapsedRealtime()
                        val stalled = monitor.observe(id, own?.progress, own?.isActive, time)
                        current.update { it.copy(installProgress = progress, canCheck = action != InstallAction.WAIT,
                            lastCheck = if (own != null) System.currentTimeMillis() else 0,
                            stalled = stalled,
                            canCancelIdle = !waiting && own != null && own.appPackageName == getApplication<Application>().packageName &&
                                monitor.mayCancel(id,own.progress,own.isActive,time),
                            canResetPrompt = action == InstallAction.LOST_PROMPT && own?.isActive == false &&
                                !tracking.getBoolean(PROMPT_KEY,false)) }
                    }
                }
                previouslyMissing = exists == false
                delay(if (previouslyMissing) 1200 else if (elapsed < 10_000) 2000 else 5000)
            }
        }
    }

    internal fun foreground(visible: Boolean) {
        inForeground = visible
        if (visible) checkInstall() else observer?.cancel()
    }

    internal fun checkInstall() {
        if (current.value.phase == UpdatePhase.PENDING) return checkPending()
        if (sessionId >= 0 && current.value.phase in setOf(UpdatePhase.WAIT, UpdatePhase.INSTALL)) {
            watch(sessionId, now = true)
        }
    }

    internal fun confirm(): Intent? {
        val intent = current.value.prompt ?: return null
        if (current.value.phase != UpdatePhase.CONFIRM) return null
        tracking.edit().putBoolean(PROMPT_KEY,true).apply()
        phase(UpdatePhase.INSTALL)
        watch(sessionId)
        return intent
    }

    private fun handleResult(result: InstallResult) {
        observer?.cancel()
        when (result.status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val intent = result.confirmation ?: return promptFailed()
                phase(UpdatePhase.CONFIRM, prompt = intent)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                clearSession()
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
