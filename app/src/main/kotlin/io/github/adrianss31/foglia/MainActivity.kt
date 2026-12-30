package io.github.adrianss31.foglia

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.adrianss31.foglia.data.combineSharedSubjectAndBody
import io.github.adrianss31.foglia.ui.FogliaApp
import io.github.adrianss31.foglia.ui.FogliaViewModel
import io.github.adrianss31.foglia.ui.theme.FogliaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: FogliaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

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
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (viewModel.isCookModeActive &&
            !viewModel.isTtsSpeaking &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val delta = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) +1 else -1
                viewModel.emitVolumeStepDelta(delta)
            }
            // Always consume volume key events (including long-press repeats and ACTION_UP) while in Cook Mode
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action ?: return
        var consumed = true
        when (action) {
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    if (!shared.isNullOrBlank()) {
                        viewModel.onSharedTextReceived(combineSharedSubjectAndBody(subject, shared))
                    }
                }
            }
            Intent.ACTION_PROCESS_TEXT -> {
                val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                if (!selected.isNullOrBlank()) {
                    viewModel.onSharedTextReceived(selected)
                }
            }
            ACTION_IMPORT_AI -> viewModel.onShortcutActionReceived("import_ai")
            ACTION_SHOPPING -> viewModel.onShortcutActionReceived("shopping")
            ACTION_TONIGHT -> viewModel.onShortcutActionReceived("tonight")
            ACTION_OPEN_TIMER -> {
                val recipeId = intent.getStringExtra(EXTRA_RECIPE_ID)
                val stepIndex = if (intent.hasExtra(EXTRA_STEP_INDEX)) {
                    intent.getIntExtra(EXTRA_STEP_INDEX, 0)
                } else {
                    null
                }
                viewModel.onTimerDeepLinkReceived(recipeId, stepIndex)
            }
            ACTION_OPEN_COOK_SESSION -> {
                val recipeId = intent.getStringExtra(EXTRA_RECIPE_ID)
                val stepIndex = if (intent.hasExtra(EXTRA_STEP_INDEX)) {
                    intent.getIntExtra(EXTRA_STEP_INDEX, 0)
                } else {
                    null
                }
                viewModel.onCookSessionDeepLinkReceived(recipeId, stepIndex)
            }
            else -> consumed = false
        }
        if (consumed) {
            setIntent(Intent(Intent.ACTION_MAIN))
        }
    }

    companion object {
        const val ACTION_IMPORT_AI = "io.github.adrianss31.foglia.ACTION_IMPORT_AI"
        const val ACTION_SHOPPING = "io.github.adrianss31.foglia.ACTION_SHOPPING"
        const val ACTION_TONIGHT = "io.github.adrianss31.foglia.ACTION_TONIGHT"
        const val ACTION_OPEN_TIMER = "io.github.adrianss31.foglia.ACTION_OPEN_TIMER"
        const val ACTION_OPEN_COOK_SESSION = "io.github.adrianss31.foglia.ACTION_OPEN_COOK_SESSION"
        const val EXTRA_RECIPE_ID = "recipe_id"
        const val EXTRA_STEP_INDEX = "step_index"
    }
}
