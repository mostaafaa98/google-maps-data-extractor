package com.bright.maps.extractor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bright.maps.extractor.ui.ExtractorScreen
import com.bright.maps.extractor.ui.theme.MapsExtractorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MapsExtractorTheme {
                ExtractorScreen()
            }
        }
    }
}
