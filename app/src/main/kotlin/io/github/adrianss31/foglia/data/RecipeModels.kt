package io.github.adrianss31.foglia.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
@Serializable
data class Ingredient(
    val amount: Double? = null,
    val unit: String = "",
    val name: String,
    val maxAmount: Double? = null
)

val ALL_CATEGORIES: List<String> = listOf(
    "Primi",
    "Secondi",
    "Dolci",
    "Antipasti",
    "Contorni",
    "Piatti unici",
    "Colazioni",
    "Zuppe",
    "Bevande"
)

val RECIPE_SOURCES: List<String> = listOf(
    "Da Gemini",
    "Da ChatGPT",
    "Da Claude",
    "Da AI",
    "Personale"
)

@Immutable
@Serializable
data class RecipeStep(
    val text: String,
    val durationSec: Int? = null,
    val ingIndices: List<Int> = emptyList(),
    val note: String = "",
    val extraDurationsSec: List<Int> = emptyList(),
    val ingFractions: Map<Int, Double> = emptyMap()
) {
    val allDurationsSec: List<Int>
        get() = buildList {
            durationSec?.let { add(it) }
            addAll(extraDurationsSec)
        }
}

@Immutable
@Serializable
data class Recipe(
    val id: String,
    val title: String,
    val category: String = "Primi",
    val source: String = "Da AI",
    val timeMin: Int = 20,
    val baseServings: Int = 2,
    val favorite: Boolean = false,
    val photo: String? = null, // "drawable:cacio_pepe" or absolute file path
    val note: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<RecipeStep> = emptyList(),
    val tags: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val lastCookedAt: Long? = null,
    val cookedCount: Int = 0,
    val archived: Boolean = false
)

@Serializable
data class FogliaBackup(
    val app: String = "Foglia",
    val version: Int = CURRENT_VERSION,
    val recipes: List<Recipe>
) {
    companion object {
        const val APP_NAME = "Foglia"
        const val CURRENT_VERSION = 3
    }
}

enum class BackupImportMode {
    REPLACE,
    MERGE
}

fun mergeBackupRecipes(existing: List<Recipe>, incoming: List<Recipe>): List<Recipe> {
    val seenIds = existing.mapTo(HashSet()) { it.id }
    val newOnly = incoming.filter { it.id.isNotBlank() && seenIds.add(it.id) }
    return existing + newOnly
}

fun reinsertRecipeSurgically(
    current: List<Recipe>,
    removed: Recipe,
    originalIndex: Int
): List<Recipe> {
    if (current.any { it.id == removed.id }) return current
    val targetIndex = originalIndex.coerceIn(0, current.size)
    return current.toMutableList().apply { add(targetIndex, removed) }
}

fun reinsertShoppingItemsSurgically(
    current: List<ShoppingItem>,
    removed: List<ShoppingItem>
): List<ShoppingItem> {
    if (removed.isEmpty()) return current
    val existingIds = current.mapTo(HashSet()) { it.id }
    val toRestore = removed.filter { it.id !in existingIds }
    return if (toRestore.isEmpty()) current else toRestore + current
}

fun undoBackupImportSurgically(
    current: List<Recipe>,
    previousSnapshot: List<Recipe>,
    importedRecipes: List<Recipe>,
    mode: BackupImportMode
): List<Recipe> {
    val prevIds = previousSnapshot.mapTo(HashSet()) { it.id }
    val importedIds = importedRecipes.mapTo(HashSet()) { it.id }
    return when (mode) {
        BackupImportMode.MERGE -> {
            // Remove only the newly merged IDs; keep previous recipes and any recipes added after the import
            val addedByMerge = importedIds - prevIds
            current.filterNot { it.id in addedByMerge }
        }
        BackupImportMode.REPLACE -> {
            // Keep recipes created after the replace, and restore the previous snapshot
            val createdAfterImport = current.filter { it.id !in importedIds && it.id !in prevIds }
            createdAfterImport + previousSnapshot
        }
    }
}

@Immutable
@Serializable
data class ActiveTimer(
    val id: String,
    val label: String,
    val totalSec: Int,
    val remainingSec: Int,
    val running: Boolean = true,
    val finished: Boolean = false,
    val endAtEpochMs: Long? = null,
    val recipeId: String? = null,
    val stepIndex: Int? = null,
    val stepTimerIndex: Int? = null,
    val promptDismissed: Boolean = false,
    val originalSec: Int? = null
)

@Immutable
@Serializable
data class ShoppingItem(
    val id: String,
    val name: String,
    val amount: Double? = null,
    val maxAmount: Double? = null,
    val unit: String = "",
    val checked: Boolean = false,
    val recipeTitle: String? = null,
    val recipeTitles: List<String> = emptyList()
) {
    val allRecipeTitles: List<String>
        get() = (recipeTitles + listOfNotNull(recipeTitle))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    val displayRecipeLabel: String?
        get() = allRecipeTitles.takeIf { it.isNotEmpty() }?.joinToString(" + ")
}

const val MAX_SERVINGS = 20
const val MAX_INGREDIENT_AMOUNT = 100_000.0
const val MAX_TIMER_DURATION_SEC = 86_400 * 7
const val MAX_SHARED_IMPORT_CHARS = 32_000

fun truncateSharedImportText(raw: String, maxChars: Int = MAX_SHARED_IMPORT_CHARS): Pair<String, Boolean> {
    val safeLimit = maxChars.coerceAtLeast(1)
    return if (raw.length > safeLimit) {
        raw.take(safeLimit) to true
    } else {
        raw to false
    }
}

fun computeAdjustedServings(current: Int, delta: Int, maxServings: Int = MAX_SERVINGS): Int {
    if (delta == 0) return current.coerceAtLeast(1)
    val next = current + delta
    return when {
        delta > 0 -> if (current >= maxServings) current else next.coerceAtMost(maxServings)
        else -> next.coerceAtLeast(1)
    }
}

@Serializable
enum class ShoppingAisle(val label: String) {
    ORTOFRUTTA("Ortofrutta"),
    LATTICINI("Latticini & Uova"),
    CARNE_PESCE("Carne & Pesce"),
    DISPENSA("Dispensa"),
    ALTRO("Altro")
}

enum class ShoppingGroupMode(val label: String) {
    ALL("Tutti"),
    AISLE("Per corsia"),
    RECIPE("Per ricetta")
}

enum class AiRefinePreset(val label: String, val instruction: String) {
    VEGETARIAN("Vegetariana", "Rendi questa ricetta completamente vegetariana mantenendo gusto ed equilibrio."),
    LACTOSE_FREE("Senza lattosio", "Adatta questa ricetta in versione senza lattosio con sostituzioni gustose e pratiche."),
    LIGHTER("Più leggera", "Rendi questa ricetta più leggera riducendo grassi e calorie senza sacrificare il sapore."),
    FASTER("Più veloce (≤ 20 min)", "Semplifica e velocizza la ricetta in modo che si prepari in massimo 20 minuti."),
    SUBSTITUTE("Sostituisci ingrediente", "Proponi una variante sostituendo l'ingrediente che ti indico sotto."),
    INTEGRATE_NOTES("Integra i miei appunti", "Riscrivi la ricetta integrando stabilmente nei passaggi e nelle dosi tutti i miei appunti personali.")
}

data class RecipeSuggestion(
    val recipe: Recipe,
    val matchedIngredients: List<String> = emptyList(),
    val reason: String
)

@Serializable
enum class LibrarySortOrder(val label: String) {
    RECENT("Più recenti"),
    NAME("Nome A–Z"),
    TIME("Tempo"),
    LAST_COOKED("Ultime cucinate"),
    MOST_COOKED("Più cucinate")
}

@Immutable
data class KitchenStats(
    val totalActive: Int,
    val archivedCount: Int,
    val totalCookedCount: Int,
    val triedCount: Int,
    val neverCookedCount: Int,
    val topCooked: List<Recipe>,
    val recentCooked: List<Recipe>
)

fun computeKitchenStats(recipes: List<Recipe>): KitchenStats {
    val active = recipes.filter { !it.archived }
    val archivedCount = recipes.size - active.size
    val tried = active.filter { it.cookedCount > 0 }
    val totalCookedCount = active.sumOf { it.cookedCount.coerceAtLeast(0) }
    val topCooked = tried
        .sortedWith(
            compareByDescending<Recipe> { it.cookedCount }
                .thenByDescending { it.lastCookedAt ?: Long.MIN_VALUE }
                .thenByDescending { it.createdAt }
        )
        .take(5)
    val recentCooked = active
        .filter { it.lastCookedAt != null }
        .sortedByDescending { it.lastCookedAt ?: Long.MIN_VALUE }
        .take(5)
    return KitchenStats(
        totalActive = active.size,
        archivedCount = archivedCount,
        totalCookedCount = totalCookedCount,
        triedCount = tried.size,
        neverCookedCount = (active.size - tried.size).coerceAtLeast(0),
        topCooked = topCooked,
        recentCooked = recentCooked
    )
}

@Immutable
@Serializable
data class ShoppingFrequentItem(
    val name: String,
    val amount: Double? = null,
    val maxAmount: Double? = null,
    val unit: String = "",
    val count: Int = 1,
    val lastUsedAt: Long = 0L
)

fun recordFrequentShoppingItem(
    history: List<ShoppingFrequentItem>,
    item: ShoppingItem,
    nowMs: Long = System.currentTimeMillis(),
    maxSize: Int = 40
): List<ShoppingFrequentItem> {
    val key = normalizeShoppingNameKey(item.name)
    if (key.isEmpty()) return history
    val existingIdx = history.indexOfFirst { normalizeShoppingNameKey(it.name) == key }
    val updated = if (existingIdx >= 0) {
        val prev = history[existingIdx]
        val merged = prev.copy(
            name = item.name.trim().ifEmpty { prev.name },
            amount = item.amount ?: prev.amount,
            maxAmount = if (item.amount != null) item.maxAmount else prev.maxAmount,
            unit = if (item.unit.isNotBlank() || item.amount != null) item.unit else prev.unit,
            count = prev.count + 1,
            lastUsedAt = maxOf(prev.lastUsedAt, nowMs)
        )
        history.toMutableList().apply { set(existingIdx, merged) }
    } else {
        history + ShoppingFrequentItem(
            name = item.name.trim(),
            amount = item.amount,
            maxAmount = item.maxAmount,
            unit = item.unit,
            count = 1,
            lastUsedAt = nowMs
        )
    }
    return updated
        .sortedWith(
            compareByDescending<ShoppingFrequentItem> { it.count }
                .thenByDescending { it.lastUsedAt }
        )
        .take(maxSize.coerceAtLeast(1))
}

fun suggestFrequentShoppingItems(
    history: List<ShoppingFrequentItem>,
    activeShoppingItems: List<ShoppingItem>,
    query: String = "",
    limit: Int = 8
): List<ShoppingFrequentItem> {
    if (history.isEmpty() || limit <= 0) return emptyList()
    // Exclude any item already in the shopping list (whether pending or already checked in cart, matching singular/plural)
    val presentKeys = activeShoppingItems
        .mapTo(HashSet()) { normalizeShoppingNameKey(it.name) }
    val normQuery = normalizeForSearch(query)
    return history
        .filter { freq ->
            val key = normalizeShoppingNameKey(freq.name)
            key.isNotEmpty() &&
                key !in presentKeys &&
                (normQuery.isEmpty() || normalizeForSearch(freq.name).contains(normQuery))
        }
        .sortedWith(
            compareByDescending<ShoppingFrequentItem> { it.count }
                .thenByDescending { it.lastUsedAt }
        )
        .take(limit)
}

fun toggleSelectAllFiltered(
    currentSelected: Set<String>,
    filteredIds: Set<String>
): Set<String> {
    if (filteredIds.isEmpty()) return currentSelected
    val allFilteredSelected = filteredIds.all { it in currentSelected }
    return if (allFilteredSelected) currentSelected - filteredIds else currentSelected + filteredIds
}

fun computeHiddenSelectedCount(
    selectedIds: Set<String>,
    visibleFilteredIds: Set<String>
): Int = selectedIds.count { it !in visibleFilteredIds }

fun resolveResumeCookShortcutTarget(
    recipes: List<Recipe>,
    cookStepMap: Map<String, Int>,
    lastActiveRecipeId: String?
): Pair<Recipe, Int>? {
    val activeById = recipes.filter { !it.archived && it.steps.isNotEmpty() }.associateBy { it.id }
    if (activeById.isEmpty()) return null
    val primary = lastActiveRecipeId?.let { activeById[it] }
    if (primary != null) {
        val step = (cookStepMap[primary.id] ?: 0).coerceIn(0, (primary.steps.size - 1).coerceAtLeast(0))
        return primary to step
    }
    val fallbackEntry = cookStepMap.entries.firstOrNull { (id, step) -> step > 0 && id in activeById } ?: return null
    val fallbackRecipe = activeById[fallbackEntry.key] ?: return null
    val step = fallbackEntry.value.coerceIn(0, (fallbackRecipe.steps.size - 1).coerceAtLeast(0))
    return fallbackRecipe to step
}

@Serializable
data class FogliaUserPrefs(
    val darkThemeOverride: Boolean? = null,
    val servingsMap: Map<String, Int> = emptyMap(),
    val checkedIngs: Map<String, Set<Int>> = emptyMap(),
    val checkedStepIngs: Map<String, Set<String>> = emptyMap(),
    val libraryGridMode: Boolean = false,
    val librarySortOrder: LibrarySortOrder = LibrarySortOrder.RECENT,
    val repeatExpiredTimerAlert: Boolean = true,
    val shoppingAisleOverrides: Map<String, ShoppingAisle> = emptyMap(),
    val cookStepMap: Map<String, Int> = emptyMap(),
    val lastActiveCookRecipeId: String? = null,
    val ttsSpeechRate: Float = 1.0f,
    val frequentShoppingItems: List<ShoppingFrequentItem> = emptyList(),
    val notifPermissionRequested: Boolean = false
)

fun stepIngredientKey(stepIndex: Int, ingIndex: Int): String = "$stepIndex:$ingIndex"

fun ingredientUsedInMultipleStepsOrPartial(recipe: Recipe, ingIndex: Int): Boolean {
    val matchingSteps = recipe.steps.withIndex().filter { (_, st) -> ingIndex in st.ingIndices }
    if (matchingSteps.size > 1) return true
    val single = matchingSteps.firstOrNull() ?: return false
    val ing = recipe.ingredients.getOrNull(ingIndex) ?: return false
    val frac = single.value.ingFractions[ingIndex] ?: detectStepIngredientFraction(single.value.text, ing)
    return frac != null && frac < 0.999
}

fun isStepIngredientChecked(
    recipe: Recipe,
    stepIndex: Int,
    ingIndex: Int,
    globalChecked: Set<Int>,
    stepChecked: Set<String>
): Boolean {
    return if (ingredientUsedInMultipleStepsOrPartial(recipe, ingIndex)) {
        ingIndex in globalChecked || stepIngredientKey(stepIndex, ingIndex) in stepChecked
    } else {
        ingIndex in globalChecked
    }
}

fun toggleStepIngredientState(
    recipe: Recipe,
    stepIndex: Int,
    ingIndex: Int,
    globalChecked: Set<Int>,
    stepChecked: Set<String>
): Pair<Set<Int>, Set<String>> {
    if (!ingredientUsedInMultipleStepsOrPartial(recipe, ingIndex)) {
        val nextGlobal = if (ingIndex in globalChecked) globalChecked - ingIndex else globalChecked + ingIndex
        return nextGlobal to stepChecked
    }
    val occurrences = recipe.steps.indices.filter { ingIndex in recipe.steps[it].ingIndices }
    val key = stepIngredientKey(stepIndex, ingIndex)
    if (ingIndex in globalChecked) {
        // Was globally checked: uncheck only this step occurrence, keep remaining occurrences checked
        val nextGlobal = globalChecked - ingIndex
        val otherKeys = occurrences.filter { it != stepIndex }.map { stepIngredientKey(it, ingIndex) }
        val nextStep = (stepChecked - key) + otherKeys
        return nextGlobal to nextStep
    }
    val nextStep = if (key in stepChecked) stepChecked - key else stepChecked + key
    val allOccurrencesChecked = occurrences.isNotEmpty() && occurrences.all { stepIngredientKey(it, ingIndex) in nextStep }
    return if (allOccurrencesChecked) {
        val cleanedStep = nextStep.filterNot { it.endsWith(":$ingIndex") }.toSet()
        (globalChecked + ingIndex) to cleanedStep
    } else {
        globalChecked to nextStep
    }
}

enum class ShoppingPreselectSkipReason(val badge: String) {
    CHECKED_IN_RECIPE("già spuntato"),
    ALREADY_IN_LIST("già in lista")
}

