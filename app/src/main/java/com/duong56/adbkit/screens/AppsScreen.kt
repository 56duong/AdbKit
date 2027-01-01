package com.duong56.adbkit.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.Divider
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.duong56.adbkit.*
import com.duong56.adbkit.components.ConfirmDialog
import com.duong56.adbkit.components.DisconnectedHint
import com.duong56.adbkit.components.InputTextStyle
import com.duong56.adbkit.components.ScreenHeader
import com.duong56.adbkit.ui.theme.*

// ─── Helpers ─────────────────────────────────────────────────────────────────

private fun iconColorForPackage(pkg: String): Color {
    val hash   = pkg.hashCode()
    val colors = listOf(Accent, AccentSuccess, AccentWarn, AccentDanger, AccentDim)
    return colors[Math.abs(hash) % colors.size]
}

/** Returns Pair(displayName, sizeBytes) for a content URI, or null values if unavailable. */
internal fun uriMeta(context: android.content.Context, uri: Uri): Pair<String, Long> {
    var name = uri.lastPathSegment ?: "unknown.apk"
    var size = -1L
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
    } catch (_: Exception) {}
    return name to size
}

// ─── Screen ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(adbClient: AdbClient, isConnected: Boolean) {
    if (!isConnected) {
        Column(
            modifier = Modifier.fillMaxSize().background(Bg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(title = "App Manager")
            DisconnectedHint()
        }
        return
    }

    var apps       by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var isLoading  by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode  by remember { mutableStateOf(0) }

    var toDisable by remember { mutableStateOf<AppInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun setEnabled(app: AppInfo, enabled: Boolean) {
        adbClient.setAppEnabled(app.packageName, enabled) { success, message ->
            if (success) apps = apps.map {
                if (it.packageName == app.packageName) it.copy(isDisabled = !enabled) else it
            } else error = message
        }
    }

    fun uninstall(app: AppInfo) {
        adbClient.runCommandWithOutput("pm uninstall ${app.packageName} 2>&1") { output ->
            if (output.contains("Success")) apps = apps.filter { it.packageName != app.packageName }
            else error = output.trim().ifEmpty { "No response from device" }
        }
    }

    toDisable?.let { app ->
        AlertDialog(
            onDismissRequest = { toDisable = null },
            title = { Text("Disable app?") },
            text = {
                Text(app.packageName + if (app.isSystem)
                    "\n\nThis is a system app. Disabling it can stop the device from working properly." else "")
            },
            confirmButton = {
                TextButton(onClick = { setEnabled(app, false); toDisable = null }) {
                    Text("Disable", color = AccentDanger)
                }
            },
            dismissButton = { TextButton(onClick = { toDisable = null }) { Text("Cancel") } }
        )
    }

    error?.let {
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Could not change the app") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }
        )
    }

    val filtered = apps.filter {
        val matchesSearch = it.packageName.contains(searchQuery, ignoreCase = true) ||
                it.displayName.contains(searchQuery, ignoreCase = true)
        val matchesFilter = when (filterMode) {
            1    -> !it.isSystem
            2    -> it.isSystem
            3    -> it.isDisabled
            else -> true
        }
        matchesSearch && matchesFilter
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(title = "App Manager")

        // Install APK card (URL + local file)
        InstallApkCard(adbClient)

        // Load + search row
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    isLoading = true
                    adbClient.listAppsDetailed { result ->
                        apps      = result
                        isLoading = false
                    }
                },
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
                shape  = RoundedCornerShape(8.dp)
            ) {
                if (isLoading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Bg)
                else Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isLoading) "Loading…" else "Load Apps")
            }

            Box(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(BgCard).border(1.dp, Border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = TextDim, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        textStyle = InputTextStyle.copy(color = TextPrimary),
                        cursorBrush = SolidColor(Accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) Text("Search…", color = TextDim, fontSize = InputTextStyle.fontSize)
                            inner()
                        }
                    )
                }
            }
        }

        // Filter chips
        if (apps.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All", "User", "System", "Disabled").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = filterMode == idx,
                        onClick  = { filterMode = idx },
                        label    = { Text(label, fontSize = 11.sp) },
                        colors   = FilterChipDefaults.filterChipColors(
                            containerColor         = BgElevated,
                            labelColor             = TextSecondary,
                            selectedContainerColor = AccentGlow,
                            selectedLabelColor     = Accent
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor         = Border,
                            selectedBorderColor = Accent
                        )
                    )
                }
                Spacer(Modifier.weight(1f))
                Text("${filtered.size} shown", color = TextDim, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterVertically))
            }
        }

        if (apps.isEmpty() && !isLoading) {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Apps, null, tint = TextDim, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Tap Load Apps to fetch packages", color = TextDim)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    AppItem(app, adbClient, onUninstall = { uninstall(app) }) {
                        if (app.isDisabled) setEnabled(app, true) else toDisable = app
                    }
                }
            }
        }
    }
}

