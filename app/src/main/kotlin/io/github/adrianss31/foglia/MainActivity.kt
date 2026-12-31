package io.github.adrianss31.foglia

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import io.github.adrianss31.foglia.data.combineSharedSubjectAndBody
import io.github.adrianss31.foglia.ui.FogliaApp
import io.github.adrianss31.foglia.ui.FogliaViewModel
import io.github.adrianss31.foglia.ui.theme.FogliaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: FogliaViewModel by viewModels()

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_PREV_STEP -> viewModel.emitVolumeStepDelta(-1)
                ACTION_PIP_NEXT_STEP -> viewModel.emitVolumeStepDelta(+1)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val pipFilter = IntentFilter().apply {
            addAction(ACTION_PIP_PREV_STEP)
            addAction(ACTION_PIP_NEXT_STEP)
        }
        ContextCompat.registerReceiver(this, pipActionReceiver, pipFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        val supportsPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

        setContent {
            val systemDark = isSystemInDarkTheme()
            val darkOverride by viewModel.darkThemeOverride.collectAsState()
            val isDark = darkOverride ?: systemDark

            FogliaTheme(darkTheme = isDark) {
                FogliaApp(
                    viewModel = viewModel,
                    isDark = isDark,
                    onEnterCookPictureInPicture = if (supportsPip) ({ enterCookPictureInPicture() }) else null
                )
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (viewModel.isCookModeActive) {
            enterCookPictureInPicture()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.setInPictureInPicture(isInPictureInPictureMode)
    }

    fun enterCookPictureInPicture(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        val prevIntent = PendingIntent.getBroadcast(
            this,
            REQ_PIP_PREV,
            Intent(ACTION_PIP_PREV_STEP).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextIntent = PendingIntent.getBroadcast(
            this,
            REQ_PIP_NEXT,
            Intent(ACTION_PIP_NEXT_STEP).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val prevAction = RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Precedente",
            "Passo precedente",
            prevIntent
        )
        val nextAction = RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Successivo",
            "Passo successivo",
            nextIntent
        )
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 10))
            .setActions(listOf(prevAction, nextAction))
            .build()
        return runCatching { enterPictureInPictureMode(params) }.getOrDefault(false)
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
        const val ACTION_PIP_PREV_STEP = "io.github.adrianss31.foglia.ACTION_PIP_PREV_STEP"
        const val ACTION_PIP_NEXT_STEP = "io.github.adrianss31.foglia.ACTION_PIP_NEXT_STEP"
        const val EXTRA_RECIPE_ID = "recipe_id"
        const val EXTRA_STEP_INDEX = "step_index"
        private const val REQ_PIP_PREV = 4101
        private const val REQ_PIP_NEXT = 4102
    }
}
