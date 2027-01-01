package io.github.adrianss31.foglia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.adrianss31.foglia.data.MAX_SERVINGS
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.formatDurationShort
import io.github.adrianss31.foglia.data.formatIngredientQuantity
import io.github.adrianss31.foglia.data.formatStepTimerLabel
import io.github.adrianss31.foglia.data.scaleStepText

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    recipe: Recipe,
    isDark: Boolean,
    currentServings: Int,
    checkedIndices: Set<Int>,
    savedCookStep: Int = 0,
    scrollState: ScrollState = rememberScrollState(),
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onOpenShare: () -> Unit,
    onPrintRecipe: (Boolean) -> Unit = {},
    onOpenAiRefine: () -> Unit,
    onOpenAddToShopping: () -> Unit,
    onMarkCooked: () -> Unit,
    onToggleArchive: () -> Unit = {},
    onResetProgress: () -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onEditRecipeNote: () -> Unit,
    onEditStepNote: (Int) -> Unit,
    onAdjustServings: (Int) -> Unit,
    onSetServings: (Int) -> Unit = { target -> onAdjustServings(target - currentServings) },
    onToggleIngredient: (Int) -> Unit,
    onStartTimer: (Int, String, Int, Int) -> Unit,
    onStartCookAtStep: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    var showOverflow by remember { mutableStateOf(false) }
    var showFullscreenPhoto by remember { mutableStateOf(false) }
    var showServingsPicker by remember { mutableStateOf(false) }
    var showPrintNotesDialog by remember { mutableStateOf(false) }
    val hasAnyNotes = remember(recipe) { recipe.note.isNotBlank() || recipe.steps.any { it.note.isNotBlank() } }
    val lastCookedLabel = remember(recipe.lastCookedAt) { formatLastCookedDate(recipe.lastCookedAt) }
    val hasProgress = currentServings != recipe.baseServings || checkedIndices.isNotEmpty()

    if (showPrintNotesDialog) {
        AlertDialog(
            onDismissRequest = { showPrintNotesDialog = false },
            title = { Text("Stampa o salva PDF") },
            text = { Text("Vuoi includere anche i tuoi appunti personali nella versione stampata?") },
            confirmButton = {
                Button(onClick = {
                    showPrintNotesDialog = false
                    onPrintRecipe(true)
                }) {
                    Text("Con appunti")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPrintNotesDialog = false
                    onPrintRecipe(false)
                }) {
                    Text("Solo ricetta")
                }
            }
        )
    }

    if (showFullscreenPhoto && recipe.photo != null) {
        Dialog(
            onDismissRequest = { showFullscreenPhoto = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { showFullscreenPhoto = false },
                contentAlignment = Alignment.Center
            ) {
                RecipePhotoImage(
                    photoRef = recipe.photo,
                    contentDescription = recipe.title,
                    reqSizePx = 1600,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
                IconButton(
                    onClick = { showFullscreenPhoto = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Chiudi foto", tint = Color.White)
                }
            }
        }
    }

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenAiRefine) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = "Affina con AI",
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    IconButton(onClick = onOpenEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifica rapida")
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.semantics {
                            stateDescription = if (recipe.favorite) "Preferita" else "Non preferita"
                        }
                    ) {
                        Icon(
                            if (recipe.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = if (recipe.favorite) "Rimuovi dalle preferite" else "Aggiungi alle preferite",
                            tint = if (recipe.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Altre azioni")
                        }
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            DropdownMenuItem(
                                text = { Text("Condividi in Markdown") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onOpenShare()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Stampa / PDF") },
                                leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    if (hasAnyNotes) {
                                        showPrintNotesDialog = true
                                    } else {
                                        onPrintRecipe(false)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Chiedi variante all'AI") },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onOpenAiRefine()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Aggiungi alla lista spesa") },
                                leadingIcon = { Icon(Icons.Rounded.AddShoppingCart, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onOpenAddToShopping()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ho cucinato questa ricetta") },
                                leadingIcon = { Icon(Icons.Rounded.Restaurant, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onMarkCooked()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Duplica ricetta") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onDuplicate()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (recipe.archived) "Ripristina dall'archivio" else "Archivia ricetta") },
                                leadingIcon = {
                                    Icon(
                                        if (recipe.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflow = false
                                    onToggleArchive()
                                }
                            )
                            if (hasProgress) {
                                DropdownMenuItem(
                                    text = { Text("Ripristina porzioni e spunte") },
                                    leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                    onClick = {
                                        showOverflow = false
                                        onResetProgress()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
            ) {
                if (recipe.archived) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    "Ricetta archiviata",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            TextButton(onClick = onToggleArchive) {
                                Text("Ripristina", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Hero Photo Slot or Quiet Add Photo Bar
                if (recipe.photo != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(196.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable { showFullscreenPhoto = true }
                    ) {
                        RecipePhotoImage(
                            photoRef = recipe.photo,
                            contentDescription = recipe.title,
                            reqSizePx = 1000,
                            modifier = Modifier.fillMaxSize()
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = onRemovePhoto,
                                color = Color(0xCC16241B),
                                contentColor = Color(0xFFF8FAF5),
                                shape = CircleShape,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Rimuovi foto",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = onPickPhoto,
                                color = Color(0xCC16241B),
                                contentColor = Color(0xFFF8FAF5),
                                shape = CircleShape,
                                modifier = Modifier.sizeIn(minHeight = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Cambia foto", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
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

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${recipe.timeMin} min · ${recipe.category} · ${recipe.source}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val cookedText = when {
                            lastCookedLabel != null -> "Cucinata il $lastCookedLabel (${recipe.cookedCount}×)"
                            recipe.cookedCount > 0 -> "Cucinata ${recipe.cookedCount}×"
                            else -> "Mai cucinata"
                        }
                        Text(
                            cookedText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (lastCookedLabel != null || recipe.cookedCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(2.dp)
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

                // Tags
                if (recipe.tags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recipe.tags.forEach { tag ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = CircleShape
                            ) {
                                Text(
                                    "#$tag",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Recipe-level Personal Note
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Ingredienti", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${checkedIndices.size}/${recipe.ingredients.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        onClick = onOpenAddToShopping,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text("Lista spesa", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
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
                                onValueChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleIngredient(idx)
                                }
                            )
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
                            ing.name,
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Spacer(Modifier.height(24.dp))

                // Steps Preview (tap any step number/row to jump directly into Cook Mode from that step)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Preparazione", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${recipe.steps.size} passi · tocca per cucinare da lì",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))

                recipe.steps.forEachIndexed { idx, st ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onStartCookAtStep(idx) }
                            .padding(vertical = 8.dp),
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
                                    scaleStepText(st.text, factor, recipe.ingredients),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onEditStepNote(idx) },
                                    modifier = Modifier.size(48.dp)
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
                            val stepTimers = st.allDurationsSec
                            if (stepTimers.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    stepTimers.forEachIndexed { tIdx, sec ->
                                        Surface(
                                            onClick = {
                                                onStartTimer(
                                                    sec,
                                                    formatStepTimerLabel(
                                                        recipeTitle = recipe.title,
                                                        stepIndex = idx,
                                                        timerSubIndex = tIdx,
                                                        totalStepTimers = stepTimers.size
                                                    ),
                                                    idx,
                                                    tIdx
                                                )
                                            },
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                            shape = CircleShape,
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Text(
                                                    "Timer ${formatDurationShort(sec)}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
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
        val canResume = savedCookStep > 0 && savedCookStep < recipe.steps.size
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            if (canResume) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onStartCookAtStep(0) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(56.dp)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Ricomincia", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onStartCookAtStep(savedCookStep) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Riprendi · Passo ${savedCookStep + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Button(
                    onClick = { onStartCookAtStep(0) },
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
}
