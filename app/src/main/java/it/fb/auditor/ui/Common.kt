// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.content.Context
import android.os.Environment
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import it.fb.auditor.R
import it.fb.auditor.data.Survey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Small photo preview, decoded off the main thread and rotated per EXIF. */
@Composable
fun Thumbnail(file: File, modifier: Modifier) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, file, file.lastModified()) {
        value = withContext(Dispatchers.IO) { decodeThumb(file, 256) }
    }
    val b = bmp
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (b != null) Image(bitmap = b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        if (file.name.endsWith(".mp4")) Text("▶", color = Color.White, style = MaterialTheme.typography.headlineMedium)
    }
}

private fun videoFrame(file: File, maxSide: Int): ImageBitmap? = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(file.absolutePath)
    val frame = r.getFrameAtTime(0)
    r.release()
    frame?.let {
        val f = maxSide.toFloat() / maxOf(it.width, it.height)
        (if (f < 1f) Bitmap.createScaledBitmap(it, (it.width * f).toInt(), (it.height * f).toInt(), true) else it).asImageBitmap()
    }
} catch (e: Exception) {
    null
}

private fun decodeThumb(file: File, maxSide: Int): ImageBitmap? = if (file.name.endsWith(".mp4")) videoFrame(file, maxSide) else try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
    val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    val deg = when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val out: Bitmap = if (deg == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true)
    out.asImageBitmap()
} catch (e: Exception) {
    null
}

/** Human-readable position status of a survey. */
fun positionText(ctx: Context, s: Survey): String {
    val p = s.position
    return when {
        s.positionStatus == "gps" && p != null -> ctx.getString(R.string.pos_gps, p.accuracyM.roundToInt())
        s.positionStatus == "ultima_nota" && p != null -> ctx.getString(
            R.string.pos_last,
            SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(p.timeMs)),
            p.accuracyM.roundToInt()
        )
        s.positionStatus == "non_disponibile" -> ctx.getString(R.string.pos_none)
        else -> ctx.getString(R.string.pos_missing)
    }
}

/** Folder path as seen from a PC over USB, e.g. "Internal storage/Android/data/it.fb.auditor/files/sopralluoghi". */
@Suppress("DEPRECATION")
fun friendlyPath(ctx: Context, f: File): String {
    val root = Environment.getExternalStorageDirectory().absolutePath
    val p = f.absolutePath
    return if (p.startsWith(root)) ctx.getString(R.string.internal_storage) + p.substring(root.length) else p
}
