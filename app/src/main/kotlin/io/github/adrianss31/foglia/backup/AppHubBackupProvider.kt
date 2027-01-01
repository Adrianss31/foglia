package io.github.adrianss31.foglia.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import io.github.adrianss31.foglia.data.ActiveTimer
import io.github.adrianss31.foglia.data.AtomicJsonStorage
import io.github.adrianss31.foglia.data.FogliaUserPrefs
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.ShoppingItem
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Bridge locale per esportare e ripristinare i dati dell'app verso AppHub.
 * Verifica la firma SHA-256 del chiamante prima di qualunque accesso.
 */
class AppHubBackupProvider : ContentProvider() {

    private val includeAppWebView: Boolean = false

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = "application/zip"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: throw IllegalStateException("Context not available")
        enforceTrustedCaller(ctx)
        return when (method) {
            METHOD_PING -> handlePing(ctx)
            METHOD_COMMIT_RESTORE -> handleCommitRestore(ctx)
            else -> errorBundle("Metodo non supportato: $method")
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("Context not available")
        enforceTrustedCaller(ctx)
        val segment = uri.lastPathSegment
        return when {
            segment == PATH_EXPORT && mode.contains("r") -> createExportFileDescriptor(ctx)
            segment == PATH_IMPORT && mode.contains("w") -> createImportFileDescriptor(ctx)
            else -> throw FileNotFoundException("URI o modalità non supportati: $uri ($mode)")
        }
    }

