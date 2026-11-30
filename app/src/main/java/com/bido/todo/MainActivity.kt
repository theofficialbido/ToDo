package com.bido.todo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bido.todo.ui.MainScreen
import com.bido.todo.ui.MainViewModel
import com.bido.todo.ui.ToDoTheme
import com.bido.todo.ui.isDarkFor

class MainActivity : ComponentActivity() {
    /** Set by the widget and the launcher shortcut: "task" opens the New task sheet straight away. */
    private var openRequest by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The banner under the status bar is always dark, so keep the status bar icons light.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        takeOpenRequest(intent)
        setContent {
            val vm: MainViewModel = viewModel()
            val theme by vm.theme.collectAsState()
            val dark = isDarkFor(theme)
            // The navigation bar sits on the screen's background, so its icons follow the mode the app draws in (which
            // may be forced Light or Dark in Settings), and so does the window behind everything.
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(NAV_SCRIM_DARK)
                    else SystemBarStyle.light(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK),
                )
            }
            ToDoTheme(theme) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                SideEffect { window.decorView.setBackgroundColor(background) }
                LifecycleStartEffect(vm) {
                    vm.onOpen()
                    onStopOrDispose { }
                }
                MainScreen(vm, openRequest, onHandled = { openRequest = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeOpenRequest(intent)
    }

    private fun takeOpenRequest(intent: Intent?) {
        val what = intent?.getStringExtra(EXTRA_OPEN) ?: return
        intent.removeExtra(EXTRA_OPEN)   // so rotating the screen does not open it again
        openRequest = what
    }

    companion object {
        const val EXTRA_OPEN = "open"
        // the scrims androidx.activity uses by default behind 3-button navigation
        private const val NAV_SCRIM_LIGHT = 0xE6FFFFFF.toInt()
        private const val NAV_SCRIM_DARK = 0x801B1B1B.toInt()
    }
}
