package io.github.adrianss31.foglia.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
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

@Immutable
@Serializable
data class RecipeStep(
    val text: String,
    val durationSec: Int? = null,
    val ingIndices: List<Int> = emptyList(),
    val note: String = ""
)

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
    val cookedCount: Int = 0
)

@Serializable
data class FogliaBackup(
    val app: String = "Foglia",
    val version: Int = 2,
    val recipes: List<Recipe>
)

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
    val promptDismissed: Boolean = false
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
    val recipeTitle: String? = null
)

@Serializable
enum class LibrarySortOrder(val label: String) {
    RECENT("Più recenti"),
    NAME("Nome A–Z"),
    TIME("Tempo"),
    LAST_COOKED("Ultime cucinate")
}

@Serializable
data class FogliaUserPrefs(
    val darkThemeOverride: Boolean? = null,
    val servingsMap: Map<String, Int> = emptyMap(),
    val checkedIngs: Map<String, Set<Int>> = emptyMap(),
    val libraryGridMode: Boolean = false,
    val librarySortOrder: LibrarySortOrder = LibrarySortOrder.RECENT
)

data class ParsedRecipeResult(
    val recipe: Recipe,
    val unrecognizedIngredients: List<String> = emptyList()
)

fun formatScaledAmount(amount: Double?, factor: Double): String {
    if (amount == null || amount.isNaN()) return ""
    val value = amount * factor
    return when {
        abs(value - 0.25) < 0.04 -> "¼"
        abs(value - (1.0 / 3.0)) < 0.04 -> "⅓"
        abs(value - 0.5) < 0.04 -> "½"
        abs(value - (2.0 / 3.0)) < 0.04 -> "⅔"
        abs(value - 0.75) < 0.04 -> "¾"
        abs(value - 1.5) < 0.04 -> "1½"
        value >= 10.0 -> value.roundToInt().toString()
        else -> {
            val rounded = (value * 10.0).roundToInt() / 10.0
            if (rounded == rounded.roundToInt().toDouble()) {
                rounded.roundToInt().toString()
            } else {
                rounded.toString().replace('.', ',')
            }
        }
    }
}

fun formatIngredientQuantity(ing: Ingredient, factor: Double = 1.0): String {
    val minStr = formatScaledAmount(ing.amount, factor)
    val maxStr = formatScaledAmount(ing.maxAmount, factor)
    val amountPart = when {
        minStr.isNotEmpty() && maxStr.isNotEmpty() -> "$minStr–$maxStr"
        minStr.isNotEmpty() -> minStr
        else -> ""
    }
    return listOf(amountPart, ing.unit).filter { it.isNotBlank() }.joinToString(" ")
}

fun formatClock(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val m = s / 60
    val r = s % 60
    return "%02d:%02d".format(m, r)
}

fun formatDurationShort(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return if (s < 60) "$s sec" else if (s % 60 == 0) "${s / 60} min" else "${s / 60}m ${s % 60}s"
}

private const val NUM_TOKEN = """(?:\d+\s+[½¼¾⅓⅔⅛]|\d+[½¼¾⅓⅔⅛]|\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?|[½¼¾⅓⅔⅛])"""

private val UNIT_LIST = listOf(
    "cucchiaini", "cucchiaino", "cucchiai", "cucchiaio",
    "bicchieri", "bicchiere", "mazzetti", "mazzetto",
    "spicchi", "spicchio", "rametti", "rametto",
    "filetti", "filetto", "vasetti", "vasetto",
    "bustine", "bustina", "scatole", "scatola",
    "lattine", "lattina", "pizzichi", "pizzico",
    "ciuffi", "ciuffo", "foglie", "foglia",
    "tazze", "tazza", "fette", "fetta",
    "pezzi", "pezzo", "prese", "presa",
    "latta", "pz", "kg", "mg", "gr", "ml", "cl", "dl", "lt", "g", "l"
).joinToString("|")

private val ING_REGEX = Regex(
    """^($NUM_TOKEN)(?:\s*[-–—]\s*($NUM_TOKEN))?\s*(?:(?:di\s+)?($UNIT_LIST)(?=\s|$|\.))?\.?\s+(.*)$""",
    RegexOption.IGNORE_CASE
)

private val QB_PREFIX_REGEX = Regex("""^(?:q\.?\s*b\.?|quanto\s+basta)\s+(?:di\s+)?(.+)$""", RegexOption.IGNORE_CASE)
private val QB_SUFFIX_REGEX = Regex("""^(.+?)\s*(?:,\s*|\s+)(?:q\.?\s*b\.?|quanto\s+basta)\.?$""", RegexOption.IGNORE_CASE)

