package com.example.apiarymanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.apiarymanager.ui.ApiaryApp
import com.example.apiarymanager.ui.theme.ApiaryManagerTheme

/** Единственная Activity приложения. Экраны и переходы между ними задаёт [ApiaryApp]. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ApiaryManagerTheme {
                ApiaryApp()
            }
        }
    }
}
