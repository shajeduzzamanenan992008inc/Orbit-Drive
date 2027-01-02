package ai.orbitdrive.agent.overlay

import ai.orbitdrive.agent.BuildConfig
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Manages optional local user-imported converted Prismatic cursor packs inside app-private storage.
 *
 * Licensing note: DIM v3.2 - Prismatic (Premium) by TheBlueGuy07 has no bundled public
 * redistribution license, so Orbit-Drive does NOT bundle proprietary cursor binaries in the APK.
 * Users with authorized local files may convert them using `tools/convert_prismatic_cursors.py`
 * and import the resulting ZIP via Android's zero-permission SAF picker.
 */
object PrismaticCursorPackManager {
    private const val PACK_DIR_NAME = "prismatic_cursor_pack"
    private const val MANIFEST_FILE = "manifest.json"
    private const val MAX_ZIP_ENTRIES = 128
    private const val MAX_TOTAL_UNZIPPED_BYTES = 24L * 1024L * 1024L
    private const val MAX_SINGLE_FILE_BYTES = 4L * 1024L * 1024L
    private const val BITMAP_CACHE_BYTES = 8 * 1024 * 1024

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var loadedManifest: CursorPackManifest? = null

    @Volatile
    private var packRootDir: File? = null

    @Volatile
    private var packFromAssets: Boolean = false

    private val bitmapCache = object : LruCache<String, Bitmap>(BITMAP_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    data class ImportResult(
        val ok: Boolean,
        val message: String,
        val manifest: CursorPackManifest? = null
    )

    fun currentManifest(): CursorPackManifest? = loadedManifest

    fun isUsingBundledSideloadPack(): Boolean = packFromAssets && loadedManifest != null

    fun ensureLoaded(context: Context): CursorPackManifest? {
        loadedManifest?.let { return it }
        val appCtx = context.applicationContext
        val dir = File(appCtx.filesDir, PACK_DIR_NAME)
        val manifestFile = File(dir, MANIFEST_FILE)
        if (manifestFile.isFile) {
            runCatching {
                val parsed = json.decodeFromString(CursorPackManifest.serializer(), manifestFile.readText(Charsets.UTF_8))
                if (validateManifest(parsed) != null) return@runCatching null
                packRootDir = dir
                packFromAssets = false
                loadedManifest = parsed
                parsed
            }.getOrNull()?.let { return it }
        }
        // Sideload-ONLY fallback: auto-load the user's bundled uploaded Prismatic cursor pack
        // (with Working In Background v3.2 as default) strictly when ENABLE_SCREEN_CONTROL is true.
        if (BuildConfig.ENABLE_SCREEN_CONTROL) {
            return runCatching {
                val raw = appCtx.assets.open("$PACK_DIR_NAME/$MANIFEST_FILE").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parsed = json.decodeFromString(CursorPackManifest.serializer(), raw)
                if (validateManifest(parsed) != null) return@runCatching null
                packRootDir = null
                packFromAssets = true
                loadedManifest = parsed
                parsed
            }.getOrNull()
        }
        return null
    }

    fun validateManifest(manifest: CursorPackManifest): String? {
        if (manifest.schemaVersion != 1) return "Unsupported pack schema version: ${manifest.schemaVersion}"
        if (manifest.assets.isEmpty()) return "Pack manifest contains zero cursor assets."
        for (a in manifest.assets) {
            if (a.frameWidth !in 1..512 || a.frameHeight !in 1..512) {
                return "Invalid frame dimensions for ${a.id}: ${a.frameWidth}x${a.frameHeight}"
            }
            if (a.atlasColumns <= 0 || a.atlasRows <= 0 || a.uniqueFrameCount <= 0) {
                return "Invalid atlas layout for ${a.id}"
            }
            if (a.sequence.isEmpty()) return "Empty animation sequence for ${a.id}"
            if (a.atlasPath.contains("..") || a.atlasPath.startsWith("/")) {
                return "Unsafe atlas path rejected: ${a.atlasPath}"
            }
        }
        return null
    }

    /**
     * Resolves the best matching converted [CursorAtlasAsset] for [role] and [settings].
     * Returns null if no local pack is imported (caller seamlessly uses procedural Prismatic renderer).
     */
    fun resolveAsset(
        role: PrismaticCursorRole,
        settings: PrismaticCursorSettings,
        manifest: CursorPackManifest? = loadedManifest
    ): CursorAtlasAsset? {
        val m = manifest ?: return null
        val candidates = m.assets.filter { it.role.equals(role.wireId, ignoreCase = true) }
        if (candidates.isEmpty()) return null

        val preferredVariant = settings.variantFor(role)
        if (settings.preferStaticVariants || settings.reducedMotion) {
            candidates.firstOrNull {
                it.group == "bonus_static" && it.variantId == preferredVariant
            }?.let { return it }
            candidates.firstOrNull { it.group == "bonus_static" }?.let { return it }
        }
        if (preferredVariant != "default") {
            candidates.firstOrNull { it.variantId == preferredVariant }?.let { return it }
        }
        return candidates.firstOrNull { it.group == "primary" } ?: candidates.first()
    }

    fun getAtlasBitmap(context: Context, asset: CursorAtlasAsset): Bitmap? {
        val cacheKey = "${asset.id}:${asset.atlasSha256}"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
            bitmapCache.remove(cacheKey)
        }
        if (asset.atlasPath.contains("..") || asset.atlasPath.startsWith("/")) return null
        if (packFromAssets) {
            return runCatching {
                val bytes = context.applicationContext.assets.open("$PACK_DIR_NAME/${asset.atlasPath}").use { it.readBytes() }
                if (asset.atlasSha256.isNotBlank() && sha256Hex(bytes) != asset.atlasSha256) {
                    return@runCatching null
                }
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { bmp ->
                    bitmapCache.put(cacheKey, bmp)
                }
            }.getOrNull()
        }
        val root = packRootDir ?: File(context.applicationContext.filesDir, PACK_DIR_NAME)
        val file = File(root, asset.atlasPath).canonicalFile
        val rootCanonical = root.canonicalFile
        if (!file.path.startsWith(rootCanonical.path + File.separator) || !file.isFile) {
            return null
        }
        return runCatching {
            val bytes = file.readBytes()
            if (asset.atlasSha256.isNotBlank() && sha256Hex(bytes) != asset.atlasSha256) {
                return@runCatching null
            }
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { bmp ->
                bitmapCache.put(cacheKey, bmp)
            }
        }.getOrNull()
    }