// ─── App item ─────────────────────────────────────────────────────────────────

@Composable
fun AppItem(
    app: AppInfo,
    adbClient: AdbClient,
    onUninstall: () -> Unit,
    onToggleEnabled: () -> Unit
) {
    var expanded = remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmUninstall by remember { mutableStateOf(false) }
    if (confirmUninstall) ConfirmDialog(
        title = "Uninstall app?",
        message = "${app.packageName}\n\nThe app and its data will be removed.",
        confirmLabel = "Uninstall",
        onConfirm = onUninstall,
        onDismiss = { confirmUninstall = false }
    )
    if (confirmClear) ConfirmDialog(
        title = "Clear app data?",
        message = "${app.packageName}\n\nThis deletes its accounts, settings and files. It cannot be undone.",
        confirmLabel = "Clear",
        onConfirm = { adbClient.runShell("pm clear ${app.packageName}") },
        onDismiss = { confirmClear = false }
    )
    val iconColor = iconColorForPackage(app.packageName)
    val context = LocalContext.current

    fun addToQuickLaunch() {
        val prefs = context.getSharedPreferences("adb_prefs", android.content.Context.MODE_PRIVATE)
        val list = loadQuickLaunches(prefs)
        val exists = list.any { !it.isCommand && it.packageOrCommand == app.packageName }
        if (!exists) saveQuickLaunches(prefs, list + QuickLaunchEntry(app.displayName, app.packageName))
        val message = if (exists) "Already in Quick Launch" else "Added to Quick Launch"
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    val initials  = app.displayName.split(" ").take(2)
        .map { it.firstOrNull()?.uppercaseChar() ?: ' ' }.joinToString("")

    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BgCard)
            .border(1.dp, Border, RoundedCornerShape(10.dp))
            .clickable { expanded.value = !expanded.value }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.15f))
                    .border(1.dp, iconColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(initials, color = iconColor, fontWeight = FontWeight.ExtraBold,
                    fontSize = if (initials.length > 1) 13.sp else 16.sp)
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.displayName, color = TextPrimary, fontWeight = FontWeight.Medium,
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    if (app.isDisabled) {
                        Text("OFF", color = AccentWarn, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    if (app.isSystem) {
                        Box(modifier = Modifier.clip(RoundedCornerShape(4.dp))
                            .background(AccentDim.copy(alpha = 0.15f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)) {
                            Text("SYS", color = AccentDim, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(app.packageName, color = TextSecondary, fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Icon(if (expanded.value) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null, tint = TextDim, modifier = Modifier.size(18.dp))
        }

        if (expanded.value) {
            Divider(color = Border, thickness = 1.dp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppActionButton("Launch", Icons.Default.Launch, Accent) {
                    adbClient.runShell("monkey -p ${app.packageName} -c android.intent.category.LAUNCHER 1")
                }
                AppActionButton("Quick Launch", Icons.Default.Add, Accent) { addToQuickLaunch() }
                AppActionButton("Stop", Icons.Default.Stop, AccentWarn) {
                    adbClient.runShell("am force-stop ${app.packageName}")
                }
                AppActionButton("Clear", Icons.Default.Delete, TextSecondary) {
                    confirmClear = true
                }
                AppActionButton(
                    if (app.isDisabled) "Enable" else "Disable",
                    if (app.isDisabled) Icons.Default.CheckCircle else Icons.Default.Block,
                    if (app.isDisabled) AccentSuccess else AccentWarn,
                    onToggleEnabled
                )
                if (!app.isSystem) {
                    AppActionButton("Uninstall", Icons.Default.DeleteForever, AccentDanger) {
                        confirmUninstall = true
                    }
                }
            }
        }
    }
}

@Composable
fun AppActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        shape  = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        modifier = Modifier.height(32.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, fontSize = 10.sp)
    }
}

// ─── Install APK card ─────────────────────────────────────────────────────────

enum class InstallState { IDLE, RUNNING, SUCCESS, FAILED }
enum class InstallTab   { URL, FILE }

@Composable
fun InstallApkCard(adbClient: AdbClient) {
    val context = LocalContext.current

    var expanded     by remember { mutableStateOf(false) }
    var activeTab    by remember { mutableStateOf(InstallTab.URL) }
    var state        by remember { mutableStateOf(InstallState.IDLE) }
    var progressMsg  by remember { mutableStateOf("") }
    var progressXfer by remember { mutableStateOf(0L) }
    var progressTotal by remember { mutableStateOf(-1L) }
    var resultMsg    by remember { mutableStateOf("") }

    // URL tab state
    var url by remember { mutableStateOf("") }

    // File tab state
    var pickedUri      by remember { mutableStateOf<Uri?>(null) }
    var pickedName     by remember { mutableStateOf("") }
    var pickedSize     by remember { mutableStateOf(-1L) }

    // File picker launcher — filters for APK files
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val (name, size) = uriMeta(context, uri)
            pickedUri  = uri
            pickedName = name
            pickedSize = size
            // Reset install state when a new file is picked
            if (state != InstallState.RUNNING) {
                state       = InstallState.IDLE
                resultMsg   = ""
                progressMsg = ""
            }
        }
    }

    fun resetState() {
        state        = InstallState.IDLE
        resultMsg    = ""
        progressMsg  = ""
        progressXfer = 0L
        progressTotal = -1L
    }

    val headerColor = when (state) {
        InstallState.SUCCESS -> AccentSuccess
        InstallState.FAILED  -> AccentDanger
        InstallState.RUNNING -> AccentWarn
        InstallState.IDLE    -> Accent
    }

    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgCard)
            .border(1.dp, headerColor.copy(alpha = if (state == InstallState.IDLE) 0.25f else 0.6f),
                RoundedCornerShape(12.dp))
    ) {
        // ── Collapsed header ────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                    .background(headerColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.InstallMobile, null, tint = headerColor, modifier = Modifier.size(18.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text("Install APK", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    when (state) {
                        InstallState.IDLE    -> "From URL or local file"
                        InstallState.RUNNING -> progressMsg.lines().firstOrNull() ?: "Installing…"
                        InstallState.SUCCESS -> "Installed successfully"
                        InstallState.FAILED  -> "Installation failed"
                    },
                    color    = if (state == InstallState.IDLE) TextDim else headerColor,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (state) {
                InstallState.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentWarn)
                InstallState.SUCCESS -> Icon(Icons.Default.CheckCircle, null,
                    tint = AccentSuccess, modifier = Modifier.size(20.dp))
                InstallState.FAILED  -> Icon(Icons.Default.Error, null,
                    tint = AccentDanger, modifier = Modifier.size(20.dp))
                InstallState.IDLE    -> Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    null, tint = TextDim, modifier = Modifier.size(18.dp))
            }
        }

        // ── Expanded body ───────────────────────────────────────────────────
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp).padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Divider(color = Border, thickness = 1.dp)

                // Tab selector
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgElevated)
                        .border(1.dp, Border, RoundedCornerShape(8.dp))
                ) {
                    listOf(InstallTab.URL to "From URL", InstallTab.FILE to "From File").forEach { (tab, label) ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier.weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) AccentGlow else Color.Transparent)
                                .clickable {
                                    if (state != InstallState.RUNNING) {
                                        activeTab = tab
                                        resetState()
                                    }
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(
                                    if (tab == InstallTab.URL) Icons.Default.Link else Icons.Default.FolderOpen,
                                    null,
                                    tint     = if (selected) Accent else TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(label,
                                    color    = if (selected) Accent else TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }

                // ── URL tab ────────────────────────────────────────────────
                if (activeTab == InstallTab.URL) {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgElevated)
                            .border(1.dp, if (url.isNotEmpty()) Accent.copy(alpha = 0.5f) else Border,
                                RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Link, null, tint = AccentDim, modifier = Modifier.size(16.dp))
                            BasicTextField(
                                value = url,
                                onValueChange = { url = it; if (state != InstallState.RUNNING) resetState() },
                                textStyle = InputTextStyle.copy(color = TextPrimary),
                                cursorBrush = SolidColor(Accent),
                                singleLine  = true,
                                modifier    = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (url.isEmpty()) Text("https://example.com/app.apk",
                                        color = TextDim, fontSize = InputTextStyle.fontSize)
                                    inner()
                                }
                            )
                            if (url.isNotEmpty()) {
                                IconButton(onClick = { url = ""; resetState() },
                                    modifier = Modifier.size(20.dp)) {
                                    Icon(Icons.Default.Close, null, tint = TextDim, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }

                    Text("The APK is downloaded directly onto the target device via curl/wget, then installed.",
                        color = TextDim, fontSize = 10.sp, lineHeight = 14.sp)

                    Button(
                        onClick = {
                            if (url.isBlank()) return@Button
                            state       = InstallState.RUNNING
                            progressMsg = "Starting…"
                            resultMsg   = ""
                            adbClient.installApkFromUrl(
                                url        = url.trim(),
                                onProgress = { msg -> progressMsg = msg },
                                onResult   = { success, msg ->
                                    state     = if (success) InstallState.SUCCESS else InstallState.FAILED
                                    resultMsg = msg
                                    progressMsg = ""
                                }
                            )
                        },
                        enabled  = url.isNotBlank() && state != InstallState.RUNNING,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors   = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
                        shape    = RoundedCornerShape(8.dp)
                    ) {
                        if (state == InstallState.RUNNING) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Bg)
                            Spacer(Modifier.width(8.dp))
                            Text("Installing…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download & Install", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // ── File tab ───────────────────────────────────────────────
                if (activeTab == InstallTab.FILE) {
                    // Picked file display / pick button
                    if (pickedUri == null) {
                        // Drop zone / pick button
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgElevated)
                                .border(1.dp, Border, RoundedCornerShape(10.dp))
                                .clickable { filePicker.launch("application/vnd.android.package-archive") }
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.FolderOpen, null, tint = AccentDim,
                                    modifier = Modifier.size(36.dp))
                                Text("Tap to pick an APK file", color = TextSecondary, fontSize = 13.sp)
                                Text("from your device storage", color = TextDim, fontSize = 11.sp)
                            }
                        }
                    } else {
                        // File info card
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgElevated)
                                .border(1.dp, Accent.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                    .background(Accent.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Android, null, tint = Accent, modifier = Modifier.size(22.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(pickedName, color = TextPrimary, fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (pickedSize > 0) {
                                    Text(adbClient.formatBytes(pickedSize), color = TextSecondary, fontSize = 11.sp)
                                }
                            }

                            // Change file button
                            if (state != InstallState.RUNNING) {
                                IconButton(
                                    onClick = {
                                        filePicker.launch("application/vnd.android.package-archive")
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.SwapHoriz, null, tint = AccentDim, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        // Progress bar during transfer
                        if (state == InstallState.RUNNING && progressTotal > 0) {
                            val progress = (progressXfer.toFloat() / progressTotal).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    progress = progress,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                                    color    = AccentWarn,
                                    trackColor = BgElevated
                                )
                                Row(modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(adbClient.formatBytes(progressXfer), color = TextDim, fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace)
                                    Text("${(progress * 100).toInt()}%", color = AccentWarn, fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold)
                                    Text(adbClient.formatBytes(progressTotal), color = TextDim, fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace)
                                }
                            }
                        } else if (state == InstallState.RUNNING) {
                            LinearProgressIndicator(
                                modifier   = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                                color      = AccentWarn,
                                trackColor = BgElevated
                            )
                        }

                        // Install button
                        Button(
                            onClick = {
                                val uri = pickedUri ?: return@Button
                                state        = InstallState.RUNNING
                                progressMsg  = "Opening file…"
                                progressXfer = 0L
                                progressTotal = pickedSize
                                resultMsg    = ""
                                try {
                                    val stream = context.contentResolver.openInputStream(uri)
                                        ?: return@Button run {
                                            state     = InstallState.FAILED
                                            resultMsg = "Could not open file"
                                        }
                                    adbClient.installApkFromStream(
                                        inputStream = stream,
                                        fileName    = pickedName,
                                        fileSize    = pickedSize,
                                        onProgress  = { xfer, total, msg ->
                                            progressXfer  = xfer
                                            progressTotal = total
                                            progressMsg   = msg
                                        },
                                        onResult = { success, msg ->
                                            state     = if (success) InstallState.SUCCESS else InstallState.FAILED
                                            resultMsg = msg
                                            progressMsg = ""
                                            if (success) pickedUri = null  // clear after success
                                        }
                                    )
                                } catch (e: Exception) {
                                    state     = InstallState.FAILED
                                    resultMsg = "Error: ${e.message}"
                                }
                            },
                            enabled  = state != InstallState.RUNNING,
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            colors   = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
                            shape    = RoundedCornerShape(8.dp)
                        ) {
                            if (state == InstallState.RUNNING) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Bg)
                                Spacer(Modifier.width(8.dp))
                                Text(progressMsg.lines().firstOrNull() ?: "Installing…", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.InstallMobile, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Push & Install", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // ── Result / progress message ──────────────────────────────
                val displayMsg = when {
                    state == InstallState.RUNNING && activeTab == InstallTab.URL -> progressMsg
                    state != InstallState.IDLE && resultMsg.isNotEmpty()         -> resultMsg
                    else -> ""
                }

                AnimatedVisibility(visible = displayMsg.isNotEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(when (state) {
                                InstallState.SUCCESS -> AccentSuccess.copy(alpha = 0.08f)
                                InstallState.FAILED  -> AccentDanger.copy(alpha = 0.08f)
                                else                 -> BgElevated
                            })
                            .border(1.dp, when (state) {
                                InstallState.SUCCESS -> AccentSuccess.copy(alpha = 0.3f)
                                InstallState.FAILED  -> AccentDanger.copy(alpha = 0.3f)
                                else                 -> Border
                            }, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                displayMsg,
                                color = when (state) {
                                    InstallState.SUCCESS -> AccentSuccess
                                    InstallState.FAILED  -> AccentDanger
                                    else                 -> TextSecondary
                                },
                                fontSize       = 11.sp,
                                fontFamily     = FontFamily.Monospace,
                                lineHeight     = 16.sp
                            )
                        }
                    }
                }

                // Reset button after terminal state
                if (state == InstallState.SUCCESS || state == InstallState.FAILED) {
                    TextButton(
                        onClick  = { resetState() },
                        modifier = Modifier.align(Alignment.End),
                        colors   = ButtonDefaults.textButtonColors(contentColor = TextDim)
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}