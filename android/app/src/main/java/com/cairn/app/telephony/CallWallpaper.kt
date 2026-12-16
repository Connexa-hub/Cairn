package com.cairn.app.telephony

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The user's call-screen wallpaper (photo or looping video), copied into
 * app-private storage so the in-call UI can always read it — including
 * over the lock screen, long after the picker's Uri grant is gone.
 *
 * Settings flow:
 * ```
 * val imported = CallWallpaper.import(context, uri)   // (path, isVideo)
 * if (imported != null) prefs.setCallWallpaper(imported.first, imported.second)
 * CallWallpaper.clear(context); prefs.setCallWallpaper(null, false)
 * ```
 */
object CallWallpaper {

    private const val PREFIX = "call_wallpaper"
    private const val MAX_IMAGE_BYTES = 32L * 1024 * 1024
    private const val MAX_VIDEO_BYTES = 256L * 1024 * 1024

    /**
     * Copy the picked image/video [uri] to `filesDir/call_wallpaper.*`.
     * Returns (absolute path, isVideo), or null when the Uri is unreadable,
     * empty, not image/video, or implausibly large. Any previous wallpaper
     * file is replaced only after the new copy succeeds.
     */
    suspend fun `import`(context: Context, uri: Uri): Pair<String, Boolean>? =
        importWallpaper(context, uri)

    /** Alias for [import] for call sites that prefer not to use backticks. */
    suspend fun importWallpaper(context: Context, uri: Uri): Pair<String, Boolean>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val appContext = context.applicationContext
                val resolver = appContext.contentResolver
                val mime = resolver.getType(uri)?.lowercase()
                val isVideo = when {
                    mime?.startsWith("video/") == true -> true
                    mime?.startsWith("image/") == true -> false
                    else -> {
                        // Some providers report no/generic MIME; fall back
                        // to the display-name extension.
                        val ext = displayNameExtension(appContext, uri)
                        when {
                            ext in VIDEO_EXTENSIONS -> true
                            ext in IMAGE_EXTENSIONS -> false
                            else -> return@runCatching null
                        }
                    }
                }
                val extension = extensionFor(mime, displayNameExtension(appContext, uri), isVideo)
                val maxBytes = if (isVideo) MAX_VIDEO_BYTES else MAX_IMAGE_BYTES

                val dir = appContext.filesDir
                val temp = File(dir, "$PREFIX.tmp")
                val target = File(dir, "$PREFIX.$extension")
                var copied = 0L
                val input = resolver.openInputStream(uri) ?: return@runCatching null
                input.use { stream ->
                    temp.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            copied += read
                            if (copied > maxBytes) {
                                temp.delete()
                                return@runCatching null
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
                if (copied == 0L) {
                    temp.delete()
                    return@runCatching null
                }
                // Replace atomically-ish: move temp into place, then drop
                // any stale wallpaper with a different extension.
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                dir.listFiles()
                    ?.filter { it.name.startsWith("$PREFIX.") && it != target }
                    ?.forEach { it.delete() }
                target.absolutePath to isVideo
            }.getOrNull()
        }

    /** Delete the stored wallpaper file(s). Caller clears the preference. */
    fun clear(context: Context) {
        runCatching {
            context.applicationContext.filesDir.listFiles()
                ?.filter { it.name == PREFIX || it.name.startsWith("$PREFIX.") }
                ?.forEach { it.delete() }
        }
    }

    /** The stored wallpaper file for a saved [path], if it still exists. */
    fun fileFor(path: String?): File? =
        path?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isFile && it.length() > 0 }

    private fun displayNameExtension(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.substringAfterLast('.', "")
                            ?.lowercase()?.takeIf { it.isNotBlank() }
                    } else null
                }
        }.getOrNull()

    private fun extensionFor(mime: String?, nameExtension: String?, isVideo: Boolean): String {
        val fromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.lowercase()
        val candidate = fromMime ?: nameExtension
        val allowed = if (isVideo) VIDEO_EXTENSIONS else IMAGE_EXTENSIONS
        return candidate?.takeIf { it in allowed } ?: if (isVideo) "mp4" else "jpg"
    }

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "mkv", "webm", "3gp", "m4v", "avi")
}
