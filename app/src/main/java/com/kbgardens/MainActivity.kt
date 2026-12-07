package com.kbgardens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kbgardens.ui.navigation.KbNavGraph
import com.kbgardens.ui.theme.KbGardensTheme

/**
 * Single Activity hosting the Jetpack Compose UI and Navigation graph.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            KbGardensTheme {
                KbNavGraph()
            }
        }
    }
}
