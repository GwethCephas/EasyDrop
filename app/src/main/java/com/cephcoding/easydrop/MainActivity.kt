package com.cephcoding.easydrop

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropTheme
import com.cephcoding.easydrop.navigation.EasyDropNavHost

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
