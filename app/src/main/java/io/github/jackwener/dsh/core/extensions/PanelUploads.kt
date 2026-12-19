package io.github.jackwener.dsh.core.extensions

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom

/**
 * Files a plugin panel's `FilePicker` hands to the plugin (ENGINE-CONTRACT §2.9).
 *
 * The user picks through the system picker; each pick is copied to `<cacheDir>/panel-uploads/<random8>/<name>`, which the
 * `:engine` process (same uid) can read, and only that absolute path goes to the plugin. The `content://` Uri and the
 * file's original location never leave the app. A pick is at most [MAX_BYTES] and a pick action at most [MAX_FILES]
 * files; the copies are deleted after [MAX_AGE_MS] (at app start and at engine start).
 */
object PanelUploads {
    const val DIR = "panel-uploads"
    const val MAX_BYTES = 25L * 1024 * 1024
    const val MAX_FILES = 10
    const val MAX_AGE_MS = 24L * 60 * 60 * 1000
    private const val NAME_MAX = 120

    /** How one pick ended: the staged [Staged.file], or why nothing was sent for it. */
    sealed interface Result {
        data class Staged(val file: File) : Result
        data class TooLarge(val name: String) : Result
        data class Failed(val name: String) : Result
    }

    fun root(context: Context) = File(context.cacheDir, DIR)

    /**
     * A file name that is safe to create under the pick directory: no path (either separator), no control or
     * reserved characters, no leading dots, at most [NAME_MAX] characters (the extension is kept when it is cut).
     */
    fun sanitizeName(raw: String?): String {
        val base = (raw ?: "").substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f\\u007f-\\u009f:*?\"<>|]"), "_")
            .trim().trimStart('.').trim()
        if (base.isEmpty()) return "upload"
        if (base.length <= NAME_MAX) return base
        val dot = base.lastIndexOf('.')
        val ext = if (dot > 0 && base.length - dot <= 16) base.substring(dot) else ""
        return base.take(NAME_MAX - ext.length) + ext
    }

    /** Eight lowercase hex characters from a secure source: the pick directory name (not guessable by other apps). */
    fun randomId(random: SecureRandom = SecureRandom()): String =
        ByteArray(4).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    /**
     * Copies [input] to [dest], stopping with false (and deleting the partial file) as soon as more than [max]
     * bytes have been read. The size the provider reports is not trusted.
     */
    fun copyLimited(input: InputStream, dest: File, max: Long = MAX_BYTES): Boolean {
        var total = 0L
        val ok = dest.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > max) return@use false
                out.write(buf, 0, n)
            }
            true
        }
        if (!ok) dest.delete()
        return ok
    }

    /** Deletes the pick directories under [root] whose last change is older than [maxAgeMs]. Returns how many went. */
    fun purge(root: File, now: Long = System.currentTimeMillis(), maxAgeMs: Long = MAX_AGE_MS): Int {
        var removed = 0
        root.listFiles().orEmpty().forEach { entry ->
            if (now - entry.lastModified() > maxAgeMs && entry.deleteRecursively()) removed++
        }
        return removed
    }

    fun purge(context: Context) = runCatching { purge(root(context)) }.getOrDefault(0)

    /** Copies [uri] into its own pick directory, off the main thread. */
    suspend fun stage(context: Context, uri: Uri): Result = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        val clean = sanitizeName(name ?: uri.lastPathSegment)
        if (size > MAX_BYTES) return@withContext Result.TooLarge(clean)
        val dir = File(root(context), randomId()).apply { mkdirs() }
        val file = File(dir, clean)
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("cannot open")
            val ok = input.use { copyLimited(it, file) }
            if (!ok) { dir.deleteRecursively(); Result.TooLarge(clean) } else Result.Staged(file)
        } catch (e: Exception) {
            dir.deleteRecursively()
            Result.Failed(clean)
        }
    }
}
