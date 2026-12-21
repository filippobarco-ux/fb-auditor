// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
//
// This program is free software: you can redistribute it and/or modify it under the terms of the
// GNU General Public License as published by the Free Software Foundation, either version 3 of the
// License, or (at your option) any later version. It is distributed WITHOUT ANY WARRANTY.
// See <https://www.gnu.org/licenses/>.
package it.fb.auditor

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.content.res.Configuration
import java.util.Locale
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import it.fb.auditor.data.AppSettings
import it.fb.auditor.data.Repository
import it.fb.auditor.data.Survey
import it.fb.auditor.data.ThemeMode
import it.fb.auditor.device.Dictation
import it.fb.auditor.device.LocationHelper
import it.fb.auditor.ui.CaptureScreen
import it.fb.auditor.data.SurveyOps
import it.fb.auditor.ui.AnnotateScreen
import it.fb.auditor.ui.HelpScreen
import it.fb.auditor.ui.WelcomeDialog
import it.fb.auditor.ui.ReviewScreen
import it.fb.auditor.ui.SurveyListScreen
import it.fb.auditor.ui.ShareDialog
import it.fb.auditor.data.Importer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import it.fb.auditor.ui.theme.FBAuditorTheme
import java.io.File

class MainActivity : ComponentActivity() {
    lateinit var repo: Repository
    lateinit var settings: AppSettings
    lateinit var location: LocationHelper
    lateinit var dictation: Dictation

    /** Set by the capture screen: volume keys and Bluetooth selfie remotes take a photo. */
    var onShutter: (() -> Unit)? = null

    /** Photos/videos shared to FBAu by another app (WhatsApp, Gallery, Files), waiting for the user to choose where. */
    var pendingShare by mutableStateOf<List<Uri>?>(null)

    /** Incremented when permissions change, so the camera and GPS are started again. */
    var permTick by mutableIntStateOf(0)
        private set

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permTick++ }

    /** Applies the language chosen in Settings (empty = phone language) to the whole app. */
    override fun attachBaseContext(newBase: Context) {
        val tag = newBase.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE)
            .getString(AppSettings.KEY_APP_LANG, "") ?: ""
        if (tag.isBlank()) {
            Locale.setDefault(android.content.res.Resources.getSystem().configuration.locales[0])
            super.attachBaseContext(newBase)
            return
        }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)   // dates, dictation language, report
        val conf = Configuration(newBase.resources.configuration)
        conf.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(conf))
    }

    fun hasPermission(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = Repository(this)
        settings = AppSettings(this)
        location = LocationHelper(this)
        dictation = Dictation(this)

        // first start: permissions are asked after the welcome dialog, which explains why they are needed
        if (settings.firstRunDone) requestAppPermissions()

        // restored = the system recreated the app (e.g. after a phone call): reopen without asking
        val restored = savedInstanceState != null
        if (!restored) handleShare(intent)
        setContent { FBAuApp(this, restored) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** "Share → FBAu": collects the shared photos and videos. */
    @Suppress("DEPRECATION")
    private fun handleShare(intent: Intent?) {
        if (intent == null) return
        val uris = ArrayList<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { uris += it }
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris += it }
            else -> return
        }
        if (uris.isEmpty()) intent.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let { uris += it } }
        if (uris.isNotEmpty()) pendingShare = uris
    }

    fun requestAppPermissions() {
        val missing = listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ).filter { !hasPermission(it) }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val shutter = onShutter
        if (shutter != null && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event.repeatCount == 0) shutter()   // both volume keys take a photo; video only from the screen
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (onShutter != null && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        repo.flush()
    }

    override fun onDestroy() {
        dictation.destroy()
        location.stop()
        super.onDestroy()
    }
}

private enum class Screen { LIST, CAPTURE, ITEMS, ANNOTATE, HELP }

