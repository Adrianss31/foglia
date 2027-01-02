package io.github.adrianss31.foglia.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.adrianss31.foglia.MainActivity
import io.github.adrianss31.foglia.R
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.AtomicJsonStorage
import io.github.adrianss31.foglia.data.BackupImportMode
import io.github.adrianss31.foglia.data.FogliaRepository
import io.github.adrianss31.foglia.data.FogliaUserPrefs
import io.github.adrianss31.foglia.data.INITIAL_RECIPES
import io.github.adrianss31.foglia.data.LibrarySortOrder
import io.github.adrianss31.foglia.data.MAX_SERVINGS
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.ShoppingAisle
import io.github.adrianss31.foglia.data.ShoppingFrequentItem
import io.github.adrianss31.foglia.data.ShoppingItem
import io.github.adrianss31.foglia.data.computeAdjustedServings
import io.github.adrianss31.foglia.data.createRecipeCopy
import io.github.adrianss31.foglia.data.findReopenedCheckedShoppingItems
import io.github.adrianss31.foglia.data.formatDurationShort
import io.github.adrianss31.foglia.data.mergeBackupRecipes
import io.github.adrianss31.foglia.data.mergeShoppingItems
import io.github.adrianss31.foglia.data.normalizeAisleOverrideKey
import io.github.adrianss31.foglia.data.normalizeForSearch
import io.github.adrianss31.foglia.data.normalizeShoppingNameKey
import io.github.adrianss31.foglia.data.parseManualShoppingItem
import io.github.adrianss31.foglia.data.recordFrequentShoppingItem
import io.github.adrianss31.foglia.data.reinsertRecipeSurgically
import io.github.adrianss31.foglia.data.reinsertShoppingItemsSurgically
import io.github.adrianss31.foglia.data.remapCheckedIngredientsAfterEdit
import io.github.adrianss31.foglia.data.resolveResumeCookShortcutTarget
import io.github.adrianss31.foglia.data.restoreRecipeCookedStats
import io.github.adrianss31.foglia.data.toggleStepIngredientState
import io.github.adrianss31.foglia.data.truncateSharedImportText
import io.github.adrianss31.foglia.data.undoBackupImportSurgically
import io.github.adrianss31.foglia.data.updateShoppingItemInList
import io.github.adrianss31.foglia.data.updatedServingsAfterRecipeEdit
import io.github.adrianss31.foglia.timer.TimerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

data class SnackbarEvent(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val onDismissed: (() -> Unit)? = null,
    val urgent: Boolean = false
)

internal fun enqueueSnackbarEvent(
    queue: List<SnackbarEvent>,
    event: SnackbarEvent,
    maxQueueSize: Int = 3
): List<SnackbarEvent> {
    if (queue.isEmpty()) return listOf(event)
    val last = queue.last()
    if (last.message == event.message && last.actionLabel == event.actionLabel) {
        return queue
    }
    val head = queue.first()
    val pending = queue.drop(1).toMutableList()
    if (event.urgent) {
        // Urgent alerts jump ahead of queued informational messages while preserving any active/queued Undo
        pending.removeAll { !it.urgent && it.actionLabel == null }
        pending.add(0, event)
    } else {
        pending.add(event)
    }
    while (1 + pending.size > maxQueueSize && pending.isNotEmpty()) {
        val dropIdx = pending.indexOfFirst { !it.urgent && it.actionLabel == null }
            .takeIf { it >= 0 }
            ?: pending.indexOfFirst { !it.urgent }.takeIf { it >= 0 }
            ?: 0
        pending.removeAt(dropIdx)
    }
    return listOf(head) + pending
}

data class PendingBackupImport(
    val recipes: List<Recipe>,
    val invalidReasons: List<String> = emptyList()
)

data class TimerDeepLink(
    val id: Long = System.nanoTime(),
    val recipeId: String?,
    val stepIndex: Int?,
    val isCookSession: Boolean = false
)

class FogliaViewModel(application: Application) : AndroidViewModel(application) {

    private val appCtx = application.applicationContext
    private val repo = FogliaRepository(appCtx)

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    val timers: StateFlow<List<ActiveTimer>> = TimerManager.timers

    private val _servingsMap = MutableStateFlow<Map<String, Int>>(emptyMap())
    val servingsMap: StateFlow<Map<String, Int>> = _servingsMap.asStateFlow()

