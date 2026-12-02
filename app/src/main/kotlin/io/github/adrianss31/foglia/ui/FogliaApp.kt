package io.github.adrianss31.foglia.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.FogliaRepository
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.formatClock
import io.github.adrianss31.foglia.data.formatScaledAmount
import io.github.adrianss31.foglia.ui.theme.categoryColor
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private enum class AppScreen(val depth: Int) {
    LIBRARY(0),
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
    isDark: Boolean
) {
    val context = LocalContext.current
    val recipes by viewModel.recipes.collectAsState()
    val servingsMap by viewModel.servingsMap.collectAsState()
    val checkedMap by viewModel.checkedIngs.collectAsState()
    val sharedText by viewModel.incomingSharedText.collectAsState()
    val snackbarMsg by viewModel.snackbarMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    var currentScreen by remember { mutableStateOf(AppScreen.LIBRARY) }
    var activeTab by remember { mutableStateOf("library") } // library | timers | favorites
    var currentRecipeId by remember { mutableStateOf<String?>(null) }
    var cookInitialStep by remember { mutableIntStateOf(0) }

    var showImportSheet by remember { mutableStateOf(false) }
    var importInitialText by remember { mutableStateOf("") }
    var noteTarget by remember { mutableStateOf<NoteTarget?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showCookIngsSheet by remember { mutableStateOf(false) }

    // Open import sheet automatically when Android Share Sheet sends text to Foglia
    LaunchedEffect(sharedText) {
        val text = sharedText
        if (!text.isNullOrBlank()) {
            importInitialText = text
            showImportSheet = true
            viewModel.consumeSharedText()
        }
    }

    LaunchedEffect(snackbarMsg) {
        val msg = snackbarMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Native Android Backup Export / Import (Storage Access Framework)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.exportBackupJson().toByteArray())
                }
                viewModel.showSnackbar("Backup salvato (${recipes.size} ricette)")
            }.onFailure {
                viewModel.showSnackbar("Errore nel salvataggio backup")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!raw.isNullOrBlank()) viewModel.importBackupJson(raw)
            }.onFailure {
                viewModel.showSnackbar("Impossibile leggere il file")
            }
        }
    }

    val activeRecipe = recipes.firstOrNull { it.id == currentRecipeId } ?: recipes.firstOrNull()

    // Photo Picker for Detail screen
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val r = activeRecipe
        if (uri != null && r != null) {
            viewModel.updatePhotoFromUri(r.id, uri)
        }
    }

    // Native Predictive System Back Handling
    BackHandler(enabled = currentScreen != AppScreen.LIBRARY) {
        currentScreen = when (currentScreen) {
            AppScreen.COOK -> AppScreen.DETAIL
            AppScreen.DETAIL -> AppScreen.LIBRARY
            AppScreen.TIMERS -> {
                activeTab = "library"
                AppScreen.LIBRARY
            }
            AppScreen.LIBRARY -> AppScreen.LIBRARY
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = currentScreen == AppScreen.LIBRARY || currentScreen == AppScreen.TIMERS,
                enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(140))
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = currentScreen == AppScreen.LIBRARY && activeTab == "library",
                        onClick = {
                            activeTab = "library"
                            currentScreen = AppScreen.LIBRARY
                        },
                        icon = { Icon(Icons.Rounded.Book, contentDescription = null) },
                        label = { Text("Ricette") }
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
                visible = currentScreen == AppScreen.LIBRARY,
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
        AnimatedContent(
            targetState = currentScreen,
            modifier = Modifier.fillMaxSize(),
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
                    timersFlow = viewModel.timers,
                    onlyFavorites = activeTab == "favorites",
                    isDark = isDark,
                    contentPadding = innerPadding,
                    onToggleTheme = { viewModel.toggleDarkTheme(isDark) },
                    onExportBackup = { exportLauncher.launch("foglia-ricette-backup.json") },
                    onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    onOpenTimers = {
                        activeTab = "timers"
                        currentScreen = AppScreen.TIMERS
                    },
                    onOpenRecipe = { id ->
                        currentRecipeId = id
                        currentScreen = AppScreen.DETAIL
                    }
                )

                AppScreen.TIMERS -> TimersScreen(
                    timersFlow = viewModel.timers,
                    contentPadding = innerPadding,
                    onStartQuick = { sec -> viewModel.startTimer(sec, "Timer rapido ${sec / 60} min") },
                    onToggle = viewModel::toggleTimer,
                    onAddMinute = viewModel::addMinuteToTimer,
                    onRemove = viewModel::removeTimer
                )

                AppScreen.DETAIL -> if (activeRecipe != null) {
                    RecipeDetailScreen(
                        recipe = activeRecipe,
                        isDark = isDark,
                        currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
                        checkedIndices = checkedMap[activeRecipe.id] ?: emptySet(),
                        onBack = { currentScreen = AppScreen.LIBRARY },
                        onToggleFavorite = { viewModel.toggleFavorite(activeRecipe.id) },
                        onOpenEdit = { showEditSheet = true },
                        onPickPhoto = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onEditRecipeNote = { noteTarget = NoteTarget.RecipeNote },
                        onEditStepNote = { idx -> noteTarget = NoteTarget.StepNote(idx) },
                        onAdjustServings = { delta -> viewModel.adjustServings(activeRecipe, delta) },
                        onToggleIngredient = { idx -> viewModel.toggleIngredientChecked(activeRecipe.id, idx) },
                        onStartTimer = { sec, label -> viewModel.startTimer(sec, label) },
                        onStartCook = {
                            cookInitialStep = 0
                            currentScreen = AppScreen.COOK
                        }
                    )
                }

                AppScreen.COOK -> if (activeRecipe != null) {
                    CookModeScreen(
                        recipe = activeRecipe,
                        isDark = isDark,
                        initialStep = cookInitialStep,
                        currentServings = servingsMap[activeRecipe.id] ?: activeRecipe.baseServings,
                        checkedIndices = checkedMap[activeRecipe.id] ?: emptySet(),
                        timersFlow = viewModel.timers,
                        onClose = { currentScreen = AppScreen.DETAIL },
                        onToggleIngredient = { idx -> viewModel.toggleIngredientChecked(activeRecipe.id, idx) },
                        onStartTimer = { sec, label -> viewModel.startTimer(sec, label) },
                        onToggleTimer = viewModel::toggleTimer,
                        onAddMinuteTimer = viewModel::addMinuteToTimer,
                        onRemoveTimer = viewModel::removeTimer,
                        onOpenIngredientsSheet = { showCookIngsSheet = true },
                        onEditStepNote = { idx -> noteTarget = NoteTarget.StepNote(idx) },
                        onFinishRecipe = {
                            viewModel.showSnackbar("Ricetta completata — buon appetito!")
                            currentScreen = AppScreen.DETAIL
                        }
                    )
                }
            }
        }
    }

    // Modal Bottom Sheets
    if (showImportSheet) {
        ImportAiSheet(
            initialText = importInitialText,
            onDismiss = { showImportSheet = false },
            onSave = { newRecipe, goCook ->
                viewModel.addRecipe(newRecipe)
                currentRecipeId = newRecipe.id
                cookInitialStep = 0
                showImportSheet = false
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
            onDismiss = { noteTarget = null },
            onSave = { updatedNote ->
                when (activeNoteTarget) {
                    NoteTarget.RecipeNote -> viewModel.updateRecipeNote(activeRecipe.id, updatedNote)
                    is NoteTarget.StepNote -> viewModel.updateStepNote(activeRecipe.id, activeNoteTarget.index, updatedNote)
                }
                noteTarget = null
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
            onToggleIngredient = { idx -> viewModel.toggleIngredientChecked(activeRecipe.id, idx) },
            onDismiss = { showCookIngsSheet = false }
        )
    }
}

@Composable
private fun TimerNavIcon(timersFlow: StateFlow<List<ActiveTimer>>) {
    val timers by timersFlow.collectAsState()
    BadgedBox(badge = {
        if (timers.isNotEmpty()) {
            Badge(
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary
            ) { Text(timers.size.toString()) }
        }
    }) {
        Icon(Icons.Rounded.Timer, contentDescription = null)
    }
}

@Composable
private fun ActiveTimerMiniBanner(
    timersFlow: StateFlow<List<ActiveTimer>>,
    onOpenTimers: () -> Unit
) {
    val timers by timersFlow.collectAsState()
    AnimatedVisibility(visible = timers.isNotEmpty()) {
        val top = timers.firstOrNull() ?: return@AnimatedVisibility
        Surface(
            onClick = onOpenTimers,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Text(
                        text = "${if (top.finished) "Scaduto!" else formatClock(top.remainingSec)} · ${top.label}",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
            }
        }
    }
}

@Composable
private fun LibraryScreen(
    recipes: List<Recipe>,
    timersFlow: StateFlow<List<ActiveTimer>>,
    onlyFavorites: Boolean,
    isDark: Boolean,
    contentPadding: PaddingValues,
    onToggleTheme: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenTimers: () -> Unit,
    onOpenRecipe: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("all") }
    var showBackupMenu by remember { mutableStateOf(false) }

    val filtered = remember(recipes, searchQuery, selectedFilter, onlyFavorites) {
        val q = searchQuery.trim().lowercase()
        recipes.filter { r ->
            if (onlyFavorites && !r.favorite) return@filter false
            if (selectedFilter == "fast" && r.timeMin > 20) return@filter false
            if (selectedFilter in listOf("Primi", "Secondi", "Dolci") && r.category != selectedFilter) return@filter false
            if (q.isNotEmpty()) {
                val matchTitle = r.title.lowercase().contains(q)
                val matchIng = r.ingredients.any { it.name.lowercase().contains(q) }
                if (!matchTitle && !matchIng) return@filter false
            }
            true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = contentPadding.calculateBottomPadding())
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Rounded.Eco,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = if (onlyFavorites) "Preferite" else "Foglia",
                    style = MaterialTheme.typography.headlineMedium
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { showBackupMenu = true }) {
                        Icon(Icons.Rounded.Download, contentDescription = "Backup locale")
                    }
                    DropdownMenu(expanded = showBackupMenu, onDismissRequest = { showBackupMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Esporta backup JSON") },
                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                            onClick = {
                                showBackupMenu = false
                                onExportBackup()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Importa backup JSON") },
                            leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                            onClick = {
                                showBackupMenu = false
                                onImportBackup()
                            }
                        )
                    }
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Cambia tema"
                    )
                }
            }
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("Cerca ricetta o ingrediente…") },
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            )
        )

        Spacer(Modifier.height(10.dp))

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "all" to "Tutte",
                "fast" to "≤ 20 min",
                "Primi" to "Primi",
                "Secondi" to "Secondi",
                "Dolci" to "Dolci"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = selectedFilter == key,
                    onClick = { selectedFilter = key },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        // Active Timer Banner (isolated recomposition)
        ActiveTimerMiniBanner(timersFlow = timersFlow, onOpenTimers = onOpenTimers)

        // Recipe List
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            "Nessuna ricetta trovata.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(filtered, key = { it.id }) { recipe ->
                RecipeRowCard(
                    recipe = recipe,
                    isDark = isDark,
                    onClick = { onOpenRecipe(recipe.id) }
                )
            }
        }
    }
}