fun computeAddToShoppingPreselection(
    recipe: Recipe,
    checkedIndices: Set<Int>,
    existingShoppingItems: List<ShoppingItem>
): Pair<Set<Int>, Map<Int, ShoppingPreselectSkipReason>> {
    val activeListNames = existingShoppingItems
        .filter { !it.checked }
        .mapTo(HashSet()) { normalizeShoppingNameKey(it.name) }
    val preselected = linkedSetOf<Int>()
    val skippedReasons = linkedMapOf<Int, ShoppingPreselectSkipReason>()
    recipe.ingredients.forEachIndexed { idx, ing ->
        when {
            idx in checkedIndices -> skippedReasons[idx] = ShoppingPreselectSkipReason.CHECKED_IN_RECIPE
            normalizeShoppingNameKey(ing.name) in activeListNames -> skippedReasons[idx] = ShoppingPreselectSkipReason.ALREADY_IN_LIST
            else -> preselected += idx
        }
    }
    return preselected to skippedReasons
}

fun restoreRecipeCookedStats(
    recipes: List<Recipe>,
    recipeId: String,
    previousLastCookedAt: Long?,
    previousCookedCount: Int
): List<Recipe> = recipes.map { r ->
    if (r.id == recipeId) {
        r.copy(lastCookedAt = previousLastCookedAt, cookedCount = previousCookedCount)
    } else r
}

data class ParsedRecipeResult(
    val recipe: Recipe,
    val unrecognizedIngredients: List<String> = emptyList(),
    val ignoredSubheaders: List<String> = emptyList()
)

fun formatScaledAmount(amount: Double?, factor: Double, allowFractions: Boolean = true): String {
    if (amount == null || !amount.isFinite()) return ""
    val value = amount * factor
    if (!value.isFinite() || value <= 0.0) return "0"

    if (allowFractions && value < 10.0) {
        val whole = value.toInt()
        val frac = value - whole
        val fracSymbol = when {
            abs(frac - 0.125) < 0.025 -> "⅛"
            abs(frac - 0.25) < 0.035 -> "¼"
            abs(frac - (1.0 / 3.0)) < 0.035 -> "⅓"
            abs(frac - 0.5) < 0.035 -> "½"
            abs(frac - (2.0 / 3.0)) < 0.035 -> "⅔"
            abs(frac - 0.75) < 0.035 -> "¾"
            else -> null
        }
        if (fracSymbol != null) {
            return if (whole == 0) fracSymbol else "$whole$fracSymbol"
        }
    }

    val rounded = (value * 10.0).roundToInt() / 10.0
    if (rounded <= 0.0) {
        return "0,1"
    }
    return if (rounded == rounded.roundToInt().toDouble()) {
        rounded.roundToInt().toString()
    } else {
        rounded.toString().replace('.', ',')
    }
}

fun formatExactAmount(amount: Double?): String {
    if (amount == null || !amount.isFinite()) return ""
    if (amount == amount.toLong().toDouble()) {
        return amount.toLong().toString()
    }
    // Preserve full precision up to 4 decimals without trailing zeros, using Italian comma
    val formatted = String.format(java.util.Locale.US, "%.4f", amount)
        .trimEnd('0')
        .trimEnd('.')
    return formatted.replace('.', ',')
}

fun formatExactIngredientLine(ing: Ingredient): String {
    val minStr = formatExactAmount(ing.amount)
    val maxStr = formatExactAmount(ing.maxAmount)
    val amountPart = when {
        minStr.isNotEmpty() && maxStr.isNotEmpty() -> "$minStr-$maxStr"
        minStr.isNotEmpty() -> minStr
        else -> ""
    }
    return listOf(amountPart, ing.unit, ing.name).filter { it.isNotBlank() }.joinToString(" ")
}

fun formatIngredientQuantity(ing: Ingredient, factor: Double = 1.0): String {
    val scaledMin = ing.amount?.times(factor)
    val scaledMax = ing.maxAmount?.times(factor)
    val lowerUnit = ing.unit.trim().lowercase()

    val (effMin, effMax, effUnit, useFractions) = when {
        scaledMin != null && scaledMin >= 1000.0 && (lowerUnit == "g" || lowerUnit == "gr") ->
            listOf(scaledMin / 1000.0, scaledMax?.div(1000.0), "kg", false)
        scaledMin != null && scaledMin >= 1000.0 && lowerUnit == "ml" ->
            listOf(scaledMin / 1000.0, scaledMax?.div(1000.0), "l", false)
        else ->
            listOf(scaledMin, scaledMax, ing.unit, true)
    }

    val minVal = effMin as Double?
    val maxVal = effMax as Double?
    val unitStr = effUnit as String
    val allowFrac = useFractions as Boolean

    val minStr = formatScaledAmount(minVal, 1.0, allowFractions = allowFrac)
    val maxStr = formatScaledAmount(maxVal, 1.0, allowFractions = allowFrac)
    val amountPart = when {
        minStr.isNotEmpty() && maxStr.isNotEmpty() -> "$minStr–$maxStr"
        minStr.isNotEmpty() -> minStr
        else -> ""
    }
    return listOf(amountPart, unitStr).filter { it.isNotBlank() }.joinToString(" ")
}

private fun stepFractionLabel(fraction: Double): String = when {
    abs(fraction - 0.5) < 0.04 -> "metà"
    abs(fraction - (1.0 / 3.0)) < 0.04 -> "⅓"
    abs(fraction - (2.0 / 3.0)) < 0.04 -> "⅔"
    abs(fraction - 0.25) < 0.04 -> "¼"
    abs(fraction - 0.75) < 0.04 -> "¾"
    else -> formatScaledAmount(fraction, 1.0)
}

private val PARTIAL_FRACTION_PATTERNS: List<Pair<Regex, Double>> = listOf(
    Regex("""(?:la\s+)?met[aà](?:\s+(?:del|della|dello|dei|degli|delle|di|d['’]))?\s*$""", RegexOption.IGNORE_CASE) to 0.5,
    Regex("""(?:un\s+)?terzo(?:\s+(?:del|della|dello|dei|degli|delle|di|d['’]))?\s*$""", RegexOption.IGNORE_CASE) to (1.0 / 3.0),
    Regex("""(?:due\s+)terzi(?:\s+(?:del|della|dello|dei|degli|delle|di|d['’]))?\s*$""", RegexOption.IGNORE_CASE) to (2.0 / 3.0),
    Regex("""(?:un\s+)?quarto(?:\s+(?:del|della|dello|dei|degli|delle|di|d['’]))?\s*$""", RegexOption.IGNORE_CASE) to 0.25,
    Regex("""(?:tre\s+)quarti(?:\s+(?:del|della|dello|dei|degli|delle|di|d['’]))?\s*$""", RegexOption.IGNORE_CASE) to 0.75,
    Regex("""(?:½|1/2)\s+(?:del|della|dello|dei|degli|delle|di|d['’])\s*$""", RegexOption.IGNORE_CASE) to 0.5,
    Regex("""(?:⅓|1/3)\s+(?:del|della|dello|dei|degli|delle|di|d['’])\s*$""", RegexOption.IGNORE_CASE) to (1.0 / 3.0),
    Regex("""(?:⅔|2/3)\s+(?:del|della|dello|dei|degli|delle|di|d['’])\s*$""", RegexOption.IGNORE_CASE) to (2.0 / 3.0),
    Regex("""(?:¼|1/4)\s+(?:del|della|dello|dei|degli|delle|di|d['’])\s*$""", RegexOption.IGNORE_CASE) to 0.25,
    Regex("""(?:¾|3/4)\s+(?:del|della|dello|dei|degli|delle|di|d['’])\s*$""", RegexOption.IGNORE_CASE) to 0.75
)

private val WORD_TOKEN_REGEX = Regex("""[\p{L}]+""")

private val INGREDIENT_STOPWORDS = setOf(
    "di", "del", "della", "dello", "dei", "degli", "delle",
    "da", "con", "in", "al", "alla", "allo", "ai", "agli", "alle",
    "per", "fresco", "fresca", "freschi", "fresche", "secco", "secca",
    "tritato", "grattugiato", "intero", "intera", "fine", "grosso", "qb"
)

private val ITALIAN_STEM_DISAMBIGUATION = mapOf(
    "pesce" to "pesc#m",
    "pesci" to "pesc#m",
    "pesca" to "pesc#f",
    "pesche" to "pesc#f",
    "grano" to "gran#m",
    "grani" to "gran#m",
    "grana" to "gran#f"
)

internal fun italianWordStem(normalizedToken: String): String {
    ITALIAN_STEM_DISAMBIGUATION[normalizedToken]?.let { return it }
    return when {
        normalizedToken.length >= 6 && (normalizedToken.endsWith("cia") || normalizedToken.endsWith("gia") || normalizedToken.endsWith("gie")) ->
            normalizedToken.dropLast(2)
        normalizedToken.length >= 5 && (normalizedToken.endsWith("ghi") || normalizedToken.endsWith("ghe") || normalizedToken.endsWith("chi") || normalizedToken.endsWith("che")) ->
            normalizedToken.dropLast(2)
        normalizedToken.length >= 5 && normalizedToken.endsWith("io") ->
            normalizedToken.dropLast(2)
        normalizedToken.length >= 4 && normalizedToken.last() in charArrayOf('a', 'e', 'i', 'o') ->
            normalizedToken.dropLast(1)
        else -> normalizedToken
    }
}

data class ParsedIngredientLines(
    val ingredients: List<Ingredient>,
    val skippedSubheaders: List<String> = emptyList()
)

fun parseIngredientLines(rawText: String): ParsedIngredientLines {
    val ingredients = mutableListOf<Ingredient>()
    val skipped = mutableListOf<String>()
    rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (isIngredientSubheader(line)) {
            skipped += line
        } else {
            ingredients += parseIngredientLine(line)
        }
    }
    return ParsedIngredientLines(ingredients = ingredients, skippedSubheaders = skipped)
}

fun sortTimersByUrgency(timers: List<ActiveTimer>): List<ActiveTimer> =
    timers.sortedWith(
        compareBy<ActiveTimer>(
            { t ->
                when {
                    t.finished -> 0
                    t.running -> 1
                    else -> 2
                }
            },
            { t -> t.remainingSec }
        )
    )

fun findDuplicateRecipeByTitle(recipes: List<Recipe>, title: String): Recipe? {
    val key = normalizeForSearch(title)
    if (key.isBlank()) return null
    return recipes.firstOrNull { normalizeForSearch(it.title) == key }
}

fun preserveStepNotesForReplacement(
    oldSteps: List<RecipeStep>,
    newSteps: List<RecipeStep>
): List<RecipeStep> {
    if (oldSteps.isEmpty() || newSteps.isEmpty()) return newSteps
    val oldNormalized = oldSteps.map { normalizeStepForMatching(it.text) }
    val newNormalized = newSteps.map { normalizeStepForMatching(it.text) }

    val usedOldIndices = mutableSetOf<Int>()
    val matchedNotes = arrayOfNulls<String>(newSteps.size)

    // Pass 1: exact normalized text match
    // Group identical normalized texts so duplicate steps with equal count pair 1-to-1 in order,
    // and when counts differ we prefer old steps that carry a non-blank note.
    val newIndicesByText = linkedMapOf<String, MutableList<Int>>()
    val oldIndicesByText = linkedMapOf<String, MutableList<Int>>()
    for (newIdx in newNormalized.indices) {
        if (newSteps[newIdx].note.isNotBlank()) {
            matchedNotes[newIdx] = newSteps[newIdx].note
            continue
        }
        newIndicesByText.getOrPut(newNormalized[newIdx]) { mutableListOf() }.add(newIdx)
    }
    for (oldIdx in oldNormalized.indices) {
        oldIndicesByText.getOrPut(oldNormalized[oldIdx]) { mutableListOf() }.add(oldIdx)
    }
    for ((textKey, newIdxs) in newIndicesByText) {
        val oldIdxs = oldIndicesByText[textKey] ?: continue
        if (oldIdxs.size == newIdxs.size) {
            // Same number of identical steps: pair by relative position
            for (k in newIdxs.indices) {
                val oIdx = oldIdxs[k]
                val nIdx = newIdxs[k]
                usedOldIndices += oIdx
                val note = oldSteps[oIdx].note
                if (note.isNotBlank()) matchedNotes[nIdx] = note
            }
        } else {
            // Different counts (e.g. duplicate removed/reworded): prioritize old steps carrying a note
            val prioritizedOld = oldIdxs.sortedByDescending { if (oldSteps[it].note.isNotBlank()) 1 else 0 }
            val pairs = minOf(newIdxs.size, prioritizedOld.size)
            for (k in 0 until pairs) {
                val oIdx = prioritizedOld[k]
                val nIdx = newIdxs[k]
                usedOldIndices += oIdx
                val note = oldSteps[oIdx].note
                if (note.isNotBlank()) matchedNotes[nIdx] = note
            }
        }
    }

    // Pass 2: high token-similarity match for mildly edited steps that carry a note
    for (newIdx in newNormalized.indices) {
        if (matchedNotes[newIdx] != null) continue
        val newTokens = stepWordTokens(newNormalized[newIdx])
        if (newTokens.isEmpty()) continue
        var bestIdx = -1
        var bestScore = 0.0
        for (oldIdx in oldSteps.indices) {
            if (oldIdx in usedOldIndices || oldSteps[oldIdx].note.isBlank()) continue
            val oldTokens = stepWordTokens(oldNormalized[oldIdx])
            if (oldTokens.isEmpty()) continue
            val inter = newTokens.intersect(oldTokens).size.toDouble()
            val union = newTokens.union(oldTokens).size.toDouble()
            val score = if (union > 0) inter / union else 0.0
            if (score >= 0.5 && score > bestScore) {
                bestScore = score
                bestIdx = oldIdx
            }
        }
        if (bestIdx >= 0) {
            usedOldIndices += bestIdx
            matchedNotes[newIdx] = oldSteps[bestIdx].note
        }
    }

    // Pass 3: index fallback if same step count and still unmatched
    if (oldSteps.size == newSteps.size) {
        for (i in newSteps.indices) {
            if (matchedNotes[i] == null && i !in usedOldIndices && oldSteps[i].note.isNotBlank()) {
                usedOldIndices += i
                matchedNotes[i] = oldSteps[i].note
            }
        }
    }

    return newSteps.mapIndexed { idx, step ->
        val note = matchedNotes[idx].orEmpty()
        if (note.isNotBlank() && step.note.isBlank()) step.copy(note = note) else step
    }
}

fun mergeReplacementRecipe(existing: Recipe, incoming: Recipe): Recipe {
    val preservedSource = if (
        incoming.source.isBlank() ||
        incoming.source == "Da AI" ||
        (existing.source == "Personale" && incoming.source.startsWith("Da "))
    ) {
        existing.source
    } else {
        incoming.source
    }
    return existing.copy(
        title = incoming.title,
        category = incoming.category,
        source = preservedSource,
        timeMin = incoming.timeMin,
        baseServings = incoming.baseServings,
        ingredients = incoming.ingredients,
        steps = preserveStepNotesForReplacement(existing.steps, incoming.steps),
        tags = incoming.tags.ifEmpty { existing.tags },
        note = incoming.note.ifBlank { existing.note }
    )
}

private fun significantIngredientStems(ingredient: Ingredient): List<String> {
    return WORD_TOKEN_REGEX.findAll(normalizeForSearch(ingredient.name))
        .map { it.value }
        .filter { it.length >= 4 && it !in INGREDIENT_STOPWORDS }
        .map { italianWordStem(it) }
        .distinct()
        .toList()
}

private fun findIngredientMatchStartInStep(stepText: String, ingredient: Ingredient): Int? {
    val ingStems = significantIngredientStems(ingredient)
    if (ingStems.isEmpty()) return null
    val stemSet = ingStems.toHashSet()
    val normalizedStep = normalizeForSearch(stepText)
    for (match in WORD_TOKEN_REGEX.findAll(normalizedStep)) {
        val word = match.value
        if (word.length >= 4 && italianWordStem(word) in stemSet) {
            return match.range.first
        }
    }
    return null
}

fun detectStepIngredientFraction(stepText: String, ingredient: Ingredient): Double? {
    val normalizedStep = normalizeForSearch(stepText)
    val kwIdx = findIngredientMatchStartInStep(stepText, ingredient) ?: return null
    if (kwIdx <= 0) return null
    val prefixWindow = normalizedStep.substring((kwIdx - 28).coerceAtLeast(0), kwIdx)
    for ((regex, fraction) in PARTIAL_FRACTION_PATTERNS) {
        if (regex.containsMatchIn(prefixWindow)) {
            return fraction
        }
    }
    return null
}

fun formatStepIngredientQuantity(ing: Ingredient, factor: Double, stepFraction: Double?): String {
    if (stepFraction == null || ing.amount == null || stepFraction <= 0.0 || stepFraction >= 1.0) {
        return formatIngredientQuantity(ing, factor)
    }
    val partialQty = formatIngredientQuantity(ing, factor * stepFraction)
    val totalQty = formatIngredientQuantity(ing, factor)
    if (partialQty.isBlank() || totalQty.isBlank()) return totalQty
    return "$partialQty (${stepFractionLabel(stepFraction)} di $totalQty)"
}

