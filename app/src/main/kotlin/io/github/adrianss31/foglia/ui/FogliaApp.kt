package io.github.adrianss31.foglia.ui

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.IOException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.adrianss31.foglia.data.BackupImportMode
import io.github.adrianss31.foglia.data.formatShoppingListText
import io.github.adrianss31.foglia.timer.CookSessionNotification
import io.github.adrianss31.foglia.timer.TimerService

private enum class AppScreen(val depth: Int) {
    LIBRARY(0),
    SHOPPING(0),
    TIMERS(0),
    DETAIL(1),
    COOK(2)
}

private sealed interface NoteTarget {
    data object RecipeNote : NoteTarget
    data class StepNote(val index: Int) : NoteTarget
}

@Composable
fun FogliaApp(
    viewModel: FogliaViewModel,
    isDark: Boolean,
    onEnterCookPictureInPicture: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val useNavRail = config.screenWidthDp >= 600

    val recipes by viewModel.recipes.collectAsState()
    val servingsMap by viewModel.servingsMap.collectAsState()
    val checkedMap by viewModel.checkedIngs.collectAsState()
    val checkedStepMap by viewModel.checkedStepIngs.collectAsState()
    val shoppingItems by viewModel.shoppingItems.collectAsState()
    val shoppingAisleOverrides by viewModel.shoppingAisleOverrides.collectAsState()
    val frequentShoppingItems by viewModel.frequentShoppingItems.collectAsState()
    val cookStepMap by viewModel.cookStepMap.collectAsState()
    val ttsSpeechRate by viewModel.ttsSpeechRate.collectAsState()
    val notifPermissionRequested by viewModel.notifPermissionRequested.collectAsState()
    val isInPictureInPicture by viewModel.isInPictureInPicture.collectAsState()
    val gridMode by viewModel.libraryGridMode.collectAsState()
    val sortOrder by viewModel.librarySortOrder.collectAsState()
    val repeatTimerAlert by viewModel.repeatExpiredTimerAlert.collectAsState()
    val sharedText by viewModel.incomingSharedText.collectAsState()
    val shortcutAction by viewModel.incomingShortcutAction.collectAsState()
    val timerDeepLink by viewModel.incomingTimerDeepLink.collectAsState()
    val pendingBackupImport by viewModel.pendingBackupImport.collectAsState()
    val storageError by viewModel.storageError.collectAsState()
    val recipesLoaded by viewModel.recipesLoaded.collectAsState()
    val snackbarQueue by viewModel.snackbarQueue.collectAsState()
    val currentSnackbar = snackbarQueue.firstOrNull()

    val snackbarHostState = remember { SnackbarHostState() }

    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.LIBRARY) }
    var activeTab by rememberSaveable { mutableStateOf("library") }
    var currentRecipeId by rememberSaveable { mutableStateOf<String?>(null) }
    var cookInitialStep by rememberSaveable { mutableIntStateOf(0) }
    var cookStepJumpNonce by remember { mutableIntStateOf(0) }

    var showImportSheet by rememberSaveable { mutableStateOf(false) }
    var importInitialText by rememberSaveable { mutableStateOf("") }
    var noteTargetKey by rememberSaveable { mutableStateOf<String?>(null) }
    val noteTarget: NoteTarget? = when {
        noteTargetKey == "recipe" -> NoteTarget.RecipeNote
        noteTargetKey?.startsWith("step:") == true ->
            noteTargetKey?.removePrefix("step:")?.toIntOrNull()?.let { NoteTarget.StepNote(it) }
        else -> null
    }
    fun setNoteTarget(target: NoteTarget?) {
        noteTargetKey = when (target) {
            null -> null
            NoteTarget.RecipeNote -> "recipe"
            is NoteTarget.StepNote -> "step:${target.index}"
        }
    }
    var showEditSheet by rememberSaveable { mutableStateOf(false) }
    var showCookIngsSheet by rememberSaveable { mutableStateOf(false) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var showAiRefineSheet by rememberSaveable { mutableStateOf(false) }
    var showAddToShoppingSheet by rememberSaveable { mutableStateOf(false) }
    var showTonightSheet by rememberSaveable { mutableStateOf(false) }
    var showKitchenStatsSheet by rememberSaveable { mutableStateOf(false) }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    // Hoisted scroll states so positions survive navigation between screens & tabs (#119)
    val libraryListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()
    val shoppingListState = rememberLazyListState()
    val detailScrollPositions = remember { mutableMapOf<String, Int>() }

    // Keep MainActivity volume-key hook synced with Cook Mode state & clear cook notification on exit
    DisposableEffect(currentScreen) {
        viewModel.isCookModeActive = (currentScreen == AppScreen.COOK)
        if (currentScreen != AppScreen.COOK) {
            viewModel.isTtsSpeaking = false
            CookSessionNotification.cancel(context)
        }
        onDispose {
            if (currentScreen == AppScreen.COOK) {
                viewModel.isCookModeActive = false
                viewModel.isTtsSpeaking = false
            }
        }
    }

    var notifDeniedNoticeShown by rememberSaveable { mutableStateOf(false) }

    fun openAppNotificationSettings(ctx: Context, channelId: String? = null) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && channelId != null) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", ctx.packageName, null)
            }
        }
        runCatching { ctx.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", ctx.packageName, null)
            }
            runCatching { ctx.startActivity(fallback) }
        }
    }

    fun showNotificationsDisabledHintOnce(
        message: String = "Notifiche disattivate: mancheranno avvisi timer e ricetta in corso",
        channelId: String? = null
    ) {
        if (notifDeniedNoticeShown) return
        notifDeniedNoticeShown = true
        viewModel.showSnackbar(
            msg = message,
            actionLabel = "Impostazioni",
            onAction = { openAppNotificationSettings(context, channelId) }
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            showNotificationsDisabledHintOnce()
        }
    }

    fun requestNotificationPermissionIfNeeded(forTimer: Boolean = true) {
        // 1) Runtime permission check on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                val activity = context as? Activity
                val shouldShowRationale = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                if (!notifPermissionRequested || shouldShowRationale) {
                    viewModel.markNotifPermissionRequested()
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    showNotificationsDisabledHintOnce()
                }
                return
            }
        }

        // 2) App-level notifications check (covers Android <= 12 and system-level disable)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            showNotificationsDisabledHintOnce()
            return
        }

        // 3) Channel-level check on Android 8+ (detects muted/disabled alert or cook-session channels)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            TimerService.ensureChannels(context)
            CookSessionNotification.ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelToCheck = if (forTimer) {
                TimerService.CHANNEL_ALERT
            } else {
                val alertMuted = nm.getNotificationChannel(TimerService.CHANNEL_ALERT)?.importance == NotificationManager.IMPORTANCE_NONE
                if (alertMuted) TimerService.CHANNEL_ALERT else CookSessionNotification.CHANNEL_COOK_SESSION
            }
            val ch = nm.getNotificationChannel(channelToCheck)
            if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) {
                val label = if (channelToCheck == TimerService.CHANNEL_ALERT) "Scadenza timer" else "Ricetta in corso"
                showNotificationsDisabledHintOnce(
                    message = "Canale \"$label\" disattivato: riattivalo per ricevere gli avvisi",
                    channelId = channelToCheck
                )
            }
        }
    }

    LaunchedEffect(currentScreen) {
        if (currentScreen == AppScreen.COOK) {
            requestNotificationPermissionIfNeeded(forTimer = false)
        }
    }

    fun ensureNotificationPermissionAndStartTimer(
        seconds: Int,
        label: String,
        recipeId: String? = null,
        stepIndex: Int? = null,
        stepTimerIndex: Int? = null
    ) {
        requestNotificationPermissionIfNeeded(forTimer = true)
        viewModel.startTimer(seconds, label, recipeId, stepIndex, stepTimerIndex)
    }

    fun launchPlainTextShare(text: String, chooserTitle: String, subject: String? = null) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (!subject.isNullOrBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, subject)
            }
        }
        context.startActivity(Intent.createChooser(sendIntent, chooserTitle))
    }

    LaunchedEffect(sharedText) {
        val text = sharedText
        if (!text.isNullOrBlank()) {
            importInitialText = text
            showImportSheet = true
            viewModel.consumeSharedText()
        }
    }

    LaunchedEffect(shortcutAction) {
        when (shortcutAction) {
            "import_ai" -> {
                importInitialText = ""
                showImportSheet = true
                viewModel.consumeShortcutAction()
            }
            "shopping" -> {
                activeTab = "shopping"
                currentScreen = AppScreen.SHOPPING
                viewModel.consumeShortcutAction()
            }
            "tonight" -> {
                activeTab = "library"
                currentScreen = AppScreen.LIBRARY
                showTonightSheet = true
                viewModel.consumeShortcutAction()
            }
        }
    }

    LaunchedEffect(timerDeepLink, recipesLoaded) {
        val link = timerDeepLink ?: return@LaunchedEffect
        if (!recipesLoaded) return@LaunchedEffect
        val targetRecipe = link.recipeId?.let { id -> recipes.firstOrNull { it.id == id } }
        if (targetRecipe != null) {
            currentRecipeId = targetRecipe.id
            cookInitialStep = (link.stepIndex ?: 0).coerceIn(0, (targetRecipe.steps.size - 1).coerceAtLeast(0))
            cookStepJumpNonce++
            currentScreen = AppScreen.COOK
        } else if (link.isCookSession) {
            activeTab = "library"
            currentScreen = AppScreen.LIBRARY
            viewModel.showSnackbar("Ricetta non più disponibile")
        } else {
            activeTab = "timers"
            currentScreen = AppScreen.TIMERS
        }
        viewModel.consumeTimerDeepLink()
    }

    LaunchedEffect(currentSnackbar?.id) {
        val ev = currentSnackbar ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = ev.message,
            actionLabel = ev.actionLabel,
            withDismissAction = ev.actionLabel != null,
            duration = if (ev.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
        )
        when (result) {
            SnackbarResult.ActionPerformed -> ev.onAction?.invoke()
            SnackbarResult.Dismissed -> ev.onDismissed?.invoke()
        }
        viewModel.consumeSnackbar(ev.id)
    }

    val activeRecipe = recipes.firstOrNull { it.id == currentRecipeId }

    fun returnToLibrary() {
        if (activeTab != "favorites") activeTab = "library"
        currentScreen = AppScreen.LIBRARY
    }

    // If the active recipe was deleted or library became empty while on Detail/Cook, return safely to Library
    LaunchedEffect(recipes, currentRecipeId, currentScreen, recipesLoaded) {
        if (recipesLoaded && (currentScreen == AppScreen.DETAIL || currentScreen == AppScreen.COOK) && activeRecipe == null) {
            returnToLibrary()
            showEditSheet = false
            showCookIngsSheet = false
            showShareSheet = false
            showAiRefineSheet = false
            showAddToShoppingSheet = false
            setNoteTarget(null)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val r = activeRecipe
        if (uri != null && r != null) {
            viewModel.updatePhotoFromUri(r.id, uri)
        }
    }

    BackHandler(enabled = currentScreen != AppScreen.LIBRARY) {
        when (currentScreen) {
            AppScreen.COOK -> currentScreen = AppScreen.DETAIL
            AppScreen.DETAIL -> returnToLibrary()
            AppScreen.TIMERS, AppScreen.SHOPPING -> {
                activeTab = "library"
                currentScreen = AppScreen.LIBRARY
            }
            AppScreen.LIBRARY -> Unit
        }
    }

    val showTopLevelNav = currentScreen == AppScreen.LIBRARY ||
        currentScreen == AppScreen.SHOPPING ||
        currentScreen == AppScreen.TIMERS

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = showTopLevelNav && !useNavRail,
                enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(140))
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = currentScreen == AppScreen.LIBRARY && activeTab != "favorites",
                        onClick = {
                            showArchived = false
                            activeTab = "library"
                            currentScreen = AppScreen.LIBRARY
                        },
                        icon = { Icon(Icons.Rounded.Book, contentDescription = null) },
                        label = { Text("Ricette") }
                    )
                    NavigationBarItem(
                        selected = currentScreen == AppScreen.SHOPPING,
                        onClick = {
                            activeTab = "shopping"
                            currentScreen = AppScreen.SHOPPING
                        },
                        icon = { ShoppingNavIcon(shoppingFlow = viewModel.shoppingItems) },
                        label = { Text("Spesa") }
                    )
                    NavigationBarItem(
                        selected = currentScreen == AppScreen.TIMERS,
                        onClick = {
                            activeTab = "timers"
                            currentScreen = AppScreen.TIMERS
                        },
                        icon = { TimerNavIcon(timersFlow = viewModel.timers) },
                        label = { Text("Timer") }
                    )
                    NavigationBarItem(
                        selected = currentScreen == AppScreen.LIBRARY && activeTab == "favorites",
                        onClick = {
                            activeTab = "favorites"
                            currentScreen = AppScreen.LIBRARY
                        },
                        icon = { Icon(Icons.Rounded.Star, contentDescription = null) },
                        label = { Text("Preferite") }
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = currentScreen == AppScreen.LIBRARY && recipes.isNotEmpty(),
                enter = scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.84f) + fadeIn(tween(180)),
                exit = scaleOut(tween(140), targetScale = 0.84f) + fadeOut(tween(120))
            ) {
                ExtendedFloatingActionButton(
                    onClick = {
                        importInitialText = ""
                        showImportSheet = true
                    },
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                    shape = RoundedCornerShape(16.dp),
                    icon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                    text = { Text("Incolla da AI", fontWeight = FontWeight.Bold) }
                )
            }
        }
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize()) {
            if (showTopLevelNav && useNavRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    NavigationRailItem(
                        selected = currentScreen == AppScreen.LIBRARY && activeTab != "favorites",
                        onClick = {
                            showArchived = false
                            activeTab = "library"
                            currentScreen = AppScreen.LIBRARY
                        },
                        icon = { Icon(Icons.Rounded.Book, contentDescription = null) },
                        label = { Text("Ricette") }
                    )
                    NavigationRailItem(
                        selected = currentScreen == AppScreen.SHOPPING,
                        onClick = {
                            activeTab = "shopping"
                            currentScreen = AppScreen.SHOPPING
                        },
                        icon = { ShoppingNavIcon(shoppingFlow = viewModel.shoppingItems) },
                        label = { Text("Spesa") }
                    )
                    NavigationRailItem(
                        selected = currentScreen == AppScreen.TIMERS,
                        onClick = {
                            activeTab = "timers"
                            currentScreen = AppScreen.TIMERS
                        },
                        icon = { TimerNavIcon(timersFlow = viewModel.timers) },
                        label = { Text("Timer") }
                    )
                    NavigationRailItem(
                        selected = currentScreen == AppScreen.LIBRARY && activeTab == "favorites",
                        onClick = {
                            activeTab = "favorites"
                            currentScreen = AppScreen.LIBRARY
                        },
                        icon = { Icon(Icons.Rounded.Star, contentDescription = null) },
                        label = { Text("Preferite") }
                    )
                }
            }

            AnimatedContent(
                targetState = currentScreen,
                modifier = Modifier.weight(1f).fillMaxSize(),
                transitionSpec = {
                    when {
                        targetState.depth > initialState.depth -> {
                            (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 3 } +
                                fadeIn(tween(240))) togetherWith
                                (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 5 } +
                                    fadeOut(tween(160)))
                        }
                        targetState.depth < initialState.depth -> {
                            (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 5 } +
                                fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } +
                                    fadeOut(tween(160)))
                        }
                        else -> {
                            (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.97f)) togetherWith
                                fadeOut(tween(140))
                        }
                    }
                },
                label = "FogliaScreenTransition"
            ) { screen ->
                when (screen) {
                    AppScreen.LIBRARY -> LibraryScreen(
                        recipes = recipes,
                        recipesLoaded = recipesLoaded,
                        timersFlow = viewModel.timers,
                        onlyFavorites = activeTab == "favorites",
                        showArchived = showArchived,
                        onShowArchivedChange = { showArchived = it },
                        onOpenArchiveFromFavorites = {
                            activeTab = "library"
                            showArchived = true
                        },
                        isDark = isDark,
                        gridMode = gridMode,
                        sortOrder = sortOrder,
                        repeatTimerAlert = repeatTimerAlert,
                        storageError = storageError,
                        listState = libraryListState,
                        gridState = libraryGridState,
                        contentPadding = innerPadding,
                        onToggleTheme = { viewModel.toggleDarkTheme(isDark) },
                        onToggleRepeatTimerAlert = viewModel::toggleRepeatExpiredTimerAlert,
                        onToggleGridMode = { viewModel.toggleLibraryGridMode() },
                        onChangeSortOrder = viewModel::setLibrarySortOrder,
                        onOpenKitchenStats = { showKitchenStatsSheet = true },
                        onExportBackup = { exportLauncher.launch("foglia-ricette-backup.json") },
                        onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        onResetToSampleRecipes = viewModel::resetToSampleRecipes,
                        onOpenImportAi = {
                            importInitialText = ""
                            showImportSheet = true
                        },
                        onOpenTonight = { showTonightSheet = true },
                        onOpenTimers = {
                            activeTab = "timers"
                            currentScreen = AppScreen.TIMERS
                        },
                        onToggleArchive = viewModel::toggleArchived,
                        onBatchSetArchived = viewModel::batchSetArchived,
                        onBatchSetFavorite = viewModel::batchSetFavorite,
                        onBatchAddToShopping = viewModel::batchAddToShopping,
                        onBatchDelete = viewModel::batchDeleteRecipes,
                        onOpenRecipe = { id ->
                            currentRecipeId = id
                            currentScreen = AppScreen.DETAIL
                        }
                    )

                    AppScreen.SHOPPING -> ShoppingListScreen(
                        items = shoppingItems,
                        aisleOverrides = shoppingAisleOverrides,
                        frequentItems = frequentShoppingItems,
                        listState = shoppingListState,
                        contentPadding = innerPadding,
                        onAddManualItem = viewModel::addManualShoppingItem,
                        onAddFrequentItem = viewModel::addFrequentShoppingItem,
                        onRemoveFrequentItem = viewModel::removeFrequentShoppingItem,
                        onUpdateItem = viewModel::updateShoppingItem,
                        onToggleItem = viewModel::toggleShoppingItem,
                        onRemoveItem = viewModel::removeShoppingItem,
                        onChangeItemAisle = viewModel::setShoppingAisleOverride,
                        onClearChecked = viewModel::clearCheckedShoppingItems,
                        onClearAll = viewModel::clearAllShoppingItems,
                        onShareList = {
                            val text = formatShoppingListText(shoppingItems, shoppingAisleOverrides)
                            if (text.isNotBlank()) {
                                launchPlainTextShare(text, "Condividi lista della spesa", subject = "Lista della spesa — Foglia")
                            }
                        }
                    )

                    AppScreen.TIMERS -> TimersScreen(
                        timersFlow = viewModel.timers,
                        contentPadding = innerPadding,
                        onStartCustomTimer = { sec, label ->
                            ensureNotificationPermissionAndStartTimer(sec, label)
                        },
                        onToggle = viewModel::toggleTimer,
                        onAddMinute = viewModel::addMinuteToTimer,
                        onRestart = viewModel::restartTimer,
                        onRemove = viewModel::removeTimer,
                        onOpenTimerRecipe = { recipeId, stepIdx ->
                            if (recipes.any { it.id == recipeId }) {
                                currentRecipeId = recipeId
                                cookInitialStep = stepIdx
                                currentScreen = AppScreen.COOK
                            }
                        }
                    )

                    AppScreen.DETAIL -> if (activeRecipe != null) {
                        val detailScrollState = rememberScrollState(
                            initial = detailScrollPositions[activeRecipe.id] ?: 0
                        )
                        LaunchedEffect(activeRecipe.id, detailScrollState.value) {
                            detailScrollPositions[activeRecipe.id] = detailScrollState.value
                        }
                        RecipeDetailScreen(
                            recipe = activeRecipe,
                            isDark = isDark,
                            currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
                            checkedIndices = checkedMap[activeRecipe.id] ?: emptySet(),
                            savedCookStep = cookStepMap[activeRecipe.id] ?: 0,
                            scrollState = detailScrollState,
                            onBack = { returnToLibrary() },
                            onToggleFavorite = { viewModel.toggleFavorite(activeRecipe.id) },
                            onOpenEdit = { showEditSheet = true },
                            onDuplicate = {
                                viewModel.duplicateRecipe(activeRecipe.id)?.let { copy ->
                                    currentRecipeId = copy.id
                                }
                            },
                            onOpenShare = { showShareSheet = true },
                            onPrintRecipe = { includeNotes ->
                                printRecipeDocument(
                                    context = context,
                                    recipe = activeRecipe,
                                    currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
                                    includeNotes = includeNotes
                                )
                            },
                            onOpenAiRefine = { showAiRefineSheet = true },
                            onOpenAddToShopping = { showAddToShoppingSheet = true },
                            onMarkCooked = {
                                viewModel.markRecipeCookedWithUndo(activeRecipe.id)
                            },
                            onToggleArchive = {
                                val wasArchived = activeRecipe.archived
                                viewModel.toggleArchived(activeRecipe.id)
                                if (!wasArchived) {
                                    returnToLibrary()
                                }
                            },
                            onResetProgress = { viewModel.resetRecipeProgress(activeRecipe.id) },
                            onPickPhoto = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onRemovePhoto = { viewModel.removePhoto(activeRecipe.id) },
                            onEditRecipeNote = { setNoteTarget(NoteTarget.RecipeNote) },
                            onEditStepNote = { idx -> setNoteTarget(NoteTarget.StepNote(idx)) },
                            onAdjustServings = { delta -> viewModel.adjustServings(activeRecipe, delta) },
                            onSetServings = { count -> viewModel.setServings(activeRecipe, count) },
                            onToggleIngredient = { idx -> viewModel.toggleIngredientChecked(activeRecipe.id, idx) },
                            onStartTimer = { sec, label, stepIdx, timerSubIdx ->
                                ensureNotificationPermissionAndStartTimer(sec, label, activeRecipe.id, stepIdx, timerSubIdx)
                            },
                            onStartCookAtStep = { stepIdx ->
                                cookInitialStep = stepIdx
                                currentScreen = AppScreen.COOK
                            }
                        )
                    }

                    AppScreen.COOK -> if (activeRecipe != null) {
                        CookModeScreen(
                            recipe = activeRecipe,
                            isDark = isDark,
                            initialStep = cookInitialStep,
                            stepJumpNonce = cookStepJumpNonce,
                            currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
                            checkedIndices = checkedMap[activeRecipe.id] ?: emptySet(),
                            checkedStepKeys = checkedStepMap[activeRecipe.id] ?: emptySet(),
                            ttsSpeechRate = ttsSpeechRate,
                            onChangeTtsSpeechRate = viewModel::setTtsSpeechRate,
                            isInPictureInPicture = isInPictureInPicture,
                            onEnterPictureInPicture = onEnterCookPictureInPicture,
                            timersFlow = viewModel.timers,
                            volumeStepEvents = viewModel.volumeStepEvents,
                            onStepChanged = { stepIdx ->
                                cookInitialStep = stepIdx
                                viewModel.updateCookStep(activeRecipe.id, stepIdx)
                            },
                            onSpeakingChanged = { speaking ->
                                viewModel.isTtsSpeaking = speaking
                            },
                            onClose = {
                                CookSessionNotification.cancel(context)
                                currentScreen = AppScreen.DETAIL
                            },
                            onToggleIngredient = { idx -> viewModel.toggleIngredientChecked(activeRecipe.id, idx) },
                            onToggleStepIngredient = { stepIdx, ingIdx ->
                                viewModel.toggleStepIngredientChecked(activeRecipe, stepIdx, ingIdx)
                            },
                            onStartTimer = { sec, label, stepIdx, timerSubIdx ->
                                ensureNotificationPermissionAndStartTimer(sec, label, activeRecipe.id, stepIdx, timerSubIdx)
                            },
                            onToggleTimer = viewModel::toggleTimer,
                            onAddMinuteTimer = viewModel::addMinuteToTimer,
                            onRemoveTimer = viewModel::removeTimer,
                            onDismissTimerPrompt = viewModel::dismissTimerPrompt,
                            onOpenIngredientsSheet = { showCookIngsSheet = true },
                            onEditStepNote = { idx -> setNoteTarget(NoteTarget.StepNote(idx)) },
                            onEditRecipeNote = { setNoteTarget(NoteTarget.RecipeNote) },
                            onFinishRecipe = {
                                CookSessionNotification.cancel(context)
                                viewModel.completeRecipeCooking(activeRecipe.id)
                                currentScreen = AppScreen.DETAIL
                            }
                        )
                    }
                }
            }
        }
    }

    if (showImportSheet) {
        ImportAiSheet(
            initialText = importInitialText,
            existingRecipes = recipes,
            onDismiss = {
                showImportSheet = false
                importInitialText = ""
            },
            onSave = { newRecipe, goCook ->
                viewModel.addRecipe(newRecipe)
                currentRecipeId = newRecipe.id
                cookInitialStep = 0
                if (goCook) cookStepJumpNonce++
                showImportSheet = false
                importInitialText = ""
                currentScreen = if (goCook) AppScreen.COOK else AppScreen.DETAIL
            },
            onOpenExisting = { existing ->
                currentRecipeId = existing.id
                cookInitialStep = 0
                showImportSheet = false
                importInitialText = ""
                currentScreen = AppScreen.DETAIL
            },
            onReplaceExisting = { replaced, goCook ->
                viewModel.updateRecipe(replaced)
                currentRecipeId = replaced.id
                cookInitialStep = 0
                if (goCook) cookStepJumpNonce++
                showImportSheet = false
                importInitialText = ""
                currentScreen = if (goCook) AppScreen.COOK else AppScreen.DETAIL
            },
            onPromptCopied = {
                viewModel.showSnackbar("Prompt copiato! Incollalo su Gemini, ChatGPT o Claude")
            }
        )
    }

    val activeNoteTarget = noteTarget
    if (activeNoteTarget != null && activeRecipe != null) {
        val (sheetTitle, existing) = when (activeNoteTarget) {
            NoteTarget.RecipeNote -> "Nota sulla ricetta" to activeRecipe.note
            is NoteTarget.StepNote -> "Nota · Passo ${activeNoteTarget.index + 1}" to
                (activeRecipe.steps.getOrNull(activeNoteTarget.index)?.note.orEmpty())
        }
        NoteEditorSheet(
            title = sheetTitle,
            initialNote = existing,
            onDismiss = { setNoteTarget(null) },
            onSave = { updatedNote ->
                when (activeNoteTarget) {
                    NoteTarget.RecipeNote -> viewModel.updateRecipeNote(activeRecipe.id, updatedNote)
                    is NoteTarget.StepNote -> viewModel.updateStepNote(activeRecipe.id, activeNoteTarget.index, updatedNote)
                }
                setNoteTarget(null)
            }
        )
    }

    if (showEditSheet && activeRecipe != null) {
        QuickEditSheet(
            recipe = activeRecipe,
            onDismiss = { showEditSheet = false },
            onSave = { updated ->
                viewModel.updateRecipe(updated)
                showEditSheet = false
            },
            onDuplicate = { draft ->
                val copy = viewModel.duplicateRecipeDraft(draft)
                currentRecipeId = copy.id
                showEditSheet = false
            },
            onDelete = {
                viewModel.deleteRecipe(activeRecipe.id)
                showEditSheet = false
                currentScreen = AppScreen.LIBRARY
            }
        )
    }

    if (showCookIngsSheet && activeRecipe != null) {
        CookIngredientsSheet(
            recipe = activeRecipe,
            currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
            checkedIndices = checkedMap[activeRecipe.id] ?: emptySet(),
            onAdjustServings = { delta -> viewModel.adjustServings(activeRecipe, delta) },
            onSetServings = { count -> viewModel.setServings(activeRecipe, count) },
            onToggleIngredient = { idx -> viewModel.toggleIngredientChecked(activeRecipe.id, idx) },
            onResetProgress = { viewModel.resetRecipeProgress(activeRecipe.id) },
            onDismiss = { showCookIngsSheet = false }
        )
    }

    if (showShareSheet && activeRecipe != null) {
        ShareRecipeSheet(
            recipe = activeRecipe,
            currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
            onDismiss = { showShareSheet = false },
            onShareText = { md ->
                showShareSheet = false
                launchPlainTextShare(md, "Condividi ${activeRecipe.title}", subject = activeRecipe.title)
            },
            onCopied = {
                showShareSheet = false
                viewModel.showSnackbar("Ricetta copiata in Markdown")
            }
        )
    }

    if (showAiRefineSheet && activeRecipe != null) {
        AiRefineSheet(
            recipe = activeRecipe,
            onDismiss = { showAiRefineSheet = false },
            onSharePrompt = { prompt ->
                showAiRefineSheet = false
                launchPlainTextShare(prompt, "Affina ${activeRecipe.title} con AI", subject = "Affina ${activeRecipe.title}")
            },
            onCopied = {
                showAiRefineSheet = false
                viewModel.showSnackbar("Prompt copiato! Incollalo su Gemini, ChatGPT o Claude")
            }
        )
    }

    if (showAddToShoppingSheet && activeRecipe != null) {
        val servings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings
        AddToShoppingSheet(
            recipe = activeRecipe,
            currentServings = servings,
            checkedIndices = checkedMap[activeRecipe.id] ?: emptySet(),
            existingShoppingItems = shoppingItems,
            onDismiss = { showAddToShoppingSheet = false },
            onConfirm = { indices ->
                viewModel.addRecipeIngredientsToShopping(activeRecipe, indices, servings)
                showAddToShoppingSheet = false
            }
        )
    }

    if (showTonightSheet) {
        TonightSuggestionSheet(
            recipes = recipes,
            onDismiss = { showTonightSheet = false },
            onSelectRecipe = { id ->
                showTonightSheet = false
                currentRecipeId = id
                currentScreen = AppScreen.DETAIL
            }
        )
    }

    if (showKitchenStatsSheet) {
        KitchenStatsSheet(
            recipes = recipes,
            onDismiss = { showKitchenStatsSheet = false },
            onSelectRecipe = { id ->
                showKitchenStatsSheet = false
                currentRecipeId = id
                currentScreen = AppScreen.DETAIL
            }
        )
    }

    val backupToConfirm = pendingBackupImport
    if (backupToConfirm != null) {
        val existingIds = remember(recipes) { recipes.mapTo(HashSet()) { it.id } }
        val newRecipesCount = remember(backupToConfirm, existingIds) {
            backupToConfirm.recipes.count { it.id !in existingIds }
        }
        val duplicateTitles = remember(backupToConfirm, existingIds) {
            backupToConfirm.recipes.filter { it.id in existingIds }.map { it.title }
        }
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingBackupImport() },
            title = { Text("Ripristinare il backup?") },
            text = {
                val summary = buildString {
                    append("Il file contiene ${backupToConfirm.recipes.size} ricette valide. ")
                    append("Nella tua libreria attuale ce ne sono ${recipes.size}.\n\n")
                    append("• Unisci aggiunge solo le $newRecipesCount ricette non ancora presenti")
                    if (duplicateTitles.isNotEmpty()) {
                        val preview = duplicateTitles.take(3).joinToString(", ")
                        val extra = if (duplicateTitles.size > 3) " (+${duplicateTitles.size - 3})" else ""
                        append(" (mantiene le tue ${duplicateTitles.size} già presenti: $preview$extra)")
                    }
                    append(".\n• Sostituisci rimpiazza l'intera libreria attuale.")
                    if (backupToConfirm.invalidReasons.isNotEmpty()) {
                        val previewInv = backupToConfirm.invalidReasons.take(2).joinToString(", ")
                        append("\n\nScartate perché non valide (${backupToConfirm.invalidReasons.size}): $previewInv")
                    }
                }
                Text(summary)
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmBackupImport(BackupImportMode.MERGE) }) {
                    Text("Unisci")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.cancelPendingBackupImport() }) {
                        Text("Annulla")
                    }
                    OutlinedButton(onClick = { viewModel.confirmBackupImport(BackupImportMode.REPLACE) }) {
                        Text("Sostituisci")
                    }
                }
            }
        )
    }
}
