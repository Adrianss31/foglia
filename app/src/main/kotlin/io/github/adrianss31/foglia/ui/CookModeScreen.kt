package io.github.adrianss31.foglia.ui

import android.app.Activity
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.formatClock
import io.github.adrianss31.foglia.data.formatDurationShort
import io.github.adrianss31.foglia.data.formatIngredientQuantity
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CookModeScreen(
    recipe: Recipe,
    isDark: Boolean,
    initialStep: Int,
    currentServings: Int,
    checkedIndices: Set<Int>,
    timersFlow: StateFlow<List<ActiveTimer>>,
    onClose: () -> Unit,
    onToggleIngredient: (Int) -> Unit,
    onStartTimer: (Int, String, Int) -> Unit,
    onToggleTimer: (String) -> Unit,
    onAddMinuteTimer: (String) -> Unit,
    onRemoveTimer: (String) -> Unit,
    onDismissTimerPrompt: (String) -> Unit,
    onOpenIngredientsSheet: () -> Unit,
    onEditStepNote: (Int) -> Unit,
    onFinishRecipe: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var wakelockOn by remember { mutableStateOf(true) }
    val pagerState = rememberPagerState(initialPage = initialStep.coerceIn(0, (recipe.steps.size - 1).coerceAtLeast(0))) {
        recipe.steps.size.coerceAtLeast(1)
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

    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    val timers by timersFlow.collectAsState()

    // #14: Find most recent finished timer linked to this recipe whose prompt hasn't been dismissed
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
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Chiudi modalità cucina")
            }
            Surface(
                onClick = { wakelockOn = !wakelockOn },
                color = if (wakelockOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                contentColor = if (wakelockOn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                border = if (wakelockOn) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = CircleShape
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.WbSunny, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text(
                        if (wakelockOn) "Schermo acceso" else "Standby normale",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Step Tick Rail
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            recipe.steps.indices.forEach { idx ->
                val isCurrent = idx == pagerState.currentPage
                val isDone = idx < pagerState.currentPage
                val tickHeight by animateDpAsState(
                    targetValue = if (isCurrent) 10.dp else 6.dp,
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
                        .height(tickHeight)
                        .clip(CircleShape)
                        .background(tickColor)
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                )
            }
        }

        // Floating Active Timers Dock
        CookTimersDock(
            timersFlow = timersFlow,
            onToggleTimer = onToggleTimer,
            onAddMinuteTimer = onAddMinuteTimer,
            onRemoveTimer = onRemoveTimer
        )

        // #14: Messy-hand-friendly expired timer next-step prompt (>= 64 dp touch targets)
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

        // Swipeable Step Stage
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { pageIdx ->
            val step = recipe.steps.getOrNull(pageIdx) ?: return@HorizontalPager
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Center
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

                Spacer(Modifier.height(14.dp))

                Text(
                    step.text,
                    style = MaterialTheme.typography.headlineSmall
                )

                if (step.note.isNotBlank()) {
                    Spacer(Modifier.height(18.dp))
                    PersonalNoteSurface(
                        text = step.note,
                        isDark = isDark,
                        onClick = { onEditStepNote(pageIdx) }
                    )
                }

                if (step.ingIndices.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        step.ingIndices.forEach { ingIdx ->
                            val ing = recipe.ingredients.getOrNull(ingIdx) ?: return@forEach
                            val isChecked = ingIdx in checkedIndices
                            val qty = formatIngredientQuantity(ing, factor)
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleIngredient(ingIdx)
                                },
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.alpha(if (isChecked) 0.45f else 1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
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

                if (step.durationSec != null) {
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartTimer(
                                step.durationSec,
                                "Passo ${pageIdx + 1} · ${recipe.title.substringBefore(" ")}",
                                pageIdx
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(54.dp)
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Avvia timer ${formatDurationShort(step.durationSec)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Messy-Hand Bottom Controls
        val currentStepObj = recipe.steps.getOrNull(pagerState.currentPage)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onOpenIngredientsSheet,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ingredienti", style = MaterialTheme.typography.labelLarge)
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
                    modifier = Modifier.height(46.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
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
                            style = MaterialTheme.typography.labelLarge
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
                    modifier = Modifier.weight(1f).height(64.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
                    Text("Indietro", style = MaterialTheme.typography.titleMedium)
                }

                val isLast = pagerState.currentPage >= recipe.steps.size - 1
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
                    modifier = Modifier.weight(1.55f).height(64.dp)
                ) {
                    Text(
                        if (isLast) "Finito" else "Prossimo",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
    }
}

@Composable
fun CookTimersDock(
    timersFlow: StateFlow<List<ActiveTimer>>,
    onToggleTimer: (String) -> Unit,
    onAddMinuteTimer: (String) -> Unit,
    onRemoveTimer: (String) -> Unit
) {
    val timers by timersFlow.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .padding(horizontal = 16.dp, vertical = if (timers.isNotEmpty()) 6.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        timers.take(2).forEach { t ->
            Surface(
                color = if (t.finished) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = if (t.finished) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onTertiaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (t.finished) "00:00" else formatClock(t.remainingSec),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            if (t.finished) "Scaduto!" else t.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!t.finished) {
                            Surface(
                                onClick = { onToggleTimer(t.id) },
                                color = Color.White.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    if (t.running) "Pausa" else "Vai",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = { onAddMinuteTimer(t.id) },
                            color = Color.White.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                "+1m",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                        Surface(
                            onClick = { onRemoveTimer(t.id) },
                            color = Color.White.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                "×",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
