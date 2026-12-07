package io.github.adrianss31.foglia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.adrianss31.foglia.data.LLM_PRESET_RISOTTO
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.buildPromptTemplate
import io.github.adrianss31.foglia.data.formatIngredientQuantity
import io.github.adrianss31.foglia.data.parseIngredientLine
import io.github.adrianss31.foglia.data.parseLLMRecipeDetailed
import io.github.adrianss31.foglia.data.parseStepLine
import io.github.adrianss31.foglia.data.toFogliaMarkdown

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportAiSheet(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (Recipe, Boolean) -> Unit,
    onPromptCopied: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Incolla, 1 = Prompt per AI
    var rawText by remember(initialText) { mutableStateOf(initialText) }
    var promptSystemMode by remember { mutableStateOf(false) }

    val parsedResult = remember(rawText) { parseLLMRecipeDetailed(rawText) }
    val parsed = parsedResult?.recipe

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
            Text("Ricetta da AI", style = MaterialTheme.typography.titleLarge)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) { Text("Incolla ricetta") }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) { Text("Prompt per AI") }
            }

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 220.dp),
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

                if (parsedResult != null) {
                    val p = parsedResult.recipe
                    val timersCount = p.steps.count { it.durationSec != null }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${p.ingredients.size} ingredienti · ${p.steps.size} passi · $timersCount timer · ${p.baseServings} porz. · ${p.timeMin} min",
                                style = MaterialTheme.typography.labelMedium
                            )
                            if (parsedResult.unrecognizedIngredients.isNotEmpty()) {
                                Text(
                                    "Importati senza quantità (${parsedResult.unrecognizedIngredients.size}): ${parsedResult.unrecognizedIngredients.take(2).joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { parsed?.let { onSave(it, false) } },
                        enabled = parsed != null,
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Salva", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { parsed?.let { onSave(it, true) } },
                        enabled = parsed != null,
                        modifier = Modifier.weight(1.25f).height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Salva e cucina", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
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
    var text by remember(initialNote) { mutableStateOf(initialNote) }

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
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(recipe.id) { mutableStateOf(recipe.title) }
    var timeText by remember(recipe.id) { mutableStateOf(recipe.timeMin.toString()) }
    var servingsText by remember(recipe.id) { mutableStateOf(recipe.baseServings.toString()) }
    var category by remember(recipe.id) { mutableStateOf(recipe.category) }
    var tagsText by remember(recipe.id) { mutableStateOf(recipe.tags.joinToString(", ")) }
    var confirmDelete by remember { mutableStateOf(false) }

    var ingText by remember(recipe.id) {
        mutableStateOf(
            recipe.ingredients.joinToString("\n") { ing ->
                val qty = formatIngredientQuantity(ing, 1.0)
                listOf(qty, ing.name).filter { it.isNotBlank() }.joinToString(" ")
            }
        )
    }
    var stepsText by remember(recipe.id) {
        mutableStateOf(
            recipe.steps.joinToString("\n") { st ->
                if (st.durationSec != null) {
                    val label = if (st.durationSec >= 60 && st.durationSec % 60 == 0) {
                        "${st.durationSec / 60} min"
                    } else {
                        "${st.durationSec} sec"
                    }
                    "${st.text} [timer: $label]"
                } else {
                    st.text
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Elimina ricetta?") },
            text = { Text("Vuoi eliminare definitivamente \"${recipe.title}\"?") },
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
                TextButton(onClick = onDuplicate) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Duplica")
                }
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Primi", "Secondi", "Dolci").forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat) }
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
                        val cleanTitle = title.trim().ifEmpty { recipe.title }
                        val parsedTags = tagsText.split(",", ";", "#")
                            .map { it.trim().lowercase() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        val parsedIngs = ingText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            .map { parseIngredientLine(it) }
                            .ifEmpty { recipe.ingredients }
                        val parsedSteps = stepsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            .mapIndexed { idx, line ->
                                parseStepLine(line, parsedIngs, recipe.steps.getOrNull(idx)?.note.orEmpty())
                            }
                            .ifEmpty { recipe.steps }
                        onSave(
                            recipe.copy(
                                title = cleanTitle,
                                timeMin = timeText.toIntOrNull()?.coerceIn(1, 480) ?: recipe.timeMin,
                                baseServings = servingsText.toIntOrNull()?.coerceIn(1, 20) ?: recipe.baseServings,
                                category = category,
                                tags = parsedTags,
                                ingredients = parsedIngs,
                                steps = parsedSteps
                            )
                        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookIngredientsSheet(
    recipe: Recipe,
    currentServings: Int,
    checkedIndices: Set<Int>,
    onAdjustServings: (Int) -> Unit,
    onToggleIngredient: (Int) -> Unit,
    onResetProgress: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    val hasProgress = currentServings != recipe.baseServings || checkedIndices.isNotEmpty()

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
                    IconButton(onClick = { onAdjustServings(-1) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Riduci porzioni")
                    }
                    Text(
                        "$currentServings porz.",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    IconButton(onClick = { onAdjustServings(1) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Aumenta porzioni")
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            recipe.ingredients.forEachIndexed { idx, ing ->
                val isChecked = idx in checkedIndices
                val qty = formatIngredientQuantity(ing, factor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleIngredient(idx) }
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
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = qty,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(84.dp)
                    )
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
    onDismiss: () -> Unit,
    onShareText: (String) -> Unit,
    onCopied: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var includeNotes by remember { mutableStateOf(false) }
    val hasAnyNotes = recipe.note.isNotBlank() || recipe.steps.any { it.note.isNotBlank() }
    val markdown = remember(recipe, includeNotes) { toFogliaMarkdown(recipe, includeNotes = includeNotes) }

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
    onDismiss: () -> Unit,
    onConfirm: (Set<Int>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    var selected by remember(recipe.id) { mutableStateOf(recipe.ingredients.indices.toSet()) }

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
                        selected = if (selected.size == recipe.ingredients.size) {
                            emptySet()
                        } else {
                            recipe.ingredients.indices.toSet()
                        }
                    }
                ) {
                    Text(if (selected.size == recipe.ingredients.size) "Nessuno" else "Tutti")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            recipe.ingredients.forEachIndexed { idx, ing ->
                val isSelected = idx in selected
                val qty = formatIngredientQuantity(ing, factor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selected = if (isSelected) selected - idx else selected + idx
                        }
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
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = qty,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(84.dp)
                    )
                    Text(
                        text = ing.name,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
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
