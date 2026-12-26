package io.github.adrianss31.foglia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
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
import io.github.adrianss31.foglia.data.matchesRecipeSearch
import io.github.adrianss31.foglia.data.recipeHasNormalizedTag
import io.github.adrianss31.foglia.data.sortRecipesByName
import io.github.adrianss31.foglia.ui.theme.categoryColor
import kotlinx.coroutines.flow.StateFlow

@Composable
fun LibraryScreen(
    recipes: List<Recipe>,
    timersFlow: StateFlow<List<ActiveTimer>>,
    onlyFavorites: Boolean,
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
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onResetToSampleRecipes: () -> Unit = {},
    onOpenImportAi: () -> Unit,
    onOpenTonight: () -> Unit,
    onOpenTimers: () -> Unit,
    onToggleArchive: (String) -> Unit = {},
    onOpenRecipe: (String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf("all") }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    val viewingArchive = showArchived && !onlyFavorites
    val archivedCount = remember(recipes) { recipes.count { it.archived } }
    val scopedRecipes = remember(recipes, viewingArchive) {
        if (viewingArchive) recipes.filter { it.archived } else recipes.filter { !it.archived }
    }

    val availableTags = remember(scopedRecipes) {
        collectNormalizedLibraryTags(scopedRecipes)
    }

    val visibleCategories = remember(scopedRecipes) {
        val core = listOf("Primi", "Secondi", "Dolci")
        val usedExtra = scopedRecipes.map { it.category }.distinct().filter { it !in core && it in ALL_CATEGORIES }
        core + usedExtra
    }

    LaunchedEffect(visibleCategories, selectedFilter) {
        if (selectedFilter in ALL_CATEGORIES && selectedFilter !in visibleCategories) {
            selectedFilter = "all"
        }
    }
    LaunchedEffect(availableTags, selectedTag) {
        val tag = selectedTag
        if (tag != null && availableTags.none { it.first == tag }) {
            selectedTag = null
        }
    }

    val effectiveFilter = if (selectedFilter in ALL_CATEGORIES && selectedFilter !in visibleCategories) "all" else selectedFilter
    val effectiveTag = selectedTag?.takeIf { tag -> availableTags.any { it.first == tag } }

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
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = contentPadding.calculateBottomPadding())
    ) {
        // Top App Bar (cleaner hierarchy: Tonight + Grid + Sort + Overflow)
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
                if (recipes.isNotEmpty()) {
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
                                    showArchived = !showArchived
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

        // Empty Library State
        if (recipes.isEmpty() && !onlyFavorites) {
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
                    TextButton(onClick = { showArchived = false }) {
                        Text("Torna alla libreria")
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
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
                val hasAnyFavorites = remember(recipes) { recipes.any { it.favorite } }
                val emptyMessage = when {
                    onlyFavorites && !hasAnyFavorites -> "Nessuna ricetta preferita."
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
                    RecipeGridCard(
                        recipe = recipe,
                        isDark = isDark,
                        onClick = { onOpenRecipe(recipe.id) }
                    )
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
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RecipeRowCard(
                            recipe = recipe,
                            isDark = isDark,
                            onClick = { onOpenRecipe(recipe.id) }
                        )
                        if (viewingArchive) {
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

@Composable
fun RecipeRowCard(
    recipe: Recipe,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val lastCooked = remember(recipe.lastCookedAt) { formatLastCookedDate(recipe.lastCookedAt) }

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
fun RecipeGridCard(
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
