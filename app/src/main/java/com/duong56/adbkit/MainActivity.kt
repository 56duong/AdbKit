package com.duong56.adbkit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.duong56.adbkit.screens.MainScreen
import com.duong56.adbkit.ui.theme.AppTheme

class MainActivity : ComponentActivity() {

    private val adbClient = AdbClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        setContent {
            AppTheme {
                MainScreen(adbClient, this@MainActivity)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        adbClient.disconnect()
    }
}
