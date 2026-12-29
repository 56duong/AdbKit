package com.duong56.adbkit.screens

import android.content.Context
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.duong56.adbkit.AdbClient
import com.duong56.adbkit.components.clearFocusOnTap
import com.duong56.adbkit.ui.theme.*

sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    object Remote : Screen("remote", "Remote", Icons.Default.Gamepad)
    object System : Screen("system", "System", Icons.Default.Settings)
    object Console : Screen("console", "Console", Icons.Default.Terminal)
    object Apps : Screen("apps", "Apps", Icons.Default.Apps)
    object About : Screen("about", "About", Icons.Default.Info)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(adbClient: AdbClient, context: Context) {
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Remote) }
    var isConnected by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("Not connected") }
    var consoleLog by remember { mutableStateOf("") }
    val console = remember { ConsoleState() }
    LaunchedEffect(console) {
        while (true) { console.flush(); delay(200) }
    }
    var isConnecting by remember { mutableStateOf(false) }
    // True after the user taps Disconnect, until they connect again or open the app afresh
    var userDisconnected by rememberSaveable { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("adb_prefs", Context.MODE_PRIVATE) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Connect when the app opens or returns to the foreground, if enabled by the checkbox
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val ip = prefs.getString("last_ip", null)
            if (event == Lifecycle.Event.ON_START && !isConnecting && ip != null &&
                prefs.getBoolean("auto_connect", false) && !userDisconnected
            ) {
                isConnecting = true
                isConnected = false
                statusMessage = "Reconnecting..."
                adbClient.disconnect() // drop the old, possibly dead, connection
                adbClient.connect(context, ip) { success, msg ->
                    isConnecting = false
                    isConnected = success
                    statusMessage = msg
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val screens = listOf(Screen.Remote, Screen.System, Screen.Console, Screen.Apps, Screen.About)

    // Collect ADB output
    LaunchedEffect(Unit) {
        adbClient.setOutputListener { output ->
            consoleLog = (consoleLog + output).takeLast(20000)
        }
    }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            // Hidden while typing, to leave room for output
            NavigationBar(
                containerColor = BgCard,
                tonalElevation = 0.dp,
                modifier = Modifier
            ) {
                screens.forEach { screen ->
                    NavigationBarItem(
                        icon = {
                            Icon(
                                screen.icon,
                                contentDescription = screen.label,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = { Text(screen.label) },
                        selected = currentScreen == screen,
                        onClick = { currentScreen = screen },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = Accent,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary,
                            indicatorColor = AccentGlow
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Bg)
                .clearFocusOnTap()
        ) {
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    fadeIn() togetherWith fadeOut()
                }
            ) { screen ->
                when (screen) {
                    Screen.Remote -> RemoteScreen(
                        adbClient = adbClient,
                        context = context,
                        isConnected = isConnected,
                        statusMessage = statusMessage,
                        isConnecting = isConnecting,
                        onConnectingChange = { isConnecting = it },
                        onUserDisconnectedChange = { userDisconnected = it },
                        onConnectionChange = { connected, msg ->
                            isConnected = connected
                            statusMessage = msg
                        }
                    )
                    Screen.System -> SystemScreen(
                        adbClient = adbClient,
                        isConnected = isConnected
                    )
                    Screen.Console -> ConsoleScreen(
                        adbClient = adbClient,
                        isConnected = isConnected,
                        log = consoleLog,
                        state = console,
                        onClear = { consoleLog = "" }
                    )
                    Screen.Apps -> AppsScreen(
                        adbClient = adbClient,
                        isConnected = isConnected
                    )
                    Screen.About -> AboutScreen()
                }
            }
        }
    }
}