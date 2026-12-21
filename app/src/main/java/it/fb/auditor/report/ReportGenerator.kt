// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.report

import android.content.Context
import it.fb.auditor.R
import it.fb.auditor.data.Block
import it.fb.auditor.data.Flag
import it.fb.auditor.data.ItemType
import it.fb.auditor.data.Survey
import it.fb.auditor.data.SurveyOps
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Quick-Report di Sopralluogo": header with the survey data, then rooms, photos and (optionally) video names.
 * PDF and Word share the same prepared JPEGs. PDF layout flows: 1, 2 or 4 photo blocks per page,
 * room titles and video lines take only the space they need.
 */
class ReportGenerator(
    private val ctx: Context,
    private val dir: File,
    private val s: Survey,
    private val perPage: Int,
    private val includeVideos: Boolean,
    /** Language of the report headings (captions stay as written). */
    private val locale: Locale = Locale.getDefault()
) {

    class Result(val pdf: File?, val docx: File?, val blocks: Int)

    private sealed class Entry
    private class RoomTitle(val name: String) : Entry()
    private class Photo(val block: Block) : Entry()
    private class Video(val block: Block) : Entry()
    private class Note(val block: Block) : Entry()

    private class Placed(val entry: Entry, val x: Float, val y: Float, val w: Float, val h: Float, val continued: Boolean = false)

    private val time = SimpleDateFormat("HH:mm", locale)

    fun blocksForReport(): List<Block> =
        SurveyOps.blocks(s)
            .map { b ->
                b.copy(items = b.items.filter {
                    it.inReport && when (it.type) {
                        ItemType.VIDEO -> includeVideos
                        ItemType.NOTE -> it.caption.isNotBlank()
                        else -> true
                    }
                })
            }
            .filter { it.items.isNotEmpty() }

    private fun entries(blocks: List<Block>): List<Entry> {
        val out = ArrayList<Entry>()
        var lastRoom: String? = null
        var first = true
        for (b in blocks) {
            val name = SurveyOps.roomName(s, b.roomId)
            if (name != null && (first || b.roomId != lastRoom)) out += RoomTitle(name)
            lastRoom = b.roomId
            first = false
            out += when {
                b.isVideo -> Video(b)
                b.isNote -> Note(b)
                else -> Photo(b)
            }
        }
        return out
    }

    fun run(outDir: File, makePdf: Boolean = true, makeDocx: Boolean = true): Result {
        val blocks = blocksForReport()
        val entries = entries(blocks)
        val base = dir.name
        val pdfFile = File(outDir, "Report_$base.pdf")
        val docxFile = File(outDir, "Report_$base.docx")
        val logo = ImagePrep.logoJpeg(ctx)
        val info = infoLines(blocks)
        val docTitle = ctx.getString(R.string.rep_doc_title)

        if (makePdf) writePdf(pdfFile, entries, info, docTitle, logo)
        if (makeDocx) writeDocx(docxFile, entries, info, docTitle, logo, blocks.isEmpty())
        return Result(if (makePdf) pdfFile else null, if (makeDocx) docxFile else null, blocks.size)
    }

    // ======================= PDF =======================

    private fun writePdf(file: File, entries: List<Entry>, info: List<String>, docTitle: String, logo: JpegImage?) {
        val pdf = PdfWriter(file)
        val logoObj = logo?.let { pdf.addImage(it) }
        val contentW = PAGE_W - 2 * M
        val bottom = PAGE_H - M - 28f
        val headerBottom = measureHeader(pdf, docTitle, info, contentW) + 12f
        val cols = if (perPage == 4) 2 else 1
        val rows = if (perPage == 1) 1 else 2
        val slotW = (contentW - (cols - 1) * GAP) / cols
        val slotH = (bottom - M - (rows - 1) * GAP - ROOM_H) / rows   // room for one title per page

        // ---- layout pass ----
        val pages = ArrayList<MutableList<Placed>>()
        pages.add(ArrayList())
        var y = headerBottom
        var col = 0
        var rowH = 0f
        var currentRoom: String? = null

        fun endRow() {
            if (col > 0) {
                y += rowH + GAP; col = 0; rowH = 0f
            }
        }

        fun newPage(continueRoom: Boolean) {
            pages.add(ArrayList())
            y = M
            col = 0
            rowH = 0f
            val r = currentRoom
            if (continueRoom && r != null) {
                pages.last().add(Placed(RoomTitle(r), M, y, contentW, ROOM_H, continued = true))
                y += ROOM_H
            }
        }

        for (e in entries) {
            when (e) {
                is RoomTitle -> {
                    endRow()
                    currentRoom = e.name
                    if (y + ROOM_H + slotH * 0.6f > bottom) newPage(false)
                    pages.last().add(Placed(e, M, y, contentW, ROOM_H))
                    y += ROOM_H
                }
                is Video -> {
                    endRow()
                    val h = videoHeight(pdf, e.block, contentW)
                    if (y + h > bottom) newPage(true)
                    pages.last().add(Placed(e, M, y, contentW, h))
                    y += h + 4f
                }
                is Note -> {
                    endRow()
                    val h = noteHeight(pdf, e.block, contentW)
                    if (y + h > bottom) newPage(true)
                    pages.last().add(Placed(e, M, y, contentW, h))
                    y += h + 6f
                }
                is Photo -> {
                    if (col == 0) {
                        val avail = bottom - y
                        rowH = when {
                            avail >= slotH -> slotH
                            avail >= slotH * 0.75f -> avail          // shrink a little rather than waste the page
                            else -> { newPage(true); slotH }
                        }
                    }
                    pages.last().add(Placed(e, M + col * (slotW + GAP), y, slotW, rowH))
                    col++
                    if (col == cols) endRow()
                }
            }
        }

        // ---- drawing pass ----
        pages.forEachIndexed { p, placed ->
            pdf.beginPage()
            if (p == 0) drawHeader(pdf, docTitle, info, contentW)
            drawFooter(pdf, logoObj, p + 1, pages.size)
            for (pl in placed) {
                when (val e = pl.entry) {
                    is RoomTitle -> {
                        val t = if (pl.continued) e.name + " " + ctx.getString(R.string.rep_continued) else e.name
                        pdf.text(pdf.wrap(t, 12.5f, true, pl.w, 1).first(), pl.x, pl.y + 2f, 12.5f, true, if (pl.continued) GREY else ORANGE)
                    }
                    is Video -> drawVideo(pdf, e.block, pl)
                    is Note -> drawNote(pdf, e.block, pl)
                    is Photo -> drawPhoto(pdf, e.block, pl)
                }
            }
            pdf.endPage()
        }
        pdf.close(s.title)
    }

    private fun measureHeader(pdf: PdfWriter, docTitle: String, info: List<String>, w: Float): Float {
        var y = M + 22f
        for (line in info) y += pdf.wrap(line, 9.5f, false, w, 2).size * 12.5f
        return y + 6f
    }

    private fun drawHeader(pdf: PdfWriter, docTitle: String, info: List<String>, w: Float) {
        pdf.text(docTitle, M, M, 17f, true, NAVY)
        var y = M + 22f
        for (line in info) {
            val sep = line.indexOf(": ")
            for ((k, l) in pdf.wrap(line, 9.5f, false, w, 2).withIndex()) {
                if (k == 0 && sep > 0) {
                    // label in bold, value regular
                    val label = l.substring(0, minOf(sep + 1, l.length))
                    pdf.text(label, M, y, 9.5f, true, NAVY)
                    pdf.text(l.substring(label.length), M + pdf.width(label, 9.5f, true), y, 9.5f, false, 0x222222)
                } else {
                    pdf.text(l, M, y, 9.5f, false, 0x222222)
                }
                y += 12.5f
            }
        }
        y += 4f
        pdf.line(M, y, PAGE_W - M, y, NAVY, 1f)
    }

    private fun drawFooter(pdf: PdfWriter, logo: Int?, page: Int, pages: Int) {
        val top = PAGE_H - M - 16f
        pdf.line(M, top - 6f, PAGE_W - M, top - 6f, LIGHT, 0.5f)
        var x = M
        if (logo != null) {
            pdf.drawImage(logo, M, top - 2f, 18f, 18f)
            x += 24f
        }
        val right = ctx.getString(R.string.rep_page_of, page, pages)
        val rightW = pdf.width(right, 7.5f, false)
        val credit = pdf.wrap(ctx.getString(R.string.rep_generated), 7f, false, PAGE_W - M - x - rightW - 12f, 1).first()
        pdf.text(credit, x, top + 2f, 7f, false, GREY)
        pdf.text(right, PAGE_W - M - rightW, top + 2f, 7.5f, false, GREY)
    }

    private fun photoLabel(b: Block) =
        b.label() + b.levelTag() + (if (b.imported) " imp" else "") + " · " + time.format(Date(b.firstTimeMs))

    /** Text and colours of the segnalazione badge (light background, dark text: readable in black and white too). */
    private fun badge(b: Block): Triple<String, Int, Int>? = when (b.flag) {
        Flag.OK -> Triple(ctx.getString(R.string.flag_ok), 0xDDF2DC, 0x1B4D1E)
        Flag.CHECK -> Triple(ctx.getString(R.string.flag_check), 0xFFF3C4, 0x6B4E00)
        Flag.NOT_OK -> Triple(ctx.getString(R.string.flag_not_ok), 0xFCDADA, 0x8C1D18)
        else -> null
    }

    private fun docxBadge(b: Block): DocxWriter.Badge? =
        badge(b)?.let { (t, bg, fg) -> DocxWriter.Badge(t, String.format("%06X", bg), String.format("%06X", fg)) }

    /** Bold label followed by the badge, on one line. */
    private fun drawLabel(pdf: PdfWriter, text: String, b: Block, x: Float, y: Float, w: Float) {
        val bd = badge(b)
        val badgeW = if (bd == null) 0f else pdf.width(bd.first, 8.5f, true) + 10f
        val label = pdf.wrap(text, 10.5f, true, w - badgeW - 8f, 1).first()
        pdf.text(label, x, y, 10.5f, true, NAVY)
        if (bd != null) {
            val bx = x + pdf.width(label, 10.5f, true) + 8f
            pdf.fillRect(bx, y - 1.5f, badgeW, 13f, bd.second)
            pdf.text(bd.first, bx + 5f, y + 1f, 8.5f, true, bd.third)
        }
    }

    private fun drawPhoto(pdf: PdfWriter, b: Block, pl: Placed) {
        val x = pl.x
        val y = pl.y
        val w = pl.w
        val h = pl.h
        drawLabel(pdf, photoLabel(b), b, x, y, w)
        val capSize = 9.5f
        val capLine = 12f
        val maxCapLines = when (perPage) { 1 -> 14; 2 -> 6; else -> 5 }
        val capLines = if (b.caption.isBlank()) emptyList() else pdf.wrap(b.caption, capSize, false, w, maxCapLines)
        val imgTop = y + 15f
        val imgBottom = y + h - (if (capLines.isEmpty()) 0f else capLines.size * capLine + 6f)
        val images = b.items.mapNotNull { ImagePrep.reportJpeg(dir, it) }
        if (images.isNotEmpty() && imgBottom - imgTop > 20f) {
            val n = images.size
            val cols = when { n == 1 -> 1; n <= 4 -> 2; else -> 3 }
            val rows = ceil(n / cols.toDouble()).toInt()
            val g = 4f
            val cellW = (w - (cols - 1) * g) / cols
            val cellH = (imgBottom - imgTop - (rows - 1) * g) / rows
            images.forEachIndexed { i, img ->
                val cx = x + (i % cols) * (cellW + g)
                val cy = imgTop + (i / cols) * (cellH + g)
                val sc = min(cellW / img.width, cellH / img.height)
                val dw = img.width * sc
                val dh = img.height * sc
                val dx = cx + (cellW - dw) / 2f
                val dy = cy + (cellH - dh) / 2f
                val obj = pdf.addImage(img)
                pdf.drawImage(obj, dx, dy, dw, dh)
                pdf.rect(dx, dy, dw, dh, LIGHT, 0.5f)
            }
        }
        var cy = imgBottom + 6f
        for (l in capLines) {
            pdf.text(l, x, cy, capSize, false, 0x000000); cy += capLine
        }
    }

    private fun videoText(b: Block): String {
        val item = b.items.first()
        val title = b.caption.ifBlank { "—" }
        return title + "  (" + ctx.getString(R.string.rep_video_file, File(item.file).name) + ")"
    }

    private fun videoHeight(pdf: PdfWriter, b: Block, w: Float): Float =
        13f + pdf.wrap(videoText(b), 9.5f, false, w - 14f, 4).size * 12f + 4f

    private fun noteHeight(pdf: PdfWriter, b: Block, w: Float): Float =
        14f + pdf.wrap(b.caption, 9.5f, false, w - 14f, 12).size * 12f + 2f

    private fun drawNote(pdf: PdfWriter, b: Block, pl: Placed) {
        drawLabel(pdf, ctx.getString(R.string.rep_note_label, photoLabel(b)), b, pl.x, pl.y, pl.w)
        var y = pl.y + 14f
        val lines = pdf.wrap(b.caption, 9.5f, false, pl.w - 14f, 12)
        pdf.fillRect(pl.x + 3f, y - 1f, 2.5f, lines.size * 12f, NOTE_BAR)
        for (l in lines) {
            pdf.text(l, pl.x + 14f, y, 9.5f, false, 0x111111); y += 12f
        }
    }

    private fun drawVideo(pdf: PdfWriter, b: Block, pl: Placed) {
        drawLabel(pdf, ctx.getString(R.string.rep_video_label, photoLabel(b)), b, pl.x, pl.y, pl.w)
        var y = pl.y + 13f
        for (l in pdf.wrap(videoText(b), 9.5f, false, pl.w - 14f, 4)) {
            pdf.text(l, pl.x + 14f, y, 9.5f, false, 0x222222); y += 12f
        }
    }

    // ======================= Word =======================

    private fun writeDocx(file: File, entries: List<Entry>, info: List<String>, docTitle: String, logo: JpegImage?, empty: Boolean) {
        val docx = DocxWriter(file, locale.toLanguageTag())
        docx.paragraph(docTitle, "Title")
        info.forEach { docx.paragraph(it, "Info") }
        docx.paragraph("")
        var photosDone = 0
        var prev: Entry? = null
        for (e in entries) {
            when (e) {
                is RoomTitle -> {
                    if (perPage == 1 && photosDone > 0) docx.pageBreak()
                    docx.sectionHeading(e.name)
                }
                is Video -> {
                    docx.labelParagraph(ctx.getString(R.string.rep_video_label, photoLabel(e.block)), docxBadge(e.block))
                    docx.paragraph(videoText(e.block), "Caption")
                }
                is Note -> {
                    docx.labelParagraph(ctx.getString(R.string.rep_note_label, photoLabel(e.block)), docxBadge(e.block))
                    docx.paragraph(e.block.caption, "Caption")
                }
                is Photo -> {
                    if (perPage == 1 && photosDone > 0 && prev !is RoomTitle) docx.pageBreak()
                    docxPhoto(docx, e.block)
                    photosDone++
                }
            }
            prev = e
        }
        if (empty) docx.paragraph(ctx.getString(R.string.nothing_in_report))
        docx.finish(
            ctx.getString(R.string.rep_generated),
            ctx.getString(R.string.rep_page), ctx.getString(R.string.rep_of),
            logo
        )
    }

    private fun docxPhoto(docx: DocxWriter, b: Block) {
        val (maxW, maxH) = when (perPage) { 1 -> 16.0 to 19.0; 2 -> 16.0 to 8.8; else -> 7.8 to 6.0 }
        val images = b.items.mapNotNull { ImagePrep.reportJpeg(dir, it) }
        val n = maxOf(1, images.size)
        val cols = when { n == 1 -> 1; n <= 4 -> 2; else -> 3 }
        val rows = ceil(n / cols.toDouble()).toInt()
        val boxW = maxW / cols - (if (cols > 1) 0.15 else 0.0)
        val boxH = maxH / rows - (if (rows > 1) 0.15 else 0.0)
        val placed = images.map { docx.addImage(it) to DocxWriter.fitCm(it.width, it.height, boxW, boxH) }
        val label = photoLabel(b)
        if (perPage == 4) {
            docx.gridCell(DocxWriter.GridCell(label, placed, cols, b.caption, docxBadge(b)))
        } else {
            docx.labelParagraph(label, docxBadge(b))
            if (placed.isNotEmpty()) docx.imagesParagraph(placed, cols)
            if (b.caption.isNotBlank()) docx.paragraph(b.caption, "Caption")
        }
    }

    // ======================= texts =======================

    private fun infoLines(blocks: List<Block>): List<String> {
        val df = SimpleDateFormat("dd/MM/yyyy HH:mm", locale)
        val lines = ArrayList<String>()
        lines += ctx.getString(R.string.rep_title_label) + ": " + s.title
        s.client?.let { lines += ctx.getString(R.string.rep_client) + ": " + it }
        s.site?.let { lines += ctx.getString(R.string.rep_site) + ": " + it }
        lines += ctx.getString(R.string.rep_date) + ": " + df.format(Date(s.startMs))
        s.technician?.let { lines += ctx.getString(R.string.rep_tech) + ": " + it }
        s.attendees?.let { lines += ctx.getString(R.string.rep_attendees) + ": " + it }
        s.position?.let { p ->
            var t = String.format(Locale.US, "%.6f, %.6f (±%d m)", p.lat, p.lon, p.accuracyM.roundToInt())
            if (s.positionStatus == "ultima_nota") t += " – " + ctx.getString(R.string.rep_last_known, df.format(Date(p.timeMs)))
            lines += ctx.getString(R.string.rep_position) + ": " + t
        }
        val photos = blocks.sumOf { b -> b.items.count { it.type == ItemType.PHOTO } }
        val videos = blocks.sumOf { b -> b.items.count { it.type == ItemType.VIDEO } }
        val notes = blocks.sumOf { b -> b.items.count { it.type == ItemType.NOTE } }
        lines += ctx.getString(R.string.rep_photos) + ": " + photos +
            (if (videos > 0) " · " + ctx.getString(R.string.rep_videos) + ": " + videos else "") +
            (if (notes > 0) " · " + ctx.getString(R.string.rep_notes) + ": " + notes else "")
        return lines
    }

    companion object {
        private const val PAGE_W = 595f
        private const val PAGE_H = 842f
        private const val M = 40f
        private const val GAP = 14f
        private const val ROOM_H = 22f
        private const val NAVY = 0x0B2D6B
        private const val GREY = 0x666666
        private const val LIGHT = 0xBBBBBB
        private const val ORANGE = 0xD9770A
        private const val NOTE_BAR = 0x4FB3E8

        /** Context whose strings are in the given language ("it", "en", "de"); blank = app language. */
        fun localized(ctx: Context, tag: String): Context {
            if (tag.isBlank()) return ctx
            val conf = android.content.res.Configuration(ctx.resources.configuration)
            conf.setLocale(Locale.forLanguageTag(tag))
            return ctx.createConfigurationContext(conf)
        }

        /** ZIP with original photos, annotated copies and videos, as they are in the survey folder. */
        fun originalsZip(dir: File, s: Survey, outDir: File): File {
            val out = File(outDir, "Originali_${dir.name}.zip")
            ZipOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(out))).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)   // JPEG/MP4 are already compressed
                val files = s.items.sortedBy { it.order }.filter { it.file.isNotBlank() }.flatMap { listOfNotNull(it.file, it.annotated) }
                for (rel in files) {
                    val f = File(dir, rel)
                    if (!f.isFile) continue
                    zip.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            return out
        }

        /** Total size of the survey's video files, in bytes. */
        fun videoBytes(dir: File, s: Survey): Long =
            s.items.filter { it.type == ItemType.VIDEO }.sumOf { File(dir, it.file).takeIf { f -> f.isFile }?.length() ?: 0L }

        /** "Invia Sopralluogo": the Word report plus original photos (and annotated copies), videos only if asked. */
        fun surveyZip(dir: File, s: Survey, docx: File, includeVideos: Boolean, outDir: File): File {
            val out = File(outDir, "Sopralluogo_${dir.name}.zip")
            ZipOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(out))).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)
                zip.putNextEntry(ZipEntry(docx.name))
                docx.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                val files = s.items.sortedBy { it.order }
                    .filter { it.file.isNotBlank() && (includeVideos || it.type != ItemType.VIDEO) }
                    .flatMap { listOfNotNull(it.file, it.annotated) }
                for (rel in files) {
                    val f = File(dir, rel)
                    if (!f.isFile) continue
                    zip.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            return out
        }
    }
}
