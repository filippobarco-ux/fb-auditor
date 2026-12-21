// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import it.fb.auditor.R
import it.fb.auditor.data.Item
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** A JPEG ready to be embedded in PDF and Word as-is. */
class JpegImage(val bytes: ByteArray, val width: Int, val height: Int)

object ImagePrep {

    /** Annotated copy if present, otherwise the original photo. */
    fun source(dir: File, item: Item): File {
        val a = item.annotated?.let { File(dir, it) }
        return if (a != null && a.exists()) a else File(dir, item.file)
    }

    /** Decodes a photo upright (EXIF applied), longest side at most maxSide. */
    fun loadUpright(file: File, maxSide: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / (sample * 2) >= maxSide) sample *= 2
        val raw = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        val deg = exifDegrees(file)
        val upright = if (deg == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(deg) }, true)
            .also { if (it !== raw) raw.recycle() }
        val l = max(upright.width, upright.height)
        if (l > maxSide) {
            val f = maxSide.toFloat() / l
            Bitmap.createScaledBitmap(upright, (upright.width * f).roundToInt(), (upright.height * f).roundToInt(), true)
                .also { if (it !== upright) upright.recycle() }
        } else upright
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** Rotation stored in EXIF; 0 when the file has none or the format is not supported (e.g. some PNG). */
    fun exifDegrees(file: File): Float = try {
        when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (e: Exception) {
        0f
    }

    fun toJpeg(bmp: Bitmap, quality: Int): JpegImage {
        val bos = ByteArrayOutputStream()
        if (bmp.hasAlpha()) {
            // transparent PNG (screenshots, drawings): white background, otherwise JPEG turns it black
            val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
            flat.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            flat.recycle()
        } else {
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos)
        }
        return JpegImage(bos.toByteArray(), bmp.width, bmp.height)
    }

    /**
     * Reduces a photo just taken to the chosen quality (long side `target` px), in place and atomically.
     * EXIF date, camera and GPS data are kept; the image is stored upright.
     */
    fun resizeInPlace(file: File, target: Int): Boolean {
        val b = loadUpright(file, target) ?: return false
        val tmp = File(file.parentFile, ".tmp_q_" + file.name)
        return try {
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            b.recycle()
            try {
                val src = ExifInterface(file.absolutePath)
                val dst = ExifInterface(tmp.absolutePath)
                for (tag in KEEP_TAGS) src.getAttribute(tag)?.let { dst.setAttribute(tag, it) }
                dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                dst.saveAttributes()
            } catch (e: Exception) {
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true); tmp.delete()
            }
            true
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }

    /** Long side of a photo as stored (before EXIF rotation), 0 if unreadable. */
    fun longSide(file: File): Int {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        return max(o.outWidth, o.outHeight)
    }

    private val KEEP_TAGS = listOf(
        ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER
    )

    /** Report photo: 1600 px on the longest side, JPEG quality 80 (about 0.3 MB). */
    fun reportJpeg(dir: File, item: Item): JpegImage? {
        val b = loadUpright(source(dir, item), 1600) ?: return null
        val j = toJpeg(b, 80)
        b.recycle()
        return j
    }

    /** FBAu logo on a white background (PDF/Word header). */
    fun logoJpeg(ctx: Context): JpegImage? = try {
        val src = BitmapFactory.decodeResource(ctx.resources, R.drawable.fbau_logo)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        src.recycle()
        val j = toJpeg(out, 90)
        out.recycle()
        j
    } catch (e: Exception) {
        null
    }
}
