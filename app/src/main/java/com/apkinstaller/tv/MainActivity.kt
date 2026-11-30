package com.apkinstaller.tv

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * APK Installer for Android TV — a fallback for installing APKs directly on
 * the device, no ADB needed.
 *
 * Why it exists: the Jio box's ADB/debug access is controlled by Jio and
 * could be locked at any time. Install this app ONCE via ADB (while ADB
 * works) and it stays on the box as an installer. Afterwards, any APK on
 * USB or in storage can be installed through it.
 *
 * How it works: the user picks an APK with the system file picker
 * (Storage Access Framework — no storage permission needed, works on
 * Android 11+ scoped storage). The APK is then installed through the
 * system's PackageInstaller API, which shows the normal install
 * confirmation. The app needs the "Install unknown apps" permission
 * (REQUEST_INSTALL_PACKAGES), granted once in Settings.
 *
 * Honest limit (v1.0.0, unproven on the Jio box): the install
 * confirmation screen is drawn by the system package installer. If the
 * box has that component disabled, the install may fail or show nothing.
 * The only way to know is to test it on the box — which is why this app
 * is installed via ADB first, while ADB still works.
 */
private const val ACTION_INSTALL_STATUS = "com.apkinstaller.tv.INSTALL_STATUS"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { InstallerApp() }
    }
}

/** A TV-friendly button: large, with a thick bright ring when focused. */
@Composable
private fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true
) {
    var focused by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF27D9C0),
            contentColor = Color(0xFF03211C),
            disabledContainerColor = Color(0xFF3A3A42),
            disabledContentColor = Color(0xFF9A9AA5)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .height(64.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = if (focused) 4.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
    ) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun InstallerApp() {
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Dispatchers.IO) }

    var canInstall by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf<String?>(null) }
    var pickedSize by remember { mutableStateOf<Long?>(null) }
    var status by remember { mutableStateOf("Pick an APK file to install it on this device.") }
    var installing by remember { mutableStateOf(false) }

    // The install-result receiver: the PackageInstaller sends the status here.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                installing = false
                status = when (code) {
                    PackageInstaller.STATUS_SUCCESS -> "Installed. You can open the app from the home screen."
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Install cancelled."
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Install blocked: $msg"
                    PackageInstaller.STATUS_FAILURE_CONFLICT -> "Install failed — a conflicting app is already installed: $msg"
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Install failed — this APK is not compatible with this device: $msg"
                    PackageInstaller.STATUS_FAILURE_INVALID -> "Install failed — the APK file is invalid: $msg"
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Install failed — not enough storage: $msg"
                    else -> "Install failed (code $code): $msg"
                }
            }
        }
        val filter = IntentFilter(ACTION_INSTALL_STATUS)
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // Re-check the permission whenever the screen is shown (the user may
    // have just granted it in Settings and come back).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        canInstall = context.packageManager.canRequestPackageInstalls()
    }

    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pickedUri = uri
        // Keep the permission to read this file until the install runs.
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        // Name + size from the document.
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val nameIdx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (c.moveToFirst()) {
                    if (nameIdx >= 0) pickedName = c.getString(nameIdx)
                    if (sizeIdx >= 0) pickedSize = c.getLong(sizeIdx)
                }
            }
        }
        if (pickedName == null) pickedName = uri.lastPathSegment ?: "app.apk"
        status = "Ready to install."
    }

    val pickFocus = remember { FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { pickFocus.requestFocus() }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0E0E12)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 58.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                "APK Installer",
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                "Install APK files directly on this TV — no ADB needed.",
                fontSize = 18.sp,
                color = Color(0xFF9A9AA5)
            )
            Spacer(modifier = Modifier.height(24.dp))

            // Install permission row.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Install permission: " + if (canInstall) "Allowed" else "Not allowed",
                    fontSize = 20.sp,
                    color = if (canInstall) Color(0xFF27D9C0) else Color(0xFFFF8A80)
                )
                Spacer(modifier = Modifier.width(24.dp))
                if (!canInstall) {
                    TvButton(
                        text = "Allow in Settings",
                        onClick = {
                            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                                .setData(Uri.parse("package:${context.packageName}"))
                            context.startActivity(intent)
                        }
                    )
                }
            }
            Text(
                "If it says Not allowed, open Settings and turn on \"Allow from this source\" for APK Installer, then come back here.",
                fontSize = 16.sp,
                color = Color(0xFF9A9AA5)
            )
            Spacer(modifier = Modifier.height(32.dp))

            TvButton(
                text = "Pick APK file",
                onClick = { pickLauncher.launch(arrayOf("application/vnd.android.package-archive")) },
                focusRequester = pickFocus,
                enabled = canInstall && !installing
            )
            Spacer(modifier = Modifier.height(24.dp))

            if (pickedUri != null) {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color(0xFF1A1A20), RoundedCornerShape(16.dp))
                        .padding(20.dp)
                ) {
                    Column {
                        Text(
                            pickedName ?: "app.apk",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        if (pickedSize != null) {
                            val mb = (pickedSize ?: 0L) / 1_048_576.0
                            Text(
                                "%.1f MB".format(mb),
                                fontSize = 16.sp,
                                color = Color(0xFF9A9AA5)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        TvButton(
                            text = if (installing) "Installing…" else "Install",
                            onClick = {
                                val uri = pickedUri ?: return@TvButton
                                installing = true
                                status = "Installing… confirm on the system screen if it appears."
                                scope.launch {
                                    installApk(context, uri) { ok, message ->
                                        if (!ok) {
                                            installing = false
                                            status = message
                                        }
                                        // On success the BroadcastReceiver reports it.
                                    }
                                }
                            },
                            enabled = canInstall && !installing
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            Text(status, fontSize = 18.sp, color = Color.White)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                "Install this app once via ADB, then use it to install other APKs. " +
                    "Pick a file from USB or storage — the system will ask you to confirm the install.",
                fontSize = 16.sp,
                color = Color(0xFF9A9AA5)
            )
        }
    }
}

/**
 * Installs the APK at [uri] through the system PackageInstaller.
 * Calls [onDone] with (false, message) only when the session itself
 * could not be started; a started install reports through the
 * BroadcastReceiver (STATUS_SUCCESS / STATUS_FAILURE_*).
 */
private fun installApk(context: Context, uri: Uri, onDone: (Boolean, String) -> Unit) {
    try {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                session.openWrite("apk", 0, -1).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            } ?: run {
                onDone(false, "Could not read the APK file.")
                return
            }
            val intent = Intent(ACTION_INSTALL_STATUS).setPackage(context.packageName)
            val pi = PendingIntent.getBroadcast(
                context, sessionId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(pi.intentSender)
        } finally {
            runCatching { session.close() }
        }
        // Started — the receiver will report the result.
        onDone(true, "Installing…")
    } catch (e: Exception) {
        onDone(false, "Could not start the install: ${e.message}")
    }
}
