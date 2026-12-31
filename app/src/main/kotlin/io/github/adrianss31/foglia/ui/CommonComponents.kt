package io.github.adrianss31.foglia.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.FogliaRepository
import io.github.adrianss31.foglia.data.ShoppingItem
import io.github.adrianss31.foglia.data.formatClock
import io.github.adrianss31.foglia.data.sortTimersByUrgency
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TimerNavIcon(timersFlow: StateFlow<List<ActiveTimer>>) {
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
fun ShoppingNavIcon(shoppingFlow: StateFlow<List<ShoppingItem>>) {
    val items by shoppingFlow.collectAsState()
    val pending = items.count { !it.checked }
    BadgedBox(badge = {
        if (pending > 0) {
            Badge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) { Text(pending.toString()) }
        }
    }) {
        Icon(Icons.Rounded.ShoppingCart, contentDescription = null)
    }
}

fun formatLastCookedDate(epochMs: Long?): String? {
    if (epochMs == null || epochMs <= 0L) return null
    val fmt = SimpleDateFormat("d MMM yyyy", Locale.ITALIAN)
    return fmt.format(Date(epochMs))
}

@Composable
fun ActiveTimerMiniBanner(
    timersFlow: StateFlow<List<ActiveTimer>>,
    onOpenTimers: () -> Unit
) {
    val timers by timersFlow.collectAsState()
    val sorted = remember(timers) { sortTimersByUrgency(timers) }
    AnimatedVisibility(visible = sorted.isNotEmpty()) {
        val top = sorted.firstOrNull() ?: return@AnimatedVisibility
        val extraCount = sorted.size - 1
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (extraCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "+$extraCount",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
    }
}

@Composable
fun PersonalNoteSurface(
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
fun RecipePhotoImage(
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
