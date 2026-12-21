// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import android.content.Context

enum class ThemeMode { AUTO, LIGHT, DARK }

/**
 * Photo size: share of the pixels the camera gives to the app (adapts to every phone),
 * never below 1600 px on the long side; BASIC = 1600 px fixed.
 */
enum class PhotoQuality(val pixelShare: Double) {
    MAX(1.0), HIGH(0.8), MEDIUM(0.5), LOW(0.25), BASIC(0.0);

    /** Target long side in px for a photo whose long side is `longSide`; null = keep as is. */
    fun targetLongSide(longSide: Int): Int? {
        if (this == MAX) return null
        val t = if (this == BASIC) MIN_SIDE else maxOf(MIN_SIDE, (longSide * Math.sqrt(pixelShare)).toInt())
        return if (t < longSide * 0.98) t else null
    }

    companion object {
        const val MIN_SIDE = 1600
    }
}

class AppSettings(ctx: Context) {
    private val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(p.getString("theme", "AUTO") ?: "AUTO") }.getOrDefault(ThemeMode.AUTO)
        set(v) {
            p.edit().putString("theme", v.name).apply()
        }

    /** Name and surname of the person carrying out the inspections (pre-filled in each new survey). */
    var auditorName: String
        get() = p.getString("auditor", "") ?: ""
        set(v) {
            p.edit().putString("auditor", v.trim()).apply()
        }

    /** false until the welcome dialog has been closed once. */
    var firstRunDone: Boolean
        get() = p.getBoolean("first_run_done", false)
        set(v) {
            p.edit().putBoolean("first_run_done", v).apply()
        }

    /** App language tag ("it", "en", "de"); empty = automatic (phone language). Also used for report headings and dictation. */
    var appLang: String
        get() = p.getString(KEY_APP_LANG, "") ?: ""
        set(v) {
            p.edit().putString(KEY_APP_LANG, v).commit()
        }

    companion object {
        const val PREFS = "fbau_settings"
        const val KEY_APP_LANG = "app_lang"
    }

    /** Photo size preset (default: High). */
    var photoQuality: PhotoQuality
        get() = runCatching { PhotoQuality.valueOf(p.getString("photo_quality", "HIGH") ?: "HIGH") }.getOrDefault(PhotoQuality.HIGH)
        set(v) {
            p.edit().putString("photo_quality", v.name).apply()
        }

    /** Preferred hand: "R" or "L". Every new survey starts with it. */
    var hand: String
        get() = if (p.getString("hand", "R") == "L") "L" else "R"
        set(v) {
            p.edit().putString("hand", if (v == "L") "L" else "R").apply()
        }

    /** Flash: 0 = off, 1 = auto, 2 = on (set once, remembered). */
    var flashMode: Int
        get() = p.getInt("flash", 1).coerceIn(0, 2)
        set(v) {
            p.edit().putInt("flash", v.coerceIn(0, 2)).apply()
        }

    /** Start dictation automatically after each shot (off by default: the user chooses Dictate / Type / Next). */
    var autoDictation: Boolean
        get() = p.getBoolean("auto_dictation", false)
        set(v) {
            p.edit().putBoolean("auto_dictation", v).apply()
        }

    /** true = front camera (remembered). */
    var frontCamera: Boolean
        get() = p.getBoolean("front_camera", false)
        set(v) {
            p.edit().putBoolean("front_camera", v).apply()
        }

    /** Screen flash for the front camera (off / on; the front camera has no "auto"). */
    var frontFlash: Boolean
        get() = p.getBoolean("front_flash", false)
        set(v) {
            p.edit().putBoolean("front_flash", v).apply()
        }

    /** Rule-of-thirds grid on the camera preview (off by default). */
    var grid: Boolean
        get() = p.getBoolean("grid", false)
        set(v) {
            p.edit().putBoolean("grid", v).apply()
        }

    /** Short vibration when the spirit level enters the tolerance (on by default). */
    var levelHaptic: Boolean
        get() = p.getBoolean("level_haptic", true)
        set(v) {
            p.edit().putBoolean("level_haptic", v).apply()
        }

    /** Spirit level calibration: sensor bias on the screen axes (m/s²) and date; 0 = not calibrated. */
    val levelBiasX: Float get() = p.getFloat("level_bias_x", 0f)
    val levelBiasY: Float get() = p.getFloat("level_bias_y", 0f)
    val levelCalibratedMs: Long get() = p.getLong("level_cal_ms", 0L)

    fun setLevelCalibration(bx: Float, by: Float) {
        p.edit().putFloat("level_bias_x", bx).putFloat("level_bias_y", by)
            .putLong("level_cal_ms", System.currentTimeMillis()).apply()
    }

    fun resetLevelCalibration() {
        p.edit().remove("level_bias_x").remove("level_bias_y").remove("level_cal_ms").apply()
    }
}
