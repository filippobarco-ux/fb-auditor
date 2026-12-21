// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import java.io.File

/**
 * "Add N items to…": inspection (the open one, otherwise the last used) and room (its current one).
 * In the normal case one tap on Add is enough.
 */
@Composable
fun ShareDialog(
    act: MainActivity,
    count: Int,
    current: Pair<File, Survey>?,
    onAdd: (target: Pair<File, Survey>, roomId: String?, newRoom: String?) -> Unit,
    onCreate: (title: String) -> Pair<File, Survey>,
    onDismiss: () -> Unit
) {
    val surveys = remember {
        val list = act.repo.listSurveys().toMutableList()
        // the open survey first (with its latest state), then the most recent
        current?.let { cur -> list.removeAll { it.first == cur.first }; list.add(0, cur) }
        list
    }
    var chosen by remember { mutableStateOf(surveys.firstOrNull()) }
    var roomId by remember { mutableStateOf(chosen?.second?.currentRoom) }
    var newSurvey by remember { mutableStateOf(surveys.isEmpty()) }
    var newTitle by remember { mutableStateOf("") }
    var newRoom by remember { mutableStateOf("") }
    var pickSurvey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(LocalContext.current.resources.getQuantityString(R.plurals.share_add_title, count, count)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.share_survey), style = MaterialTheme.typography.titleSmall)
                val c = chosen
                if (!pickSurvey && !newSurvey && c != null) {
                    Row(
                        Modifier.fillMaxWidth().clickable { pickSurvey = true }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(c.second.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.change), color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    surveys.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                chosen = item; roomId = item.second.currentRoom; newSurvey = false; pickSurvey = false
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = !newSurvey && chosen?.first == item.first, onClick = {
                                chosen = item; roomId = item.second.currentRoom; newSurvey = false; pickSurvey = false
                            })
                            Text(item.second.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(Modifier.fillMaxWidth().clickable { newSurvey = true; roomId = null }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = newSurvey, onClick = { newSurvey = true; roomId = null })
                        Text("+ " + stringResource(R.string.new_survey))
                    }
                    if (newSurvey) OutlinedTextField(
                        newTitle, { newTitle = it },
                        label = { Text(stringResource(R.string.title_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(stringResource(R.string.room), style = MaterialTheme.typography.titleSmall)
                val rooms = if (newSurvey) emptyList() else chosen?.second?.let { SurveyOps.rooms(it) }.orEmpty()
                rooms.forEach { r ->
                    Row(Modifier.fillMaxWidth().clickable { roomId = r.id; newRoom = "" }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = newRoom.isBlank() && roomId == r.id, onClick = { roomId = r.id; newRoom = "" })
                        Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { roomId = null; newRoom = "" }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = newRoom.isBlank() && roomId == null, onClick = { roomId = null; newRoom = "" })
                    Text(stringResource(R.string.room_none))
                }
                OutlinedTextField(
                    newRoom, { newRoom = it },
                    label = { Text(stringResource(R.string.room_new_label)) },
                    placeholder = { Text(stringResource(R.string.room_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.share_copy_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = if (newSurvey) newTitle.isNotBlank() else chosen != null,
                onClick = {
                    val target = if (newSurvey) onCreate(newTitle.trim()) else chosen!!
                    onAdd(target, roomId, newRoom.trim().ifBlank { null })
                }
            ) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