@Composable
private fun RecipeRowCard(
    recipe: Recipe,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (recipe.photo != null) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    RecipePhotoImage(
                        photoRef = recipe.photo,
                        contentDescription = recipe.title,
                        reqSizePx = 220,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        color = Color(0xD616241B),
                        contentColor = Color(0xFFF8FAF5),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                    ) {
                        Text(
                            "${recipe.timeMin}'",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(64.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            recipe.timeMin.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "min",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    recipe.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(categoryColor(recipe.category, isDark))
                    )
                    Text(
                        "${recipe.category} · ${recipe.ingredients.size} ingr. · ${recipe.steps.size} passi",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (recipe.favorite) {
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = "Preferita",
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TimersScreen(
    timersFlow: StateFlow<List<ActiveTimer>>,
    contentPadding: PaddingValues,
    onStartQuick: (Int) -> Unit,
    onToggle: (String) -> Unit,
    onAddMinute: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    val timers by timersFlow.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = contentPadding.calculateBottomPadding())
    ) {
        Text(
            "Timer in cucina",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(180 to "+ 3 min", 300 to "+ 5 min", 600 to "+ 10 min", 900 to "+ 15 min").forEach { (sec, label) ->
                FilterChip(
                    selected = false,
                    onClick = { onStartQuick(sec) },
                    label = { Text(label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (timers.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            "Nessun timer attivo.\nAvviane uno qui sopra o dai passaggi di una ricetta.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(timers, key = { it.id }) { t ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = if (t.finished) "00:00" else formatClock(t.remainingSec),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = if (t.finished) "Scaduto!" else t.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { onToggle(t.id) },
                                enabled = !t.finished,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(if (t.running) "Pausa" else "Riprendi")
                            }
                            FilledTonalButton(
                                onClick = { onAddMinute(t.id) },
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("+1m") }
                            FilledTonalButton(
                                onClick = { onRemove(t.id) },
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Chiudi") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeDetailScreen(
    recipe: Recipe,
    isDark: Boolean,
    currentServings: Int,
    checkedIndices: Set<Int>,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenEdit: () -> Unit,
    onPickPhoto: () -> Unit,
    onEditRecipeNote: () -> Unit,
    onEditStepNote: (Int) -> Unit,
    onAdjustServings: (Int) -> Unit,
    onToggleIngredient: (Int) -> Unit,
    onStartTimer: (Int, String) -> Unit,
    onStartCook: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)

    Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                }
                Row {
                    IconButton(onClick = onOpenEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifica rapida")
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            if (recipe.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "Preferita",
                            tint = if (recipe.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                // Hero Photo Slot or Quiet Add Photo Bar
                if (recipe.photo != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(196.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        RecipePhotoImage(
                            photoRef = recipe.photo,
                            contentDescription = recipe.title,
                            reqSizePx = 1000,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            onClick = onPickPhoto,
                            color = Color(0xCC16241B),
                            contentColor = Color(0xFFF8FAF5),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("Cambia foto", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Surface(
                        onClick = onPickPhoto,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Text("Aggiungi una foto del piatto", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("+ Galleria", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Text(recipe.title, style = MaterialTheme.typography.headlineMedium)

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${recipe.timeMin} min · ${recipe.category}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(2.dp)
                    ) {
                        IconButton(onClick = { onAdjustServings(-1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Riduci porzioni")
                        }
                        Text(
                            "$currentServings porz.",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        IconButton(onClick = { onAdjustServings(1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Aumenta porzioni")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Recipe-level Personal Note (Warm Amber Margin Note)
                if (recipe.note.isNotBlank()) {
                    PersonalNoteSurface(
                        text = recipe.note,
                        isDark = isDark,
                        onClick = onEditRecipeNote
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onEditRecipeNote)
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isDark) Color(0xFFE9B95E) else Color(0xFF9C6B14)
                        )
                        Text(
                            "Aggiungi un appunto per il te del futuro",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                // Ingredients Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ingredienti", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${checkedIndices.size}/${recipe.ingredients.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                recipe.ingredients.forEachIndexed { idx, ing ->
                    val isChecked = idx in checkedIndices
                    val qty = listOf(formatScaledAmount(ing.amount, factor), ing.unit)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleIngredient(idx)
                            }
                            .padding(vertical = 12.dp)
                            .alpha(if (isChecked) 0.45f else 1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isChecked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isChecked) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            qty,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(80.dp)
                        )
                        Text(
                            ing.name,
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Spacer(Modifier.height(24.dp))

                // Steps Preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Preparazione", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${recipe.steps.size} passi",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))

                recipe.steps.forEachIndexed { idx, st ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("${idx + 1}", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    st.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onEditStepNote(idx) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Lightbulb,
                                        contentDescription = "Appunto sul passo",
                                        tint = if (st.note.isNotBlank()) {
                                            if (isDark) Color(0xFFE9B95E) else Color(0xFF9C6B14)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                        },
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            if (st.note.isNotBlank()) {
                                PersonalNoteSurface(
                                    text = st.note,
                                    isDark = isDark,
                                    compact = true,
                                    onClick = { onEditStepNote(idx) }
                                )
                            }
                            if (st.durationSec != null) {
                                Surface(
                                    onClick = { onStartTimer(st.durationSec, "Passo ${idx + 1} · ${recipe.title.substringBefore(" ")}") },
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    shape = CircleShape
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Text("Timer ${st.durationSec / 60} min", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(104.dp))
            }
        }

        // Sticky Primary Cook CTA
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Button(
                onClick = onStartCook,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(56.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Inizia a cucinare", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookModeScreen(
    recipe: Recipe,
    isDark: Boolean,
    initialStep: Int,
    currentServings: Int,
    checkedIndices: Set<Int>,
    timersFlow: StateFlow<List<ActiveTimer>>,
    onClose: () -> Unit,
    onToggleIngredient: (Int) -> Unit,
    onStartTimer: (Int, String) -> Unit,
    onToggleTimer: (String) -> Unit,
    onAddMinuteTimer: (String) -> Unit,
    onRemoveTimer: (String) -> Unit,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Cook Bar + Calibrated Step-Tick Rail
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

        // Step Tick Rail (spring-animated height & color)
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

        // Floating Active Timers Dock (isolated recomposition)
        CookTimersDock(
            timersFlow = timersFlow,
            onToggleTimer = onToggleTimer,
            onAddMinuteTimer = onAddMinuteTimer,
            onRemoveTimer = onRemoveTimer
        )

        // Swipeable Step Stage (HorizontalPager)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { pageIdx ->
            val step = recipe.steps[pageIdx]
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

                // Personal Step Note Callout (Warm Amber Tip)
                if (step.note.isNotBlank()) {
                    Spacer(Modifier.height(18.dp))
                    PersonalNoteSurface(
                        text = step.note,
                        isDark = isDark,
                        onClick = { onEditStepNote(pageIdx) }
                    )
                }

                // Contextual Step Ingredients
                if (step.ingIndices.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        step.ingIndices.forEach { ingIdx ->
                            val ing = recipe.ingredients.getOrNull(ingIdx) ?: return@forEach
                            val isChecked = ingIdx in checkedIndices
                            val qty = listOf(formatScaledAmount(ing.amount, factor), ing.unit)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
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

                // Oversized Inline Timer Button
                if (step.durationSec != null) {
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartTimer(step.durationSec, "Passo ${pageIdx + 1} · ${recipe.title.substringBefore(" ")}")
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
                            "Avvia timer ${step.durationSec / 60} min",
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
private fun CookTimersDock(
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

@Composable
private fun PersonalNoteSurface(
    text: String,
    isDark: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (isDark) Color(0xFF282217) else Color(0xFFFAF2DF)
    val fg = if (isDark) Color(0xFFF3DFB8) else Color(0xFF47320C)
    val iconTint = if (isDark) Color(0xFFE9B95E) else Color(0xFF9C6B14)

    Surface(
        onClick = onClick,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 12.dp else 14.dp,
                vertical = if (compact) 10.dp else 12.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Rounded.Lightbulb,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(if (compact) 16.dp else 18.dp)
                    .padding(top = 1.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium
                ),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RecipePhotoImage(
    photoRef: String,
    contentDescription: String,
    reqSizePx: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = photoRef) {
        value = FogliaRepository.loadPhotoBitmap(context, photoRef, reqSizePx)
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}
