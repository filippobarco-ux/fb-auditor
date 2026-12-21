// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package it.fb.auditor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import it.fb.auditor.data.Flag
import it.fb.auditor.data.Importer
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.delay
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
import it.fb.auditor.data.ItemType
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import it.fb.auditor.data.UsbExport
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
    onBack: () -> Unit,
    notice: String? = null,
    onNoticeDone: () -> Unit = {}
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
    var importRoom by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    var scrollToKey by remember { mutableStateOf<String?>(null) }   // scroll to a card just added
    var focusId by remember { mutableStateOf<String?>(null) }       // new note: cursor in its text
    var info by remember { mutableStateOf<String?>(null) }
    val light = MaterialTheme.colorScheme.background.red > 0.5f
    val roomColor = if (light) Color(0xFFB85F00) else MaterialTheme.colorScheme.tertiary

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) {
            val room = importRoom
            info = ctx.getString(R.string.working)
            scope.launch {
                val imported = withContext(Dispatchers.IO) { Importer.copy(ctx, act.repo.mediaDir(dir), surveyNow(), uris) }
                if (imported.isEmpty()) {
                    info = ctx.getString(R.string.import_none); return@launch
                }
                val s2 = SurveyOps.addImported(surveyNow(), imported, room)
                update(s2, true)
                s2.items.lastOrNull { it.file == imported.last().relPath }?.let { last ->
                    scrollToKey = SurveyOps.blocks(s2).firstOrNull { b -> b.items.any { it.id == last.id } }?.key
                }
                info = ctx.getString(R.string.import_done, imported.size, SurveyOps.roomName(s2, room) ?: ctx.getString(R.string.room_none))
            }
        }
    }

    // Sections: one per room (photos without a room first), each with a sticky header
    val rooms = SurveyOps.rooms(survey)
    val sections: List<Section> = buildList {
        val general = blocks.filter { b -> rooms.none { it.id == b.roomId } }
        if (rooms.isEmpty()) add(Section(null, "", general))
        else if (general.isNotEmpty()) add(Section(null, ctx.getString(R.string.room_none), general))
        rooms.forEach { r -> add(Section(r.id, r.name, blocks.filter { it.roomId == r.id })) }
    }
    val collapsed = remember { mutableStateListOf<String>() }
    val headerPx = with(LocalDensity.current) { 120.dp.roundToPx() }

    // bring the card just added into view (opening its room if it was collapsed)
    LaunchedEffect(scrollToKey, blocks.size) {
        val k = scrollToKey ?: return@LaunchedEffect
        val sec = sections.firstOrNull { sc -> sc.blocks.any { it.key == k } } ?: return@LaunchedEffect
        if (collapsed.remove(sec.key)) delay(100)
        var idx = 0
        for (sc in sections) {
            if (sc === sec) {
                idx += 1 + sc.blocks.indexOfFirst { it.key == k }
                break
            }
            idx += 1 + (if (sc.key in collapsed) 0 else sc.blocks.size)
        }
        listState.animateScrollToItem(idx, -headerPx)
        scrollToKey = null
    }

    val selectedPhotos = blocks.filter { it.key in selected }.sumOf { it.items.size }

    fun shareBlock(b: Block) {
        val files = b.items.map { ImagePrep.source(dir, it) }
        val text = b.label() + (if (b.caption.isNotBlank()) " – " + b.caption else "") + "\n" + survey.title
        val mimes = files.map { Importer.mimeOf(it) }.distinct()
        val mime = mimes.singleOrNull() ?: if (b.isVideo) "video/*" else "image/*"
        Sharing.share(ctx, files, mime, text, survey.title, ctx.getString(R.string.share))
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
        (notice ?: info)?.let { n ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(n, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { info = null; onNoticeDone() }) { Text(stringResource(R.string.ok)) }
            }
        }
        if (blocks.isEmpty()) Text(stringResource(R.string.no_items), Modifier.padding(16.dp))

        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            state = listState,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            sections.forEach { sec ->
            val isCollapsed = sec.key in collapsed
            stickyHeader(key = "h:" + sec.key) {
                // stays at the top while its room scrolls: name, + Note, + Import, room commands
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        if (sec.name.isNotEmpty()) Row(
                            Modifier.fillMaxWidth().clickable {
                                if (isCollapsed) collapsed.remove(sec.key) else collapsed.add(sec.key)
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (isCollapsed) "▸" else "▾",
                                color = roomColor, style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                sec.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = roomColor,
                                modifier = Modifier.weight(1f)
                            )
                            Text("(" + sec.blocks.size + ")", style = MaterialTheme.typography.bodySmall)
                        }
                        if (!isCollapsed) Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val (s2, note) = SurveyOps.addNote(surveyNow(), sec.id)
                                    update(s2, true)
                                    scrollToKey = "i:" + note.id
                                    focusId = note.id
                                },
                                border = androidx.compose.foundation.BorderStroke(1.dp, NoteBlue)
                            ) { Text("+ " + stringResource(R.string.note_word)) }
                            OutlinedButton(onClick = {
                                importRoom = sec.id
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }) { Text("+ " + stringResource(R.string.import_gallery)) }
                            val rid = sec.id
                            if (rid != null) {
                                val h = RoomHeader(rid, sec.name)
                                TextButton(onClick = { update(SurveyOps.moveRoom(surveyNow(), rid, -1), true) }) { Text("↑") }
                                TextButton(onClick = { update(SurveyOps.moveRoom(surveyNow(), rid, +1), true) }) { Text("↓") }
                                TextButton(onClick = { renameRoom = h }) { Text(stringResource(R.string.rename)) }
                                TextButton(onClick = { deleteRoom = h }) {
                                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
            if (!isCollapsed) items(sec.blocks, key = { it.key }) { b ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = if (b.isNote) CardDefaults.cardColors(containerColor = NoteBlue.copy(alpha = if (light) 0.16f else 0.22f))
                    else CardDefaults.cardColors()
                ) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selecting && !b.isVideo && !b.isNote) {
                                Checkbox(checked = b.key in selected, onCheckedChange = { on ->
                                    if (on) selected.add(b.key) else selected.remove(b.key)
                                })
                            }
                            Text(
                                b.label() + (if (b.imported) " imp" else "") +
                                    (if (b.isNote) " · " + stringResource(R.string.note_word) else "") +
                                    " · " + timeFmt.format(Date(b.firstTimeMs)) +
                                    (if (b.group != null) " · " + stringResource(R.string.group_label) else ""),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(checked = b.inReport, onCheckedChange = { v ->
                                update(SurveyOps.setInReport(surveyNow(), b, v), true)
                            })
                            Text(stringResource(R.string.in_report), style = MaterialTheme.typography.bodySmall)
                        }
                        if (!b.isNote) Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val side = if (b.items.size == 1) 120.dp else 88.dp
                            b.items.forEach { item ->
                                Thumbnail(
                                    ImagePrep.source(dir, item),
                                    Modifier.size(side).clickable(enabled = item.type == ItemType.PHOTO) { onAnnotate(item.id) },
                                    isVideo = item.isVideo
                                )
                            }
                        }
                        val captionFocus = remember(b.key) { FocusRequester() }
                        LaunchedEffect(focusId) {
                            if (focusId != null && focusId == b.items.first().id) {
                                delay(350)   // after the scroll
                                try {
                                    captionFocus.requestFocus()
                                    keyboard?.show()
                                } catch (ex: Exception) {
                                }
                                focusId = null
                            }
                        }
                        OutlinedTextField(
                            value = b.caption,
                            onValueChange = { t -> update(SurveyOps.setCaption(surveyNow(), b, t), false) },
                            placeholder = {
                                Text(stringResource(when { b.isNote -> R.string.note_hint; b.isVideo -> R.string.video_title_hint; else -> R.string.caption_hint }))
                            },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth().focusRequester(captionFocus)
                        )
                        b.levelText()?.let { lt ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.level_line, lt),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { update(SurveyOps.clearLevel(surveyNow(), b), true) }) {
                                    Text("×", fontSize = 20.sp)
                                }
                            }
                        }
                        FlagSelector(b.flag) { f -> update(SurveyOps.setFlag(surveyNow(), b, f), true) }
                        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { update(SurveyOps.move(surveyNow(), b.key, -1), true) }) { Text("↑") }
                            TextButton(onClick = { update(SurveyOps.move(surveyNow(), b.key, +1), true) }) { Text("↓") }
                            if (b.group == null && !b.isVideo && !b.isNote) {
                                TextButton(onClick = { onAnnotate(b.items.first().id) }) { Text(stringResource(R.string.annotate)) }
                            }
                            TextButton(onClick = { moveBlock = b }) { Text(stringResource(R.string.room)) }
                            if (!b.isNote) TextButton(onClick = { shareBlock(b) }) { Text(stringResource(R.string.share)) }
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
    }

    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_item_title, item.label())) },
            text = { Text(stringResource(if (item.isNote) R.string.delete_note_text else R.string.delete_item_text)) },
            confirmButton = {
                TextButton(onClick = {
                    if (item.file.isNotBlank()) File(dir, item.file).delete()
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
        val hasVideos = survey.items.any { it.type == ItemType.VIDEO && it.inReport }
        val videoCount = survey.items.count { it.type == ItemType.VIDEO }
        val videoMb = remember { ReportGenerator.videoBytes(dir, survey) / 1048576.0 }
        var zipVideos by remember { mutableStateOf(false) }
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
                    // Word + original photos (+ videos if ticked) in one ZIP, to the PC
                    Button(enabled = !busy, modifier = wide, onClick = {
                        busy = true
                        msg = ctx.getString(R.string.working)
                        scope.launch {
                            try {
                                val s = surveyNow()
                                val zip = withContext(Dispatchers.IO) {
                                    val out = act.repo.outDir(dir)
                                    val r = ReportGenerator(ctx, dir, s, perPage, withVideos).run(out, makePdf = false, makeDocx = true)
                                    ReportGenerator.surveyZip(dir, s, r.docx!!, zipVideos, out)
                                }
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
                    }) { Text(stringResource(R.string.send_survey)) }
                    // complete ZIP (Word + photos + videos) saved in the phone, to copy with the cable
                    OutlinedButton(enabled = !busy, modifier = wide, onClick = {
                        busy = true
                        msg = ctx.getString(R.string.working)
                        scope.launch {
                            try {
                                val s = surveyNow()
                                val (folder, size) = withContext(Dispatchers.IO) {
                                    val out = act.repo.outDir(dir)
                                    val r = ReportGenerator(ctx, dir, s, perPage, withVideos).run(out, makePdf = false, makeDocx = true)
                                    val zip = ReportGenerator.surveyZip(dir, s, r.docx!!, true, out)
                                    val f = UsbExport.save(ctx, zip)
                                    val len = zip.length()
                                    zip.delete()
                                    f to len
                                }
                                busy = false
                                val mb = String.format(Locale.getDefault(), "%.1f", size / 1048576.0)
                                msg = ctx.getString(R.string.zip_usb_done, folder, mb)
                            } catch (e: Exception) {
                                busy = false
                                msg = ctx.getString(R.string.report_error, e.message ?: e.javaClass.simpleName)
                            }
                        }
                    }) { Text(stringResource(R.string.zip_usb)) }
                    if (videoCount > 0) {
                        Text(
                            stringResource(R.string.videos_in_survey, videoCount, String.format(Locale.getDefault(), "%.0f", videoMb)),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = zipVideos, onCheckedChange = { zipVideos = it }, enabled = !busy)
                            Text(stringResource(R.string.zip_include_videos))
                        }
                    }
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

/** A room (id null = items without a room) with its cards, shown under a sticky header. */
data class Section(val id: String?, val name: String, val blocks: List<Block>) {
    val key: String get() = id ?: "-"
}

/** Segnalazione: none / Conforme (light green) / Da verificare (light yellow) / Non conforme (light red). */
@Composable
private fun FlagSelector(current: String?, onPick: (String?) -> Unit) {
    val options = listOf(
        Triple<String?, Int, Color>(null, R.string.flag_none, Color.Transparent),
        Triple(Flag.OK, R.string.flag_ok, Color(0xFFDDF2DC)),
        Triple(Flag.CHECK, R.string.flag_check, Color(0xFFFFF3C4)),
        Triple(Flag.NOT_OK, R.string.flag_not_ok, Color(0xFFFCDADA))
    )
    val text = mapOf<String?, Color>(Flag.OK to Color(0xFF1B4D1E), Flag.CHECK to Color(0xFF6B4E00), Flag.NOT_OK to Color(0xFF8C1D18))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label, bg) ->
            val sel = current == value
            FilterChip(
                selected = sel,
                onClick = { onPick(value) },
                label = { Text(stringResource(label), fontSize = 13.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = if (value == null) MaterialTheme.colorScheme.surfaceVariant else bg,
                    selectedLabelColor = text[value] ?: MaterialTheme.colorScheme.onSurface
                )
            )
        }
    }
}
