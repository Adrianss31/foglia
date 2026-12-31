package io.github.adrianss31.foglia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.adrianss31.foglia.data.ALL_CATEGORIES
import io.github.adrianss31.foglia.data.AiRefinePreset
import io.github.adrianss31.foglia.data.LLM_PRESET_RISOTTO
import io.github.adrianss31.foglia.data.MAX_SERVINGS
import io.github.adrianss31.foglia.data.RECIPE_SOURCES
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.ShoppingItem
import io.github.adrianss31.foglia.data.buildAiRefinePrompt
import io.github.adrianss31.foglia.data.buildPromptTemplate
import io.github.adrianss31.foglia.data.computeAddToShoppingPreselection
import io.github.adrianss31.foglia.data.computeKitchenStats
import io.github.adrianss31.foglia.data.diagnoseLLMRecipeFailure
import io.github.adrianss31.foglia.data.findDuplicateRecipeByTitle
import io.github.adrianss31.foglia.data.formatExactIngredientLine
import io.github.adrianss31.foglia.data.formatIngredientQuantity
import io.github.adrianss31.foglia.data.mergeReplacementRecipe
import io.github.adrianss31.foglia.data.parseIngredientLine
import io.github.adrianss31.foglia.data.parseIngredientLines
import io.github.adrianss31.foglia.data.parseLLMRecipeDetailed
import io.github.adrianss31.foglia.data.parseStepLine
import io.github.adrianss31.foglia.data.rebuildStepsPreservingNotes
import io.github.adrianss31.foglia.data.suggestRecipesForTonight
import io.github.adrianss31.foglia.data.toFogliaMarkdown

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportAiSheet(
    initialText: String,
    existingRecipes: List<Recipe> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (Recipe, Boolean) -> Unit,
    onOpenExisting: (Recipe) -> Unit = {},
    onReplaceExisting: (Recipe, Boolean) -> Unit = { recipe, goCook -> onSave(recipe, goCook) },
    onPromptCopied: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Incolla, 1 = Prompt, 2 = Manuale
    var rawText by rememberSaveable(initialText) { mutableStateOf(initialText) }
    var promptSystemMode by rememberSaveable { mutableStateOf(false) }

    val parsedResult = remember(rawText) { parseLLMRecipeDetailed(rawText) }
    val parsed = parsedResult?.recipe

    var importSource by rememberSaveable { mutableStateOf("Da Gemini") }
    var importCategoryOverride by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(parsed?.category) {
        if (importCategoryOverride == null || parsed?.category != null) {
            importCategoryOverride = parsed?.category
        }
    }

    // Manual creation state (Tab 2)
    var manualTitle by rememberSaveable { mutableStateOf("") }
    var manualTime by rememberSaveable { mutableStateOf("20") }
    var manualServings by rememberSaveable { mutableStateOf("2") }
    var manualCategory by rememberSaveable { mutableStateOf("Primi") }
    var manualTags by rememberSaveable { mutableStateOf("") }
    var manualIngs by rememberSaveable { mutableStateOf("") }
    var manualSteps by rememberSaveable { mutableStateOf("") }

    var pendingDuplicate by remember { mutableStateOf<Pair<Recipe, Boolean>?>(null) }
    var duplicateMatch by remember { mutableStateOf<Recipe?>(null) }

    fun submitRecipe(candidate: Recipe, goCook: Boolean) {
        val existing = findDuplicateRecipeByTitle(existingRecipes, candidate.title)
        if (existing == null) {
            onSave(candidate, goCook)
        } else {
            duplicateMatch = existing
            pendingDuplicate = candidate to goCook
        }
    }

    val manualParsedIngs = remember(manualIngs) { parseIngredientLines(manualIngs) }

    fun buildManualRecipe(): Recipe? {
        val cleanTitle = manualTitle.trim()
        val parsedIngs = manualParsedIngs.ingredients
        val parsedSteps = manualSteps.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { parseStepLine(it, parsedIngs) }
        if (cleanTitle.isEmpty() || parsedIngs.isEmpty() || parsedSteps.isEmpty()) return null
        val tags = manualTags.split(",", ";", "#").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        return Recipe(
            id = "manual_${System.currentTimeMillis()}",
            title = cleanTitle,
            category = manualCategory,
            source = "Personale",
            timeMin = manualTime.toIntOrNull()?.coerceIn(1, 480) ?: 20,
            baseServings = manualServings.toIntOrNull()?.coerceIn(1, MAX_SERVINGS) ?: 2,
            ingredients = parsedIngs,
            steps = parsedSteps,
            tags = tags,
            createdAt = System.currentTimeMillis()
        )
    }

    val dupCandidate = pendingDuplicate
    val dupExisting = duplicateMatch
    if (dupCandidate != null && dupExisting != null) {
        AlertDialog(
            onDismissRequest = {
                pendingDuplicate = null
                duplicateMatch = null
            },
            title = { Text("Ricetta già presente") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Esiste già \"${dupExisting.title}\" nella tua libreria. Scegli se aprire quella esistente, sostituirla (mantenendo foto, note generali e sui passi, preferito, tag, fonte e statistiche) oppure salvare una nuova copia."
                    )
                    FilledTonalButton(
                        onClick = {
                            pendingDuplicate = null
                            duplicateMatch = null
                            onOpenExisting(dupExisting)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Apri esistente", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            val (cand, goCook) = dupCandidate
                            pendingDuplicate = null
                            duplicateMatch = null
                            onReplaceExisting(mergeReplacementRecipe(dupExisting, cand), goCook)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Sostituisci esistente", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            val (cand, goCook) = dupCandidate
                            pendingDuplicate = null
                            duplicateMatch = null
                            onSave(cand, goCook)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Salva comunque come copia")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDuplicate = null
                        duplicateMatch = null
                    }
                ) {
                    Text("Annulla")
                }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Nuova ricetta", style = MaterialTheme.typography.titleLarge)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 3)
                ) { Text("Incolla AI") }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 3)
                ) { Text("Prompt") }
                SegmentedButton(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, 3)
                ) { Text("Manuale") }
            }

            when (selectedTab) {
                0 -> {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 136.dp, max = 210.dp),
                        placeholder = {
                            Text("Incolla qui la ricetta da Gemini, ChatGPT o Claude. Riconosce dosi, q.b., frazioni, intervalli e [timer: X min]…")
                        },
                        shape = RoundedCornerShape(16.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                clipboard.getText()?.text?.let { rawText = it }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Incolla appunti")
                        }
                        OutlinedButton(
                            onClick = { rawText = LLM_PRESET_RISOTTO },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Prova esempio")
                        }
                    }

                    if (parsedResult != null && parsed != null) {
                        val timersCount = parsed.steps.sumOf { it.allDurationsSec.size }
                        val effectiveCategory = importCategoryOverride ?: parsed.category
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(parsed.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${parsed.ingredients.size} ingredienti · ${parsed.steps.size} passi · $timersCount timer · ${parsed.baseServings} porz. · ${parsed.timeMin} min",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                if (parsedResult.ignoredSubheaders.isNotEmpty()) {
                                    Text(
                                        "Sezioni escluse dagli ingredienti (${parsedResult.ignoredSubheaders.size}): ${parsedResult.ignoredSubheaders.take(3).joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                                if (parsedResult.unrecognizedIngredients.isNotEmpty()) {
                                    Text(
                                        "Senza quantità (${parsedResult.unrecognizedIngredients.size}): ${parsedResult.unrecognizedIngredients.take(2).joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }

                        // Editable source & category chips right before saving
                        Text("Fonte", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RECIPE_SOURCES.forEach { src ->
                                FilterChip(
                                    selected = importSource == src,
                                    onClick = { importSource = src },
                                    label = { Text(src) }
                                )
                            }
                        }

                        Text("Categoria", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ALL_CATEGORIES.forEach { cat ->
                                FilterChip(
                                    selected = effectiveCategory == cat,
                                    onClick = { importCategoryOverride = cat },
                                    label = { Text(cat) }
                                )
                            }
                        }
                    } else if (rawText.isNotBlank()) {
                        val failureReason = remember(rawText) { diagnoseLLMRecipeFailure(rawText) }
                        if (failureReason != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = failureReason,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                parsed?.let {
                                    submitRecipe(
                                        it.copy(
                                            source = importSource,
                                            category = importCategoryOverride ?: it.category
                                        ),
                                        false
                                    )
                                }
                            },
                            enabled = parsed != null,
                            modifier = Modifier.weight(1f).height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Salva", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                parsed?.let {
                                    submitRecipe(
                                        it.copy(
                                            source = importSource,
                                            category = importCategoryOverride ?: it.category
                                        ),
                                        true
                                    )
                                }
                            },
                            enabled = parsed != null,
                            modifier = Modifier.weight(1.25f).height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Salva e cucina", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                1 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !promptSystemMode,
                            onClick = { promptSystemMode = false },
                            label = { Text("Formatta fine chat") }
                        )
                        FilterChip(
                            selected = promptSystemMode,
                            onClick = { promptSystemMode = true },
                            label = { Text("Istruzioni fisse (Gem / GPT)") }
                        )
                    }

                    Text(
                        text = if (!promptSystemMode) {
                            "Dopo aver discusso e rifinito la ricetta con l'AI, incolla questo prompt per fargliela riscrivere pronta per Foglia."
                        } else {
                            "Salva queste istruzioni una volta sola in un Gem di Gemini o nelle Custom Instructions di ChatGPT."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val promptText = remember(promptSystemMode) {
                        buildPromptTemplate(promptSystemMode)
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = promptText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }

                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(promptText))
                            onPromptCopied()
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copia prompt per AI", fontWeight = FontWeight.Bold)
                    }
                }

                else -> {
                    // Tab 2: Manual creation from scratch
                    val manualReady = manualTitle.isNotBlank() &&
                        manualParsedIngs.ingredients.isNotEmpty() &&
                        manualSteps.lines().any { it.isNotBlank() }

                    OutlinedTextField(
                        value = manualTitle,
                        onValueChange = { manualTitle = it },
                        label = { Text("Titolo ricetta") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = manualTime,
                            onValueChange = { manualTime = it.filter(Char::isDigit) },
                            label = { Text("Minuti") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = manualServings,
                            onValueChange = { manualServings = it.filter(Char::isDigit) },
                            label = { Text("Porzioni") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ALL_CATEGORIES.forEach { cat ->
                            FilterChip(
                                selected = manualCategory == cat,
                                onClick = { manualCategory = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = manualTags,
                        onValueChange = { manualTags = it },
                        label = { Text("Tag (es. veloce, vegetariano)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = manualIngs,
                        onValueChange = { manualIngs = it },
                        label = { Text("Ingredienti (uno per riga)") },
                        placeholder = { Text("200 g pasta\n2 cucchiai olio extravergine") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (manualParsedIngs.skippedSubheaders.isNotEmpty()) {
                        Text(
                            "Sezioni escluse dagli ingredienti (${manualParsedIngs.skippedSubheaders.size}): ${manualParsedIngs.skippedSubheaders.take(2).joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = manualSteps,
                        onValueChange = { manualSteps = it },
                        label = { Text("Passaggi (uno per riga, usa [timer: X min])") },
                        placeholder = { Text("Porta a bollore l'acqua e cuoci la pasta. [timer: 9 min]") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { buildManualRecipe()?.let { submitRecipe(it, false) } },
                            enabled = manualReady,
                            modifier = Modifier.weight(1f).height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Salva", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { buildManualRecipe()?.let { submitRecipe(it, true) } },
                            enabled = manualReady,
                            modifier = Modifier.weight(1.25f).height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Salva e cucina", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorSheet(
    title: String,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by rememberSaveable(title, initialNote) { mutableStateOf(initialNote) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                placeholder = { Text("Appunto per il te del futuro (es. fiamma bassissima, padella di ferro, meno sale)…") },
                shape = RoundedCornerShape(14.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { onSave("") },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Rimuovi")
                }
                Button(
                    onClick = { onSave(text) },
                    modifier = Modifier.weight(1.3f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Salva nota", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEditSheet(
    recipe: Recipe,
    onDismiss: () -> Unit,
    onSave: (Recipe) -> Unit,
    onDuplicate: (Recipe) -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable(recipe.id) { mutableStateOf(recipe.title) }
    var timeText by rememberSaveable(recipe.id) { mutableStateOf(recipe.timeMin.toString()) }
    var servingsText by rememberSaveable(recipe.id) { mutableStateOf(recipe.baseServings.toString()) }
    var category by rememberSaveable(recipe.id) { mutableStateOf(recipe.category) }
    var source by rememberSaveable(recipe.id) { mutableStateOf(recipe.source) }
    var tagsText by rememberSaveable(recipe.id) { mutableStateOf(recipe.tags.joinToString(", ")) }
    var confirmDelete by rememberSaveable(recipe.id) { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val initialIngText = remember(recipe.id, recipe.ingredients) {
        recipe.ingredients.joinToString("\n") { formatExactIngredientLine(it) }
    }
    var ingText by rememberSaveable(recipe.id) {
        mutableStateOf(initialIngText)
    }
    var stepsText by rememberSaveable(recipe.id) {
        mutableStateOf(
            recipe.steps.joinToString("\n") { st ->
                val timers = st.allDurationsSec.joinToString("") { sec ->
                    val label = if (sec >= 60 && sec % 60 == 0) "${sec / 60} min" else "$sec sec"
                    " [timer: $label]"
                }
                "${st.text}$timers"
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Elimina ricetta?") },
            text = { Text("Vuoi eliminare \"${recipe.title}\"? Potrai comunque annullare subito dopo dalla barra in basso.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    }
                ) {
                    Text("Elimina", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Annulla")
                }
            }
        )
    }

    val parsedIngLinesResult = remember(ingText, initialIngText, recipe.ingredients) {
        if (ingText.trim() == initialIngText.trim()) {
            null
        } else {
            parseIngredientLines(ingText)
        }
    }
    val previewParsedIngs = remember(parsedIngLinesResult, recipe.ingredients) {
        if (parsedIngLinesResult == null) {
            recipe.ingredients
        } else {
            parsedIngLinesResult.ingredients.ifEmpty { recipe.ingredients }
        }
    }
    val skippedIngSubheaders = parsedIngLinesResult?.skippedSubheaders.orEmpty()
    val previewStepLines = remember(stepsText) {
        stepsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
    val previewParsedSteps = remember(previewStepLines, previewParsedIngs, recipe.steps) {
        if (previewStepLines.isEmpty()) recipe.steps
        else rebuildStepsPreservingNotes(recipe.steps, previewStepLines, previewParsedIngs)
    }

    fun validateDraft(): String? {
        val hasValidIngs = parsedIngLinesResult == null || parsedIngLinesResult.ingredients.isNotEmpty()
        val parsedTime = timeText.toIntOrNull()
        val parsedServings = servingsText.toIntOrNull()
        return when {
            title.trim().isEmpty() -> "Inserisci un titolo."
            !hasValidIngs -> "Inserisci almeno un ingrediente valido."
            previewStepLines.isEmpty() -> "Inserisci almeno un passaggio."
            parsedTime == null || parsedTime !in 1..480 -> "Inserisci un tempo valido tra 1 e 480 minuti."
            parsedServings == null || parsedServings !in 1..MAX_SERVINGS -> "Inserisci porzioni valide tra 1 e $MAX_SERVINGS."
            else -> null
        }
    }

    fun buildEditedRecipe(): Recipe {
        val cleanTitle = title.trim().ifEmpty { recipe.title }
        val parsedTags = tagsText.split(",", ";", "#")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        return recipe.copy(
            title = cleanTitle,
            timeMin = timeText.toIntOrNull()?.coerceIn(1, 480) ?: recipe.timeMin,
            baseServings = servingsText.toIntOrNull()?.coerceIn(1, MAX_SERVINGS) ?: recipe.baseServings,
            category = category,
            source = source,
            tags = parsedTags,
            ingredients = previewParsedIngs,
            steps = previewParsedSteps
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Modifica rapida", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = {
                        val err = validateDraft()
                        if (err != null) {
                            validationError = err
                        } else {
                            validationError = null
                            onDuplicate(buildEditedRecipe())
                        }
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Duplica")
                }
            }
            if (validationError != null) {
                Text(
                    validationError!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Titolo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it.filter(Char::isDigit) },
                    label = { Text("Minuti") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = servingsText,
                    onValueChange = { servingsText = it.filter(Char::isDigit) },
                    label = { Text("Porzioni") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ALL_CATEGORIES.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RECIPE_SOURCES.forEach { src ->
                    FilterChip(
                        selected = source == src,
                        onClick = { source = src },
                        label = { Text(src) }
                    )
                }
            }

            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text("Tag (separati da virgola, es. veloce, vegetariano)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            OutlinedTextField(
                value = ingText,
                onValueChange = { ingText = it },
                label = { Text("Ingredienti (uno per riga)") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                shape = RoundedCornerShape(12.dp)
            )

            OutlinedTextField(
                value = stepsText,
                onValueChange = { stepsText = it },
                label = { Text("Passaggi (usa [timer: X min] se serve)") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                shape = RoundedCornerShape(12.dp)
            )

            if (skippedIngSubheaders.isNotEmpty()) {
                Text(
                    "Sezioni escluse dagli ingredienti (${skippedIngSubheaders.size}): ${skippedIngSubheaders.take(2).joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val originalLinkedCount = remember(recipe.steps) {
                recipe.steps.sumOf { it.ingIndices.size }
            }
            val updatedLinkedCount = remember(previewParsedSteps) {
                previewParsedSteps.sumOf { it.ingIndices.size }
            }
            if (originalLinkedCount > 0 && updatedLinkedCount < originalLinkedCount) {
                Text(
                    "Attenzione: rinominando o rimuovendo ingredienti alcuni collegamenti automatici con i passaggi non corrispondono più ($updatedLinkedCount/$originalLinkedCount).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            if (validationError != null) {
                Text(
                    validationError!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Elimina")
                }
                Button(
                    onClick = {
                        val err = validateDraft()
                        if (err != null) {
                            validationError = err
                        } else {
                            validationError = null
                            onSave(buildEditedRecipe())
                        }
                    },
                    modifier = Modifier.weight(1.3f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Salva modifiche", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookIngredientsSheet(
    recipe: Recipe,
    currentServings: Int,
    checkedIndices: Set<Int>,
    onAdjustServings: (Int) -> Unit,
    onSetServings: (Int) -> Unit = { target -> onAdjustServings(target - currentServings) },
    onToggleIngredient: (Int) -> Unit,
    onResetProgress: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    val hasProgress = currentServings != recipe.baseServings || checkedIndices.isNotEmpty()
    var showServingsPicker by remember { mutableStateOf(false) }

    if (showServingsPicker) {
        AlertDialog(
            onDismissRequest = { showServingsPicker = false },
            title = { Text("Scegli porzioni") },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (1..MAX_SERVINGS).forEach { count ->
                        FilterChip(
                            selected = count == currentServings,
                            onClick = {
                                onSetServings(count)
                                showServingsPicker = false
                            },
                            label = { Text("$count") }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showServingsPicker = false }) {
                    Text("Chiudi")
                }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ingredienti", style = MaterialTheme.typography.titleLarge)
                    if (hasProgress) {
                        IconButton(onClick = onResetProgress, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = "Ripristina porzioni e spunte", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(3.dp)
                ) {
                    IconButton(
                        onClick = { onAdjustServings(-1) },
                        enabled = currentServings > 1,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Riduci porzioni")
                    }
                    Text(
                        "$currentServings porz.",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showServingsPicker = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    IconButton(
                        onClick = { onAdjustServings(1) },
                        enabled = currentServings < MAX_SERVINGS,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Aumenta porzioni")
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            recipe.ingredients.forEachIndexed { idx, ing ->
                val isChecked = idx in checkedIndices
                val qty = formatIngredientQuantity(ing, factor)
                val a11yLabel = if (qty.isNotBlank()) "$qty ${ing.name}" else ing.name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = a11yLabel }
                        .toggleable(
                            value = isChecked,
                            role = Role.Checkbox,
                            onValueChange = { onToggleIngredient(idx) }
                        )
                        .padding(vertical = 12.dp)
                        .alpha(if (isChecked) 0.45f else 1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer),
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
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = qty,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(82.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = ing.name,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareRecipeSheet(
    recipe: Recipe,
    currentServings: Int = recipe.baseServings,
    onDismiss: () -> Unit,
    onShareText: (String) -> Unit,
    onCopied: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var includeNotes by remember { mutableStateOf(false) }
    val isScaledFromBase = currentServings != recipe.baseServings
    var useScaledServings by remember(recipe.id, currentServings) { mutableStateOf(isScaledFromBase) }
    val hasAnyNotes = recipe.note.isNotBlank() || recipe.steps.any { it.note.isNotBlank() }
    val markdown = remember(recipe, includeNotes, useScaledServings, currentServings) {
        toFogliaMarkdown(
            recipe = recipe,
            includeNotes = includeNotes,
            targetServings = if (useScaledServings && isScaledFromBase) currentServings else null
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Condividi ricetta in Markdown", style = MaterialTheme.typography.titleLarge)
            Text(
                "Formato compatibile con \"Incolla da AI\" di Foglia.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isScaledFromBase) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dosi scalate ($currentServings porzioni)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Base ricetta: ${recipe.baseServings} porzioni",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = useScaledServings, onCheckedChange = { useScaledServings = it })
                }
            }

            if (hasAnyNotes) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Includi note personali", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = includeNotes, onCheckedChange = { includeNotes = it })
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = markdown,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(markdown))
                        onCopied()
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copia")
                }
                Button(
                    onClick = { onShareText(markdown) },
                    modifier = Modifier.weight(1.25f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Condividi", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToShoppingSheet(
    recipe: Recipe,
    currentServings: Int,
    checkedIndices: Set<Int> = emptySet(),
    existingShoppingItems: List<ShoppingItem> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (Set<Int>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    val (initialSelected, skipReasons) = remember(recipe.id, checkedIndices, existingShoppingItems) {
        computeAddToShoppingPreselection(recipe, checkedIndices, existingShoppingItems)
    }
    var selectedList by rememberSaveable(recipe.id) { mutableStateOf(initialSelected.toList()) }
    val selected = remember(selectedList) { selectedList.toSet() }
    fun setSelected(next: Set<Int>) {
        selectedList = next.toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Aggiungi alla lista spesa", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Quantità scalate per $currentServings porzioni",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = {
                        setSelected(
                            if (selected.size == recipe.ingredients.size) {
                                emptySet()
                            } else {
                                recipe.ingredients.indices.toSet()
                            }
                        )
                    }
                ) {
                    Text(if (selected.size == recipe.ingredients.size) "Nessuno" else "Tutti")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            recipe.ingredients.forEachIndexed { idx, ing ->
                val isSelected = idx in selected
                val qty = formatIngredientQuantity(ing, factor)
                val rowDescription = listOf(qty, ing.name).filter { it.isNotBlank() }.joinToString(" ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = isSelected,
                            role = Role.Checkbox,
                            onValueChange = { checked ->
                                setSelected(if (checked) selected + idx else selected - idx)
                            }
                        )
                        .semantics { contentDescription = rowDescription }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = qty,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(82.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ing.name,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        val skipBadge = skipReasons[idx]?.badge
                        if (skipBadge != null) {
                            Text(
                                text = skipBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = { onConfirm(selected) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Aggiungi ${selected.size} ingredienti", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiRefineSheet(
    recipe: Recipe,
    onDismiss: () -> Unit,
    onSharePrompt: (String) -> Unit,
    onCopied: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var selectedPreset by rememberSaveable(recipe.id) { mutableStateOf<AiRefinePreset?>(AiRefinePreset.VEGETARIAN) }
    var customRequest by rememberSaveable(recipe.id) { mutableStateOf("") }

    val prompt = remember(recipe, selectedPreset, customRequest) {
        buildAiRefinePrompt(recipe, selectedPreset, customRequest)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Text("Affina con AI", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "Scegli una variante o scrivi cosa vuoi cambiare: il prompt include la ricetta, i tuoi appunti e il formato pronto da re-importare in Foglia.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AiRefinePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = {
                            selectedPreset = if (selectedPreset == preset) null else preset
                        },
                        label = { Text(preset.label) }
                    )
                }
            }

            OutlinedTextField(
                value = customRequest,
                onValueChange = { customRequest = it },
                label = { Text("Richiesta extra (opzionale)") },
                placeholder = { Text("es. Sostituisci il pecorino con lievito alimentare, aggiungi più proteine…") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Surface(
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = prompt,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(prompt))
                        onCopied()
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copia")
                }
                Button(
                    onClick = { onSharePrompt(prompt) },
                    modifier = Modifier.weight(1.25f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Invia all'AI", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TonightSuggestionSheet(
    recipes: List<Recipe>,
    onDismiss: () -> Unit,
    onSelectRecipe: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var maxTimeMin by rememberSaveable { mutableStateOf<Int?>(null) }
    var pantryQuery by rememberSaveable { mutableStateOf("") }
    var shuffleSeed by rememberSaveable { mutableIntStateOf(0) }

    val suggestions = remember(recipes, maxTimeMin, pantryQuery, shuffleSeed) {
        suggestRecipesForTonight(
            recipes = recipes,
            maxTimeMin = maxTimeMin,
            pantryQuery = pantryQuery,
            limit = 3,
            shuffleSeed = shuffleSeed
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Text("Cosa cucino stasera?", style = MaterialTheme.typography.titleLarge)
                }
                TextButton(onClick = { shuffleSeed += 1 }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mescola")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "Qualsiasi tempo", 20 to "≤ 20 min", 35 to "≤ 35 min").forEach { (limit, label) ->
                    FilterChip(
                        selected = maxTimeMin == limit,
                        onClick = { maxTimeMin = limit },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = pantryQuery,
                onValueChange = { pantryQuery = it },
                label = { Text("Ingredienti che hai in frigo (opzionale)") },
                placeholder = { Text("es. limone, uova, salmone…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            if (suggestions.isEmpty()) {
                Text(
                    "Nessuna ricetta corrisponde a questi filtri. Prova a togliere un ingrediente o ad aumentare il tempo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                suggestions.forEach { sug ->
                    Surface(
                        onClick = { onSelectRecipe(sug.recipe.id) },
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    sug.recipe.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${sug.recipe.timeMin} min",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                            Text(
                                "${sug.recipe.category} · ${sug.recipe.ingredients.size} ingr. · ${sug.recipe.steps.size} passi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                sug.reason,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenStatsSheet(
    recipes: List<Recipe>,
    onDismiss: () -> Unit,
    onSelectRecipe: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stats = remember(recipes) { computeKitchenStats(recipes) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("La tua cucina", style = MaterialTheme.typography.titleLarge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                @Composable
                fun StatTile(value: String, label: String, modifier: Modifier) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = modifier
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                StatTile("${stats.totalCookedCount}", "Cotture", Modifier.weight(1f))
                StatTile("${stats.triedCount}/${stats.totalActive}", "Provate", Modifier.weight(1f))
                StatTile("${stats.neverCookedCount}", "Mai provate", Modifier.weight(1f))
            }

            if (stats.archivedCount > 0) {
                Text(
                    "Statistiche basate sulle ${stats.totalActive} ricette attive (${stats.archivedCount} in archivio escluse).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (stats.totalCookedCount == 0) {
                Text(
                    "Non hai ancora segnato nessuna ricetta come cucinata. Completa una ricetta in Modalità Cucina o usa \"Ho cucinato questa ricetta\" dal dettaglio per iniziare lo storico.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                if (stats.topCooked.isNotEmpty()) {
                    Text("Più cucinate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    stats.topCooked.forEachIndexed { idx, r ->
                        Surface(
                            onClick = { onSelectRecipe(r.id) },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${idx + 1}. ${r.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${r.cookedCount}×",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }

                if (stats.recentCooked.isNotEmpty()) {
                    Text("Ultime cucinate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    stats.recentCooked.forEach { r ->
                        val dateLabel = formatLastCookedDate(r.lastCookedAt) ?: ""
                        Surface(
                            onClick = { onSelectRecipe(r.id) },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    r.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    dateLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
