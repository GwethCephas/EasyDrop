package com.cephcoding.easydrop

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropTheme
import com.cephcoding.easydrop.navigation.EasyDropNavHost

private const val READY_GATE_CAP_MILLIS = 600L

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        val startUptime = SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)

        val app = application as EasyDropApplication
        splashScreen.setKeepOnScreenCondition {
            !app.isReady.value && SystemClock.uptimeMillis() - startUptime < READY_GATE_CAP_MILLIS
        }

        enableEdgeToEdge()
        setContent {
            EasyDropTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    EasyDropNavHost()
                }
            }
        }
    }
}