private val BRACKET_TIMER_REGEX = Regex(
    """\[timer:\s*(\d+)\s*(minuti|minuto|min|secondi|sec)\]""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_TIMER_REGEX = Regex(
    """(\d+)\s*(minuti|minuto|min\b)""",
    RegexOption.IGNORE_CASE
)

private fun parseFractionToken(raw: String): Double? {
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

    return s.replace(',', '.').toDoubleOrNull()
}

fun parseIngredientLine(rawLine: String): Ingredient {
    val clean = rawLine.replace(Regex("""^[-*•]\s*"""), "").replace("**", "").trim()
    if (clean.isEmpty()) return Ingredient(name = "")

    // Handle "q.b. sale" or "sale q.b."
    QB_PREFIX_REGEX.matchEntire(clean)?.let { m ->
        return Ingredient(amount = null, unit = "q.b.", name = m.groupValues[1].trim())
    }
    QB_SUFFIX_REGEX.matchEntire(clean)?.let { m ->
        return Ingredient(amount = null, unit = "q.b.", name = m.groupValues[1].trim().trimEnd(','))
    }

    val match = ING_REGEX.find(clean)
    return if (match != null) {
        val amount = parseFractionToken(match.groupValues[1])
        val maxAmount = match.groupValues[2].takeIf { it.isNotBlank() }?.let { parseFractionToken(it) }
        val unit = match.groupValues[3].trim()
        val rawName = match.groupValues[4].trim()
        val name = rawName.replace(Regex("""^(?:di|d['’])\s*""", RegexOption.IGNORE_CASE), "").trim()
        if (name.isEmpty()) {
            Ingredient(amount = null, unit = "", name = clean)
        } else {
            Ingredient(amount = amount, unit = unit, name = name, maxAmount = maxAmount)
        }
    } else {
        Ingredient(amount = null, unit = "", name = clean)
    }
}

fun parseStepLine(rawLine: String, ingredients: List<Ingredient>, existingNote: String = ""): RecipeStep {
    var cleanStep = rawLine.replace(Regex("""^\d+[.)]\s*"""), "").replace("**", "").trim()
    var durationSec: Int? = null
    val bracketMatch = BRACKET_TIMER_REGEX.find(cleanStep)
    if (bracketMatch != null) {
        val value = bracketMatch.groupValues[1].toIntOrNull()
        val unit = bracketMatch.groupValues[2]
        if (value != null) {
            durationSec = if (unit.contains("sec", ignoreCase = true)) value else value * 60
        }
        cleanStep = cleanStep.replace(bracketMatch.value, "").trim()
    } else {
        val natMatch = NATURAL_TIMER_REGEX.find(cleanStep)
        if (natMatch != null) {
            val mins = natMatch.groupValues[1].toIntOrNull()
            if (mins != null) durationSec = mins * 60
        }
    }

    val lowerStep = cleanStep.lowercase()
    val linked = ingredients.mapIndexedNotNull { idx, ing ->
        val kw = ing.name.lowercase().split(Regex("""\s+""")).firstOrNull { it.length > 3 }
        if (kw != null && lowerStep.contains(kw)) idx else null
    }
    return RecipeStep(text = cleanStep, durationSec = durationSec, ingIndices = linked, note = existingNote)
}

private fun parseTimeFromText(text: String): Int? {
    val low = text.lowercase()
    // Match "1 ora e 20 min" or "1h 30m" or "1 ora"
    val hoursAndMin = Regex("""(\d+)\s*(?:ore|ora|h\b)(?:\s*(?:e\s*)?(\d+)\s*(?:minuti|minuto|min|m\b))?""")
        .find(low)
    if (hoursAndMin != null) {
        val h = hoursAndMin.groupValues[1].toIntOrNull() ?: 0
        val m = hoursAndMin.groupValues[2].toIntOrNull() ?: 0
        val total = h * 60 + m
        if (total > 0) return total.coerceIn(5, 480)
    }
    val minsOnly = Regex("""(\d+)\s*(?:minuti|minuto|min\b)""").find(low)
    if (minsOnly != null) {
        val m = minsOnly.groupValues[1].toIntOrNull()
        if (m != null) return m.coerceIn(5, 480)
    }
    return null
}

fun parseLLMRecipeDetailed(raw: String): ParsedRecipeResult? {
    val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size < 3) return null

    var title = lines[0].replace(Regex("""^#+\s*"""), "").replace("**", "").trim()
    if (title.length > 56) title = title.take(53) + "…"

    var mode = "header"
    val headerLines = mutableListOf<String>()
    val rawIngredients = mutableListOf<String>()
    val rawSteps = mutableListOf<String>()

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
            headerLines += line
            continue
        }

        if (mode == "ing" || (Regex("""^[-*•]""").containsMatchIn(line) && mode != "step")) {
            rawIngredients += line
        } else if (mode == "step" || Regex("""^\d+[.)]\s+""").containsMatchIn(line)) {
            rawSteps += line
        } else if (mode == "header") {
            headerLines += line
        }
    }

    if (rawIngredients.isEmpty() || rawSteps.isEmpty()) return null

    val headerBlock = (listOf(lines[0]) + headerLines).joinToString("\n")
    val headerLower = headerBlock.lowercase()

    val servings = Regex("""(?:porzioni|persone|per)\s*:?\s*(\d+)""")
        .find(headerLower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 16)
        ?: Regex("""(?:porzioni|persone)\s*:?\s*(\d+)""")
            .find(raw.lowercase())?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 16)
        ?: 2

    // Priority 1: explicit "Tempo: ..." label in header
    val explicitTempoSegment = Regex("""tempo(?:\s+totale)?\s*:\s*([^|\n]+)""", RegexOption.IGNORE_CASE)
        .find(headerBlock)?.groupValues?.get(1)
    // Priority 2: any time expression in header lines (never in step text like "marina 30 min")
    val timeMin = explicitTempoSegment?.let { parseTimeFromText(it) }
        ?: headerLines.firstNotNullOfOrNull { parseTimeFromText(it) }
        ?: 20

    val explicitCategory = Regex("""categoria\s*:\s*(primi|secondi|dolci)""", RegexOption.IGNORE_CASE)
        .find(headerBlock)?.groupValues?.get(1)?.lowercase()?.replaceFirstChar { it.uppercase() }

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
    val steps = rawSteps.map { parseStepLine(it, ingredients) }

    val titleAndIngLower = (title + " " + ingredients.joinToString(" ") { it.name }).lowercase()
    val inferredCat = explicitCategory ?: when {
        Regex("""torta|dolce|biscott|cioccolat|tiramis|mousse|crostata|budino|cheesecake""").containsMatchIn(titleAndIngLower) -> "Dolci"
        Regex("""pollo|salmone|carne|pesce|bistecca|tacchino|manzo|maiale|orata|branzino|polpette""").containsMatchIn(titleAndIngLower) -> "Secondi"
        else -> "Primi"
    }

    val recipe = Recipe(
        id = "llm_${System.currentTimeMillis()}",
        title = title,
        category = inferredCat,
        source = "Da AI",
        timeMin = timeMin,
        baseServings = servings,
        favorite = false,
        photo = null,
        note = "",
        ingredients = ingredients,
        steps = steps,
        tags = parsedTags,
        createdAt = System.currentTimeMillis()
    )
    return ParsedRecipeResult(recipe = recipe, unrecognizedIngredients = unrecognized)
}

