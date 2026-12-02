package io.github.adrianss31.foglia.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.FogliaRepository
import io.github.adrianss31.foglia.data.Recipe
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FogliaViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = FogliaRepository(application.applicationContext)

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    private val _timers = MutableStateFlow<List<ActiveTimer>>(emptyList())
    val timers: StateFlow<List<ActiveTimer>> = _timers.asStateFlow()

    private val _servingsMap = MutableStateFlow<Map<String, Int>>(emptyMap())
    val servingsMap: StateFlow<Map<String, Int>> = _servingsMap.asStateFlow()

    private val _checkedIngs = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())
    val checkedIngs: StateFlow<Map<String, Set<Int>>> = _checkedIngs.asStateFlow()

    private val _darkThemeOverride = MutableStateFlow<Boolean?>(null)
    val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

    private val _incomingSharedText = MutableStateFlow<String?>(null)
    val incomingSharedText: StateFlow<String?> = _incomingSharedText.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = repo.loadRecipes()
            _recipes.value = loaded
            // Pre-warm thumbnails off the main thread so Library scrolls at 120Hz immediately
            loaded.forEach { r ->
                val ref = r.photo
                if (ref != null) {
                    launch { FogliaRepository.loadPhotoBitmap(application.applicationContext, ref, 220) }
                }
            }
        }
        startTimerTicker()
    }

    private fun startTimerTicker() {
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                var finishedLabel: String? = null
                _timers.update { list ->
                    if (list.none { it.running && !it.finished }) return@update list
                    list.map { t ->
                        if (t.running && !t.finished) {
                            val next = (t.remainingSec - 1).coerceAtLeast(0)
                            if (next == 0) {
                                finishedLabel = t.label
                                t.copy(remainingSec = 0, running = false, finished = true)
                            } else {
                                t.copy(remainingSec = next)
                            }
                        } else {
                            t
                        }
                    }
                }
                if (finishedLabel != null) {
                    playTimerChime()
                    showSnackbar("Timer scaduto: $finishedLabel")
                }
            }
        }
    }

    private fun playTimerChime() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
            tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
        }
    }

    fun showSnackbar(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun onSharedTextReceived(text: String) {
        if (text.isNotBlank()) {
            _incomingSharedText.value = text
        }
    }

    fun consumeSharedText() {
        _incomingSharedText.value = null
    }

    fun toggleDarkTheme(currentDark: Boolean) {
        _darkThemeOverride.value = !currentDark
    }

    private fun persist(updated: List<Recipe>) {
        _recipes.value = updated
        viewModelScope.launch { repo.saveRecipes(updated) }
    }

    fun addRecipe(recipe: Recipe) {
        persist(listOf(recipe) + _recipes.value)
        showSnackbar("Salvata: ${recipe.title}")
    }

    fun updateRecipe(updated: Recipe) {
        val next = _recipes.value.map { if (it.id == updated.id) updated else it }
        persist(next)
        _servingsMap.update { it - updated.id }
        showSnackbar("Ricetta aggiornata")
    }

    fun deleteRecipe(recipeId: String) {
        if (_recipes.value.size <= 1) {
            showSnackbar("Mantieni almeno una ricetta in libreria")
            return
        }
        val target = _recipes.value.firstOrNull { it.id == recipeId }
        persist(_recipes.value.filterNot { it.id == recipeId })
        if (target != null) showSnackbar("Eliminata: ${target.title}")
    }

    fun toggleFavorite(recipeId: String) {
        var nowFav = false
        val next = _recipes.value.map {
            if (it.id == recipeId) {
                nowFav = !it.favorite
                it.copy(favorite = nowFav)
            } else it
        }
        persist(next)
        showSnackbar(if (nowFav) "Aggiunta alle preferite" else "Rimossa dalle preferite")
    }

    fun updateRecipeNote(recipeId: String, note: String) {
        val clean = note.trim()
        val next = _recipes.value.map {
            if (it.id == recipeId) it.copy(note = clean) else it
        }
        persist(next)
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
        persist(next)
        showSnackbar(if (clean.isNotEmpty()) "Nota passo salvata" else "Nota passo rimossa")
    }

    fun updatePhotoFromUri(recipeId: String, uri: Uri) {
        viewModelScope.launch {
            val savedPath = repo.copyPhotoToInternal(uri)
            if (savedPath != null) {
                val next = _recipes.value.map {
                    if (it.id == recipeId) it.copy(photo = savedPath) else it
                }
                persist(next)
                showSnackbar("Foto aggiornata")
            } else {
                showSnackbar("Impossibile caricare la foto")
            }
        }
    }

    fun adjustServings(recipe: Recipe, delta: Int) {
        val current = _servingsMap.value[recipe.id] ?: recipe.baseServings
        val next = (current + delta).coerceIn(1, 16)
        _servingsMap.update { it + (recipe.id to next) }
    }

    fun toggleIngredientChecked(recipeId: String, index: Int) {
        _checkedIngs.update { map ->
            val current = map[recipeId] ?: emptySet()
            val updated = if (index in current) current - index else current + index
            map + (recipeId to updated)
        }
    }

    fun startTimer(seconds: Int, label: String) {
        val id = "t_${System.currentTimeMillis()}_${(100..999).random()}"
        val timer = ActiveTimer(id = id, label = label, totalSec = seconds, remainingSec = seconds)
        _timers.update { listOf(timer) + it }
        showSnackbar("Timer avviato: ${seconds / 60} min")
    }

    fun toggleTimer(id: String) {
        _timers.update { list ->
            list.map { if (it.id == id && !it.finished) it.copy(running = !it.running) else it }
        }
    }

    fun addMinuteToTimer(id: String) {
        _timers.update { list ->
            list.map {
                if (it.id == id) it.copy(remainingSec = it.remainingSec + 60, finished = false, running = true)
                else it
            }
        }
    }

    fun removeTimer(id: String) {
        _timers.update { it.filterNot { t -> t.id == id } }
    }

    fun exportBackupJson(): String = repo.exportBackupJson(_recipes.value)

    fun importBackupJson(raw: String) {
        val parsed = repo.parseBackupJson(raw)
        if (!parsed.isNullOrEmpty()) {
            persist(parsed)
            showSnackbar("Backup ripristinato (${parsed.size} ricette)")
        } else {
            showSnackbar("File backup non valido")
        }
    }
}
