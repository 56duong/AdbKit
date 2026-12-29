package com.duong56.adbkit.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duong56.adbkit.AdbClient
import com.duong56.adbkit.components.AdbCard
import com.duong56.adbkit.components.ConfirmDialog
import com.duong56.adbkit.components.DisconnectedHint
import com.duong56.adbkit.components.ScreenHeader
import com.duong56.adbkit.ui.theme.Accent
import com.duong56.adbkit.ui.theme.AccentDanger
import com.duong56.adbkit.ui.theme.AccentDim
import com.duong56.adbkit.ui.theme.AccentSuccess
import com.duong56.adbkit.ui.theme.AccentWarn
import com.duong56.adbkit.ui.theme.Bg
import com.duong56.adbkit.ui.theme.BgCard
import com.duong56.adbkit.ui.theme.BgElevated
import com.duong56.adbkit.ui.theme.Border
import com.duong56.adbkit.ui.theme.TextDim
import com.duong56.adbkit.ui.theme.TextPrimary
import com.duong56.adbkit.ui.theme.TextSecondary

@Composable
fun SystemScreen(adbClient: AdbClient, isConnected: Boolean) {
    var brightness by remember { mutableStateOf(128f) }
    var mediaVolume by remember { mutableStateOf(8f) }
    var ringerVolume by remember { mutableStateOf(5f) }
    var mediaMax by remember { mutableStateOf(15f) }
    var ringerMax by remember { mutableStateOf(7f) }
    var autoRotate by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }

    // Guard: show disconnected state without crashing
    if (!isConnected) {
        Column(
            modifier = Modifier.fillMaxSize().background(Bg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(title = "System Control")
            DisconnectedHint()
        }
        return
    }

    // Show the device's current values instead of fixed defaults
    LaunchedEffect(Unit) {
        adbClient.runCommandWithOutput("settings get system screen_brightness") { output ->
            output.trim().toFloatOrNull()?.let { brightness = it.coerceIn(0f, 255f) }
        }
        adbClient.runCommandWithOutput("cmd media_session volume --stream 3 --get || media volume --stream 3 --get") { output ->
            parseVolume(output)?.let { (value, max) -> mediaVolume = value; mediaMax = max }
        }
        adbClient.runCommandWithOutput("cmd media_session volume --stream 2 --get || media volume --stream 2 --get") { output ->
            parseVolume(output)?.let { (value, max) -> ringerVolume = value; ringerMax = max }
        }
        adbClient.runCommandWithOutput("settings get system accelerometer_rotation") { output ->
            autoRotate = output.trim() == "1"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(title = "System Control")

        if (!isConnected) {
            DisconnectedHint()
            return@Column
        }

        // Tab row
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = BgCard,
            contentColor = Accent,
            indicator = { tabPositions ->
                TabRowDefaults.Indicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = Accent
                )
            }
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Controls", fontSize = 12.sp) },
                selectedContentColor = Accent,
                unselectedContentColor = TextSecondary
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Device Info", fontSize = 12.sp) },
                selectedContentColor = Accent,
                unselectedContentColor = TextSecondary
            )
        }

        when (selectedTab) {
            0 -> SystemControlsContent(adbClient, brightness, mediaVolume, ringerVolume,
                onBrightness = { brightness = it },
                onMedia = { mediaVolume = it },
                onRinger = { ringerVolume = it },
                mediaMax = mediaMax,
                ringerMax = ringerMax,
                autoRotate = autoRotate,
                onAutoRotate = { autoRotate = it }
            )
            1 -> DeviceInfoContent(adbClient)
        }
    }
}