    private fun handlePing(ctx: Context): Bundle {
        val pkgInfo = getOwnPackageInfo(ctx)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: 0L
        } else {
            @Suppress("DEPRECATION")
            pkgInfo?.versionCode?.toLong() ?: 0L
        }
        val estimatedBytes = collectBackupEntries(ctx).sumOf { (_, file) -> file.length() }
        return Bundle().apply {
            putBoolean(KEY_OK, true)
            putInt(KEY_PROTOCOL_VERSION, PROTOCOL_VERSION)
            putString(KEY_PACKAGE_NAME, ctx.packageName)
            putString(KEY_VERSION_NAME, pkgInfo?.versionName.orEmpty())
            putLong(KEY_VERSION_CODE, versionCode)
            putLong(KEY_ESTIMATED_BYTES, estimatedBytes)
        }
    }

    private fun createExportFileDescriptor(ctx: Context): ParcelFileDescriptor {
        val exportFile = File(ctx.cacheDir, EXPORT_ZIP_NAME)
        val tmpFile = File(ctx.cacheDir, "$EXPORT_ZIP_NAME.tmp")
        exportFile.parentFile?.mkdirs()
        tmpFile.delete()

        checkpointWalDatabases(ctx)
        val entries = collectBackupEntries(ctx)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { zos ->
            val buffer = ByteArray(16 * 1024)
            for ((relPath, file) in entries) {
                if (!file.isFile) continue
                val entry = ZipEntry(relPath).apply { time = file.lastModified() }
                zos.putNextEntry(entry)
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                }
                zos.closeEntry()
            }
        }
        if (exportFile.exists()) exportFile.delete()
        if (!tmpFile.renameTo(exportFile)) {
            tmpFile.copyTo(exportFile, overwrite = true)
            tmpFile.delete()
        }
        return ParcelFileDescriptor.open(exportFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun createImportFileDescriptor(ctx: Context): ParcelFileDescriptor {
        val staging = File(ctx.cacheDir, STAGING_ZIP_NAME)
        staging.parentFile?.mkdirs()
        staging.delete()
        staging.createNewFile()
        return ParcelFileDescriptor.open(
            staging,
            ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_TRUNCATE or
                ParcelFileDescriptor.MODE_CREATE,
        )
    }

    private fun handleCommitRestore(ctx: Context): Bundle {
        val stagingFile = File(ctx.cacheDir, STAGING_ZIP_NAME)
        if (!stagingFile.isFile || stagingFile.length() == 0L) {
            return errorBundle("Archivio di ripristino vuoto o mancante")
        }

        val dataRoot = dataRootDir(ctx)
        val allowedRoots = allowedRestoreRoots()

        return try {
            val filesRestored = restoreZipAtomically(
                stagingFile = stagingFile,
                dataRoot = dataRoot,
                allowedRoots = allowedRoots
            )

            stagingFile.delete()
            File(ctx.cacheDir, EXPORT_ZIP_NAME).delete()

            Handler(Looper.getMainLooper()).postDelayed({
                Process.killProcess(Process.myPid())
            }, 300L)

            Bundle().apply {
                putBoolean(KEY_OK, true)
                putInt(KEY_FILES_RESTORED, filesRestored)
            }
        } catch (t: Throwable) {
            runCatching { stagingFile.delete() }
            errorBundle(t.message ?: "Errore durante il ripristino")
        }
    }

    private fun errorBundle(message: String): Bundle = Bundle().apply {
        putBoolean(KEY_OK, false)
        putString(KEY_ERROR, message)
    }

    private fun dataRootDir(ctx: Context): File =
        ctx.filesDir.parentFile ?: ctx.dataDir

    private fun allowedRestoreRoots(): Set<String> = buildSet {
        add("databases")
        add("shared_prefs")
        add("files")
        if (includeAppWebView) add("app_webview")
    }

    private fun resolveSafeTarget(root: File, relativePath: String): File {
        require(!relativePath.startsWith("/") && !relativePath.contains("..")) {
            "Percorso ZIP non sicuro: $relativePath"
        }
        val rootCanonical = root.canonicalPath + File.separator
        val target = File(root, relativePath)
        require(target.canonicalPath.startsWith(rootCanonical)) {
            "Zip Slip rilevato: $relativePath"
        }
        return target
    }

    private fun collectBackupEntries(ctx: Context): List<Pair<String, File>> {
        val root = dataRootDir(ctx)
        val result = mutableListOf<Pair<String, File>>()
        for (folder in allowedRestoreRoots()) {
            val dir = File(root, folder)
            if (!dir.isDirectory) continue
            dir.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    val relPath = file.relativeTo(root).path.replace('\\', '/')
                    if (!isDefaultExcluded(relPath, file) && shouldIncludeAppFile(relPath, file)) {
                        result += relPath to file
                    }
                }
        }
        return result
    }

    private fun shouldIncludeAppFile(relPath: String, file: File): Boolean {
        return true
    }

    private fun isDefaultExcluded(relPath: String, file: File): Boolean =
        isExcludedBackupEntry(relPath, file.name)

    private fun checkpointWalDatabases(ctx: Context) {
        val dbDir = File(dataRootDir(ctx), "databases")
        if (!dbDir.isDirectory) return
        dbDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val name = file.name
            if (name.endsWith("-wal") || name.endsWith("-shm") || name.endsWith("-journal")) return@forEach
            if (name.startsWith("androidx.work.workdb")) return@forEach
            if (!hasSqliteHeader(file)) return@forEach
            runCatching {
                SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
                        cursor.moveToFirst()
                    }
                }
            }
        }
    }

    private fun hasSqliteHeader(file: File): Boolean {
        if (file.length() < 16) return false
        return runCatching {
            val header = ByteArray(16)
            FileInputStream(file).use { it.read(header) }
            String(header, Charsets.US_ASCII) == "SQLite format 3\u0000"
        }.getOrDefault(false)
    }

    private fun enforceTrustedCaller(ctx: Context) {
        val callingUid = Binder.getCallingUid()
        if (callingUid == Process.myUid()) return

        val pm = ctx.packageManager
        val packages = pm.getPackagesForUid(callingUid)
        if (packages.isNullOrEmpty()) {
            throw SecurityException("Unauthorized backup caller (uid=$callingUid)")
        }

        for (pkg in packages) {
            val certs = getPackageSigningCertSha256s(pm, pkg)
            if (certs.any { it == APPHUB_RELEASE_CERT_SHA256 }) return
        }

        throw SecurityException("Unauthorized backup caller: ${packages.joinToString()}")
    }

    private fun getPackageSigningCertSha256s(pm: PackageManager, packageName: String): List<String> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(
                        packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                val signers = info.signingInfo?.apkContentsSigners.orEmpty()
                signers.map { sha256Hex(it.toByteArray()) }
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures.orEmpty().map { sha256Hex(it.toByteArray()) }
            }
        }.getOrDefault(emptyList())
    }

    private fun getOwnPackageInfo(ctx: Context): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.packageManager.getPackageInfo(
                ctx.packageName,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        }
    }.getOrNull()

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        internal fun isTransientQuarantineOrTempFile(fileName: String): Boolean =
            fileName.contains(".corrupt-") ||
                fileName.endsWith(".tmp") ||
                fileName.endsWith(".bak.tmp")

        internal fun isExcludedBackupEntry(relPath: String, name: String): Boolean {
            if (name == STAGING_ZIP_NAME ||
                name == EXPORT_ZIP_NAME ||
                name.startsWith("$EXPORT_ZIP_NAME.") ||
                name.endsWith(".apphub_tmp") ||
                name.endsWith(".part") ||
                isTransientQuarantineOrTempFile(name)
            ) {
                return true
            }
            if (relPath.startsWith("databases/")) {
                if (name.startsWith("androidx.work.workdb") ||
                    name.startsWith("com.google.android.datatransport") ||
                    name.startsWith("com.google.firebase") ||
                    name.endsWith("-journal")
                ) {
                    return true
                }
            }
            if (relPath.startsWith("shared_prefs/")) {
                if (name.startsWith("androidx.work.util.") ||
                    name.startsWith("com.google.android.gms.") ||
                    name == "WebViewChromiumPrefs.xml" ||
                    name.endsWith(".bak")
                ) {
                    return true
                }
            }
            if (relPath.startsWith("files/")) {
                if (name == "generatefid.lock" ||
                    name.startsWith("PersistedInstallation") ||
                    name == "profileInstalled" ||
                    name == "rList" ||
                    name == "before-restore.json" ||
                    name.endsWith(".lock")
                ) {
                    return true
                }
            }
            if (relPath.startsWith("app_webview/")) {
                val excludedSegments = listOf(
                    "/Cache/",
                    "/Code Cache/",
                    "/GPUCache/",
                    "/ShaderCache/",
                    "/GrShaderCache/",
                    "/DawnCache/",
                    "/Service Worker/",
                )
                if (excludedSegments.any { relPath.contains(it) }) return true
            }
            return false
        }

        internal fun resolveSafeTargetStatic(root: File, relativePath: String): File {
            require(!relativePath.startsWith("/") && !relativePath.contains("..")) {
                "Percorso ZIP non sicuro: $relativePath"
            }
            val rootCanonical = root.canonicalPath + File.separator
            val target = File(root, relativePath)
            require(target.canonicalPath.startsWith(rootCanonical)) {
                "Tentativo di path traversal: $relativePath"
            }
            return target
        }

        /**
         * All-or-nothing ZIP restore:
         * 1) Validates and extracts all entries into a temporary staging directory first (rejects
         *    truncated/corrupted ZIPs, disallowed roots, path traversal, and duplicate entries before
         *    touching any live file).
         * 2) Moves existing live files to a backup directory and swaps staged files in.
         * 3) Rolls back every moved/created file if any step fails, and cleans up temp dirs on exit.
         */
        @Throws(IOException::class)
        internal fun restoreZipAtomically(
            stagingFile: File,
            dataRoot: File,
            allowedRoots: Set<String>,
            maxEntries: Int = MAX_RESTORE_ENTRIES,
            maxTotalUncompressedBytes: Long = MAX_RESTORE_TOTAL_BYTES,
            maxJsonEntryBytes: Long = MAX_RESTORE_JSON_BYTES
        ): Int {
            val token = UUID.randomUUID().toString()
            val stageDir = File(dataRoot, ".apphub_restore_stage_$token")
            val backupDir = File(dataRoot, ".apphub_restore_backup_$token")
            val stagedEntries = mutableListOf<Pair<String, File>>()
            val seenEntries = HashSet<String>()
            val restoredDatabases = mutableSetOf<String>()

            try {
                val buffer = ByteArray(16 * 1024)
                var totalExtractedBytes = 0L
                ZipInputStream(BufferedInputStream(FileInputStream(stagingFile))).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        val name = entry.name.replace('\\', '/')
                        if (!entry.isDirectory) {
                            val baseName = name.substringAfterLast('/')
                            if (isTransientQuarantineOrTempFile(baseName)) {
                                zis.closeEntry()
                                continue
                            }
                            if (seenEntries.size >= maxEntries) {
                                throw IOException("Archivio di ripristino troppo grande: troppi file (limite $maxEntries)")
                            }
                            val rootFolder = name.substringBefore('/', "")
                            require(rootFolder in allowedRoots) { "Percorso non consentito: $name" }
                            require(seenEntries.add(name)) { "Entry duplicata nell'archivio: $name" }
                            resolveSafeTargetStatic(dataRoot, name)
                            val staged = resolveSafeTargetStatic(stageDir, name)
                            staged.parentFile?.mkdirs()
                            val isJsonFile = name.endsWith(".json", ignoreCase = true)
                            var entryBytes = 0L
                            FileOutputStream(staged).use { out ->
                                while (true) {
                                    val read = zis.read(buffer)
                                    if (read <= 0) break
                                    entryBytes += read
                                    totalExtractedBytes += read
                                    if (isJsonFile && entryBytes > maxJsonEntryBytes) {
                                        throw IOException("File JSON troppo grande nell'archivio: $name")
                                    }
                                    if (totalExtractedBytes > maxTotalUncompressedBytes) {
                                        throw IOException("Archivio di ripristino troppo grande (superato il limite di dimensione)")
                                    }
                                    out.write(buffer, 0, read)
                                }
                                runCatching { out.fd.sync() }
                            }
                            stagedEntries += name to staged

                            if (name.startsWith("databases/")) {
                                val dbName = name.removePrefix("databases/")
                                if (!dbName.contains('/') &&
                                    !dbName.endsWith("-wal") &&
                                    !dbName.endsWith("-shm") &&
                                    !dbName.endsWith("-journal")
                                ) {
                                    restoredDatabases += dbName
                                }
                            }
                        }
                        zis.closeEntry()
                    }
                }

                if (stagedEntries.isEmpty()) {
                    throw IOException("Archivio di ripristino vuoto o non valido")
                }
                val stagedByRelPath = stagedEntries.toMap()
                val stagedRecipesFile = stagedByRelPath["files/foglia_recipes.json"]
                    ?: throw IOException("Archivio di ripristino privo del file principale (files/foglia_recipes.json)")

                validateStagedRecipesJson(stagedRecipesFile)
                validateStagedManagedJson(
                    relPath = "files/foglia_prefs.json",
                    stagedByRelPath = stagedByRelPath
                ) { raw -> restoreValidationJson.decodeFromString<FogliaUserPrefs>(raw) }
                validateStagedManagedJson(
                    relPath = "files/foglia_shopping.json",
                    stagedByRelPath = stagedByRelPath
                ) { raw -> restoreValidationJson.decodeFromString<List<ShoppingItem>>(raw) }
                validateStagedManagedJson(
                    relPath = "files/foglia_timers.json",
                    stagedByRelPath = stagedByRelPath
                ) { raw -> restoreValidationJson.decodeFromString<List<ActiveTimer>>(raw) }

                val backedUpOriginals = mutableListOf<Pair<File, File>>()
                val createdLiveFiles = mutableListOf<File>()

                fun moveFile(src: File, dst: File) {
                    dst.parentFile?.mkdirs()
                    if (!src.renameTo(dst)) {
                        src.copyTo(dst, overwrite = true)
                        if (!src.delete()) {
                            throw IOException("Impossibile spostare ${src.absolutePath}")
                        }
                    }
                }

                try {
                    val dbDir = File(dataRoot, "databases")
                    for (dbName in restoredDatabases) {
                        for (suffix in listOf("-wal", "-shm", "-journal")) {
                            val sidecar = File(dbDir, "$dbName$suffix")
                            if (sidecar.exists()) {
                                val bak = resolveSafeTargetStatic(backupDir, "databases/$dbName$suffix")
                                moveFile(sidecar, bak)
                                backedUpOriginals += sidecar to bak
                            }
                        }
                    }

                    for ((relPath, stagedFile) in stagedEntries) {
                        val target = resolveSafeTargetStatic(dataRoot, relPath)
                        if (target.exists()) {
                            val bak = resolveSafeTargetStatic(backupDir, relPath)
                            moveFile(target, bak)
                            backedUpOriginals += target to bak
                        } else {
                            createdLiveFiles += target
                        }
                        moveFile(stagedFile, target)
                    }

                    // Remove stale managed Foglia files absent from the archive (with rollback protection)
                    for (managedRelPath in MANAGED_LIVE_FILES) {
                        if (managedRelPath in seenEntries) continue
                        val staleLive = resolveSafeTargetStatic(dataRoot, managedRelPath)
                        if (staleLive.exists()) {
                            val bak = resolveSafeTargetStatic(backupDir, managedRelPath)
                            moveFile(staleLive, bak)
                            backedUpOriginals += staleLive to bak
                        }
                    }
                } catch (swapError: Throwable) {
                    createdLiveFiles.forEach { runCatching { it.delete() } }
                    backedUpOriginals.asReversed().forEach { (liveTarget, bakCopy) ->
                        runCatching {
                            if (liveTarget.exists()) liveTarget.delete()
                            moveFile(bakCopy, liveTarget)
                        }
                    }
                    throw swapError
                }

                return stagedEntries.size
            } finally {
                runCatching { stageDir.deleteRecursively() }
                runCatching { backupDir.deleteRecursively() }
            }
        }

        @Throws(IOException::class)
        private fun validateStagedRecipesJson(recipesFile: File) {
            val raw = FileInputStream(recipesFile).use { AtomicJsonStorage.readStreamWithSizeLimit(it) }
            val decoded = runCatching { restoreValidationJson.decodeFromString<List<Recipe>>(raw) }.getOrElse {
                throw IOException("File ricette corrotto o non valido nell'archivio di ripristino", it)
            }
            val seenIds = HashSet<String>()
            decoded.forEachIndexed { idx, recipe ->
                val (valid, reason) = AtomicJsonStorage.validateAndSanitizeBackupRecipe(recipe, idx, seenIds)
                if (valid == null) {
                    throw IOException("File ricette non valido nell'archivio: ${reason ?: "ricetta #${idx + 1}"}")
                }
            }
        }

        @Throws(IOException::class)
        private fun <T> validateStagedManagedJson(
            relPath: String,
            stagedByRelPath: Map<String, File>,
            decode: (String) -> T
        ) {
            val primaryFile = stagedByRelPath[relPath] ?: return
            val primaryValid = runCatching {
                val raw = FileInputStream(primaryFile).use { AtomicJsonStorage.readStreamWithSizeLimit(it) }
                decode(raw)
            }.isSuccess
            if (primaryValid) return

            // If primary is corrupt but a valid .bak exists in the archive, heal staged primary from .bak
            val bakFile = stagedByRelPath["$relPath.bak"]
            if (bakFile != null) {
                val bakRaw = runCatching {
                    FileInputStream(bakFile).use { AtomicJsonStorage.readStreamWithSizeLimit(it) }
                }.getOrNull()
                if (bakRaw != null && runCatching { decode(bakRaw) }.isSuccess) {
                    bakFile.copyTo(primaryFile, overwrite = true)
                    return
                }
            }
            throw IOException("File non valido o corrotto nell'archivio di ripristino: $relPath")
        }

        private val restoreValidationJson = Json {
            ignoreUnknownKeys = true
            allowSpecialFloatingPointValues = true
        }

        private const val MAX_RESTORE_ENTRIES = 1000
        private const val MAX_RESTORE_TOTAL_BYTES = 150L * 1024L * 1024L
        private const val MAX_RESTORE_JSON_BYTES = 10L * 1024L * 1024L

        private val MANAGED_LIVE_FILES = listOf(
            "files/foglia_recipes.json",
            "files/foglia_recipes.json.bak",
            "files/foglia_recipes.json.tmp",
            "files/foglia_prefs.json",
            "files/foglia_prefs.json.bak",
            "files/foglia_prefs.json.tmp",
            "files/foglia_shopping.json",
            "files/foglia_shopping.json.bak",
            "files/foglia_shopping.json.tmp",
            "files/foglia_timers.json",
            "files/foglia_timers.json.bak",
            "files/foglia_timers.json.tmp"
        )
        private const val PROTOCOL_VERSION = 1
        private const val PATH_EXPORT = "export"
        private const val PATH_IMPORT = "import"
        private const val METHOD_PING = "ping"
        private const val METHOD_COMMIT_RESTORE = "commit_restore"
        private const val KEY_PROTOCOL_VERSION = "protocolVersion"
        private const val KEY_PACKAGE_NAME = "packageName"
        private const val KEY_VERSION_NAME = "versionName"
        private const val KEY_VERSION_CODE = "versionCode"
        private const val KEY_ESTIMATED_BYTES = "estimatedBytes"
        private const val KEY_OK = "ok"
        private const val KEY_ERROR = "error"
        private const val KEY_FILES_RESTORED = "filesRestored"
        private const val STAGING_ZIP_NAME = "apphub_restore_staging.zip"
        private const val EXPORT_ZIP_NAME = "apphub_export_staging.zip"
        private const val APPHUB_RELEASE_CERT_SHA256 =
            "f23b8a1655c118054bae73beb0a6aad36b82370c4febdc063d4f720a05e447a4"
    }
}
