package io.github.adrianss31.foglia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.adrianss31.foglia.data.Ingredient
import io.github.adrianss31.foglia.data.ShoppingAisle
import io.github.adrianss31.foglia.data.ShoppingFrequentItem
import io.github.adrianss31.foglia.data.ShoppingGroupMode
import io.github.adrianss31.foglia.data.ShoppingItem
import io.github.adrianss31.foglia.data.formatExactIngredientLine
import io.github.adrianss31.foglia.data.formatIngredientQuantity
import io.github.adrianss31.foglia.data.inferShoppingAisle
import io.github.adrianss31.foglia.data.normalizeAisleOverrideKey
import io.github.adrianss31.foglia.data.resolveShoppingAisle
import io.github.adrianss31.foglia.data.suggestFrequentShoppingItems

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShoppingListScreen(
    items: List<ShoppingItem>,
    aisleOverrides: Map<String, ShoppingAisle> = emptyMap(),
    frequentItems: List<ShoppingFrequentItem> = emptyList(),
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues,
    onAddManualItem: (String) -> Unit,
    onAddFrequentItem: (ShoppingFrequentItem) -> Unit = {},
    onRemoveFrequentItem: (String) -> Unit = {},
    onUpdateItem: (String, String) -> Unit = { _, _ -> },
    onToggleItem: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onChangeItemAisle: (String, ShoppingAisle?) -> Unit = { _, _ -> },
    onClearChecked: () -> Unit,
    onClearAll: () -> Unit,
    onShareList: () -> Unit
) {
    var manualInput by rememberSaveable { mutableStateOf("") }
    var groupMode by rememberSaveable { mutableStateOf(ShoppingGroupMode.ALL) }
    var cartExpanded by rememberSaveable { mutableStateOf(true) }
    var editingItem by remember { mutableStateOf<ShoppingItem?>(null) }
    var editText by remember { mutableStateOf("") }

    fun openEditor(item: ShoppingItem) {
        editText = formatExactIngredientLine(
            Ingredient(amount = item.amount, unit = item.unit, name = item.name, maxAmount = item.maxAmount)
        )
        editingItem = item
    }

    val currentEditing = editingItem
    if (currentEditing != null) {
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("Modifica voce") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    placeholder = { Text("es. 500 g pane") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (editText.isNotBlank()) {
                                onUpdateItem(currentEditing.id, editText)
                                editingItem = null
                            }
                        }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateItem(currentEditing.id, editText)
                        editingItem = null
                    },
                    enabled = editText.isNotBlank()
                ) {
                    Text("Salva")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) {
                    Text("Annulla")
                }
            }
        )
    }

    val unchecked = remember(items) { items.filterNot { it.checked } }
    val checked = remember(items) { items.filter { it.checked } }

    fun submitManual() {
        val trimmed = manualInput.trim()
        if (trimmed.isNotEmpty()) {
            onAddManualItem(trimmed)
            manualInput = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = contentPadding.calculateBottomPadding())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Lista della spesa", style = MaterialTheme.typography.headlineMedium)
                if (items.isNotEmpty()) {
                    Text(
                        "${unchecked.size} da comprare · ${checked.size} nel carrello",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (items.isNotEmpty()) {
                IconButton(onClick = onShareList) {
                    Icon(Icons.Rounded.Share, contentDescription = "Condividi lista")
                }
            }
        }

        // Quick manual item add bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = manualInput,
                onValueChange = { manualInput = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Aggiungi (es. 200 g pane, carta forno)…") },
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitManual() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
            FilledIconButton(
                onClick = { submitManual() },
                enabled = manualInput.isNotBlank(),
                modifier = Modifier.size(50.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Aggiungi voce")
            }
        }

        val frequentSuggestions = remember(frequentItems, items, manualInput) {
            suggestFrequentShoppingItems(frequentItems, items, manualInput, limit = 8)
        }
        if (frequentSuggestions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Frequenti:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                frequentSuggestions.forEach { freq ->
                    val qty = formatIngredientQuantity(
                        Ingredient(amount = freq.amount, unit = freq.unit, name = freq.name, maxAmount = freq.maxAmount),
                        1.0
                    )
                    val chipLabel = if (qty.isNotBlank()) "$qty ${freq.name}" else freq.name
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    onAddFrequentItem(freq)
                                    if (manualInput.isNotBlank()) manualInput = ""
                                },
                                onLongClick = { onRemoveFrequentItem(freq.name) }
                            )
                            .semantics {
                                contentDescription = "Aggiungi $chipLabel, tieni premuto per rimuovere dai frequenti"
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = chipLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (items.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))

            // Grouping chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShoppingGroupMode.entries.forEach { mode ->
                    FilterChip(
                        selected = groupMode == mode,
                        onClick = { groupMode = mode },
                        label = { Text(mode.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (checked.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onClearChecked,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Svuota spuntati (${checked.size})")
                    }
                }
                OutlinedButton(
                    onClick = onClearAll,
                    shape = RoundedCornerShape(12.dp),
                    modifier = if (checked.isNotEmpty()) Modifier else Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Svuota lista")
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (items.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ShoppingCart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            "La lista della spesa è vuota.\nAggiungi voci rapide qui sopra oppure invia gli ingredienti da una ricetta.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                when (groupMode) {
                    ShoppingGroupMode.ALL -> {
                        items(unchecked, key = { it.id }) { item ->
                            ShoppingItemRow(
                                item = item,
                                currentAisle = resolveShoppingAisle(item.name, aisleOverrides),
                                hasAisleOverride = normalizeAisleOverrideKey(item.name) in aisleOverrides,
                                onToggle = { onToggleItem(item.id) },
                                onEdit = { openEditor(item) },
                                onChangeAisle = { aisle -> onChangeItemAisle(item.name, aisle) },
                                onRemove = { onRemoveItem(item.id) }
                            )
                        }
                    }
                    ShoppingGroupMode.AISLE -> {
                        val grouped = unchecked.groupBy { resolveShoppingAisle(it.name, aisleOverrides) }
                            .toList()
                            .sortedBy { it.first.ordinal }
                        grouped.forEach { (aisle, aisleItems) ->
                            item(key = "header_aisle_${aisle.name}") {
                                Text(
                                    text = "${aisle.label} (${aisleItems.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 4.dp)
                                )
                            }
                            items(aisleItems, key = { it.id }) { item ->
                                ShoppingItemRow(
                                    item = item,
                                    currentAisle = aisle,
                                    hasAisleOverride = normalizeAisleOverrideKey(item.name) in aisleOverrides,
                                    onToggle = { onToggleItem(item.id) },
                                    onEdit = { openEditor(item) },
                                    onChangeAisle = { nextAisle -> onChangeItemAisle(item.name, nextAisle) },
                                    onRemove = { onRemoveItem(item.id) }
                                )
                            }
                        }
                    }
                    ShoppingGroupMode.RECIPE -> {
                        val grouped = unchecked.groupBy { it.displayRecipeLabel ?: "Voci manuali" }
                        grouped.forEach { (groupName, groupItems) ->
                            item(key = "header_recipe_$groupName") {
                                Text(
                                    text = "$groupName (${groupItems.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 4.dp)
                                )
                            }
                            items(groupItems, key = { it.id }) { item ->
                                ShoppingItemRow(
                                    item = item,
                                    currentAisle = resolveShoppingAisle(item.name, aisleOverrides),
                                    hasAisleOverride = normalizeAisleOverrideKey(item.name) in aisleOverrides,
                                    onToggle = { onToggleItem(item.id) },
                                    onEdit = { openEditor(item) },
                                    onChangeAisle = { nextAisle -> onChangeItemAisle(item.name, nextAisle) },
                                    onRemove = { onRemoveItem(item.id) }
                                )
                            }
                        }
                    }
                }

                // Collapsible "Nel carrello" section at the bottom
                if (checked.isNotEmpty()) {
                    item(key = "cart_header") {
                        Surface(
                            onClick = { cartExpanded = !cartExpanded },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Nel carrello (${checked.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    if (cartExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (cartExpanded) "Comprimi" else "Espandi",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (cartExpanded) {
                        items(checked, key = { it.id }) { item ->
                            ShoppingItemRow(
                                item = item,
                                onToggle = { onToggleItem(item.id) },
                                onEdit = { openEditor(item) },
                                onRemove = { onRemoveItem(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShoppingItemRow(
    item: ShoppingItem,
    currentAisle: ShoppingAisle = inferShoppingAisle(item.name),
    hasAisleOverride: Boolean = false,
    onToggle: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onChangeAisle: ((ShoppingAisle?) -> Unit)? = null,
    onRemove: () -> Unit
) {
    var showAisleMenu by remember { mutableStateOf(false) }
    val qty = formatIngredientQuantity(
        Ingredient(amount = item.amount, unit = item.unit, name = item.name, maxAmount = item.maxAmount),
        1.0
    )
    val a11yLabel = if (qty.isNotBlank()) "$qty ${item.name}" else item.name
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.checked) 0.52f else 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = a11yLabel }
                .toggleable(
                    value = item.checked,
                    role = Role.Checkbox,
                    onValueChange = { onToggle() }
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (item.checked) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (item.checked) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (qty.isNotBlank()) {
                        Text(
                            qty,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        item.name,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val recipeLabel = item.displayRecipeLabel
                if (!recipeLabel.isNullOrBlank()) {
                    Text(
                        recipeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val showActionsMenu = onEdit != null || (onChangeAisle != null && !item.checked)
            if (showActionsMenu) {
                Box {
                    IconButton(
                        onClick = { showAisleMenu = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Azioni per ${item.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showAisleMenu,
                        onDismissRequest = { showAisleMenu = false }
                    ) {
                        if (onEdit != null) {
                            DropdownMenuItem(
                                text = { Text("Modifica voce") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                onClick = {
                                    showAisleMenu = false
                                    onEdit()
                                }
                            )
                            if (onChangeAisle != null && !item.checked) {
                                HorizontalDivider()
                            }
                        }
                        if (onChangeAisle != null && !item.checked) {
                            ShoppingAisle.entries.forEach { aisle ->
                                DropdownMenuItem(
                                    text = { Text(aisle.label) },
                                    trailingIcon = {
                                        if (aisle == currentAisle) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    },
                                    onClick = {
                                        showAisleMenu = false
                                        onChangeAisle(aisle)
                                    }
                                )
                            }
                            if (hasAisleOverride) {
                                HorizontalDivider()
                                val autoAisle = inferShoppingAisle(item.name)
                                DropdownMenuItem(
                                    text = { Text("Automatica (${autoAisle.label})") },
                                    onClick = {
                                        showAisleMenu = false
                                        onChangeAisle(null)
                                    }
                                )
                            }
                        }
                    }
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Rimuovi ${item.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
