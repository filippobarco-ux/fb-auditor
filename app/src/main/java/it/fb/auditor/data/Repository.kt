// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * One folder per survey: survey.json + media/.
 * Every write is atomic (temp file + rename): either the new version or the previous one, never a corrupt file.
 */
class Repository(ctx: Context) {
    val root: File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "sopralluoghi").apply { mkdirs() }
    private val prefs = ctx.getSharedPreferences("fbau_state", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Pair<File, Survey>? = null
    private val saveRunnable = Runnable { flush() }

    fun mediaDir(dir: File): File = File(dir, "media").apply { mkdirs() }

    fun listSurveys(): List<Pair<File, Survey>> =
        (root.listFiles() ?: emptyArray())
            .filter { it.isDirectory && File(it, "survey.json").exists() }
            .mapNotNull { d -> load(d)?.let { d to it } }
            .sortedByDescending { it.second.startMs }

    /** Loads a survey and re-attaches photos that were saved to disk but not yet recorded (e.g. app killed in between). */
    fun load(dir: File): Survey? {
        val s = try {
            Survey.fromJson(JSONObject(File(dir, "survey.json").readText()))
        } catch (e: Exception) {
            return null
        }
        val known = s.items.map { it.file.substringAfterLast('/') }.toSet()
        val orphans = (File(dir, "media").listFiles() ?: emptyArray())
            .filter { it.name !in known && FileNames.PHOTO_REGEX.matches(it.name) }
            .sortedBy { it.name }
        if (orphans.isEmpty()) return s
        var order = s.items.maxOfOrNull { it.order } ?: 0
        val recovered = orphans.map { f ->
            val n = FileNames.PHOTO_REGEX.find(f.name)!!.groupValues[1].toInt()
            Item(
                id = UUID.randomUUID().toString(), type = "foto", number = n,
                file = "media/${f.name}", timeMs = f.lastModified(), order = ++order
            )
        }
        val fixed = s.copy(
            items = s.items + recovered,
            nextPhoto = maxOf(s.nextPhoto, (recovered.maxOf { it.number }) + 1),
            updatedMs = System.currentTimeMillis()
        )
        saveNow(dir, fixed)
        return fixed
    }

    fun create(title: String, client: String?, site: String?, auditor: String?, attendees: String? = null): Pair<File, Survey> {
        val now = System.currentTimeMillis()
        val base = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now)) + "_" + slug(title)
        var dir = File(root, base)
        var i = 2
        while (dir.exists()) dir = File(root, "${base}_${i++}")
        mediaDir(dir)
        val s = Survey(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            client = client?.trim()?.ifBlank { null },
            site = site?.trim()?.ifBlank { null },
            technician = auditor?.trim()?.ifBlank { null },
            attendees = attendees?.trim()?.ifBlank { null },
            startMs = now,
            updatedMs = now
        )
        saveNow(dir, s)
        return dir to s
    }

    /** Permanently deletes a survey folder (photos, data, reports). */
    fun delete(dir: File) {
        if (pending?.first == dir) {
            handler.removeCallbacks(saveRunnable)
            pending = null
        }
        if (activeDir == dir) {
            activeDir = null
            sessionOpen = false
        }
        dir.deleteRecursively()
    }

    fun outDir(dir: File): File = File(dir, "out").apply { mkdirs() }

    /** Immediate atomic write (photos, dictation results, position). */
    fun saveNow(dir: File, s: Survey) {
        if (pending?.first == dir) {
            handler.removeCallbacks(saveRunnable)
            pending = null
        }
        val target = File(dir, "survey.json")
        val tmp = File(dir, "survey.json.tmp")
        FileOutputStream(tmp).use {
            it.write(s.toJson().toString(2).toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Debounced write while typing: 500 ms after the last change. */
    fun scheduleSave(dir: File, s: Survey) {
        pending = dir to s
        handler.removeCallbacks(saveRunnable)
        handler.postDelayed(saveRunnable, 500)
    }

    /** Writes any pending change now (called on pause, close, screen change). */
    fun flush() {
        handler.removeCallbacks(saveRunnable)
        val p = pending ?: return
        pending = null
        saveNow(p.first, p.second)
    }

    /** Survey currently open (for recovery after the app was closed by the system). */
    var activeDir: File?
        get() = prefs.getString("active", null)?.let { File(it) }?.takeIf { File(it, "survey.json").exists() }
        set(v) {
            prefs.edit().putString("active", v?.absolutePath).commit()
        }

    /** true while a survey is open and was not closed with "Close". */
    var sessionOpen: Boolean
        get() = prefs.getBoolean("session_open", false)
        set(v) {
            prefs.edit().putBoolean("session_open", v).commit()
        }

    private fun slug(title: String): String {
        val plain = Normalizer.normalize(title.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return plain.replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "sopralluogo" }
    }
}
