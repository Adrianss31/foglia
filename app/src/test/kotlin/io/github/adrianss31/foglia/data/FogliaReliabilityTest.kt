package io.github.adrianss31.foglia.data

import io.github.adrianss31.foglia.backup.AppHubBackupProvider
import io.github.adrianss31.foglia.timer.TimerManager
import io.github.adrianss31.foglia.timer.TimerService
import io.github.adrianss31.foglia.ui.MeasuredPrintBlock
import io.github.adrianss31.foglia.ui.SnackbarEvent
import io.github.adrianss31.foglia.ui.enqueueSnackbarEvent
import io.github.adrianss31.foglia.ui.paginateMeasuredBlocks
import io.github.adrianss31.foglia.ui.theme.categoryColor
import java.io.ByteArrayInputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FogliaReliabilityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // --- Issue #15: Backup validation & merge ---

    @Test
    fun parseValidatedBackupJson_rejectsNonFogliaAndUnsupportedVersion() {
        val sample = listOf(Recipe(id = "r1", title = "Pasta"))
        val validJson = json.encodeToString(FogliaBackup(app = "Foglia", version = 3, recipes = sample))
        val parsed = AtomicJsonStorage.parseValidatedBackupJson(validJson, json)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.size)
        assertEquals("r1", parsed.first().id)

        val wrongApp = json.encodeToString(FogliaBackup(app = "OtherApp", version = 3, recipes = sample))
        assertNull(AtomicJsonStorage.parseValidatedBackupJson(wrongApp, json))

        val unsupportedVersion = json.encodeToString(FogliaBackup(app = "Foglia", version = 99, recipes = sample))
        assertNull(AtomicJsonStorage.parseValidatedBackupJson(unsupportedVersion, json))

        val bareList = json.encodeToString(sample)
        assertNull(AtomicJsonStorage.parseValidatedBackupJson(bareList, json))
    }

    @Test
    fun mergeBackupRecipes_skipsDuplicateIds() {
        val existing = listOf(
            Recipe(id = "a", title = "Originale A"),
            Recipe(id = "b", title = "Originale B")
        )
        val incoming = listOf(
            Recipe(id = "b", title = "Backup B"),
            Recipe(id = "c", title = "Nuova C")
        )
        val merged = mergeBackupRecipes(existing, incoming)
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
        assertEquals("Originale B", merged[1].title)
    }

    // --- Issue #16: Atomic writes & corruption recovery ---

    @Test
    fun atomicStorage_recoversFromBackupWhenPrimaryCorrupted() {
        val file = File(tempFolder.root, "foglia_recipes.json")
        val firstSave = listOf(Recipe(id = "u1", title = "Mia Ricetta 1"))
        val secondSave = listOf(
            Recipe(id = "u1", title = "Mia Ricetta 1"),
            Recipe(id = "u2", title = "Mia Ricetta 2")
        )

        AtomicJsonStorage.writeAtomically(file, json.encodeToString(firstSave), keepBackup = true)
        AtomicJsonStorage.writeAtomically(file, json.encodeToString(secondSave), keepBackup = true)

        // Simulate crash leaving corrupted primary and stray temp file
        file.writeText("{ truncated json")
        AtomicJsonStorage.tempFileFor(file).writeText("{ partial tmp")

        val result = AtomicJsonStorage.loadRecipesFromFile(file, json)
        assertNull(result.loadError)
        assertTrue(result.recoveredFromBackup)
        assertEquals(listOf("u1"), result.recipes.map { it.id })

        // Primary file should now be healed
        val healed = AtomicJsonStorage.loadRecipesFromFile(file, json)
        assertNull(healed.loadError)
        assertFalse(healed.recoveredFromBackup)
        assertEquals(listOf("u1"), healed.recipes.map { it.id })
    }

    @Test
    fun atomicStorage_corruptedPrimaryWithoutBackupReportsErrorInsteadOfSampleRecipes() {
        val file = File(tempFolder.root, "foglia_recipes.json")
        file.writeText("{ broken")

        val result = AtomicJsonStorage.loadRecipesFromFile(file, json)
        assertNotNull(result.loadError)
        assertTrue(result.recipes.isEmpty())
        assertFalse(result.recoveredFromBackup)
    }

    // --- Issue #19: Conservative step text scaling ---

    @Test
    fun scaleStepText_scalesUnitsAndKnownIngredientsWithoutCorruptingProse() {
        val ingredients = listOf(
            Ingredient(amount = 200.0, unit = "g", name = "pasta"),
            Ingredient(amount = 0.5, unit = "", name = "limone"),
            Ingredient(amount = 2.0, unit = "", name = "uova")
        )

        val step = "Aggiungi 200 g di pasta, 1 cucchiaio di olio e ½ limone; cuoci 10 minuti a 180°C in 2 padelle."
        val doubled = scaleStepText(step, factor = 2.0, ingredients = ingredients)

        assertTrue(doubled.contains("400 g di pasta"))
        assertTrue(doubled.contains("2 cucchiaio di olio"))
        assertTrue(doubled.contains("1 limone"))
        // Must NOT touch durations, temperatures, or unrelated bare numbers
        assertTrue(doubled.contains("10 minuti"))
        assertTrue(doubled.contains("180°C"))
        assertTrue(doubled.contains("2 padelle"))

        // Factor 1.0 returns exact original text
        assertEquals(step, scaleStepText(step, factor = 1.0, ingredients = ingredients))
    }

    // --- Issue #20: QuickEdit step note reassociation ---

    @Test
    fun rebuildStepsPreservingNotes_handlesDeleteReorderAndMinorEdit() {
        val ings = listOf(Ingredient(amount = 200.0, unit = "g", name = "pasta"))
        val oldSteps = listOf(
            RecipeStep(text = "Porta a bollore l'acqua salata.", note = "Nota passo 1"),
            RecipeStep(text = "Cuoci la pasta al dente.", note = "Nota passo 2"),
            RecipeStep(text = "Manteca fuori dal fuoco con pecorino.", note = "Nota passo 3")
        )

        // Delete step 1, reorder step 3 before step 2, and make a minor edit to step 3
        val editedLines = listOf(
            "Manteca fuori dal fuoco con pecorino romano.",
            "Cuoci la pasta al dente."
        )
        val rebuilt = rebuildStepsPreservingNotes(oldSteps, editedLines, ings)
        assertEquals(2, rebuilt.size)
        assertEquals("Nota passo 3", rebuilt[0].note)
        assertEquals("Nota passo 2", rebuilt[1].note)
    }

    // --- Issue #21: Search in notes/steps & accent-insensitive matching ---

    @Test
    fun matchesRecipeSearch_findsNotesStepsAndIgnoresAccents() {
        val recipe = Recipe(
            id = "r-ragu",
            title = "Ragù alla Bolognese",
            category = "Primi",
            note = "Da cuocere nella pentola di coccio con un goccio di caffè",
            ingredients = listOf(Ingredient(amount = 500.0, unit = "g", name = "Macinato")),
            steps = listOf(
                RecipeStep(text = "Sfumare con il vino rosso a fiamma vivace.", note = "Usa Barbera se c'è")
            )
        )

        assertTrue(matchesRecipeSearch(recipe, "ragu"))
        assertTrue(matchesRecipeSearch(recipe, "RAGÙ"))
        assertTrue(matchesRecipeSearch(recipe, "caffe"))
        assertTrue(matchesRecipeSearch(recipe, "coccio"))
        assertTrue(matchesRecipeSearch(recipe, "sfumare"))
        assertTrue(matchesRecipeSearch(recipe, "barbera"))
        assertFalse(matchesRecipeSearch(recipe, "cioccolato"))
    }

    // --- Issue #22: QuickEdit preserves custom servings unless baseServings changes ---

    @Test
    fun updatedServingsAfterRecipeEdit_preservesUnlessBaseServingsChanged() {
        val original = Recipe(id = "r1", title = "Carbonara", baseServings = 2)
        val servingsMap = mapOf("r1" to 6, "r2" to 4)

        val renamed = original.copy(title = "Carbonara Romana")
        assertEquals(servingsMap, updatedServingsAfterRecipeEdit(servingsMap, original, renamed))

        val rebased = original.copy(baseServings = 4)
        assertEquals(mapOf("r2" to 4), updatedServingsAfterRecipeEdit(servingsMap, original, rebased))
    }

    // --- Issue #25: Step timer parser supports hours, hours+minutes, and 'h' ---

    @Test
    fun parseStepLine_parsesHoursHoursAndMinutesAndShortH() {
        val rise = parseStepLine("1. Lascia lievitare 2 ore coperto.", emptyList())
        assertEquals(7200, rise.durationSec)

        val bracketMixed = parseStepLine("2. Cuoci in forno statico. [timer: 1 ora e 30 minuti]", emptyList())
        assertEquals(5400, bracketMixed.durationSec)
        assertFalse(bracketMixed.text.contains("[timer:"))

        val shortH = parseStepLine("3. Cuoci 2h a fuoco dolce.", emptyList())
        assertEquals(7200, shortH.durationSec)

        val bracketHours = parseStepLine("4. Riposa in frigo. [timer: 2 ore]", emptyList())
        assertEquals(7200, bracketHours.durationSec)

        val minsStillWork = parseStepLine("5. Cuoci la pasta per 10 minuti.", emptyList())
        assertEquals(600, minsStillWork.durationSec)

        assertEquals("2h", formatDurationShort(7200))
        assertEquals("1h 30m", formatDurationShort(5400))
        assertEquals("10 min", formatDurationShort(600))
    }

    // --- Issue #26: Boot timer reconciliation ---

    @Test
    fun reconcileTimersOnBoot_notifiesOfflineExpiredAndResumesStillRunningWithoutDuplicates() {
        val now = 1_000_000L
        val stillRunning = ActiveTimer(
            id = "t-run",
            label = "Lievitazione",
            totalSec = 3600,
            remainingSec = 1000,
            running = true,
            finished = false,
            endAtEpochMs = now + 120_000L
        )
        val expiredOffline = ActiveTimer(
            id = "t-exp",
            label = "Pasta",
            totalSec = 600,
            remainingSec = 100,
            running = true,
            finished = false,
            endAtEpochMs = now - 5_000L
        )
        val alreadyFinished = ActiveTimer(
            id = "t-done",
            label = "Sugo",
            totalSec = 300,
            remainingSec = 0,
            running = false,
            finished = true,
            endAtEpochMs = null
        )

        val (updated, newlyExpired) = TimerManager.reconcileTimersOnBoot(
            listOf(stillRunning, expiredOffline, alreadyFinished),
            now
        )

        assertEquals(3, updated.size)
        assertEquals(120, updated[0].remainingSec)
        assertTrue(updated[0].running)
        assertFalse(updated[0].finished)

        assertTrue(updated[1].finished)
        assertFalse(updated[1].running)
        assertEquals(0, updated[1].remainingSec)

        assertTrue(updated[2].finished)

        // Only the timer that expired while offline should trigger a notification
        assertEquals(listOf("t-exp"), newlyExpired.map { it.id })
    }

    // --- Issue #27: Save failure propagation ---

    @Test
    fun atomicWrite_failsCleanlyWhenTargetIsDirectory() {
        val dirAsTarget = tempFolder.newFolder("not_a_file")
        File(dirAsTarget, "blocker").writeText("x")
        val result = runCatching {
            AtomicJsonStorage.writeAtomically(dirAsTarget, "{}", keepBackup = true)
        }
        assertTrue(result.isFailure)
    }

    // --- Issue #28: Ingredient subheaders excluded from ingredients ---

    @Test
    fun parseLLMRecipeDetailed_excludesIngredientSubheadersAndReportsThem() {
        val raw = """
            # Crostata alla Crema
            Porzioni: 6 | Tempo: 50 min | Categoria: Dolci

            ## Ingredienti
            Per la frolla:
            - 250 g farina 00
            - 125 g burro
            **Per la crema:**
            - 500 ml latte
            - 100 g zucchero
            ### Per decorare
            - q.b. zucchero a velo

            ## Preparazione
            1. Prepara la frolla e lascia riposare 30 min.
            2. Cuoci la crema e farcisci.
        """.trimIndent()

        val result = parseLLMRecipeDetailed(raw)
        assertNotNull(result)
        val names = result!!.recipe.ingredients.map { it.name }
        assertEquals(5, names.size)
        assertFalse(names.any { it.contains("frolla", ignoreCase = true) || it.contains("crema", ignoreCase = true) || it.contains("decorare", ignoreCase = true) })
        assertEquals(listOf("Per la frolla", "Per la crema", "Per decorare"), result.ignoredSubheaders)
    }

    // --- Issue #29: Timer tick does not persist every second ---

    @Test
    fun computeTick_doesNotPersistOnCountdownTickButPersistsOnExpiration() {
        val now = 2_000_000L
        val runningTimer = ActiveTimer(
            id = "t1",
            label = "Passo 1 · Risotto",
            totalSec = 60,
            remainingSec = 60,
            running = true,
            finished = false,
            endAtEpochMs = now + 60_000L
        )

        val midTick = TimerManager.computeTick(listOf(runningTimer), now + 1_000L)
        assertEquals(59, midTick.updatedTimers.first().remainingSec)
        assertTrue(midTick.newlyFinished.isEmpty())
        assertFalse(midTick.shouldPersist)

        val endTick = TimerManager.computeTick(midTick.updatedTimers, now + 61_000L)
        assertTrue(endTick.updatedTimers.first().finished)
        assertEquals(1, endTick.newlyFinished.size)
        assertTrue(endTick.shouldPersist)
    }

    // --- Issue #31: Distinguishable full timer labels ---

    @Test
    fun formatStepTimerLabel_keepsFullTitleAndDistinguishesSimilarRecipes() {
        val labelA = formatStepTimerLabel("Pasta al pomodoro", stepIndex = 1)
        val labelB = formatStepTimerLabel("Pasta alla norma", stepIndex = 1)
        assertEquals("Passo 2 · Pasta al pomodoro", labelA)
        assertEquals("Passo 2 · Pasta alla norma", labelB)
        assertFalse(labelA == labelB)

        val articleTitle = formatStepTimerLabel("Il risotto allo zafferano", stepIndex = 0)
        assertEquals("Passo 1 · Il risotto allo zafferano", articleTitle)

        val multi = formatStepTimerLabel("Lasagna", stepIndex = 2, timerSubIndex = 1, totalStepTimers = 2)
        assertEquals("Passo 3.2 · Lasagna", multi)
    }

    // --- Issue #34: Partial ingredient fractions in Cook Mode ---

    @Test
    fun parseStepLine_detectsPartialIngredientFractionsAndFormatsScaled() {
        val ings = listOf(
            Ingredient(amount = 250.0, unit = "g", name = "burro"),
            Ingredient(amount = 300.0, unit = "ml", name = "latte"),
            Ingredient(amount = 100.0, unit = "g", name = "zucchero")
        )

        val stepHalf = parseStepLine("Fai sciogliere metà del burro in padella.", ings)
        assertEquals(0.5, stepHalf.ingFractions[0]!!, 0.01)
        assertEquals("125 g (metà di 250 g)", formatStepIngredientQuantity(ings[0], 1.0, stepHalf.ingFractions[0]))
        assertEquals("250 g (metà di 500 g)", formatStepIngredientQuantity(ings[0], 2.0, stepHalf.ingFractions[0]))

        val stepThird = parseStepLine("Versa un terzo del latte tiepido.", ings)
        assertEquals(1.0 / 3.0, stepThird.ingFractions[1]!!, 0.01)
        assertEquals("100 ml (⅓ di 300 ml)", formatStepIngredientQuantity(ings[1], 1.0, stepThird.ingFractions[1]))

        val stepAsciiHalf = parseStepLine("Aggiungi 1/2 dello zucchero.", ings)
        assertEquals(0.5, stepAsciiHalf.ingFractions[2]!!, 0.01)

        val stepUnicodeThird = parseStepLine("Unisci ⅓ del latte.", ings)
        assertEquals(1.0 / 3.0, stepUnicodeThird.ingFractions[1]!!, 0.01)

        val stepFull = parseStepLine("Aggiungi il burro rimasto.", ings)
        assertNull(stepFull.ingFractions[0])
        assertEquals("250 g", formatStepIngredientQuantity(ings[0], 1.0, stepFull.ingFractions[0]))
    }

    // --- Issue #35: AI prompts explicitly ask for copy-pasteable Foglia output ---

    @Test
    fun aiPromptTemplates_includeCopyPasteableInstruction() {
        val sys = buildPromptTemplate(isSystemMode = true).lowercase()
        val end = buildPromptTemplate(isSystemMode = false).lowercase()
        val refine = buildAiRefinePrompt(INITIAL_RECIPES.first(), AiRefinePreset.LIGHTER).lowercase()

        assertTrue(sys.contains("copia-incollabile") && sys.contains("incollare"))
        assertTrue(end.contains("copia-incollabile") && end.contains("incollare"))
        assertTrue(refine.contains("copia-incollabile") && refine.contains("incollare"))
    }

    // --- Issue #36: "Per 30 min" must not be parsed as 16 servings ---

    @Test
    fun parseLLMRecipe_doesNotMisreadTimeAsServingsAndIgnoresStepServings() {
        val rawTimeOnly = """
            # Torta Semplice
            Per 30 min

            ## Ingredienti
            - 200 g farina

            ## Preparazione
            1. Cuoci in forno per 30 min.
        """.trimIndent()
        val r1 = parseLLMRecipe(rawTimeOnly)
        assertNotNull(r1)
        assertEquals(2, r1!!.baseServings)
        assertEquals(30, r1.timeMin)

        val rawPeople = """
            # Torta Semplice
            Per 4 persone | Tempo: 30 min

            ## Ingredienti
            - 200 g farina

            ## Preparazione
            1. Cuoci in forno.
        """.trimIndent()
        val r2 = parseLLMRecipe(rawPeople)
        assertNotNull(r2)
        assertEquals(4, r2!!.baseServings)
        assertEquals(30, r2.timeMin)

        val rawInSteps = """
            # Torta Semplice
            Tempo: 25 min

            ## Ingredienti
            - 200 g farina

            ## Preparazione
            1. Dividi l'impasto in porzioni: 8 fette uguali per 8 persone.
        """.trimIndent()
        val r3 = parseLLMRecipe(rawInSteps)
        assertNotNull(r3)
        assertEquals(2, r3!!.baseServings)
    }

    // --- Issue #39: AI prompt instructs standard ingredient names & preset follows it ---

    @Test
    fun aiPromptsAndPreset_useStandardIngredientNames() {
        val sys = buildPromptTemplate(isSystemMode = true).lowercase()
        val end = buildPromptTemplate(isSystemMode = false).lowercase()
        val refine = buildAiRefinePrompt(INITIAL_RECIPES.first(), AiRefinePreset.LIGHTER).lowercase()

        assertTrue(sys.contains("nome standard") && sys.contains("latte tiepido"))
        assertTrue(end.contains("nome standard") && end.contains("latte tiepido"))
        assertTrue(refine.contains("nome standard") && refine.contains("latte tiepido"))

        val preset = parseLLMRecipe(LLM_PRESET_RISOTTO)
        assertNotNull(preset)
        val ingNames = preset!!.ingredients.map { it.name.lowercase() }
        assertTrue(ingNames.contains("burro"))
        assertTrue(ingNames.contains("limone"))
        assertFalse(ingNames.any { it.contains("tritato") || it.contains("grattugiato") || it.contains("cubetti") })
    }

    // --- Issue #40: Natural seconds & mixed hours+seconds in step timer parser ---

    @Test
    fun parseStepLine_parsesNaturalSecondsAndHoursWithSeconds() {
        val sec45 = parseStepLine("1. Cuoci a fuoco vivo per 45 secondi.", emptyList())
        assertEquals(45, sec45.durationSec)

        val secShort = parseStepLine("2. Tosta 30 sec mescolando.", emptyList())
        assertEquals(30, secShort.durationSec)

        val hourAndSec = parseStepLine("3. Lascia riposare 1 ora e 30 secondi.", emptyList())
        assertEquals(3630, hourAndSec.durationSec)

        val bracketSec = parseStepLine("4. Frulla energicamente. [timer: 45 sec]", emptyList())
        assertEquals(45, bracketSec.durationSec)
    }

    // --- Issue #41: Backup recipe validation ---

    @Test
    fun parseValidatedBackupDetailed_filtersMalformedRecipesWithReasons() {
        val backup = FogliaBackup(
            recipes = listOf(
                Recipe(id = "ok1", title = "Carbonara", baseServings = 2),
                Recipe(id = "bad1", title = "", baseServings = 2),
                Recipe(id = "bad2", title = "Zero Porzioni", baseServings = 0)
            )
        )
        val parsed = AtomicJsonStorage.parseValidatedBackupDetailed(json.encodeToString(backup), json)
        assertNotNull(parsed)
        assertEquals(listOf("ok1"), parsed!!.validRecipes.map { it.id })
        assertEquals(2, parsed.invalidReasons.size)
    }

    // --- Issue #43: Import AI failure diagnosis ---

    @Test
    fun diagnoseLLMRecipeFailure_distinguishesShortTextMissingIngredientsAndMissingSteps() {
        assertNull(diagnoseLLMRecipeFailure(""))
        assertNull(diagnoseLLMRecipeFailure(LLM_PRESET_RISOTTO))

        val tooShort = diagnoseLLMRecipeFailure("# Solo titolo\nUna riga")
        assertNotNull(tooShort)
        assertTrue(tooShort!!.lowercase().contains("troppo corto"))

        val noIng = diagnoseLLMRecipeFailure("# Pasta\n## Preparazione\n1. Cuoci la pasta.\n2. Servi.")
        assertNotNull(noIng)
        assertTrue(noIng!!.lowercase().contains("ingredienti"))

        val noSteps = diagnoseLLMRecipeFailure("# Pasta\n## Ingredienti\n- 200 g pasta\n- q.b. sale")
        assertNotNull(noSteps)
        assertTrue(noSteps!!.lowercase().contains("passaggi"))
    }

    // --- Issue #45 & #46: Shopping aisle exceptions & manual override resolution ---

    @Test
    fun shoppingAisle_handlesExceptionsAndOverridesCleanly() {
        assertEquals(ShoppingAisle.DISPENSA, inferShoppingAisle("Passata di pomodoro"))
        assertEquals(ShoppingAisle.DISPENSA, inferShoppingAisle("Pomodori pelati"))
        assertEquals(ShoppingAisle.DISPENSA, inferShoppingAisle("Latte di cocco"))
        assertEquals(ShoppingAisle.ORTOFRUTTA, inferShoppingAisle("Pomodori"))
        assertEquals(ShoppingAisle.LATTICINI, inferShoppingAisle("Latte"))
        assertEquals(ShoppingAisle.ORTOFRUTTA, inferShoppingAisle("Fagiolini"))
        assertEquals(ShoppingAisle.LATTICINI, inferShoppingAisle("Parmigiano Reggiano"))
        assertEquals(ShoppingAisle.CARNE_PESCE, inferShoppingAisle("Salmone fresco"))
        assertEquals(ShoppingAisle.DISPENSA, inferShoppingAisle("Riso Carnaroli"))

        val overrides = mapOf(normalizeAisleOverrideKey("Latte") to ShoppingAisle.DISPENSA)
        assertEquals(ShoppingAisle.DISPENSA, resolveShoppingAisle("  latte ", overrides))
        assertEquals(ShoppingAisle.ORTOFRUTTA, resolveShoppingAisle("Pomodori", overrides))
    }

    // --- Issue #48: Checked shopping item merge behavior & reopened detection ---

    @Test
    fun mergeShoppingItems_keepsCheckedWhenNoQuantityAddedAndFlagsReopenedWhenIncreased() {
        val checkedQb = listOf(ShoppingItem(id = "1", name = "Sale", unit = "q.b.", checked = true))
        val mergedQb = mergeShoppingItems(checkedQb, listOf(ShoppingItem(id = "2", name = "sale", unit = "q.b.")))
        assertTrue(mergedQb.first().checked)
        assertTrue(findReopenedCheckedShoppingItems(checkedQb, mergedQb).isEmpty())

        val checkedMilk = listOf(ShoppingItem(id = "3", name = "Latte", amount = 200.0, unit = "ml", checked = true))
        val mergedMilk = mergeShoppingItems(checkedMilk, listOf(ShoppingItem(id = "4", name = "latte", amount = 300.0, unit = "ml")))
        assertFalse(mergedMilk.first().checked)
        assertEquals(500.0, mergedMilk.first().amount!!, 0.01)
        assertEquals(listOf("Latte"), findReopenedCheckedShoppingItems(checkedMilk, mergedMilk))
    }

    // --- Issue #49: Ongoing timer notification prefers running timer over paused timer ---

    @Test
    fun selectPrimaryOngoingTimer_prefersRunningOverShorterPausedTimer() {
        val activeLong = ActiveTimer(id = "run1", label = "Forno", totalSec = 600, remainingSec = 600, running = true)
        val pausedShort = ActiveTimer(id = "pause1", label = "Sugo", totalSec = 120, remainingSec = 30, running = false)

        assertEquals("run1", TimerService.selectPrimaryOngoingTimer(listOf(pausedShort, activeLong))?.id)
        assertEquals("pause1", TimerService.selectPrimaryOngoingTimer(listOf(pausedShort))?.id)
    }

    // --- Issue #50: AI prompts include seconds, minutes, and hours timer examples ---

    @Test
    fun aiPrompts_includeSecondsMinutesAndHoursTimerExamples() {
        val prompts = listOf(
            buildPromptTemplate(isSystemMode = true),
            buildPromptTemplate(isSystemMode = false),
            buildAiRefinePrompt(INITIAL_RECIPES.first(), AiRefinePreset.FASTER)
        )
        prompts.forEach { p ->
            assertTrue(p.contains("[timer: 45 sec]"))
            assertTrue(p.contains("[timer: 1 ora e 30 min]"))
        }
    }

    // --- Issue #51: Concurrent atomic writes do not corrupt file or share .tmp ---

    @Test
    fun atomicStorage_concurrentWritesLeaveValidJsonWithoutCorruption() {
        val file = File(tempFolder.root, "concurrent_recipes.json")
        val threads = (1..8).map { i ->
            Thread {
                repeat(10) { j ->
                    val payload = json.encodeToString(listOf(Recipe(id = "r_${i}_${j}", title = "Ricetta $i-$j")))
                    AtomicJsonStorage.writeAtomically(file, payload, keepBackup = true)
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }

        val loaded = AtomicJsonStorage.loadRecipesFromFile(file, json)
        assertNull(loaded.loadError)
        assertEquals(1, loaded.recipes.size)
        // No stray .tmp files left behind
        val strayTmp = tempFolder.root.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
        assertTrue(strayTmp.isEmpty())
    }

    // --- Issue #54: Shopping list merges cl and dl with ml and l ---

    @Test
    fun mergeShoppingItems_convertsAndMergesClAndDlWithMlAndL() {
        val milkCl = listOf(ShoppingItem(id = "1", name = "Latte", amount = 10.0, unit = "cl"))
        val milkMl = listOf(ShoppingItem(id = "2", name = "latte", amount = 200.0, unit = "ml"))
        val mergedMilk = mergeShoppingItems(milkCl, milkMl)
        assertEquals(1, mergedMilk.size)
        assertEquals(300.0, mergedMilk[0].amount!!, 0.01)
        assertEquals("ml", mergedMilk[0].unit)

        val creamDl = listOf(ShoppingItem(id = "3", name = "Panna", amount = 5.0, unit = "dl"))
        val creamMl = listOf(ShoppingItem(id = "4", name = "panna", amount = 600.0, unit = "ml"))
        val mergedCream = mergeShoppingItems(creamDl, creamMl)
        assertEquals(1, mergedCream.size)
        assertEquals(1.1, mergedCream[0].amount!!, 0.01)
        assertEquals("l", mergedCream[0].unit)
    }

    // --- Issue #58: Surgical undo preserves intermediate edits ---

    @Test
    fun surgicalUndo_preservesIntermediateRecipesAndShoppingItems() {
        val rA = Recipe(id = "a", title = "Ricetta A")
        val rB = Recipe(id = "b", title = "Ricetta B")
        val rC = Recipe(id = "c", title = "Ricetta C")

        // Delete A from [A, B], then add C -> [C, B], then undo delete A -> [A, C, B] (C preserved!)
        val afterUndoDelete = reinsertRecipeSurgically(listOf(rC, rB), rA, originalIndex = 0)
        assertEquals(listOf("a", "c", "b"), afterUndoDelete.map { it.id })

        // Clear all shopping items [s1, s2], add s3, undo clear -> [s1, s2, s3] without duplicates
        val s1 = ShoppingItem(id = "s1", name = "Latte")
        val s2 = ShoppingItem(id = "s2", name = "Burro")
        val s3 = ShoppingItem(id = "s3", name = "Uova")
        val afterUndoShopping = reinsertShoppingItemsSurgically(listOf(s3), listOf(s1, s2))
        assertEquals(listOf("s1", "s2", "s3"), afterUndoShopping.map { it.id })

        // Backup merge undo removes only newly merged IDs, keeps recipe added after import
        val imported = listOf(rB, rC)
        val createdAfter = Recipe(id = "d", title = "Creata dopo")
        val currentAfterMerge = listOf(createdAfter, rA, rB, rC)
        val afterUndoMerge = undoBackupImportSurgically(
            current = currentAfterMerge,
            previousSnapshot = listOf(rA, rB),
            importedRecipes = imported,
            mode = BackupImportMode.MERGE
        )
        assertEquals(listOf("d", "a", "b"), afterUndoMerge.map { it.id })

        // Backup replace undo preserves recipe created after replace
        val afterUndoReplace = undoBackupImportSurgically(
            current = listOf(createdAfter, rC),
            previousSnapshot = listOf(rA, rB),
            importedRecipes = listOf(rC),
            mode = BackupImportMode.REPLACE
        )
        assertEquals(listOf("d", "a", "b"), afterUndoReplace.map { it.id })
    }

    // --- Issue #59: Atomic all-or-nothing AppHub ZIP restore with rollback ---

    @Test
    fun appHubRestoreZipAtomically_rollsBackOnCorruptOrInvalidArchiveAndSucceedsOnValid() {
        val dataRoot = tempFolder.newFolder("apphub_root")
        val filesDir = File(dataRoot, "files").apply { mkdirs() }
        val origRecipes = File(filesDir, "foglia_recipes.json").apply { writeText("ORIGINAL_RECIPES") }
        val origPrefs = File(filesDir, "foglia_prefs.json").apply { writeText("ORIGINAL_PREFS") }
        val allowed = setOf("files", "databases", "shared_prefs")

        // 1) ZIP with one valid entry + one disallowed entry must fail and leave originals untouched
        val invalidZip = File(tempFolder.root, "invalid.zip")
        ZipOutputStream(FileOutputStream(invalidZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write("NEW_RECIPES".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("forbidden/hack.txt"))
            zos.write("BAD".toByteArray())
            zos.closeEntry()
        }
        val invalidRes = runCatching { AppHubBackupProvider.restoreZipAtomically(invalidZip, dataRoot, allowed) }
        assertTrue(invalidRes.isFailure)
        assertEquals("ORIGINAL_RECIPES", origRecipes.readText())
        assertEquals("ORIGINAL_PREFS", origPrefs.readText())

        // 2) Truncated ZIP must fail and leave originals untouched
        val validRecipesJson = """[{"id":"restored","title":"Ricetta Ripristinata"}]"""
        val validPrefsJson = """{"libraryGridMode":true}"""
        val validZip = File(tempFolder.root, "valid.zip")
        ZipOutputStream(FileOutputStream(validZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write(validRecipesJson.toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("files/foglia_prefs.json"))
            zos.write(validPrefsJson.toByteArray())
            zos.closeEntry()
        }
        val truncatedZip = File(tempFolder.root, "truncated.zip")
        val fullBytes = validZip.readBytes()
        truncatedZip.writeBytes(fullBytes.copyOf(fullBytes.size / 2))
        val truncRes = runCatching { AppHubBackupProvider.restoreZipAtomically(truncatedZip, dataRoot, allowed) }
        assertTrue(truncRes.isFailure)
        assertEquals("ORIGINAL_RECIPES", origRecipes.readText())
        assertEquals("ORIGINAL_PREFS", origPrefs.readText())

        // 3) Valid ZIP restores all files and leaves no temp dirs behind
        val restoredCount = AppHubBackupProvider.restoreZipAtomically(validZip, dataRoot, allowed)
        assertEquals(2, restoredCount)
        assertEquals(validRecipesJson, origRecipes.readText())
        assertEquals(validPrefsJson, origPrefs.readText())
        val leftover = dataRoot.listFiles()?.filter { it.name.startsWith(".apphub_restore_") }.orEmpty()
        assertTrue(leftover.isEmpty())
    }

    // --- Issue #60: Markdown round-trip with personal notes ---

    @Test
    fun toFogliaMarkdown_withNotes_roundTripsFaithfullyWithoutPhantomSteps() {
        val original = INITIAL_RECIPES.first() // Cacio e Pepe with recipe note and step note
        assertTrue(original.note.isNotBlank())
        assertTrue(original.steps.any { it.note.isNotBlank() })

        val mdWithNotes = toFogliaMarkdown(original, includeNotes = true)
        val reimported = parseLLMRecipe(mdWithNotes)
        assertNotNull(reimported)
        assertEquals(original.steps.size, reimported!!.steps.size)
        assertEquals(original.note, reimported.note)
        original.steps.forEachIndexed { idx, step ->
            assertEquals(step.note, reimported.steps[idx].note)
            assertFalse(reimported.steps[idx].text.startsWith("_Nota:"))
        }
    }

    // --- Issue #62: Multi-word library search across fields ---

    @Test
    fun matchesRecipeSearch_supportsMultiWordAcrossFieldsAndAnyOrder() {
        val pastaLimone = Recipe(
            id = "r1",
            title = "Pasta al Limone",
            category = "Primi",
            tags = listOf("veloce", "vegetariano"),
            note = "Ottima nella pentola di coccio",
            ingredients = listOf(
                Ingredient(amount = 200.0, unit = "g", name = "Spaghetti"),
                Ingredient(amount = 1.0, unit = "", name = "Limone")
            ),
            steps = listOf(RecipeStep(text = "Manteca con il succo di limone."))
        )
        val pollo = Recipe(
            id = "r2",
            title = "Pollo Speziato",
            category = "Secondi",
            ingredients = listOf(
                Ingredient(amount = 400.0, unit = "g", name = "Pollo"),
                Ingredient(amount = 1.0, unit = "cucchiaio", name = "Curry")
            )
        )

        assertTrue(matchesRecipeSearch(pastaLimone, "limone pasta"))
        assertTrue(matchesRecipeSearch(pastaLimone, "pasta limone"))
        assertTrue(matchesRecipeSearch(pastaLimone, "veloce vegetariano"))
        assertTrue(matchesRecipeSearch(pastaLimone, "limone coccio"))
        assertFalse(matchesRecipeSearch(pastaLimone, "limone curry"))
        assertTrue(matchesRecipeSearch(pollo, "pollo curry"))
        assertTrue(matchesRecipeSearch(pollo, "   "))
    }

    // --- Issue #63: Whole-word & singular/plural ingredient-step linking ---

    @Test
    fun parseStepLine_linksIngredientsWithoutFalsePositivesAndHandlesItalianPlurals() {
        val ings = listOf(
            Ingredient(amount = null, unit = "q.b.", name = "Pepe"),
            Ingredient(amount = 2.0, unit = "", name = "Uova"),
            Ingredient(amount = 300.0, unit = "g", name = "Patate"),
            Ingredient(amount = 1.0, unit = "", name = "Cipolla"),
            Ingredient(amount = 1.0, unit = "cucchiaio", name = "Succo di limone")
        )

        val stepPeperone = parseStepLine("Taglia il peperone e il peperoncino a striscioline.", ings)
        assertFalse(0 in stepPeperone.ingIndices)

        val stepPepe = parseStepLine("Aggiungi il pepe nero macinato fresco.", ings)
        assertTrue(0 in stepPepe.ingIndices)

        val stepPlurals = parseStepLine("Aggiungi un uovo, la patata a cubetti, le cipolle e il limone.", ings)
        assertTrue(1 in stepPlurals.ingIndices) // Uova <-> uovo
        assertTrue(2 in stepPlurals.ingIndices) // Patate <-> patata
        assertTrue(3 in stepPlurals.ingIndices) // Cipolla <-> cipolle
        assertTrue(4 in stepPlurals.ingIndices) // Succo di limone <-> limone
    }

    // --- Issue #64: Remapping checked ingredient indices after Quick Edit ---

    @Test
    fun remapCheckedIngredientsAfterEdit_followsRenamedOrderAndDropsRemoved() {
        val oldIngs = listOf(
            Ingredient(amount = 200.0, unit = "g", name = "Farina"),
            Ingredient(amount = 100.0, unit = "g", name = "Zucchero"),
            Ingredient(amount = 250.0, unit = "ml", name = "Latte")
        )
        // Checked: Latte (index 2) and Zucchero (index 1)
        // New list removes Farina and swaps Latte before Zucchero
        val newIngs = listOf(
            Ingredient(amount = 250.0, unit = "ml", name = "Latte"),
            Ingredient(amount = 100.0, unit = "g", name = "Zucchero")
        )
        val remapped = remapCheckedIngredientsAfterEdit(oldIngs, newIngs, setOf(1, 2))
        assertEquals(setOf(0, 1), remapped)

        // Removing a checked ingredient drops its check and never exceeds updated.size
        val trimmed = listOf(Ingredient(amount = 250.0, unit = "ml", name = "Latte"))
        val remappedTrimmed = remapCheckedIngredientsAfterEdit(oldIngs, trimmed, setOf(0, 1, 2))
        assertEquals(setOf(0), remappedTrimmed)
    }

    // --- Issue #65: Sum prep + cook times in recipe header ---

    @Test
    fun parseLLMRecipe_sumsPrepAndCookTimeAndRespectsExplicitTotal() {
        val rawTwoFields = """
            # Torta di Mele
            Tempo di preparazione: 15 min | Tempo di cottura: 30 min | Porzioni: 6

            ## Ingredienti
            - 200 g Farina

            ## Preparazione
            1. Mescola e inforna.
        """.trimIndent()
        assertEquals(45, parseLLMRecipe(rawTwoFields)!!.timeMin)

        val rawPrepLine = """
            # Torta di Mele
            Preparazione: 15 min | Cottura: 30 min

            ## Ingredienti
            - 200 g Farina

            ## Preparazione
            1. Mescola e inforna.
        """.trimIndent()
        val parsedPrep = parseLLMRecipe(rawPrepLine)
        assertNotNull(parsedPrep)
        assertEquals(45, parsedPrep!!.timeMin)
        assertEquals(1, parsedPrep.steps.size)

        val rawExplicitTotal = """
            # Torta di Mele
            Tempo totale: 45 min (15 preparazione + 30 cottura)

            ## Ingredienti
            - 200 g Farina

            ## Preparazione
            1. Mescola e inforna.
        """.trimIndent()
        assertEquals(45, parseLLMRecipe(rawExplicitTotal)!!.timeMin)
    }

    // --- Issue #66: Accent-insensitive shopping merge, aisle override & Tonight ---

    @Test
    fun accentInsensitiveNormalization_worksForShoppingAislesAndTonight() {
        val merged = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Caffè", amount = 100.0, unit = "g")),
            listOf(ShoppingItem(id = "2", name = "Caffe", amount = 50.0, unit = "g"))
        )
        assertEquals(1, merged.size)
        assertEquals(150.0, merged[0].amount!!, 0.01)

        // Legacy accented override key still resolves unaccented name
        val legacyOverrides = mapOf("caffè" to ShoppingAisle.ALTRO)
        assertEquals(ShoppingAisle.ALTRO, resolveShoppingAisle("Caffe", legacyOverrides))

        val raguRecipe = Recipe(
            id = "ragu1",
            title = "Ragù della Domenica",
            ingredients = listOf(Ingredient(amount = 50.0, unit = "ml", name = "Caffè"))
        )
        val suggestions = suggestRecipesForTonight(listOf(raguRecipe), pantryQuery = "ragu, caffe")
        assertEquals(1, suggestions.size)
        assertEquals("ragu1", suggestions.first().recipe.id)
    }

    // --- Issue #67: Scaled amounts mixed fractions, decimals > 10 & g->kg / ml->l promotion ---

    @Test
    fun formatScaledAmountAndQuantity_supportsMixedFractionsDecimalsAndUnitPromotion() {
        assertEquals("2½", formatScaledAmount(2.5, 1.0))
        assertEquals("3¾", formatScaledAmount(3.75, 1.0))
        assertEquals("⅛", formatScaledAmount(0.125, 1.0))
        assertEquals("12,5", formatScaledAmount(12.5, 1.0))
        assertFalse(formatScaledAmount(0.01, 1.0) == "0")

        val flour = Ingredient(amount = 600.0, unit = "g", name = "Farina")
        assertEquals("1,2 kg", formatIngredientQuantity(flour, 2.0))

        val broth = Ingredient(amount = 750.0, unit = "ml", name = "Brodo")
        assertEquals("1,5 l", formatIngredientQuantity(broth, 2.0))

        val range = Ingredient(amount = 1000.0, maxAmount = 1500.0, unit = "g", name = "Patate")
        assertEquals("1–1,5 kg", formatIngredientQuantity(range, 1.0))

        // Markdown round-trip preserves exact quantities (Issue #89)
        val recipe = Recipe(
            id = "rt1",
            title = "Pane",
            ingredients = listOf(Ingredient(amount = 1200.0, unit = "g", name = "Farina")),
            steps = listOf(RecipeStep(text = "Impasta."))
        )
        val md = toFogliaMarkdown(recipe)
        assertTrue(md.contains("1200 g Farina"))
        val reimported = parseLLMRecipe(md)
        assertNotNull(reimported)
        assertEquals(1200.0, reimported!!.ingredients.first().amount!!, 0.01)
        assertEquals("g", reimported.ingredients.first().unit)
    }

    // --- Issue #70: Accent/case-normalized Library name sort & tag deduplication ---

    @Test
    fun librarySortAndTags_normalizeAccentsAndCase() {
        val recipes = listOf(
            Recipe(id = "z", title = "Zuppa", tags = listOf("velocità", "Veloce")),
            Recipe(id = "e", title = "Èclair al Cioccolato", tags = listOf("velocita", "veloce")),
            Recipe(id = "f", title = "Focaccia", tags = listOf("veloce"))
        )

        val sorted = sortRecipesByName(recipes)
        assertEquals(listOf("e", "f", "z"), sorted.map { it.id })

        val tags = collectNormalizedLibraryTags(recipes)
        assertEquals(listOf("veloce", "velocita"), tags.map { it.first })
        assertTrue(recipeHasNormalizedTag(recipes[0], "velocita"))
        assertTrue(recipeHasNormalizedTag(recipes[1], "velocita"))
        assertTrue(recipeHasNormalizedTag(recipes[0], "veloce"))
    }

    // --- Issue #71: formatClock displays h:mm:ss from 1 hour up ---

    @Test
    fun formatClock_formatsHoursMinutesSecondsFromOneHourUp() {
        assertEquals("00:00", formatClock(0))
        assertEquals("59:59", formatClock(3599))
        assertEquals("1:00:00", formatClock(3600))
        assertEquals("2:05:00", formatClock(7500))
    }

    // --- Issue #72: +1m preserves paused state ---

    @Test
    fun applyAddMinute_preservesPausedStateAndExtendsRunningOrSnoozesExpired() {
        val now = 5_000_000L
        val paused = ActiveTimer(id = "p1", label = "Pasta", totalSec = 180, remainingSec = 180, running = false, finished = false, endAtEpochMs = null)
        val pausedPlus = TimerManager.applyAddMinute(paused, now)
        assertFalse(pausedPlus.running)
        assertFalse(pausedPlus.finished)
        assertEquals(240, pausedPlus.remainingSec)
        assertNull(pausedPlus.endAtEpochMs)

        val running = ActiveTimer(id = "r1", label = "Forno", totalSec = 600, remainingSec = 300, running = true, finished = false, endAtEpochMs = now + 300_000L)
        val runningPlus = TimerManager.applyAddMinute(running, now)
        assertTrue(runningPlus.running)
        assertEquals(360, runningPlus.remainingSec)
        assertEquals(now + 360_000L, runningPlus.endAtEpochMs)

        val expired = ActiveTimer(id = "e1", label = "Sugo", totalSec = 300, remainingSec = 0, running = false, finished = true, endAtEpochMs = null)
        val snoozed = TimerManager.applyAddMinute(expired, now)
        assertTrue(snoozed.running)
        assertFalse(snoozed.finished)
        assertEquals(60, snoozed.remainingSec)
    }

    // --- Issue #73: Multiline notes Markdown round-trip ---

    @Test
    fun toFogliaMarkdown_multilineNotesRoundTripFaithfullyWithoutPhantomSteps() {
        val recipe = Recipe(
            id = "ml1",
            title = "Focaccia Alta",
            note = "Riga uno della nota\nRiga due con dettagli\nRiga tre finale",
            ingredients = listOf(Ingredient(amount = 500.0, unit = "g", name = "Farina")),
            steps = listOf(
                RecipeStep(text = "Impasta gli ingredienti.", note = "Usa acqua fredda\nLavora per 10 minuti"),
                RecipeStep(text = "Inforna fino a doratura.")
            )
        )
        val md = toFogliaMarkdown(recipe, includeNotes = true)
        val reimported = parseLLMRecipe(md)
        assertNotNull(reimported)
        assertEquals(recipe.note, reimported!!.note)
        assertEquals(2, reimported.steps.size)
        assertEquals("Usa acqua fredda\nLavora per 10 minuti", reimported.steps[0].note)
        assertEquals("", reimported.steps[1].note)
    }

    // --- Issue #74: Explicit categories & synonyms ---

    @Test
    fun parseLLMRecipe_handlesExplicitCategoriesAndSynonyms() {
        fun sampleWithCategory(cat: String) = """
            # Ricetta Test
            Porzioni: 2 | Tempo: 10 min | Categoria: $cat

            ## Ingredienti
            - 200 ml Acqua

            ## Preparazione
            1. Mescola bene.
        """.trimIndent()

        assertEquals("Antipasti", parseLLMRecipe(sampleWithCategory("Aperitivo"))!!.category)
        assertEquals("Colazioni", parseLLMRecipe(sampleWithCategory("Merenda"))!!.category)
        assertEquals("Bevande", parseLLMRecipe(sampleWithCategory("Bevande"))!!.category)
        assertEquals("Zuppe", parseLLMRecipe(sampleWithCategory("Zuppe"))!!.category)
        assertTrue("Zuppe" in ALL_CATEGORIES && "Bevande" in ALL_CATEGORIES)
    }

    // --- Issue #75: Shopping merge for q.b., unitless/pz, and mg <-> g ---

    @Test
    fun mergeShoppingItems_mergesQbUnitlessPzAndMilligrams() {
        // 1) q.b. + quantified (both orders) -> single quantified item
        val qbThenQuant = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Sale", amount = null, unit = "q.b.", checked = true)),
            listOf(ShoppingItem(id = "2", name = "Sale", amount = 10.0, unit = "g"))
        )
        assertEquals(1, qbThenQuant.size)
        assertEquals(10.0, qbThenQuant[0].amount!!, 0.01)
        assertEquals("g", qbThenQuant[0].unit)
        assertFalse(qbThenQuant[0].checked)

        val quantThenQb = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Sale", amount = 10.0, unit = "g", checked = true)),
            listOf(ShoppingItem(id = "2", name = "Sale", amount = null, unit = "q.b."))
        )
        assertEquals(1, quantThenQb.size)
        assertEquals(10.0, quantThenQb[0].amount!!, 0.01)
        assertEquals("g", quantThenQb[0].unit)
        assertTrue(quantThenQb[0].checked)

        // 2) unitless + pz -> single count item
        val countMerged = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Limoni", amount = 2.0, unit = "")),
            listOf(ShoppingItem(id = "2", name = "Limoni", amount = 3.0, unit = "pz"))
        )
        assertEquals(1, countMerged.size)
        assertEquals(5.0, countMerged[0].amount!!, 0.01)
        assertEquals("", countMerged[0].unit)

        // 3) mg + g -> single mass item in g
        val mgMerged = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Lievito", amount = 500.0, unit = "mg")),
            listOf(ShoppingItem(id = "2", name = "Lievito", amount = 1.0, unit = "g"))
        )
        assertEquals(1, mgMerged.size)
        assertEquals(1.5, mgMerged[0].amount!!, 0.01)
        assertEquals("g", mgMerged[0].unit)
    }

    // --- Issue #76: Range durations in steps pick lower bound & clean bracket range ---

    @Test
    fun parseStepLine_rangeDurationsPickLowerBoundAndStripBracketMarkup() {
        val naturalMin = parseStepLine("Cuoci la pasta per 10-12 minuti in acqua salata.", emptyList())
        assertEquals(listOf(600), naturalMin.allDurationsSec)

        val naturalHours = parseStepLine("Lascia lievitare per 2-3 ore a temperatura ambiente.", emptyList())
        assertEquals(listOf(7200), naturalHours.allDurationsSec)

        val naturalTra = parseStepLine("Cuoci tra 8 e 10 minuti mescolando.", emptyList())
        assertEquals(listOf(480), naturalTra.allDurationsSec)

        val bracketRange = parseStepLine("Cuoci la pasta al dente. [timer: 10-12 min]", emptyList())
        assertEquals(listOf(600), bracketRange.allDurationsSec)
        assertEquals("Cuoci la pasta al dente.", bracketRange.text)
    }

    // --- Issue #77: Deduplicate active step timers ---

    @Test
    fun findDuplicateActiveStepTimer_matchesOnlyUnfinishedSameRecipeStepDuration() {
        val running = ActiveTimer(
            id = "t1", label = "Pasta · Passo 1", totalSec = 600, remainingSec = 540,
            running = true, finished = false, recipeId = "r1", stepIndex = 0
        )
        val finished = ActiveTimer(
            id = "t2", label = "Pasta · Passo 2", totalSec = 300, remainingSec = 0,
            running = false, finished = true, recipeId = "r1", stepIndex = 1
        )
        val custom = ActiveTimer(
            id = "t3", label = "Timer 10m", totalSec = 600, remainingSec = 500,
            running = true, finished = false, recipeId = null, stepIndex = null
        )
        val all = listOf(running, finished, custom)

        assertEquals("t1", TimerManager.findDuplicateActiveStepTimer(all, "r1", 0, 600)?.id)
        assertNull(TimerManager.findDuplicateActiveStepTimer(all, "r1", 0, 300))
        assertNull(TimerManager.findDuplicateActiveStepTimer(all, "r1", 1, 300)) // finished timer does not block restart
        assertNull(TimerManager.findDuplicateActiveStepTimer(all, null, null, 600)) // custom timers are not deduplicated
    }

    // --- Issue #78: Lossless exact ingredient formatting for QuickEdit round-trip ---

    @Test
    fun formatExactIngredientLine_roundTripsDecimalsWithoutRoundingLoss() {
        val samples = listOf(
            Ingredient(amount = 12.34, unit = "g", name = "Lievito secco"),
            Ingredient(amount = 0.04, unit = "cucchiaino", name = "Zafferano"),
            Ingredient(amount = 0.3, unit = "cucchiaio", name = "Olio"),
            Ingredient(amount = 100.0, maxAmount = 120.5, unit = "ml", name = "Acqua"),
            Ingredient(amount = null, unit = "q.b.", name = "Sale")
        )
        samples.forEach { original ->
            val line = formatExactIngredientLine(original)
            val parsed = parseIngredientLine(line)
            assertEquals(original.name, parsed.name)
            assertEquals(original.unit, parsed.unit)
            if (original.amount != null) {
                assertEquals(original.amount!!, parsed.amount!!, 0.0001)
            } else {
                assertNull(parsed.amount)
            }
            if (original.maxAmount != null) {
                assertEquals(original.maxAmount, parsed.maxAmount!!, 0.0001)
            } else {
                assertNull(parsed.maxAmount)
            }
        }
    }

    // --- Issue #81: Distinct category colors for all 9 categories ---

    @Test
    fun categoryColor_givesDistinctColorsForAllNineCategoriesInLightAndDark() {
        val lightColors = ALL_CATEGORIES.map { categoryColor(it, isDark = false) }
        val darkColors = ALL_CATEGORIES.map { categoryColor(it, isDark = true) }
        assertEquals(ALL_CATEGORIES.size, lightColors.distinct().size)
        assertEquals(ALL_CATEGORIES.size, darkColors.distinct().size)
        assertTrue(categoryColor("Zuppe", false) != categoryColor("Primi", false))
        assertTrue(categoryColor("Bevande", false) != categoryColor("Primi", false))
        assertTrue(categoryColor("Zuppe", true) != categoryColor("Bevande", true))
    }

    // --- Issue #82: Sort timers by urgency (expired -> running asc -> paused asc) ---

    @Test
    fun sortTimersByUrgency_ordersExpiredThenRunningByRemainingThenPaused() {
        val longRunning = ActiveTimer(id = "long", label = "Lievitazione", totalSec = 7200, remainingSec = 7100, running = true, finished = false)
        val shortRunning = ActiveTimer(id = "short", label = "Pasta", totalSec = 180, remainingSec = 150, running = true, finished = false)
        val pausedSoon = ActiveTimer(id = "paused", label = "Sugo", totalSec = 120, remainingSec = 60, running = false, finished = false)
        val expired = ActiveTimer(id = "exp", label = "Tostatura", totalSec = 60, remainingSec = 0, running = false, finished = true)

        val sorted = sortTimersByUrgency(listOf(longRunning, pausedSoon, shortRunning, expired))
        assertEquals(listOf("exp", "short", "long", "paused"), sorted.map { it.id })
    }

    // --- Issue #83: Duplicate recipe title detection & replacement merge ---

    @Test
    fun findDuplicateRecipeByTitle_andMergeReplacementPreserveMetadata() {
        val existing = Recipe(
            id = "orig-1",
            title = "Risotto al Limone",
            photo = "file:///photo.jpg",
            favorite = true,
            note = "Mia nota storica",
            createdAt = 1000L,
            lastCookedAt = 2000L,
            cookedCount = 4,
            ingredients = listOf(Ingredient(amount = 180.0, unit = "g", name = "Riso"))
        )
        val dup = findDuplicateRecipeByTitle(listOf(existing), "  risotto al limóne ")
        assertNotNull(dup)
        assertEquals("orig-1", dup!!.id)
        assertNull(findDuplicateRecipeByTitle(listOf(existing), "Pasta al Pomodoro"))

        val incoming = Recipe(
            id = "llm_999",
            title = "Risotto al Limone",
            category = "Primi",
            source = "Da Gemini",
            timeMin = 25,
            baseServings = 4,
            ingredients = listOf(Ingredient(amount = 320.0, unit = "g", name = "Riso Carnaroli")),
            steps = listOf(RecipeStep(text = "Tosta il riso."))
        )
        val replaced = mergeReplacementRecipe(existing, incoming)
        assertEquals("orig-1", replaced.id)
        assertEquals("file:///photo.jpg", replaced.photo)
        assertTrue(replaced.favorite)
        assertEquals("Mia nota storica", replaced.note)
        assertEquals(4, replaced.cookedCount)
        assertEquals(2000L, replaced.lastCookedAt)
        assertEquals(320.0, replaced.ingredients.first().amount!!, 0.01)
    }

    // --- Issue #84: Whole-word & stemmed pantry matching in suggestRecipesForTonight ---

    @Test
    fun suggestRecipesForTonight_matchesSingularPluralAndAvoidsSubstringFalsePositives() {
        val frittata = Recipe(
            id = "frittata",
            title = "Frittata soffice",
            ingredients = listOf(
                Ingredient(amount = 2.0, unit = "", name = "Uovo"),
                Ingredient(amount = 100.0, unit = "ml", name = "Latte di cocco")
            )
        )
        val peperonata = Recipe(
            id = "peperonata",
            title = "Peperonata estiva",
            ingredients = listOf(
                Ingredient(amount = 300.0, unit = "g", name = "Peperone"),
                Ingredient(amount = 100.0, unit = "g", name = "Insalata")
            )
        )

        val uovaRes = suggestRecipesForTonight(listOf(frittata, peperonata), pantryQuery = "uova")
        assertEquals(listOf("frittata"), uovaRes.map { it.recipe.id })
        assertTrue(uovaRes.first().reason.contains("Uovo"))

        // "pepe" must NOT match "Peperone", "sale" must NOT match "Insalata"
        assertTrue(suggestRecipesForTonight(listOf(peperonata), pantryQuery = "pepe").isEmpty())
        assertTrue(suggestRecipesForTonight(listOf(peperonata), pantryQuery = "sale").isEmpty())

        // Multi-word pantry term continues to work
        val coccoRes = suggestRecipesForTonight(listOf(frittata, peperonata), pantryQuery = "latte di cocco")
        assertEquals(listOf("frittata"), coccoRes.map { it.recipe.id })
    }

    // --- Issue #85: Shared parseIngredientLines filters subheaders cleanly ---

    @Test
    fun parseIngredientLines_filtersSubheadersAndKeepsRealIngredients() {
        val raw = """
            Per la crema:
            250 ml Latte
            2 Tuorli
            **Per la base**
            200 g Farina
        """.trimIndent()
        val parsed = parseIngredientLines(raw)
        assertEquals(3, parsed.ingredients.size)
        assertEquals(listOf("Latte", "Tuorli", "Farina"), parsed.ingredients.map { it.name })
        assertEquals(listOf("Per la crema:", "**Per la base**"), parsed.skippedSubheaders)
    }

    // --- Issue #86: Shared shopping list grouped by aisle with overrides & checked section ---

    @Test
    fun formatShoppingListText_groupsByAisleRespectsOverridesAndSeparatesChecked() {
        val items = listOf(
            ShoppingItem(id = "1", name = "Pasta", amount = 500.0, unit = "g", checked = false),
            ShoppingItem(id = "2", name = "Limoni", amount = 2.0, unit = "", checked = false),
            ShoppingItem(id = "3", name = "Burro", amount = 100.0, unit = "g", checked = true)
        )
        val overrides = mapOf("pasta" to ShoppingAisle.ALTRO)
        val text = formatShoppingListText(items, overrides)

        val ortoIdx = text.indexOf("${ShoppingAisle.ORTOFRUTTA.label}:")
        val altroIdx = text.indexOf("${ShoppingAisle.ALTRO.label}:")
        val checkedIdx = text.indexOf("Nel carrello:")
        assertTrue(ortoIdx in 0 until altroIdx)
        assertTrue(altroIdx < checkedIdx)
        assertTrue(text.contains("[ ] 2 Limoni"))
        assertTrue(text.contains("[ ] 500 g Pasta"))
        assertTrue(text.contains("[x] 100 g Burro"))

        // Single aisle: no redundant aisle headers
        val singleAisle = listOf(
            ShoppingItem(id = "1", name = "Limoni", amount = 2.0, unit = "", checked = false),
            ShoppingItem(id = "2", name = "Pomodori", amount = 300.0, unit = "g", checked = false)
        )
        val simpleText = formatShoppingListText(singleAisle)
        assertFalse(simpleText.contains("${ShoppingAisle.ORTOFRUTTA.label}:"))
        assertFalse(simpleText.contains("Nel carrello:"))
        assertTrue(simpleText.contains("[ ] 2 Limoni"))
    }

    // --- Issue #87: mergeReplacementRecipe preserves step notes, tags, and source ---

    @Test
    fun mergeReplacementRecipe_preservesStepNotesTagsAndPersonalSource() {
        val existing = Recipe(
            id = "r1",
            title = "Risotto al Limone",
            source = "Personale",
            tags = listOf("veloce", "vegetariano"),
            note = "Nota generale",
            steps = listOf(
                RecipeStep(text = "Tosta il riso in padella calda.", note = "Fiamma media"),
                RecipeStep(text = "Manteca a fuoco spento con il burro.", note = "Burro freddissimo")
            )
        )
        val incoming = Recipe(
            id = "llm_123",
            title = "Risotto al Limone",
            source = "Da AI",
            tags = emptyList(),
            note = "",
            steps = listOf(
                RecipeStep(text = "Tosta il riso in padella calda.", note = ""),
                RecipeStep(text = "Manteca a fuoco spento con il burro freddo.", note = "")
            )
        )
        val merged = mergeReplacementRecipe(existing, incoming)
        assertEquals("Personale", merged.source)
        assertEquals(listOf("veloce", "vegetariano"), merged.tags)
        assertEquals("Nota generale", merged.note)
        assertEquals("Fiamma media", merged.steps[0].note)
        assertEquals("Burro freddissimo", merged.steps[1].note)

        // When incoming has explicit tags, replace tags
        val incomingWithTags = incoming.copy(tags = listOf("nuovo"))
        assertEquals(listOf("nuovo"), mergeReplacementRecipe(existing, incomingWithTags).tags)
    }

    // --- Issue #88: scaleStepText scales bare ranges without unit ---

    @Test
    fun scaleStepText_scalesBareRangesForKnownIngredients() {
        val ings = listOf(
            Ingredient(amount = 2.0, maxAmount = 3.0, unit = "", name = "Uova"),
            Ingredient(amount = 0.5, maxAmount = 1.0, unit = "", name = "Limone")
        )
        val doubled = scaleStepText("Aggiungi 2-3 uova e ½-1 limone, poi cuoci 10-12 minuti.", 2.0, ings)
        assertEquals("Aggiungi 4–6 uova e 1–2 limone, poi cuoci 10-12 minuti.", doubled)

        val halved = scaleStepText("Aggiungi 2-3 uova.", 0.5, ings)
        assertEquals("Aggiungi 1–1½ uova.", halved)
    }

    // --- Issue #89: toFogliaMarkdown & buildAiRefinePrompt preserve exact doses ---

    @Test
    fun toFogliaMarkdown_roundTripsExactDosesWithoutKgRounding() {
        val recipe = Recipe(
            id = "ex1",
            title = "Impasto Pizza",
            ingredients = listOf(
                Ingredient(amount = 1250.0, unit = "g", name = "Farina"),
                Ingredient(amount = 1125.0, unit = "g", name = "Acqua"),
                Ingredient(amount = 0.15, unit = "cucchiaini", name = "Lievito"),
                Ingredient(amount = 200.0, maxAmount = 250.0, unit = "g", name = "Mozzarella")
            ),
            steps = listOf(RecipeStep(text = "Impasta tutto."))
        )
        val md = toFogliaMarkdown(recipe)
        assertTrue(md.contains("- 1250 g Farina"))
        assertTrue(md.contains("- 1125 g Acqua"))
        assertTrue(md.contains("- 0,15 cucchiaini Lievito"))
        assertTrue(md.contains("- 200-250 g Mozzarella"))

        val reimported = parseLLMRecipe(md)!!
        assertEquals(1250.0, reimported.ingredients[0].amount!!, 0.001)
        assertEquals("g", reimported.ingredients[0].unit)
        assertEquals(1125.0, reimported.ingredients[1].amount!!, 0.001)
        assertEquals(0.15, reimported.ingredients[2].amount!!, 0.001)
        assertEquals(200.0, reimported.ingredients[3].amount!!, 0.001)
        assertEquals(250.0, reimported.ingredients[3].maxAmount!!, 0.001)

        val refinePrompt = buildAiRefinePrompt(recipe, null)
        assertTrue(refinePrompt.contains("1250 g Farina"))
    }

    // --- Issue #90: Space-separated pantry query fallback in suggestRecipesForTonight ---

    @Test
    fun suggestRecipesForTonight_handlesSpaceSeparatedPantryTermsWithoutBreakingMultiWord() {
        val frittata = Recipe(
            id = "f1",
            title = "Frittata al limone",
            ingredients = listOf(
                Ingredient(amount = 2.0, unit = "", name = "Uova"),
                Ingredient(amount = 1.0, unit = "", name = "Limone")
            )
        )
        val curry = Recipe(
            id = "c1",
            title = "Curry cremoso",
            ingredients = listOf(
                Ingredient(amount = 200.0, unit = "ml", name = "Latte di cocco")
            )
        )
        val latteSolo = Recipe(
            id = "l1",
            title = "Besciamella",
            ingredients = listOf(
                Ingredient(amount = 500.0, unit = "ml", name = "Latte")
            )
        )

        // Space-separated "limone uova" matches frittata
        val spaceRes = suggestRecipesForTonight(listOf(frittata, curry, latteSolo), pantryQuery = "limone uova")
        assertEquals(listOf("f1"), spaceRes.map { it.recipe.id })

        // Multi-word "latte di cocco" matches ONLY curry, not Besciamella (plain Latte)
        val multiRes = suggestRecipesForTonight(listOf(frittata, curry, latteSolo), pantryQuery = "latte di cocco")
        assertEquals(listOf("c1"), multiRes.map { it.recipe.id })
    }

    // --- Issue #92: In-place shopping item edit with override migration & duplicate merge ---

    @Test
    fun updateShoppingItemInList_preservesMetadataMigratesOverrideAndMergesDuplicates() {
        val items = listOf(
            ShoppingItem(id = "s1", name = "Pane", amount = 200.0, unit = "g", checked = true, recipeTitle = "Bruschetta"),
            ShoppingItem(id = "s2", name = "Latte intero", amount = 500.0, unit = "ml", checked = false, recipeTitle = "Crema")
        )
        val overrides = mapOf("pane" to ShoppingAisle.ALTRO)

        // 1) In-place quantity & name update preserves checked, recipeTitle, and migrates override
        val edited = updateShoppingItemInList(items, overrides, "s1", "500 g Pane integrale")!!
        assertFalse(edited.mergedWithExisting)
        assertEquals(2, edited.items.size)
        assertEquals("s1", edited.items[0].id)
        assertEquals("Pane integrale", edited.items[0].name)
        assertEquals(500.0, edited.items[0].amount!!, 0.01)
        assertTrue(edited.items[0].checked)
        assertEquals("Bruschetta", edited.items[0].recipeTitle)
        assertEquals(ShoppingAisle.ALTRO, edited.aisleOverrides["pane integrale"])
        assertFalse("pane" in edited.aisleOverrides)

        // 2) Editing item to match another item merges cleanly without duplicates
        val merged = updateShoppingItemInList(items, overrides, "s1", "250 ml Latte intero")!!
        assertTrue(merged.mergedWithExisting)
        assertEquals(1, merged.items.size)
        assertEquals("Latte intero", merged.items[0].name)
        assertEquals(750.0, merged.items[0].amount!!, 0.01)
    }

    // --- Issue #93: Strip markdown code fences & LLM conversational preamble ---

    @Test
    fun parseLLMRecipeDetailed_stripsCodeFencesAndConversationalPreamble() {
        val fenced = """
            ```markdown
            # Pasta al Pomodoro
            Porzioni: 2 | Tempo: 15 min | Categoria: Primi

            ## Ingredienti
            - 200 g Pasta
            - 300 g Passata di pomodoro

            ## Preparazione
            1. Cuoci la pasta al dente. [timer: 9 min]
            2. Condisci con il sugo caldo.
            ```
        """.trimIndent()
        val parsedFenced = parseLLMRecipeDetailed(fenced)
        assertNotNull(parsedFenced)
        assertEquals("Pasta al Pomodoro", parsedFenced!!.recipe.title)
        assertEquals(2, parsedFenced.recipe.steps.size)
        assertFalse(parsedFenced.recipe.steps.any { it.text.contains("```") })

        val withPreamble = """
            Certo! Ecco la ricetta che hai chiesto:

            # Risotto allo Zafferano
            Porzioni: 4 | Tempo: 25 min | Categoria: Primi

            ## Ingredienti
            - 320 g Riso Carnaroli

            ## Preparazione
            1. Tosta il riso e porta a cottura. [timer: 16 min]
        """.trimIndent()
        val parsedPreamble = parseLLMRecipeDetailed(withPreamble)
        assertNotNull(parsedPreamble)
        assertEquals("Risotto allo Zafferano", parsedPreamble!!.recipe.title)
        assertEquals(1, parsedPreamble.recipe.steps.size)
    }

    // --- Issue #94: Italian thousands separator ("1.000 g", "1.500 ml", "1.000,5") ---

    @Test
    fun parseFractionTokenAndIngredients_handlesItalianThousandsAndDecimals() {
        assertEquals(1000.0, parseFractionToken("1.000")!!, 0.001)
        assertEquals(1500.0, parseFractionToken("1.500")!!, 0.001)
        assertEquals(1000.5, parseFractionToken("1.000,5")!!, 0.001)
        assertEquals(1.5, parseFractionToken("1,5")!!, 0.001)
        assertEquals(0.5, parseFractionToken("0,5")!!, 0.001)
        assertEquals(1.5, parseFractionToken("1.5")!!, 0.001)
        assertEquals(0.125, parseFractionToken("0.125")!!, 0.0001)

        val flour = parseIngredientLine("- 1.000 g Farina")
        assertEquals(1000.0, flour.amount!!, 0.001)
        assertEquals("g", flour.unit)
        assertEquals("Farina", flour.name)

        val broth = parseIngredientLine("- 1.500 ml Brodo")
        assertEquals(1500.0, broth.amount!!, 0.001)
        assertEquals("ml", broth.unit)

        val scaledStep = scaleStepText("Aggiungi 1.000 ml di acqua calda.", factor = 2.0)
        assertEquals("Aggiungi 2000 ml di acqua calda.", scaledStep)
    }

    // --- Issue #95: Backup JSON rejects duplicate recipe IDs inside the file ---

    @Test
    fun parseValidatedBackupDetailed_andMergeBackupRecipes_rejectInternalDuplicateIds() {
        val dupBackup = FogliaBackup(
            app = "Foglia",
            version = 3,
            recipes = listOf(
                Recipe(id = "dup-1", title = "Prima Copia"),
                Recipe(id = "dup-1", title = "Seconda Copia"),
                Recipe(id = "ok-2", title = "Ricetta Valida")
            )
        )
        val parsed = AtomicJsonStorage.parseValidatedBackupDetailed(json.encodeToString(dupBackup), json)
        assertNotNull(parsed)
        assertEquals(listOf("dup-1", "ok-2"), parsed!!.validRecipes.map { it.id })
        assertEquals(1, parsed.invalidReasons.size)
        assertTrue(parsed.invalidReasons.first().contains("ID duplicato"))

        val merged = mergeBackupRecipes(emptyList(), dupBackup.recipes)
        assertEquals(listOf("dup-1", "ok-2"), merged.map { it.id })
    }

    // --- Issue #96: AppHub restore rejects empty ZIP, non-ZIP garbage, and missing main file ---

    @Test
    fun restoreZipAtomically_rejectsEmptyZipNonZipAndMissingRecipesFile() {
        val dataRoot = tempFolder.newFolder("apphub_empty_test")
        val filesDir = File(dataRoot, "files").apply { mkdirs() }
        val origRecipes = File(filesDir, "foglia_recipes.json").apply { writeText("KEEP_ME") }
        val allowed = setOf("files", "databases", "shared_prefs")

        // 1) Non-ZIP random bytes
        val garbage = File(tempFolder.root, "garbage.bin").apply { writeText("not a zip archive at all!") }
        assertTrue(runCatching { AppHubBackupProvider.restoreZipAtomically(garbage, dataRoot, allowed) }.isFailure)
        assertEquals("KEEP_ME", origRecipes.readText())

        // 2) Valid empty ZIP
        val emptyZip = File(tempFolder.root, "empty.zip")
        ZipOutputStream(FileOutputStream(emptyZip)).use { /* no entries */ }
        assertTrue(runCatching { AppHubBackupProvider.restoreZipAtomically(emptyZip, dataRoot, allowed) }.isFailure)
        assertEquals("KEEP_ME", origRecipes.readText())

        // 3) ZIP missing files/foglia_recipes.json
        val noRecipesZip = File(tempFolder.root, "no_recipes.zip")
        ZipOutputStream(FileOutputStream(noRecipesZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_prefs.json"))
            zos.write("{}".toByteArray())
            zos.closeEntry()
        }
        assertTrue(runCatching { AppHubBackupProvider.restoreZipAtomically(noRecipesZip, dataRoot, allowed) }.isFailure)
        assertEquals("KEEP_ME", origRecipes.readText())
    }

    // --- Issue #98: Stable step timer identity (recipeId + stepIndex + stepTimerIndex) ---

    @Test
    fun findDuplicateActiveStepTimer_distinguishesSameDurationSubTimersAndSurvivesAddMinute() {
        val firstTenMin = ActiveTimer(
            id = "t1", label = "Passo 1.1", totalSec = 600, remainingSec = 580,
            running = true, finished = false, recipeId = "r1", stepIndex = 0, stepTimerIndex = 0
        )
        // Same step, same duration (600s), different subIndex (1) -> NOT a duplicate!
        assertNull(TimerManager.findDuplicateActiveStepTimer(listOf(firstTenMin), "r1", 0, 600, stepTimerIndex = 1))
        // Same subIndex (0) -> IS a duplicate
        assertEquals("t1", TimerManager.findDuplicateActiveStepTimer(listOf(firstTenMin), "r1", 0, 600, stepTimerIndex = 0)?.id)

        // After +1m pushes totalSec above original (e.g. 60s -> 120s), still matches subIndex 0!
        val extended = TimerManager.applyAddMinute(
            ActiveTimer(
                id = "t2", label = "Passo 2", totalSec = 60, remainingSec = 60,
                running = true, finished = false, endAtEpochMs = 1_060_000L,
                recipeId = "r1", stepIndex = 1, stepTimerIndex = 0
            ),
            now = 1_000_000L
        )
        assertEquals(120, extended.totalSec)
        assertEquals("t2", TimerManager.findDuplicateActiveStepTimer(listOf(extended), "r1", 1, 60, stepTimerIndex = 0)?.id)

        // Legacy persisted timer (stepTimerIndex == null) still falls back to totalSec match
        val legacy = ActiveTimer(
            id = "t3", label = "Legacy", totalSec = 300, remainingSec = 250,
            running = true, finished = false, recipeId = "r1", stepIndex = 2, stepTimerIndex = null
        )
        assertEquals("t3", TimerManager.findDuplicateActiveStepTimer(listOf(legacy), "r1", 2, 300, stepTimerIndex = 0)?.id)
    }

    // --- Issue #99: Unified MAX_SERVINGS & directional computeAdjustedServings ---

    @Test
    fun computeAdjustedServings_respectsMaxAndNeverMovesOppositeToDelta() {
        assertEquals(20, MAX_SERVINGS)
        assertEquals(19, computeAdjustedServings(18, +1))
        assertEquals(17, computeAdjustedServings(18, -1))
        assertEquals(20, computeAdjustedServings(20, +1))
        assertEquals(1, computeAdjustedServings(1, -1))

        // Legacy recipe above MAX_SERVINGS: + stays put, - steps down by 1 (never drops suddenly)
        assertEquals(24, computeAdjustedServings(24, +1))
        assertEquals(23, computeAdjustedServings(24, -1))

        // Parser also accepts up to MAX_SERVINGS (e.g. 18)
        val raw18 = """
            # Torta per Feste
            Porzioni: 18 | Tempo: 45 min | Categoria: Dolci

            ## Ingredienti
            - 500 g Farina

            ## Preparazione
            1. Mescola e inforna.
        """.trimIndent()
        assertEquals(18, parseLLMRecipe(raw18)!!.baseServings)
    }

    // --- Issue #102: Merged shopping items retain all contributing recipe titles ---

    @Test
    fun mergeShoppingItems_combinesContributingRecipeTitlesAndUpgradesManualItem() {
        val fromA = listOf(ShoppingItem(id = "1", name = "Farina", amount = 500.0, unit = "g", recipeTitle = "Pizza"))
        val fromB = listOf(ShoppingItem(id = "2", name = "Farina", amount = 300.0, unit = "g", recipeTitle = "Focaccia"))
        val merged = mergeShoppingItems(fromA, fromB)
        assertEquals(1, merged.size)
        assertEquals(800.0, merged[0].amount!!, 0.01)
        assertEquals(listOf("Pizza", "Focaccia"), merged[0].allRecipeTitles)
        assertEquals("Pizza + Focaccia", merged[0].displayRecipeLabel)

        // q.b. merged onto quantified item still records the second recipe title
        val withQb = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Sale", amount = 10.0, unit = "g", recipeTitle = "Impasto")),
            listOf(ShoppingItem(id = "2", name = "Sale", amount = null, unit = "q.b.", recipeTitle = "Sugo"))
        )
        assertEquals("Impasto + Sugo", withQb[0].displayRecipeLabel)

        // Manual item (recipeTitle = null) merged with recipe item gets the recipe title
        val manualThenRecipe = mergeShoppingItems(
            listOf(ShoppingItem(id = "m1", name = "Latte", amount = 250.0, unit = "ml", recipeTitle = null)),
            listOf(ShoppingItem(id = "r1", name = "Latte", amount = 250.0, unit = "ml", recipeTitle = "Crema"))
        )
        assertEquals("Crema", manualThenRecipe[0].displayRecipeLabel)

        // Legacy JSON without recipeTitles field still deserializes cleanly
        val legacyJson = """[{"id":"old","name":"Burro","amount":100.0,"unit":"g","checked":false,"recipeTitle":"Risotto"}]"""
        val decoded = json.decodeFromString<List<ShoppingItem>>(legacyJson)
        assertEquals("Risotto", decoded[0].displayRecipeLabel)
    }

    // --- Issue #104: Duplicate steps in preserveStepNotesForReplacement ---

    @Test
    fun preserveStepNotesForReplacement_preservesNoteOnDuplicateSteps() {
        val oldSteps = listOf(
            RecipeStep(text = "Lascia riposare 10 minuti.", note = ""),
            RecipeStep(text = "Lascia riposare 10 minuti.", note = "Copri con pellicola")
        )

        // Case 1: Same two identical steps -> note stays on the second
        val sameTwo = listOf(
            RecipeStep(text = "Lascia riposare 10 minuti.", note = ""),
            RecipeStep(text = "Lascia riposare 10 minuti.", note = "")
        )
        val preservedSame = preserveStepNotesForReplacement(oldSteps, sameTwo)
        assertEquals("", preservedSame[0].note)
        assertEquals("Copri con pellicola", preservedSame[1].note)

        // Case 2: Only one identical step survives in import -> note is NOT blocked by empty-note sibling
        val collapsed = listOf(
            RecipeStep(text = "Lascia riposare 10 minuti.", note = "")
        )
        val preservedCollapsed = preserveStepNotesForReplacement(oldSteps, collapsed)
        assertEquals("Copri con pellicola", preservedCollapsed[0].note)

        // Case 3: First duplicate replaced, second kept -> note stays on kept step
        val replacedFirst = listOf(
            RecipeStep(text = "Impasta velocemente.", note = ""),
            RecipeStep(text = "Lascia riposare 10 minuti.", note = "")
        )
        val preservedSecond = preserveStepNotesForReplacement(oldSteps, replacedFirst)
        assertEquals("", preservedSecond[0].note)
        assertEquals("Copri con pellicola", preservedSecond[1].note)
    }

    // --- Issue #105: updateShoppingItemInList + reopened checked item detection ---

    @Test
    fun updateShoppingItemInList_reopensCheckedTargetDetectedByFindReopened() {
        val initial = listOf(
            ShoppingItem(id = "s1", name = "Latte", amount = 500.0, unit = "ml", checked = true),
            ShoppingItem(id = "s2", name = "Pane", amount = 200.0, unit = "g", checked = false)
        )
        val updated = updateShoppingItemInList(initial, emptyMap(), "s2", "500 ml Latte")!!
        assertTrue(updated.mergedWithExisting)
        assertEquals(1, updated.items.size)
        assertFalse(updated.items[0].checked)
        assertEquals(listOf("Latte"), findReopenedCheckedShoppingItems(initial, updated.items))
    }

    // --- Issue #107: suggestRecipesForTonight shuffleSeed rotates suggestions ---

    @Test
    fun suggestRecipesForTonight_shuffleSeedProducesDifferentSuggestionsWhileRespectingFilters() {
        val recipes = (1..6).map { i ->
            Recipe(
                id = "r$i",
                title = "Ricetta $i",
                timeMin = 10 + i * 3,
                favorite = i <= 2,
                lastCookedAt = if (i % 2 == 0) 1_000_000L else null
            )
        }
        val base = suggestRecipesForTonight(recipes, maxTimeMin = 30, limit = 3, shuffleSeed = 0).map { it.recipe.id }.toSet()
        val shuffled1 = suggestRecipesForTonight(recipes, maxTimeMin = 30, limit = 3, shuffleSeed = 1).map { it.recipe.id }.toSet()
        assertEquals(3, base.size)
        assertEquals(3, shuffled1.size)
        assertFalse(base == shuffled1)
        // Hard filter maxTimeMin = 20 still respected after shuffle
        val fastOnly = suggestRecipesForTonight(recipes, maxTimeMin = 20, limit = 3, shuffleSeed = 2)
        assertTrue(fastOnly.all { it.recipe.timeMin <= 20 })
    }

    // --- Issue #108: restoreRecipeCookedStats restores lastCookedAt and cookedCount ---

    @Test
    fun restoreRecipeCookedStats_restoresPreviousDateAndCount() {
        val recipes = listOf(
            Recipe(id = "r1", title = "Pasta", lastCookedAt = 9_999_999L, cookedCount = 3),
            Recipe(id = "r2", title = "Zuppa", lastCookedAt = 5_000_000L, cookedCount = 1)
        )
        val restored = restoreRecipeCookedStats(recipes, "r1", previousLastCookedAt = 1_234_567L, previousCookedCount = 2)
        assertEquals(1_234_567L, restored[0].lastCookedAt)
        assertEquals(2, restored[0].cookedCount)
        assertEquals(5_000_000L, restored[1].lastCookedAt)
        assertEquals(1, restored[1].cookedCount)
    }

    // --- Issue #110: Header time formats ("1:30", "1h30", "mezz'ora", "1 ora e mezza", "90 secondi") ---

    @Test
    fun parseLLMRecipe_parsesExtendedHeaderTimeFormats() {
        fun sampleWithHeader(headerLine: String) = """
            # Ricetta Rapida
            $headerLine

            ## Ingredienti
            - 200 g Pasta

            ## Preparazione
            1. Prepara e servi.
        """.trimIndent()

        assertEquals(90, parseLLMRecipe(sampleWithHeader("Tempo: 1:30 | Porzioni: 2"))!!.timeMin)
        assertEquals(90, parseLLMRecipe(sampleWithHeader("Tempo: 1h30 | Porzioni: 2"))!!.timeMin)
        assertEquals(90, parseLLMRecipe(sampleWithHeader("Tempo: 1h 30 | Porzioni: 2"))!!.timeMin)
        assertEquals(30, parseLLMRecipe(sampleWithHeader("Tempo: mezz'ora | Porzioni: 2"))!!.timeMin)
        assertEquals(90, parseLLMRecipe(sampleWithHeader("Tempo: 1 ora e mezza | Porzioni: 2"))!!.timeMin)
        assertEquals(90, parseLLMRecipe(sampleWithHeader("Tempo: un'ora e mezza | Porzioni: 2"))!!.timeMin)
        assertEquals(2, parseLLMRecipe(sampleWithHeader("Tempo: 90 secondi | Porzioni: 2"))!!.timeMin)
        assertEquals(45, parseLLMRecipe(sampleWithHeader("Preparazione: 15 min | Cottura: 30 min"))!!.timeMin)
        assertEquals(60, parseLLMRecipe(sampleWithHeader("Tempo totale: 1 ora (15 min + 45 min)"))!!.timeMin)
    }

    // --- Issue #111: AddToShoppingSheet preselection skips checked & already-in-list items ---

    @Test
    fun computeAddToShoppingPreselection_skipsCheckedAndActiveShoppingItems() {
        val recipe = Recipe(
            id = "r1",
            title = "Pasta",
            ingredients = listOf(
                Ingredient(amount = 200.0, unit = "g", name = "Pasta"),
                Ingredient(amount = 100.0, unit = "g", name = "Pecorino"),
                Ingredient(amount = 1.0, unit = "cucchiaio", name = "Pepe nero"),
                Ingredient(amount = 1.0, unit = "", name = "Limone")
            )
        )
        val existingList = listOf(
            ShoppingItem(id = "s1", name = "Pecorino", amount = 50.0, unit = "g", checked = false),
            ShoppingItem(id = "s2", name = "Limone", amount = 1.0, unit = "", checked = true) // already in cart -> still preselect!
        )
        val (selected, skipped) = computeAddToShoppingPreselection(
            recipe = recipe,
            checkedIndices = setOf(2), // Pepe nero already checked in Detail
            existingShoppingItems = existingList
        )
        assertEquals(setOf(0, 3), selected)
        assertEquals(ShoppingPreselectSkipReason.ALREADY_IN_LIST, skipped[1])
        assertEquals(ShoppingPreselectSkipReason.CHECKED_IN_RECIPE, skipped[2])
        assertNull(skipped[0])
        assertNull(skipped[3])
    }

    // --- Issue #112: Trailing LLM sections (Note/Consigli/Conservazione/Varianti) do not become steps ---

    @Test
    fun parseLLMRecipeDetailed_capturesTrailingExtraSectionsAsNotesNotSteps() {
        val raw = """
            # Polpette al Sugo
            Porzioni: 4 | Tempo: 35 min | Categoria: Secondi

            ## Ingredienti
            - 500 g Carne macinata
            - 400 g Passata di pomodoro

            ## Preparazione
            1. Forma le polpette e rosolale in padella. [timer: 5 min]
            2. Aggiungi la passata e cuoci coperto. [timer: 20 min]

            ## Consigli
            - Puoi riscaldarle per 5 minuti prima di servire.

            **Conservazione:**
            Si conservano in frigo per 2 giorni.
        """.trimIndent()
        val parsed = parseLLMRecipeDetailed(raw)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.recipe.steps.size)
        assertFalse(parsed.recipe.steps.any { it.text.contains("Consigli", ignoreCase = true) })
        assertTrue(parsed.recipe.note.contains("riscaldarle"))
        assertTrue(parsed.recipe.note.contains("2 giorni"))
    }

    // --- Issue #114: Per-step ingredient check for fractional / multi-step ingredients ---

    @Test
    fun toggleStepIngredientState_tracksFractionalMultiStepOccurrencesIndependently() {
        val recipe = Recipe(
            id = "cake",
            title = "Torta",
            ingredients = listOf(
                Ingredient(amount = 200.0, unit = "g", name = "Farina"),
                Ingredient(amount = 100.0, unit = "g", name = "Zucchero")
            ),
            steps = listOf(
                RecipeStep(text = "Aggiungi metà della farina.", ingIndices = listOf(0), ingFractions = mapOf(0 to 0.5)),
                RecipeStep(text = "Unisci lo zucchero.", ingIndices = listOf(1)),
                RecipeStep(text = "Aggiungi la restante metà della farina.", ingIndices = listOf(0), ingFractions = mapOf(0 to 0.5))
            )
        )

        // Checking Farina in step 0 does NOT mark Farina checked in step 2 or globally
        val (g1, s1) = toggleStepIngredientState(recipe, stepIndex = 0, ingIndex = 0, globalChecked = emptySet(), stepChecked = emptySet())
        assertFalse(0 in g1)
        assertTrue(isStepIngredientChecked(recipe, 0, 0, g1, s1))
        assertFalse(isStepIngredientChecked(recipe, 2, 0, g1, s1))

        // Checking Farina in step 2 promotes it to globally checked (all occurrences done)
        val (g2, s2) = toggleStepIngredientState(recipe, stepIndex = 2, ingIndex = 0, globalChecked = g1, stepChecked = s1)
        assertTrue(0 in g2)
        assertTrue(isStepIngredientChecked(recipe, 0, 0, g2, s2))
        assertTrue(isStepIngredientChecked(recipe, 2, 0, g2, s2))

        // Single-step whole ingredient (Zucchero) toggles globally directly
        val (g3, _) = toggleStepIngredientState(recipe, stepIndex = 1, ingIndex = 1, globalChecked = emptySet(), stepChecked = emptySet())
        assertTrue(1 in g3)
    }

    // --- Issue #115: Scaled Markdown export round-trips coherently ---

    @Test
    fun toFogliaMarkdown_withTargetServingsScalesServingsIngredientsAndSteps() {
        val recipe = Recipe(
            id = "s1",
            title = "Pasta al Limone",
            baseServings = 2,
            timeMin = 15,
            ingredients = listOf(
                Ingredient(amount = 200.0, unit = "g", name = "Pasta"),
                Ingredient(amount = 1.0, unit = "", name = "Limone")
            ),
            steps = listOf(
                RecipeStep(text = "Cuoci 200 g di pasta e aggiungi 1 limone.")
            )
        )
        val scaledMd = toFogliaMarkdown(recipe, targetServings = 6)
        assertTrue(scaledMd.contains("Porzioni: 6"))
        assertTrue(scaledMd.contains("- 600 g Pasta"))
        assertTrue(scaledMd.contains("- 3 Limone"))
        assertTrue(scaledMd.contains("600 g di pasta"))

        val reimported = parseLLMRecipe(scaledMd)!!
        assertEquals(6, reimported.baseServings)
        assertEquals(600.0, reimported.ingredients[0].amount!!, 0.01)
        assertEquals(3.0, reimported.ingredients[1].amount!!, 0.01)
    }

    // --- Issue #116: Title-only match in suggestRecipesForTonight is not "ingrediente in frigo" ---

    @Test
    fun suggestRecipesForTonight_distinguishesTitleOnlyMatchFromIngredientMatch() {
        val titleOnly = Recipe(
            id = "title-only",
            title = "Pollo al Limone",
            timeMin = 20,
            ingredients = listOf(
                Ingredient(amount = 400.0, unit = "g", name = "Pollo"),
                Ingredient(amount = 50.0, unit = "ml", name = "Succo di agrumi")
            )
        )
        val realIngredient = Recipe(
            id = "real-ing",
            title = "Pasta Cremosa",
            timeMin = 25,
            ingredients = listOf(
                Ingredient(amount = 200.0, unit = "g", name = "Pasta"),
                Ingredient(amount = 1.0, unit = "", name = "Limone")
            )
        )

        val results = suggestRecipesForTonight(listOf(titleOnly, realIngredient), pantryQuery = "limone")
        assertEquals(2, results.size)
        // Real ingredient match ranks higher than title-only match
        assertEquals("real-ing", results[0].recipe.id)
        assertTrue(results[0].reason.contains("ingrediente in frigo"))
        assertEquals("title-only", results[1].recipe.id)
        assertFalse(results[1].reason.contains("ingrediente in frigo"))
        assertTrue(results[1].reason.contains("Nel titolo"))
    }

    // --- Issue #121: Backup JSON semantic validation & per-recipe error isolation ---

    @Test
    fun parseValidatedBackupDetailed_isolatesBadRecipesAndValidatesSemanticRanges() {
        val raw = """
            {
              "app": "Foglia",
              "version": 3,
              "recipes": [
                {
                  "id": "good-1",
                  "title": "Pasta Buona",
                  "category": "Primi",
                  "timeMin": 15,
                  "baseServings": 2,
                  "ingredients": [{"amount": 200.0, "unit": "g", "name": "Pasta"}],
                  "steps": [{"text": "Cuoci.", "durationSec": 540, "ingIndices": [0, 99], "ingFractions": {"0": 1.0, "99": 0.5}}]
                },
                {
                  "id": "bad-neg",
                  "title": "Ricetta Negativa",
                  "timeMin": -5,
                  "baseServings": 2,
                  "ingredients": [{"amount": -200.0, "unit": "g", "name": "Farina"}],
                  "steps": [{"text": "Cuoci.", "durationSec": -600}]
                },
                {
                  "id": "bad-nan",
                  "title": "Ricetta Overflow",
                  "timeMin": 20,
                  "baseServings": 2,
                  "ingredients": [{"amount": 1e999, "unit": "g", "name": "Sale"}],
                  "steps": [{"text": "Cuoci."}]
                }
              ]
            }
        """.trimIndent()

        val parsed = AtomicJsonStorage.parseValidatedBackupDetailed(raw, json)
        assertNotNull(parsed)
        assertEquals(listOf("good-1"), parsed!!.validRecipes.map { it.id })
        assertEquals(2, parsed.invalidReasons.size)
        // Out-of-bounds ingIndices & ingFractions sanitized cleanly on good recipe
        assertEquals(listOf(0), parsed.validRecipes[0].steps[0].ingIndices)
        assertEquals(mapOf(0 to 1.0), parsed.validRecipes[0].steps[0].ingFractions)
    }

    // --- Issue #122: AppHub restore removes stale managed files absent from ZIP ---

    @Test
    fun restoreZipAtomically_removesStaleManagedFilesAndBakAbsentFromArchive() {
        val dataRoot = tempFolder.newFolder("apphub_replace_test")
        val filesDir = File(dataRoot, "files").apply { mkdirs() }
        val liveRecipes = File(filesDir, "foglia_recipes.json").apply { writeText("FUTURE_RECIPES") }
        val liveRecipesBak = File(filesDir, "foglia_recipes.json.bak").apply { writeText("FUTURE_BAK") }
        val liveShopping = File(filesDir, "foglia_shopping.json").apply { writeText("FUTURE_SHOPPING") }
        val livePrefs = File(filesDir, "foglia_prefs.json").apply { writeText("FUTURE_PREFS") }
        val allowed = setOf("files", "databases", "shared_prefs")

        // Older archive containing ONLY files/foglia_recipes.json
        val oldRecipesJson = """[{"id":"old","title":"Ricetta Vecchia"}]"""
        val oldZip = File(tempFolder.root, "older_backup.zip")
        ZipOutputStream(FileOutputStream(oldZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write(oldRecipesJson.toByteArray())
            zos.closeEntry()
        }

        val count = AppHubBackupProvider.restoreZipAtomically(oldZip, dataRoot, allowed)
        assertEquals(1, count)
        assertEquals(oldRecipesJson, liveRecipes.readText())
        assertFalse(liveRecipesBak.exists())
        assertFalse(liveShopping.exists())
        assertFalse(livePrefs.exists())
    }

    // --- Issue #124: combineSharedSubjectAndBody handles EXTRA_SUBJECT cleanly ---

    @Test
    fun combineSharedSubjectAndBody_prependsSubjectOnlyWhenMissingFromBody() {
        val bodyNoTitle = "Porzioni: 2\n## Ingredienti\n- 200 g Pasta"
        val combined = combineSharedSubjectAndBody("Pasta al Pesto", bodyNoTitle)
        assertTrue(combined.startsWith("# Pasta al Pesto\n"))

        // Subject identical to first line -> no duplication
        val bodySameTitle = "Pasta al Pesto\nPorzioni: 2\n## Ingredienti\n- 200 g Pasta"
        assertEquals(bodySameTitle, combineSharedSubjectAndBody("pasta al pesto", bodySameTitle))

        // Body already has H1 -> keep body H1
        val bodyWithH1 = "# Risotto al Limone\nPorzioni: 2"
        assertEquals(bodyWithH1, combineSharedSubjectAndBody("Condiviso da Note", bodyWithH1))

        // Null/blank subject -> body unchanged
        assertEquals(bodyNoTitle, combineSharedSubjectAndBody(null, bodyNoTitle))
    }

    // --- Issue #126: Snackbar queue priority, deduplication, and size cap ---

    @Test
    fun enqueueSnackbarEvent_prioritizesUrgentDeduplicatesAndCapsQueue() {
        val undo = SnackbarEvent(id = 1, message = "Ricetta eliminata", actionLabel = "Annulla")
        val info1 = SnackbarEvent(id = 2, message = "Corsia aggiornata")
        val info2 = SnackbarEvent(id = 3, message = "Nota salvata")

        // Consecutive duplicate is ignored
        val deduped = enqueueSnackbarEvent(listOf(undo, info1), SnackbarEvent(id = 9, message = "Corsia aggiornata"))
        assertEquals(listOf(1L, 2L), deduped.map { it.id })

        // Urgent timer alert jumps ahead of informational messages without dropping active Undo head
        val urgent = SnackbarEvent(id = 4, message = "Timer scaduto: Pasta", urgent = true)
        val afterUrgent = enqueueSnackbarEvent(listOf(undo, info1, info2), urgent)
        assertEquals(listOf(1L, 4L), afterUrgent.map { it.id })

        // Rapid burst of 10 messages is capped at maxQueueSize = 3
        var q = emptyList<SnackbarEvent>()
        for (i in 1..10) {
            q = enqueueSnackbarEvent(q, SnackbarEvent(id = i.toLong(), message = "Msg $i"), maxQueueSize = 3)
        }
        assertEquals(3, q.size)
    }

    // --- Issue #127: Anchored Ingredienti/Preparazione headers don't eat step prose ---

    @Test
    fun parseLLMRecipeDetailed_doesNotTreatProseStartingWithPreparazioneOrIngredientiAsHeaders() {
        val raw = """
            # Pollo alla Cacciatora
            Porzioni: 4 | Tempo: 45 min | Categoria: Secondi

            ## Ingredienti
            - 800 g Pollo
            - 400 g Pomodori pelati

            ## Preparazione
            1. Rosola il pollo in padella con olio extravergine.
            Preparazione della salsa: aggiungi i pomodori pelati e lascia sobbollire 25 minuti.
            Passaggi finali: regola di sale, impiatta e servi caldo.
        """.trimIndent()
        val parsed = parseLLMRecipeDetailed(raw)
        assertNotNull(parsed)
        assertEquals(3, parsed!!.recipe.steps.size)
        assertTrue(parsed.recipe.steps[1].text.startsWith("Preparazione della salsa:"))
        assertTrue(parsed.recipe.steps[2].text.startsWith("Passaggi finali:"))
    }

    // --- Issue #128: Backup stream reader enforces size limit ---

    @Test
    fun readStreamWithSizeLimit_rejectsOversizedStreamAndReadsValidStream() {
        val small = ByteArrayInputStream("{\"app\":\"Foglia\"}".toByteArray(Charsets.UTF_8))
        assertEquals("{\"app\":\"Foglia\"}", AtomicJsonStorage.readStreamWithSizeLimit(small, maxBytes = 1024))

        val oversized = ByteArrayInputStream(ByteArray(2048) { 'a'.code.toByte() })
        val res = runCatching { AtomicJsonStorage.readStreamWithSizeLimit(oversized, maxBytes = 1024) }
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("File troppo grande") == true)
    }

    // --- Issue #129: Parser & backup validator share invariants (no inverted range, Infinity, or huge timers) ---

    @Test
    fun parserAndBackupValidator_shareInvariantsForRangesHugeAmountsAndTimers() {
        val inverted = parseIngredientLine("- 3-2 cucchiai zucchero")
        assertEquals(2.0, inverted.amount!!, 0.001)
        assertEquals(3.0, inverted.maxAmount!!, 0.001)

        val huge = parseIngredientLine("- 200000 g farina")
        assertNull(huge.amount)

        val overflow = parseIngredientLine("- ${"9".repeat(400)} g sale")
        assertNull(overflow.amount)
        assertEquals("", formatExactAmount(Double.POSITIVE_INFINITY))

        val hugeStep = parseStepLine("Lascia maturare [timer: 200 ore].", emptyList())
        assertEquals(MAX_TIMER_DURATION_SEC, hugeStep.durationSec)

        // Round-trip: recipe built by parser passes backup validator with zero rejections
        val built = Recipe(
            id = "p1",
            title = "Ricetta Parser",
            ingredients = listOf(inverted, huge, overflow),
            steps = listOf(hugeStep)
        )
        val backupJson = json.encodeToString(FogliaBackup(recipes = listOf(built)))
        val validated = AtomicJsonStorage.parseValidatedBackupDetailed(backupJson, json)!!
        assertEquals(1, validated.validRecipes.size)
        assertTrue(validated.invalidReasons.isEmpty())
    }

    // --- Issue #130: Imperial units converted to metric & °F annotated in steps ---

    @Test
    fun parseIngredientAndStep_convertsImperialUnitsAndAnnotatesFahrenheit() {
        val cups = parseIngredientLine("2 cups flour")
        assertEquals(480.0, cups.amount!!, 0.1)
        assertEquals("ml", cups.unit)
        assertEquals("flour", cups.name)

        val lb = parseIngredientLine("1 lb ground beef")
        assertEquals(453.6, lb.amount!!, 0.1)
        assertEquals("g", lb.unit)
        assertEquals("ground beef", lb.name)

        val tbsp = parseIngredientLine("2 tbsp olive oil")
        assertEquals(30.0, tbsp.amount!!, 0.1)
        assertEquals("ml", tbsp.unit)
        assertEquals("olive oil", tbsp.name)

        // Merges with metric shopping item cleanly
        val merged = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "ground beef", amount = lb.amount, unit = lb.unit)),
            listOf(ShoppingItem(id = "2", name = "ground beef", amount = 500.0, unit = "g"))
        )
        assertEquals(1, merged.size)
        assertEquals(953.6, merged[0].amount!!, 0.1)

        // °F annotation in step & preserved unscaled
        val step = parseStepLine("Bake at 350 °F for 20 min.", emptyList())
        assertTrue(step.text.contains("350 °F (≈175 °C)"))
        val scaled = scaleStepText(step.text, 2.0, emptyList())
        assertTrue(scaled.contains("350 °F (≈175 °C)"))
    }

    // --- Issue #131: UTF-8 BOM & UTF-16 LE/BE detection for backup and Markdown ---

    @Test
    fun bomAndEncodingHandling_decodesUtf8BomUtf16AndStripsMarkdownBom() {
        val sampleJson = json.encodeToString(FogliaBackup(recipes = listOf(Recipe(id = "b1", title = "Pasta"))))
        val utf8WithBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + sampleJson.toByteArray(Charsets.UTF_8)
        val decodedUtf8 = AtomicJsonStorage.readStreamWithSizeLimit(ByteArrayInputStream(utf8WithBom))
        assertNotNull(AtomicJsonStorage.parseValidatedBackupDetailed(decodedUtf8, json))

        val utf16LeWithBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + sampleJson.toByteArray(Charsets.UTF_16LE)
        val decodedUtf16 = AtomicJsonStorage.readStreamWithSizeLimit(ByteArrayInputStream(utf16LeWithBom))
        assertNotNull(AtomicJsonStorage.parseValidatedBackupDetailed(decodedUtf16, json))

        val mdWithBom = "\uFEFF# Pasta al Sugo\nPorzioni: 2\n## Ingredienti\n- 200 g Pasta\n## Preparazione\n1. Cuoci."
        val parsedMd = parseLLMRecipeDetailed(mdWithBom)
        assertNotNull(parsedMd)
        assertEquals("Pasta al Sugo", parsedMd!!.recipe.title)
    }

    // --- Issue #132: Archived recipes excluded from Tonight & preserved in JSON backup ---

    @Test
    fun archivedRecipes_excludedFromTonightAndSurviveBackupRoundTrip() {
        val active = Recipe(id = "a1", title = "Pasta Attiva", archived = false)
        val archived = Recipe(id = "a2", title = "Esperimento Archiviato", archived = true)
        val tonight = suggestRecipesForTonight(listOf(active, archived))
        assertEquals(listOf("a1"), tonight.map { it.recipe.id })

        // Backup round-trip preserves archived flag; legacy JSON without archived defaults to false
        val exported = json.encodeToString(FogliaBackup(recipes = listOf(active, archived)))
        val reimported = AtomicJsonStorage.parseValidatedBackupDetailed(exported, json)!!.validRecipes
        assertFalse(reimported[0].archived)
        assertTrue(reimported[1].archived)

        val legacyJson = """{"app":"Foglia","version":3,"recipes":[{"id":"old","title":"Vecchia"}]}"""
        val legacy = AtomicJsonStorage.parseValidatedBackupDetailed(legacyJson, json)!!.validRecipes
        assertFalse(legacy[0].archived)
    }

    // --- Issue #137: Shopping merge unifies cucchiai/cucchiaini/tazze with ml/l ---

    @Test
    fun mergeShoppingItems_unifiesHouseholdVolumeUnitsWithMlAndPreservesSameUnit() {
        // Same household unit stays readable
        val sameSpoon = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Olio", amount = 1.0, unit = "cucchiaio")),
            listOf(ShoppingItem(id = "2", name = "Olio", amount = 2.0, unit = "cucchiai"))
        )
        assertEquals(1, sameSpoon.size)
        assertEquals(3.0, sameSpoon[0].amount!!, 0.01)
        assertEquals("cucchiai", sameSpoon[0].unit)

        // Mixed cucchiai + ml -> ml (2 * 15 + 30 = 60 ml)
        val spoonAndMl = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Olio EVO", amount = 2.0, unit = "cucchiai")),
            listOf(ShoppingItem(id = "2", name = "Olio EVO", amount = 30.0, unit = "ml"))
        )
        assertEquals(1, spoonAndMl.size)
        assertEquals(60.0, spoonAndMl[0].amount!!, 0.01)
        assertEquals("ml", spoonAndMl[0].unit)

        // Mixed cucchiaini + cucchiai -> ml (3 * 5 + 1 * 15 = 30 ml)
        val tspAndTbsp = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Estratto di vaniglia", amount = 3.0, unit = "cucchiaini")),
            listOf(ShoppingItem(id = "2", name = "Estratto di vaniglia", amount = 1.0, unit = "cucchiaio"))
        )
        assertEquals(1, tspAndTbsp.size)
        assertEquals(30.0, tspAndTbsp[0].amount!!, 0.01)
        assertEquals("ml", tspAndTbsp[0].unit)

        // Mixed tazza + ml -> ml (240 + 200 = 440 ml)
        val cupAndMl = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Latte", amount = 1.0, unit = "tazza")),
            listOf(ShoppingItem(id = "2", name = "Latte", amount = 200.0, unit = "ml"))
        )
        assertEquals(1, cupAndMl.size)
        assertEquals(440.0, cupAndMl[0].amount!!, 0.01)
        assertEquals("ml", cupAndMl[0].unit)

        // Range conversion: 1-2 cucchiai (15-30 ml) + 30 ml = 45-60 ml
        val rangeMixed = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Aceto", amount = 1.0, maxAmount = 2.0, unit = "cucchiai")),
            listOf(ShoppingItem(id = "2", name = "Aceto", amount = 30.0, unit = "ml"))
        )
        assertEquals(1, rangeMixed.size)
        assertEquals(45.0, rangeMixed[0].amount!!, 0.01)
        assertEquals(60.0, rangeMixed[0].maxAmount!!, 0.01)
        assertEquals("ml", rangeMixed[0].unit)
    }

    // --- Issue #138: Title-first category inference with culinary exceptions & accent normalization ---

    @Test
    fun inferRecipeCategory_handlesAccentsAndCulinaryExceptionsAccurately() {
        assertEquals(
            "Secondi",
            inferRecipeCategory("Pollo alla paprika", listOf(Ingredient(1.0, "cucchiaino", "Paprika dolce")))
        )
        assertEquals(
            "Piatti unici",
            inferRecipeCategory("Torta salata agli spinaci", listOf(Ingredient(200.0, "g", "Spinaci")))
        )
        assertEquals(
            "Piatti unici",
            inferRecipeCategory("Insalata di pollo e avocado", listOf(Ingredient(200.0, "g", "Pollo")))
        )
        assertEquals(
            "Dolci",
            inferRecipeCategory("Crema di mascarpone", listOf(Ingredient(250.0, "g", "Mascarpone")))
        )
        assertEquals(
            "Dolci",
            inferRecipeCategory("Crème brûlée", listOf(Ingredient(200.0, "ml", "Panna")))
        )
        assertEquals(
            "Piatti unici",
            inferRecipeCategory("Burger di manzo in panino brioche", listOf(Ingredient(200.0, "g", "Manzo")))
        )
        assertEquals(
            "Piatti unici",
            inferRecipeCategory("Chili con carne", listOf(Ingredient(10.0, "g", "Cioccolato fondente")))
        )
    }

    // --- Issue #141: Backup timestamp validation, Unix-seconds normalization & cookedCount consistency ---

    @Test
    fun validateAndSanitizeBackupRecipe_validatesTimestampsNormalizesSecondsAndReconcilesCookedCount() {
        val nowMs = 1_750_000_000_000L

        // Negative createdAt rejected
        val negCreated = AtomicJsonStorage.validateAndSanitizeBackupRecipe(
            Recipe(id = "t1", title = "Negativa", createdAt = -500L), 0, mutableSetOf(), nowMs
        )
        assertNull(negCreated.first)
        assertTrue(negCreated.second!!.contains("data creazione"))

        // Future lastCookedAt rejected (> 24h in future)
        val futureCooked = AtomicJsonStorage.validateAndSanitizeBackupRecipe(
            Recipe(id = "t2", title = "Futura", createdAt = nowMs - 1000L, lastCookedAt = nowMs + 10 * 86_400_000L),
            0, mutableSetOf(), nowMs
        )
        assertNull(futureCooked.first)
        assertTrue(futureCooked.second!!.contains("ultima cottura"))

        // Unix seconds (year 2025) normalized to ms AND cookedCount == 0 reconciled to 1
        val unixSec = 1_740_000_000L
        val secNormalized = AtomicJsonStorage.validateAndSanitizeBackupRecipe(
            Recipe(id = "t3", title = "Secondi", createdAt = unixSec, lastCookedAt = unixSec, cookedCount = 0),
            0, mutableSetOf(), nowMs
        )
        assertNotNull(secNormalized.first)
        assertEquals(unixSec * 1000L, secNormalized.first!!.createdAt)
        assertEquals(unixSec * 1000L, secNormalized.first!!.lastCookedAt)
        assertEquals(1, secNormalized.first!!.cookedCount)
    }

    // --- Issue #142: Kitchen stats computation ---

    @Test
    fun computeKitchenStats_excludesArchivedAndRanksTopAndRecentCooked() {
        val r1 = Recipe(id = "r1", title = "Pasta", cookedCount = 5, lastCookedAt = 2000L)
        val r2 = Recipe(id = "r2", title = "Risotto", cookedCount = 2, lastCookedAt = 5000L)
        val r3 = Recipe(id = "r3", title = "Torta", cookedCount = 0, lastCookedAt = null)
        val rArch = Recipe(id = "r4", title = "Archiviata", cookedCount = 99, lastCookedAt = 9000L, archived = true)

        val stats = computeKitchenStats(listOf(r1, r2, r3, rArch))
        assertEquals(3, stats.totalActive)
        assertEquals(1, stats.archivedCount)
        assertEquals(7, stats.totalCookedCount)
        assertEquals(2, stats.triedCount)
        assertEquals(1, stats.neverCookedCount)
        assertEquals(listOf("r1", "r2"), stats.topCooked.map { it.id })
        assertEquals(listOf("r2", "r1"), stats.recentCooked.map { it.id })
    }

    // --- Issue #145: Restart expired timer preserves originalSec even after +1m snooze ---

    @Test
    fun applyRestartTimer_restoresOriginalDurationAfterSnoozeAndFallsBackForLegacy() {
        val now = 1_750_000_000_000L
        val snoozedThenExpired = ActiveTimer(
            id = "t1",
            label = "Forno",
            totalSec = 360, // inflated from 300 by +1m
            remainingSec = 0,
            running = false,
            finished = true,
            promptDismissed = true,
            originalSec = 300
        )
        val restarted = TimerManager.applyRestartTimer(snoozedThenExpired, now)
        assertEquals(300, restarted.totalSec)
        assertEquals(300, restarted.remainingSec)
        assertTrue(restarted.running)
        assertFalse(restarted.finished)
        assertFalse(restarted.promptDismissed)
        assertEquals(now + 300_000L, restarted.endAtEpochMs)

        // Legacy timer without originalSec falls back to totalSec
        val legacy = ActiveTimer(id = "t2", label = "Pasta", totalSec = 480, remainingSec = 0, running = false, finished = true)
        val restartedLegacy = TimerManager.applyRestartTimer(legacy, now)
        assertEquals(480, restartedLegacy.totalSec)
        assertEquals(480, restartedLegacy.remainingSec)
    }

    // --- Issue #146: Frequent shopping items history & suggestions ---

    @Test
    fun frequentShoppingItems_recordsCapsAndFiltersOutActiveItems() {
        var history = emptyList<ShoppingFrequentItem>()
        history = recordFrequentShoppingItem(history, ShoppingItem(id = "1", name = "Latte", amount = 1.0, unit = "l"), nowMs = 100L)
        history = recordFrequentShoppingItem(history, ShoppingItem(id = "2", name = "Pane", amount = 500.0, unit = "g"), nowMs = 200L)
        history = recordFrequentShoppingItem(history, ShoppingItem(id = "3", name = "latte", amount = 2.0, unit = "l"), nowMs = 300L)

        assertEquals(2, history.size)
        assertEquals("latte", history[0].name)
        assertEquals(2, history[0].count)
        assertEquals(2.0, history[0].amount!!, 0.01)

        // Active unchecked item is excluded from suggestions
        val active = listOf(ShoppingItem(id = "a1", name = "Latte", checked = false))
        val suggestions = suggestFrequentShoppingItems(history, active)
        assertEquals(listOf("Pane"), suggestions.map { it.name })

        // Issue #152: Checked (in-cart) item is ALSO excluded so tapping cannot reopen/double it
        val checkedCart = listOf(ShoppingItem(id = "a1", name = "Latte", checked = true))
        val suggestionsWithChecked = suggestFrequentShoppingItems(history, checkedCart)
        assertEquals(listOf("Pane"), suggestionsWithChecked.map { it.name })

        // Query filters remaining suggestions
        assertEquals(listOf("Pane"), suggestFrequentShoppingItems(history, emptyList(), query = "pan").map { it.name })
        assertTrue(suggestFrequentShoppingItems(history, emptyList(), query = "burro").isEmpty())
    }

    // --- Issue #147: Print/PDF pagination splits oversized blocks and keeps section headers with next ---

    @Test
    fun paginateMeasuredBlocks_splitsOversizedBlockAcrossPagesAndKeepsHeadersWithNext() {
        val items = listOf(
            MeasuredPrintBlock("Intro", height = 70f),
            MeasuredPrintBlock("Preparazione", height = 20f, keepWithNext = true),
            MeasuredPrintBlock("Step 1", height = 25f),
            MeasuredPrintBlock("HugeStep", height = 250f)
        )
        val pages = paginateMeasuredBlocks(items, pageHeight = 100f) { block, maxH ->
            listOf(
                MeasuredPrintBlock("$block-p1", height = minOf(90f, maxH)),
                MeasuredPrintBlock("$block-p2", height = minOf(90f, maxH)),
                MeasuredPrintBlock("$block-p3", height = minOf(70f, maxH))
            )
        }
        assertEquals(listOf("Intro"), pages[0])
        assertEquals(listOf("Preparazione", "Step 1"), pages[1])
        val allPlaced = pages.flatten()
        assertEquals(listOf("Intro", "Preparazione", "Step 1", "HugeStep-p1", "HugeStep-p2", "HugeStep-p3"), allPlaced)
        assertTrue(pages.size >= 4)
    }

    // --- Issue #148: Italian word quantities & extended metric units (etti/litri/grammi) ---

    @Test
    fun parseIngredientLine_parsesItalianWordQuantitiesAndExtendedMetricUnits() {
        val cipolla = parseIngredientLine("una cipolla")
        assertEquals(1.0, cipolla.amount!!, 0.01)
        assertEquals("", cipolla.unit)
        assertEquals("cipolla", cipolla.name)

        val arancia = parseIngredientLine("un'arancia biologica")
        assertEquals(1.0, arancia.amount!!, 0.01)
        assertEquals("arancia biologica", arancia.name)

        val aglio = parseIngredientLine("due spicchi d'aglio")
        assertEquals(2.0, aglio.amount!!, 0.01)
        assertEquals("spicchi", aglio.unit)
        assertEquals("aglio", aglio.name)

        val limone = parseIngredientLine("mezzo limone")
        assertEquals(0.5, limone.amount!!, 0.01)
        assertEquals("limone", limone.name)

        val sale = parseIngredientLine("un pizzico di sale")
        assertEquals(1.0, sale.amount!!, 0.01)
        assertEquals("pizzico", sale.unit)
        assertEquals("sale", sale.name)

        // Extended metric units: etti -> *100 g, litri -> l, grammi -> g
        val prosciutto = parseIngredientLine("2 etti di prosciutto")
        assertEquals(200.0, prosciutto.amount!!, 0.01)
        assertEquals("g", prosciutto.unit)
        assertEquals("prosciutto", prosciutto.name)

        val latte = parseIngredientLine("1 litro di latte")
        assertEquals(1.0, latte.amount!!, 0.01)
        assertEquals("l", latte.unit)
        assertEquals("latte", latte.name)

        val farina = parseIngredientLine("500 grammi di farina")
        assertEquals(500.0, farina.amount!!, 0.01)
        assertEquals("g", farina.unit)
        assertEquals("farina", farina.name)

        // Merges in shopping list with abbreviated g / ml
        val merged = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = prosciutto.name, amount = prosciutto.amount, unit = prosciutto.unit)),
            listOf(ShoppingItem(id = "2", name = "Prosciutto", amount = 150.0, unit = "g"))
        )
        assertEquals(1, merged.size)
        assertEquals(350.0, merged[0].amount!!, 0.01)
        assertEquals("g", merged[0].unit)

        // Non-quantity phrases must not false-match
        val unPo = parseIngredientLine("un po' di prezzemolo")
        assertNull(unPo.amount)
        val unire = parseIngredientLine("unire gli ingredienti")
        assertNull(unire.amount)
    }

    // --- Issue #149: AppHub ZIP restore enforces size/entry caps and validates recipes JSON before swap ---

    @Test
    fun restoreZipAtomically_rejectsOversizeZipAndTruncatedRecipesJsonWithoutTouchingLive() {
        val dataRoot = tempFolder.newFolder("apphub_guard_test")
        val filesDir = File(dataRoot, "files").apply { mkdirs() }
        val origRecipes = File(filesDir, "foglia_recipes.json").apply { writeText("""[{"id":"keep","title":"Intatta"}]""") }
        val allowed = setOf("files", "databases", "shared_prefs")

        // 1) Truncated / malformed foglia_recipes.json is rejected before touching live file
        val badJsonZip = File(tempFolder.root, "bad_json.zip")
        ZipOutputStream(FileOutputStream(badJsonZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write("""[{"id":"broken","title":"Troncata""".toByteArray())
            zos.closeEntry()
        }
        assertTrue(runCatching { AppHubBackupProvider.restoreZipAtomically(badJsonZip, dataRoot, allowed) }.isFailure)
        assertEquals("""[{"id":"keep","title":"Intatta"}]""", origRecipes.readText())

        // 2) Oversize uncompressed payload exceeds cap and is rejected cleanly
        val bigZip = File(tempFolder.root, "big.zip")
        ZipOutputStream(FileOutputStream(bigZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write("""[{"id":"r1","title":"OK"}]""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("files/photos/huge.jpg"))
            zos.write(ByteArray(4096) { 0x41 })
            zos.closeEntry()
        }
        val oversizeResult = runCatching {
            AppHubBackupProvider.restoreZipAtomically(
                stagingFile = bigZip,
                dataRoot = dataRoot,
                allowedRoots = allowed,
                maxTotalUncompressedBytes = 1024L
            )
        }
        assertTrue(oversizeResult.isFailure)
        assertEquals("""[{"id":"keep","title":"Intatta"}]""", origRecipes.readText())
    }

    // --- Issue #151: Dynamic launcher shortcut target resolution ---

    @Test
    fun resolveResumeCookShortcutTarget_tracksMostRecentActiveRecipeIncludingStepZero() {
        val r1 = Recipe(id = "r1", title = "Pasta", steps = listOf(RecipeStep("Passo 1"), RecipeStep("Passo 2")))
        val r2 = Recipe(id = "r2", title = "Risotto", steps = listOf(RecipeStep("Passo 1"), RecipeStep("Passo 2")))
        val rArch = Recipe(id = "r3", title = "Archiviata", archived = true, steps = listOf(RecipeStep("Passo 1")))

        // Prefers lastActiveRecipeId even at step 0
        val atZero = resolveResumeCookShortcutTarget(listOf(r1, r2), mapOf("r1" to 1), lastActiveRecipeId = "r2")
        assertEquals("r2" to 0, atZero?.let { it.first.id to it.second })

        // Archived lastActiveRecipeId falls back to other active recipe in cookStepMap
        val fallback = resolveResumeCookShortcutTarget(listOf(r1, rArch), mapOf("r1" to 1, "r3" to 1), lastActiveRecipeId = "r3")
        assertEquals("r1" to 1, fallback?.let { it.first.id to it.second })

        // Returns null when no active in-progress recipe exists
        assertNull(resolveResumeCookShortcutTarget(listOf(rArch), mapOf("r3" to 1), lastActiveRecipeId = "r3"))
    }

    // --- Issue #154: Multi-select with active filter preserves off-filter selection & counts hidden ---

    @Test
    fun toggleSelectAllFiltered_preservesOffFilterSelectionAndCountsHidden() {
        val current = setOf("primi_1", "primi_2")
        val dolciFiltered = setOf("dolci_1", "dolci_2")

        // Selecting all in Dolci adds them without discarding Primi selections
        val added = toggleSelectAllFiltered(current, dolciFiltered)
        assertEquals(setOf("primi_1", "primi_2", "dolci_1", "dolci_2"), added)
        assertEquals(2, computeHiddenSelectedCount(added, dolciFiltered))

        // Deselecting all in Dolci removes ONLY Dolci items, keeping Primi selections intact
        val removed = toggleSelectAllFiltered(added, dolciFiltered)
        assertEquals(setOf("primi_1", "primi_2"), removed)
        assertEquals(2, computeHiddenSelectedCount(removed, dolciFiltered))
    }

    // --- Issue #156: Shopping list merges singular/plural Italian ingredients without false positives ---

    @Test
    fun shoppingMergeAndPreselection_unifiesItalianSingularPluralWithoutFalsePositives() {
        // 1 Uovo + 2 Uova -> 3 Uova
        val eggs = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Uovo", amount = 1.0, unit = "")),
            listOf(ShoppingItem(id = "2", name = "Uova", amount = 2.0, unit = ""))
        )
        assertEquals(1, eggs.size)
        assertEquals(3.0, eggs[0].amount!!, 0.01)
        assertEquals("Uova", eggs[0].name)

        // Cipolla + Cipolle & Fungo + Funghi merge cleanly
        val onions = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Cipolla", amount = 1.0, unit = "")),
            listOf(ShoppingItem(id = "2", name = "Cipolle", amount = 2.0, unit = ""))
        )
        assertEquals(1, onions.size)
        assertEquals(3.0, onions[0].amount!!, 0.01)

        val mushrooms = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Fungo", amount = 100.0, unit = "g")),
            listOf(ShoppingItem(id = "2", name = "Funghi", amount = 200.0, unit = "g"))
        )
        assertEquals(1, mushrooms.size)
        assertEquals(300.0, mushrooms[0].amount!!, 0.01)

        // False-positive guard: Pepe and Peperone stay separate
        val pepeVsPeperone = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Pepe", amount = 5.0, unit = "g")),
            listOf(ShoppingItem(id = "2", name = "Peperone", amount = 1.0, unit = ""))
        )
        assertEquals(2, pepeVsPeperone.size)

        // Preselection & frequent suggestions recognize singular/plural as the same item
        val recipe = Recipe(id = "r1", title = "Frittata", ingredients = listOf(Ingredient(2.0, "", "Uova")))
        val (_, skipped) = computeAddToShoppingPreselection(
            recipe = recipe,
            checkedIndices = emptySet(),
            existingShoppingItems = listOf(ShoppingItem(id = "s1", name = "Uovo", amount = 1.0))
        )
        assertEquals(ShoppingPreselectSkipReason.ALREADY_IN_LIST, skipped[0])

        val freqHistory = listOf(ShoppingFrequentItem(name = "Limoni", count = 3))
        val freqSuggestions = suggestFrequentShoppingItems(
            history = freqHistory,
            activeShoppingItems = listOf(ShoppingItem(id = "s2", name = "Limone", checked = true))
        )
        assertTrue(freqSuggestions.isEmpty())
    }

    // --- Issue #157: Parser handles "Name: quantity [unit]" format ---

    @Test
    fun parseIngredientLine_handlesNameColonQuantityFormatWithoutBreakingPlainNumbersOrSubheaders() {
        val farina = parseIngredientLine("- Farina 00: 500 g")
        assertEquals(500.0, farina.amount!!, 0.01)
        assertEquals("g", farina.unit)
        assertEquals("Farina 00", farina.name)

        val uova = parseIngredientLine("- Uova: 3")
        assertEquals(3.0, uova.amount!!, 0.01)
        assertEquals("", uova.unit)
        assertEquals("Uova", uova.name)

        val latte = parseIngredientLine("Latte: 500 ml")
        assertEquals(500.0, latte.amount!!, 0.01)
        assertEquals("ml", latte.unit)
        assertEquals("Latte", latte.name)

        val sale = parseIngredientLine("- Sale: q.b.")
        assertNull(sale.amount)
        assertEquals("q.b.", sale.unit)
        assertEquals("Sale", sale.name)

        // Plain ingredient containing number without colon stays untouched
        val plainFarina = parseIngredientLine("Farina 00")
        assertNull(plainFarina.amount)
        assertEquals("Farina 00", plainFarina.name)

        // Subheader ending with colon is still recognized as subheader
        assertTrue(isIngredientSubheader("Per la crema:"))
    }

    // --- Issue #158: Quarantine & notification when prefs/shopping/timers are corrupted ---

    @Test
    fun readWithQuarantineFallback_healsFromValidBakAndQuarantinesCorruptPrimary() {
        val dir = tempFolder.newFolder("quarantine_test")

        // 1) Missing file -> normal default, no corruption flag
        val missing = File(dir, "missing.json")
        val missingRes = AtomicJsonStorage.readWithQuarantineFallback(
            target = missing,
            defaultValue = listOf("default"),
            decode = { json.decodeFromString<List<String>>(it) }
        )
        assertEquals(listOf("default"), missingRes.value)
        assertFalse(missingRes.recoveredFromBackup)
        assertFalse(missingRes.resetDueToCorruption)

        // 2) Corrupt primary + valid .bak -> recovers from .bak and heals primary
        val recoverable = File(dir, "prefs.json").apply { writeText("{CORRUPT") }
        val validBak = AtomicJsonStorage.backupFileFor(recoverable).apply { writeText("""["ok"]""") }
        val recoveredRes = AtomicJsonStorage.readWithQuarantineFallback(
            target = recoverable,
            defaultValue = emptyList<String>(),
            decode = { json.decodeFromString<List<String>>(it) }
        )
        assertEquals(listOf("ok"), recoveredRes.value)
        assertTrue(recoveredRes.recoveredFromBackup)
        assertFalse(recoveredRes.resetDueToCorruption)
        assertEquals("""["ok"]""", recoverable.readText())
        assertTrue(validBak.exists())

        // 3) Corrupt primary + corrupt .bak -> quarantines primary and reports resetDueToCorruption
        val unrecoverable = File(dir, "timers.json").apply { writeText("{BROKEN") }
        val corruptBak = AtomicJsonStorage.backupFileFor(unrecoverable).apply { writeText("{ALSO_BROKEN") }
        val corruptRes = AtomicJsonStorage.readWithQuarantineFallback(
            target = unrecoverable,
            defaultValue = emptyList<String>(),
            decode = { json.decodeFromString<List<String>>(it) },
            nowMs = 12345L
        )
        assertEquals(emptyList<String>(), corruptRes.value)
        assertTrue(corruptRes.resetDueToCorruption)
        assertFalse(unrecoverable.exists())
        assertTrue(File(dir, "timers.json.corrupt-12345").exists())
        assertFalse(corruptBak.exists())
        assertTrue(File(dir, "timers.json.bak.corrupt-12345").exists())

        // Subsequent launch sees no corrupt primary/.bak -> no repeated reset warning (#165)
        val secondLaunch = AtomicJsonStorage.readWithQuarantineFallback(
            target = unrecoverable,
            defaultValue = emptyList<String>(),
            decode = { json.decodeFromString<List<String>>(it) },
            nowMs = 12346L
        )
        assertFalse(secondLaunch.resetDueToCorruption)
        assertFalse(secondLaunch.recoveredFromBackup)
    }

    // --- Issue #159: Morphological stemming disambiguates pesce/pesca & grano/grana and merges -cia/-ce ---

    @Test
    fun stemming_separatesPescePescaAndGranoGranaWhileMergingCiaCePlurals() {
        // Pesce vs Pesche must stay separate in shopping list
        val pesceVsPesche = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Pesce", amount = 500.0, unit = "g")),
            listOf(ShoppingItem(id = "2", name = "Pesche", amount = 500.0, unit = "g"))
        )
        assertEquals(2, pesceVsPesche.size)

        // Grano vs Grana must stay separate
        val granoVsGrana = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Grano", amount = 500.0, unit = "g")),
            listOf(ShoppingItem(id = "2", name = "Grana", amount = 100.0, unit = "g"))
        )
        assertEquals(2, granoVsGrana.size)

        // Arancia/Arance, Focaccia/Focacce, Salsiccia/Salsicce merge cleanly
        val arance = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Arancia", amount = 1.0, unit = "")),
            listOf(ShoppingItem(id = "2", name = "Arance", amount = 2.0, unit = ""))
        )
        assertEquals(1, arance.size)
        assertEquals(3.0, arance[0].amount!!, 0.01)

        val focacce = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Focaccia", amount = 1.0, unit = "")),
            listOf(ShoppingItem(id = "2", name = "Focacce", amount = 2.0, unit = ""))
        )
        assertEquals(1, focacce.size)
        assertEquals(3.0, focacce[0].amount!!, 0.01)

        val salsicce = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = "Salsiccia", amount = 200.0, unit = "g")),
            listOf(ShoppingItem(id = "2", name = "Salsicce", amount = 300.0, unit = "g"))
        )
        assertEquals(1, salsicce.size)
        assertEquals(500.0, salsicce[0].amount!!, 0.01)

        // Tonight pantry query "pesca" must NOT match a "Pesce" recipe
        val fishRecipe = Recipe(id = "fish", title = "Filetto", ingredients = listOf(Ingredient(300.0, "g", "Pesce bianco")))
        assertTrue(suggestRecipesForTonight(listOf(fishRecipe), pantryQuery = "pesca").isEmpty())
    }

    // --- Issue #161: Header total time never double-counts parenthetical breakdown or Totale: ---

    @Test
    fun parseLLMRecipe_doesNotDoubleCountHeaderTimeWithParenthesesOrTotaleLabel() {
        val withParens = """
            # Torta di Mele
            Porzioni: 6 | Tempo: 45 min (15 min preparazione + 30 min cottura)
            ## Ingredienti
            - 300 g Mele
            ## Preparazione
            1. Mescola e inforna.
        """.trimIndent()
        assertEquals(45, parseLLMRecipe(withParens)!!.timeMin)

        val withTotaleInline = """
            # Risotto
            Totale: 45 min | Preparazione: 15 min | Cottura: 30 min
            ## Ingredienti
            - 300 g Riso
            ## Preparazione
            1. Cuoci il riso.
        """.trimIndent()
        assertEquals(45, parseLLMRecipe(withTotaleInline)!!.timeMin)

        val withTotaleSeparateLine = """
            # Brasato
            Preparazione: 15 min
            Cottura: 30 min
            Totale: 45 min
            ## Ingredienti
            - 500 g Manzo
            ## Preparazione
            1. Cuoci a fuoco lento.
        """.trimIndent()
        assertEquals(45, parseLLMRecipe(withTotaleSeparateLine)!!.timeMin)

        // Partial durations without total still sum correctly (15 + 30 = 45)
        val partialOnly = """
            # Pasta
            Preparazione: 15 min | Cottura: 30 min
            ## Ingredienti
            - 200 g Pasta
            ## Preparazione
            1. Cuoci.
        """.trimIndent()
        assertEquals(45, parseLLMRecipe(partialOnly)!!.timeMin)
    }

    // --- Issue #162: AppHub restore validates prefs/shopping/timers JSON before swap ---

    @Test
    fun restoreZipAtomically_validatesPrefsShoppingTimersAndHealsFromValidBak() {
        val dataRoot = tempFolder.newFolder("apphub_managed_json_test")
        val filesDir = File(dataRoot, "files").apply { mkdirs() }
        val liveRecipes = File(filesDir, "foglia_recipes.json").apply { writeText("""[{"id":"keep","title":"Intatta"}]""") }
        val livePrefs = File(filesDir, "foglia_prefs.json").apply { writeText("""{"libraryGridMode":true}""") }
        val allowed = setOf("files", "databases", "shared_prefs")

        // 1) Valid recipes + corrupt prefs (no .bak) -> rejected, live files untouched
        val corruptPrefsZip = File(tempFolder.root, "corrupt_prefs.zip")
        ZipOutputStream(FileOutputStream(corruptPrefsZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write("""[{"id":"r1","title":"OK"}]""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("files/foglia_prefs.json"))
            zos.write("""{"libraryGridMode": BROKEN""".toByteArray())
            zos.closeEntry()
        }
        val err = runCatching { AppHubBackupProvider.restoreZipAtomically(corruptPrefsZip, dataRoot, allowed) }.exceptionOrNull()
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("foglia_prefs.json"))
        assertEquals("""[{"id":"keep","title":"Intatta"}]""", liveRecipes.readText())
        assertEquals("""{"libraryGridMode":true}""", livePrefs.readText())

        // 2) Corrupt prefs primary + valid prefs .bak in archive -> heals staged primary and succeeds
        val healFromBakZip = File(tempFolder.root, "heal_prefs.zip")
        ZipOutputStream(FileOutputStream(healFromBakZip)).use { zos ->
            zos.putNextEntry(ZipEntry("files/foglia_recipes.json"))
            zos.write("""[{"id":"r2","title":"Ripristinata"}]""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("files/foglia_prefs.json"))
            zos.write("""{BROKEN""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("files/foglia_prefs.json.bak"))
            zos.write("""{"libraryGridMode":false}""".toByteArray())
            zos.closeEntry()
        }
        val restored = AppHubBackupProvider.restoreZipAtomically(healFromBakZip, dataRoot, allowed)
        assertEquals(3, restored)
        assertEquals("""{"libraryGridMode":false}""", livePrefs.readText())
    }

    // --- Issue #165: Quarantine pruning & AppHub exclusion of .corrupt-*/.tmp files ---

    @Test
    fun quarantinePruning_andAppHubExcludeFilter_handleCorruptAndTempFilesCleanly() {
        val dir = tempFolder.newFolder("prune_test")
        val target = File(dir, "foglia_prefs.json")
        (1..5).forEach { i ->
            File(dir, "foglia_prefs.json.corrupt-1000$i").writeText("bad")
        }
        val orphanTmp = File(dir, "foglia_prefs.json.abc.tmp").apply { writeText("tmp") }

        AtomicJsonStorage.pruneQuarantineAndOrphanTmp(target, maxQuarantineFiles = 3)
        val remaining = dir.listFiles()?.filter { it.name.startsWith("foglia_prefs.json.corrupt-") }.orEmpty()
        assertEquals(3, remaining.size)
        assertFalse(orphanTmp.exists())

        // AppHub export filter excludes .corrupt-* and *.tmp while keeping valid .bak
        assertTrue(AppHubBackupProvider.isExcludedBackupEntry("files/foglia_prefs.json.corrupt-123", "foglia_prefs.json.corrupt-123"))
        assertTrue(AppHubBackupProvider.isExcludedBackupEntry("files/foglia_prefs.json.abc.tmp", "foglia_prefs.json.abc.tmp"))
        assertFalse(AppHubBackupProvider.isExcludedBackupEntry("files/foglia_prefs.json.bak", "foglia_prefs.json.bak"))
    }

    // --- Issue #166: Library search matches Italian singular/plural while respecting #159 disambiguation ---

    @Test
    fun matchesRecipeSearch_matchesItalianSingularPluralAndRespectsDisambiguation() {
        val frittata = Recipe(
            id = "r1",
            title = "Frittata con Patata",
            tags = listOf("cipolla"),
            ingredients = listOf(Ingredient(1.0, "", "Uovo")),
            steps = listOf(RecipeStep("Taglia la zucchina a rondelle."))
        )
        assertTrue(matchesRecipeSearch(frittata, "uova"))
        assertTrue(matchesRecipeSearch(frittata, "patate"))
        assertTrue(matchesRecipeSearch(frittata, "cipolle"))
        assertTrue(matchesRecipeSearch(frittata, "zucchine"))
        // Partial prefix search continues to work
        assertTrue(matchesRecipeSearch(frittata, "fritt"))

        // #159 disambiguation respected in library search
        val fish = Recipe(id = "r2", title = "Filetto di Pesce", ingredients = listOf(Ingredient(200.0, "g", "Grano saraceno")))
        assertFalse(matchesRecipeSearch(fish, "pesca"))
        assertFalse(matchesRecipeSearch(fish, "grana"))
    }

    // --- Issue #168: Step timers recognize Italian word durations, days, overnight, and clamp natural timers ---

    @Test
    fun parseStepLine_recognizesWordDurationsDaysOvernightAndClampsNaturalTimer() {
        assertEquals(listOf(3600), parseStepLine("Lascia lievitare un'ora al caldo.", emptyList()).allDurationsSec)
        assertEquals(listOf(1800), parseStepLine("Fai riposare mezz'ora in frigo.", emptyList()).allDurationsSec)
        assertEquals(listOf(5400), parseStepLine("Lascia lievitare un'ora e mezza.", emptyList()).allDurationsSec)
        assertEquals(listOf(7200), parseStepLine("Cuoci per due ore a fuoco dolce.", emptyList()).allDurationsSec)
        assertEquals(listOf(86400), parseStepLine("Lascia maturare 1 giorno in frigo.", emptyList()).allDurationsSec)
        assertEquals(listOf(172800), parseStepLine("Riposo di 2 giorni in frigorifero.", emptyList()).allDurationsSec)
        assertEquals(listOf(8 * 3600), parseStepLine("Lascia marinare tutta la notte.", emptyList()).allDurationsSec)

        // Clamp natural single timer > 7 days to MAX_TIMER_DURATION_SEC
        assertEquals(listOf(MAX_TIMER_DURATION_SEC), parseStepLine("Stagiona per 200 ore.", emptyList()).allDurationsSec)

        // Non-temporal word quantities must NOT create timers
        assertTrue(parseStepLine("Sbatti due uova con tre cucchiai di latte.", emptyList()).allDurationsSec.isEmpty())
    }

    // --- Issue #172: Shared/PROCESS_TEXT truncation cap ---

    @Test
    fun truncateSharedImportText_capsOversizeInputAndPreservesNormalText() {
        val short = "Ricetta breve"
        val (same, wasShortTruncated) = truncateSharedImportText(short, maxChars = 100)
        assertEquals(short, same)
        assertFalse(wasShortTruncated)

        val huge = "a".repeat(150)
        val (capped, wasHugeTruncated) = truncateSharedImportText(huge, maxChars = 100)
        assertEquals(100, capped.length)
        assertTrue(wasHugeTruncated)
    }

    // --- Issue #174: "Name: qty" with trailing notes & bullet/bold metadata exclusion ---

    @Test
    fun parseIngredientAndLLMRecipe_handlesTrailingNotesAndBulletBoldMetadata() {
        val farina = parseIngredientLine("Farina: 500 g (setacciata)")
        assertEquals(500.0, farina.amount!!, 0.01)
        assertEquals("g", farina.unit)
        assertEquals("Farina (setacciata)", farina.name)

        val uova = parseIngredientLine("Uova: 3 medie")
        assertEquals(3.0, uova.amount!!, 0.01)
        assertEquals("", uova.unit)
        assertEquals("Uova medie", uova.name)

        val latte = parseIngredientLine("Latte: 500 ml, intero")
        assertEquals(500.0, latte.amount!!, 0.01)
        assertEquals("ml", latte.unit)
        assertEquals("Latte, intero", latte.name)

        val md = """
            # Torta Casalinga
            - **Porzioni:** 4
            - Tempo: 30 min
            - Difficoltà: facile

            ## Ingredienti
            - 300 g Farina
            - Calorie: 350 kcal

            ## Preparazione
            1. Mescola e cuoci.
        """.trimIndent()
        val parsed = parseLLMRecipe(md)!!
        assertEquals(4, parsed.baseServings)
        assertEquals(30, parsed.timeMin)
        assertEquals(listOf("Farina"), parsed.ingredients.map { it.name })
    }

    // --- Issue #175: Collective & fractional Italian word quantities ---

    @Test
    fun parseIngredientLine_parsesCollectiveAndFractionalWordQuantities() {
        val paio = parseIngredientLine("un paio di uova")
        assertEquals(2.0, paio.amount!!, 0.01)
        assertEquals("", paio.unit)
        assertEquals("uova", paio.name)

        val dozzina = parseIngredientLine("una dozzina di uova")
        assertEquals(12.0, dozzina.amount!!, 0.01)
        assertEquals("", dozzina.unit)
        assertEquals("uova", dozzina.name)

        val mezzaDozzina = parseIngredientLine("mezza dozzina di uova")
        assertEquals(6.0, mezzaDozzina.amount!!, 0.01)
        assertEquals("uova", mezzaDozzina.name)

        val manciata = parseIngredientLine("una manciata di prezzemolo")
        assertEquals(1.0, manciata.amount!!, 0.01)
        assertEquals("manciata", manciata.unit)
        assertEquals("prezzemolo", manciata.name)

        val quarto = parseIngredientLine("un quarto di limone")
        assertEquals(0.25, quarto.amount!!, 0.01)
        assertEquals("limone", quarto.name)

        // Merges with count eggs cleanly
        val mergedEggs = mergeShoppingItems(
            listOf(ShoppingItem(id = "1", name = dozzina.name, amount = dozzina.amount, unit = dozzina.unit)),
            listOf(ShoppingItem(id = "2", name = "Uovo", amount = 2.0, unit = ""))
        )
        assertEquals(1, mergedEggs.size)
        assertEquals(14.0, mergedEggs[0].amount!!, 0.01)
    }

    // --- Issue #176: Day-aware timer formatting & spoken TalkBack duration ---

    @Test
    fun durationFormatters_formatDaysCleanlyWhilePreservingSub24hFormats() {
        assertEquals("2g 00:00:00", formatClock(172_800))
        assertEquals("2g 03:05:00", formatClock(172_800 + 3 * 3600 + 5 * 60))
        assertEquals("02:00:00".drop(1), formatClock(7200)) // 2:00:00 unchanged
        assertEquals("05:30", formatClock(330))

        assertEquals("1 giorno", formatDurationShort(86_400))
        assertEquals("2 giorni", formatDurationShort(172_800))
        assertEquals("2g 3h", formatDurationShort(172_800 + 3 * 3600))
        assertEquals("2h", formatDurationShort(7200))

        assertEquals("2 giorni", formatDurationSpoken(172_800))
        assertEquals("1 giorno e 1 ora", formatDurationSpoken(86_400 + 3600))
        assertEquals("4 minuti e 32 secondi", formatDurationSpoken(272))
    }
}