@Composable
fun SystemControlsContent(
    adbClient: AdbClient,
    brightness: Float,
    mediaVolume: Float,
    ringerVolume: Float,
    onBrightness: (Float) -> Unit,
    onMedia: (Float) -> Unit,
    onRinger: (Float) -> Unit,
    mediaMax: Float,
    ringerMax: Float,
    autoRotate: Boolean,
    onAutoRotate: (Boolean) -> Unit
) {
    var confirmAirplane by remember { mutableStateOf(false) }
    if (confirmAirplane) ConfirmDialog(
        title = "Turn on airplane mode?",
        message = "This can cut the connection, and you may have to turn it off on the device itself.",
        confirmLabel = "Turn on",
        onConfirm = {
            // The first command is for newer Android, the rest for older versions
            adbClient.runShell(
                "cmd connectivity airplane-mode enable || " +
                        "{ settings put global airplane_mode_on 1; am broadcast -a android.intent.action.AIRPLANE_MODE; }"
            )
        },
        onDismiss = { confirmAirplane = false }
    )

    var confirmWifi by remember { mutableStateOf(false) }
    if (confirmWifi) ConfirmDialog(
        title = "Toggle Wi-Fi?",
        message = "If Wi-Fi is on, this turns it off and disconnects you. You will have to turn it back on from the device.",
        confirmLabel = "Toggle",
        onConfirm = {
            // wifi_on: 0 = off, 3 = off because of airplane mode
            adbClient.runShell(
                "case \$(settings get global wifi_on) in 0|3) svc wifi enable;; *) svc wifi disable;; esac"
            )
        },
        onDismiss = { confirmWifi = false }
    )

    var confirmReboot by remember { mutableStateOf(false) }
    if (confirmReboot) ConfirmDialog(
        title = "Reboot device?",
        message = "The connection will drop while the device restarts.",
        confirmLabel = "Reboot",
        onConfirm = { adbClient.runShell("reboot") },
        onDismiss = { confirmReboot = false }
    )

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Brightness
        AdbCard(label = "DISPLAY") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Brightness6, null, tint = AccentWarn, modifier = Modifier.size(20.dp))
                        Text("Brightness", color = TextPrimary, fontWeight = FontWeight.Medium)
                    }
                    Text("${brightness.toInt()}", color = AccentWarn, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = brightness,
                    onValueChange = onBrightness,
                    onValueChangeFinished = { adbClient.setBrightness(brightness.toInt()) },
                    valueRange = 0f..255f,
                    colors = SliderDefaults.colors(thumbColor = AccentWarn, activeTrackColor = AccentWarn, inactiveTrackColor = BgElevated)
                )
                Divider(color = Border, thickness = 1.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ActionChip("Screen On", Icons.Default.LightMode, AccentSuccess, Modifier.weight(1f)) { adbClient.sendKey(224) }
                    ActionChip("Screen Off", Icons.Default.DarkMode, TextSecondary, Modifier.weight(1f)) { adbClient.sendKey(223) }
                    ActionChip(
                        if (autoRotate) "Rotate On" else "Rotate Off",
                        if (autoRotate) Icons.Default.ScreenRotation else Icons.Default.ScreenLockRotation,
                        if (autoRotate) Accent else TextSecondary,
                        Modifier.weight(1f)
                    ) {
                        onAutoRotate(!autoRotate)
                        adbClient.runShell("settings put system accelerometer_rotation ${if (autoRotate) 0 else 1}")
                    }
                }
            }
        }

        // Volume
        AdbCard(label = "VOLUME") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                VolumeSlider("Media", Icons.Default.MusicNote, Accent, mediaVolume, mediaMax, onMedia) {
                    adbClient.setVolume(3, mediaVolume.toInt())
                }
                VolumeSlider("Ringer", Icons.Default.Notifications, AccentSuccess, ringerVolume, ringerMax, onRinger) {
                    adbClient.setVolume(2, ringerVolume.toInt())
                }
            }
        }

        // Quick actions
        AdbCard(label = "QUICK ACTIONS") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Screenshot", Icons.Default.Screenshot, Accent, Modifier.weight(1f)) {
                        adbClient.runShell("screencap /sdcard/screenshot.png")
                    }
                    ActionChip("Clear Recents", Icons.Default.ClearAll, AccentWarn, Modifier.weight(1f)) {
                        adbClient.runShell("am kill-all")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Airplane Mode", Icons.Default.AirplanemodeActive, TextSecondary, Modifier.weight(1f)) {
                        confirmAirplane = true
                    }
                    ActionChip("WiFi Toggle", Icons.Default.Wifi, AccentSuccess, Modifier.weight(1f)) {
                        confirmWifi = true
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Bluetooth On", Icons.Default.Bluetooth, Accent, Modifier.weight(1f)) {
                        adbClient.runShell("svc bluetooth enable")
                    }
                    ActionChip("Bluetooth Off", Icons.Default.BluetoothDisabled, AccentDanger, Modifier.weight(1f)) {
                        adbClient.runShell("svc bluetooth disable")
                    }
                }
            }
        }

        PrivateDnsCard(adbClient)

        // Developer
        AdbCard(label = "DEVELOPER") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Show Touches", Icons.Default.TouchApp, AccentWarn, Modifier.weight(1f)) {
                        adbClient.runShell("settings put system show_touches 1")
                    }
                    ActionChip("Hide Touches", Icons.Default.TouchApp, TextSecondary, Modifier.weight(1f)) {
                        adbClient.runShell("settings put system show_touches 0")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip("Layout Bounds", Icons.Default.GridOn, AccentSuccess, Modifier.weight(1f)) {
                        adbClient.runShell("setprop debug.layout true; service call activity 1599295570")
                    }
                    ActionChip("Reboot", Icons.Default.RestartAlt, AccentDanger, Modifier.weight(1f)) {
                        confirmReboot = true
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceInfoContent(adbClient: AdbClient) {
    var deviceInfo by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var isLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isLoading = true
        adbClient.getDeviceInfo { info ->
            deviceInfo = info
            isLoading = false
        }
    }

    if (isLoading) {
        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Accent)
                Text("Fetching device info...", color = TextDim, fontSize = 13.sp)
            }
        }
        return
    }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Refresh button
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(
                onClick = {
                    isLoading = true
                    adbClient.getDeviceInfo { info -> deviceInfo = info; isLoading = false }
                },
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent)
            ) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Refresh", fontSize = 12.sp)
            }
        }

        DeviceInfoSection("DEVICE", listOf(
            Triple(Icons.Default.PhoneAndroid, "Model", deviceInfo["MODEL"]),
            Triple(Icons.Default.Business, "Brand", deviceInfo["BRAND"]),
            Triple(Icons.Default.Tag, "Serial", deviceInfo["SERIAL"]),
            Triple(Icons.Default.Memory, "Board", deviceInfo["BOARD"]),
            Triple(Icons.Default.DeveloperMode, "CPU ABI", deviceInfo["CPU_ABI"]),
        ))

        DeviceInfoSection("SOFTWARE", listOf(
            Triple(Icons.Default.Android, "Android Version", deviceInfo["ANDROID"]),
            Triple(Icons.Default.Code, "SDK Level", deviceInfo["SDK"]),
            Triple(Icons.Default.Build, "Build ID", deviceInfo["BUILD"]),
        ))

        DeviceInfoSection("HARDWARE", listOf(
            Triple(Icons.Default.AspectRatio, "Resolution", deviceInfo["RESOLUTION"]),
            Triple(Icons.Default.Compress, "Density", deviceInfo["DENSITY"]?.let { "${it} dpi" }),
            Triple(Icons.Default.BatteryFull, "Battery", deviceInfo["BATTERY"]?.let { "$it%" }),
            Triple(Icons.Default.PowerSettingsNew, "Battery Status", deviceInfo["BATTERY_STATUS"]?.let {
                when(it.trim()) { "2" -> "Charging"; "3" -> "Discharging"; "4" -> "Not charging"; "5" -> "Full"; else -> it }
            }),
        ))

        DeviceInfoSection("MEMORY & STORAGE", listOf(
            Triple(Icons.Default.Memory, "Total RAM", deviceInfo["TOTAL_RAM"]?.let { formatKb(it) }),
            Triple(Icons.Default.Memory, "Free RAM", deviceInfo["FREE_RAM"]?.let { formatKb(it) }),
            Triple(Icons.Default.Storage, "Total Storage", deviceInfo["STORAGE"]?.let { formatKb(it) }),
            Triple(Icons.Default.Storage, "Free Storage", deviceInfo["FREE_STORAGE"]?.let { formatKb(it) }),
        ))

        DeviceInfoSection("NETWORK", listOf(
            Triple(Icons.Default.Wifi, "IP Address", deviceInfo["IP"]),
            Triple(Icons.Default.Wifi, "WiFi SSID", deviceInfo["WIFI_SSID"]),
            Triple(Icons.Default.Timer, "Uptime", deviceInfo["UPTIME"]),
        ))

        Spacer(Modifier.height(8.dp))
    }
}

