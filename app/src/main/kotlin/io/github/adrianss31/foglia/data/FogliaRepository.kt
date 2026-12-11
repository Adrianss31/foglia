package io.github.adrianss31.foglia.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.adrianss31.foglia.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class RecipesLoadResult(
    val recipes: List<Recipe>,
    val recoveredFromBackup: Boolean = false,
    val loadError: String? = null
)

data class ValidatedBackupParseResult(
    val validRecipes: List<Recipe>,
    val invalidReasons: List<String> = emptyList()
)

/**
 * Pure JVM helper for atomic JSON persistence with `.bak` recovery.
 * Kept independent of Android [Context] so it can be thoroughly unit-tested.
 */
internal object AtomicJsonStorage {

    fun backupFileFor(target: File): File = File(target.parentFile, "${target.name}.bak")
    fun tempFileFor(target: File): File = File(target.parentFile, "${target.name}.tmp")

    @Throws(IOException::class)
    fun writeAtomically(
        target: File,
        content: String,
        keepBackup: Boolean = true,
        onBackupError: (String, Throwable) -> Unit = { _, _ -> }
    ) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }

        val tmp = tempFileFor(target)
        FileOutputStream(tmp).use { fos ->
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }

        // Preserve last known good file in .bak before replacing primary
        if (keepBackup && target.exists() && target.length() > 0L) {
            val bakTmp = File(target.parentFile, "${target.name}.bak.tmp")
            val bak = backupFileFor(target)
            runCatching {
                target.copyTo(bakTmp, overwrite = true)
                if (!bakTmp.renameTo(bak)) {
                    bakTmp.copyTo(bak, overwrite = true)
                    bakTmp.delete()
                }
            }.onFailure { err ->
                runCatching { bakTmp.delete() }
                onBackupError("Failed to update .bak backup for ${target.name} (backup may be stale)", err)
            }
        }

        if (!tmp.renameTo(target)) {
            // Fallback for filesystems where renameTo cannot overwrite an existing target
            if (target.exists() && !target.delete()) {
                tmp.delete()
                throw IOException("Cannot replace target file: ${target.absolutePath}")
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun <T> readWithBackupFallback(
        target: File,
        decode: (String) -> T,
        onError: (String, Throwable) -> Unit = { _, _ -> }
    ): Pair<T?, Boolean> {
        if (target.exists()) {
            val primaryResult = runCatching { decode(target.readText(Charsets.UTF_8)) }
            if (primaryResult.isSuccess) {
                return primaryResult.getOrNull() to false
            }
            primaryResult.exceptionOrNull()?.let {
                onError("Failed to read primary file ${target.name}", it)
            }
        }

        val bak = backupFileFor(target)
        if (bak.exists()) {
            val backupResult = runCatching { decode(bak.readText(Charsets.UTF_8)) }
            if (backupResult.isSuccess) {
                return backupResult.getOrNull() to true
            }
            backupResult.exceptionOrNull()?.let {
                onError("Failed to read backup file ${bak.name}", it)
            }
        }

        return null to false
    }

    fun loadRecipesFromFile(
        storageFile: File,
        json: Json,
        defaultRecipes: List<Recipe> = INITIAL_RECIPES,
        onError: (String, Throwable) -> Unit = { _, _ -> }
    ): RecipesLoadResult {
        val bakFile = backupFileFor(storageFile)
        if (!storageFile.exists() && !bakFile.exists()) {
            runCatching {
                writeAtomically(storageFile, json.encodeToString(defaultRecipes), keepBackup = false)
            }.onFailure { onError("Failed to initialize recipes file", it) }
            return RecipesLoadResult(recipes = defaultRecipes)
        }

        val (decoded, fromBackup) = readWithBackupFallback(
            target = storageFile,
            decode = { raw -> json.decodeFromString<List<Recipe>>(raw) },
            onError = onError
        )

        if (decoded != null) {
            if (fromBackup) {
                // Heal primary file from backup
                runCatching {
                    writeAtomically(storageFile, json.encodeToString(decoded), keepBackup = false)
                }.onFailure { onError("Failed to restore primary recipes file from backup", it) }
            }
            return RecipesLoadResult(recipes = decoded, recoveredFromBackup = fromBackup)
        }

        // Never silently overwrite or replace with sample recipes when user storage existed
        return RecipesLoadResult(
            recipes = emptyList(),
            recoveredFromBackup = false,
            loadError = "Il file della libreria ricette risulta danneggiato. Ripristina un backup JSON oppure ricarica le ricette di esempio."
        )
    }

    fun parseValidatedBackupDetailed(raw: String, json: Json): ValidatedBackupParseResult? {
        return runCatching {
            val backup = json.decodeFromString<FogliaBackup>(raw)
            if (!backup.app.equals(FogliaBackup.APP_NAME, ignoreCase = true)) {
                return null
            }
            if (backup.version !in 1..FogliaBackup.CURRENT_VERSION) {
                return null
            }
            val valid = mutableListOf<Recipe>()
            val invalidReasons = mutableListOf<String>()
            backup.recipes.forEachIndexed { idx, r ->
                val label = r.title.trim().ifEmpty { "Ricetta #${idx + 1}" }
                when {
                    r.id.isBlank() -> invalidReasons += "$label (ID mancante)"
                    r.title.isBlank() -> invalidReasons += "$label (titolo vuoto)"
                    r.baseServings <= 0 -> invalidReasons += "$label (porzioni non valide: ${r.baseServings})"
                    else -> valid += r
                }
            }
            ValidatedBackupParseResult(validRecipes = valid, invalidReasons = invalidReasons)
        }.getOrNull()
    }

    fun parseValidatedBackupJson(raw: String, json: Json): List<Recipe>? {
        val parsed = parseValidatedBackupDetailed(raw, json) ?: return null
        if (parsed.validRecipes.isEmpty() && parsed.invalidReasons.isNotEmpty()) return null
        return parsed.validRecipes
    }
}

class FogliaRepository(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val storageFile: File
        get() = File(context.filesDir, "foglia_recipes.json")

    private val prefsFile: File
        get() = File(context.filesDir, "foglia_prefs.json")

    private val shoppingFile: File
        get() = File(context.filesDir, "foglia_shopping.json")

    private val timersFile: File
        get() = File(context.filesDir, "foglia_timers.json")

    private val photosDir: File
        get() = File(context.filesDir, "photos").apply { mkdirs() }

    private fun logError(message: String, throwable: Throwable) {
        Log.e(TAG, message, throwable)
    }

    suspend fun loadRecipes(): RecipesLoadResult = withContext(Dispatchers.IO) {
        AtomicJsonStorage.loadRecipesFromFile(
            storageFile = storageFile,
            json = json,
            defaultRecipes = INITIAL_RECIPES,
            onError = ::logError
        )
    }

    suspend fun saveRecipes(recipes: List<Recipe>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            AtomicJsonStorage.writeAtomically(
                storageFile,
                json.encodeToString(recipes),
                keepBackup = true,
                onBackupError = ::logError
            )
        }.onFailure { logError("Failed to save recipes", it) }
    }

    fun loadPrefsSync(): FogliaUserPrefs {
        if (!prefsFile.exists() && !AtomicJsonStorage.backupFileFor(prefsFile).exists()) {
            return FogliaUserPrefs()
        }
        val (decoded, _) = AtomicJsonStorage.readWithBackupFallback(
            target = prefsFile,
            decode = { json.decodeFromString<FogliaUserPrefs>(it) },
            onError = ::logError
        )
        return decoded ?: FogliaUserPrefs()
    }

    suspend fun loadPrefs(): FogliaUserPrefs = withContext(Dispatchers.IO) {
        loadPrefsSync()
    }

    suspend fun savePrefs(prefs: FogliaUserPrefs): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            AtomicJsonStorage.writeAtomically(prefsFile, json.encodeToString(prefs), keepBackup = true)
        }.onFailure { logError("Failed to save prefs", it) }
    }

    suspend fun loadShoppingList(): List<ShoppingItem> = withContext(Dispatchers.IO) {
        if (!shoppingFile.exists() && !AtomicJsonStorage.backupFileFor(shoppingFile).exists()) {
            return@withContext emptyList()
        }
        val (decoded, _) = AtomicJsonStorage.readWithBackupFallback(
            target = shoppingFile,
            decode = { json.decodeFromString<List<ShoppingItem>>(it) },
            onError = ::logError
        )
        decoded ?: emptyList()
    }

    suspend fun saveShoppingList(items: List<ShoppingItem>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            AtomicJsonStorage.writeAtomically(shoppingFile, json.encodeToString(items), keepBackup = true)
        }.onFailure { logError("Failed to save shopping list", it) }
    }

    fun loadTimersSync(): List<ActiveTimer> {
        if (!timersFile.exists() && !AtomicJsonStorage.backupFileFor(timersFile).exists()) {
            return emptyList()
        }
        val (decoded, _) = AtomicJsonStorage.readWithBackupFallback(
            target = timersFile,
            decode = { json.decodeFromString<List<ActiveTimer>>(it) },
            onError = ::logError
        )
        return decoded ?: emptyList()
    }

    fun saveTimersSync(timers: List<ActiveTimer>): Result<Unit> {
        return runCatching {
            AtomicJsonStorage.writeAtomically(timersFile, json.encodeToString(timers), keepBackup = true)
        }.onFailure { logError("Failed to save timers", it) }
    }

    suspend fun copyPhotoToInternal(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(photosDir, "photo_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.absolutePath
        }.onFailure { logError("Failed to copy photo to internal storage", it) }.getOrNull()
    }

    suspend fun deleteManagedPhotoIfUnused(photoRef: String?, activePhotoRefs: Set<String>) =
        withContext(Dispatchers.IO) {
            if (photoRef.isNullOrBlank() || photoRef.startsWith("drawable:")) return@withContext
            if (photoRef in activePhotoRefs) return@withContext
            runCatching {
                val managedDir = photosDir.canonicalFile
                val target = File(photoRef).canonicalFile
                if (target.parentFile == managedDir && target.exists()) {
                    target.delete()
                    evictPhotoFromCache(photoRef)
                }
            }.onFailure { logError("Failed to delete unused photo $photoRef", it) }
        }

    suspend fun cleanupOrphanPhotos(referencedPhotos: Set<String>) = withContext(Dispatchers.IO) {
        runCatching {
            val managedDir = photosDir.canonicalFile
            val referencedCanonical = referencedPhotos
                .filter { !it.startsWith("drawable:") && it.isNotBlank() }
                .mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }
                .toSet()

            managedDir.listFiles()?.forEach { file ->
                if (file.isFile && file.canonicalPath !in referencedCanonical) {
                    file.delete()
                    evictPhotoFromCache(file.absolutePath)
                }
            }
        }.onFailure { logError("Failed to clean up orphan photos", it) }
    }

    fun exportBackupJson(recipes: List<Recipe>): String {
        return json.encodeToString(FogliaBackup(recipes = recipes))
    }

    fun parseBackupJsonDetailed(raw: String): ValidatedBackupParseResult? {
        return AtomicJsonStorage.parseValidatedBackupDetailed(raw, json)
    }

    fun parseBackupJson(raw: String): List<Recipe>? {
        return AtomicJsonStorage.parseValidatedBackupJson(raw, json)
    }

    companion object {
        private const val TAG = "FogliaRepository"
        private val bitmapCache = LruCache<String, ImageBitmap>(24)

        fun evictPhotoFromCache(photoRef: String) {
            val keysToRemove = bitmapCache.snapshot().keys.filter { it.startsWith("$photoRef@") }
            keysToRemove.forEach { bitmapCache.remove(it) }
        }

        suspend fun loadPhotoBitmap(context: Context, photoRef: String, reqSizePx: Int = 900): ImageBitmap? {
            val key = "$photoRef@$reqSizePx"
            bitmapCache.get(key)?.let { return it }
            return withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = if (photoRef.startsWith("drawable:")) {
                        val resId = when (photoRef.removePrefix("drawable:")) {
                            "cacio_pepe" -> R.drawable.cacio_pepe
                            "salmone_miso" -> R.drawable.salmone_miso
                            "zuppa_lenticchie" -> R.drawable.zuppa_lenticchie
                            else -> 0
                        }
                        if (resId == 0) return@withContext null
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeResource(context.resources, resId, opts)
                        opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, reqSizePx)
                        opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                        opts.inJustDecodeBounds = false
                        BitmapFactory.decodeResource(context.resources, resId, opts)
                    } else {
                        val f = File(photoRef)
                        if (!f.exists()) return@withContext null
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                        opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, reqSizePx)
                        opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                        opts.inJustDecodeBounds = false
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                    }
                    bmp?.asImageBitmap()?.also { bitmapCache.put(key, it) }
                }.getOrNull()
            }
        }

        private fun calculateInSampleSize(width: Int, height: Int, reqSize: Int): Int {
            var inSampleSize = 1
            while (width / inSampleSize > reqSize * 2 || height / inSampleSize > reqSize * 2) {
                inSampleSize *= 2
            }
            return inSampleSize
        }
    }
}
