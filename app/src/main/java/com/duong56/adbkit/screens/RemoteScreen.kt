package com.duong56.adbkit.screens

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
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
import com.duong56.adbkit.components.InputTextStyle
import com.duong56.adbkit.components.ScreenHeader
import com.duong56.adbkit.components.adbTextFieldColors
import com.duong56.adbkit.components.clearFocusOnTap
import com.duong56.adbkit.ui.theme.*
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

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
    var devices by remember { mutableStateOf(loadDevices(prefs)) }
    var showSaveDevice by remember { mutableStateOf(false) }

    // Kept here, not inside the card, so the picked file survives a reconnect
    var pickedFile by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var pickedSize by remember { mutableStateOf(-1L) }
    var fileStatus by remember { mutableStateOf("") }
    var sendingFile by remember { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val (name, size) = uriMeta(context, uri)
            pickedFile = uri
            pickedName = name.replace('/', '_')
            pickedSize = size
            fileStatus = ""
        }
    }

    fun sendPickedFile() {
        val uri = pickedFile ?: return
        val name = pickedName
        val size = pickedSize
        val stream = try { context.contentResolver.openInputStream(uri) } catch (_: Exception) { null }
        if (stream == null) {
            fileStatus = "Could not open the file"
            return
        }
        sendingFile = true
        fileStatus = "Sending..."
        adbClient.sendFile(
            inputStream = stream,
            remotePath = "/sdcard/Download/$name",
            onProgress = { sent ->
                val total = if (size > 0) " / ${adbClient.formatBytes(size)}" else ""
                fileStatus = "Sending... ${adbClient.formatBytes(sent)}$total"
            },
            onResult = { error ->
                sendingFile = false
                fileStatus = error ?: "Saved to Download/$name"
            }
        )
    }

    fun connectTo(host: String) {
        focusManager.clearFocus()
        if (isConnected) {
            adbClient.disconnect()
            onConnectionChange(false, "Connecting...")
        }
        ip = host
        onConnectingChange(true)
        onUserDisconnectedChange(false)
        adbClient.connect(context, host) { success, msg ->
            onConnectingChange(false)
            onConnectionChange(success, msg)
        }
    }

    if (showSaveDevice) {
        SaveDeviceDialog(
            initialName = devices.firstOrNull { it.ip == ip.trim() }?.name ?: "",
            onDismiss = { showSaveDevice = false },
            onSave = { name ->
                devices = devices.filter { it.ip != ip.trim() } + SavedDevice(name, ip.trim())
                saveDevices(prefs, devices)
                showSaveDevice = false
            }
        )
    }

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
                    SelectionContainer {
                        Text(
                            statusMessage,
                            color = if (isConnected) AccentSuccess else TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                OutlinedTextField(
                    textStyle = InputTextStyle,
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("Device IP (:port optional)", fontSize = InputTextStyle.fontSize) },
                    placeholder = { Text("192.168.x.x:5555", fontSize = InputTextStyle.fontSize) },
                    leadingIcon = { Icon(Icons.Default.Wifi, null, tint = AccentDim) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = adbTextFieldColors(),
                    trailingIcon = {
                        IconButton(onClick = { showSaveDevice = true }, enabled = ip.isNotBlank()) {
                            Icon(Icons.Default.BookmarkAdd, "Save device", tint = Accent)
                        }
                    }
                )

                devices.forEach { device ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { connectTo(device.ip) },
                            enabled = !isConnecting,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text("${device.name}  ·  ${device.ip}", fontSize = 12.sp)
                        }
                        IconButton(onClick = {
                            devices = devices - device
                            saveDevices(prefs, devices)
                        }) {
                            Icon(Icons.Default.Close, "Remove", tint = AccentDanger, modifier = Modifier.size(16.dp))
                        }
                    }
                }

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
                        onClick = { connectTo(ip.trim()) },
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

                AdbCard(label = "SEND TEXT") {
                    SendText(adbClient)
                }

                AdbCard(label = "SEND FILE") {
                    if (pickedFile != null) Text(pickedName, color = TextPrimary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RemoteKey(Icons.Default.FolderOpen, "Choose", Accent, Modifier.weight(1f)) {
                            if (!sendingFile) filePicker.launch("*/*")
                        }
                        RemoteKey(Icons.Default.UploadFile, "Send", AccentSuccess, Modifier.weight(1f)) {
                            if (!sendingFile) sendPickedFile()
                        }
                    }
                    if (fileStatus.isNotEmpty()) SelectionContainer {
                        Text(fileStatus, color = TextSecondary, fontSize = 11.sp)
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
            Column(
                modifier = Modifier.clearFocusOnTap(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    textStyle = InputTextStyle,
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Button Label", fontSize = InputTextStyle.fontSize) },
                    placeholder = { Text("e.g. Netflix", fontSize = InputTextStyle.fontSize) },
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
                    textStyle = InputTextStyle,
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(if (isCommand) "Shell Command" else "Package Name", fontSize = InputTextStyle.fontSize) },
                    placeholder = { Text(if (isCommand) "am start -a android.settings.SETTINGS" else "com.example.app", fontSize = InputTextStyle.fontSize) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = adbTextFieldColors()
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

data class SavedDevice(val name: String, val ip: String)

private fun loadDevices(prefs: SharedPreferences): List<SavedDevice> = try {
    val array = JSONArray(prefs.getString("saved_devices", "[]"))
    List(array.length()) { i ->
        array.getJSONObject(i).let { SavedDevice(it.getString("name"), it.getString("ip")) }
    }
} catch (_: JSONException) {
    emptyList()
}

private fun saveDevices(prefs: SharedPreferences, devices: List<SavedDevice>) {
    val array = JSONArray()
    devices.forEach { array.put(JSONObject().put("name", it.name).put("ip", it.ip)) }
    prefs.edit().putString("saved_devices", array.toString()).apply()
}

@Composable
private fun SaveDeviceDialog(initialName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Save device", color = TextPrimary) },
        text = {
            Column(modifier = Modifier.clearFocusOnTap().fillMaxWidth()) {
                OutlinedTextField(
                    textStyle = InputTextStyle,
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name", fontSize = InputTextStyle.fontSize) },
                    placeholder = { Text("e.g. Living room TV", fontSize = InputTextStyle.fontSize) },
                    singleLine = true,
                    colors = adbTextFieldColors()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SendText(adbClient: AdbClient) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    // "input text" only handles printable ASCII
    val supported = text.all { it.code in 32..126 }

    OutlinedTextField(
        textStyle = InputTextStyle,
        value = text,
        onValueChange = { text = it; error = "" },
        label = { Text("Text to type on the device", fontSize = InputTextStyle.fontSize) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrect = false),
        modifier = Modifier.fillMaxWidth(),
        colors = adbTextFieldColors()
    )
    if (!supported) {
        Text("Only unaccented English letters, numbers and symbols can be sent.", color = AccentWarn, fontSize = 11.sp)
    } else if (error.isNotEmpty()) {
        Text(error, color = AccentDanger, fontSize = 11.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RemoteKey(Icons.Default.Send, "Send", Accent, Modifier.weight(1f)) {
            if (text.isNotEmpty() && supported) {
                adbClient.sendText(text) { error = it }
                text = ""
            }
        }
        RemoteKey(Icons.Default.Backspace, "Delete", AccentWarn, Modifier.weight(1f)) { adbClient.sendKey(67) }
        RemoteKey(Icons.Default.KeyboardReturn, "Enter", AccentSuccess, Modifier.weight(1f)) { adbClient.sendKey(66) }
    }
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