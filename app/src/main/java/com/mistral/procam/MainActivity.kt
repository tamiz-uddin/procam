package com.mistral.procam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.mistral.procam.ui.CameraScreen
import com.mistral.procam.ui.theme.ProCamTheme

class MainActivity : ComponentActivity() {

    /**
     * Orientation is intentionally left unlocked. Locking it breaks the preview rotation on
     * foldables, tablets and Chromebooks, where the camera is expected to follow the window.
     * CameraX's `targetRotation` handles EXIF orientation for the still and video outputs instead.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProCamTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black,
                ) {
                    CameraScreen()
                }
            }
        }
    }
}
