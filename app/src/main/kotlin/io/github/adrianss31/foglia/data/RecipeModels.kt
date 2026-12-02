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
    val name: String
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
    val steps: List<RecipeStep> = emptyList()
)

@Serializable
data class FogliaBackup(
    val app: String = "Foglia",
    val version: Int = 1,
    val recipes: List<Recipe>
)

@Immutable
data class ActiveTimer(
    val id: String,
    val label: String,
    val totalSec: Int,
    val remainingSec: Int,
    val running: Boolean = true,
    val finished: Boolean = false
)

fun formatScaledAmount(amount: Double?, factor: Double): String {
    if (amount == null || amount.isNaN()) return ""
    val value = amount * factor
    return when {
        abs(value - 0.5) < 0.05 -> "½"
        abs(value - 0.25) < 0.05 -> "¼"
        abs(value - 0.75) < 0.05 -> "¾"
        abs(value - 1.5) < 0.05 -> "1½"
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

fun formatClock(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val m = s / 60
    val r = s % 60
    return "%02d:%02d".format(m, r)
}

private val ING_REGEX = Regex(
    """^(\d+(?:[.,]\d+)?|½|¼)\s*(g|kg|ml|l|cl|cucchiai|cucchiaio|cucchiaini|cucchiaino|rametti|rametto|spicchi|spicchio|foglie|filetti|presa|pizzico)?\s+(.*)$""",
    RegexOption.IGNORE_CASE
)

private val BRACKET_TIMER_REGEX = Regex(
    """\[timer:\s*(\d+)\s*(minuti|minuto|min|secondi|sec)\]""",
    RegexOption.IGNORE_CASE
)

private val NATURAL_TIMER_REGEX = Regex(
    """(\d+)\s*(minuti|minuto|min\b)""",
    RegexOption.IGNORE_CASE
)

fun parseIngredientLine(rawLine: String): Ingredient {
    val clean = rawLine.replace(Regex("""^[-*•]\s*"""), "").replace("**", "").trim()
    val match = ING_REGEX.find(clean)
    return if (match != null) {
        val rawNum = match.groupValues[1]
        val amount = when (rawNum) {
            "½" -> 0.5
            "¼" -> 0.25
            else -> rawNum.replace(',', '.').toDoubleOrNull()
        }
        val unit = match.groupValues[2]
        val name = match.groupValues[3].replace(Regex("""^di\s+""", RegexOption.IGNORE_CASE), "").trim()
        Ingredient(amount = amount, unit = unit, name = name)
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

fun parseLLMRecipe(raw: String): Recipe? {
    val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size < 3) return null

    var title = lines[0].replace(Regex("""^#+\s*"""), "").replace("**", "").trim()
    if (title.length > 56) title = title.take(53) + "…"

    val lowerAll = raw.lowercase()
    val servings = Regex("""(?:porzioni|persone|per)\s*:?\s*(\d+)""")
        .find(lowerAll)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 16) ?: 2
    val timeMin = Regex("""(\d+)\s*(?:minuti|min\b)""")
        .find(lowerAll)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(5, 240) ?: 20
    val explicitCategory = Regex("""categoria\s*:\s*(primi|secondi|dolci)""", RegexOption.IGNORE_CASE)
        .find(raw)?.groupValues?.get(1)?.lowercase()?.replaceFirstChar { it.uppercase() }

    var mode = "none"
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
        if (low.startsWith("porzioni:") || low.startsWith("per ") && low.contains("min")) {
            continue
        }

        if (mode == "ing" || (Regex("""^[-*•]""").containsMatchIn(line) && mode != "step")) {
            rawIngredients += line
        } else if (mode == "step" || Regex("""^\d+[.)]\s+""").containsMatchIn(line)) {
            rawSteps += line
        }
    }

    if (rawIngredients.isEmpty() || rawSteps.isEmpty()) return null

    val ingredients = rawIngredients.map { parseIngredientLine(it) }
    val steps = rawSteps.map { parseStepLine(it, ingredients) }
    val inferredCat = explicitCategory ?: when {
        Regex("""torta|dolce|biscott|crema|cioccolat|tiramis""").containsMatchIn(lowerAll) -> "Dolci"
        Regex("""pollo|salmone|carne|pesce|bistecca""").containsMatchIn(lowerAll) -> "Secondi"
        else -> "Primi"
    }

    return Recipe(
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
        steps = steps
    )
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
