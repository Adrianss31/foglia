package io.github.adrianss31.foglia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.adrianss31.foglia.data.ALL_CATEGORIES
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.LibrarySortOrder
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.collectNormalizedLibraryTags
import io.github.adrianss31.foglia.data.computeHiddenSelectedCount
import io.github.adrianss31.foglia.data.matchesRecipeSearch
import io.github.adrianss31.foglia.data.recipeHasNormalizedTag
import io.github.adrianss31.foglia.data.sortRecipesByName
import io.github.adrianss31.foglia.data.toggleSelectAllFiltered
import io.github.adrianss31.foglia.ui.theme.categoryColor
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    recipes: List<Recipe>,
    recipesLoaded: Boolean = true,
    timersFlow: StateFlow<List<ActiveTimer>>,
    onlyFavorites: Boolean,
    showArchived: Boolean = false,
    onShowArchivedChange: (Boolean) -> Unit = {},
    onOpenArchiveFromFavorites: () -> Unit = {},
    isDark: Boolean,
    gridMode: Boolean,
    sortOrder: LibrarySortOrder,
    repeatTimerAlert: Boolean = true,
    storageError: String? = null,
    listState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues,
    onToggleTheme: () -> Unit,
    onToggleRepeatTimerAlert: () -> Unit = {},
    onToggleGridMode: () -> Unit,
    onChangeSortOrder: (LibrarySortOrder) -> Unit,
    onOpenKitchenStats: () -> Unit = {},
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onResetToSampleRecipes: () -> Unit = {},
    onOpenImportAi: () -> Unit,
    onOpenTonight: () -> Unit,
    onOpenTimers: () -> Unit,
    onToggleArchive: (String) -> Unit = {},
    onBatchSetArchived: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onBatchSetFavorite: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onBatchAddToShopping: (Set<String>) -> Unit = {},
    onBatchDelete: (Set<String>) -> Unit = {},
    onOpenRecipe: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf("all") }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIdsList by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val selectedIds = remember(selectedIdsList) { selectedIdsList.toSet() }
    fun setSelectedIds(next: Set<String>) {
        selectedIdsList = next.toList()
    }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val selectionMode = selectedIds.isNotEmpty()
    val viewingArchive = showArchived && !onlyFavorites
    val archivedCount = remember(recipes) { recipes.count { it.archived } }
    val activeCount = remember(recipes) { recipes.count { !it.archived } }
    val scopedRecipes = remember(recipes, viewingArchive) {
        if (viewingArchive) recipes.filter { it.archived } else recipes.filter { !it.archived }
    }

    LaunchedEffect(recipesLoaded, scopedRecipes, onlyFavorites, viewingArchive) {
        if (!recipesLoaded) return@LaunchedEffect
        if (selectedIds.isNotEmpty()) {
            val validIds = scopedRecipes.mapTo(HashSet()) { it.id }
            val next = selectedIds.intersect(validIds)
            if (next != selectedIds) setSelectedIds(next)
        }
    }

    BackHandler(enabled = selectionMode) {
        setSelectedIds(emptySet())
    }

    val availableTags = remember(scopedRecipes) {
        collectNormalizedLibraryTags(scopedRecipes)
    }

    val visibleCategories = remember(scopedRecipes) {
        val core = listOf("Primi", "Secondi", "Dolci")
        val usedExtra = scopedRecipes.map { it.category }.distinct().filter { it !in core && it in ALL_CATEGORIES }
        core + usedExtra
    }

    LaunchedEffect(recipesLoaded, visibleCategories, selectedFilter) {
        if (!recipesLoaded) return@LaunchedEffect
        if (selectedFilter in ALL_CATEGORIES && selectedFilter !in visibleCategories) {
            selectedFilter = "all"
        }
    }
    LaunchedEffect(recipesLoaded, availableTags, selectedTag) {
        if (!recipesLoaded) return@LaunchedEffect
        val tag = selectedTag
        if (tag != null && availableTags.none { it.first == tag }) {
            selectedTag = null
        }
    }

    val effectiveFilter = if (recipesLoaded && selectedFilter in ALL_CATEGORIES && selectedFilter !in visibleCategories) "all" else selectedFilter
    val effectiveTag = if (recipesLoaded) selectedTag?.takeIf { tag -> availableTags.any { it.first == tag } } else selectedTag

    var filtersInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(searchQuery, effectiveFilter, effectiveTag, onlyFavorites, sortOrder) {
        if (!filtersInitialized) {
            filtersInitialized = true
        } else {
            listState.scrollToItem(0)
            gridState.scrollToItem(0)
        }
    }

    val hasActiveFilters = effectiveFilter != "all" || effectiveTag != null || searchQuery.isNotBlank()

    val filtered = remember(scopedRecipes, searchQuery, effectiveFilter, effectiveTag, onlyFavorites, sortOrder) {
        val base = scopedRecipes.filter { r ->
            if (onlyFavorites && !r.favorite) return@filter false
            if (effectiveFilter == "fast" && r.timeMin > 20) return@filter false
            if (effectiveFilter in ALL_CATEGORIES && r.category != effectiveFilter) return@filter false
            if (effectiveTag != null && !recipeHasNormalizedTag(r, effectiveTag)) return@filter false
            if (searchQuery.isNotBlank() && !matchesRecipeSearch(r, searchQuery)) return@filter false
            true
        }
        when (sortOrder) {
            LibrarySortOrder.RECENT -> base.sortedByDescending { it.createdAt }
            LibrarySortOrder.NAME -> sortRecipesByName(base)
            LibrarySortOrder.TIME -> base.sortedBy { it.timeMin }
            LibrarySortOrder.LAST_COOKED -> base.sortedWith(
                compareByDescending<Recipe> { it.lastCookedAt ?: Long.MIN_VALUE }
                    .thenByDescending { it.createdAt }
            )
            LibrarySortOrder.MOST_COOKED -> base.sortedWith(
                compareByDescending<Recipe> { it.cookedCount }
                    .thenByDescending { it.lastCookedAt ?: Long.MIN_VALUE }
                    .thenByDescending { it.createdAt }
            )
        }
    }

    val filteredIdSet = remember(filtered) { filtered.mapTo(HashSet()) { it.id } }
    val hiddenSelectedCount = remember(selectedIds, filteredIdSet) {
        computeHiddenSelectedCount(selectedIds, filteredIdSet)
    }

    if (showBatchDeleteConfirm && selectedIds.isNotEmpty()) {
        val count = selectedIds.size
        val confirmBody = if (hiddenSelectedCount > 0) {
            "Include $hiddenSelectedCount ${if (hiddenSelectedCount == 1) "ricetta non visibile" else "ricette non visibili"} col filtro attivo. Potrai annullare subito dalla barra in basso."
        } else {
            "Potrai annullare subito dalla barra in basso."
        }
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text(if (count == 1) "Eliminare 1 ricetta?" else "Eliminare $count ricette?") },
            text = { Text(confirmBody) },
            confirmButton = {
                Button(onClick = {
                    val toDelete = selectedIds
                    showBatchDeleteConfirm = false
                    setSelectedIds(emptySet())
                    onBatchDelete(toDelete)
                }) {
                    Text("Elimina")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("Annulla")
                }
            }
        )
    }

    fun toggleSelection(recipeId: String) {
        setSelectedIds(if (recipeId in selectedIds) selectedIds - recipeId else selectedIds + recipeId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = contentPadding.calculateBottomPadding())
    ) {
        // Top App Bar (or Contextual Multi-Select Bar)
        if (selectionMode) {
            val selectedRecipes = remember(scopedRecipes, selectedIds) {
                scopedRecipes.filter { it.id in selectedIds }
            }
            val anyNotFavorite = selectedRecipes.any { !it.favorite }
            val allFilteredSelected = filtered.isNotEmpty() && filtered.all { it.id in selectedIds }

            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { setSelectedIds(emptySet()) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Chiudi selezione")
                        }
                        Column {
                            Text(
                                text = "${selectedIds.size}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (hiddenSelectedCount > 0) {
                                Text(
                                    text = "$hiddenSelectedCount fuori filtro",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            setSelectedIds(toggleSelectAllFiltered(selectedIds, filteredIdSet))
                        }) {
                            Icon(
                                Icons.Rounded.SelectAll,
                                contentDescription = if (allFilteredSelected) "Deseleziona visibili" else "Seleziona visibili"
                            )
                        }
                        IconButton(onClick = {
                            val ids = selectedIds
                            setSelectedIds(emptySet())
                            onBatchSetFavorite(ids, anyNotFavorite)
                        }) {
                            Icon(
                                if (anyNotFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = if (anyNotFavorite) "Aggiungi alle preferite" else "Rimuovi dalle preferite"
                            )
                        }
                        IconButton(onClick = {
                            val ids = selectedIds
                            setSelectedIds(emptySet())
                            onBatchAddToShopping(ids)
                        }) {
                            Icon(Icons.Rounded.AddShoppingCart, contentDescription = "Aggiungi alla lista spesa")
                        }
                        IconButton(onClick = {
                            val ids = selectedIds
                            setSelectedIds(emptySet())
                            onBatchSetArchived(ids, !viewingArchive)
                        }) {
                            Icon(
                                if (viewingArchive) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                contentDescription = if (viewingArchive) "Ripristina dall'archivio" else "Archivia selezionate"
                            )
                        }
                        IconButton(onClick = { showBatchDeleteConfirm = true }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina selezionate")
                        }
                    }
                }
            }
        } else {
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
                        text = when {
                            onlyFavorites -> "Preferite"
                            viewingArchive -> "Archivio"
                            else -> "Foglia"
                        },
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activeCount > 0) {
                        IconButton(onClick = onOpenTonight) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = "Cosa cucino stasera?",
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    IconButton(onClick = onToggleGridMode) {
                        Icon(
                            if (gridMode) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                            contentDescription = if (gridMode) "Vista lista" else "Vista griglia"
                        )
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Ordina ricette")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            LibrarySortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    trailingIcon = {
                                        if (order == sortOrder) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        onChangeSortOrder(order)
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Impostazioni e backup")
                        }
                        DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("La tua cucina") },
                                leadingIcon = { Icon(Icons.Rounded.BarChart, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenKitchenStats()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isDark) "Tema chiaro" else "Tema scuro") },
                                leadingIcon = {
                                    Icon(
                                        if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleTheme()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (repeatTimerAlert) "Avviso timer: ripetuto" else "Avviso timer: singolo") },
                                leadingIcon = {
                                    Icon(
                                        if (repeatTimerAlert) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleRepeatTimerAlert()
                                }
                            )
                            if (!onlyFavorites && (archivedCount > 0 || showArchived)) {
                                DropdownMenuItem(
                                    text = { Text(if (showArchived) "Torna alla libreria" else "Archivio ($archivedCount)") },
                                    leadingIcon = {
                                        Icon(
                                            if (showArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onShowArchivedChange(!showArchived)
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Esporta backup JSON") },
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onExportBackup()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Importa backup JSON") },
                                leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onImportBackup()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Storage Recovery State (never silently overwrite user library with sample recipes)
        if (storageError != null && recipes.isEmpty()) {
            ActiveTimerMiniBanner(timersFlow = timersFlow, onOpenTimers = onOpenTimers)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "Problema nel caricamento della libreria",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    storageError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onImportBackup,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ripristina backup JSON", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onResetToSampleRecipes,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Carica ricette di esempio")
                }
            }
            return
        }

        // Empty Library State (only once initial load has finished, avoiding flash)
        if (recipesLoaded && recipes.isEmpty() && !onlyFavorites) {
            ActiveTimerMiniBanner(timersFlow = timersFlow, onOpenTimers = onOpenTimers)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Rounded.Eco,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "La tua libreria è vuota",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Incolla una ricetta da Gemini, ChatGPT o Claude oppure ripristina un backup JSON.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onOpenImportAi,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Incolla da AI", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onImportBackup,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Importa backup JSON")
                }
            }
            return
        }

        // Search Bar with clear button
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancella ricerca")
                    }
                }
            },
            placeholder = { Text("Cerca ricetta, ingrediente o tag…") },
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            )
        )

        Spacer(Modifier.height(10.dp))

        // Row 1: Category & Time Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val primaryFilters = buildList {
                add("all" to "Tutte")
                add("fast" to "≤ 20 min")
                visibleCategories.forEach { add(it to it) }
            }
            primaryFilters.forEach { (key, label) ->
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

        // Row 2: Tag Filter Chips (separated cleanly from categories, combinable)
        if (availableTags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                availableTags.forEach { (tagKey, tagLabel) ->
                    FilterChip(
                        selected = selectedTag == tagKey,
                        onClick = {
                            selectedTag = if (selectedTag == tagKey) null else tagKey
                        },
                        label = { Text("#$tagLabel", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    )
                }
            }
        }

        // Subtle sort + count + reset row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${filtered.size} ${if (filtered.size == 1) "ricetta" else "ricette"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasActiveFilters) {
                    TextButton(
                        onClick = {
                            selectedFilter = "all"
                            selectedTag = null
                            searchQuery = ""
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text("Resetta filtri", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Text(
                "Ordine: ${sortOrder.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        ActiveTimerMiniBanner(timersFlow = timersFlow, onOpenTimers = onOpenTimers)

        if (viewingArchive) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Ricette archiviate ($archivedCount)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { onShowArchivedChange(false) }) {
                        Text("Torna alla libreria")
                    }
                }
            }
        }

        if (!recipesLoaded && filtered.isEmpty()) {
            Spacer(Modifier.weight(1f))
        } else if (filtered.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(34.dp)
                )
                val hasAnyActiveFavorites = remember(recipes) { recipes.any { it.favorite && !it.archived } }
                val archivedFavCount = remember(recipes) { recipes.count { it.favorite && it.archived } }
                val emptyMessage = when {
                    onlyFavorites && !hasAnyActiveFavorites && archivedFavCount > 0 ->
                        if (archivedFavCount == 1) "Hai 1 preferita in Archivio." else "Hai $archivedFavCount preferite in Archivio."
                    onlyFavorites && !hasAnyActiveFavorites -> "Nessuna ricetta preferita."
                    onlyFavorites && hasActiveFilters -> "Nessuna preferita corrisponde ai filtri attivi."
                    hasActiveFilters -> "Nessuna ricetta corrisponde ai filtri attivi."
                    else -> "Nessuna ricetta trovata."
                }
                Text(
                    emptyMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (onlyFavorites && !hasAnyActiveFavorites && archivedFavCount > 0) {
                    OutlinedButton(
                        onClick = onOpenArchiveFromFavorites,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Apri Archivio")
                    }
                }
            }
        } else if (gridMode) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 160.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { recipe ->
                    val isSelected = recipe.id in selectedIds
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RecipeGridCard(
                            recipe = recipe,
                            isDark = isDark,
                            selected = isSelected,
                            onClick = {
                                if (selectionMode) toggleSelection(recipe.id) else onOpenRecipe(recipe.id)
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                toggleSelection(recipe.id)
                            }
                        )
                        if (viewingArchive && !selectionMode) {
                            OutlinedButton(
                                onClick = { onToggleArchive(recipe.id) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Unarchive, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Ripristina", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { recipe ->
                    val isSelected = recipe.id in selectedIds
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RecipeRowCard(
                            recipe = recipe,
                            isDark = isDark,
                            selected = isSelected,
                            onClick = {
                                if (selectionMode) toggleSelection(recipe.id) else onOpenRecipe(recipe.id)
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                toggleSelection(recipe.id)
                            }
                        )
                        if (viewingArchive && !selectionMode) {
                            OutlinedButton(
                                onClick = { onToggleArchive(recipe.id) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ripristina in libreria")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecipeRowCard(
    recipe: Recipe,
    isDark: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val lastCooked = remember(recipe.lastCookedAt) { formatLastCookedDate(recipe.lastCookedAt) }

    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { this.selected = selected }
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

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (lastCooked != null || recipe.tags.isNotEmpty()) {
                    val subParts = buildList {
                        if (lastCooked != null) add("Cucinata il $lastCooked")
                        if (recipe.tags.isNotEmpty()) add(recipe.tags.take(2).joinToString(" ") { "#$it" })
                    }.joinToString(" · ")
                    Text(
                        subParts,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (selected) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    modifier = Modifier.size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, contentDescription = "Selezionata", modifier = Modifier.size(14.dp))
                    }
                }
            } else if (recipe.favorite) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecipeGridCard(
    recipe: Recipe,
    isDark: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { this.selected = selected }
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                if (recipe.photo != null) {
                    RecipePhotoImage(
                        photoRef = recipe.photo,
                        contentDescription = recipe.title,
                        reqSizePx = 360,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            recipe.timeMin.toString(),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "min",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (recipe.photo != null) {
                    Surface(
                        color = Color(0xD616241B),
                        contentColor = Color(0xFFF8FAF5),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            "${recipe.timeMin}'",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (selected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selezionata", modifier = Modifier.size(15.dp))
                        }
                    }
                }
                if (recipe.favorite) {
                    Surface(
                        color = Color(0xCC16241B),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = "Preferita",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(4.dp).size(15.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    recipe.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(categoryColor(recipe.category, isDark))
                    )
                    Text(
                        "${recipe.category} · ${recipe.ingredients.size} ingr.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
