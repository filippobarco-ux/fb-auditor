// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalMaterial3Api::class)

package it.fb.auditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.fb.auditor.MainActivity
import it.fb.auditor.R
import it.fb.auditor.data.Block
import it.fb.auditor.data.Item
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import it.fb.auditor.report.ImagePrep
import it.fb.auditor.report.ReportGenerator
import it.fb.auditor.report.Sharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Review (M2): reorder, group photos under one caption, exclude from report, annotate, send, delete,
 * then create the report (PDF + Word) and the ZIP of originals.
 */
@Composable
fun ReviewScreen(
    act: MainActivity,
    dir: File,
    survey: Survey,
    getSurvey: () -> Survey,
    onUpdate: (Survey, Boolean) -> Unit,
    onAnnotate: (String) -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val surveyNow by rememberUpdatedState(getSurvey)
    val update by rememberUpdatedState(onUpdate)
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val blocks = SurveyOps.blocks(survey)

    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var toDelete by remember { mutableStateOf<Item?>(null) }
    var showReport by remember { mutableStateOf(false) }
    var moveBlock by remember { mutableStateOf<Block?>(null) }
    var renameRoom by remember { mutableStateOf<RoomHeader?>(null) }
    var deleteRoom by remember { mutableStateOf<RoomHeader?>(null) }

    // List entries: room headers followed by their photos (photos without a room first)
    val rooms = SurveyOps.rooms(survey)
    val entries: List<Any> = buildList {
        val general = blocks.filter { b -> rooms.none { it.id == b.roomId } }
        if (general.isNotEmpty() && rooms.isNotEmpty()) add(RoomHeader(null, ctx.getString(R.string.room_none)))
        addAll(general)
        rooms.forEach { r ->
            add(RoomHeader(r.id, r.name))
            addAll(blocks.filter { it.roomId == r.id })
        }
    }
    val selectedPhotos = blocks.filter { it.key in selected }.sumOf { it.items.size }

    fun shareBlock(b: Block) {
        val files = b.items.map { ImagePrep.source(dir, it) }
        val text = b.label() + (if (b.caption.isNotBlank()) " – " + b.caption else "") + "\n" + survey.title
        Sharing.share(ctx, files, if (b.isVideo) "video/mp4" else "image/jpeg", text, survey.title, ctx.getString(R.string.share))
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← " + stringResource(R.string.back)) }
            Text(
                survey.title, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { act.repo.flush(); showReport = true }, enabled = blocks.isNotEmpty()) {
                Text(stringResource(R.string.report))
            }
            OutlinedButton(onClick = { selecting = !selecting; selected.clear() }) {
                Text(stringResource(if (selecting) R.string.done else R.string.select))
            }
            if (selecting) {
                Button(enabled = selectedPhotos >= 2, onClick = {
                    update(SurveyOps.group(surveyNow(), selected.toSet()), true)
                    selected.clear()
                    selecting = false
                }) { Text(stringResource(R.string.group_selected, selectedPhotos)) }
            }
        }
        SelectionContainer {
            Text(
                stringResource(R.string.folder_line, friendlyPath(ctx, dir)),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (blocks.isEmpty()) Text(stringResource(R.string.no_items), Modifier.padding(16.dp))

        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(entries, key = { e -> if (e is RoomHeader) "h:" + (e.id ?: "-") else (e as Block).key }) { e ->
                if (e is RoomHeader) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            e.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f)
                        )
                        val rid = e.id
                        if (rid != null) {
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                TextButton(onClick = { update(SurveyOps.moveRoom(surveyNow(), rid, -1), true) }) { Text("↑") }
                                TextButton(onClick = { update(SurveyOps.moveRoom(surveyNow(), rid, +1), true) }) { Text("↓") }
                                TextButton(onClick = { renameRoom = e }) { Text(stringResource(R.string.rename)) }
                                TextButton(onClick = { deleteRoom = e }) { Text(stringResource(R.string.delete)) }
                            }
                        }
                    }
                    return@items
                }
                val b = e as Block
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selecting && !b.isVideo) {
                                Checkbox(checked = b.key in selected, onCheckedChange = { on ->
                                    if (on) selected.add(b.key) else selected.remove(b.key)
                                })
                            }
                            Text(
                                b.label() + " · " + timeFmt.format(Date(b.firstTimeMs)) +
                                    (if (b.group != null) " · " + stringResource(R.string.group_label) else ""),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(checked = b.inReport, onCheckedChange = { v ->
                                update(SurveyOps.setInReport(surveyNow(), b, v), true)
                            })
                            Text(stringResource(R.string.in_report), style = MaterialTheme.typography.bodySmall)
                        }
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val side = if (b.items.size == 1) 120.dp else 88.dp
                            b.items.forEach { item ->
                                Thumbnail(
                                    ImagePrep.source(dir, item),
                                    Modifier.size(side).clickable(enabled = item.type == "foto") { onAnnotate(item.id) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = b.caption,
                            onValueChange = { t -> update(SurveyOps.setCaption(surveyNow(), b, t), false) },
                            placeholder = { Text(stringResource(if (b.isVideo) R.string.video_title_hint else R.string.caption_hint)) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { update(SurveyOps.move(surveyNow(), b.key, -1), true) }) { Text("↑") }
                            TextButton(onClick = { update(SurveyOps.move(surveyNow(), b.key, +1), true) }) { Text("↓") }
                            if (b.group == null && !b.isVideo) {
                                TextButton(onClick = { onAnnotate(b.items.first().id) }) { Text(stringResource(R.string.annotate)) }
                            }
                            TextButton(onClick = { moveBlock = b }) { Text(stringResource(R.string.room)) }
                            TextButton(onClick = { shareBlock(b) }) { Text(stringResource(R.string.share)) }
                            val g = b.group
                            if (g != null) {
                                TextButton(onClick = { update(SurveyOps.ungroup(surveyNow(), g.id), true) }) {
                                    Text(stringResource(R.string.ungroup))
                                }
                            } else {
                                TextButton(onClick = { toDelete = b.items.first() }) { Text(stringResource(R.string.delete)) }
                            }
                        }
                    }
                }
            }
        }
    }

    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_item_title, item.label())) },
            text = { Text(stringResource(R.string.delete_item_text)) },
            confirmButton = {
                TextButton(onClick = {
                    File(dir, item.file).delete()
                    item.annotated?.let { File(dir, it).delete() }
                    update(SurveyOps.removeItem(surveyNow(), item.id), true)
                    toDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    moveBlock?.let { b ->
        RoomDialog(
            act = act,
            survey = survey,
            title = stringResource(R.string.room_move, b.label()),
            currentId = b.roomId,
            onPick = { id ->
                update(SurveyOps.setBlockRoom(surveyNow(), b, id), true)
                moveBlock = null
            },
            onCreate = { name ->
                val cur = surveyNow()
                val withRoom = SurveyOps.addRoom(cur, name).copy(currentRoom = cur.currentRoom)
                update(SurveyOps.setBlockRoom(withRoom, b, withRoom.rooms.last().id), true)
                moveBlock = null
            },
            onDismiss = { moveBlock = null }
        )
    }

    renameRoom?.let { h ->
        var name by remember(h.id) { mutableStateOf(h.name) }
        AlertDialog(
            onDismissRequest = { renameRoom = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    h.id?.let { update(SurveyOps.renameRoom(surveyNow(), it, name), true) }
                    renameRoom = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { renameRoom = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    deleteRoom?.let { h ->
        AlertDialog(
            onDismissRequest = { deleteRoom = null },
            title = { Text(stringResource(R.string.room_delete_title, h.name)) },
            text = { Text(stringResource(R.string.room_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    h.id?.let { update(SurveyOps.deleteRoom(surveyNow(), it), true) }
                    deleteRoom = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteRoom = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (showReport) {
        var perPage by remember { mutableIntStateOf(2) }
        var withVideos by remember { mutableStateOf(false) }
        val hasVideos = survey.items.any { it.type == "video" && it.inReport }
        var busy by remember { mutableStateOf(false) }
        var msg by remember { mutableStateOf<String?>(null) }

        /** Creates the PDF or the Word file, then opens it or sends it. */
        fun makeReport(pdf: Boolean, open: Boolean) {
            busy = true
            msg = ctx.getString(R.string.working)
            scope.launch {
                try {
                    val s = surveyNow()
                    val r = withContext(Dispatchers.IO) {
                        ReportGenerator(ctx, dir, s, perPage, withVideos).run(act.repo.outDir(dir), makePdf = pdf, makeDocx = !pdf)
                    }
                    busy = false
                    val file = if (pdf) r.pdf else r.docx
                    if (r.blocks == 0 || file == null) {
                        msg = ctx.getString(R.string.nothing_in_report)
                        return@launch
                    }
                    msg = null
                    val mime = if (pdf) Sharing.MIME_PDF else Sharing.MIME_DOCX
                    if (open) {
                        if (!Sharing.open(ctx, file, mime, ctx.getString(R.string.open_with))) msg = ctx.getString(R.string.no_viewer)
                    } else {
                        update(SurveyOps.markShared(surveyNow()), true)
                        Sharing.share(ctx, listOf(file), mime, s.title, s.title, ctx.getString(R.string.share))
                    }
                } catch (e: Exception) {
                    busy = false
                    msg = ctx.getString(R.string.report_error, e.message ?: e.javaClass.simpleName)
                }
            }
        }

        AlertDialog(
            onDismissRequest = { if (!busy) showReport = false },
            title = { Text(stringResource(R.string.report)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.photos_per_page), style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        listOf(1, 2, 4).forEach { n ->
                            RadioButton(selected = perPage == n, onClick = { perPage = n }, enabled = !busy)
                            Text("$n", Modifier.padding(end = 12.dp))
                        }
                    }
                    if (hasVideos) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = withVideos, onCheckedChange = { withVideos = it }, enabled = !busy)
                            Text(stringResource(R.string.include_videos))
                        }
                    }
                    val wide = Modifier.fillMaxWidth()
                    Button(enabled = !busy, modifier = wide, onClick = { makeReport(pdf = true, open = true) }) {
                        Text(stringResource(R.string.open_pdf))
                    }
                    Button(enabled = !busy, modifier = wide, onClick = { makeReport(pdf = false, open = true) }) {
                        Text(stringResource(R.string.open_docx))
                    }
                    OutlinedButton(enabled = !busy, modifier = wide, onClick = { makeReport(pdf = true, open = false) }) {
                        Text(stringResource(R.string.send_pdf))
                    }
                    OutlinedButton(enabled = !busy, modifier = wide, onClick = { makeReport(pdf = false, open = false) }) {
                        Text(stringResource(R.string.send_docx))
                    }
                    OutlinedButton(enabled = !busy, modifier = wide, onClick = {
                        busy = true
                        msg = ctx.getString(R.string.working)
                        scope.launch {
                            try {
                                val s = surveyNow()
                                val zip = withContext(Dispatchers.IO) { ReportGenerator.originalsZip(dir, s, act.repo.outDir(dir)) }
                                busy = false
                                val mb = String.format(Locale.getDefault(), "%.1f", zip.length() / 1048576.0)
                                msg = ctx.getString(R.string.zip_size_note, mb)
                                update(SurveyOps.markShared(surveyNow()), true)
                                Sharing.share(ctx, listOf(zip), "application/zip", s.title, s.title, ctx.getString(R.string.share))
                            } catch (e: Exception) {
                                busy = false
                                msg = ctx.getString(R.string.report_error, e.message ?: e.javaClass.simpleName)
                            }
                        }
                    }) { Text(stringResource(R.string.share_zip)) }
                    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { showReport = false }) { Text(stringResource(R.string.close)) }
            }
        )
    }
}

/** Room header in the review list (id null = photos without a room). */
data class RoomHeader(val id: String?, val name: String)
