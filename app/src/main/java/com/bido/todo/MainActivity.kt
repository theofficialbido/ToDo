package com.bido.todo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bido.todo.ui.MainScreen
import com.bido.todo.ui.MainViewModel

private val LightColors = lightColorScheme(
    primary = Color(0xFF4553C4),
    secondary = Color(0xFF00897B),
    background = Color(0xFFF6F7FB),
    surface = Color.White,
    surfaceVariant = Color(0xFFE8EAF6),
    onSurfaceVariant = Color(0xFF5F6477),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9FA8F0),
    onPrimary = Color(0xFF10131A),
    secondary = Color(0xFF4DB6AC),
    background = Color(0xFF10131A),
    surface = Color(0xFF1B1F2A),
    surfaceVariant = Color(0xFF2A2F3E),
    onSurfaceVariant = Color(0xFFA6ABBD),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The banner under the status bar is always dark, so keep the status bar icons light.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
                val vm: MainViewModel = viewModel()
                LifecycleStartEffect(vm) {
                    vm.syncOnOpen()
                    onStopOrDispose { }
                }
                MainScreen(vm)
            }
        }
    }
}
