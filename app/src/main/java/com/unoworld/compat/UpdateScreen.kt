package com.unoworld.compat

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

private fun sizeLabel(bytes: Long) = String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0)

@Composable
internal fun UpdateScreen(catalog: UiState, ui: UpdateUi, manager: UpdateManager, check: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val life by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        manager.permissionReturned()
    }
    val release = if (ui.phase == UpdatePhase.ERROR) {
        catalog.updateAvailable?.takeIf { it.versionCode > (ui.release?.versionCode ?: 0) } ?: ui.release
    } else ui.release ?: catalog.updateAvailable
    val phase = ui.phase
    var confirmStop by remember(ui.canCancelIdle) { mutableStateOf(false) }
    if (confirmStop && ui.canCancelIdle) {
        AlertDialog(onDismissRequest = { confirmStop = false },
            title = { Text("Stop this update request?") },
            text = { Text("This keeps Combo Solution and your catalog. You can retry once Android closes the idle request.") },
            confirmButton = { TextButton(onClick = {
                confirmStop = false
                manager.cancelIdleInstall()
            }) { Text("Stop request") } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep waiting") } })
    }
    val idle = phase == UpdatePhase.IDLE
    val checking = idle && !catalog.updateChecked && !BuildConfig.DEBUG
    val failed = phase == UpdatePhase.ERROR || (idle && catalog.checkFailed)
    val busy = checking || phase in listOf(UpdatePhase.VERIFY, UpdatePhase.READY, UpdatePhase.STAGING,
        UpdatePhase.WAIT, UpdatePhase.CONFIRM, UpdatePhase.INSTALL)
    // Returning from Settings or rotating must not create a second session or launch a background prompt.
    LaunchedEffect(phase, life) {
        if (life == Lifecycle.State.RESUMED) {
            when (phase) {
                UpdatePhase.READY -> manager.beginInstall()
                UpdatePhase.ALLOW -> manager.permissionReturned(fromSettings = false)
                UpdatePhase.INSTALL -> manager.checkInstall()
                UpdatePhase.CONFIRM -> manager.confirm()?.let { prompt ->
                    try { context.startActivity(prompt) } catch (_: Exception) { manager.promptFailed() }
                }
                else -> Unit
            }
        }
    }
    val heading = when {
        BuildConfig.DEBUG -> "Preview build"
        checking -> "Checking for updates"
        failed -> "Update paused"
        phase == UpdatePhase.DOWNLOAD -> "Downloading update"
        phase == UpdatePhase.VERIFY -> "Checking the APK"
        phase == UpdatePhase.ALLOW -> "Allow app updates"
        phase == UpdatePhase.PENDING -> "Installation already in progress"
        ui.stalled -> "Installation is taking longer"
        phase == UpdatePhase.STAGING -> "Preparing installation"
        phase == UpdatePhase.WAIT -> "Opening Android installer"
        phase == UpdatePhase.INSTALL -> "Installing with Android"
        busy -> "Preparing update"
        phase == UpdatePhase.DONE -> "Update installed"
        release != null -> "Update available"
        else -> "You’re up to date"
    }
    val description = when {
        BuildConfig.DEBUG -> "Updates are available in the signed release."
        ui.message.isNotEmpty() -> ui.message
        phase == UpdatePhase.DOWNLOAD -> "You can use the catalog while this downloads."
        phase == UpdatePhase.VERIFY -> "Checking the version and signing certificate."
        phase == UpdatePhase.STAGING -> "Download complete. Sending the verified APK to Android."
        phase == UpdatePhase.PENDING -> "Android already has a Combo Solution install. Check the installer or notifications. You can keep using the catalog without starting another update."
        ui.canCancelIdle -> "Android reports this request is idle. Check for an open confirmation first. If there is none, you can stop the idle request and retry."
        ui.canResetPrompt -> "No confirmation yet. You can wait or cancel setup and retry with the saved APK."
        ui.stalled -> "Android has reported no progress for over 90 seconds. Check for a confirmation or system notification. Keep using your catalog while Android finishes."
        phase == UpdatePhase.WAIT -> "Your APK is verified. Tap Update when Android asks."
        phase == UpdatePhase.INSTALL && ui.canCheck && ui.lastCheck == 0L -> "Waiting for Android to report the result. You can return to the catalog."
        phase == UpdatePhase.INSTALL && ui.canCheck -> "Android is still processing the update. You can use the catalog while you wait. No need to download again."
        phase == UpdatePhase.INSTALL -> "Confirm the update in the Android window. The app may close when installation finishes."
        busy -> "Please wait a moment."
        phase == UpdatePhase.DONE -> "Reopen Combo Solution to use this version."
        failed -> "Couldn’t check for updates. Check your internet and try again."
        release != null -> "Download inside Combo Solution, then confirm the update with Android."
        else -> "New models sync automatically. No APK update is needed for catalog changes."
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xff0b214f), Brand)),
            RoundedCornerShape(20.dp)).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)))
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text("Combo Solution", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Installed " + BuildConfig.VERSION_NAME, color = Color(0xffd4e2ff), fontSize = 14.sp)
            }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                release?.let {
                    Text("VERSION " + it.versionName, fontWeight = FontWeight.Bold, color = Brand,
                        fontSize = 12.sp, letterSpacing = 1.sp)
                }
                Text(heading, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = if (failed) Gold else Ink)
                Text(description, color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
                if (idle && !checking && !failed && release != null && release.releaseNotes.isNotBlank() &&
                    release.releaseNotes != "Updates in " + release.versionName + ".") {
                    Text(release.releaseNotes, color = Ink, fontSize = 14.sp)
                }
                val bar = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(6.dp))
                if (phase == UpdatePhase.DOWNLOAD) {
                    if (ui.total > 0) {
                        val fraction = (ui.bytes.toFloat() / ui.total).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { fraction }, modifier = bar, color = Brand, trackColor = BrandLight)
                        Text(sizeLabel(ui.bytes) + " of " + sizeLabel(ui.total) + "  ·  " +
                            (fraction * 100).toInt() + "%", color = Brand, fontWeight = FontWeight.SemiBold)
                    } else {
                        LinearProgressIndicator(modifier = bar, color = Brand, trackColor = BrandLight)
                        Text(sizeLabel(ui.bytes) + " downloaded", color = Brand)
                    }
                } else if (busy && !ui.stalled) {
                    val progress = ui.installProgress
                    if (progress != null && progress < 1f) {
                        LinearProgressIndicator(progress = { progress }, modifier = bar, color = Brand, trackColor = BrandLight)
                        Text((if (phase == UpdatePhase.STAGING) "Preparing" else "Android installer") +
                            " · " + (progress * 100).toInt() + "%", color = Brand, fontWeight = FontWeight.SemiBold)
                    } else LinearProgressIndicator(modifier = bar, color = Brand, trackColor = BrandLight)
                }

                val button = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                val rounded = RoundedCornerShape(13.dp)
                when {
                    ui.canCheck -> {
                        Button(onClick = back, modifier = button, shape = rounded) { Text("Use catalog now") }
                        if (ui.lastCheck > 0) {
                            val time = remember(ui.lastCheck) {
                                java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM)
                                    .format(java.util.Date(ui.lastCheck))
                            }
                            Text("Status checked at " + time, color = Muted, fontSize = 13.sp)
                        }
                        OutlinedButton(onClick = manager::checkInstall, modifier = button, shape = rounded) {
                            Text("Check install status")
                        }
                        if (ui.canResetPrompt) TextButton(onClick = manager::resetPrompt, modifier = Modifier.fillMaxWidth()) {
                            Text("Cancel setup")
                        }
                        if (ui.canCancelIdle) OutlinedButton(onClick = { confirmStop = true }, modifier = button, shape = rounded) {
                            Text("Stop idle update")
                        }
                        if (ui.stalled || phase == UpdatePhase.PENDING) {
                            Text("Check the installed version in App info. Keep the app and its data.",color = Muted,fontSize = 14.sp)
                            TextButton(onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + context.packageName))) }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Open app info") }
                        }
                    }
                    BuildConfig.DEBUG || busy -> Unit
                    phase == UpdatePhase.DOWNLOAD ->
                        OutlinedButton(onClick = manager::cancelDownload, modifier = button, shape = rounded) { Text("Cancel download") }
                    phase == UpdatePhase.ALLOW -> {
                        Button(onClick = {
                            try {
                                settings.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + context.packageName)))
                            } catch (_: Exception) { manager.settingsFailed() }
                        }, modifier = button, shape = rounded) { Text("Allow updates") }
                        TextButton(onClick = manager::reset, modifier = Modifier.fillMaxWidth()) { Text("Later") }
                    }
                    phase == UpdatePhase.DONE -> Unit
                    release != null && !(idle && catalog.checkFailed) -> {
                        Button(onClick = { manager.download(release) }, modifier = button, shape = rounded) {
                            Text(if (failed) "Retry" else "Update now", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        if (failed) TextButton(onClick = { manager.reset(); check() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Check for a newer version")
                        }
                    }
                    else -> Button(onClick = check, modifier = button, shape = rounded) {
                        Text(if (failed) "Try again" else "Check again")
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_shield), null, tint = Green, modifier = Modifier.size(22.dp))
            Text("Only updates signed for Combo Solution can be installed.", Modifier.padding(start = 10.dp),
                color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}
