package io.github.adrianss31.foglia.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeModelsTest {

    @Test
    fun parseIngredientLine_handlesQbFractionsRangesAndUnits() {
        val qb1 = parseIngredientLine("- q.b. sale")
        assertNull(qb1.amount)
        assertEquals("q.b.", qb1.unit)
        assertEquals("sale", qb1.name)

        val qb2 = parseIngredientLine("pepe nero q.b.")
        assertNull(qb2.amount)
        assertEquals("q.b.", qb2.unit)
        assertEquals("pepe nero", qb2.name)

        val third = parseIngredientLine("- ⅓ di tazza latte")
        assertEquals(1.0 / 3.0, third.amount!!, 0.01)
        assertEquals("tazza", third.unit)
        assertEquals("latte", third.name)

        val threeQuarters = parseIngredientLine("- ¾ cucchiaino paprika")
        assertEquals(0.75, threeQuarters.amount!!, 0.001)
        assertEquals("cucchiaino", threeQuarters.unit)
        assertEquals("paprika", threeQuarters.name)

        val range = parseIngredientLine("- 2-3 cucchiai di olio extravergine")
        assertEquals(2.0, range.amount!!, 0.001)
        assertEquals(3.0, range.maxAmount!!, 0.001)
        assertEquals("cucchiai", range.unit)
        assertEquals("olio extravergine", range.name)
        assertEquals("4–6 cucchiai", formatIngredientQuantity(range, 2.0))

        val pz = parseIngredientLine("1 pz cipolla rossa")
        assertEquals(1.0, pz.amount!!, 0.001)
        assertEquals("pz", pz.unit)
        assertEquals("cipolla rossa", pz.name)

        val comma = parseIngredientLine("1,5 l brodo vegetale")
        assertEquals(1.5, comma.amount!!, 0.001)
        assertEquals("l", comma.unit)
        assertEquals("brodo vegetale", comma.name)

        val asciiFrac = parseIngredientLine("1 1/2 cucchiai zucchero")
        assertEquals(1.5, asciiFrac.amount!!, 0.001)
        assertEquals("cucchiai", asciiFrac.unit)
        assertEquals("zucchero", asciiFrac.name)

        val wordQty = parseIngredientLine("un mazzetto di basilico fresco")
        assertEquals(1.0, wordQty.amount!!, 0.001)
        assertEquals("mazzetto", wordQty.unit)
        assertEquals("basilico fresco", wordQty.name)

        val bare = parseIngredientLine("basilico fresco")
        assertNull(bare.amount)
        assertEquals("basilico fresco", bare.name)
    }

    @Test
    fun parseLLMRecipe_readsHeaderTimeAndIgnoresStepMarinadeTime() {
        val raw = """
            # Pollo al Limone
            Porzioni: 4 | Tempo: 20 min | Categoria: Secondi
            Tag: veloce, proteico

            ## Ingredienti
            - 500 g petto di pollo
            - q.b. sale
            - 2-3 cucchiai di olio

            ## Preparazione
            1. Fai marinare il pollo con succo di limone per 30 min in frigo.
            2. Cuoci in padella ben calda. [timer: 12 min]
        """.trimIndent()

        val result = parseLLMRecipeDetailed(raw)
        assertNotNull(result)
        val recipe = result!!.recipe
        assertEquals("Pollo al Limone", recipe.title)
        assertEquals(4, recipe.baseServings)
        assertEquals(20, recipe.timeMin)
        assertEquals("Secondi", recipe.category)
        assertEquals(listOf("veloce", "proteico"), recipe.tags)
        assertEquals(3, recipe.ingredients.size)
        assertEquals(2, recipe.steps.size)
        assertEquals(720, recipe.steps[1].durationSec)
    }

    @Test
    fun parseLLMRecipe_handlesHoursInHeaderTimeAndPresetRisotto() {
        val rawHours = """
            # Ragù della Domenica
            Tempo: 1 ora e 30 min | Porzioni: 6

            ## Ingredienti
            - 500 g carne macinata

            ## Preparazione
            1. Cuoci dolcemente. [timer: 90 min]
        """.trimIndent()

        val ragu = parseLLMRecipe(rawHours)
        assertNotNull(ragu)
        assertEquals(90, ragu!!.timeMin)

        val risotto = parseLLMRecipe(LLM_PRESET_RISOTTO)
        assertNotNull(risotto)
        assertEquals("Risotto al Limone e Timo Fresco", risotto!!.title)
        assertEquals(22, risotto.timeMin)
        assertEquals(7, risotto.ingredients.size)
        assertEquals(5, risotto.steps.size)
    }

    @Test
    fun toFogliaMarkdown_excludesNotesByDefaultAndRoundTrips() {
        val original = INITIAL_RECIPES.first() // Cacio e Pepe with notes
        val mdNoNotes = toFogliaMarkdown(original, includeNotes = false)
        assertFalse(mdNoNotes.contains("padella di acciaio"))
        assertFalse(mdNoNotes.contains("Fiamma bassissima"))

        val mdWithNotes = toFogliaMarkdown(original, includeNotes = true)
        assertTrue(mdWithNotes.contains("padella di acciaio"))

        val reimported = parseLLMRecipe(mdNoNotes)
        assertNotNull(reimported)
        assertEquals(original.title, reimported!!.title)
        assertEquals(original.baseServings, reimported.baseServings)
        assertEquals(original.timeMin, reimported.timeMin)
        assertEquals(original.category, reimported.category)
        assertEquals(original.ingredients.size, reimported.ingredients.size)
        assertEquals(original.steps.size, reimported.steps.size)
        assertEquals(original.steps[1].durationSec, reimported.steps[1].durationSec)
    }

    @Test
    fun mergeShoppingItems_sumsMatchingNameAndUnit() {
        val first = listOf(
            ShoppingItem(id = "1", name = "Riso Carnaroli", amount = 200.0, unit = "g", checked = true)
        )
        val second = listOf(
            ShoppingItem(id = "2", name = "riso carnaroli", amount = 100.0, unit = "g"),
            ShoppingItem(id = "3", name = "Limone", amount = 1.0, unit = "")
        )
        val merged = mergeShoppingItems(first, second)
        assertEquals(2, merged.size)
        assertEquals(300.0, merged[0].amount!!, 0.001)
        assertFalse(merged[0].checked)
        assertEquals("Limone", merged[1].name)

        val sharedText = formatShoppingListText(merged)
        assertTrue(sharedText.contains("300 g Riso Carnaroli"))
        assertTrue(sharedText.contains("1 Limone"))
    }

    @Test
    fun createRecipeCopy_createsIndependentNonFavoriteCopy() {
        val orig = INITIAL_RECIPES.first().copy(cookedCount = 5, lastCookedAt = 123456L)
        val copy = createRecipeCopy(orig, nowMs = 999999L)
        assertNotEquals(orig.id, copy.id)
        assertEquals("Cacio e Pepe Cremosa (copia)", copy.title)
        assertFalse(copy.favorite)
        assertEquals(0, copy.cookedCount)
        assertNull(copy.lastCookedAt)
        assertEquals(orig.ingredients, copy.ingredients)
        assertEquals(orig.steps, copy.steps)
    }

    @Test
    fun legacyBackupJsonWithoutNewFields_deserializesCleanly() {
        val legacyJson = """
            {
              "app": "Foglia",
              "version": 1,
              "recipes": [
                {
                  "id": "old-1",
                  "title": "Pasta al Pomodoro",
                  "category": "Primi",
                  "source": "Da AI",
                  "timeMin": 15,
                  "baseServings": 2,
                  "favorite": true,
                  "ingredients": [{"amount": 200.0, "unit": "g", "name": "Pasta"}],
                  "steps": [{"text": "Cuoci la pasta", "durationSec": 480}]
                }
              ]
            }
        """.trimIndent()
        val json = Json { ignoreUnknownKeys = true }
        val backup = json.decodeFromString<FogliaBackup>(legacyJson)
        assertEquals(1, backup.recipes.size)
        val r = backup.recipes.first()
        assertEquals("Pasta al Pomodoro", r.title)
        assertTrue(r.tags.isEmpty())
        assertNull(r.lastCookedAt)
        assertEquals(0, r.cookedCount)
        assertNull(r.ingredients.first().maxAmount)
        assertTrue(r.steps.first().extraDurationsSec.isEmpty())
    }

    @Test
    fun parseStepLine_supportsMultipleTimersAndRoundTrips() {
        val step = parseStepLine(
            "1. Cuoci coperto e poi fai riposare. [timer: 10 min] [timer: 5 min]",
            emptyList()
        )
        assertEquals(600, step.durationSec)
        assertEquals(listOf(300), step.extraDurationsSec)
        assertEquals(listOf(600, 300), step.allDurationsSec)
        assertFalse(step.text.contains("[timer:"))

        val recipe = Recipe(
            id = "multi",
            title = "Test Multi Timer",
            category = "Piatti unici",
            ingredients = listOf(Ingredient(200.0, "g", "Riso")),
            steps = listOf(step)
        )
        val md = toFogliaMarkdown(recipe)
        assertTrue(md.contains("[timer: 10 min] [timer: 5 min]"))
        val reparsed = parseLLMRecipe(md)
        assertNotNull(reparsed)
        assertEquals("Piatti unici", reparsed!!.category)
        assertEquals(listOf(600, 300), reparsed.steps.first().allDurationsSec)
    }

    @Test
    fun mergeShoppingItems_normalizesSingularPluralAndPromotesMassAndVolume() {
        val existing = listOf(
            ShoppingItem(id = "1", name = "Olio", amount = 1.0, unit = "cucchiaio"),
            ShoppingItem(id = "2", name = "Farina", amount = 600.0, unit = "g"),
            ShoppingItem(id = "3", name = "Brodo", amount = 700.0, unit = "ml")
        )
        val incoming = listOf(
            ShoppingItem(id = "4", name = "olio", amount = 2.0, unit = "cucchiai"),
            ShoppingItem(id = "5", name = "farina", amount = 500.0, unit = "gr"),
            ShoppingItem(id = "6", name = "brodo", amount = 500.0, unit = "ml")
        )
        val merged = mergeShoppingItems(existing, incoming)
        assertEquals(3, merged.size)
        assertEquals(3.0, merged[0].amount!!, 0.001)
        assertEquals("cucchiai", merged[0].unit)
        assertEquals(1.1, merged[1].amount!!, 0.001)
        assertEquals("kg", merged[1].unit)
        assertEquals(1.2, merged[2].amount!!, 0.001)
        assertEquals("l", merged[2].unit)
    }

    @Test
    fun parseManualShoppingItem_andAisleInference() {
        val item = parseManualShoppingItem("200 g pomodori datterini")
        assertNotNull(item)
        assertEquals(200.0, item!!.amount!!, 0.001)
        assertEquals("g", item.unit)
        assertEquals(ShoppingAisle.ORTOFRUTTA, inferShoppingAisle(item.name))
        assertEquals(ShoppingAisle.LATTICINI, inferShoppingAisle("Parmigiano Reggiano"))
        assertEquals(ShoppingAisle.CARNE_PESCE, inferShoppingAisle("Salmone fresco"))
        assertEquals(ShoppingAisle.DISPENSA, inferShoppingAisle("Riso Carnaroli"))
    }

    @Test
    fun buildAiRefinePrompt_includesNotesAndPresetInstruction() {
        val recipe = INITIAL_RECIPES.first()
        val prompt = buildAiRefinePrompt(recipe, AiRefinePreset.VEGETARIAN, "aggiungi limone")
        assertTrue(prompt.contains(AiRefinePreset.VEGETARIAN.instruction))
        assertTrue(prompt.contains("aggiungi limone"))
        assertTrue(prompt.contains("padella di acciaio"))
        assertTrue(prompt.contains("# Cacio e Pepe Cremosa"))
    }

    @Test
    fun suggestRecipesForTonight_prioritizesPantryMatchesAndTimeLimit() {
        val suggestions = suggestRecipesForTonight(
            recipes = INITIAL_RECIPES,
            maxTimeMin = 20,
            pantryQuery = "salmone, limone"
        )
        assertTrue(suggestions.isNotEmpty())
        assertEquals("salmone-miso", suggestions.first().recipe.id)
        assertEquals(2, suggestions.first().matchedIngredients.size)
    }
}