fun parseLLMRecipe(raw: String): Recipe? = parseLLMRecipeDetailed(raw)?.recipe

fun toFogliaMarkdown(recipe: Recipe, includeNotes: Boolean = false): String {
    val sb = StringBuilder()
    sb.appendLine("# ${recipe.title}")
    val metaParts = mutableListOf(
        "Porzioni: ${recipe.baseServings}",
        "Tempo: ${recipe.timeMin} min",
        "Categoria: ${recipe.category}"
    )
    if (recipe.tags.isNotEmpty()) {
        metaParts += "Tag: ${recipe.tags.joinToString(", ")}"
    }
    sb.appendLine(metaParts.joinToString(" | "))
    sb.appendLine()

    if (includeNotes && recipe.note.isNotBlank()) {
        sb.appendLine("> Nota: ${recipe.note}")
        sb.appendLine()
    }

    sb.appendLine("## Ingredienti")
    recipe.ingredients.forEach { ing ->
        val qty = formatIngredientQuantity(ing, 1.0)
        if (qty.isNotBlank()) {
            sb.appendLine("- $qty ${ing.name}")
        } else {
            sb.appendLine("- ${ing.name}")
        }
    }
    sb.appendLine()

    sb.appendLine("## Preparazione")
    recipe.steps.forEachIndexed { idx, step ->
        val timerSuffix = step.durationSec?.let { sec ->
            if (sec >= 60 && sec % 60 == 0) " [timer: ${sec / 60} min]" else " [timer: $sec sec]"
        }.orEmpty()
        sb.appendLine("${idx + 1}. ${step.text}$timerSuffix")
        if (includeNotes && step.note.isNotBlank()) {
            sb.appendLine("   _Nota: ${step.note}_")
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

fun normalizeShoppingKey(name: String, unit: String): Pair<String, String> {
    return name.trim().lowercase() to unit.trim().lowercase()
}

fun mergeShoppingItems(existing: List<ShoppingItem>, incoming: List<ShoppingItem>): List<ShoppingItem> {
    val result = existing.toMutableList()
    for (item in incoming) {
        val key = normalizeShoppingKey(item.name, item.unit)
        val idx = result.indexOfFirst { normalizeShoppingKey(it.name, it.unit) == key }
        if (idx >= 0) {
            val prev = result[idx]
            val mergedAmount = when {
                prev.amount != null && item.amount != null -> prev.amount + item.amount
                else -> prev.amount ?: item.amount
            }
            val mergedMax = when {
                prev.maxAmount != null && item.maxAmount != null -> prev.maxAmount + item.maxAmount
                prev.maxAmount != null && item.amount != null -> prev.maxAmount + item.amount
                prev.amount != null && item.maxAmount != null -> prev.amount + item.maxAmount
                else -> prev.maxAmount ?: item.maxAmount
            }
            result[idx] = prev.copy(
                amount = mergedAmount,
                maxAmount = mergedMax,
                checked = false
            )
        } else {
            result.add(item)
        }
    }
    return result
}

fun formatShoppingListText(items: List<ShoppingItem>): String {
    if (items.isEmpty()) return ""
    return buildString {
        appendLine("Lista della spesa — Foglia")
        appendLine()
        items.forEach { item ->
            val mark = if (item.checked) "[x]" else "[ ]"
            val qty = formatIngredientQuantity(
                Ingredient(amount = item.amount, unit = item.unit, name = item.name, maxAmount = item.maxAmount),
                1.0
            )
            if (qty.isNotBlank()) {
                appendLine("$mark $qty ${item.name}")
            } else {
                appendLine("$mark ${item.name}")
            }
        }
    }.trimEnd()
}

fun buildPromptTemplate(isSystemMode: Boolean): String {
    val schema = """
# Titolo della ricetta
Porzioni: 2 | Tempo: 20 min | Categoria: Primi

## Ingredienti
- 200 g ingrediente principale
- 1 cucchiaio altro ingrediente

## Preparazione
1. Passaggio chiaro e diretto. [timer: 5 min]
2. Passaggio successivo senza timer.
    """.trimIndent()

    return if (isSystemMode) {
        "Quando ti chiedo di formattare o esportare una ricetta per Foglia, rispondi SEMPRE e SOLO con questo formato markdown (Categoria: Primi, Secondi o Dolci; inserisci [timer: X min] alla fine di ogni passaggio con cottura o riposo; niente introduzioni né commenti finali):\n\n$schema"
    } else {
        "Perfetto! Ora riscrivi la versione finale di questa ricetta usando ESATTAMENTE e SOLO questo formato compatibile con l'app Foglia (niente testo prima o dopo; Categoria: Primi, Secondi o Dolci; aggiungi [timer: X min] alla fine di ogni passaggio che richiede un timer):\n\n$schema"
    }
}

val LLM_PRESET_RISOTTO = """
# Risotto al Limone e Timo Fresco
Porzioni: 2 | Tempo: 22 min | Categoria: Primi

## Ingredienti
- 180 g riso Carnaroli
- 700 ml brodo vegetale bollente
- 1 scalogno tritato fine
- 1 limone non trattato (succo e scorza)
- 40 g Parmigiano Reggiano grattugiato
- 30 g burro freddo a cubetti
- 2 rametti timo fresco

## Preparazione
1. Fai appassire lo scalogno con metà del burro a fuoco dolce senza farlo colorire. [timer: 3 min]
2. Aggiungi il riso Carnaroli e tostalo mescolando finché i chicchi diventano traslucidi. [timer: 2 min]
3. Versa il brodo vegetale un mestolo alla volta mantenendo il risotto sempre morbido. [timer: 14 min]
4. A fuoco spento aggiungi succo di limone, scorza grattugiata, Parmigiano, il burro freddo rimasto e il timo fresco.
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
