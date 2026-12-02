package io.github.adrianss31.foglia

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.adrianss31.foglia.ui.FogliaApp
import io.github.adrianss31.foglia.ui.FogliaViewModel
import io.github.adrianss31.foglia.ui.theme.FogliaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: FogliaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            val systemDark = isSystemInDarkTheme()
            val darkOverride by viewModel.darkThemeOverride.collectAsState()
            val isDark = darkOverride ?: systemDark

            FogliaTheme(darkTheme = isDark) {
                FogliaApp(viewModel = viewModel, isDark = isDark)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                viewModel.onSharedTextReceived(shared)
            }
        }
    }
}
