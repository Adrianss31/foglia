package io.github.adrianss31.foglia.ui

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.RecipeStep
import io.github.adrianss31.foglia.data.detectStepIngredientFraction
import io.github.adrianss31.foglia.data.isStepIngredientChecked
import io.github.adrianss31.foglia.data.sortTimersByUrgency
import io.github.adrianss31.foglia.timer.TimerManager
import io.github.adrianss31.foglia.data.formatClock
import io.github.adrianss31.foglia.data.formatDurationShort
import io.github.adrianss31.foglia.data.formatStepIngredientQuantity
import io.github.adrianss31.foglia.data.formatStepTimerLabel
import io.github.adrianss31.foglia.data.scaleStepText
import io.github.adrianss31.foglia.timer.CookSessionNotification
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

private enum class TtsAvailability {
    INITIALIZING,
    READY,
    MISSING_ITALIAN_DATA,
    UNAVAILABLE
}

private val TTS_SPEECH_RATES = listOf(0.75f, 1.0f, 1.25f, 1.5f)

private fun formatTtsRateLabel(rate: Float): String = when {
    kotlin.math.abs(rate - 0.75f) < 0.05f -> "0,75×"
    kotlin.math.abs(rate - 1.0f) < 0.05f -> "1×"
    kotlin.math.abs(rate - 1.25f) < 0.05f -> "1,25×"
    kotlin.math.abs(rate - 1.5f) < 0.05f -> "1,5×"
    else -> String.format(Locale.ITALIAN, "%.2g×", rate)
}

