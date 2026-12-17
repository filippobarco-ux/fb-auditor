// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.Manifest
import android.speech.SpeechRecognizer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import java.util.Locale

/**
 * Choose an existing room or create a new one (name typed or dictated).
 * onPick(null) = no room.
 */
@Composable
fun RoomDialog(
    act: MainActivity,
    survey: Survey,
    title: String,
    currentId: String?,
    onPick: (String?) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { if (listening) act.dictation.cancel() }
    }

    fun dictate() {
        if (!act.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            msg = ctx.getString(R.string.perm_audio); return
        }
        if (!act.dictation.available()) {
            msg = ctx.getString(R.string.dictation_unavailable); return
        }
        msg = null
        partial = ""
        listening = true
        act.dictation.start(
            languageTag = Locale.getDefault().toLanguageTag(),
            onPartialText = { partial = it },
            onFinalText = { t ->
                listening = false
                name = (name + " " + t).trim()
                partial = ""
            },
            onFailure = { code ->
                listening = false
                if (partial.isNotBlank()) name = (name + " " + partial).trim()
                partial = ""
                msg = if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) null
                else ctx.getString(R.string.dict_error, code)
            }
        )
    }

    AlertDialog(
        onDismissRequest = {
            if (listening) act.dictation.cancel()
            onDismiss()
        },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.room_new_label), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = if (listening) (name + " " + partial).trim() else name,
                    onValueChange = { if (!listening) name = it },
                    readOnly = listening,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.room_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (listening) act.dictation.stop() else dictate() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(if (listening) R.string.stop else R.string.dictate))
                    }
                    Button(
                        enabled = name.isNotBlank() && !listening,
                        onClick = { onCreate(name.trim()) },
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.create)) }
                }
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

                val rooms = SurveyOps.rooms(survey)
                if (rooms.isNotEmpty()) {
                    Text(stringResource(R.string.room_existing), style = MaterialTheme.typography.titleSmall)
                    rooms.forEach { r ->
                        OutlinedButton(onClick = { onPick(r.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text((if (r.id == currentId) "✓ " else "") + r.name)
                        }
                    }
                }
                OutlinedButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text((if (currentId == null) "✓ " else "") + stringResource(R.string.room_none))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
