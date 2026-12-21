// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.util.Locale

/**
 * Copies photos and videos chosen from the gallery or shared by another app (WhatsApp, Files…)
 * into the survey folder, byte for byte: same resolution, quality and EXIF as the original.
 * Runs on a background thread.
 */
object Importer {

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "heic", "heif", "webp")
    private val VIDEO_EXT = setOf("mp4", "3gp", "mov", "mkv", "webm", "m4v")

    /** Copies the files; numbers continue from the survey counters. Files that cannot be read are skipped. */
    fun copy(ctx: Context, mediaDir: File, s: Survey, uris: List<Uri>): List<Imported> {
        var photo = s.nextPhoto
        var video = s.nextVideo
        val out = ArrayList<Imported>()
        val now = System.currentTimeMillis()
        for (uri in uris) {
            val mime = ctx.contentResolver.getType(uri)?.lowercase(Locale.ROOT)
            val ext = extension(ctx, uri, mime)
            val isVideo = mime?.startsWith("video/") == true || (mime == null && ext in VIDEO_EXT)
            val isImage = mime?.startsWith("image/") == true || (mime == null && ext in IMAGE_EXT)
            if (!isVideo && !isImage) continue
            val name = if (isVideo) FileNames.video(now, video, ext ?: "mp4") else FileNames.photo(now, photo, ext ?: "jpg")
            val tmp = File(mediaDir, ".imp_$name")
            try {
                val input = ctx.contentResolver.openInputStream(uri) ?: continue
                input.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                if (tmp.length() == 0L) {
                    tmp.delete(); continue
                }
                val target = File(mediaDir, name)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true); tmp.delete()
                }
                if (isVideo) out += Imported(ItemType.VIDEO, video++, "media/$name")
                else out += Imported(ItemType.PHOTO, photo++, "media/$name")
            } catch (e: Exception) {
                tmp.delete()
            }
        }
        return out
    }

    private fun extension(ctx: Context, uri: Uri, mime: String?): String? {
        val fromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.lowercase(Locale.ROOT)
        if (!fromMime.isNullOrBlank()) return if (fromMime == "jpeg") "jpg" else fromMime
        val name = try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        } ?: uri.lastPathSegment
        val e = name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
        return if (e.isNullOrBlank() || e.length > 5) null else if (e == "jpeg") "jpg" else e
    }

    /** MIME type to share a file with (photos may be PNG/HEIC when imported). */
    fun mimeOf(file: File): String {
        val e = file.extension.lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(e)
            ?: if (e in VIDEO_EXT) "video/*" else "image/*"
    }
}
