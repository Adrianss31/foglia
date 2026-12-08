package io.github.adrianss31.foglia.data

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
}
