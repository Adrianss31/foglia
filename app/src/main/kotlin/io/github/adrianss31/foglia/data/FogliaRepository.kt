package io.github.adrianss31.foglia.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max
import kotlin.math.roundToInt

data class StorageLoadResult<T>(
    val value: T,
    val recoveredFromBackup: Boolean = false,
    val resetDueToCorruption: Boolean = false
)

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

    private val fileLocks = ConcurrentHashMap<String, ReentrantLock>()

    private fun lockFor(target: File): ReentrantLock {
        val key = runCatching { target.canonicalPath }.getOrElse { target.absolutePath }
        return fileLocks.computeIfAbsent(key) { ReentrantLock() }
    }

    fun backupFileFor(target: File): File = File(target.parentFile, "${target.name}.bak")
    fun tempFileFor(target: File): File = File(target.parentFile, "${target.name}.tmp")

    @Throws(IOException::class)
    fun writeAtomically(
        target: File,
        content: String,
        keepBackup: Boolean = true,
        onBackupError: (String, Throwable) -> Unit = { _, _ -> }
    ) {
        lockFor(target).withLock {
            val parent = target.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }

            val tmp = File(parent, "${target.name}.${UUID.randomUUID()}.tmp")
            try {
                FileOutputStream(tmp).use { fos ->
                    fos.write(content.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }

                // Preserve last known good file in .bak before replacing primary
                if (keepBackup && target.exists() && target.length() > 0L) {
                    val bakTmp = File(parent, "${target.name}.${UUID.randomUUID()}.bak.tmp")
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
                        throw IOException("Cannot replace target file: ${target.absolutePath}")
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            } catch (t: Throwable) {
                runCatching { tmp.delete() }
                throw t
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

    internal fun pruneQuarantineAndOrphanTmp(
        target: File,
        maxQuarantineFiles: Int = 3
    ) {
        val dir = target.parentFile ?: return
        val files = dir.listFiles() ?: return
        val basePrefix = "${target.name}.corrupt-"
        val bakPrefix = "${backupFileFor(target).name}.corrupt-"
        // Keep only the latest N quarantine files per prefix
        for (prefix in listOf(basePrefix, bakPrefix)) {
            val matching = files
                .filter { it.isFile && it.name.startsWith(prefix) }
                .sortedByDescending { it.name }
            matching.drop(maxQuarantineFiles.coerceAtLeast(1)).forEach { old ->
                runCatching { old.delete() }
            }
        }
        // Clean up orphaned .tmp / .bak.tmp files left by interrupted atomic writes
        val tmpPrefix = "${target.name}."
        files.filter { f ->
            f.isFile && f.name.startsWith(tmpPrefix) && (f.name.endsWith(".tmp") || f.name.endsWith(".bak.tmp"))
        }.forEach { orphan ->
            runCatching { orphan.delete() }
        }
    }

    fun <T> readWithQuarantineFallback(
        target: File,
        defaultValue: T,
        decode: (String) -> T,
        onError: (String, Throwable) -> Unit = { _, _ -> },
        nowMs: Long = System.currentTimeMillis(),
        maxQuarantineFiles: Int = 3
    ): StorageLoadResult<T> {
        val bak = backupFileFor(target)
        if (!target.exists() && !bak.exists()) {
            pruneQuarantineAndOrphanTmp(target, maxQuarantineFiles)
            return StorageLoadResult(value = defaultValue)
        }
        val (decoded, fromBackup) = readWithBackupFallback(
            target = target,
            decode = decode,
            onError = onError
        )
        if (decoded != null) {
            if (fromBackup && bak.exists()) {
                // Heal primary from valid backup without overwriting the backup
                runCatching {
                    val content = bak.readText(Charsets.UTF_8)
                    writeAtomically(target, content, keepBackup = false)
                }.onFailure { onError("Failed to heal ${target.name} from backup", it) }
            }
            pruneQuarantineAndOrphanTmp(target, maxQuarantineFiles)
            return StorageLoadResult(value = decoded, recoveredFromBackup = fromBackup)
        }

        // Quarantine both corrupted primary and corrupted .bak so subsequent launches do not repeat the reset warning
        fun quarantineFile(file: File) {
            if (!file.exists()) return
            val quarantine = File(file.parentFile, "${file.name}.corrupt-$nowMs")
            runCatching {
                if (!file.renameTo(quarantine)) {
                    file.copyTo(quarantine, overwrite = true)
                    file.delete()
                }
            }.onFailure { onError("Failed to quarantine corrupted ${file.name}", it) }
        }
        quarantineFile(target)
        quarantineFile(bak)
        pruneQuarantineAndOrphanTmp(target, maxQuarantineFiles)
        return StorageLoadResult(value = defaultValue, resetDueToCorruption = true)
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

    const val MAX_BACKUP_BYTES: Long = 10L * 1024L * 1024L // 10 MB

    @Throws(IOException::class)
    fun readStreamWithSizeLimit(input: InputStream, maxBytes: Long = MAX_BACKUP_BYTES): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                val mb = (maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
                throw IOException("File troppo grande (limite massimo $mb MB)")
            }
            out.write(buf, 0, read)
        }
        val bytes = out.toByteArray()
        return decodeTextDetectingBom(bytes)
    }

    @Throws(IOException::class)
    internal fun decodeTextDetectingBom(bytes: ByteArray): String {
        if (bytes.size >= 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            if ((b0 == 0x00 && b1 == 0x00 && b2 == 0xFE && b3 == 0xFF) ||
                (b0 == 0xFF && b1 == 0xFE && b2 == 0x00 && b3 == 0x00)
            ) {
                throw IOException("Codifica file non supportata (UTF-32): salva il file in UTF-8")
            }
        }
        if (bytes.size >= 3) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            if (b0 == 0xEF && b1 == 0xBB && b2 == 0xBF) {
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }
        }
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    private val lenientBackupJson = Json {
        ignoreUnknownKeys = true
        allowSpecialFloatingPointValues = true
    }

    private const val UNIX_SECONDS_MIN = 946_684_800L      // 2000-01-01T00:00:00Z in seconds
    private const val UNIX_SECONDS_MAX = 4_102_444_800L    // 2100-01-01T00:00:00Z in seconds
    private const val FUTURE_TIMESTAMP_TOLERANCE_MS = 86_400_000L // 24h clock skew tolerance

    private fun normalizeBackupTimestamp(raw: Long, nowMs: Long): Long? {
        if (raw < 0L) return null
        val normalized = if (raw in UNIX_SECONDS_MIN..UNIX_SECONDS_MAX) raw * 1000L else raw
        if (normalized > nowMs + FUTURE_TIMESTAMP_TOLERANCE_MS) return null
        return normalized
    }

    internal fun validateAndSanitizeBackupRecipe(
        r: Recipe,
        idx: Int,
        seenIds: MutableSet<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Recipe?, String?> {
        val label = r.title.trim().ifEmpty { "Ricetta #${idx + 1}" }
        if (r.id.isBlank()) return null to "$label (ID mancante)"
        if (r.title.isBlank()) return null to "$label (titolo vuoto)"
        if (r.baseServings !in 1..MAX_SERVINGS) return null to "$label (porzioni non valide: ${r.baseServings})"
        if (r.timeMin !in 1..1440) return null to "$label (tempo non valido: ${r.timeMin} min)"
        if (r.cookedCount < 0) return null to "$label (conteggio cotture non valido)"
        if (!seenIds.add(r.id)) return null to "$label (ID duplicato: ${r.id})"

        val normalizedCreatedAt = normalizeBackupTimestamp(r.createdAt, nowMs)
            ?: return null to "$label (data creazione non valida)"
        val normalizedLastCookedAt = if (r.lastCookedAt != null) {
            normalizeBackupTimestamp(r.lastCookedAt, nowMs)
                ?: return null to "$label (data ultima cottura non valida)"
        } else {
            null
        }
        val reconciledCookedCount = if (r.cookedCount == 0 && normalizedLastCookedAt != null) 1 else r.cookedCount

        for (ing in r.ingredients) {
            val amt = ing.amount
            val maxAmt = ing.maxAmount
            if (amt != null && (!amt.isFinite() || amt < 0.0 || amt > MAX_INGREDIENT_AMOUNT)) {
                return null to "$label (quantità ingrediente non valida: ${ing.name})"
            }
            if (maxAmt != null && (!maxAmt.isFinite() || maxAmt < 0.0 || maxAmt > MAX_INGREDIENT_AMOUNT)) {
                return null to "$label (quantità massima non valida: ${ing.name})"
            }
            if (amt != null && maxAmt != null && maxAmt < amt) {
                return null to "$label (intervallo quantità invertito: ${ing.name})"
            }
        }
        for (st in r.steps) {
            if (st.durationSec != null && st.durationSec !in 1..MAX_TIMER_DURATION_SEC) {
                return null to "$label (durata timer non valida: ${st.durationSec}s)"
            }
            if (st.extraDurationsSec.any { it !in 1..MAX_TIMER_DURATION_SEC }) {
                return null to "$label (durata timer aggiuntiva non valida)"
            }
        }

        val sanitizedCategory = if (r.category in ALL_CATEGORIES) {
            r.category
        } else {
            normalizeCategoryOrNull(r.category) ?: "Primi"
        }
        val sanitizedSteps = r.steps.map { st ->
            st.copy(
                ingIndices = st.ingIndices.filter { it in r.ingredients.indices }.distinct(),
                ingFractions = st.ingFractions.filter { (k, v) ->
                    k in r.ingredients.indices && v.isFinite() && v > 0.0 && v <= 1.0
                }
            )
        }
        val sanitized = r.copy(
            category = sanitizedCategory,
            steps = sanitizedSteps,
            createdAt = normalizedCreatedAt,
            lastCookedAt = normalizedLastCookedAt,
            cookedCount = reconciledCookedCount
        )
        return sanitized to null
    }

    fun parseValidatedBackupDetailed(raw: String, json: Json): ValidatedBackupParseResult? {
        return runCatching {
            val root = lenientBackupJson.parseToJsonElement(raw) as? JsonObject ?: return null
            val appName = root["app"]?.jsonPrimitive?.content ?: return null
            if (!appName.equals(FogliaBackup.APP_NAME, ignoreCase = true)) {
                return null
            }
            val version = root["version"]?.jsonPrimitive?.intOrNull ?: return null
            if (version !in 1..FogliaBackup.CURRENT_VERSION) {
                return null
            }
            val recipesArray = root["recipes"] as? JsonArray ?: return null

            val valid = mutableListOf<Recipe>()
            val invalidReasons = mutableListOf<String>()
            val seenIds = HashSet<String>()
            recipesArray.forEachIndexed { idx, elem ->
                val decoded = runCatching { lenientBackupJson.decodeFromJsonElement<Recipe>(elem) }.getOrNull()
                if (decoded == null) {
                    invalidReasons += "Ricetta #${idx + 1} (struttura o valori non validi)"
                } else {
                    val (sanitized, reason) = validateAndSanitizeBackupRecipe(decoded, idx, seenIds)
                    if (sanitized != null) valid += sanitized
                    else if (reason != null) invalidReasons += reason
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

    fun loadPrefsWithStatusSync(): StorageLoadResult<FogliaUserPrefs> =
        AtomicJsonStorage.readWithQuarantineFallback(
            target = prefsFile,
            defaultValue = FogliaUserPrefs(),
            decode = { json.decodeFromString<FogliaUserPrefs>(it) },
            onError = ::logError
        )

    fun loadPrefsSync(): FogliaUserPrefs = loadPrefsWithStatusSync().value

    suspend fun loadPrefs(): FogliaUserPrefs = withContext(Dispatchers.IO) {
        loadPrefsSync()
    }

    suspend fun savePrefs(prefs: FogliaUserPrefs): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            AtomicJsonStorage.writeAtomically(prefsFile, json.encodeToString(prefs), keepBackup = true)
        }.onFailure { logError("Failed to save prefs", it) }
    }

    fun loadShoppingListWithStatusSync(): StorageLoadResult<List<ShoppingItem>> =
        AtomicJsonStorage.readWithQuarantineFallback(
            target = shoppingFile,
            defaultValue = emptyList(),
            decode = { json.decodeFromString<List<ShoppingItem>>(it) },
            onError = ::logError
        )

    fun loadShoppingListSync(): List<ShoppingItem> = loadShoppingListWithStatusSync().value

    suspend fun loadShoppingList(): List<ShoppingItem> = withContext(Dispatchers.IO) {
        loadShoppingListSync()
    }

    suspend fun saveShoppingList(items: List<ShoppingItem>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            AtomicJsonStorage.writeAtomically(shoppingFile, json.encodeToString(items), keepBackup = true)
        }.onFailure { logError("Failed to save shopping list", it) }
    }

    fun loadTimersWithStatusSync(): StorageLoadResult<List<ActiveTimer>> =
        AtomicJsonStorage.readWithQuarantineFallback(
            target = timersFile,
            defaultValue = emptyList(),
            decode = { json.decodeFromString<List<ActiveTimer>>(it) },
            onError = ::logError
        )

    fun loadTimersSync(): List<ActiveTimer> = loadTimersWithStatusSync().value

    fun saveTimersSync(timers: List<ActiveTimer>, keepBackup: Boolean = true): Result<Unit> {
        return runCatching {
            AtomicJsonStorage.writeAtomically(timersFile, json.encodeToString(timers), keepBackup = keepBackup)
        }.onFailure { logError("Failed to save timers", it) }
    }

    suspend fun copyPhotoToInternal(uri: Uri): String? = withContext(Dispatchers.IO) {
        val dest = File(photosDir, "photo_${UUID.randomUUID()}.jpg")
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
            boundsStream.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext null
            }

            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMPORT_PHOTO_PX)
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@withContext null

            val scaled = scaleDownIfNeeded(decoded, MAX_IMPORT_PHOTO_PX)
            if (scaled !== decoded) decoded.recycle()

            val oriented = applyExifOrientation(scaled, orientation)
            if (oriented !== scaled) scaled.recycle()

            try {
                FileOutputStream(dest).use { out ->
                    val ok = oriented.compress(Bitmap.CompressFormat.JPEG, IMPORT_JPEG_QUALITY, out)
                    if (!ok) throw IOException("JPEG compression failed")
                    out.flush()
                }
            } finally {
                oriented.recycle()
            }
            dest.absolutePath
        }.onFailure {
            runCatching { dest.delete() }
            logError("Failed to import and compress photo", it)
        }.getOrNull()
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
        private const val MAX_IMPORT_PHOTO_PX = 1600
        private const val IMPORT_JPEG_QUALITY = 88
        private const val BITMAP_CACHE_MAX_BYTES = 16 * 1024 * 1024 // 16 MB

        private val bitmapCache = object : LruCache<String, ImageBitmap>(BITMAP_CACHE_MAX_BYTES) {
            override fun sizeOf(key: String, value: ImageBitmap): Int {
                // Decoded photos use RGB_565 (2 bytes/px); guard minimum 1 byte
                return (value.width * value.height * 2).coerceAtLeast(1)
            }
        }

        private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
            val longest = max(bitmap.width, bitmap.height)
            if (longest <= maxEdgePx) return bitmap
            val ratio = maxEdgePx.toFloat() / longest.toFloat()
            val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }

        private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
                else -> return bitmap
            }
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }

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
