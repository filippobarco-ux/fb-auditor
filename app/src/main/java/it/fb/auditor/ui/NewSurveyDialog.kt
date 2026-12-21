// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.Manifest
import android.os.Build
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.ui.theme.BrandNavy
import it.fb.auditor.ui.theme.BrandYellow
import java.util.Locale

/**
 * New survey: Title, Client, Site, Other attendees, each with its own microphone.
 * With "dictation automatically" on, the fields are dictated one after the other (chain):
 * the active field has a thick yellow border, a vibration marks each change of field.
 * The auditor comes from Settings and is changed only by tapping it.
 */
@Composable
fun NewSurveyDialog(
    act: MainActivity,
    onCreate: (title: String, client: String, site: String, attendees: String, auditor: String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val values = remember { mutableStateListOf("", "", "", "") }
    var auditor by remember { mutableStateOf(act.settings.auditorName) }
    var editAuditor by remember { mutableStateOf(false) }
    var active by remember { mutableIntStateOf(-1) }       // field listening, -1 = none
    var chain by remember { mutableStateOf(false) }         // go on to the next field when one is done
    var partial by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }

    val labels = listOf(
        stringResource(R.string.title_label),
        stringResource(R.string.client_label),
        stringResource(R.string.site_label),
        stringResource(R.string.attendees_label)
    )
    val hints = listOf("", "", "", stringResource(R.string.attendees_hint))

    fun stopAll(keepPartial: Boolean) {
        val f = active
        if (f >= 0) {
            act.dictation.cancel()
            if (keepPartial && partial.isNotBlank()) values[f] = (values[f] + " " + partial).trim()
        }
        active = -1
        chain = false
        partial = ""
    }

    DisposableEffect(Unit) { onDispose { if (active >= 0) act.dictation.cancel() } }

    fun listen(field: Int) {
        if (!act.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            msg = ctx.getString(R.string.perm_audio); chain = false; return
        }
        if (!act.dictation.available()) {
            msg = ctx.getString(R.string.dictation_unavailable); chain = false; return
        }
        msg = null
        partial = ""
        active = field
        act.dictation.start(
            languageTag = Locale.getDefault().toLanguageTag(),
            onPartialText = { partial = it },
            onFinalText = { t ->
                if (t.isNotBlank()) values[field] = (values[field] + " " + t).trim()
                partial = ""
                active = -1
                if (chain && field < 3) {
                    view.performHapticFeedback(
                        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                    )
                    listen(field + 1)
                } else chain = false
            },
            onFailure = { code ->
                if (partial.isNotBlank()) values[field] = (values[field] + " " + partial).trim()
                partial = ""
                active = -1
                chain = false
                msg = if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) null
                else ctx.getString(R.string.dict_error, code)
            }
        )
    }

    fun skip() {
        val f = active
        if (f < 0) return
        act.dictation.cancel()
        partial = ""
        active = -1
        if (f < 3) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            chain = true
            listen(f + 1)
        } else chain = false
    }

    fun repeat() {
        val f = active
        if (f < 0) return
        act.dictation.cancel()
        values[f] = ""
        partial = ""
        listen(f)
    }

    // chain dictation starts by itself when "dictation automatically" is on
    LaunchedEffect(Unit) {
        if (act.settings.autoDictation) {
            chain = true
            listen(0)
        }
    }

    AlertDialog(
        onDismissRequest = { stopAll(false); onDismiss() },
        title = { Text(stringResource(R.string.new_survey)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 0..3) {
                    val isActive = active == i
                    val dim = active >= 0 && !isActive
                    Column(Modifier.alpha(if (dim) 0.55f else 1f)) {
                        Box(
                            if (isActive) Modifier
                                .border(3.dp, BrandYellow, RoundedCornerShape(8.dp))
                                .background(Color(0x33FFC20E), RoundedCornerShape(8.dp))
                                .padding(2.dp)
                            else Modifier
                        ) {
                            OutlinedTextField(
                                value = if (isActive) (values[i] + " " + partial).trim() else values[i],
                                onValueChange = { if (!isActive) values[i] = it },
                                readOnly = isActive,
                                label = { Text(labels[i], fontWeight = if (isActive) FontWeight.Bold else null) },
                                placeholder = { if (hints[i].isNotEmpty()) Text(hints[i]) },
                                singleLine = i < 3,
                                maxLines = 3,
                                trailingIcon = {
                                    MicButton(active = isActive, description = labels[i]) {
                                        if (isActive) act.dictation.stop()
                                        else {
                                            stopAll(true)
                                            listen(i)   // this field only, no chain
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { if (it.isFocused && active >= 0) stopAll(true) }
                            )
                        }
                        if (isActive) Text(
                            stringResource(R.string.listening_n, i + 1, 4),
                            color = if (MaterialTheme.colorScheme.background.red > 0.5f) Color(0xFF8A5A00) else BrandYellow,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                HorizontalDivider()
                // auditor: from Settings, changed only by tapping it
                if (editAuditor) {
                    OutlinedTextField(
                        auditor, { auditor = it },
                        label = { Text(stringResource(R.string.auditor_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth().clickable { stopAll(true); editAuditor = true }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.auditor_line, auditor.ifBlank { "—" }),
                            modifier = Modifier.weight(1f)
                        )
                        Text("✎", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }

                Text(stringResource(R.string.new_survey_note), style = MaterialTheme.typography.bodySmall)
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

                if (active >= 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { skip() }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.skip)) }
                        OutlinedButton(onClick = { repeat() }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.repeat)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = (values[0] + if (active == 0) partial else "").isNotBlank(),
                onClick = {
                    stopAll(true)
                    onCreate(values[0], values[1], values[2], values[3], auditor)
                }
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = { stopAll(false); onDismiss() }) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Microphone button inside a text field; filled yellow while listening. */
@Composable
fun MicButton(active: Boolean, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) BrandYellow else Color.Transparent,
        contentColor = if (active) BrandNavy else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(44.dp).semantics { contentDescription = description }
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (active) StopIcon(BrandNavy) else MicIcon(MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * Big dictation button: microphone + DICTATE; while listening yellow with stop + STOP,
 * so it is clear at a glance whether the microphone is open.
 */
@Composable
fun DictateButton(listening: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.Button(
        onClick = onClick,
        modifier = modifier,
        colors = if (listening) androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = BrandYellow, contentColor = BrandNavy)
        else androidx.compose.material3.ButtonDefaults.buttonColors(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
    ) {
        val c = if (listening) BrandNavy else MaterialTheme.colorScheme.onPrimary
        if (listening) StopIcon(c) else MicIcon(c)
        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        Text(stringResource(if (listening) R.string.stop else R.string.dictate), maxLines = 1)
    }
}

@Composable
fun StopIcon(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        drawRoundRect(
            color, topLeft = androidx.compose.ui.geometry.Offset(6 * u, 6 * u),
            size = androidx.compose.ui.geometry.Size(12 * u, 12 * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2 * u)
        )
    }
}

@Composable
fun MicIcon(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2 * u)
        drawRoundRect(
            color, topLeft = androidx.compose.ui.geometry.Offset(9 * u, 3 * u),
            size = androidx.compose.ui.geometry.Size(6 * u, 11 * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3 * u), style = stroke
        )
        drawArc(
            color, startAngle = 0f, sweepAngle = 180f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(5 * u, 4 * u),
            size = androidx.compose.ui.geometry.Size(14 * u, 14 * u), style = stroke
        )
        drawLine(color, androidx.compose.ui.geometry.Offset(12 * u, 18 * u), androidx.compose.ui.geometry.Offset(12 * u, 21 * u), 2 * u)
    }
}
