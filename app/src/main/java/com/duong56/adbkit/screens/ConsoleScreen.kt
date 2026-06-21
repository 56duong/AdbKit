package com.duong56.adbkit.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.duong56.adbkit.*
import com.duong56.adbkit.components.DisconnectedHint
import com.duong56.adbkit.components.ScreenHeader
import com.duong56.adbkit.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsoleScreen(
    adbClient: AdbClient,
    isConnected: Boolean,
    log: String,
    onClear: () -> Unit
) {
    var command by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()
    val history = remember { mutableStateListOf<String>() }
    var historyIndex by remember { mutableStateOf(-1) }
    var showHistory by remember { mutableStateOf(false) }

    // Guard: show disconnected state without crashing
    if (!isConnected) {
        Column(
            modifier = Modifier.fillMaxSize().background(Bg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(title = "ADB Console")
            DisconnectedHint()
        }
        return
    }

    // Auto scroll on new output
    LaunchedEffect(log) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    // Full-screen layout that handles landscape properly
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Bg)) {
        val isLandscape = maxWidth > maxHeight

        Column(
            modifier = Modifier.fillMaxSize().padding(if (isLandscape) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 10.dp)
        ) {
            if (!isLandscape) {
                ScreenHeader(title = "ADB Console")
            }

            // Quick commands — scrollable row
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf(
                    "getprop ro.build.version.release" to "Android",
                    "df -h" to "Disk",
                    "free -h" to "Memory",
                    "uptime" to "Uptime",
                    "ip addr show wlan0" to "IP",
                    "top -n 1 -b" to "Top",
                    "ps -A" to "Processes",
                    "logcat -d -t 50" to "Logcat",
                    "netstat -an" to "Network",
                    "ls /sdcard/" to "Files",
                ).forEach { (cmd, label) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            command = cmd
                            history.add(0, cmd)
                            historyIndex = -1
                            adbClient.runCommand(cmd)
                            command = ""
                        },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = BgElevated,
                            labelColor = TextSecondary,
                            selectedContainerColor = AccentGlow,
                            selectedLabelColor = Accent
                        ),
                        border = FilterChipDefaults.filterChipBorder(borderColor = Border)
                    )
                }
            }

            // Terminal output — fills all remaining space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF060810))
                    .border(1.dp, Border, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Terminal top bar
                    Row(
                        modifier = Modifier.fillMaxWidth().background(BgCard)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(AccentDanger))
                            Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(AccentWarn))
                            Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(AccentSuccess))
                            Spacer(Modifier.width(4.dp))
                            Text("adb shell", color = TextDim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            // History toggle
                            IconButton(onClick = { showHistory = !showHistory }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.History, "History", tint = if (showHistory) Accent else TextDim, modifier = Modifier.size(16.dp))
                            }
                            // Clear
                            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.DeleteSweep, "Clear", tint = TextDim, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // History panel (overlay inside terminal box)
                    if (showHistory && history.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .background(Color(0xFF0D1020))
                                .border(bottomBorder = 1.dp, color = Border)
                                .verticalScroll(rememberScrollState())
                        ) {
                            history.forEachIndexed { idx, cmd ->
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable {
                                            command = cmd
                                            historyIndex = idx
                                            showHistory = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("${idx + 1}", color = TextDim, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.width(20.dp))
                                        Text(cmd, color = AccentSuccess, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                    IconButton(
                                        onClick = {
                                            command = cmd
                                            history.add(0, cmd)
                                            historyIndex = -1
                                            adbClient.runCommand(cmd)
                                            command = ""
                                            showHistory = false
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, "Run", tint = Accent, modifier = Modifier.size(14.dp))
                                    }
                                }
                                if (idx < history.lastIndex) Divider(color = Border.copy(alpha = 0.5f), thickness = 0.5.dp)
                            }
                        }
                    }

                    // Log output — scrollable
                    Text(
                        text = if (log.isEmpty()) "# Awaiting output...\n" else log,
                        color = if (log.isEmpty()) TextDim else AccentSuccess,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(12.dp)
                    )
                }
            }

            // Command input row
            Box(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgCard)
                    .border(
                        1.dp,
                        if (command.isNotEmpty()) Accent.copy(alpha = 0.5f) else Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("$", color = Accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)

                    BasicTextField(
                        value = command,
                        onValueChange = { command = it; historyIndex = -1 },
                        modifier = Modifier.weight(1f),
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp
                        ),
                        cursorBrush = SolidColor(Accent),
                        singleLine = true,
                        decorationBox = { inner ->
                            if (command.isEmpty()) {
                                Text("Enter shell command...", color = TextDim, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            }
                            inner()
                        }
                    )

                    // Up history
                    if (history.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val newIdx = (historyIndex + 1).coerceAtMost(history.lastIndex)
                                historyIndex = newIdx
                                command = history[newIdx]
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, "Prev", tint = TextDim, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                val newIdx = historyIndex - 1
                                if (newIdx < 0) { historyIndex = -1; command = "" }
                                else { historyIndex = newIdx; command = history[newIdx] }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, "Next", tint = TextDim, modifier = Modifier.size(18.dp))
                        }
                    }

                    // Send
                    IconButton(
                        onClick = {
                            if (command.isNotBlank()) {
                                history.add(0, command)
                                historyIndex = -1
                                adbClient.runCommand(command)
                                command = ""
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Send, "Run", tint = Accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

// Helper extension to add a bottom border only
fun Modifier.border(bottomBorder: Dp, color: Color): Modifier = this.then(
    Modifier.drawWithContent {
        drawContent()
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(0f, size.height),
            end = androidx.compose.ui.geometry.Offset(size.width, size.height),
            strokeWidth = bottomBorder.toPx()
        )
    }
)
