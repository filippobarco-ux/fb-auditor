// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Copies a file where it can be taken with the USB cable. */
object UsbExport {

    /**
     * Android 10+: Download/FBAu (no permission needed; an existing name gets a number).
     * Android 8–9: the app folder Android/data/it.fb.auditor/files/FBAu.
     * Returns the folder as the user sees it from the PC.
     */
    fun save(ctx: Context, src: File, mime: String = "application/zip"): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, src.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FBAu")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Download/FBAu")
            try {
                cr.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
                    ?: throw IllegalStateException("Download/FBAu")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                cr.update(uri, values, null, null)
            } catch (e: Exception) {
                cr.delete(uri, null, null)
                throw e
            }
            return Environment.DIRECTORY_DOWNLOADS + "/FBAu"
        }
        val dir = File(ctx.getExternalFilesDir(null), "FBAu").apply { mkdirs() }
        src.copyTo(File(dir, src.name), overwrite = true)
        return "Android/data/" + ctx.packageName + "/files/FBAu"
    }
}