    private val _checkedIngs = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())
    val checkedIngs: StateFlow<Map<String, Set<Int>>> = _checkedIngs.asStateFlow()

    private val _checkedStepIngs = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val checkedStepIngs: StateFlow<Map<String, Set<String>>> = _checkedStepIngs.asStateFlow()

    private val _darkThemeOverride = MutableStateFlow<Boolean?>(null)
    val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

    private val _libraryGridMode = MutableStateFlow(false)
    val libraryGridMode: StateFlow<Boolean> = _libraryGridMode.asStateFlow()

    private val _librarySortOrder = MutableStateFlow(LibrarySortOrder.RECENT)
    val librarySortOrder: StateFlow<LibrarySortOrder> = _librarySortOrder.asStateFlow()

    private val _repeatExpiredTimerAlert = MutableStateFlow(true)
    val repeatExpiredTimerAlert: StateFlow<Boolean> = _repeatExpiredTimerAlert.asStateFlow()

    private val _shoppingAisleOverrides = MutableStateFlow<Map<String, ShoppingAisle>>(emptyMap())
    val shoppingAisleOverrides: StateFlow<Map<String, ShoppingAisle>> = _shoppingAisleOverrides.asStateFlow()

    private val _cookStepMap = MutableStateFlow<Map<String, Int>>(emptyMap())
    val cookStepMap: StateFlow<Map<String, Int>> = _cookStepMap.asStateFlow()

    private val _lastActiveCookRecipeId = MutableStateFlow<String?>(null)

    private val _ttsSpeechRate = MutableStateFlow(1.0f)
    val ttsSpeechRate: StateFlow<Float> = _ttsSpeechRate.asStateFlow()

    private val _frequentShoppingItems = MutableStateFlow<List<ShoppingFrequentItem>>(emptyList())
    val frequentShoppingItems: StateFlow<List<ShoppingFrequentItem>> = _frequentShoppingItems.asStateFlow()

    private val _notifPermissionRequested = MutableStateFlow(false)
    val notifPermissionRequested: StateFlow<Boolean> = _notifPermissionRequested.asStateFlow()

    private val _shoppingItems = MutableStateFlow<List<ShoppingItem>>(emptyList())
    val shoppingItems: StateFlow<List<ShoppingItem>> = _shoppingItems.asStateFlow()

    private val _incomingSharedText = MutableStateFlow<String?>(null)
    val incomingSharedText: StateFlow<String?> = _incomingSharedText.asStateFlow()

    private val _incomingShortcutAction = MutableStateFlow<String?>(null)
    val incomingShortcutAction: StateFlow<String?> = _incomingShortcutAction.asStateFlow()

    private val _incomingTimerDeepLink = MutableStateFlow<TimerDeepLink?>(null)
    val incomingTimerDeepLink: StateFlow<TimerDeepLink?> = _incomingTimerDeepLink.asStateFlow()

    private val _pendingBackupImport = MutableStateFlow<PendingBackupImport?>(null)
    val pendingBackupImport: StateFlow<PendingBackupImport?> = _pendingBackupImport.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    private val _recipesLoaded = MutableStateFlow(false)
    val recipesLoaded: StateFlow<Boolean> = _recipesLoaded.asStateFlow()

    private val _snackbarQueue = MutableStateFlow<List<SnackbarEvent>>(emptyList())
    val snackbarQueue: StateFlow<List<SnackbarEvent>> = _snackbarQueue.asStateFlow()

    private val _volumeStepEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val volumeStepEvents: SharedFlow<Int> = _volumeStepEvents.asSharedFlow()

    private val _isInPictureInPicture = MutableStateFlow(false)
    val isInPictureInPicture: StateFlow<Boolean> = _isInPictureInPicture.asStateFlow()

    fun setInPictureInPicture(inPip: Boolean) {
        _isInPictureInPicture.value = inPip
    }

    private val recipesSaveMutex = Mutex()
    private val shoppingSaveMutex = Mutex()
    private val prefsSaveMutex = Mutex()
    private val recipesWriteGen = AtomicLong(0L)
    private val shoppingWriteGen = AtomicLong(0L)
    private val prefsWriteGen = AtomicLong(0L)

    @Volatile
    var isCookModeActive: Boolean = false

    @Volatile
    var isTtsSpeaking: Boolean = false

    init {
        TimerManager.ensureInitialized(appCtx)
        // Load lightweight prefs & shopping list synchronously before UI is interactive so user
        // actions right after cold start can never overwrite persisted state with empty defaults.
        val prefsLoad = repo.loadPrefsWithStatusSync()
        val initialPrefs = prefsLoad.value
        _darkThemeOverride.value = initialPrefs.darkThemeOverride
        _servingsMap.value = initialPrefs.servingsMap
        _checkedIngs.value = initialPrefs.checkedIngs
        _checkedStepIngs.value = initialPrefs.checkedStepIngs
        _libraryGridMode.value = initialPrefs.libraryGridMode
        _librarySortOrder.value = initialPrefs.librarySortOrder
        _repeatExpiredTimerAlert.value = initialPrefs.repeatExpiredTimerAlert
        _shoppingAisleOverrides.value = initialPrefs.shoppingAisleOverrides
        _cookStepMap.value = initialPrefs.cookStepMap
        _lastActiveCookRecipeId.value = initialPrefs.lastActiveCookRecipeId
        _ttsSpeechRate.value = initialPrefs.ttsSpeechRate.coerceIn(0.5f, 2.0f)
        _frequentShoppingItems.value = initialPrefs.frequentShoppingItems
        _notifPermissionRequested.value = initialPrefs.notifPermissionRequested
        val shoppingLoad = repo.loadShoppingListWithStatusSync()
        _shoppingItems.value = shoppingLoad.value

        val corruptedParts = buildList {
            if (prefsLoad.resetDueToCorruption) add("preferenze")
            if (shoppingLoad.resetDueToCorruption) add("lista spesa")
            if (TimerManager.lastInitResetDueToCorruption) add("timer")
        }
        if (corruptedParts.isNotEmpty()) {
            showSnackbar("Dati danneggiati (${corruptedParts.joinToString(", ")}): ripristinati ai valori predefiniti")
        }
        val recoveredParts = buildList {
            if (prefsLoad.recoveredFromBackup) add("preferenze")
            if (shoppingLoad.recoveredFromBackup) add("lista spesa")
            if (TimerManager.lastInitRecoveredFromBackup) add("timer")
        }
        if (recoveredParts.isNotEmpty()) {
            showSnackbar("Dati recuperati dalla copia di sicurezza (${recoveredParts.joinToString(", ")}): verifica eventuali modifiche recenti")
        }

        viewModelScope.launch {
            val result = repo.loadRecipes()
            _recipes.value = result.recipes
            _storageError.value = result.loadError
            _recipesLoaded.value = true
            syncResumeCookShortcut()
            if (result.recoveredFromBackup) {
                showSnackbar("Libreria recuperata dalla copia di sicurezza (.bak): verifica eventuali modifiche recenti")
            }
            if (result.loadError == null) {
                val activeRefs = result.recipes.mapNotNull { it.photo }.toSet()
                launch { repo.cleanupOrphanPhotos(activeRefs) }
            }
            result.recipes
                .mapNotNull { it.photo }
                .take(8)
                .forEach { ref ->
                    launch { FogliaRepository.loadPhotoBitmap(appCtx, ref, 220) }
                }
        }
        viewModelScope.launch {
            TimerManager.expiredEvents.collect { finished ->
                showSnackbar("Timer scaduto: ${finished.label}", urgent = true)
            }
        }
    }

    private fun persistPrefs() {
        val gen = prefsWriteGen.incrementAndGet()
        val snapshot = FogliaUserPrefs(
            darkThemeOverride = _darkThemeOverride.value,
            servingsMap = _servingsMap.value,
            checkedIngs = _checkedIngs.value,
            checkedStepIngs = _checkedStepIngs.value,
            libraryGridMode = _libraryGridMode.value,
            librarySortOrder = _librarySortOrder.value,
            repeatExpiredTimerAlert = _repeatExpiredTimerAlert.value,
            shoppingAisleOverrides = _shoppingAisleOverrides.value,
            cookStepMap = _cookStepMap.value,
            lastActiveCookRecipeId = _lastActiveCookRecipeId.value,
            ttsSpeechRate = _ttsSpeechRate.value,
            frequentShoppingItems = _frequentShoppingItems.value,
            notifPermissionRequested = _notifPermissionRequested.value
        )
        viewModelScope.launch {
            prefsSaveMutex.withLock {
                if (gen < prefsWriteGen.get()) return@withLock
                repo.savePrefs(snapshot).onFailure {
                    showSnackbar("Errore nel salvataggio delle preferenze")
                }
            }
        }
    }

    private fun persistRecipes(updated: List<Recipe>, onSaved: (() -> Unit)? = null) {
        val previous = _recipes.value
        val gen = recipesWriteGen.incrementAndGet()
        _recipes.value = updated
        syncResumeCookShortcut()
        viewModelScope.launch {
            recipesSaveMutex.withLock {
                // Always persist the latest snapshot if a newer edit arrived while waiting
                val toWrite = if (gen == recipesWriteGen.get()) updated else _recipes.value
                repo.saveRecipes(toWrite)
                    .onSuccess { onSaved?.invoke() }
                    .onFailure {
                        // Only roll back if no newer edit has superseded this one
                        if (gen == recipesWriteGen.get()) {
                            _recipes.value = previous
                            syncResumeCookShortcut()
                        }
                        showSnackbar("Errore nel salvataggio: modifiche non salvate")
                    }
            }
        }
    }

    private fun persistShopping(updated: List<ShoppingItem>, onSaved: (() -> Unit)? = null) {
        val previous = _shoppingItems.value
        val gen = shoppingWriteGen.incrementAndGet()
        _shoppingItems.value = updated
        viewModelScope.launch {
            shoppingSaveMutex.withLock {
                val toWrite = if (gen == shoppingWriteGen.get()) updated else _shoppingItems.value
                repo.saveShoppingList(toWrite)
                    .onSuccess { onSaved?.invoke() }
                    .onFailure {
                        if (gen == shoppingWriteGen.get()) {
                            _shoppingItems.value = previous
                        }
                        showSnackbar("Errore nel salvataggio della lista spesa")
                    }
            }
        }
    }

    fun showSnackbar(
        msg: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        onDismissed: (() -> Unit)? = null,
        urgent: Boolean = false
    ) {
        val event = SnackbarEvent(
            message = msg,
            actionLabel = actionLabel,
            onAction = onAction,
            onDismissed = onDismissed,
            urgent = urgent
        )
        _snackbarQueue.update { enqueueSnackbarEvent(it, event) }
    }

    fun consumeSnackbar(id: Long) {
        _snackbarQueue.update { list -> list.filterNot { it.id == id } }
    }

    fun onSharedTextReceived(text: String) {
        if (text.isNotBlank()) {
            val (bounded, truncated) = truncateSharedImportText(text)
            _incomingSharedText.value = bounded
            if (truncated) {
                showSnackbar("Testo molto lungo: importati i primi 32.000 caratteri")
            }
        }
    }

    fun consumeSharedText() {
        _incomingSharedText.value = null
    }

    fun onShortcutActionReceived(action: String) {
        _incomingShortcutAction.value = action
    }

    fun consumeShortcutAction() {
        _incomingShortcutAction.value = null
    }

    fun onTimerDeepLinkReceived(recipeId: String?, stepIndex: Int?) {
        TimerManager.dismissAllAlerts(appCtx)
        _incomingTimerDeepLink.value = TimerDeepLink(recipeId = recipeId, stepIndex = stepIndex)
    }

    fun onCookSessionDeepLinkReceived(recipeId: String?, stepIndex: Int?) {
        _incomingTimerDeepLink.value = TimerDeepLink(
            recipeId = recipeId,
            stepIndex = stepIndex,
            isCookSession = true
        )
    }

    private fun syncResumeCookShortcut() {
        val target = resolveResumeCookShortcutTarget(
            recipes = _recipes.value,
            cookStepMap = _cookStepMap.value,
            lastActiveRecipeId = _lastActiveCookRecipeId.value
        )
        runCatching {
            if (target == null) {
                ShortcutManagerCompat.removeDynamicShortcuts(appCtx, listOf(SHORTCUT_ID_RESUME_COOK))
            } else {
                val (recipe, stepIdx) = target
                val stepNum = stepIdx + 1
                val shortTitle = if (recipe.title.length > 18) recipe.title.take(17).trimEnd() + "…" else recipe.title
                val intent = Intent(appCtx, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_OPEN_COOK_SESSION
                    putExtra(MainActivity.EXTRA_RECIPE_ID, recipe.id)
                    putExtra(MainActivity.EXTRA_STEP_INDEX, stepIdx)
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val shortcut = ShortcutInfoCompat.Builder(appCtx, SHORTCUT_ID_RESUME_COOK)
                    .setShortLabel("Riprendi: $shortTitle")
                    .setLongLabel("Riprendi: ${recipe.title} · Passo $stepNum")
                    .setIcon(IconCompat.createWithResource(appCtx, R.mipmap.ic_launcher))
                    .setIntent(intent)
                    .build()
                ShortcutManagerCompat.pushDynamicShortcut(appCtx, shortcut)
            }
        }
    }

    fun consumeTimerDeepLink() {
        _incomingTimerDeepLink.value = null
    }

    fun toggleRepeatExpiredTimerAlert() {
        val next = !_repeatExpiredTimerAlert.value
        _repeatExpiredTimerAlert.value = next
        persistPrefs()
        showSnackbar(if (next) "Avviso timer ripetuto attivo" else "Avviso timer singolo attivo")
    }

    fun resetToSampleRecipes() {
        _storageError.value = null
        persistRecipes(INITIAL_RECIPES) {
            showSnackbar("Ricette di esempio caricate")
        }
    }

    fun emitVolumeStepDelta(delta: Int) {
        _volumeStepEvents.tryEmit(delta)
    }

    fun toggleDarkTheme(currentDark: Boolean) {
        _darkThemeOverride.value = !currentDark
        persistPrefs()
    }

    fun toggleLibraryGridMode() {
        _libraryGridMode.update { !it }
        persistPrefs()
    }

    fun setLibrarySortOrder(order: LibrarySortOrder) {
        _librarySortOrder.value = order
        persistPrefs()
    }

    fun setTtsSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        if (_ttsSpeechRate.value == clamped) return
        _ttsSpeechRate.value = clamped
        persistPrefs()
    }

    fun markNotifPermissionRequested() {
        if (_notifPermissionRequested.value) return
        _notifPermissionRequested.value = true
        persistPrefs()
    }

    fun batchSetArchived(ids: Set<String>, archived: Boolean) {
        if (ids.isEmpty()) return
        val previous = _recipes.value
        val affected = previous.filter { it.id in ids && it.archived != archived }
        if (affected.isEmpty()) return
        val affectedIds = affected.mapTo(HashSet()) { it.id }
        val next = previous.map { r -> if (r.id in affectedIds) r.copy(archived = archived) else r }
        persistRecipes(next) {
            syncResumeCookShortcut()
            val count = affectedIds.size
            val msg = if (archived) {
                if (count == 1) "1 ricetta archiviata" else "$count ricette archiviate"
            } else {
                if (count == 1) "1 ricetta ripristinata" else "$count ricette ripristinate"
            }
            showSnackbar(
                msg = msg,
                actionLabel = "Annulla",
                onAction = {
                    val reverted = _recipes.value.map { r ->
                        if (r.id in affectedIds) r.copy(archived = !archived) else r
                    }
                    persistRecipes(reverted)
                }
            )
        }
    }

    fun batchSetFavorite(ids: Set<String>, favorite: Boolean) {
        if (ids.isEmpty()) return
        val previous = _recipes.value
        val affected = previous.filter { it.id in ids && it.favorite != favorite }
        if (affected.isEmpty()) return
        val affectedIds = affected.mapTo(HashSet()) { it.id }
        val next = previous.map { r -> if (r.id in affectedIds) r.copy(favorite = favorite) else r }
        persistRecipes(next) {
            syncResumeCookShortcut()
            val count = affectedIds.size
            val msg = if (favorite) {
                if (count == 1) "1 ricetta aggiunta alle preferite" else "$count ricette aggiunte alle preferite"
            } else {
                if (count == 1) "1 ricetta rimossa dalle preferite" else "$count ricette rimosse dalle preferite"
            }
            showSnackbar(
                msg = msg,
                actionLabel = "Annulla",
                onAction = {
                    val reverted = _recipes.value.map { r ->
                        if (r.id in affectedIds) r.copy(favorite = !favorite) else r
                    }
                    persistRecipes(reverted)
                }
            )
        }
    }

    fun batchAddToShopping(ids: Set<String>) {
        if (ids.isEmpty()) return
        val targets = _recipes.value.filter { it.id in ids }
        if (targets.isEmpty()) return
        val now = System.currentTimeMillis()
        val incoming = mutableListOf<ShoppingItem>()
        var seq = 0
        for (recipe in targets) {
            val servings = _servingsMap.value[recipe.id] ?: recipe.baseServings
            val factor = servings.toDouble() / recipe.baseServings.coerceAtLeast(1)
            recipe.ingredients.forEach { ing ->
                incoming += ShoppingItem(
                    id = "shop_${now}_${seq++}_${(100..999).random()}",
                    name = ing.name,
                    amount = ing.amount?.let { it * factor },
                    maxAmount = ing.maxAmount?.let { it * factor },
                    unit = ing.unit,
                    checked = false,
                    recipeTitle = recipe.title
                )
            }
        }
        if (incoming.isEmpty()) return
        val previous = _shoppingItems.value
        val merged = mergeShoppingItems(previous, incoming)
        val reopened = findReopenedCheckedShoppingItems(previous, merged)
        persistShopping(merged) {
            val baseMsg = if (targets.size == 1) {
                "Ingredienti di 1 ricetta aggiunti alla spesa"
            } else {
                "Ingredienti di ${targets.size} ricette aggiunti alla spesa"
            }
            val msg = if (reopened.isNotEmpty()) {
                val preview = reopened.take(2).joinToString(", ")
                val extra = if (reopened.size > 2) " (+${reopened.size - 2})" else ""
                "$baseMsg · ricontrolla nel carrello: $preview$extra"
            } else {
                baseMsg
            }
            showSnackbar(
                msg = msg,
                actionLabel = "Annulla",
                onAction = { persistShopping(previous) }
            )
        }
    }

    fun batchDeleteRecipes(ids: Set<String>) {
        if (ids.isEmpty()) return
        val previousList = _recipes.value
        val removedWithIndex = previousList.mapIndexedNotNull { idx, r ->
            if (r.id in ids) idx to r else null
        }
        if (removedWithIndex.isEmpty()) return
        val removedIds = removedWithIndex.mapTo(HashSet()) { it.second.id }
        val prevServings = _servingsMap.value.filterKeys { it in removedIds }
        val prevChecked = _checkedIngs.value.filterKeys { it in removedIds }
        val prevCheckedSteps = _checkedStepIngs.value.filterKeys { it in removedIds }
        val prevCookSteps = _cookStepMap.value.filterKeys { it in removedIds }

        persistRecipes(previousList.filterNot { it.id in removedIds })
        _servingsMap.update { it - removedIds }
        _checkedIngs.update { it - removedIds }
        _checkedStepIngs.update { it - removedIds }
        _cookStepMap.update { it - removedIds }
        if (_lastActiveCookRecipeId.value in removedIds) {
            _lastActiveCookRecipeId.value = null
        }
        persistPrefs()
        syncResumeCookShortcut()

        val count = removedIds.size
        val msg = if (count == 1) "Eliminata: ${removedWithIndex.first().second.title}" else "Eliminate $count ricette"
        showSnackbar(
            msg = msg,
            actionLabel = "Annulla",
            onAction = {
                var restored = _recipes.value
                for ((origIdx, recipe) in removedWithIndex) {
                    restored = reinsertRecipeSurgically(restored, recipe, origIdx)
                }
                persistRecipes(restored)
                if (prevServings.isNotEmpty()) _servingsMap.update { it + prevServings }
                if (prevChecked.isNotEmpty()) _checkedIngs.update { it + prevChecked }
                if (prevCheckedSteps.isNotEmpty()) _checkedStepIngs.update { it + prevCheckedSteps }
                if (prevCookSteps.isNotEmpty()) _cookStepMap.update { it + prevCookSteps }
                persistPrefs()
            },
            onDismissed = {
                val activeRefs = _recipes.value.mapNotNull { it.photo }.toSet()
                val candidatePhotos = removedWithIndex.mapNotNull { it.second.photo }.distinct()
                if (candidatePhotos.isNotEmpty()) {
                    viewModelScope.launch {
                        candidatePhotos.forEach { photo ->
                            repo.deleteManagedPhotoIfUnused(photo, activeRefs)
                        }
                    }
                }
            }
        )
    }

    fun addRecipe(recipe: Recipe) {
        val withTimestamp = if (recipe.createdAt == 0L) recipe.copy(createdAt = System.currentTimeMillis()) else recipe
        persistRecipes(listOf(withTimestamp) + _recipes.value) {
            showSnackbar("Salvata: ${withTimestamp.title}")
        }
    }

    fun updateRecipe(updated: Recipe) {
        val previous = _recipes.value.firstOrNull { it.id == updated.id }
        val next = _recipes.value.map { if (it.id == updated.id) updated else it }
        persistRecipes(next) {
            var prefsChanged = false
            val nextServings = updatedServingsAfterRecipeEdit(_servingsMap.value, previous, updated)
            if (nextServings != _servingsMap.value) {
                _servingsMap.value = nextServings
                prefsChanged = true
            }
            val currentChecked = _checkedIngs.value[updated.id]
            if (previous != null && currentChecked != null) {
                val remapped = remapCheckedIngredientsAfterEdit(previous.ingredients, updated.ingredients, currentChecked)
                if (remapped != currentChecked) {
                    _checkedIngs.update { map ->
                        if (remapped.isEmpty()) map - updated.id else map + (updated.id to remapped)
                    }
                    prefsChanged = true
                }
            }
            if (prefsChanged) {
                persistPrefs()
            }
            syncResumeCookShortcut()
            showSnackbar("Ricetta aggiornata")
        }
    }

    fun deleteRecipe(recipeId: String) {
        val previousList = _recipes.value
        val originalIdx = previousList.indexOfFirst { it.id == recipeId }
        if (originalIdx < 0) return
        val target = previousList[originalIdx]
        val prevServings = _servingsMap.value[recipeId]
        val prevChecked = _checkedIngs.value[recipeId]

        persistRecipes(previousList.filterNot { it.id == recipeId })
        _servingsMap.update { it - recipeId }
        _checkedIngs.update { it - recipeId }
        if (_lastActiveCookRecipeId.value == recipeId) {
            _lastActiveCookRecipeId.value = null
        }
        persistPrefs()
        syncResumeCookShortcut()

        showSnackbar(
            msg = "Eliminata: ${target.title}",
            actionLabel = "Annulla",
            onAction = {
                persistRecipes(reinsertRecipeSurgically(_recipes.value, target, originalIdx))
                if (prevServings != null) _servingsMap.update { it + (recipeId to prevServings) }
                if (prevChecked != null) _checkedIngs.update { it + (recipeId to prevChecked) }
                persistPrefs()
            },
            onDismissed = {
                val activeRefs = _recipes.value.mapNotNull { it.photo }.toSet()
                viewModelScope.launch {
                    repo.deleteManagedPhotoIfUnused(target.photo, activeRefs)
                }
            }
        )
    }

    fun duplicateRecipe(recipeId: String): Recipe? {
        val original = _recipes.value.firstOrNull { it.id == recipeId } ?: return null
        return duplicateRecipeDraft(original)
    }

    fun duplicateRecipeDraft(draft: Recipe): Recipe {
        val copy = createRecipeCopy(draft)
        persistRecipes(listOf(copy) + _recipes.value)
        showSnackbar("Duplicata: ${copy.title}")
        return copy
    }

    fun markRecipeCooked(recipeId: String) {
        val now = System.currentTimeMillis()
        val next = _recipes.value.map { r ->
            if (r.id == recipeId) {
                r.copy(lastCookedAt = now, cookedCount = r.cookedCount + 1)
            } else r
        }
        persistRecipes(next)
    }

    fun markRecipeCookedWithUndo(recipeId: String) {
        val prevRecipe = _recipes.value.firstOrNull { it.id == recipeId } ?: return
        val prevLastCookedAt = prevRecipe.lastCookedAt
        val prevCookedCount = prevRecipe.cookedCount
        val newCount = prevCookedCount + 1
        markRecipeCooked(recipeId)
        showSnackbar(
            msg = "Segnata come cucinata (${newCount}×)",
            actionLabel = "Annulla",
            onAction = {
                persistRecipes(
                    restoreRecipeCookedStats(
                        recipes = _recipes.value,
                        recipeId = recipeId,
                        previousLastCookedAt = prevLastCookedAt,
                        previousCookedCount = prevCookedCount
                    )
                )
            }
        )
    }

    fun toggleArchived(recipeId: String) {
        val target = _recipes.value.firstOrNull { it.id == recipeId } ?: return
        val nowArchived = !target.archived
        val next = _recipes.value.map { r ->
            if (r.id == recipeId) r.copy(archived = nowArchived) else r
        }
        persistRecipes(next) {
            syncResumeCookShortcut()
            val msg = if (nowArchived) "Archiviata: ${target.title}" else "Ripristinata in libreria: ${target.title}"
            showSnackbar(
                msg = msg,
                actionLabel = "Annulla",
                onAction = {
                    val reverted = _recipes.value.map { r ->
                        if (r.id == recipeId) r.copy(archived = !nowArchived) else r
                    }
                    persistRecipes(reverted)
                }
            )
        }
    }

    fun completeRecipeCooking(recipeId: String) {
        val prevRecipe = _recipes.value.firstOrNull { it.id == recipeId }
        val prevLastCookedAt = prevRecipe?.lastCookedAt
        val prevCookedCount = prevRecipe?.cookedCount ?: 0
        val prevServings = _servingsMap.value[recipeId]
        val prevChecked = _checkedIngs.value[recipeId]
        val prevCheckedSteps = _checkedStepIngs.value[recipeId]
        val prevCookStep = _cookStepMap.value[recipeId]
        val prevLastActiveCookId = _lastActiveCookRecipeId.value

        markRecipeCooked(recipeId)

        val hadProgress = prevServings != null || !prevChecked.isNullOrEmpty() || !prevCheckedSteps.isNullOrEmpty() || prevCookStep != null || prevLastActiveCookId == recipeId
        if (hadProgress) {
            _servingsMap.update { it - recipeId }
            _checkedIngs.update { it - recipeId }
            _checkedStepIngs.update { it - recipeId }
            _cookStepMap.update { it - recipeId }
            if (_lastActiveCookRecipeId.value == recipeId) {
                _lastActiveCookRecipeId.value = null
            }
            persistPrefs()
        }
        syncResumeCookShortcut()
        val msg = if (prevServings != null || !prevChecked.isNullOrEmpty() || !prevCheckedSteps.isNullOrEmpty()) {
            "Ricetta completata — spunte e porzioni azzerate"
        } else {
            "Ricetta completata — buon appetito!"
        }
        showSnackbar(
            msg = msg,
            actionLabel = "Annulla",
            onAction = {
                persistRecipes(
                    restoreRecipeCookedStats(
                        recipes = _recipes.value,
                        recipeId = recipeId,
                        previousLastCookedAt = prevLastCookedAt,
                        previousCookedCount = prevCookedCount
                    )
                )
                if (hadProgress) {
                    if (prevServings != null) _servingsMap.update { it + (recipeId to prevServings) }
                    if (prevChecked != null) _checkedIngs.update { it + (recipeId to prevChecked) }
                    if (prevCheckedSteps != null) _checkedStepIngs.update { it + (recipeId to prevCheckedSteps) }
                    if (prevCookStep != null) _cookStepMap.update { it + (recipeId to prevCookStep) }
                    if (prevLastActiveCookId == recipeId) _lastActiveCookRecipeId.value = recipeId
                    persistPrefs()
                    syncResumeCookShortcut()
                }
            }
        )
    }

    fun updateCookStep(recipeId: String, stepIndex: Int) {
        val safeStep = stepIndex.coerceAtLeast(0)
        val currentStep = _cookStepMap.value[recipeId]
        val currentLast = _lastActiveCookRecipeId.value
        val nextMapValue = if (safeStep > 0) safeStep else null
        if (currentStep == nextMapValue && currentLast == recipeId) return
        _cookStepMap.update { map ->
            if (nextMapValue == null) map - recipeId else map + (recipeId to nextMapValue)
        }
        _lastActiveCookRecipeId.value = recipeId
        persistPrefs()
        syncResumeCookShortcut()
    }

    fun toggleFavorite(recipeId: String) {
        var nowFav = false
        val next = _recipes.value.map {
            if (it.id == recipeId) {
                nowFav = !it.favorite
                it.copy(favorite = nowFav)
            } else it
        }
        persistRecipes(next)
        showSnackbar(if (nowFav) "Aggiunta alle preferite" else "Rimossa dalle preferite")
    }

    fun updateRecipeNote(recipeId: String, note: String) {
        val clean = note.trim()
        val next = _recipes.value.map {
            if (it.id == recipeId) it.copy(note = clean) else it
        }
        persistRecipes(next)
        showSnackbar(if (clean.isNotEmpty()) "Nota salvata" else "Nota rimossa")
    }

    fun updateStepNote(recipeId: String, stepIndex: Int, note: String) {
        val clean = note.trim()
        val next = _recipes.value.map { r ->
            if (r.id == recipeId && stepIndex in r.steps.indices) {
                val updatedSteps = r.steps.mapIndexed { i, st ->
                    if (i == stepIndex) st.copy(note = clean) else st
                }
                r.copy(steps = updatedSteps)
            } else r
        }
        persistRecipes(next)
        showSnackbar(if (clean.isNotEmpty()) "Nota passo salvata" else "Nota passo rimossa")
    }

    fun updatePhotoFromUri(recipeId: String, uri: Uri) {
        viewModelScope.launch {
            val savedPath = repo.copyPhotoToInternal(uri)
            if (savedPath != null) {
                val oldPhoto = _recipes.value.firstOrNull { it.id == recipeId }?.photo
                val next = _recipes.value.map {
                    if (it.id == recipeId) it.copy(photo = savedPath) else it
                }
                persistRecipes(next) {
                    val activeRefs = _recipes.value.mapNotNull { it.photo }.toSet()
                    viewModelScope.launch {
                        repo.deleteManagedPhotoIfUnused(oldPhoto, activeRefs)
                    }
                    showSnackbar("Foto aggiornata")
                }
            } else {
                showSnackbar("Impossibile caricare la foto")
            }
        }
    }

    fun removePhoto(recipeId: String) {
        val oldPhoto = _recipes.value.firstOrNull { it.id == recipeId }?.photo ?: return
        val next = _recipes.value.map {
            if (it.id == recipeId) it.copy(photo = null) else it
        }
        persistRecipes(next) {
            showSnackbar(
                msg = "Foto rimossa",
                actionLabel = "Annulla",
                onAction = {
                    val restored = _recipes.value.map {
                        if (it.id == recipeId && it.photo == null) it.copy(photo = oldPhoto) else it
                    }
                    persistRecipes(restored)
                },
                onDismissed = {
                    val activeRefs = _recipes.value.mapNotNull { it.photo }.toSet()
                    viewModelScope.launch {
                        repo.deleteManagedPhotoIfUnused(oldPhoto, activeRefs)
                    }
                }
            )
        }
    }

    fun adjustServings(recipe: Recipe, delta: Int) {
        val current = _servingsMap.value[recipe.id] ?: recipe.baseServings
        val next = computeAdjustedServings(current, delta)
        _servingsMap.update { it + (recipe.id to next) }
        persistPrefs()
    }

    fun setServings(recipe: Recipe, targetServings: Int) {
        val next = targetServings.coerceIn(1, MAX_SERVINGS)
        _servingsMap.update { it + (recipe.id to next) }
        persistPrefs()
    }

    fun toggleIngredientChecked(recipeId: String, index: Int) {
        _checkedIngs.update { map ->
            val current = map[recipeId] ?: emptySet()
            val updated = if (index in current) current - index else current + index
            map + (recipeId to updated)
        }
        _checkedStepIngs.update { map ->
            val currentSteps = map[recipeId] ?: return@update map
            val cleaned = currentSteps.filterNot { it.endsWith(":$index") }.toSet()
            if (cleaned.isEmpty()) map - recipeId else map + (recipeId to cleaned)
        }
        persistPrefs()
    }

    fun toggleStepIngredientChecked(recipe: Recipe, stepIndex: Int, ingIndex: Int) {
        val currentGlobal = _checkedIngs.value[recipe.id] ?: emptySet()
        val currentSteps = _checkedStepIngs.value[recipe.id] ?: emptySet()
        val (nextGlobal, nextSteps) = toggleStepIngredientState(
            recipe = recipe,
            stepIndex = stepIndex,
            ingIndex = ingIndex,
            globalChecked = currentGlobal,
            stepChecked = currentSteps
        )
        _checkedIngs.update { map ->
            if (nextGlobal.isEmpty()) map - recipe.id else map + (recipe.id to nextGlobal)
        }
        _checkedStepIngs.update { map ->
            if (nextSteps.isEmpty()) map - recipe.id else map + (recipe.id to nextSteps)
        }
        persistPrefs()
    }

    fun resetRecipeProgress(recipeId: String) {
        _servingsMap.update { it - recipeId }
        _checkedIngs.update { it - recipeId }
        _checkedStepIngs.update { it - recipeId }
        _cookStepMap.update { it - recipeId }
        if (_lastActiveCookRecipeId.value == recipeId) {
            _lastActiveCookRecipeId.value = null
        }
        persistPrefs()
        syncResumeCookShortcut()
        showSnackbar("Porzioni e spunte ripristinate")
    }

    // Shopping list
    fun setShoppingAisleOverride(itemName: String, aisle: ShoppingAisle?) {
        val key = normalizeAisleOverrideKey(itemName)
        if (key.isEmpty()) return
        _shoppingAisleOverrides.update { current ->
            if (aisle == null) current - key else current + (key to aisle)
        }
        persistPrefs()
        if (aisle != null) {
            showSnackbar("Corsia per \"$itemName\": ${aisle.label}")
        } else {
            showSnackbar("Corsia automatica ripristinata per \"$itemName\"")
        }
    }

    fun addRecipeIngredientsToShopping(recipe: Recipe, selectedIndices: Set<Int>, currentServings: Int) {
        if (selectedIndices.isEmpty()) return
        val factor = currentServings.toDouble() / recipe.baseServings.coerceAtLeast(1)
        val now = System.currentTimeMillis()
        val incoming = selectedIndices.sorted().mapIndexedNotNull { i, idx ->
            val ing = recipe.ingredients.getOrNull(idx) ?: return@mapIndexedNotNull null
            ShoppingItem(
                id = "shop_${now}_${i}_${(100..999).random()}",
                name = ing.name,
                amount = ing.amount?.let { it * factor },
                maxAmount = ing.maxAmount?.let { it * factor },
                unit = ing.unit,
                checked = false,
                recipeTitle = recipe.title
            )
        }
        val previous = _shoppingItems.value
        val merged = mergeShoppingItems(previous, incoming)
        val reopened = findReopenedCheckedShoppingItems(previous, merged)
        persistShopping(merged) {
            val baseMsg = "Aggiunti ${incoming.size} ingredienti alla lista spesa"
            val msg = if (reopened.isNotEmpty()) {
                val preview = reopened.take(2).joinToString(", ")
                val extra = if (reopened.size > 2) " (+${reopened.size - 2})" else ""
                "$baseMsg · ricontrolla nel carrello: $preview$extra"
            } else {
                baseMsg
            }
            showSnackbar(msg)
        }
    }

    fun addManualShoppingItem(rawText: String) {
        val item = parseManualShoppingItem(rawText) ?: return
        val previous = _shoppingItems.value
        val merged = mergeShoppingItems(previous, listOf(item))
        val reopened = findReopenedCheckedShoppingItems(previous, merged)
        _frequentShoppingItems.update { recordFrequentShoppingItem(it, item) }
        persistPrefs()
        persistShopping(merged) {
            val msg = if (reopened.isNotEmpty()) {
                "${item.name}: quantità aggiornata, ricontrolla nel carrello"
            } else {
                "Aggiunto: ${item.name}"
            }
            showSnackbar(msg)
        }
    }

    fun addFrequentShoppingItem(freq: ShoppingFrequentItem) {
        val key = normalizeShoppingNameKey(freq.name)
        val alreadyInList = _shoppingItems.value.any { normalizeShoppingNameKey(it.name) == key }
        if (alreadyInList) {
            showSnackbar("${freq.name} è già nella lista della spesa")
            return
        }
        val now = System.currentTimeMillis()
        val item = ShoppingItem(
            id = "manual_${now}_${(100..999).random()}",
            name = freq.name,
            amount = freq.amount,
            maxAmount = freq.maxAmount,
            unit = freq.unit,
            checked = false,
            recipeTitle = null
        )
        val previous = _shoppingItems.value
        val merged = mergeShoppingItems(previous, listOf(item))
        _frequentShoppingItems.update { recordFrequentShoppingItem(it, item, now) }
        persistPrefs()
        persistShopping(merged) {
            showSnackbar("Aggiunto: ${item.name}")
        }
    }

    fun removeFrequentShoppingItem(name: String) {
        val key = normalizeForSearch(name)
        if (key.isEmpty()) return
        val next = _frequentShoppingItems.value.filterNot { normalizeForSearch(it.name) == key }
        if (next.size == _frequentShoppingItems.value.size) return
        _frequentShoppingItems.value = next
        persistPrefs()
        showSnackbar("Rimosso dai frequenti: $name")
    }

    fun toggleShoppingItem(id: String) {
        val next = _shoppingItems.value.map { if (it.id == id) it.copy(checked = !it.checked) else it }
        persistShopping(next)
    }

    fun updateShoppingItem(id: String, rawText: String) {
        val previous = _shoppingItems.value
        val result = updateShoppingItemInList(
            items = previous,
            aisleOverrides = _shoppingAisleOverrides.value,
            itemId = id,
            rawText = rawText
        ) ?: return
        val reopened = findReopenedCheckedShoppingItems(previous, result.items)
        if (result.aisleOverrides != _shoppingAisleOverrides.value) {
            _shoppingAisleOverrides.value = result.aisleOverrides
            persistPrefs()
        }
        persistShopping(result.items) {
            val msg = when {
                result.mergedWithExisting && reopened.isNotEmpty() -> {
                    val preview = reopened.take(2).joinToString(", ")
                    val extra = if (reopened.size > 2) " (+${reopened.size - 2})" else ""
                    "Voce aggiornata e unita · ricontrolla nel carrello: $preview$extra"
                }
                result.mergedWithExisting -> "Voce aggiornata e unita"
                else -> "Voce aggiornata"
            }
            showSnackbar(msg)
        }
    }

    fun removeShoppingItem(id: String) {
        val prev = _shoppingItems.value
        val target = prev.firstOrNull { it.id == id } ?: return
        persistShopping(prev.filterNot { it.id == id })
        showSnackbar(
            msg = "Rimossa: ${target.name}",
            actionLabel = "Annulla",
            onAction = {
                persistShopping(reinsertShoppingItemsSurgically(_shoppingItems.value, listOf(target)))
            }
        )
    }

    fun clearCheckedShoppingItems() {
        val prev = _shoppingItems.value
        val removed = prev.filter { it.checked }
        if (removed.isEmpty()) return
        persistShopping(prev.filterNot { it.checked })
        showSnackbar(
            msg = "Voci spuntate rimosse",
            actionLabel = "Annulla",
            onAction = {
                persistShopping(reinsertShoppingItemsSurgically(_shoppingItems.value, removed))
            }
        )
    }

    fun clearAllShoppingItems() {
        val prev = _shoppingItems.value
        if (prev.isEmpty()) return
        persistShopping(emptyList())
        showSnackbar(
            msg = "Lista della spesa svuotata",
            actionLabel = "Annulla",
            onAction = {
                persistShopping(reinsertShoppingItemsSurgically(_shoppingItems.value, prev))
            }
        )
    }

    // Timers
    fun startTimer(
        seconds: Int,
        label: String,
        recipeId: String? = null,
        stepIndex: Int? = null,
        stepTimerIndex: Int? = null
    ) {
        val created = TimerManager.startTimer(appCtx, seconds, label, recipeId, stepIndex, stepTimerIndex)
        if (created) {
            showSnackbar("Timer avviato: ${formatDurationShort(seconds)}")
        } else {
            showSnackbar("Timer già attivo per questo passo")
        }
    }

    fun toggleTimer(id: String) {
        TimerManager.toggleTimer(appCtx, id)
    }

    fun addMinuteToTimer(id: String) {
        TimerManager.addMinute(appCtx, id)
    }

    fun restartTimer(id: String) {
        TimerManager.restartTimer(appCtx, id)
    }

    fun removeTimer(id: String) {
        TimerManager.removeTimer(appCtx, id)
    }

    fun dismissTimerPrompt(id: String) {
        TimerManager.dismissPrompt(appCtx, id)
    }

    fun exportBackupJson(): String = repo.exportBackupJson(_recipes.value)

    fun exportBackupToUri(uri: Uri) {
        val snapshot = _recipes.value
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val payload = repo.exportBackupJson(snapshot).toByteArray(Charsets.UTF_8)
                val out = appCtx.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Impossibile aprire il file di destinazione")
                out.use { stream ->
                    stream.write(payload)
                    stream.flush()
                }
                showSnackbar("Backup salvato (${snapshot.size} ricette)")
            }.onFailure {
                showSnackbar("Errore nel salvataggio backup", urgent = true)
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val input = appCtx.contentResolver.openInputStream(uri)
                    ?: throw IOException("Impossibile aprire il file selezionato")
                val raw = input.use { AtomicJsonStorage.readStreamWithSizeLimit(it) }
                if (raw.isBlank()) {
                    showSnackbar("File vuoto o non valido", urgent = true)
                    return@launch
                }
                prepareBackupImport(raw)
            }.onFailure { err ->
                val detail = err.message?.takeIf {
                    it.contains("File troppo grande") || it.contains("Codifica file non supportata")
                }
                showSnackbar(detail ?: "Impossibile leggere il file", urgent = true)
            }
        }
    }

    fun prepareBackupImport(raw: String) {
        val parsed = repo.parseBackupJsonDetailed(raw)
        if (parsed == null) {
            showSnackbar("File non riconosciuto come backup Foglia valido")
            return
        }
        if (parsed.validRecipes.isEmpty() && parsed.invalidReasons.isNotEmpty()) {
            showSnackbar("Backup rifiutato: nessuna ricetta valida (${parsed.invalidReasons.first()})")
            return
        }
        _pendingBackupImport.value = PendingBackupImport(
            recipes = parsed.validRecipes,
            invalidReasons = parsed.invalidReasons
        )
    }

    fun cancelPendingBackupImport() {
        _pendingBackupImport.value = null
    }

    fun confirmBackupImport(mode: BackupImportMode) {
        val pending = _pendingBackupImport.value ?: return
        _pendingBackupImport.value = null
        val previousList = _recipes.value
        val nextList = when (mode) {
            BackupImportMode.REPLACE -> pending.recipes
            BackupImportMode.MERGE -> mergeBackupRecipes(previousList, pending.recipes)
        }
        _storageError.value = null
        val addedCount = (nextList.size - previousList.size).coerceAtLeast(0)
        val skippedDuplicates = (pending.recipes.size - addedCount).coerceAtLeast(0)
        val message = when (mode) {
            BackupImportMode.REPLACE -> "Backup ripristinato (${nextList.size} ricette)"
            BackupImportMode.MERGE -> if (skippedDuplicates > 0) {
                "Backup unito (+$addedCount nuove, $skippedDuplicates già presenti saltate)"
            } else {
                "Backup unito (+$addedCount nuove ricette)"
            }
        }
        persistRecipes(nextList) {
            showSnackbar(
                msg = message,
                actionLabel = "Annulla",
                onAction = {
                    persistRecipes(
                        undoBackupImportSurgically(
                            current = _recipes.value,
                            previousSnapshot = previousList,
                            importedRecipes = pending.recipes,
                            mode = mode
                        )
                    )
                }
            )
        }
    }

    companion object {
        private const val SHORTCUT_ID_RESUME_COOK = "resume_cook"
    }
}