    /**
     * Imports a deterministic ZIP produced by `tools/convert_prismatic_cursors.py` using SAF URI.
     * Guards against ZIP slip, oversized archives, missing manifest, and SHA-256 mismatches.
     */
    fun importPackZip(context: Context, zipUri: Uri): ImportResult {
        val appCtx = context.applicationContext
        val staging = File(appCtx.cacheDir, "prismatic_import_staging_${System.nanoTime()}")
        staging.mkdirs()
        return try {
            val input = appCtx.contentResolver.openInputStream(zipUri)
                ?: return ImportResult(false, "Could not open selected cursor pack.")
            var entryCount = 0
            var totalBytes = 0L
            val stagingCanon = staging.canonicalFile
            input.use { stream ->
                ZipInputStream(stream).use { zis ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        entryCount++
                        if (entryCount > MAX_ZIP_ENTRIES) {
                            return ImportResult(false, "Pack rejected: too many files ($entryCount).")
                        }
                        val name = entry.name.replace('\\', '/')
                        if (name.startsWith("/") || name.contains("..")) {
                            return ImportResult(false, "Pack rejected: unsafe entry path '$name'.")
                        }
                        if (entry.isDirectory) {
                            File(staging, name).mkdirs()
                            zis.closeEntry()
                            continue
                        }
                        if (!name.endsWith(".json") && !name.endsWith(".png")) {
                            zis.closeEntry()
                            continue
                        }
                        val target = File(staging, name).canonicalFile
                        if (!target.path.startsWith(stagingCanon.path + File.separator)) {
                            return ImportResult(false, "Pack rejected: path escapes sandbox.")
                        }
                        target.parentFile?.mkdirs()
                        var entryBytes = 0L
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = zis.read(buffer)
                                if (n <= 0) break
                                entryBytes += n
                                totalBytes += n
                                if (entryBytes > MAX_SINGLE_FILE_BYTES || totalBytes > MAX_TOTAL_UNZIPPED_BYTES) {
                                    return ImportResult(false, "Pack rejected: exceeds safe size limit.")
                                }
                                out.write(buffer, 0, n)
                            }
                        }
                        zis.closeEntry()
                    }
                }
            }
            val manifestFile = File(staging, MANIFEST_FILE)
            if (!manifestFile.isFile) {
                return ImportResult(false, "Pack missing manifest.json (run tools/convert_prismatic_cursors.py).")
            }
            val manifest = json.decodeFromString(CursorPackManifest.serializer(), manifestFile.readText(Charsets.UTF_8))
            val err = validateManifest(manifest)
            if (err != null) return ImportResult(false, err)

            // Verify every declared atlas exists and matches SHA-256
            for (asset in manifest.assets) {
                val atlasFile = File(staging, asset.atlasPath).canonicalFile
                if (!atlasFile.path.startsWith(stagingCanon.path + File.separator) || !atlasFile.isFile) {
                    return ImportResult(false, "Pack missing atlas: ${asset.atlasPath}")
                }
                if (asset.atlasSha256.isNotBlank() && sha256Hex(atlasFile.readBytes()) != asset.atlasSha256) {
                    return ImportResult(false, "Checksum mismatch for ${asset.atlasPath}")
                }
            }

            val dest = File(appCtx.filesDir, PACK_DIR_NAME)
            val backup = File(appCtx.filesDir, "${PACK_DIR_NAME}_old")
            if (backup.exists()) backup.deleteRecursively()
            if (dest.exists()) dest.renameTo(backup)
            val moved = staging.renameTo(dest)
            if (!moved) {
                staging.copyRecursively(dest, overwrite = true)
            }
            if (backup.exists()) backup.deleteRecursively()

            clearCache()
            packRootDir = dest
            packFromAssets = false
            loadedManifest = manifest
            PrismaticCursorPreferences.recordImportedPack(appCtx, manifest.themeName, manifest.totalAssetCount)
            ImportResult(true, "Imported ${manifest.totalAssetCount} Prismatic cursor assets locally.", manifest)
        } catch (t: Throwable) {
            ImportResult(false, "Import failed: ${t.javaClass.simpleName}")
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    fun removeImportedPack(context: Context) {
        val dest = File(context.applicationContext.filesDir, PACK_DIR_NAME)
        if (dest.exists()) dest.deleteRecursively()
        clearCache()
        loadedManifest = null
        packRootDir = null
        packFromAssets = false
        PrismaticCursorPreferences.recordImportedPack(context, "", 0)
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            clearCache()
        }
    }

    fun clearCache() {
        bitmapCache.evictAll()
    }

    fun release() {
        clearCache()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }
}