/** Reads "volume is 8 in range [0..15]" as (8, 15). */
private fun parseVolume(output: String): Pair<Float, Float>? {
    val match = Regex("""volume is (\d+) in range \[\d+\.\.(\d+)]""").find(output) ?: return null
    val (value, max) = match.destructured
    return value.toFloat() to max.toFloat()
}

fun formatKb(raw: String): String {
    val kb = raw.trim().toLongOrNull() ?: return raw
    return when {
        kb >= 1024 * 1024 -> "%.1f GB".format(kb / 1024.0 / 1024.0)
        kb >= 1024 -> "%.0f MB".format(kb / 1024.0)
        else -> "$kb KB"
    }
}

@Composable
fun DeviceInfoSection(
    title: String,
    items: List<Triple<ImageVector, String, String?>>
) {
    AdbCard(label = title) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { (icon, label, value) ->
                if (value != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, tint = AccentDim, modifier = Modifier.size(16.dp))
                            Text(label, color = TextSecondary, fontSize = 12.sp)
                        }
                        Text(
                            value,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VolumeSlider(
    label: String,
    icon: ImageVector,
    color: Color,
    value: Float,
    maxValue: Float,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
                Text(label, color = TextPrimary, fontSize = 13.sp)
            }
            Text(
                "${value.toInt()} / ${maxValue.toInt()}",
                color = color,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = 0f..maxValue,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = BgElevated)
        )
    }
}

@Composable
fun ActionChip(
    label: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}