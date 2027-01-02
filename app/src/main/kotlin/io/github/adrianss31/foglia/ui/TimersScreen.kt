package io.github.adrianss31.foglia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.formatClock
import io.github.adrianss31.foglia.data.formatDurationSpoken
import io.github.adrianss31.foglia.data.sortTimersByUrgency
import kotlinx.coroutines.flow.StateFlow

@Composable
fun TimersScreen(
    timersFlow: StateFlow<List<ActiveTimer>>,
    contentPadding: PaddingValues,
    onStartCustomTimer: (Int, String) -> Unit,
    onToggle: (String) -> Unit,
    onAddMinute: (String) -> Unit,
    onRestart: (String) -> Unit = {},
    onRemove: (String) -> Unit,
    onOpenTimerRecipe: (String, Int) -> Unit
) {
    val timers by timersFlow.collectAsState()
    var showCustomDialog by remember { mutableStateOf(false) }

    if (showCustomDialog) {
        CustomTimerDialog(
            onDismiss = { showCustomDialog = false },
            onStart = { seconds, label ->
                showCustomDialog = false
                onStartCustomTimer(seconds, label)
            }
        )
    }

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
            AssistChip(
                onClick = { showCustomDialog = true },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Personalizza") },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    labelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    leadingIconContentColor = MaterialTheme.colorScheme.onTertiaryContainer
                ),
                border = null
            )
            listOf(180 to "+ 3 min", 300 to "+ 5 min", 600 to "+ 10 min", 900 to "+ 15 min").forEach { (sec, label) ->
                AssistChip(
                    onClick = { onStartCustomTimer(sec, "Timer rapido ${sec / 60} min") },
                    label = { Text(label) }
                )
            }
        }

        val sortedTimers = remember(timers) { sortTimersByUrgency(timers) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (timers.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 24.dp),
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
                            "Nessun timer attivo.\nAvviane uno rapido, personalizzato o dai passaggi di una ricetta.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            items(sortedTimers, key = { it.id }) { t ->
                val progress = if (t.totalSec > 0) {
                    (t.remainingSec.toFloat() / t.totalSec.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        if (t.finished) 1.5.dp else 1.dp,
                        if (t.finished) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant
                    ),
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
                                text = if (t.finished) "Scaduto · ${t.label}" else t.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (t.finished) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }

                        LinearProgressIndicator(
                            progress = { if (t.finished) 0f else progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )

                        if (t.recipeId != null) {
                            val stepNum = (t.stepIndex ?: 0) + 1
                            Surface(
                                onClick = { onOpenTimerRecipe(t.recipeId, t.stepIndex ?: 0) },
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = CircleShape
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        "Torna alla ricetta · Passo $stepNum",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val primaryActionDesc = when {
                                t.finished -> "Ripeti timer ${t.label}, durata ${formatDurationSpoken(t.originalSec ?: t.totalSec)}"
                                t.running -> "Pausa timer ${t.label}, ${formatDurationSpoken(t.remainingSec)} rimanenti"
                                else -> "Riprendi timer ${t.label}, ${formatDurationSpoken(t.remainingSec)} rimanenti"
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (t.finished) onRestart(t.id) else onToggle(t.id)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = primaryActionDesc },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = when {
                                        t.finished -> "Ripeti · ${formatClock(t.originalSec ?: t.totalSec)}"
                                        t.running -> "Pausa"
                                        else -> "Riprendi"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalButton(
                                onClick = { onAddMinute(t.id) },
                                modifier = Modifier.semantics { contentDescription = "Aggiungi 1 minuto al timer ${t.label}" },
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("+1m") }
                            FilledTonalButton(
                                onClick = { onRemove(t.id) },
                                modifier = Modifier.semantics { contentDescription = "Chiudi timer ${t.label}" },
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
private fun CustomTimerDialog(
    onDismiss: () -> Unit,
    onStart: (Int, String) -> Unit
) {
    var minsText by remember { mutableStateOf("5") }
    var secsText by remember { mutableStateOf("0") }
    var labelText by remember { mutableStateOf("") }

    val rawMins = minsText.toIntOrNull() ?: 0
    val rawSecs = secsText.toIntOrNull() ?: 0
    val minsError = rawMins > 360
    val secsError = rawSecs > 59
    val totalSec = rawMins * 60 + rawSecs
    val isValid = !minsError && !secsError && totalSec > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Timer personalizzato", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = minsText,
                        onValueChange = { minsText = it.filter(Char::isDigit).take(3) },
                        label = { Text("Minuti") },
                        isError = minsError,
                        supportingText = if (minsError) {
                            { Text("Max 360 min") }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = secsText,
                        onValueChange = { secsText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Secondi") },
                        isError = secsError,
                        supportingText = if (secsError) {
                            { Text("Max 59 sec") }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                Text(
                    text = when {
                        minsError || secsError -> "Correggi minuti (0–360) o secondi (0–59)"
                        totalSec > 0 -> "Durata: ${formatClock(totalSec)}"
                        else -> "Inserisci una durata maggiore di 0"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (minsError || secsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Etichetta (opzionale)") },
                    placeholder = { Text("es. Forno, Pasta, Lievitazione…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val label = labelText.trim().ifEmpty { "Timer ${formatClock(totalSec)}" }
                    onStart(totalSec, label)
                },
                enabled = isValid
            ) {
                Text("Avvia", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}