fun formatClock(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return when {
        s >= 86_400 -> {
            val d = s / 86_400
            val rem = s % 86_400
            val h = rem / 3600
            val m = (rem % 3600) / 60
            val r = rem % 60
            "${d}g %02d:%02d:%02d".format(h, m, r)
        }
        s >= 3600 -> {
            val h = s / 3600
            val m = (s % 3600) / 60
            val r = s % 60
            "%d:%02d:%02d".format(h, m, r)
        }
        else -> {
            val m = s / 60
            val r = s % 60
            "%02d:%02d".format(m, r)
        }
    }
}

fun formatDurationShort(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return when {
        s < 60 -> "$s sec"
        s >= 86_400 -> {
            val d = s / 86_400
            val h = (s % 86_400) / 3600
            if (h == 0) {
                if (d == 1) "1 giorno" else "$d giorni"
            } else {
                "${d}g ${h}h"
            }
        }
        s >= 3600 -> {
            val h = s / 3600
            val m = (s % 3600) / 60
            if (m == 0) "${h}h" else "${h}h ${m}m"
        }
        s % 60 == 0 -> "${s / 60} min"
        else -> "${s / 60}m ${s % 60}s"
    }
}

fun formatDurationSpoken(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val d = s / 86_400
    val h = (s % 86_400) / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    val parts = buildList {
        if (d > 0) add(if (d == 1) "1 giorno" else "$d giorni")
        if (h > 0) add(if (h == 1) "1 ora" else "$h ore")
        if (m > 0) add(if (m == 1) "1 minuto" else "$m minuti")
        if (r > 0 && d == 0) add(if (r == 1) "1 secondo" else "$r secondi")
    }
    return when (parts.size) {
        0 -> "0 secondi"
        1 -> parts[0]
        else -> parts.dropLast(1).joinToString(", ") + " e " + parts.last()
    }
}

private val DIACRITICS_REGEX = Regex("""\p{Mn}+""")

fun normalizeForSearch(text: String): String {
    if (text.isBlank()) return ""
    val decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
    return DIACRITICS_REGEX.replace(decomposed, "").lowercase()
}

fun sortRecipesByName(recipes: List<Recipe>): List<Recipe> {
    return recipes.sortedWith(
        compareBy<Recipe> { normalizeForSearch(it.title) }.thenBy { it.title }
    )
}

/**
 * Groups all tags across [recipes] by normalized key (`normalizeForSearch`), returning
 * `(normalizedKey, displayLabel)` pairs sorted alphabetically without accent/case duplicates.
 */
fun collectNormalizedLibraryTags(recipes: List<Recipe>): List<Pair<String, String>> {
    val countsByKey = linkedMapOf<String, LinkedHashMap<String, Int>>()
    for (r in recipes) {
        for (rawTag in r.tags) {
            val trimmed = rawTag.trim()
            val key = normalizeForSearch(trimmed)
            if (key.isEmpty()) continue
            val variants = countsByKey.getOrPut(key) { linkedMapOf() }
            variants[trimmed] = (variants[trimmed] ?: 0) + 1
        }
    }
    return countsByKey.entries
        .map { (key, variants) ->
            val bestLabel = variants.entries.maxByOrNull { it.value }?.key ?: key
            key to bestLabel
        }
        .sortedBy { it.first }
}

fun recipeHasNormalizedTag(recipe: Recipe, normalizedTagKey: String): Boolean {
    return recipe.tags.any { normalizeForSearch(it) == normalizedTagKey }
}

fun matchesRecipeSearch(recipe: Recipe, query: String): Boolean {
    val normalizedQuery = normalizeForSearch(query)
    if (normalizedQuery.isEmpty()) return true
    val terms = normalizedQuery.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return true

    val searchableFields = buildList {
        add(normalizeForSearch(recipe.title))
        add(normalizeForSearch(recipe.category))
        if (recipe.note.isNotBlank()) add(normalizeForSearch(recipe.note))
        recipe.ingredients.forEach { add(normalizeForSearch(it.name)) }
        recipe.tags.forEach { add(normalizeForSearch(it)) }
        recipe.steps.forEach { st ->
            add(normalizeForSearch(st.text))
            if (st.note.isNotBlank()) add(normalizeForSearch(st.note))
        }
    }
    val searchableStems = lazy {
        searchableFields.flatMapTo(HashSet()) { field ->
            WORD_TOKEN_REGEX.findAll(field).map { italianWordStem(it.value) }
        }
    }
    return terms.all { term ->
        searchableFields.any { it.contains(term) } ||
            (term.length >= 4 && italianWordStem(term) in searchableStems.value)
    }
}

fun updatedServingsAfterRecipeEdit(
    currentServingsMap: Map<String, Int>,
    previous: Recipe?,
    updated: Recipe
): Map<String, Int> {
    return if (previous != null && previous.baseServings != updated.baseServings) {
        currentServingsMap - updated.id
    } else {
        currentServingsMap
    }
}

fun remapCheckedIngredientsAfterEdit(
    previous: List<Ingredient>,
    updated: List<Ingredient>,
    checkedIndices: Set<Int>
): Set<Int> {
    if (checkedIndices.isEmpty() || updated.isEmpty()) return emptySet()
    if (previous == updated) {
        return checkedIndices.filter { it in updated.indices }.toSet()
    }
    val usedNewIndices = mutableSetOf<Int>()
    val remapped = mutableSetOf<Int>()
    val newKeys = updated.map { normalizeForSearch(it.name) }

    for (oldIdx in checkedIndices.sorted()) {
        val oldIng = previous.getOrNull(oldIdx) ?: continue
        val oldKey = normalizeForSearch(oldIng.name)
        if (oldKey.isEmpty()) continue
        // Prefer exact name + unit match, fallback to name match
        val exactMatch = updated.indices.firstOrNull { idx ->
            idx !in usedNewIndices && newKeys[idx] == oldKey &&
                canonicalShoppingUnit(updated[idx].unit) == canonicalShoppingUnit(oldIng.unit)
        }
        val nameMatch = exactMatch ?: updated.indices.firstOrNull { idx ->
            idx !in usedNewIndices && newKeys[idx] == oldKey
        }
        if (nameMatch != null) {
            usedNewIndices += nameMatch
            remapped += nameMatch
        }
    }
    return remapped
}

fun formatStepTimerLabel(
    recipeTitle: String,
    stepIndex: Int,
    timerSubIndex: Int? = null,
    totalStepTimers: Int = 1,
    maxTitleLength: Int = 36
): String {
    val cleanTitle = recipeTitle.trim().replace(Regex("""\s+"""), " ")
    val displayTitle = if (cleanTitle.length > maxTitleLength) {
        cleanTitle.take(maxTitleLength - 1).trimEnd() + "…"
    } else {
        cleanTitle
    }
    val stepPart = if (totalStepTimers > 1 && timerSubIndex != null) {
        "Passo ${stepIndex + 1}.${timerSubIndex + 1}"
    } else {
        "Passo ${stepIndex + 1}"
    }
    return if (displayTitle.isNotEmpty()) "$stepPart · $displayTitle" else stepPart
}

private val LEADING_NUMBER_REGEX = Regex("""^$NUM_TOKEN""")

fun isIngredientSubheader(rawLine: String): Boolean {
    val trimmed = rawLine.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("###") || trimmed.startsWith("####")) return true
    val clean = trimmed
        .replace(Regex("""^(?:[-•]\s*|\*\s+)"""), "")
        .replace("**", "")
        .replace("__", "")
        .trim()
    if (clean.isEmpty()) return false
    if (clean.endsWith(":") && !LEADING_NUMBER_REGEX.containsMatchIn(clean)) {
        return true
    }
    val isWholeLineBold = trimmed.startsWith("**") && trimmed.endsWith("**") && trimmed.length > 4
    if (isWholeLineBold && clean.lowercase().startsWith("per ") && !LEADING_NUMBER_REGEX.containsMatchIn(clean)) {
        return true
    }
    return false
}

private const val NUM_TOKEN = """(?:\d+\s+[½¼¾⅓⅔⅛]|\d+[½¼¾⅓⅔⅛]|\d+\s+\d+/\d+|\d+/\d+|[1-9]\d{0,2}(?:\.\d{3})+(?:,\d+)?|\d+(?:[.,]\d+)?|[½¼¾⅓⅔⅛])"""

private val UNIT_LIST = listOf(
    "tablespoons", "tablespoon", "teaspoons", "teaspoon",
    "chilogrammi", "chilogrammo", "millilitri", "millilitro",
    "centilitri", "centilitro", "decilitri", "decilitro",
    "cucchiaini", "cucchiaino", "cucchiai", "cucchiaio",
    "bicchieri", "bicchiere", "mazzetti", "mazzetto",
    "spicchi", "spicchio", "rametti", "rametto",
    "filetti", "filetto", "vasetti", "vasetto",
    "bustine", "bustina", "scatole", "scatola",
    "lattine", "lattina", "pizzichi", "pizzico",
    "manciate", "manciata",
    "ciuffi", "ciuffo", "foglie", "foglia",
    "grammi", "grammo", "litri", "litro", "chili", "chilo", "etti", "etto",
    "tazze", "tazza", "fette", "fetta",
    "pezzi", "pezzo", "prese", "presa",
    "fl oz", "pints", "pint", "cups", "cup",
    "tbsp", "tsp", "lbs", "lb", "oz",
    "latta", "pz", "kg", "mg", "gr", "ml", "cl", "dl", "lt", "g", "l"
).joinToString("|")

private fun normalizeExtendedMetricUnit(
    amount: Double?,
    maxAmount: Double?,
    unit: String
): Triple<Double?, Double?, String> {
    val low = unit.trim().lowercase().replace(Regex("""\s+"""), " ")
    return when (low) {
        "etto", "etti" -> {
            val newAmt = amount?.let { (it * 100.0).takeIf { v -> v.isFinite() && v <= MAX_INGREDIENT_AMOUNT } }
            val newMax = maxAmount?.let { (it * 100.0).takeIf { v -> v.isFinite() && v <= MAX_INGREDIENT_AMOUNT } }
            if (amount != null && newAmt == null) Triple(amount, maxAmount, unit)
            else Triple(newAmt, newMax, "g")
        }
        "grammo", "grammi" -> Triple(amount, maxAmount, "g")
        "chilogrammo", "chilogrammi", "chilo", "chili" -> Triple(amount, maxAmount, "kg")
        "litro", "litri" -> Triple(amount, maxAmount, "l")
        "millilitro", "millilitri" -> Triple(amount, maxAmount, "ml")
        "centilitro", "centilitri" -> Triple(amount, maxAmount, "cl")
        "decilitro", "decilitri" -> Triple(amount, maxAmount, "dl")
        else -> Triple(amount, maxAmount, unit)
    }
}

private fun convertImperialToMetric(
    amount: Double?,
    maxAmount: Double?,
    unit: String
): Triple<Double?, Double?, String> {
    if (amount == null) return Triple(null, maxAmount, unit)
    val low = unit.trim().lowercase().replace(Regex("""\s+"""), " ")
    val (factor, targetUnit) = when (low) {
        "cup", "cups" -> 240.0 to "ml"
        "tbsp", "tablespoon", "tablespoons" -> 15.0 to "ml"
        "tsp", "teaspoon", "teaspoons" -> 5.0 to "ml"
        "fl oz" -> 30.0 to "ml"
        "pint", "pints" -> 473.0 to "ml"
        "oz" -> 28.35 to "g"
        "lb", "lbs" -> 453.6 to "g"
        else -> return Triple(amount, maxAmount, unit)
    }
    fun scaleRound(v: Double): Double? {
        val scaled = ((v * factor) * 10.0).roundToInt() / 10.0
        return scaled.takeIf { it.isFinite() && it > 0.0 && it <= MAX_INGREDIENT_AMOUNT }
    }
    val newAmt = scaleRound(amount) ?: return Triple(amount, maxAmount, unit)
    val newMax = maxAmount?.let { scaleRound(it) }
    return Triple(newAmt, newMax, targetUnit)
}

private val FAHRENHEIT_REGEX = Regex(
    """\b(\d{2,3})\s*°?\s*F\b(?!\s*\([^)]*°\s*C\))""",
    RegexOption.IGNORE_CASE
)

internal fun annotateFahrenheitTemperatures(text: String): String {
    if (!text.contains('F', ignoreCase = true)) return text
    return FAHRENHEIT_REGEX.replace(text) { m ->
        val f = m.groupValues[1].toIntOrNull() ?: return@replace m.value
        if (f !in 100..550) return@replace m.value
        val cRounded = ((((f - 32) * 5.0 / 9.0) / 5.0).roundToInt() * 5).coerceAtLeast(30)
        "${m.value} (≈$cRounded °C)"
    }
}

private val ING_REGEX = Regex(
    """^($NUM_TOKEN)(?:\s*[-–—]\s*($NUM_TOKEN))?\s*(?:(?:di\s+)?($UNIT_LIST)(?=\s|$|\.))?\.?\s+(.*)$""",
    RegexOption.IGNORE_CASE
)

private val QB_PREFIX_REGEX = Regex("""^(?:q\.?\s*b\.?|quanto\s+basta)\s+(?:di\s+)?(.+)$""", RegexOption.IGNORE_CASE)
private val QB_SUFFIX_REGEX = Regex("""^(.+?)\s*(?:[,:]\s*|\s+)(?:q\.?\s*b\.?|quanto\s+basta)\.?$""", RegexOption.IGNORE_CASE)

private val BRACKET_RANGE_TIMER_REGEX = Regex(
    """\[timer:\s*(\d+)\s*(?:[-–—]|a|e)\s*(\d+)\s*(ore|ora|h|minuti|minuto|min|secondi|secondo|sec)\]""",
    RegexOption.IGNORE_CASE
)

