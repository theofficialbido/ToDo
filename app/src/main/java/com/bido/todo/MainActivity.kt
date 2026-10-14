package com.bido.todo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bido.todo.ui.MainScreen
import com.bido.todo.ui.MainViewModel
import com.bido.todo.ui.ToDoTheme

class MainActivity : ComponentActivity() {
    /** Set by the widget and the launcher shortcut: "task" opens the New task sheet straight away. */
    private var openRequest by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The banner under the status bar is always dark, so keep the status bar icons light.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        takeOpenRequest(intent)
        setContent {
            ToDoTheme {
                val vm: MainViewModel = viewModel()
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
    }
}