private fun nextTtsSpeechRate(current: Float): Float {
    val idx = TTS_SPEECH_RATES.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
    return TTS_SPEECH_RATES[(idx + 1) % TTS_SPEECH_RATES.size]
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CookModeScreen(
    recipe: Recipe,
    isDark: Boolean,
    initialStep: Int,
    stepJumpNonce: Int = 0,
    currentServings: Int,
    checkedIndices: Set<Int>,
    checkedStepKeys: Set<String> = emptySet(),
    ttsSpeechRate: Float = 1.0f,
    onChangeTtsSpeechRate: (Float) -> Unit = {},
    isInPictureInPicture: Boolean = false,
    onEnterPictureInPicture: (() -> Unit)? = null,
    timersFlow: StateFlow<List<ActiveTimer>>,
    volumeStepEvents: SharedFlow<Int>,
    onStepChanged: (Int) -> Unit = {},
    onSpeakingChanged: (Boolean) -> Unit = {},
    onClose: () -> Unit,
    onToggleIngredient: (Int) -> Unit,
    onToggleStepIngredient: (Int, Int) -> Unit = { _, ingIdx -> onToggleIngredient(ingIdx) },
    onStartTimer: (Int, String, Int, Int) -> Unit,
    onToggleTimer: (String) -> Unit,
    onAddMinuteTimer: (String) -> Unit,
    onRemoveTimer: (String) -> Unit,
    onDismissTimerPrompt: (String) -> Unit,
    onOpenIngredientsSheet: () -> Unit,
    onEditStepNote: (Int) -> Unit,
    onEditRecipeNote: () -> Unit,
    onFinishRecipe: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val isWideStage = config.screenWidthDp >= 600
    val isCompactHeight = config.screenHeightDp < 480 || config.fontScale >= 1.3f

    var wakelockOn by rememberSaveable(recipe.id) { mutableStateOf(true) }
    var showRecipeNote by rememberSaveable(recipe.id) { mutableStateOf(false) }
    var ttsStatus by remember { mutableStateOf(TtsAvailability.INITIALIZING) }
    var showTtsInfoDialog by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(isSpeaking) {
        onSpeakingChanged(isSpeaking)
        onDispose { onSpeakingChanged(false) }
    }

    val pagerState = rememberPagerState(initialPage = initialStep.coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))) {
        recipe.steps.size.coerceAtLeast(1)
    }

    // Jump to requested step when switching to a different recipe or deep-linking while already in Cook Mode
    var lastCookedRecipeId by remember { mutableStateOf(recipe.id) }
    LaunchedEffect(recipe.id, initialStep, stepJumpNonce) {
        val target = initialStep.coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))
        if (recipe.id != lastCookedRecipeId) {
            lastCookedRecipeId = recipe.id
            if (pagerState.currentPage != target) {
                pagerState.scrollToPage(target)
            }
        } else if (stepJumpNonce > 0 && pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    // Real Android Hardware Wakelock (FLAG_KEEP_SCREEN_ON)
    DisposableEffect(wakelockOn) {
        val window = (context as? Activity)?.window
        if (wakelockOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Offline Android TextToSpeech (Italian) with UtteranceProgressListener
    DisposableEffect(context) {
        val mainHandler = Handler(Looper.getMainLooper())
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = engine?.setLanguage(Locale.ITALIAN)
                val nextStatus = when (res) {
                    TextToSpeech.LANG_MISSING_DATA, TextToSpeech.LANG_NOT_SUPPORTED -> TtsAvailability.MISSING_ITALIAN_DATA
                    else -> TtsAvailability.READY
                }
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { isSpeaking = true }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { isSpeaking = false }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { isSpeaking = false }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { isSpeaking = false }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        mainHandler.post { isSpeaking = false }
                    }
                })
                mainHandler.post { ttsStatus = nextStatus }
            } else {
                mainHandler.post { ttsStatus = TtsAvailability.UNAVAILABLE }
            }
        }
        ttsEngine = engine
        onDispose {
            runCatching {
                engine.stop()
                engine.shutdown()
            }
            ttsEngine = null
            isSpeaking = false
        }
    }

    // Stop speech when user swipes to another step & report current step for rotation/notification
    LaunchedEffect(pagerState.currentPage) {
        onStepChanged(pagerState.currentPage)
        if (isSpeaking) {
            ttsEngine?.stop()
            isSpeaking = false
        }
    }

    // Ongoing Cook Mode notification when app is backgrounded while cooking
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, recipe, currentServings) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val activity = context as? Activity
                    val isRotating = activity?.isChangingConfigurations == true
                    val inPip = isInPictureInPicture ||
                        (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N && activity?.isInPictureInPictureMode == true)
                    if (!isRotating && !inPip) {
                        val idx = pagerState.currentPage.coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))
                        val st = recipe.steps.getOrNull(idx)
                        if (st != null) {
                            val factorNow = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
                            CookSessionNotification.showOrUpdate(
                                context = context,
                                recipeId = recipe.id,
                                recipeTitle = recipe.title,
                                stepIndex = idx,
                                totalSteps = recipe.steps.size,
                                stepText = scaleStepText(st.text, factorNow, recipe.ingredients)
                            )
                        }
                    }
                }
                Lifecycle.Event.ON_START -> {
                    CookSessionNotification.cancel(context)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Hands-free Volume Keys -> Next/Prev step
    LaunchedEffect(volumeStepEvents, recipe.steps.size) {
        volumeStepEvents.collect { delta ->
            val target = (pagerState.currentPage + delta).coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))
            if (target != pagerState.currentPage) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                pagerState.animateScrollToPage(target)
            }
        }
    }

    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    val timers by timersFlow.collectAsState()

    // Dedicated minimal Picture-in-Picture layout (current step + most urgent timer)
    if (isInPictureInPicture) {
        val currentIdx = pagerState.currentPage.coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))
        val currentStep = recipe.steps.getOrNull(currentIdx)
        val urgentTimer = remember(timers) { sortTimersByUrgency(timers).firstOrNull() }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Passo ${currentIdx + 1}/${recipe.steps.size}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1
                )
                if (urgentTimer != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (urgentTimer.finished) "Scaduto!" else formatClock(urgentTimer.remainingSec),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (currentStep != null) {
                Text(
                    text = scaleStepText(currentStep.text, factor, recipe.ingredients),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    fun speakCurrentStep(rate: Float) {
        val engine = ttsEngine ?: return
        val page = pagerState.currentPage
        val step = recipe.steps.getOrNull(page) ?: return
        val ingSpeech = step.ingIndices.mapNotNull { idx ->
            val ing = recipe.ingredients.getOrNull(idx) ?: return@mapNotNull null
            val frac = step.ingFractions[idx] ?: detectStepIngredientFraction(step.text, ing)
            val qty = formatStepIngredientQuantity(ing, factor, frac)
            if (qty.isNotBlank()) "$qty di ${ing.name}" else ing.name
        }.joinToString(", ")

        val scaledText = scaleStepText(step.text, factor, recipe.ingredients)
        val speech = buildString {
            append("Passo ${page + 1}. ")
            append(scaledText)
            if (ingSpeech.isNotBlank()) {
                append(". Ingredienti per questo passo: ")
                append(ingSpeech)
            }
            if (step.note.isNotBlank()) {
                append(". Appunto personale: ")
                append(step.note)
            }
        }
        engine.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
        engine.speak(speech, TextToSpeech.QUEUE_FLUSH, null, "cook_step_$page")
        isSpeaking = true
    }

    fun toggleSpeakCurrentStep() {
        val engine = ttsEngine ?: return
        if (isSpeaking) {
            engine.stop()
            isSpeaking = false
            return
        }
        speakCurrentStep(ttsSpeechRate)
    }

    // Find most recent finished timer linked to this recipe whose prompt hasn't been dismissed
    val expiredStepTimer = remember(timers, recipe.id) {
        timers.firstOrNull { t ->
            t.finished && !t.promptDismissed && t.recipeId == recipe.id && t.stepIndex != null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Cook Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (isCompactHeight) 2.dp else 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Chiudi modalità cucina")
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onEnterPictureInPicture != null) {
                    IconButton(
                        onClick = onEnterPictureInPicture,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Finestra Picture-in-Picture",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (recipe.note.isNotBlank()) {
                    Surface(
                        onClick = { showRecipeNote = !showRecipeNote },
                        color = if (showRecipeNote) {
                            if (isDark) Color(0xFF3A301E) else Color(0xFFF6E6C2)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Lightbulb,
                                contentDescription = "Nota ricetta",
                                tint = if (isDark) Color(0xFFE9B95E) else Color(0xFF9C6B14),
                                modifier = Modifier.size(15.dp)
                            )
                            Text("Nota", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (ttsStatus != TtsAvailability.INITIALIZING) {
                    val ttsReady = ttsStatus == TtsAvailability.READY
                    Surface(
                        onClick = {
                            if (ttsReady) {
                                toggleSpeakCurrentStep()
                            } else {
                                showTtsInfoDialog = true
                            }
                        },
                        color = if (isSpeaking) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
                        contentColor = if (isSpeaking) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        border = if (isSpeaking) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = CircleShape,
                        modifier = Modifier.alpha(if (ttsReady) 1f else 0.55f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isSpeaking) "Ferma lettura" else "Leggi passo",
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                if (isSpeaking) "Stop" else "Ascolta",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (ttsReady) {
                        val rateLabel = formatTtsRateLabel(ttsSpeechRate)
                        Surface(
                            onClick = {
                                val nextRate = nextTtsSpeechRate(ttsSpeechRate)
                                onChangeTtsSpeechRate(nextRate)
                                // Apply for subsequent utterances without interrupting/restarting current speech (#167)
                                ttsEngine?.setSpeechRate(nextRate.coerceIn(0.5f, 2.0f))
                            },
                            color = if (kotlin.math.abs(ttsSpeechRate - 1.0f) > 0.05f) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            contentColor = if (kotlin.math.abs(ttsSpeechRate - 1.0f) > 0.05f) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = CircleShape,
                            modifier = Modifier.semantics {
                                contentDescription = "Velocità lettura $rateLabel, tocca per cambiare"
                            }
                        ) {
                            Text(
                                text = rateLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Surface(
                    onClick = { wakelockOn = !wakelockOn },
                    color = if (wakelockOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    contentColor = if (wakelockOn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    border = if (wakelockOn) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = CircleShape
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.WbSunny, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(
                            if (wakelockOn) "Acceso" else "Standby",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Step Tick Rail
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (isCompactHeight) 2.dp else 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            recipe.steps.indices.forEach { idx ->
                val isCurrent = idx == pagerState.currentPage
                val isDone = idx < pagerState.currentPage
                val tickHeight by animateDpAsState(
                    targetValue = if (isCurrent) (if (isCompactHeight) 8.dp else 10.dp) else 5.dp,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "tickHeight"
                )
                val tickColor by animateColorAsState(
                    targetValue = when {
                        isCurrent -> MaterialTheme.colorScheme.tertiary
                        isDone -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    animationSpec = tween(220),
                    label = "tickColor"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (isCompactHeight) 28.dp else 48.dp)
                        .semantics {
                            contentDescription = "Passo ${idx + 1} di ${recipe.steps.size}"
                            selected = isCurrent
                            role = Role.Tab
                        }
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tickHeight)
                            .clip(CircleShape)
                            .background(tickColor)
                    )
                }
            }
        }

        // Expandable Recipe-Level Note
        AnimatedVisibility(visible = showRecipeNote && recipe.note.isNotBlank()) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                PersonalNoteSurface(
                    text = recipe.note,
                    isDark = isDark,
                    compact = true,
                    onClick = onEditRecipeNote
                )
            }
        }

        // Floating Active Timers Dock (48dp messy-hand buttons + progress bar + overflow expand)
        CookTimersDock(
            timersFlow = timersFlow,
            currentRecipeId = recipe.id,
            totalSteps = recipe.steps.size,
            onJumpToStep = { stepIdx ->
                scope.launch { pagerState.animateScrollToPage(stepIdx) }
            },
            onToggleTimer = onToggleTimer,
            onAddMinuteTimer = onAddMinuteTimer,
            onRemoveTimer = onRemoveTimer
        )

        // Messy-hand-friendly expired timer next-step prompt (>= 64 dp touch targets)
        AnimatedVisibility(
            visible = expiredStepTimer != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(160))
        ) {
            val timer = expiredStepTimer ?: return@AnimatedVisibility
            val originStep = timer.stepIndex ?: 0
            val isOnOriginStep = pagerState.currentPage == originStep
            val targetStep = if (isOnOriginStep) {
                (originStep + 1).coerceAtMost((recipe.steps.size - 1).coerceAtLeast(0))
            } else {
                originStep.coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))
            }
            val isOriginLast = isOnOriginStep && originStep >= recipe.steps.size - 1
            val actionLabel = when {
                isOriginLast -> "Completa ricetta"
                isOnOriginStep -> "Prossimo passo"
                else -> "Vai al passo ${targetStep + 1}"
            }

            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Timer scaduto: ${timer.label}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismissTimerPrompt(timer.id)
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).height(64.dp)
                        ) {
                            Text("Resta qui", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDismissTimerPrompt(timer.id)
                                onRemoveTimer(timer.id)
                                if (isOriginLast) {
                                    onFinishRecipe()
                                } else {
                                    scope.launch { pagerState.animateScrollToPage(targetStep) }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1.35f).height(64.dp)
                        ) {
                            Text(actionLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
        }

        // Swipeable Step Stage (adaptive 2-pane in landscape/tablet + compact vertical padding on short screens)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { pageIdx ->
            val step = recipe.steps.getOrNull(pageIdx) ?: return@HorizontalPager
            if (isWideStage) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = if (isCompactHeight) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = if (isCompactHeight) Arrangement.Top else Arrangement.Center
                    ) {
                        CookStepHeaderAndText(
                            recipe = recipe,
                            step = step,
                            pageIdx = pageIdx,
                            factor = factor,
                            isDark = isDark,
                            compact = isCompactHeight,
                            onEditStepNote = { onEditStepNote(pageIdx) }
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = if (isCompactHeight) Arrangement.Top else Arrangement.Center
                    ) {
                        CookStepIngredientsAndTimers(
                            recipe = recipe,
                            step = step,
                            pageIdx = pageIdx,
                            factor = factor,
                            checkedIndices = checkedIndices,
                            checkedStepKeys = checkedStepKeys,
                            timers = timers,
                            onToggleStepIngredient = onToggleStepIngredient,
                            onStartTimer = onStartTimer,
                            onToggleTimer = onToggleTimer
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = if (isCompactHeight) 6.dp else 16.dp),
                    verticalArrangement = if (isCompactHeight) Arrangement.Top else Arrangement.Center
                ) {
                    CookStepHeaderAndText(
                        recipe = recipe,
                        step = step,
                        pageIdx = pageIdx,
                        factor = factor,
                        isDark = isDark,
                        compact = isCompactHeight,
                        onEditStepNote = { onEditStepNote(pageIdx) }
                    )
                    if (step.ingIndices.isNotEmpty() || step.allDurationsSec.isNotEmpty()) {
                        Spacer(Modifier.height(if (isCompactHeight) 10.dp else 18.dp))
                        CookStepIngredientsAndTimers(
                            recipe = recipe,
                            step = step,
                            pageIdx = pageIdx,
                            factor = factor,
                            checkedIndices = checkedIndices,
                            checkedStepKeys = checkedStepKeys,
                            timers = timers,
                            onToggleStepIngredient = onToggleStepIngredient,
                            onStartTimer = onStartTimer,
                            onToggleTimer = onToggleTimer
                        )
                    }
                }
            }
        }

        // Messy-Hand Bottom Controls (single-row compact bar on landscape/split-screen/large-font)
        val currentStepObj = recipe.steps.getOrNull(pagerState.currentPage)
        val isLast = pagerState.currentPage >= recipe.steps.size - 1
        if (isCompactHeight) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onOpenIngredientsSheet,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Ingredienti ${checkedIndices.size} su ${recipe.ingredients.size}" }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${checkedIndices.size}/${recipe.ingredients.size}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }
                Surface(
                    onClick = { onEditStepNote(pagerState.currentPage) },
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = if (!currentStepObj?.note.isNullOrBlank()) "Modifica appunto passo" else "Aggiungi appunto passo" }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = if (!currentStepObj?.note.isNullOrBlank()) {
                                if (isDark) Color(0xFFE9B95E) else Color(0xFF9C6B14)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) }
                    },
                    enabled = pagerState.currentPage > 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Passo precedente")
                }
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isLast) {
                            onFinishRecipe()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(
                        if (isLast) "Finito" else "Prossimo",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = onOpenIngredientsSheet,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Ingredienti", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${checkedIndices.size}/${recipe.ingredients.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Surface(
                        onClick = { onEditStepNote(pagerState.currentPage) },
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Lightbulb,
                                contentDescription = null,
                                tint = if (!currentStepObj?.note.isNullOrBlank()) {
                                    if (isDark) Color(0xFFE9B95E) else Color(0xFF9C6B14)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                if (!currentStepObj?.note.isNullOrBlank()) "Appunto" else "+ Appunto",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) }
                        },
                        enabled = pagerState.currentPage > 0,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
                        Text("Indietro", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isLast) {
                                onFinishRecipe()
                            } else {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1.55f).heightIn(min = 64.dp)
                    ) {
                        Text(
                            if (isLast) "Finito" else "Prossimo",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }

    if (showTtsInfoDialog) {
        val isMissingItalian = ttsStatus == TtsAvailability.MISSING_ITALIAN_DATA
        AlertDialog(
            onDismissRequest = { showTtsInfoDialog = false },
            title = {
                Text(if (isMissingItalian) "Voce italiana non installata" else "Lettura vocale non disponibile")
            },
            text = {
                Text(
                    if (isMissingItalian) {
                        "I dati vocali italiani per la sintesi vocale (TTS) non sono presenti su questo dispositivo. Puoi installarli dalle impostazioni di sistema."
                    } else {
                        "Il motore di sintesi vocale (TTS) non è disponibile o non è configurato su questo dispositivo."
                    }
                )
            },
            confirmButton = {
                if (isMissingItalian) {
                    Button(
                        onClick = {
                            showTtsInfoDialog = false
                            val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                            runCatching { context.startActivity(installIntent) }.onFailure {
                                runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            }
                        }
                    ) {
                        Text("Installa voce")
                    }
                } else {
                    TextButton(onClick = { showTtsInfoDialog = false }) {
                        Text("OK")
                    }
                }
            },
            dismissButton = {
                if (isMissingItalian) {
                    TextButton(onClick = { showTtsInfoDialog = false }) {
                        Text("Chiudi")
                    }
                }
            }
        )
    }
}

@Composable
private fun CookStepHeaderAndText(
    recipe: Recipe,
    step: RecipeStep,
    pageIdx: Int,
    factor: Double,
    isDark: Boolean,
    compact: Boolean = false,
    onEditStepNote: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Passo ${pageIdx + 1} di ${recipe.steps.size}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.tertiary
        )
        Text(
            recipe.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }

    Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

    Text(
        scaleStepText(step.text, factor, recipe.ingredients),
        style = MaterialTheme.typography.headlineSmall
    )

    if (step.note.isNotBlank()) {
        Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
        PersonalNoteSurface(
            text = step.note,
            isDark = isDark,
            compact = compact,
            onClick = onEditStepNote
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookStepIngredientsAndTimers(
    recipe: Recipe,
    step: RecipeStep,
    pageIdx: Int,
    factor: Double,
    checkedIndices: Set<Int>,
    checkedStepKeys: Set<String>,
    timers: List<ActiveTimer>,
    onToggleStepIngredient: (Int, Int) -> Unit,
    onStartTimer: (Int, String, Int, Int) -> Unit,
    onToggleTimer: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    if (step.ingIndices.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            step.ingIndices.forEach { ingIdx ->
                val ing = recipe.ingredients.getOrNull(ingIdx) ?: return@forEach
                val isChecked = isStepIngredientChecked(
                    recipe = recipe,
                    stepIndex = pageIdx,
                    ingIndex = ingIdx,
                    globalChecked = checkedIndices,
                    stepChecked = checkedStepKeys
                )
                val stepFraction = step.ingFractions[ingIdx] ?: detectStepIngredientFraction(step.text, ing)
                val qty = formatStepIngredientQuantity(ing, factor, stepFraction)
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleStepIngredient(pageIdx, ingIdx)
                    },
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.alpha(if (isChecked) 0.45f else 1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (qty.isNotBlank()) {
                            Text(qty, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            ing.name,
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None
                        )
                    }
                }
            }
        }
    }

    val stepTimers = step.allDurationsSec
    if (stepTimers.isNotEmpty()) {
        if (step.ingIndices.isNotEmpty()) Spacer(Modifier.height(20.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            stepTimers.forEachIndexed { tIdx, sec ->
                val timerLabel = formatStepTimerLabel(
                    recipeTitle = recipe.title,
                    stepIndex = pageIdx,
                    timerSubIndex = tIdx,
                    totalStepTimers = stepTimers.size
                )
                val activeTimer = TimerManager.findDuplicateActiveStepTimer(
                    timers = timers,
                    recipeId = recipe.id,
                    stepIndex = pageIdx,
                    totalSec = sec,
                    stepTimerIndex = tIdx
                )
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (activeTimer != null) {
                            onToggleTimer(activeTimer.id)
                        } else {
                            onStartTimer(sec, timerLabel, pageIdx, tIdx)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeTimer != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.tertiary,
                        contentColor = if (activeTimer != null) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onTertiary
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Rounded.Timer, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            activeTimer == null -> "Timer ${formatDurationShort(sec)}"
                            activeTimer.running -> "In corso · ${formatClock(activeTimer.remainingSec)}"
                            else -> "In pausa · ${formatClock(activeTimer.remainingSec)}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun CookTimersDock(
    timersFlow: StateFlow<List<ActiveTimer>>,
    currentRecipeId: String? = null,
    totalSteps: Int = 0,
    onJumpToStep: ((Int) -> Unit)? = null,
    onToggleTimer: (String) -> Unit,
    onAddMinuteTimer: (String) -> Unit,
    onRemoveTimer: (String) -> Unit
) {
    val timers by timersFlow.collectAsState()
    val sortedTimers = remember(timers) { sortTimersByUrgency(timers) }
    var expandedAll by remember { mutableStateOf(false) }
    val visibleTimers = if (expandedAll) sortedTimers else sortedTimers.take(2)
    val hiddenCount = (sortedTimers.size - 2).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = 16.dp, vertical = if (timers.isNotEmpty()) 6.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        visibleTimers.forEach { t ->
            val progress = if (t.totalSec > 0) {
                (t.remainingSec.toFloat() / t.totalSec.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val targetStepIdx = t.stepIndex?.takeIf {
                onJumpToStep != null &&
                    currentRecipeId != null &&
                    t.recipeId == currentRecipeId &&
                    it in 0 until totalSteps
            }

            Surface(
                color = if (t.finished) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = if (t.finished) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onTertiaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val bodyModifier = if (targetStepIdx != null && onJumpToStep != null) {
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .semantics {
                                    contentDescription = "${t.label}, vai al passo ${targetStepIdx + 1}"
                                    role = Role.Button
                                }
                                .clickable { onJumpToStep(targetStepIdx) }
                                .padding(end = 8.dp, top = 4.dp, bottom = 4.dp)
                        } else {
                            Modifier.weight(1f).padding(end = 8.dp)
                        }
                        Column(
                            modifier = bodyModifier,
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                if (t.finished) "00:00" else formatClock(t.remainingSec),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                if (t.finished) "Scaduto!" else t.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!t.finished) {
                                Surface(
                                    onClick = { onToggleTimer(t.id) },
                                    color = Color.White.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            if (t.running) "Pausa" else "Vai",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Surface(
                                onClick = { onAddMinuteTimer(t.id) },
                                color = Color.White.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        "+1m",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Surface(
                                onClick = { onRemoveTimer(t.id) },
                                color = Color.White.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        "×",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { if (t.finished) 0f else progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = if (t.finished) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.tertiary,
                        trackColor = Color.Transparent
                    )
                }
            }
        }
        if (hiddenCount > 0) {
            Surface(
                onClick = { expandedAll = !expandedAll },
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = CircleShape,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(
                    text = if (expandedAll) "Mostra meno timer" else "+$hiddenCount altri timer attivi",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
