package com.arcflow.archiver

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arcflow.archiver.ui.ArcFlowRoot
import com.arcflow.archiver.ui.MainViewModel
import com.arcflow.archiver.ui.theme.ArcFlowTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            ArcFlowTheme(
                themeMode = state.displaySettings.themeMode,
                dynamicColor = state.displaySettings.dynamicColor,
                pureBlackDark = state.displaySettings.pureBlackDark
            ) {
                ArcFlowRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionState()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            viewModel.importAndOpenExternalUri(this, uri)
        }
    }
}
