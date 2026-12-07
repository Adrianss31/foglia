package io.github.adrianss31.foglia.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.adrianss31.foglia.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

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

    suspend fun loadRecipes(): List<Recipe> = withContext(Dispatchers.IO) {
        if (!storageFile.exists()) {
            saveRecipes(INITIAL_RECIPES)
            return@withContext INITIAL_RECIPES
        }
        runCatching {
            json.decodeFromString<List<Recipe>>(storageFile.readText())
        }.getOrElse {
            INITIAL_RECIPES
        }
    }

    suspend fun saveRecipes(recipes: List<Recipe>) = withContext(Dispatchers.IO) {
        runCatching {
            storageFile.writeText(json.encodeToString(recipes))
        }
    }

    suspend fun loadPrefs(): FogliaUserPrefs = withContext(Dispatchers.IO) {
        if (!prefsFile.exists()) return@withContext FogliaUserPrefs()
        runCatching {
            json.decodeFromString<FogliaUserPrefs>(prefsFile.readText())
        }.getOrElse {
            FogliaUserPrefs()
        }
    }

    suspend fun savePrefs(prefs: FogliaUserPrefs) = withContext(Dispatchers.IO) {
        runCatching {
            prefsFile.writeText(json.encodeToString(prefs))
        }
    }

    suspend fun loadShoppingList(): List<ShoppingItem> = withContext(Dispatchers.IO) {
        if (!shoppingFile.exists()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<ShoppingItem>>(shoppingFile.readText())
        }.getOrElse {
            emptyList()
        }
    }

    suspend fun saveShoppingList(items: List<ShoppingItem>) = withContext(Dispatchers.IO) {
        runCatching {
            shoppingFile.writeText(json.encodeToString(items))
        }
    }

    fun loadTimersSync(): List<ActiveTimer> {
        if (!timersFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ActiveTimer>>(timersFile.readText())
        }.getOrElse {
            emptyList()
        }
    }

    fun saveTimersSync(timers: List<ActiveTimer>) {
        runCatching {
            timersFile.writeText(json.encodeToString(timers))
        }
    }

    suspend fun copyPhotoToInternal(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(photosDir, "photo_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.absolutePath
        }.getOrNull()
    }

    fun exportBackupJson(recipes: List<Recipe>): String {
        return json.encodeToString(FogliaBackup(recipes = recipes))
    }

    fun parseBackupJson(raw: String): List<Recipe>? {
        return runCatching {
            json.decodeFromString<FogliaBackup>(raw).recipes
        }.recoverCatching {
            json.decodeFromString<List<Recipe>>(raw)
        }.getOrNull()
    }

    companion object {
        private val bitmapCache = LruCache<String, ImageBitmap>(24)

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
