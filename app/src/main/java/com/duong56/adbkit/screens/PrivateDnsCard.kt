package com.duong56.adbkit.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import com.duong56.adbkit.AdbClient
import com.duong56.adbkit.components.AdbCard
import com.duong56.adbkit.components.InputTextStyle
import com.duong56.adbkit.components.adbTextFieldColors
import com.duong56.adbkit.ui.theme.*

private val hostnamePattern = Regex("""^([A-Za-z0-9-]{1,63}\.)+[A-Za-z]{2,63}$""")
private const val READ_DNS = "getprop ro.build.version.sdk; " +
        "settings get global private_dns_mode; settings get global private_dns_specifier"

@Composable
fun PrivateDnsCard(adbClient: AdbClient) {
    var sdk by remember { mutableStateOf<Int?>(null) }
    var mode by remember { mutableStateOf("") }
    var hostname by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Reading current setting...") }

    fun read(output: String, expected: String?) {
        val rows = output.trim().lines().map { it.trim() }
        sdk = rows.getOrNull(0)?.toIntOrNull()
        mode = rows.getOrNull(1)?.takeIf { it != "null" } ?: "opportunistic"
        rows.getOrNull(2)?.takeIf { it != "null" && it.isNotEmpty() }?.let { hostname = it }
        val name = when (mode) {
            "off" -> "Off"
            "hostname" -> "Custom ($hostname)"
            else -> "Automatic"
        }
        message = when {
            sdk == null -> "Could not read the setting"
            expected != null && expected != mode -> "Change failed:\n$output"
            else -> "Current: $name"
        }
    }

    fun apply(newMode: String) {
        val host = hostname.trim()
        if (newMode == "hostname" && !hostnamePattern.matches(host)) {
            message = "Enter a valid hostname, e.g. dns.google"
            return
        }
        val setHost = if (newMode == "hostname") "settings put global private_dns_specifier $host 2>&1; " else ""
        message = "Applying..."
        adbClient.runCommandWithOutput("$setHost settings put global private_dns_mode $newMode 2>&1") { result ->
            adbClient.runCommandWithOutput(READ_DNS) {
                read(it, newMode)
                // Show the device's own error, such as a permission denial
                if (result.isNotBlank()) message = result.trim()
            }
        }
    }

    LaunchedEffect(Unit) { adbClient.runCommandWithOutput(READ_DNS) { read(it, null) } }

    AdbCard(label = "PRIVATE DNS") {
        if ((sdk ?: 28) < 28) {
            Text("Requires Android 9 or newer on the connected device.", color = TextDim, fontSize = 12.sp)
            return@AdbCard
        }
        Text(message, color = TextSecondary, fontSize = 12.sp)
        OutlinedTextField(
            value = hostname,
            onValueChange = { hostname = it },
            textStyle = InputTextStyle,
            label = { Text("Hostname", fontSize = InputTextStyle.fontSize) },
            placeholder = { Text("dns.google", color = TextDim, fontSize = InputTextStyle.fontSize) },
            singleLine = true,
            colors = adbTextFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionChip("Off", Icons.Default.Block, TextSecondary, Modifier.weight(1f)) { apply("off") }
            ActionChip("Auto", Icons.Default.Autorenew, AccentSuccess, Modifier.weight(1f)) { apply("opportunistic") }
            ActionChip("Custom", Icons.Default.Dns, Accent, Modifier.weight(1f)) { apply("hostname") }
        }
    }
}