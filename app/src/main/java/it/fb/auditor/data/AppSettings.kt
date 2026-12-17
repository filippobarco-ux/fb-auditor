// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import android.content.Context

enum class ThemeMode { AUTO, LIGHT, DARK }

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

    /** Start dictation automatically after each shot (off by default: the user chooses Dictate / Type / Next). */
    var autoDictation: Boolean
        get() = p.getBoolean("auto_dictation", false)
        set(v) {
            p.edit().putBoolean("auto_dictation", v).apply()
        }
}