private val BRACKET_TIMER_REGEX = Regex(
    """\[timer:\s*(?:(\d+)\s*(?:ore|ora|h\b)(?:\s*(?:e\s*)?(\d+)\s*(?:minuti|minuto|min|m\b))?(?:\s*(?:e\s*)?(\d+)\s*(?:secondi|secondo|sec|s\b))?|(\d+)\s*(minuti|minuto|min)(?:\s*(?:e\s*)?(\d+)\s*(?:secondi|secondo|sec|s\b))?|(\d+)\s*(secondi|secondo|sec))\]""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_RANGE_TIMER_REGEX = Regex(
    """(?:tra\s+)?(\d+)\s*(?:[-–—]|e)\s*(\d+)\s*(giorni|giorno|ore|ora|h\b|minuti|minuto|min\b|secondi|secondo|sec\b)""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_TIMER_REGEX = Regex(
    """(?:(\d+)\s*(?:giorni|giorno)\b|(\d+)\s*(?:ore|ora|h\b)(?:\s*(?:e\s*)?(\d+)\s*(?:minuti|minuto|min|m\b))?(?:\s*(?:e\s*)?(\d+)\s*(?:secondi|secondo|sec\b))?|(\d+)\s*(?:minuti|minuto|min\b)(?:\s*(?:e\s*)?(\d+)\s*(?:secondi|secondo|sec\b))?|(\d+)\s*(?:secondi|secondo|sec\b))""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_WORD_HALF_HOUR_REGEX = Regex(
    """\b(?:mezz['’]?\s*ora|mezza\s+ora)\b""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_HOUR_AND_HALF_REGEX = Regex(
    """\b(un['’]?\s*ora|(?:uno|una|due|tre|quattro|cinque|sei|sette|otto|nove|dieci|\d+)\s*(?:ore|ora|h))\s+e\s+mezz[ao]\b""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_WORD_UNIT_TIMER_REGEX = Regex(
    """\b(un['’]|una|uno|un|due|tre|quattro|cinque|sei|sette|otto|nove|dieci|mezzo|mezza)\s*(giorni|giorno|ore|ora|minuti|minuto|secondi|secondo)\b""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_OVERNIGHT_REGEX = Regex(
    """\b(?:tutta\s+la\s+notte|overnight)\b""",
    RegexOption.IGNORE_CASE
)

private const val OVERNIGHT_DURATION_SEC = 8 * 3600 // Documented default: 8 hours for "tutta la notte" / "overnight"

private fun durationToSeconds(value: Int, unit: String): Int {
    val low = unit.lowercase()
    val rawSec = when {
        low.startsWith("giorn") -> value.toLong() * 86_400L
        low.startsWith("or") || low == "h" -> value.toLong() * 3600L
        low.startsWith("sec") -> value.toLong()
        else -> value.toLong() * 60L
    }
    return rawSec.coerceIn(1L, MAX_TIMER_DURATION_SEC.toLong()).toInt()
}

private fun durationDoubleToSeconds(value: Double, unit: String): Int {
    val low = unit.lowercase()
    val mult = when {
        low.startsWith("giorn") -> 86_400.0
        low.startsWith("or") || low == "h" -> 3600.0
        low.startsWith("sec") -> 1.0
        else -> 60.0
    }
    val rawSec = (value * mult).roundToInt().toLong()
    return rawSec.coerceIn(1L, MAX_TIMER_DURATION_SEC.toLong()).toInt()
}

private val ITALIAN_THOUSANDS_REGEX = Regex("""^[1-9]\d{0,2}(?:\.\d{3})+(?:,\d+)?$""")

internal fun parseFractionToken(raw: String): Double? {
    val s = raw.trim()
    val unicodeMap = mapOf(
        '½' to 0.5,
        '¼' to 0.25,
        '¾' to 0.75,
        '⅓' to 1.0 / 3.0,
        '⅔' to 2.0 / 3.0,
        '⅛' to 0.125
    )
    if (s.length == 1 && s[0] in unicodeMap) return unicodeMap[s[0]]

    // Mixed unicode like "1½" or "1 ½"
    val mixedUnicode = Regex("""^(\d+)\s*([½¼¾⅓⅔⅛])$""").matchEntire(s)
    if (mixedUnicode != null) {
        val whole = mixedUnicode.groupValues[1].toDoubleOrNull() ?: return null
        val frac = unicodeMap[mixedUnicode.groupValues[2][0]] ?: return null
        return whole + frac
    }

    // Mixed ASCII fraction like "1 1/2"
    val mixedAscii = Regex("""^(\d+)\s+(\d+)/(\d+)$""").matchEntire(s)
    if (mixedAscii != null) {
        val whole = mixedAscii.groupValues[1].toDoubleOrNull() ?: return null
        val num = mixedAscii.groupValues[2].toDoubleOrNull() ?: return null
        val den = mixedAscii.groupValues[3].toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
        return whole + (num / den)
    }

    // Simple ASCII fraction like "3/4"
    val asciiFrac = Regex("""^(\d+)/(\d+)$""").matchEntire(s)
    if (asciiFrac != null) {
        val num = asciiFrac.groupValues[1].toDoubleOrNull() ?: return null
        val den = asciiFrac.groupValues[2].toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
        return num / den
    }

    // Italian thousands separator like "1.000", "1.500", "1.000,5"
    val parsed = if (ITALIAN_THOUSANDS_REGEX.matches(s)) {
        s.replace(".", "").replace(",", ".").toDoubleOrNull()
    } else {
        s.replace(',', '.').toDoubleOrNull()
    }
    return parsed?.takeIf { it.isFinite() && it >= 0.0 && it <= MAX_INGREDIENT_AMOUNT }
}

private val ITALIAN_WORD_NUMBERS: Map<String, Double> = mapOf(
    "un" to 1.0,
    "uno" to 1.0,
    "una" to 1.0,
    "un'" to 1.0,
    "un’" to 1.0,
    "due" to 2.0,
    "tre" to 3.0,
    "quattro" to 4.0,
    "cinque" to 5.0,
    "sei" to 6.0,
    "sette" to 7.0,
    "otto" to 8.0,
    "nove" to 9.0,
    "dieci" to 10.0,
    "mezzo" to 0.5,
    "mezza" to 0.5
)

private val WORD_NUM_TOKEN = """(?:un['’]|una|uno|un|due|tre|quattro|cinque|sei|sette|otto|nove|dieci|mezzo|mezza)"""

private val WORD_ING_REGEX = Regex(
    """^($WORD_NUM_TOKEN)(?:\s+|(?<=un['’]))(?:(?:di\s+)?($UNIT_LIST)(?=\s|$|\.)\.?\s+)?(.*)$""",
    RegexOption.IGNORE_CASE
)

private val UN_PO_PREFIX_REGEX = Regex("""^un\s+p[oò]['’]?(?:\s+|$)""", RegexOption.IGNORE_CASE)

private val COLLECTIVE_PAIO_REGEX = Regex(
    """^(?:un|uno)\s+paio\s+(?:di|d['’])\s*(.+)$""",
    RegexOption.IGNORE_CASE
)

private val COLLECTIVE_DOZZINA_REGEX = Regex(
    """^(una|mezza|mezzo|due|tre|quattro|cinque|\d+)\s+(?:dozzina|dozzine)\s+(?:di|d['’])\s*(.+)$""",
    RegexOption.IGNORE_CASE
)

private val WORD_FRACTION_OF_REGEX = Regex(
    """^(un|uno|due|tre)\s+(quarto|quarti|terzo|terzi)\s+(?:di|d['’])\s*(.+)$""",
    RegexOption.IGNORE_CASE
)

private val COLON_QTY_WITH_NOTE_REGEX = Regex(
    """^($NUM_TOKEN)(?:\s*[-–—]\s*($NUM_TOKEN))?(?:\s*($UNIT_LIST)(?=\s|$|\.|,|\())?\.?(?:\s*(\([^)]+\))|\s*,\s*([^,]+)|\s+([\p{L}]{2,}(?:\s+[\p{L}]{2,})?))?$""",
    RegexOption.IGNORE_CASE
)

private val COLON_WORD_QTY_ONLY_REGEX = Regex(
    """^($WORD_NUM_TOKEN)(?:\s+($UNIT_LIST)\.?)?(?:\s*(\([^)]+\))|\s*,\s*([^,]+))?$""",
    RegexOption.IGNORE_CASE
)

fun parseIngredientLine(rawLine: String): Ingredient {
    val clean = rawLine.replace(Regex("""^[-*•]\s*"""), "").replace("**", "").trim()
    if (clean.isEmpty()) return Ingredient(name = "")

    // Handle "q.b. sale", "sale q.b.", or "Sale: q.b."
    QB_PREFIX_REGEX.matchEntire(clean)?.let { m ->
        return Ingredient(amount = null, unit = "q.b.", name = m.groupValues[1].trim().trimEnd(':'))
    }
    QB_SUFFIX_REGEX.matchEntire(clean)?.let { m ->
        return Ingredient(amount = null, unit = "q.b.", name = m.groupValues[1].trim().trimEnd(',', ':'))
    }

    // Handle Italian collective & fractional word quantities BEFORE generic numeric/word regexes (#175)
    COLLECTIVE_PAIO_REGEX.matchEntire(clean)?.let { m ->
        val name = m.groupValues[1].trim()
        if (name.isNotEmpty()) return Ingredient(amount = 2.0, unit = "", name = name)
    }
    COLLECTIVE_DOZZINA_REGEX.matchEntire(clean)?.let { m ->
        val rawCount = m.groupValues[1].lowercase()
        val mult = rawCount.toDoubleOrNull() ?: ITALIAN_WORD_NUMBERS[rawCount]
        val name = m.groupValues[2].trim()
        if (mult != null && name.isNotEmpty()) {
            return Ingredient(amount = mult * 12.0, unit = "", name = name)
        }
    }
    WORD_FRACTION_OF_REGEX.matchEntire(clean)?.let { m ->
        val numWord = m.groupValues[1].lowercase()
        val denWord = m.groupValues[2].lowercase()
        val name = m.groupValues[3].trim()
        val frac = when {
            (numWord == "un" || numWord == "uno") && denWord == "quarto" -> 0.25
            numWord == "tre" && denWord == "quarti" -> 0.75
            (numWord == "un" || numWord == "uno") && denWord == "terzo" -> 1.0 / 3.0
            numWord == "due" && denWord == "terzi" -> 2.0 / 3.0
            else -> null
        }
        if (frac != null && name.isNotEmpty()) {
            return Ingredient(amount = frac, unit = "", name = name)
        }
    }

    val match = ING_REGEX.find(clean)
    if (match != null) {
        val rawAmt = parseFractionToken(match.groupValues[1])
        val rawMax = match.groupValues[2].takeIf { it.isNotBlank() }?.let { parseFractionToken(it) }
        val unit = match.groupValues[3].trim()
        val rawName = match.groupValues[4].trim()
        val name = rawName.replace(Regex("""^(?:di|d['’])\s*""", RegexOption.IGNORE_CASE), "").trim()
        return if (name.isEmpty() || rawAmt == null) {
            Ingredient(amount = null, unit = "", name = clean)
        } else {
            val (normMin, normMax) = if (rawMax != null && rawMax < rawAmt) {
                rawMax to rawAmt
            } else {
                rawAmt to rawMax
            }
            val (extAmt, extMax, extUnit) = normalizeExtendedMetricUnit(normMin, normMax, unit)
            val (finalAmt, finalMax, finalUnit) = convertImperialToMetric(extAmt, extMax, extUnit)
            Ingredient(amount = finalAmt, unit = finalUnit, name = name, maxAmount = finalMax)
        }
    }

    // Fallback: Italian word quantities at start of ingredient line (e.g. "una cipolla", "due spicchi d'aglio", "mezzo limone")
    if (!UN_PO_PREFIX_REGEX.containsMatchIn(clean)) {
        val wordMatch = WORD_ING_REGEX.matchEntire(clean)
        if (wordMatch != null) {
            val rawWord = wordMatch.groupValues[1].lowercase()
            val wordAmt = ITALIAN_WORD_NUMBERS[rawWord]
            val unit = wordMatch.groupValues[2].trim()
            val rawName = wordMatch.groupValues[3].trim()
            val name = rawName.replace(Regex("""^(?:di|d['’])\s*""", RegexOption.IGNORE_CASE), "").trim()
            if (wordAmt != null && name.isNotEmpty()) {
                val (extAmt, extMax, extUnit) = normalizeExtendedMetricUnit(wordAmt, null, unit)
                val (finalAmt, finalMax, finalUnit) = convertImperialToMetric(extAmt, extMax, extUnit)
                return Ingredient(amount = finalAmt, unit = finalUnit, name = name, maxAmount = finalMax)
            }
        }
    }

    // Fallback: "Nome: quantità [unità] [nota]" (e.g. "Farina 00: 500 g (setacciata)", "Uova: 3 medie", "Latte: 500 ml, intero")
    val colonIdx = clean.indexOf(':')
    if (colonIdx > 0 && colonIdx < clean.lastIndex) {
        val namePart = clean.substring(0, colonIdx).trim()
        val qtyPart = clean.substring(colonIdx + 1).trim()
        if (namePart.isNotEmpty() && qtyPart.isNotEmpty()) {
            COLON_QTY_WITH_NOTE_REGEX.matchEntire(qtyPart)?.let { cm ->
                val rawAmt = parseFractionToken(cm.groupValues[1])
                val rawMax = cm.groupValues[2].takeIf { it.isNotBlank() }?.let { parseFractionToken(it) }
                val unit = cm.groupValues[3].trim()
                val parenNote = cm.groupValues[4].trim()
                val commaNote = cm.groupValues[5].trim()
                val trailingAdj = cm.groupValues[6].trim()
                if (rawAmt != null) {
                    val fullName = when {
                        parenNote.isNotEmpty() -> "$namePart $parenNote"
                        commaNote.isNotEmpty() -> "$namePart, $commaNote"
                        trailingAdj.isNotEmpty() -> "$namePart $trailingAdj"
                        else -> namePart
                    }
                    val (normMin, normMax) = if (rawMax != null && rawMax < rawAmt) rawMax to rawAmt else rawAmt to rawMax
                    val (extAmt, extMax, extUnit) = normalizeExtendedMetricUnit(normMin, normMax, unit)
                    val (finalAmt, finalMax, finalUnit) = convertImperialToMetric(extAmt, extMax, extUnit)
                    return Ingredient(amount = finalAmt, unit = finalUnit, name = fullName, maxAmount = finalMax)
                }
            }
            COLON_WORD_QTY_ONLY_REGEX.matchEntire(qtyPart)?.let { wm ->
                val wordAmt = ITALIAN_WORD_NUMBERS[wm.groupValues[1].lowercase()]
                val unit = wm.groupValues[2].trim()
                val parenNote = wm.groupValues[3].trim()
                val commaNote = wm.groupValues[4].trim()
                if (wordAmt != null) {
                    val fullName = when {
                        parenNote.isNotEmpty() -> "$namePart $parenNote"
                        commaNote.isNotEmpty() -> "$namePart, $commaNote"
                        else -> namePart
                    }
                    val (extAmt, extMax, extUnit) = normalizeExtendedMetricUnit(wordAmt, null, unit)
                    val (finalAmt, finalMax, finalUnit) = convertImperialToMetric(extAmt, extMax, extUnit)
                    return Ingredient(amount = finalAmt, unit = finalUnit, name = fullName, maxAmount = finalMax)
                }
            }
        }
    }

    return Ingredient(amount = null, unit = "", name = clean)
}

private val STEP_UNIT_QUANTITY_REGEX = Regex(
    """(?<![\p{L}\d/.,])($NUM_TOKEN)(?:\s*[-–—]\s*($NUM_TOKEN))?(\s*)(?:(di\s+))?($UNIT_LIST)(?![\p{L}\d°])""",
    RegexOption.IGNORE_CASE
)

private val STEP_BARE_NUM_WORD_REGEX = Regex(
    """(?<![\p{L}\d/.,])($NUM_TOKEN)(?:\s*[-–—]\s*($NUM_TOKEN))?(\s+)([\p{L}]{3,})(?![\p{L}\d])""",
    RegexOption.IGNORE_CASE
)

private val NON_SCALABLE_WORDS = setOf(
    "min", "minuto", "minuti", "sec", "secondo", "secondi",
    "ora", "ore", "giorno", "giorni", "notte", "notti", "settimana", "settimane",
    "grado", "gradi", "volta", "volte", "parte", "parti", "lato", "lati",
    "passo", "passi", "padella", "padelle", "pentola", "pentole", "teglia", "teglie",
    "ciotola", "ciotole", "strato", "strati", "metà", "terzo", "quarto"
)

fun scaleStepText(
    text: String,
    factor: Double,
    ingredients: List<Ingredient> = emptyList()
): String {
    if (text.isBlank() || abs(factor - 1.0) < 0.001) return text

    // Step 1: scale explicit "<num>[-<num>] <known culinary unit>" occurrences
    val afterUnits = STEP_UNIT_QUANTITY_REGEX.replace(text) { m ->
        val rawMin = m.groupValues[1]
        val rawMax = m.groupValues[2]
        val spacing = m.groupValues[3]
        val diPrefix = m.groupValues[4]
        val unit = m.groupValues[5]

        val minVal = parseFractionToken(rawMin) ?: return@replace m.value
        val scaledMin = formatScaledAmount(minVal, factor)
        if (scaledMin.isEmpty()) return@replace m.value

        val scaledPart = if (rawMax.isNotBlank()) {
            val maxVal = parseFractionToken(rawMax) ?: return@replace m.value
            val scaledMax = formatScaledAmount(maxVal, factor)
            if (scaledMax.isEmpty()) return@replace m.value
            "$scaledMin–$scaledMax"
        } else {
            scaledMin
        }
        "$scaledPart$spacing$diPrefix$unit"
    }

    if (ingredients.isEmpty()) return afterUnits

    // Build set of significant ingredient words (length >= 3) for safe bare-quantity scaling (e.g. "½ limone", "2 uova")
    val ingredientWords = ingredients.flatMap { ing ->
        ing.name.lowercase().split(Regex("""[^\p{L}]+"""))
    }.filter { it.length >= 3 && it !in NON_SCALABLE_WORDS }.toSet()

    if (ingredientWords.isEmpty()) return afterUnits

    // Step 2: scale "<num>[-<num>] <ingredientWord>" ONLY when the word matches a known ingredient of this recipe
    val unitSet = UNIT_LIST.split("|").map { it.lowercase() }.toSet()
    return STEP_BARE_NUM_WORD_REGEX.replace(afterUnits) { m ->
        val rawMin = m.groupValues[1]
        val rawMax = m.groupValues[2]
        val spacing = m.groupValues[3]
        val word = m.groupValues[4]
        val lowerWord = word.lowercase()
        if (lowerWord in unitSet || lowerWord in NON_SCALABLE_WORDS || lowerWord !in ingredientWords) {
            return@replace m.value
        }
        val minVal = parseFractionToken(rawMin) ?: return@replace m.value
        val scaledMin = formatScaledAmount(minVal, factor)
        if (scaledMin.isEmpty()) return@replace m.value
        val scaledPart = if (rawMax.isNotBlank()) {
            val maxVal = parseFractionToken(rawMax) ?: return@replace m.value
            val scaledMax = formatScaledAmount(maxVal, factor)
            if (scaledMax.isEmpty()) return@replace m.value
            "$scaledMin–$scaledMax"
        } else {
            scaledMin
        }
        "$scaledPart$spacing$word"
    }
}

private fun normalizeStepForMatching(text: String): String {
    return text
        .replace(Regex("""^\d+[.)]\s*"""), "")
        .replace(BRACKET_TIMER_REGEX, "")
        .replace("**", "")
        .lowercase()
        .replace(Regex("""\s+"""), " ")
        .trim()
}

private fun stepWordTokens(normalized: String): Set<String> {
    return normalized.split(Regex("""[^\p{L}\d]+""")).filter { it.length > 2 }.toSet()
}

fun rebuildStepsPreservingNotes(
    oldSteps: List<RecipeStep>,
    newRawLines: List<String>,
    parsedIngredients: List<Ingredient>
): List<RecipeStep> {
    val parsedWithoutNotes = newRawLines.map { parseStepLine(it, parsedIngredients, existingNote = "") }
    if (oldSteps.isEmpty()) return parsedWithoutNotes

    val oldNormalized = oldSteps.map { normalizeStepForMatching(it.text) }
    val newNormalized = parsedWithoutNotes.map { normalizeStepForMatching(it.text) }

    val usedOldIndices = mutableSetOf<Int>()
    val matchedNotes = arrayOfNulls<String>(parsedWithoutNotes.size)

    // Pass 1: exact normalized text match (handles reordering and deletions accurately)
    for (newIdx in newNormalized.indices) {
        val target = newNormalized[newIdx]
        val oldIdx = oldNormalized.indices.firstOrNull { it !in usedOldIndices && oldNormalized[it] == target }
        if (oldIdx != null) {
            usedOldIndices += oldIdx
            matchedNotes[newIdx] = oldSteps[oldIdx].note
        }
    }

    // Pass 2: high token-similarity match for mildly edited steps that still carry a note
    for (newIdx in newNormalized.indices) {
        if (matchedNotes[newIdx] != null) continue
        val newTokens = stepWordTokens(newNormalized[newIdx])
        if (newTokens.isEmpty()) continue
        var bestIdx = -1
        var bestScore = 0.0
        for (oldIdx in oldSteps.indices) {
            if (oldIdx in usedOldIndices || oldSteps[oldIdx].note.isBlank()) continue
            val oldTokens = stepWordTokens(oldNormalized[oldIdx])
            if (oldTokens.isEmpty()) continue
            val inter = newTokens.intersect(oldTokens).size.toDouble()
            val union = newTokens.union(oldTokens).size.toDouble()
            val score = if (union > 0) inter / union else 0.0
            if (score >= 0.5 && score > bestScore) {
                bestScore = score
                bestIdx = oldIdx
            }
        }
        if (bestIdx >= 0) {
            usedOldIndices += bestIdx
            matchedNotes[newIdx] = oldSteps[bestIdx].note
        }
    }

    return parsedWithoutNotes.mapIndexed { idx, step ->
        val note = matchedNotes[idx].orEmpty()
        if (note.isNotEmpty()) step.copy(note = note) else step
    }
}

fun parseStepLine(rawLine: String, ingredients: List<Ingredient>, existingNote: String = ""): RecipeStep {
    var cleanStep = annotateFahrenheitTemperatures(
        rawLine.replace(Regex("""^\d+[.)]\s*"""), "").replace("**", "").trim()
    )
    val durations = mutableListOf<Int>()
    val bracketRangeMatches = BRACKET_RANGE_TIMER_REGEX.findAll(cleanStep).toList()
    val bracketMatches = BRACKET_TIMER_REGEX.findAll(cleanStep).toList()
    if (bracketRangeMatches.isNotEmpty() || bracketMatches.isNotEmpty()) {
        // Combine bracket range and single bracket matches in text order
        val allBracket = (bracketRangeMatches.map { it.range.first to ("range" to it) } +
            bracketMatches.map { it.range.first to ("single" to it) })
            .sortedBy { it.first }
        for ((_, pair) in allBracket) {
            val (kind, m) = pair
            if (kind == "range") {
                val minVal = m.groupValues[1].toIntOrNull()
                val unit = m.groupValues[3]
                if (minVal != null && minVal > 0) {
                    durations += durationToSeconds(minVal, unit)
                }
            } else {
                val hours = m.groupValues[1].toIntOrNull()
                val minsOnly = m.groupValues[4].toIntOrNull()
                val secsOnly = m.groupValues[7].toIntOrNull()
                val totalSec = when {
                    hours != null -> {
                        val mins = m.groupValues[2].toIntOrNull() ?: 0
                        val secs = m.groupValues[3].toIntOrNull() ?: 0
                        (hours.toLong() * 3600L + mins.toLong() * 60L + secs.toLong())
                            .coerceIn(0L, MAX_TIMER_DURATION_SEC.toLong()).toInt()
                    }
                    minsOnly != null -> {
                        val secs = m.groupValues[6].toIntOrNull() ?: 0
                        (minsOnly.toLong() * 60L + secs.toLong())
                            .coerceIn(0L, MAX_TIMER_DURATION_SEC.toLong()).toInt()
                    }
                    secsOnly != null -> secsOnly.coerceIn(0, MAX_TIMER_DURATION_SEC)
                    else -> 0
                }
                if (totalSec > 0) durations += totalSec
            }
            cleanStep = cleanStep.replace(m.value, "")
        }
        cleanStep = cleanStep.replace(Regex("""\s{2,}"""), " ").trim()
    } else {
        // Recognize natural duration ranges & compound word durations first
        val coveredRanges = mutableListOf<IntRange>()
        val naturalItems = mutableListOf<Pair<Int, Int>>() // (startPos, durationSec)

        fun isCovered(range: IntRange): Boolean =
            coveredRanges.any { r -> range.first <= r.last && range.last >= r.first }

        for (hm in NATURAL_HOUR_AND_HALF_REGEX.findAll(cleanStep)) {
            if (isCovered(hm.range)) continue
            val prefix = hm.groupValues[1].lowercase().trim()
            val numStr = Regex("""\d+""").find(prefix)?.value
            val hours = numStr?.toIntOrNull()?.toDouble()
                ?: ITALIAN_WORD_NUMBERS.entries.firstOrNull { (k, _) -> prefix.startsWith(k) }?.value
                ?: 1.0
            val sec = ((hours * 3600.0) + 1800.0).roundToInt().toLong()
                .coerceIn(1L, MAX_TIMER_DURATION_SEC.toLong()).toInt()
            naturalItems += hm.range.first to sec
            coveredRanges += hm.range
        }

        for (hh in NATURAL_WORD_HALF_HOUR_REGEX.findAll(cleanStep)) {
            if (isCovered(hh.range)) continue
            naturalItems += hh.range.first to 1800
            coveredRanges += hh.range
        }

        for (rm in NATURAL_RANGE_TIMER_REGEX.findAll(cleanStep)) {
            if (isCovered(rm.range)) continue
            val minVal = rm.groupValues[1].toIntOrNull()
            val unit = rm.groupValues[3]
            if (minVal != null && minVal > 0) {
                naturalItems += rm.range.first to durationToSeconds(minVal, unit)
                coveredRanges += rm.range
            }
        }

        for (natMatch in NATURAL_TIMER_REGEX.findAll(cleanStep)) {
            if (isCovered(natMatch.range)) continue
            val days = natMatch.groupValues[1].toIntOrNull()
            val hours = natMatch.groupValues[2].toIntOrNull()
            val minsOnly = natMatch.groupValues[5].toIntOrNull()
            val secsOnly = natMatch.groupValues[7].toIntOrNull()
            val totalSecLong = when {
                days != null -> days.toLong() * 86_400L
                hours != null -> {
                    val mins = natMatch.groupValues[3].toIntOrNull() ?: 0
                    val secs = natMatch.groupValues[4].toIntOrNull() ?: 0
                    hours.toLong() * 3600L + mins.toLong() * 60L + secs.toLong()
                }
                minsOnly != null -> {
                    val secs = natMatch.groupValues[6].toIntOrNull() ?: 0
                    minsOnly.toLong() * 60L + secs.toLong()
                }
                secsOnly != null -> secsOnly.toLong()
                else -> 0L
            }
            if (totalSecLong > 0L) {
                naturalItems += natMatch.range.first to totalSecLong.coerceIn(1L, MAX_TIMER_DURATION_SEC.toLong()).toInt()
                coveredRanges += natMatch.range
            }
        }

        for (wm in NATURAL_WORD_UNIT_TIMER_REGEX.findAll(cleanStep)) {
            if (isCovered(wm.range)) continue
            val word = wm.groupValues[1].lowercase()
            val unit = wm.groupValues[2]
            val qty = ITALIAN_WORD_NUMBERS[word] ?: continue
            naturalItems += wm.range.first to durationDoubleToSeconds(qty, unit)
            coveredRanges += wm.range
        }

        for (ov in NATURAL_OVERNIGHT_REGEX.findAll(cleanStep)) {
            if (isCovered(ov.range)) continue
            naturalItems += ov.range.first to OVERNIGHT_DURATION_SEC
            coveredRanges += ov.range
        }

        naturalItems.sortedBy { it.first }.forEach { durations += it.second }
    }

    val linked = mutableListOf<Int>()
    val fractions = mutableMapOf<Int, Double>()
    ingredients.forEachIndexed { idx, ing ->
        if (findIngredientMatchStartInStep(cleanStep, ing) != null) {
            linked += idx
            detectStepIngredientFraction(cleanStep, ing)?.let { frac ->
                fractions[idx] = frac
            }
        }
    }
    return RecipeStep(
        text = cleanStep,
        durationSec = durations.firstOrNull(),
        ingIndices = linked,
        note = existingNote,
        extraDurationsSec = if (durations.size > 1) durations.drop(1) else emptyList(),
        ingFractions = fractions
    )
}

private val TIME_EXPR_REGEX = Regex(
    """(?:(mezz['’]?\s*ora|mezza\s+ora)\b|(un['’]?\s*ora|\d+\s*(?:ore|ora|h))\s+e\s+mezz[ao]\b|\b(\d{1,2}):([0-5]\d)\b|(\d+)\s*(?:ore|ora|h)(?:\s*(?:e\s*)?(\d{1,2})\s*(?:minuti|minuto|min|m)\b|\s*(\d{2})\b)?|(\d+)\s*(?:minuti|minuto|min)\b|(\d+)\s*(?:secondi|secondo|sec)\b)""",
    RegexOption.IGNORE_CASE
)

private fun parseAllTimesInText(text: String): List<Int> {
    val low = text.lowercase()
    val results = mutableListOf<Int>()
    for (m in TIME_EXPR_REGEX.findAll(low)) {
        when {
            m.groupValues[1].isNotEmpty() -> {
                results += 30
            }
            m.groupValues[2].isNotEmpty() -> {
                val hours = Regex("""\d+""").find(m.groupValues[2])?.value?.toIntOrNull() ?: 1
                results += hours * 60 + 30
            }
            m.groupValues[3].isNotEmpty() -> {
                val h = m.groupValues[3].toIntOrNull() ?: 0
                val min = m.groupValues[4].toIntOrNull() ?: 0
                val total = h * 60 + min
                if (total > 0) results += total
            }
            m.groupValues[5].isNotEmpty() -> {
                val h = m.groupValues[5].toIntOrNull() ?: 0
                val min = m.groupValues[6].toIntOrNull() ?: m.groupValues[7].toIntOrNull() ?: 0
                val total = h * 60 + min
                if (total > 0) results += total
            }
            m.groupValues[8].isNotEmpty() -> {
                val min = m.groupValues[8].toIntOrNull()
                if (min != null && min > 0) results += min
            }
            m.groupValues[9].isNotEmpty() -> {
                val sec = m.groupValues[9].toIntOrNull()
                if (sec != null && sec > 0) {
                    results += ((sec + 59) / 60).coerceAtLeast(1)
                }
            }
        }
    }
    return results
}

private fun parseTimeFromText(text: String): Int? {
    return parseAllTimesInText(text).firstOrNull()?.coerceIn(1, 480)
}

private fun parseHeaderTotalTimeMin(headerBlock: String, headerLines: List<String>): Int {
    // Priority 1: explicit "Tempo totale: X" or "Totale: X" (never double-sum parenthetical breakdown or partial times)
    val explicitTotal = Regex("""(?:tempo\s+totale|totale)\s*:?\s*([^|\n(]+)""", RegexOption.IGNORE_CASE)
        .find(headerBlock)?.groupValues?.get(1)
    if (explicitTotal != null) {
        parseTimeFromText(explicitTotal)?.let { return it }
    }

    // Priority 2: explicit "Tempo: X (...)" — take X before any parenthetical breakdown
    val explicitTempo = Regex("""\btempo\s*:\s*([^|\n(]+)""", RegexOption.IGNORE_CASE)
        .find(headerBlock)?.groupValues?.get(1)
    if (explicitTempo != null) {
        val times = parseAllTimesInText(explicitTempo)
        if (times.isNotEmpty()) return times.sum().coerceIn(1, 480)
    }

    // Priority 3: sum partial durations across header lines (e.g. "Preparazione: 15 min | Cottura: 30 min")
    val headerDurations = headerLines.flatMap { line ->
        val withoutParens = line.replace(Regex("""\([^)]*\)"""), "")
        parseAllTimesInText(withoutParens)
    }
    if (headerDurations.isNotEmpty()) {
        return headerDurations.sum().coerceIn(1, 480)
    }
    return 20
}

internal fun normalizeCategoryOrNull(raw: String): String? {
    return when (normalizeForSearch(raw)) {
        "primi", "primo", "pasta", "risotti", "risotto" -> "Primi"
        "secondi", "secondo", "carne", "pesce" -> "Secondi"
        "dolci", "dolce", "dessert", "pasticceria" -> "Dolci"
        "antipasti", "antipasto", "aperitivo", "aperitivi", "finger food", "salse", "salsa" -> "Antipasti"
        "contorni", "contorno", "insalate", "insalata" -> "Contorni"
        "piatti unici", "piatto unico", "lievitati", "lievitato", "pizza", "pizze", "pane", "focacce" -> "Piatti unici"
        "colazioni", "colazione", "merenda", "merende", "brunch" -> "Colazioni"
        "zuppe", "zuppa", "minestre", "minestra", "vellutate", "vellutata", "zuppe e vellutate" -> "Zuppe"
        "bevande", "bevanda", "drink", "cocktail", "smoothie", "frullati", "frullato", "tisane", "tisana", "infusi" -> "Bevande"
        else -> null
    }
}

private val CODE_FENCE_LINE_REGEX = Regex("""^(?:```|~~~).*$""")
private val H1_HEADING_REGEX = Regex("""^#\s+\S""")
private val ING_SECTION_HEADER_REGEX = Regex(
    """^(?:#{1,6}\s*)?\*{0,2}ingredienti(?:\s*\([^)]*\))?\s*:?\*{0,2}$""",
    RegexOption.IGNORE_CASE
)
private val STEP_SECTION_HEADER_REGEX = Regex(
    """^(?:#{1,6}\s*)?\*{0,2}(?:preparazione|procedimento|istruzioni|passaggi)(?:\s*\([^)]*\))?\s*:?\*{0,2}$""",
    RegexOption.IGNORE_CASE
)

fun combineSharedSubjectAndBody(subject: String?, body: String): String {
    val cleanBody = body.trim()
    val cleanSubject = subject?.trim().orEmpty()
    if (cleanSubject.isEmpty()) return cleanBody
    if (cleanBody.isEmpty()) return cleanSubject
    val firstLine = cleanBody.lines().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    val normalizedFirst = normalizeForSearch(firstLine.replace(Regex("""^#+\s*"""), "").replace("**", ""))
    val normalizedSubject = normalizeForSearch(cleanSubject.replace(Regex("""^#+\s*"""), "").replace("**", ""))
    if (normalizedFirst == normalizedSubject || firstLine.startsWith("#")) {
        return cleanBody
    }
    return "# $cleanSubject\n$cleanBody"
}

private fun preprocessLLMRawLines(raw: String): List<String> {
    val sanitizedRaw = raw.removePrefix("\uFEFF").replace("\uFEFF", "")
    val withoutFences = sanitizedRaw.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !CODE_FENCE_LINE_REGEX.matches(it) }
    if (withoutFences.size < 3) return withoutFences

    val firstIngIdx = withoutFences.indexOfFirst {
        ING_SECTION_HEADER_REGEX.matches(it)
    }
    val searchLimit = if (firstIngIdx > 0) firstIngIdx else withoutFences.size

    // If an explicit H1 title ("# Titolo") appears before Ingredienti, discard any conversational preamble above it
    val h1Idx = (0 until searchLimit).firstOrNull { idx ->
        H1_HEADING_REGEX.containsMatchIn(withoutFences[idx])
    }
    if (h1Idx != null && h1Idx > 0) {
        return withoutFences.drop(h1Idx)
    }

    // Without H1, drop a single obvious conversational preamble line ending with ":" before the real title
    val firstLine = withoutFences[0]
    val secondLow = withoutFences[1].lowercase()
    val secondIsMetadataOrSection = secondLow.startsWith("porzioni:") ||
        secondLow.startsWith("tempo:") ||
        secondLow.startsWith("categoria:") ||
        secondLow.startsWith("tag:") ||
        Regex("""^#*\s*\*?\*?ingredienti""").containsMatchIn(secondLow)
    if (firstLine.endsWith(":") && !secondIsMetadataOrSection && withoutFences.size >= 4) {
        return withoutFences.drop(1)
    }

    return withoutFences
}

internal fun inferRecipeCategory(title: String, ingredients: List<Ingredient>): String {
    val normTitle = normalizeForSearch(title)
    val normIngs = normalizeForSearch(ingredients.joinToString(" ") { it.name })

    // 1. Title-first inference (with culinary exceptions so compound dishes aren't misclassified)
    val titleCategory = when {
        Regex("""\b(?:smoothie|cocktail|frullat\w*|tisana|infuso|limonata|spritz|bevanda|milkshake|centrifugat\w*)\b""").containsMatchIn(normTitle) -> "Bevande"
        Regex("""\b(?:torta\s+salat\w*|quiche|strudel\s+salat\w*)\b""").containsMatchIn(normTitle) -> "Piatti unici"
        Regex("""\b(?:insalata\s+di\s+(?:pollo|riso|pasta|farro|tonno|quinoa|orzo|salmone|ceci|lenticchie))\b""").containsMatchIn(normTitle) -> "Piatti unici"
        Regex("""\b(?:crema\s+(?:di\s+)?(?:mascarpone|pasticcer\w*|cioccolat\w*|limone|nocciol\w*|pistacchi\w*|caffe|vaniglia|inglese|catalana)|creme\s+brulee)\b""").containsMatchIn(normTitle) -> "Dolci"
        Regex("""\b(?:zuppa|vellutata|minestra|minestrone|crema\s+di\s+|brodo|passato\s+di\s+|ribollita|pappa\s+al\s+pomodoro)\b""").containsMatchIn(normTitle) -> "Zuppe"
        Regex("""\b(?:burger|hamburger|cheeseburger|bowl|poke|piatto\s+unico|wrap|piadina|cous\s*cous|focaccia|pizza|calzone|panzerott\w*|chili)\b""").containsMatchIn(normTitle) -> "Piatti unici"
        Regex("""\b(?:pancake|porridge|granola|brioche|colazione|french\s+toast|muffin|cornett\w*|waffle)\b""").containsMatchIn(normTitle) -> "Colazioni"
        Regex("""\b(?:torta|dolce|dolci|biscott\w*|cioccolat\w*|tiramisu|mousse|crostata|budino|cheesecake|panna\s+cotta|gelato|semifreddo|cannol\w*|brownie|plumcake|ciambell\w*|strudel|bab[a]?|profiterole)\b""").containsMatchIn(normTitle) -> "Dolci"
        Regex("""\b(?:bruschett\w*|tartare|hummus|antipast\w*|crostin\w*|finger\s*food|carpaccio|polpettine|olive\s+ascolane|arancin\w*|suppl[i]?|caprese|pinzimonio)\b""").containsMatchIn(normTitle) -> "Antipasti"
        Regex("""\b(?:insalata|patate\s+al\s+forno|verdure\s+grigliat\w*|contorn\w*|carote|zucchine\s+trifolat\w*|finocchi|spinaci\s+in\s+padella|peperonata|caponata|pure\s+di\s+patate)\b""").containsMatchIn(normTitle) -> "Contorni"
        Regex("""\b(?:pasta|spaghett\w*|rigatoni|penne|fusilli|tagliatell\w*|fettuccin\w*|gnocchi|risotto|lasagn\w*|ravioli|tortellin\w*|orecchiett\w*|bucatini|paccheri|carbonara|amatriciana|cacio\s+e\s+pepe|pesto)\b""").containsMatchIn(normTitle) -> "Primi"
        Regex("""\b(?:pollo|salmone|carne|pesce|bistecca|tacchino|manzo|maiale|orata|branzino|polpett\w*|arrosto|scaloppin\w*|cotolett\w*|spezzatino|frittata|omelette|uova\s+al|filetto\s+di|tonno\s+scottat\w*|gamber\w*|seppie|calamar\w*)\b""").containsMatchIn(normTitle) -> "Secondi"
        else -> null
    }
    if (titleCategory != null) return titleCategory

    // 2. Ingredient fallback only when title didn't identify a category (excludes ambiguous words like "dolce" from "paprika dolce")
    return when {
        Regex("""\b(?:smoothie|cocktail|tisana|infuso|limonata|spritz)\b""").containsMatchIn(normIngs) -> "Bevande"
        Regex("""\b(?:pancake|porridge|granola|brioche|muffin)\b""").containsMatchIn(normIngs) -> "Colazioni"
        Regex("""\b(?:cioccolat\w*|mascarpone|savoiard\w*|cacao\s+amaro|zucchero\s+a\s+velo|panna\s+montata|pasta\s+frolla|gocce\s+di\s+cioccolato)\b""").containsMatchIn(normIngs) -> "Dolci"
        Regex("""\b(?:bruschett\w*|hummus|crostin\w*)\b""").containsMatchIn(normIngs) -> "Antipasti"
        Regex("""\b(?:piadina|tortilla|cous\s*cous|quinoa)\b""").containsMatchIn(normIngs) -> "Piatti unici"
        Regex("""\b(?:spaghett\w*|rigatoni|penne|fusilli|tagliatell\w*|gnocchi|riso\s+carnaroli|riso\s+arborio|pasta)\b""").containsMatchIn(normIngs) -> "Primi"
        Regex("""\b(?:pollo|salmone|bistecca|tacchino|manzo|maiale|orata|branzino|polpett\w*|merluzzo|vitello|agnello)\b""").containsMatchIn(normIngs) -> "Secondi"
        else -> "Primi"
    }
}

fun parseLLMRecipeDetailed(raw: String): ParsedRecipeResult? {
    val lines = preprocessLLMRawLines(raw)
    if (lines.size < 3) return null

    var title = lines[0].replace(Regex("""^#+\s*"""), "").replace("**", "").trim()
    if (title.length > 56) title = title.take(53) + "…"

    var mode = "header"
    var recipeNote = ""
    var inRecipeNoteBlock = false
    val headerLines = mutableListOf<String>()
    val rawIngredients = mutableListOf<String>()
    val ignoredSubheaders = mutableListOf<String>()
    val rawSteps = mutableListOf<Pair<String, String>>() // (rawStepLine, stepNote)

    val recipeNoteRegex = Regex("""^>\s*\*?\*?nota\s*:\*?\*?\s*(.+)$""", RegexOption.IGNORE_CASE)
    val recipeNoteContRegex = Regex("""^>\s*(.+)$""")
    val stepNoteRegex = Regex("""^[_*]*nota\s*:\s*(.+?)[_*]*$""", RegexOption.IGNORE_CASE)
    val extraSectionHeaderRegex = Regex(
        """^(?:#{1,6}\s*)?\*{0,2}(note|nota|consigli|consiglio|conservazione|varianti|variante|suggerimenti|suggerimento|abbinamenti|trucchi|curiosit[aà])(?:\s+dello\s+chef|\s+utili)?\s*:?\*{0,2}$""",
        RegexOption.IGNORE_CASE
    )
    val extraSectionInlineRegex = Regex(
        """^(?:#{1,6}\s*)?\*{0,2}(note|consigli|consiglio|conservazione|varianti|variante|suggerimenti|suggerimento|abbinamenti|trucchi)\*{0,2}\s*:\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    for (i in 1 until lines.size) {
        val line = lines[i]
        val cleanMetaLine = line.replace(Regex("""^[-*•]\s*"""), "").replace("**", "").replace("__", "").trim()
        val low = cleanMetaLine.lowercase()
        val isHeaderTimeLine = low.startsWith("porzioni:") || low.startsWith("tempo:") ||
            low.startsWith("tempo ") || low.startsWith("totale:") || low.startsWith("cottura:") ||
            low.startsWith("categoria:") || low.startsWith("tag:") || low.startsWith("tags:") ||
            low.startsWith("difficoltà:") || low.startsWith("difficolta:") ||
            low.startsWith("fonte:") || low.startsWith("calorie:") ||
            low.startsWith("resa:") || low.startsWith("dosi:") ||
            (low.startsWith("per ") && low.contains("min")) ||
            (low.startsWith("preparazione:") && parseTimeFromText(cleanMetaLine) != null)
        if (isHeaderTimeLine) {
            inRecipeNoteBlock = false
            headerLines += cleanMetaLine
            continue
        }
        if (ING_SECTION_HEADER_REGEX.matches(line)) {
            inRecipeNoteBlock = false
            mode = "ing"
            continue
        }
        if (STEP_SECTION_HEADER_REGEX.matches(line)) {
            inRecipeNoteBlock = false
            mode = "step"
            continue
        }
        if ((mode == "step" || mode == "extra") && rawSteps.isNotEmpty()) {
            if (extraSectionHeaderRegex.matches(line)) {
                inRecipeNoteBlock = false
                mode = "extra"
                continue
            }
            val inlineExtra = extraSectionInlineRegex.matchEntire(line)
            if (inlineExtra != null) {
                inRecipeNoteBlock = false
                mode = "extra"
                val content = inlineExtra.groupValues[2].replace("**", "").trim()
                if (content.isNotEmpty()) {
                    recipeNote = if (recipeNote.isEmpty()) content else "$recipeNote\n$content"
                }
                continue
            }
        }
        recipeNoteRegex.matchEntire(line)?.let { m ->
            val extracted = m.groupValues[1].trim()
            if (extracted.isNotEmpty()) {
                recipeNote = if (recipeNote.isEmpty()) extracted else "$recipeNote\n$extracted"
            }
            inRecipeNoteBlock = true
            continue
        }
        if (inRecipeNoteBlock) {
            val contMatch = recipeNoteContRegex.matchEntire(line)
            if (contMatch != null) {
                val extracted = contMatch.groupValues[1].trim()
                if (extracted.isNotEmpty()) {
                    recipeNote = if (recipeNote.isEmpty()) extracted else "$recipeNote\n$extracted"
                }
                continue
            } else {
                inRecipeNoteBlock = false
            }
        }

        if (mode == "extra") {
            val cleanedExtra = line.replace(Regex("""^[-*•]\s*"""), "").replace("**", "").trim()
            if (cleanedExtra.isNotEmpty()) {
                recipeNote = if (recipeNote.isEmpty()) cleanedExtra else "$recipeNote\n$cleanedExtra"
            }
            continue
        }

        if (mode == "ing" || (Regex("""^[-*•]""").containsMatchIn(line) && mode != "step")) {
            if (isIngredientSubheader(line)) {
                val label = line.replace(Regex("""^[#*\-•\s]+"""), "").replace("**", "").trimEnd(':').trim()
                if (label.isNotEmpty()) ignoredSubheaders += label
            } else {
                rawIngredients += line
            }
        } else if (mode == "step" || Regex("""^\d+[.)]\s+""").containsMatchIn(line)) {
            val stepNoteMatch = stepNoteRegex.matchEntire(line)
            if (stepNoteMatch != null && rawSteps.isNotEmpty()) {
                val noteText = stepNoteMatch.groupValues[1].trim()
                if (noteText.isNotEmpty()) {
                    val (prevStep, prevNote) = rawSteps.last()
                    val combined = if (prevNote.isEmpty()) noteText else "$prevNote\n$noteText"
                    rawSteps[rawSteps.lastIndex] = prevStep to combined
                }
            } else if (stepNoteMatch == null) {
                rawSteps += line to ""
            }
        } else if (mode == "header") {
            headerLines += line
        }
    }

    if (rawIngredients.isEmpty() || rawSteps.isEmpty()) return null

    val headerBlock = (listOf(lines[0]) + headerLines).joinToString("\n")
        .replace("**", "")
        .replace("__", "")
    val headerLower = headerBlock.lowercase()

    val servings = Regex("""(?:porzioni|persone)\s*:?\s*(\d+)""")
        .find(headerLower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, MAX_SERVINGS)
        ?: Regex("""\bper\s+(\d+)\s*(?:persone|porzioni|commensali|ospiti)\b""")
            .find(headerLower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, MAX_SERVINGS)
        ?: 2

    val timeMin = parseHeaderTotalTimeMin(headerBlock, headerLines)

    val explicitCategory = Regex("""categoria\s*:\s*([^|\n]+)""", RegexOption.IGNORE_CASE)
        .find(headerBlock)?.groupValues?.get(1)?.let { normalizeCategoryOrNull(it) }

    val parsedTags = Regex("""tags?\s*:\s*([^|\n]+)""", RegexOption.IGNORE_CASE)
        .find(headerBlock)?.groupValues?.get(1)
        ?.split(",", ";", "#")
        ?.map { it.trim().lowercase() }
        ?.filter { it.isNotEmpty() }
        ?.distinct()
        ?: emptyList()

    val ingredients = rawIngredients.map { parseIngredientLine(it) }
    val unrecognized = rawIngredients.zip(ingredients).mapNotNull { (rawLine, ing) ->
        if (ing.amount == null && ing.unit.isBlank()) rawLine.replace(Regex("""^[-*•]\s*"""), "").trim() else null
    }
    val steps = rawSteps.map { (line, stepNote) -> parseStepLine(line, ingredients, existingNote = stepNote) }

    val inferredCat = explicitCategory ?: inferRecipeCategory(title, ingredients)

    val recipe = Recipe(
        id = "llm_${System.currentTimeMillis()}",
        title = title,
        category = inferredCat,
        source = "Da AI",
        timeMin = timeMin,
        baseServings = servings,
        favorite = false,
        photo = null,
        note = recipeNote,
        ingredients = ingredients,
        steps = steps,
        tags = parsedTags,
        createdAt = System.currentTimeMillis()
    )
    return ParsedRecipeResult(
        recipe = recipe,
        unrecognizedIngredients = unrecognized,
        ignoredSubheaders = ignoredSubheaders
    )
}

fun parseLLMRecipe(raw: String): Recipe? = parseLLMRecipeDetailed(raw)?.recipe

fun diagnoseLLMRecipeFailure(raw: String): String? {
    if (raw.isBlank()) return null
    if (parseLLMRecipeDetailed(raw) != null) return null

    val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size < 3) {
        return "Testo troppo corto: servono almeno titolo, lista ingredienti e passaggi."
    }

    var mode = "header"
    var ingCount = 0
    var stepCount = 0
    for (i in 1 until lines.size) {
        val line = lines[i]
        val low = line.lowercase()
        if (Regex("""^#*\s*\*?\*?ingredienti""").containsMatchIn(low)) {
            mode = "ing"
            continue
        }
        if (Regex("""^#*\s*\*?\*?(preparazione|procedimento|istruzioni|passaggi)""").containsMatchIn(low)) {
            mode = "step"
            continue
        }
        if (low.startsWith("porzioni:") || low.startsWith("tempo:") || low.startsWith("categoria:") ||
            low.startsWith("tag:") || low.startsWith("tags:") ||
            (low.startsWith("per ") && low.contains("min"))
        ) {
            continue
        }
        if (mode == "ing" || (Regex("""^[-*•]""").containsMatchIn(line) && mode != "step")) {
            if (!isIngredientSubheader(line)) ingCount++
        } else if (mode == "step" || Regex("""^\d+[.)]\s+""").containsMatchIn(line)) {
            stepCount++
        }
    }

    return when {
        ingCount == 0 && stepCount == 0 ->
            "Formato non riconosciuto: aggiungi le sezioni '## Ingredienti' (righe con '-') e '## Preparazione' (passi numerati '1.')."
        ingCount == 0 ->
            "Mancano gli ingredienti: aggiungi una sezione '## Ingredienti' con gli ingredienti preceduti da '-'."
        stepCount == 0 ->
            "Mancano i passaggi: aggiungi una sezione '## Preparazione' con i passi numerati (1., 2., …)."
        else ->
            "Impossibile riconoscere la ricetta. Verifica che titolo, ingredienti e preparazione siano separati."
    }
}

fun toFogliaMarkdown(
    recipe: Recipe,
    includeNotes: Boolean = false,
    targetServings: Int? = null
): String {
    val effectiveServings = targetServings?.coerceAtLeast(1) ?: recipe.baseServings.coerceAtLeast(1)
    val factor = effectiveServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
    val isScaled = abs(factor - 1.0) > 0.001

    val sb = StringBuilder()
    sb.appendLine("# ${recipe.title}")
    val metaParts = mutableListOf(
        "Porzioni: $effectiveServings",
        "Tempo: ${recipe.timeMin} min",
        "Categoria: ${recipe.category}"
    )
    if (recipe.tags.isNotEmpty()) {
        metaParts += "Tag: ${recipe.tags.joinToString(", ")}"
    }
    sb.appendLine(metaParts.joinToString(" | "))
    sb.appendLine()

    if (includeNotes && recipe.note.isNotBlank()) {
        val noteLines = recipe.note.lines().map { it.trim() }.filter { it.isNotEmpty() }
        noteLines.forEachIndexed { nIdx, line ->
            if (nIdx == 0) sb.appendLine("> Nota: $line")
            else sb.appendLine("> $line")
        }
        sb.appendLine()
    }

    sb.appendLine("## Ingredienti")
    recipe.ingredients.forEach { ing ->
        val scaledIng = if (isScaled) {
            ing.copy(
                amount = ing.amount?.let { it * factor },
                maxAmount = ing.maxAmount?.let { it * factor }
            )
        } else {
            ing
        }
        sb.appendLine("- ${formatExactIngredientLine(scaledIng)}")
    }
    sb.appendLine()

    sb.appendLine("## Preparazione")
    recipe.steps.forEachIndexed { idx, step ->
        val stepText = if (isScaled) scaleStepText(step.text, factor, recipe.ingredients) else step.text
        val timerSuffix = step.allDurationsSec.joinToString("") { sec ->
            if (sec >= 60 && sec % 60 == 0) " [timer: ${sec / 60} min]" else " [timer: $sec sec]"
        }
        sb.appendLine("${idx + 1}. $stepText$timerSuffix")
        if (includeNotes && step.note.isNotBlank()) {
            step.note.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { noteLine ->
                sb.appendLine("   _Nota: ${noteLine}_")
            }
        }
    }
    return sb.toString().trimEnd()
}

fun createRecipeCopy(original: Recipe, nowMs: Long = System.currentTimeMillis()): Recipe {
    val baseTitle = original.title.removeSuffix(" (copia)")
    return original.copy(
        id = "copy_${nowMs}_${(100..999).random()}",
        title = "$baseTitle (copia)",
        favorite = false,
        createdAt = nowMs,
        lastCookedAt = null,
        cookedCount = 0
    )
}

fun canonicalShoppingUnit(unit: String): String {
    return when (unit.trim().lowercase().trimEnd('.')) {
        "gr", "g", "grammo", "grammi" -> "g"
        "kg", "chilo", "chili", "chilogrammo", "chilogrammi" -> "kg"
        "ml", "millilitro", "millilitri" -> "ml"
        "cl", "centilitro", "centilitri" -> "cl"
        "dl", "decilitro", "decilitri" -> "dl"
        "lt", "l", "litro", "litri" -> "l"
        "cucchiaio", "cucchiai" -> "cucchiai"
        "cucchiaino", "cucchiaini" -> "cucchiaini"
        "spicchio", "spicchi" -> "spicchi"
        "rametto", "rametti" -> "rametti"
        "filetto", "filetti" -> "filetti"
        "fetta", "fette" -> "fette"
        "foglia", "foglie" -> "foglie"
        "tazza", "tazze" -> "tazze"
        "bicchiere", "bicchieri" -> "bicchieri"
        "vasetto", "vasetti" -> "vasetti"
        "bustina", "bustine" -> "bustine"
        "scatola", "scatole" -> "scatole"
        "lattina", "lattine", "latta" -> "lattine"
        "pizzico", "pizzichi" -> "pizzichi"
        "manciata", "manciate" -> "manciate"
        "ciuffo", "ciuffi" -> "ciuffi"
        "mazzetto", "mazzetti" -> "mazzetti"
        "presa", "prese" -> "prese"
        "pezzo", "pezzi", "pz" -> "pz"
        "q.b", "qb", "quanto basta" -> "q.b."
        else -> unit.trim().lowercase()
    }
}

private val HOUSEHOLD_VOLUME_UNITS = setOf("cucchiai", "cucchiaini", "tazze")

private fun unitMergeFamily(canonUnit: String): String = when (canonUnit) {
    "mg", "g", "kg" -> "mass"
    "ml", "cl", "dl", "l", "cucchiai", "cucchiaini", "tazze" -> "volume"
    "", "pz" -> "count"
    else -> canonUnit
}

private fun toFamilyBase(amount: Double?, canonUnit: String): Double? {
    if (amount == null) return null
    return when (canonUnit) {
        "mg" -> amount / 1000.0
        "kg" -> amount * 1000.0
        "cl" -> amount * 10.0
        "dl" -> amount * 100.0
        "l" -> amount * 1000.0
        "cucchiai" -> amount * 15.0
        "cucchiaini" -> amount * 5.0
        "tazze" -> amount * 240.0
        else -> amount
    }
}

private fun formatMergedUnitAndAmounts(
    baseAmount: Double?,
    baseMax: Double?,
    family: String,
    fallbackUnit: String
): Triple<Double?, Double?, String> {
    if (family == "mass" && baseAmount != null) {
        return if (baseAmount >= 1000.0) {
            Triple(baseAmount / 1000.0, baseMax?.div(1000.0), "kg")
        } else {
            Triple(baseAmount, baseMax, "g")
        }
    }
    if (family == "volume" && baseAmount != null) {
        return if (baseAmount >= 1000.0) {
            Triple(baseAmount / 1000.0, baseMax?.div(1000.0), "l")
        } else {
            Triple(baseAmount, baseMax, "ml")
        }
    }
    if (family == "count") {
        return Triple(baseAmount, baseMax, "")
    }
    val displayUnit = when {
        fallbackUnit == "cucchiai" && baseAmount != null && abs(baseAmount - 1.0) < 0.01 && baseMax == null -> "cucchiaio"
        fallbackUnit == "cucchiaini" && baseAmount != null && abs(baseAmount - 1.0) < 0.01 && baseMax == null -> "cucchiaino"
        fallbackUnit == "tazze" && baseAmount != null && abs(baseAmount - 1.0) < 0.01 && baseMax == null -> "tazza"
        fallbackUnit == "spicchi" && baseAmount != null && abs(baseAmount - 1.0) < 0.01 && baseMax == null -> "spicchio"
        fallbackUnit == "manciate" && baseAmount != null && abs(baseAmount - 1.0) < 0.01 && baseMax == null -> "manciata"
        fallbackUnit == "filetti" && baseAmount != null && abs(baseAmount - 1.0) < 0.01 && baseMax == null -> "filetto"
        else -> fallbackUnit
    }
    return Triple(baseAmount, baseMax, displayUnit)
}

private val SHOPPING_TOKEN_REGEX = Regex("""[\p{L}\d]+""")

fun normalizeShoppingNameKey(name: String): String {
    val norm = normalizeForSearch(name)
    if (norm.isEmpty()) return ""
    return SHOPPING_TOKEN_REGEX.findAll(norm)
        .map { italianWordStem(it.value) }
        .joinToString(" ")
}

fun normalizeShoppingKey(name: String, unit: String): Pair<String, String> {
    val canon = canonicalShoppingUnit(unit)
    return normalizeShoppingNameKey(name) to unitMergeFamily(canon)
}

fun mergeShoppingItems(existing: List<ShoppingItem>, incoming: List<ShoppingItem>): List<ShoppingItem> {
    val result = existing.toMutableList()
    for (item in incoming) {
        val incomingCanon = canonicalShoppingUnit(item.unit)
        val key = normalizeShoppingKey(item.name, item.unit)
        val normName = key.first

        // Exact (name, family) match first; otherwise let quantified items absorb q.b. (in either order)
        val idx = result.indexOfFirst { normalizeShoppingKey(it.name, it.unit) == key }.takeIf { it >= 0 }
            ?: if (incomingCanon == "q.b.") {
                result.indexOfFirst { normalizeShoppingNameKey(it.name) == normName }
            } else {
                result.indexOfFirst { normalizeShoppingNameKey(it.name) == normName && canonicalShoppingUnit(it.unit) == "q.b." }
            }

        if (idx >= 0) {
            val prev = result[idx]
            val prevCanon = canonicalShoppingUnit(prev.unit)
            val mergedTitles = (prev.allRecipeTitles + item.allRecipeTitles).distinct()
            // Case A: incoming is q.b. and existing already has a quantity -> keep existing quantity & checked state, but merge contributing recipe titles
            if (incomingCanon == "q.b." && prevCanon != "q.b.") {
                if (mergedTitles != prev.allRecipeTitles) {
                    result[idx] = prev.copy(
                        recipeTitle = mergedTitles.firstOrNull(),
                        recipeTitles = mergedTitles
                    )
                }
                continue
            }
            // Case B: existing is q.b. and incoming has a real quantity -> upgrade to quantified item
            val effectivePrevCanon = if (prevCanon == "q.b.") incomingCanon else prevCanon
            val preserveSameHouseholdUnit = effectivePrevCanon == incomingCanon && incomingCanon in HOUSEHOLD_VOLUME_UNITS
            val family = if (preserveSameHouseholdUnit) incomingCanon else unitMergeFamily(effectivePrevCanon)
            val prevAmt = when {
                prevCanon == "q.b." -> null
                preserveSameHouseholdUnit -> prev.amount
                else -> toFamilyBase(prev.amount, prevCanon)
            }
            val prevMax = when {
                prevCanon == "q.b." -> null
                preserveSameHouseholdUnit -> prev.maxAmount
                else -> toFamilyBase(prev.maxAmount, prevCanon)
            }
            val incAmt = if (preserveSameHouseholdUnit) item.amount else toFamilyBase(item.amount, incomingCanon)
            val incMax = if (preserveSameHouseholdUnit) item.maxAmount else toFamilyBase(item.maxAmount, incomingCanon)

            val mergedBaseAmount = when {
                prevAmt != null && incAmt != null -> prevAmt + incAmt
                else -> prevAmt ?: incAmt
            }
            val mergedBaseMax = when {
                prevMax != null && incMax != null -> prevMax + incMax
                prevMax != null && incAmt != null -> prevMax + incAmt
                prevAmt != null && incMax != null -> prevAmt + incMax
                else -> prevMax ?: incMax
            }
            val (finalAmount, finalMax, finalUnit) = formatMergedUnitAndAmounts(
                mergedBaseAmount,
                mergedBaseMax,
                family,
                effectivePrevCanon.ifBlank { incomingCanon }
            )
            val addedPositiveQuantity = (incAmt != null && incAmt > 0.0) || (incMax != null && incMax > 0.0)
            val nextChecked = if (prev.checked && !addedPositiveQuantity) true else false
            // Prefer plural/multi-unit display name when merging e.g. "1 Uovo" + "2 Uova" -> "3 Uova"
            val displayName = if (
                finalAmount != null && finalAmount > 1.0 &&
                prev.amount != null && prev.amount <= 1.0 &&
                item.amount != null && item.amount > 1.0
            ) {
                item.name
            } else {
                prev.name
            }
            result[idx] = prev.copy(
                name = displayName,
                amount = finalAmount,
                maxAmount = finalMax,
                unit = finalUnit,
                checked = nextChecked,
                recipeTitle = mergedTitles.firstOrNull(),
                recipeTitles = mergedTitles
            )
        } else {
            val preserveHousehold = incomingCanon in HOUSEHOLD_VOLUME_UNITS
            val family = if (preserveHousehold) incomingCanon else unitMergeFamily(incomingCanon)
            val baseAmt = if (preserveHousehold) item.amount else toFamilyBase(item.amount, incomingCanon)
            val baseMax = if (preserveHousehold) item.maxAmount else toFamilyBase(item.maxAmount, incomingCanon)
            val (finalAmount, finalMax, finalUnit) = formatMergedUnitAndAmounts(
                baseAmt,
                baseMax,
                family,
                incomingCanon
            )
            val normalizedTitles = item.allRecipeTitles
            result.add(
                item.copy(
                    amount = finalAmount,
                    maxAmount = finalMax,
                    unit = finalUnit,
                    recipeTitle = normalizedTitles.firstOrNull(),
                    recipeTitles = normalizedTitles
                )
            )
        }
    }
    return result
}

fun parseManualShoppingItem(rawText: String, nowMs: Long = System.currentTimeMillis()): ShoppingItem? {
    val clean = rawText.trim()
    if (clean.isEmpty()) return null
    val ing = parseIngredientLine(clean)
    val finalName = ing.name.ifBlank { clean }
    return ShoppingItem(
        id = "manual_${nowMs}_${(100..999).random()}",
        name = finalName.replaceFirstChar { it.uppercase() },
        amount = ing.amount,
        maxAmount = ing.maxAmount,
        unit = ing.unit,
        checked = false,
        recipeTitle = null
    )
}

fun findReopenedCheckedShoppingItems(
    existing: List<ShoppingItem>,
    merged: List<ShoppingItem>
): List<String> {
    val previouslyCheckedIds = existing.filter { it.checked }.mapTo(HashSet()) { it.id }
    if (previouslyCheckedIds.isEmpty()) return emptyList()
    return merged.filter { it.id in previouslyCheckedIds && !it.checked }.map { it.name }
}

fun normalizeAisleOverrideKey(name: String): String = normalizeForSearch(name)

fun resolveShoppingAisle(
    name: String,
    overrides: Map<String, ShoppingAisle> = emptyMap()
): ShoppingAisle {
    val key = normalizeAisleOverrideKey(name)
    val direct = overrides[key]
    if (direct != null) return direct
    // Backward compatibility with any previously saved accented keys in prefs
    val legacyMatch = overrides.entries.firstOrNull { normalizeAisleOverrideKey(it.key) == key }?.value
    return legacyMatch ?: inferShoppingAisle(name)
}

fun inferShoppingAisle(name: String): ShoppingAisle {
    val low = name.lowercase()
    return when {
        // Explicit pantry exceptions that contain produce/dairy root words
        Regex("""passat|pelat|concentrat[oa]?\s+di\s+pomodor|polpa\s+di\s+pomodor|latte\s+di\s+(?:cocco|soia|mandorl|avena|riso)""").containsMatchIn(low) -> ShoppingAisle.DISPENSA
        Regex("""limon|cipoll|scalogn|aglio|zenzero|pomodor|zucchin|carot|patat|insalat|spinac|basilic|timo|rosmarin|prezzemol|sedan|peperon|melanzan|fung|broccoli|cavol|mela|banana|aranci|fragol|avocado|rucola|porr|zucca|piselli|fagiolin""").containsMatchIn(low) -> ShoppingAisle.ORTOFRUTTA
        Regex("""latte|burro|parmigian|pecorin|mozzarell|mascarpon|ricott|formagg|yogurt|panna|uov|tuorl|album|scamorz|gorgonzol|stracchin|philadelphia|grana""").containsMatchIn(low) -> ShoppingAisle.LATTICINI
        Regex("""pollo|salmon|carne|pesce|bistecc|tacchin|manzo|maiale|orata|branzin|tonno|gamber|prosciutt|pancett|guancial|speck|salsicc|macinat|filett|bresaol|merluzz""").containsMatchIn(low) -> ShoppingAisle.CARNE_PESCE
        Regex("""pasta|spaghett|riso|farin|zuccher|olio|sale|pepe|brodo|lenticch|fagiol|ceci|savoiard|caff|cacao|miso|soia|miele|sesam|cumin|paprik|origan|aceto|vino|pane|pangrattat|lievit|bicarbonat|cioccolat|biscott|passat|pelat|cocco|avena|mais""").containsMatchIn(low) -> ShoppingAisle.DISPENSA
        else -> ShoppingAisle.ALTRO
    }
}

data class ShoppingItemUpdateResult(
    val items: List<ShoppingItem>,
    val aisleOverrides: Map<String, ShoppingAisle>,
    val mergedWithExisting: Boolean
)

fun updateShoppingItemInList(
    items: List<ShoppingItem>,
    aisleOverrides: Map<String, ShoppingAisle>,
    itemId: String,
    rawText: String
): ShoppingItemUpdateResult? {
    val targetIdx = items.indexOfFirst { it.id == itemId }
    if (targetIdx < 0) return null
    val parsed = parseManualShoppingItem(rawText) ?: return null
    val existing = items[targetIdx]
    val edited = existing.copy(
        name = parsed.name,
        amount = parsed.amount,
        maxAmount = parsed.maxAmount,
        unit = parsed.unit
    )

    val oldKey = normalizeAisleOverrideKey(existing.name)
    val newKey = normalizeAisleOverrideKey(edited.name)
    val updatedOverrides = if (oldKey != newKey && oldKey in aisleOverrides) {
        val prevAisle = aisleOverrides.getValue(oldKey)
        val stillUsedByOther = items.any { it.id != itemId && normalizeAisleOverrideKey(it.name) == oldKey }
        buildMap {
            putAll(aisleOverrides)
            if (!stillUsedByOther) remove(oldKey)
            if (newKey !in this) put(newKey, prevAisle)
        }
    } else {
        aisleOverrides
    }

    val others = items.filterNot { it.id == itemId }
    val merged = mergeShoppingItems(others, listOf(edited))
    return if (merged.size == others.size) {
        ShoppingItemUpdateResult(
            items = merged,
            aisleOverrides = updatedOverrides,
            mergedWithExisting = true
        )
    } else {
        val inPlace = items.toMutableList().apply { set(targetIdx, edited) }
        ShoppingItemUpdateResult(
            items = inPlace,
            aisleOverrides = updatedOverrides,
            mergedWithExisting = false
        )
    }
}

fun formatShoppingListText(
    items: List<ShoppingItem>,
    aisleOverrides: Map<String, ShoppingAisle> = emptyMap()
): String {
    if (items.isEmpty()) return ""
    fun formatRow(item: ShoppingItem): String {
        val mark = if (item.checked) "[x]" else "[ ]"
        val qty = formatIngredientQuantity(
            Ingredient(amount = item.amount, unit = item.unit, name = item.name, maxAmount = item.maxAmount),
            1.0
        )
        return if (qty.isNotBlank()) "$mark $qty ${item.name}" else "$mark ${item.name}"
    }

    val toBuy = items.filter { !it.checked }
    val checked = items.filter { it.checked }

    return buildString {
        appendLine("Lista della spesa — Foglia")
        appendLine()
        if (toBuy.isNotEmpty()) {
            val byAisle = toBuy.groupBy { resolveShoppingAisle(it.name, aisleOverrides) }
            val orderedAisles = ShoppingAisle.entries.filter { byAisle.containsKey(it) }
            if (orderedAisles.size > 1) {
                orderedAisles.forEachIndexed { idx, aisle ->
                    if (idx > 0) appendLine()
                    appendLine("${aisle.label}:")
                    byAisle[aisle].orEmpty().forEach { appendLine(formatRow(it)) }
                }
            } else {
                toBuy.forEach { appendLine(formatRow(it)) }
            }
        }
        if (checked.isNotEmpty()) {
            if (toBuy.isNotEmpty()) appendLine()
            appendLine("Nel carrello:")
            checked.forEach { appendLine(formatRow(it)) }
        }
    }.trimEnd()
}

fun buildPromptTemplate(isSystemMode: Boolean): String {
    val cats = ALL_CATEGORIES.joinToString(", ")
    val schema = """
# Titolo della ricetta
Porzioni: 2 | Tempo: 20 min | Categoria: Primi
Tag: veloce, vegetariano

## Ingredienti
- 200 g Pasta
- 100 ml Latte
- 1 cucchiaio Olio extravergine d'oliva

## Preparazione
1. Passaggio chiaro e diretto (indica qui eventuali temperature o tagli, es. latte tiepido). [timer: 45 sec]
2. Cottura principale. [timer: 5 min]
3. Eventuale riposo lungo. [timer: 1 ora e 30 min]
    """.trimIndent()

    val timerRule = "Usa l'unità più naturale per i timer in secondi, minuti o ore (es. [timer: 45 sec], [timer: 5 min], [timer: 1 ora e 30 min])."
    val stdIngRule = "Negli ingredienti usa sempre il nome standard dell'ingrediente base (es. 'Latte', non 'latte tiepido'; 'Burro', non 'burro freddo a cubetti') e descrivi temperatura, taglio o stato nei passaggi."
    val copyPasteNote = "Restituisci l'output in formato copia-incollabile, pronto da incollare direttamente nell'import di Foglia, senza blocchi di codice né testo extra."
    return if (isSystemMode) {
        "Quando ti chiedo di formattare o esportare una ricetta per Foglia, rispondi SEMPRE e SOLO con questo formato markdown (Categoria: $cats; inserisci un [timer: ...] alla fine di ogni passaggio con cottura o riposo; niente introduzioni né commenti finali). $timerRule $stdIngRule $copyPasteNote\n\n$schema"
    } else {
        "Perfetto! Ora riscrivi la versione finale di questa ricetta usando ESATTAMENTE e SOLO questo formato compatibile con l'app Foglia (niente testo prima o dopo; Categoria: $cats; aggiungi un [timer: ...] alla fine di ogni passaggio che richiede un timer). $timerRule $stdIngRule $copyPasteNote\n\n$schema"
    }
}

fun buildAiRefinePrompt(
    recipe: Recipe,
    preset: AiRefinePreset?,
    customRequest: String = ""
): String {
    val cats = ALL_CATEGORIES.joinToString(", ")
    val requestParts = buildList {
        if (preset != null) add(preset.instruction)
        if (customRequest.isNotBlank()) add(customRequest.trim())
    }.joinToString(" ").ifBlank {
        "Proponi una variante migliorata di questa ricetta."
    }

    val md = toFogliaMarkdown(recipe, includeNotes = true)
    return buildString {
        appendLine("Adatta la seguente ricetta secondo questa richiesta:")
        appendLine(requestParts)
        appendLine()
        appendLine("Rispondi SOLO con la ricetta aggiornata nello stesso formato markdown compatibile con Foglia (Categoria: $cats; mantieni i [timer: ...] nei passaggi con cottura o riposo usando l'unità più naturale tra secondi, minuti e ore, es. [timer: 45 sec], [timer: 5 min], [timer: 1 ora e 30 min]; niente introduzioni né commenti finali). Negli ingredienti usa sempre il nome standard dell'ingrediente base (es. 'Latte', non 'latte tiepido'; 'Burro', non 'burro freddo a cubetti') e sposta preparazione o temperatura nei passaggi. Restituisci l'output in formato copia-incollabile, pronto da incollare direttamente nell'import di Foglia, senza blocchi di codice né testo extra:")
        appendLine()
        append(md)
    }
}

private fun textMatchesPantryTokens(text: String, termStems: List<String>): Boolean {
    if (termStems.isEmpty()) return false
    val textStems = WORD_TOKEN_REGEX.findAll(normalizeForSearch(text))
        .map { italianWordStem(it.value) }
        .toHashSet()
    return termStems.all { it in textStems }
}

fun suggestRecipesForTonight(
    recipes: List<Recipe>,
    maxTimeMin: Int? = null,
    pantryQuery: String = "",
    nowMs: Long = System.currentTimeMillis(),
    limit: Int = 3,
    shuffleSeed: Int = 0
): List<RecipeSuggestion> {
    if (recipes.isEmpty()) return emptyList()
    val hasExplicitSeparator = pantryQuery.any { it == ',' || it == ';' || it == '\n' }
    fun parseTermsFromChunks(chunks: List<String>): List<Pair<String, List<String>>> =
        chunks.map { it.trim() }
            .mapNotNull { raw ->
                val norm = normalizeForSearch(raw)
                if (norm.length < 2) return@mapNotNull null
                val stems = WORD_TOKEN_REGEX.findAll(norm)
                    .map { italianWordStem(it.value) }
                    .distinct()
                    .toList()
                if (stems.isEmpty()) null else raw to stems
            }

    val primaryTerms = parseTermsFromChunks(pantryQuery.split(",", ";", "\n"))

    val candidates = recipes.filter { r ->
        !r.archived && (maxTimeMin == null || r.timeMin <= maxTimeMin)
    }
    if (candidates.isEmpty()) return emptyList()

    fun scoreWithTerms(terms: List<Pair<String, List<String>>>): List<Pair<Int, RecipeSuggestion>> {
        return candidates.mapNotNull { r ->
            val matchedIngredients = mutableListOf<String>()
            val matchedInTitle = mutableListOf<String>()
            if (terms.isNotEmpty()) {
                terms.forEach { (rawTerm, termStems) ->
                    val matchedIng = r.ingredients.firstOrNull { textMatchesPantryTokens(it.name, termStems) }
                    when {
                        matchedIng != null -> if (matchedIng.name !in matchedIngredients) matchedIngredients += matchedIng.name
                        textMatchesPantryTokens(r.title, termStems) -> if (rawTerm !in matchedInTitle) matchedInTitle += rawTerm
                    }
                }
            }
            if (terms.isNotEmpty() && matchedIngredients.isEmpty() && matchedInTitle.isEmpty()) {
                return@mapNotNull null
            }

            val daysSinceCooked = r.lastCookedAt?.let { last ->
                ((nowMs - last).coerceAtLeast(0L) / 86_400_000L).toInt()
            }
            val freshnessScore = when {
                daysSinceCooked == null -> 30
                daysSinceCooked >= 14 -> 25 + (daysSinceCooked.coerceAtMost(60) / 3)
                daysSinceCooked >= 7 -> 15
                else -> 0
            }
            val favBoost = if (r.favorite) 6 else 0
            val speedBoost = if (r.timeMin <= 20) 5 else 0
            val score = matchedIngredients.size * 50 + matchedInTitle.size * 15 + freshnessScore + favBoost + speedBoost

            val reason = when {
                matchedIngredients.isNotEmpty() -> {
                    val label = if (matchedIngredients.size == 1) "1 ingrediente in frigo" else "${matchedIngredients.size} ingredienti in frigo"
                    "$label (${matchedIngredients.joinToString(", ")})"
                }
                matchedInTitle.isNotEmpty() -> {
                    "Nel titolo (${matchedInTitle.joinToString(", ")})"
                }
                daysSinceCooked == null -> "Mai provata · ${r.timeMin} min"
                daysSinceCooked >= 7 -> "Non la cucini da $daysSinceCooked giorni"
                r.timeMin <= 20 -> "Pronta in ${r.timeMin} min"
                else -> "Ottima idea per stasera · ${r.timeMin} min"
            }

            score to RecipeSuggestion(recipe = r, matchedIngredients = matchedIngredients, reason = reason)
        }
    }

    var scored = scoreWithTerms(primaryTerms)
    if (scored.isEmpty() && !hasExplicitSeparator && primaryTerms.size == 1 && primaryTerms[0].second.size > 1) {
        val wordTerms = parseTermsFromChunks(
            pantryQuery.trim().split(Regex("""\s+""")).filter { w ->
                val norm = normalizeForSearch(w)
                norm.length >= 2 && norm !in INGREDIENT_STOPWORDS
            }
        )
        if (wordTerms.isNotEmpty()) {
            scored = scoreWithTerms(wordTerms)
        }
    }

    val ranked = scored
        .sortedByDescending { it.first }
        .map { it.second }

    if (shuffleSeed <= 0 || ranked.size <= limit) {
        return ranked.take(limit)
    }

    val pool = ranked.take(maxOf(limit * 3, 9))
    val baseIds = pool.take(limit).map { it.recipe.id }.toSet()
    val candidate = pool.shuffled(kotlin.random.Random(shuffleSeed * 31 + 7)).take(limit)
    if (candidate.map { it.recipe.id }.toSet() != baseIds) {
        return candidate
    }
    // Guarantee at least one different recipe when pool is small (e.g. 4–5 items)
    val start = (shuffleSeed % (pool.size - 1)) + 1
    return List(limit) { idx -> pool[(start + idx) % pool.size] }
}

val LLM_PRESET_RISOTTO = """
# Risotto al Limone e Timo Fresco
Porzioni: 2 | Tempo: 22 min | Categoria: Primi

## Ingredienti
- 180 g Riso Carnaroli
- 700 ml Brodo vegetale
- 1 Scalogno
- 1 Limone
- 40 g Parmigiano Reggiano
- 30 g Burro
- 2 rametti Timo fresco

## Preparazione
1. Fai appassire lo scalogno tritato fine con metà del burro a fuoco dolce senza farlo colorire. [timer: 3 min]
2. Aggiungi il riso Carnaroli e tostalo mescolando finché i chicchi diventano traslucidi. [timer: 2 min]
3. Versa il brodo vegetale bollente un mestolo alla volta mantenendo il risotto sempre morbido. [timer: 14 min]
4. A fuoco spento aggiungi succo e scorza grattugiata del limone, Parmigiano grattugiato, il burro freddo rimasto a cubetti e il timo fresco.
5. Copri e lascia mantecare prima di servire. [timer: 2 min]
""".trimIndent()

val INITIAL_RECIPES: List<Recipe> = listOf(
    Recipe(
        id = "cacio-pepe",
        title = "Cacio e Pepe Cremosa",
        category = "Primi",
        source = "Da Gemini",
        timeMin = 18,
        baseServings = 2,
        favorite = true,
        photo = "drawable:cacio_pepe",
        note = "Usa padella di acciaio o ferro: trattiene meglio il calore della mantecatura.",
        tags = listOf("veloce", "vegetariano"),
        createdAt = 4L,
        ingredients = listOf(
            Ingredient(200.0, "g", "Spaghettoni trafilati al bronzo"),
            Ingredient(140.0, "g", "Pecorino Romano DOP grattugiato fine"),
            Ingredient(1.0, "cucchiaio", "Pepe nero in grani pestato grosso"),
            Ingredient(1.0, "presa", "Sale grosso per acqua (poco)")
        ),
        steps = listOf(
            RecipeStep(
                text = "Porta a bollore una pentola con poca acqua leggermente salata per concentrare l’amido.",
                ingIndices = listOf(3)
            ),
            RecipeStep(
                text = "Tosta il pepe nero pestato in una padella ampia a fuoco dolce per 2 minuti finché sprigiona aroma, poi sfuma con un mestolo di acqua di cottura.",
                durationSec = 120,
                ingIndices = listOf(2),
                note = "Fiamma bassissima o il pepe diventa amaro."
            ),
            RecipeStep(
                text = "Cuoci gli spaghettoni per 8 minuti (2 minuti in meno rispetto alla confezione).",
                durationSec = 480,
                ingIndices = listOf(0)
            ),
            RecipeStep(
                text = "Nel frattempo mescola il Pecorino grattugiato con poca acqua di cottura tiepida fino a ottenere una crema densa e liscia senza grumi.",
                ingIndices = listOf(1)
            ),
            RecipeStep(
                text = "Scola la pasta nella padella col pepe a fuoco spento, attendi 1 minuto e manteca con la crema di Pecorino aggiungendo acqua solo se serve.",
                durationSec = 60,
                ingIndices = listOf(0, 1),
                note = "Mai fuoco acceso col pecorino, altrimenti fila."
            )
        )
    ),
    Recipe(
        id = "salmone-miso",
        title = "Salmone Glassato al Miso e Limone",
        category = "Secondi",
        source = "Da ChatGPT",
        timeMin = 20,
        baseServings = 2,
        favorite = false,
        photo = "drawable:salmone_miso",
        tags = listOf("veloce", "forno"),
        createdAt = 3L,
        ingredients = listOf(
            Ingredient(2.0, "filetti", "Salmone fresco con pelle"),
            Ingredient(2.0, "cucchiai", "Pasta di miso bianco"),
            Ingredient(1.0, "cucchiaio", "Miele millefiori"),
            Ingredient(1.0, "cucchiaio", "Salsa di soia"),
            Ingredient(0.5, "", "Limone (succo e scorza)"),
            Ingredient(1.0, "cucchiaino", "Semi di sesamo tostati")
        ),
        steps = listOf(
            RecipeStep("Preriscalda il forno ventilato a 200 °C e rivesti una teglia con carta forno."),
            RecipeStep(
                text = "Mescola in una ciotola miso bianco, miele, salsa di soia e il succo di limone fino a ottenere una glassa omogenea.",
                ingIndices = listOf(1, 2, 3, 4)
            ),
            RecipeStep(
                text = "Spennella abbondantemente i filetti di salmone e inforna per 12 minuti finché la superficie caramella leggermente.",
                durationSec = 720,
                ingIndices = listOf(0)
            ),
            RecipeStep(
                text = "Sforna, completa con scorza di limone grattugiata e semi di sesamo, poi lascia riposare 2 minuti prima di servire.",
                durationSec = 120,
                ingIndices = listOf(4, 5)
            )
        )
    ),
    Recipe(
        id = "zuppa-lenticchie",
        title = "Zuppa di Lenticchie Rosse e Zenzero",
        category = "Primi",
        source = "Da Claude",
        timeMin = 25,
        baseServings = 4,
        favorite = true,
        photo = "drawable:zuppa_lenticchie",
        tags = listOf("vegetariano", "comfort"),
        createdAt = 2L,
        ingredients = listOf(
            Ingredient(280.0, "g", "Lenticchie rosse decorticate"),
            Ingredient(1.0, "", "Cipolla dorata tritata fine"),
            Ingredient(20.0, "g", "Zenzero fresco grattugiato"),
            Ingredient(1.0, "cucchiaino", "Cumino in polvere"),
            Ingredient(800.0, "ml", "Brodo vegetale caldo"),
            Ingredient(200.0, "ml", "Latte di cocco"),
            Ingredient(2.0, "cucchiai", "Olio extravergine d’oliva")
        ),
        steps = listOf(
            RecipeStep(
                text = "Scalda l’olio in casseruola e fai appassire cipolla, zenzero grattugiato e cumino a fuoco medio per 4 minuti.",
                durationSec = 240,
                ingIndices = listOf(1, 2, 3, 6)
            ),
            RecipeStep(
                text = "Aggiungi le lenticchie rosse sciacquate e tosta brevemente mescolando per insaporire.",
                ingIndices = listOf(0)
            ),
            RecipeStep(
                text = "Versa il brodo caldo, copri e lascia sobbollire a fuoco dolce per 16 minuti mescolando ogni tanto.",
                durationSec = 960,
                ingIndices = listOf(4)
            ),
            RecipeStep(
                text = "Incorpora il latte di cocco, regola di sale e lascia addensare altri 3 minuti prima di servire.",
                durationSec = 180,
                ingIndices = listOf(5)
            )
        )
    ),
    Recipe(
        id = "tiramisu-rapido",
        title = "Tiramisù Rapido in Bicchiere",
        category = "Dolci",
        source = "Personale",
        timeMin = 15,
        baseServings = 4,
        favorite = false,
        photo = null,
        tags = listOf("veloce", "ospiti"),
        createdAt = 1L,
        ingredients = listOf(
            Ingredient(250.0, "g", "Mascarpone freddo"),
            Ingredient(2.0, "", "Tuorli freschissimi"),
            Ingredient(60.0, "g", "Zucchero semolato fine"),
            Ingredient(12.0, "", "Savoiardi"),
            Ingredient(150.0, "ml", "Caffè espresso freddo"),
            Ingredient(2.0, "cucchiai", "Cacao amaro in polvere")
        ),
        steps = listOf(
            RecipeStep(
                text = "Monta i tuorli con lo zucchero per 3 minuti finché il composto diventa chiaro e spumoso.",
                durationSec = 180,
                ingIndices = listOf(1, 2)
            ),
            RecipeStep(
                text = "Aggiungi il mascarpone un cucchiaio alla volta mescolando dal basso verso l’alto per mantenere la crema ariosa.",
                ingIndices = listOf(0)
            ),
            RecipeStep(
                text = "Spezza i savoiardi, bagnali rapidamente nel caffè freddo e alterna strati di biscotti e crema nei bicchieri.",
                ingIndices = listOf(3, 4)
            ),
            RecipeStep(
                text = "Spolvera con cacao amaro appena prima di portare in tavola.",
                ingIndices = listOf(5)
            )
        )
    )
)