@Composable
private fun FBAuApp(act: MainActivity, restored: Boolean) {
    var themeMode by remember { mutableStateOf(act.settings.themeMode) }
    var autoDictation by remember { mutableStateOf(act.settings.autoDictation) }
    var current by remember { mutableStateOf<Pair<File, Survey>?>(null) }
    var screen by remember { mutableStateOf(Screen.LIST) }
    var recover by remember { mutableStateOf<Pair<File, Survey>?>(null) }
    var annotateId by remember { mutableStateOf<String?>(null) }
    var showWelcome by remember { mutableStateOf(!act.settings.firstRunDone) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val dark = when (themeMode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // Status bar icons: light on dark backgrounds (and always on the camera screen)
    val darkBars = dark || screen == Screen.CAPTURE
    LaunchedEffect(darkBars) {
        val t = android.graphics.Color.TRANSPARENT
        val style = if (darkBars) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
        act.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    // Recovery after the app was closed during a survey
    LaunchedEffect(Unit) {
        val dir = act.repo.activeDir
        if (act.repo.sessionOpen && dir != null && act.pendingShare == null) {
            val s = act.repo.load(dir)
            if (s != null) {
                if (restored) {
                    current = dir to s
                    screen = Screen.CAPTURE
                } else {
                    recover = dir to s
                }
            }
        }
    }

    fun open(dir: File, s: Survey) {
        act.repo.activeDir = dir
        act.repo.sessionOpen = true
        current = dir to s
        screen = Screen.CAPTURE
    }

    fun update(s: Survey, now: Boolean) {
        val dir = current?.first ?: return
        current = dir to s
        if (now) act.repo.saveNow(dir, s) else act.repo.scheduleSave(dir, s)
    }

    fun close() {
        act.repo.flush()
        act.repo.sessionOpen = false
        current = null
        screen = Screen.LIST
    }

    val getSurvey: () -> Survey = { current!!.second }

    FBAuditorTheme(darkTheme = dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val cur = current
            when {
                screen == Screen.CAPTURE && cur != null -> {
                    BackHandler { close() }
                    CaptureScreen(
                        act = act,
                        dir = cur.first,
                        survey = cur.second,
                        getSurvey = getSurvey,
                        autoDictation = autoDictation,
                        onUpdate = { s, now -> update(s, now) },
                        onItems = { screen = Screen.ITEMS },
                        onClose = { close() }
                    )
                }
                screen == Screen.ITEMS && cur != null -> {
                    BackHandler { act.repo.flush(); screen = Screen.CAPTURE }
                    ReviewScreen(
                        act = act,
                        dir = cur.first,
                        survey = cur.second,
                        getSurvey = getSurvey,
                        onUpdate = { s, now -> update(s, now) },
                        onAnnotate = { id -> act.repo.flush(); annotateId = id; screen = Screen.ANNOTATE },
                        onBack = { act.repo.flush(); notice = null; screen = Screen.CAPTURE },
                        notice = notice,
                        onNoticeDone = { notice = null }
                    )
                }
                screen == Screen.ANNOTATE && cur != null && cur.second.items.any { it.id == annotateId } -> {
                    val item = cur.second.items.first { it.id == annotateId }
                    BackHandler { screen = Screen.ITEMS }
                    AnnotateScreen(
                        dir = cur.first,
                        item = item,
                        onSaved = { rel ->
                            update(SurveyOps.setAnnotated(getSurvey(), item.id, rel), true)
                            screen = Screen.ITEMS
                        },
                        onCancel = { screen = Screen.ITEMS }
                    )
                }
                screen == Screen.HELP -> {
                    BackHandler { screen = Screen.LIST }
                    HelpScreen(onBack = { screen = Screen.LIST })
                }
                else -> SurveyListScreen(
                    act = act,
                    themeMode = themeMode,
                    autoDictation = autoDictation,
                    onSettings = { tm, ad ->
                        themeMode = tm
                        autoDictation = ad
                        act.settings.themeMode = tm
                        act.settings.autoDictation = ad
                    },
                    onOpen = { dir, s -> open(dir, s) },
                    onHelp = { screen = Screen.HELP }
                )
            }

            // Share → FBAu: choose inspection and room, then the files are copied and Review opens
            act.pendingShare?.let { uris ->
                ShareDialog(
                    act = act,
                    count = uris.size,
                    current = current,
                    onAdd = { target, roomId, newRoom ->
                        act.pendingShare = null
                        scope.launch {
                            act.repo.flush()
                            val (dir, base) = target
                            val start = if (current?.first == dir) current!!.second else base
                            val withRoom = if (!newRoom.isNullOrBlank()) SurveyOps.addRoom(start, newRoom) else start
                            val room = if (!newRoom.isNullOrBlank()) withRoom.currentRoom else roomId
                            val imported = withContext(Dispatchers.IO) { Importer.copy(act, act.repo.mediaDir(dir), withRoom, uris) }
                            val s2 = SurveyOps.addImported(withRoom, imported, room)
                            act.repo.saveNow(dir, s2)
                            act.repo.activeDir = dir
                            act.repo.sessionOpen = true
                            current = dir to s2
                            notice = if (imported.isEmpty()) act.getString(R.string.import_none)
                            else act.getString(
                                R.string.import_done_in, imported.size, s2.title,
                                SurveyOps.roomName(s2, room) ?: act.getString(R.string.room_none)
                            )
                            screen = Screen.ITEMS
                        }
                    },
                    onCreate = { title -> act.repo.create(title, null, null, act.settings.auditorName) },
                    onDismiss = { act.pendingShare = null }
                )
            }

            if (showWelcome) {
                fun finishWelcome(name: String) {
                    if (name.isNotBlank()) act.settings.auditorName = name
                    act.settings.firstRunDone = true
                    showWelcome = false
                    act.requestAppPermissions()
                }
                WelcomeDialog(
                    initialName = act.settings.auditorName,
                    onStart = { name -> finishWelcome(name) },
                    onGuide = { name -> finishWelcome(name); screen = Screen.HELP }
                )
            }

            recover?.let { (dir, s) ->
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text(stringResource(R.string.recover_title)) },
                    text = { Text(stringResource(R.string.recover_text, s.title)) },
                    confirmButton = {
                        TextButton(onClick = { recover = null; open(dir, s) }) { Text(stringResource(R.string.yes)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { recover = null; act.repo.sessionOpen = false }) { Text(stringResource(R.string.no)) }
                    }
                )
            }
        }
    }
}
