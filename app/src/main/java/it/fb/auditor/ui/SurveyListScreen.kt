// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalMaterial3Api::class)

package it.fb.auditor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.data.Survey
import it.fb.auditor.data.PhotoQuality
import it.fb.auditor.data.SurveyOps
import it.fb.auditor.data.ThemeMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SurveyListScreen(
    act: MainActivity,
    themeMode: ThemeMode,
    autoDictation: Boolean,
    onSettings: (ThemeMode, Boolean) -> Unit,
    onOpen: (File, Survey) -> Unit,
    onHelp: () -> Unit
) {
    var showAbout by remember { mutableStateOf(false) }
    var surveys by remember { mutableStateOf(act.repo.listSurveys()) }
    var toDelete by remember { mutableStateOf<Pair<File, Survey>?>(null) }
    var showNew by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "FBAu",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onHelp) { Text("?", style = MaterialTheme.typography.titleLarge) }
            TextButton(onClick = { showSettings = true }) { Text(stringResource(R.string.settings)) }
            TextButton(onClick = { act.repo.flush(); act.finishAndRemoveTask() }) { Text(stringResource(R.string.close)) }
        }
        Button(onClick = { showNew = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(stringResource(R.string.new_survey))
        }
        if (surveys.isEmpty()) {
            Text(stringResource(R.string.no_surveys), style = MaterialTheme.typography.bodyMedium)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(surveys, key = { it.first.absolutePath }) { (dir, s) ->
                Card(onClick = { onOpen(dir, s) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            dateFmt.format(Date(s.startMs)) + " · " + LocalContext.current.resources.getQuantityString(R.plurals.photos_count, s.photoCount(), s.photoCount()),
                            style = MaterialTheme.typography.bodySmall
                        )
                        val extra = listOfNotNull(s.client, s.site, s.technician)
                        if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        Row {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { toDelete = dir to s }) { Text(stringResource(R.string.delete)) }
                        }
                    }
                }
            }
        }
        // fixed banner at the bottom of the home screen
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.fbau_logo),
                contentDescription = null,
                modifier = Modifier.size(36.dp).padding(end = 8.dp)
            )
            Text(
                "Free Basic Auditor",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (showNew) {
        NewSurveyDialog(
            act = act,
            onCreate = { title, client, site, attendees, auditor ->
                showNew = false
                if (act.settings.auditorName.isBlank() && auditor.isNotBlank()) act.settings.auditorName = auditor
                val (dir, s) = act.repo.create(title, client, site, auditor, attendees)
                onOpen(dir, s)
            },
            onDismiss = { showNew = false }
        )
    }

    toDelete?.let { (dir, s) ->
        val warn = s.items.isNotEmpty() && SurveyOps.notShared(s)
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_survey_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (warn) Text(
                        stringResource(R.string.delete_survey_warn),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    Text(stringResource(R.string.delete_survey_text, s.title))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    act.repo.delete(dir)
                    surveys = act.repo.listSurveys()
                    toDelete = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (showSettings) {
        var tm by remember { mutableStateOf(themeMode) }
        var ad by remember { mutableStateOf(autoDictation) }
        var aud by remember { mutableStateOf(act.settings.auditorName) }
        var lang by remember { mutableStateOf(act.settings.appLang) }
        var hand by remember { mutableStateOf(act.settings.hand) }
        var quality by remember { mutableStateOf(act.settings.photoQuality) }
        var grid by remember { mutableStateOf(act.settings.grid) }
        var levelHaptic by remember { mutableStateOf(act.settings.levelHaptic) }
        var calMs by remember { mutableStateOf(act.settings.levelCalibratedMs) }
        var showCal by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(stringResource(R.string.settings)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        aud, { aud = it },
                        label = { Text(stringResource(R.string.auditor_default)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    Text(stringResource(R.string.app_lang), style = MaterialTheme.typography.titleSmall)
                    listOf("" to R.string.lang_auto, "it" to R.string.lang_it, "en" to R.string.lang_en, "de" to R.string.lang_de)
                        .forEach { (tag, label) ->
                            Row(Modifier.fillMaxWidth().clickable { lang = tag }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = lang == tag, onClick = { lang = tag })
                                Text(stringResource(label))
                            }
                        }
                    Text(stringResource(R.string.app_lang_note), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    listOf(
                        ThemeMode.AUTO to R.string.theme_auto,
                        ThemeMode.LIGHT to R.string.theme_light,
                        ThemeMode.DARK to R.string.theme_dark
                    ).forEach { (mode, label) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { tm = mode },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = tm == mode, onClick = { tm = mode })
                            Text(stringResource(label))
                        }
                    }
                    Text(stringResource(R.string.hand_question), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    listOf("R" to R.string.hand_right, "L" to R.string.hand_left).forEach { (h, label) ->
                        Row(Modifier.fillMaxWidth().clickable { hand = h }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = hand == h, onClick = { hand = h })
                            Text(stringResource(label))
                        }
                    }
                    Text(stringResource(R.string.photo_quality), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    listOf(
                        PhotoQuality.MAX to R.string.q_max,
                        PhotoQuality.HIGH to R.string.q_high,
                        PhotoQuality.MEDIUM to R.string.q_medium,
                        PhotoQuality.LOW to R.string.q_low,
                        PhotoQuality.BASIC to R.string.q_basic
                    ).forEach { (q, label) ->
                        Row(Modifier.fillMaxWidth().clickable { quality = q }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = quality == q, onClick = { quality = q })
                            Text(stringResource(label))
                        }
                    }
                    Text(stringResource(R.string.photo_quality_note), style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.auto_dictation), modifier = Modifier.weight(1f))
                        Switch(checked = ad, onCheckedChange = { ad = it })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.grid), modifier = Modifier.weight(1f))
                        Switch(checked = grid, onCheckedChange = { grid = it })
                    }
                    Text(stringResource(R.string.level_settings), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.level_haptic), modifier = Modifier.weight(1f))
                        Switch(checked = levelHaptic, onCheckedChange = { levelHaptic = it })
                    }
                    Text(
                        if (calMs > 0L) stringResource(R.string.level_cal_on, SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(calMs)))
                        else stringResource(R.string.level_cal_off),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row {
                        TextButton(onClick = { showCal = true }) { Text(stringResource(R.string.level_calibrate)) }
                        if (calMs > 0L) TextButton(onClick = {
                            act.settings.resetLevelCalibration()
                            calMs = 0L
                        }) { Text(stringResource(R.string.level_reset)) }
                    }
                    Text(stringResource(R.string.tip_gboard), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    Text(stringResource(R.string.files_folder), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    SelectionContainer {
                        Text(friendlyPath(act, act.repo.root), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(stringResource(R.string.files_usb_note), style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.padding(top = 8.dp)) {
                        TextButton(onClick = { showSettings = false; onHelp() }) { Text(stringResource(R.string.quick_guide)) }
                        TextButton(onClick = { showAbout = true }) { Text(stringResource(R.string.about_title)) }
                    }
                    Text(
                        stringResource(R.string.about_line),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSettings = false
                    act.settings.auditorName = aud
                    act.settings.hand = hand
                    act.settings.photoQuality = quality
                    act.settings.grid = grid
                    act.settings.levelHaptic = levelHaptic
                    onSettings(tm, ad)
                    if (lang != act.settings.appLang) {
                        act.settings.appLang = lang
                        act.recreate()   // reload all texts in the new language
                    }
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text(stringResource(R.string.cancel)) } }
        )
        if (showCal) LevelCalibrationDialog(act.settings) {
            showCal = false
            calMs = act.settings.levelCalibratedMs
        }
    }

    if (showAbout) AboutDialog(onDismiss = { showAbout = false })
}
