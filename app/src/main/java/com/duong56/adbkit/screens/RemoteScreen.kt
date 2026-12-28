package com.duong56.adbkit.screens

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.duong56.adbkit.*
import com.duong56.adbkit.components.AdbCard
import com.duong56.adbkit.components.ScreenHeader
import com.duong56.adbkit.components.adbTextFieldColors
import com.duong56.adbkit.ui.theme.*

private const val PREFS_NAME = "adb_prefs"
private const val PREF_IP = "last_ip"
private const val PREF_QUICK_LAUNCHES = "quick_launches"

data class QuickLaunchEntry(val label: String, val packageOrCommand: String, val isCommand: Boolean = false)

@Composable
fun RemoteScreen(
    adbClient: AdbClient,
    context: Context,
    isConnected: Boolean,
    statusMessage: String,
    isConnecting: Boolean,
    onConnectingChange: (Boolean) -> Unit,
    onUserDisconnectedChange: (Boolean) -> Unit,
    onConnectionChange: (Boolean, String) -> Unit
) {
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    // Persist IP
    var ip by rememberSaveable {
        mutableStateOf(prefs.getString(PREF_IP, "192.168.1.57") ?: "192.168.1.57")
    }

    // Persist quick launches as "label|packageOrCmd|isCmd" separated by \n
    var quickLaunches by remember {
        mutableStateOf(loadQuickLaunches(prefs))
    }

    var autoConnect by remember { mutableStateOf(prefs.getBoolean("auto_connect", false)) }
    var showAddLaunchDialog by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    // Save IP whenever it changes
    LaunchedEffect(ip) {
        prefs.edit().putString(PREF_IP, ip).apply()
    }

    // Save quick launches whenever they change
    LaunchedEffect(quickLaunches) {
        saveQuickLaunches(prefs, quickLaunches)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                focusManager.clearFocus()
            }
            .verticalScroll(rememberScrollState())
            .background(Bg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(title = "ADB Remote")

        // Connection card
        AdbCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.size(10.dp).clip(CircleShape)
                            .background(if (isConnected) AccentSuccess else AccentDanger)
                    )
                    Text(
                        statusMessage,
                        color = if (isConnected) AccentSuccess else TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("Device IP Address") },
                    placeholder = { Text("192.168.x.x") },
                    leadingIcon = { Icon(Icons.Default.Wifi, null, tint = AccentDim) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = adbTextFieldColors()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable {
                        autoConnect = !autoConnect
                        prefs.edit().putBoolean("auto_connect", autoConnect).apply()
                    }
                ) {
                    Checkbox(
                        checked = autoConnect,
                        onCheckedChange = null,
                        modifier = Modifier.padding(8.dp),
                        colors = CheckboxDefaults.colors(checkedColor = Accent, uncheckedColor = TextSecondary)
                    )
                    Text("Auto-connect when opening the app", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onConnectingChange(true)
                            onUserDisconnectedChange(false)
                            adbClient.connect(context, ip) { success, msg ->
                                onConnectingChange(false)
                                onConnectionChange(success, msg)
                            }
                        },
                        enabled = !isConnected && !isConnecting,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Bg)
                        } else {
                            Icon(Icons.Default.Link, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isConnecting) "Connecting..." else "Connect", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            onUserDisconnectedChange(true)
                            adbClient.disconnect()
                            onConnectionChange(false, "Disconnected")
                        },
                        enabled = isConnected,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (isConnected) AccentDanger else Border),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentDanger)
                    ) {
                        Icon(Icons.Default.LinkOff, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Disconnect")
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isConnected,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // D-Pad
                AdbCard(label = "NAVIGATION") {
                    DPad(adbClient)
                }

                // System buttons
                AdbCard(label = "SYSTEM") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SystemKeyButton(Icons.Default.Home, "Home", 3, adbClient, Modifier.weight(1f))
                        SystemKeyButton(Icons.Default.ArrowBack, "Back", 4, adbClient, Modifier.weight(1f))
                        SystemKeyButton(Icons.Default.Menu, "Recents", 187, adbClient, Modifier.weight(1f))
                        SystemKeyButton(Icons.Default.PowerSettingsNew, "Power", 26, adbClient, Modifier.weight(1f))
                    }
                }

                // Media control
                AdbCard(label = "MEDIA") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        RemoteKey(Icons.Default.SkipPrevious, "Prev", Accent, Modifier.weight(1f)) { adbClient.sendKey(88) }
                        RemoteKey(Icons.Default.PlayArrow, "Play", AccentSuccess, Modifier.weight(1f)) { adbClient.sendKey(85) }
                        RemoteKey(Icons.Default.Pause, "Pause", AccentWarn, Modifier.weight(1f)) { adbClient.sendKey(86) }
                        RemoteKey(Icons.Default.SkipNext, "Next", Accent, Modifier.weight(1f)) { adbClient.sendKey(87) }
                    }
                }

                // Quick launch — editable
                AdbCard(label = "QUICK LAUNCH") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickLaunches.forEachIndexed { index, entry ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (entry.isCommand) {
                                            adbClient.runShell(entry.packageOrCommand)
                                        } else {
                                            adbClient.runShell("monkey -p ${entry.packageOrCommand} -c android.intent.category.LAUNCHER 1")
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(
                                        if (entry.isCommand) Icons.Default.Terminal else Icons.Default.Apps,
                                        null,
                                        modifier = Modifier.size(14.dp),
                                        tint = AccentDim
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(entry.label, fontSize = 12.sp)
                                }
                                IconButton(
                                    onClick = { quickLaunches = quickLaunches.toMutableList().also { it.removeAt(index) } },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Close, null, tint = AccentDanger, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        // Add button
                        OutlinedButton(
                            onClick = { showAddLaunchDialog = true },
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Accent.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Quick Launch", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (!isConnected) {
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(BgElevated).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Cable, null, tint = TextDim, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Connect to a device to start", color = TextDim, style = MaterialTheme.typography.bodyMedium)
                    Text("Make sure ADB over Wi-Fi is enabled", color = TextDim, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (showAddLaunchDialog) {
        AddQuickLaunchDialog(
            onDismiss = { showAddLaunchDialog = false },
            onAdd = { entry ->
                quickLaunches = quickLaunches + entry
                showAddLaunchDialog = false
            }
        )
    }
}

@Composable
fun AddQuickLaunchDialog(
    onDismiss: () -> Unit,
    onAdd: (QuickLaunchEntry) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var isCommand by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        tonalElevation = 0.dp,
        title = { Text("Add Quick Launch", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Button Label") },
                    placeholder = { Text("e.g. Netflix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = adbTextFieldColors()
                )

                // Toggle: package or shell command
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgElevated)
                        .border(1.dp, Border, RoundedCornerShape(8.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(false to "Package Name", true to "Shell Command").forEach { (cmd, txt) ->
                        Box(
                            modifier = Modifier.weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isCommand == cmd) AccentGlow else Color.Transparent)
                                .clickable { isCommand = cmd }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(txt, color = if (isCommand == cmd) Accent else TextSecondary, fontSize = 12.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(if (isCommand) "Shell Command" else "Package Name") },
                    placeholder = { Text(if (isCommand) "am start -a android.settings.SETTINGS" else "com.example.app") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = adbTextFieldColors(),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (label.isNotBlank() && value.isNotBlank()) {
                        onAdd(QuickLaunchEntry(label.trim(), value.trim(), isCommand))
                    }
                },
                enabled = label.isNotBlank() && value.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)) {
                Text("Cancel")
            }
        }
    )
}

fun loadQuickLaunches(prefs: SharedPreferences): List<QuickLaunchEntry> {
    val raw = prefs.getString(PREF_QUICK_LAUNCHES, null) ?: return listOf(
        QuickLaunchEntry("Settings", "am start -a android.settings.SETTINGS", true)
    )
    return raw.split("\n").mapNotNull { line ->
        val parts = line.split("|")
        if (parts.size >= 3) QuickLaunchEntry(parts[0], parts[1], parts[2] == "1") else null
    }
}

fun saveQuickLaunches(prefs: SharedPreferences, list: List<QuickLaunchEntry>) {
    val raw = list.joinToString("\n") { "${it.label}|${it.packageOrCommand}|${if (it.isCommand) "1" else "0"}" }
    prefs.edit().putString(PREF_QUICK_LAUNCHES, raw).apply()
}

@Composable
fun DPad(adbClient: AdbClient) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        DPadButton(Icons.Default.KeyboardArrowUp, "Up") { adbClient.sendKey(19) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            DPadButton(Icons.Default.KeyboardArrowLeft, "Left") { adbClient.sendKey(21) }
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(AccentGlow, Color.Transparent)))
                    .border(2.dp, Accent, CircleShape)
                    .clickable { adbClient.sendKey(66) },
                contentAlignment = Alignment.Center
            ) {
                Text("OK", color = Accent, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
            DPadButton(Icons.Default.KeyboardArrowRight, "Right") { adbClient.sendKey(22) }
        }
        DPadButton(Icons.Default.KeyboardArrowDown, "Down") { adbClient.sendKey(20) }
    }
}

@Composable
fun DPadButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
            .background(BgElevated).border(1.dp, Border, RoundedCornerShape(12.dp))
    ) {
        Icon(icon, desc, tint = TextPrimary, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun SystemKeyButton(icon: ImageVector, label: String, keyCode: Int, adbClient: AdbClient, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        IconButton(
            onClick = { adbClient.sendKey(keyCode) },
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                .background(BgElevated).border(1.dp, Border, RoundedCornerShape(10.dp))
        ) {
            Icon(icon, label, tint = TextSecondary, modifier = Modifier.size(22.dp))
        }
        Text(label, color = TextDim, fontSize = 10.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun RemoteKey(icon: ImageVector, label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        contentPadding = PaddingValues(4.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, modifier = Modifier.size(18.dp))
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        }
    }
}