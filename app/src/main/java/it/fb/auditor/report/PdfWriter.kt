// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.report

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.Locale

/**
 * Minimal PDF 1.4 writer: Helvetica (WinAnsi) text, JPEG images embedded as-is (DCTDecode),
 * lines. Objects are streamed to disk, so memory stays low even with many photos.
 * Coordinates for callers: points, origin TOP-left (converted internally).
 */
class PdfWriter(file: File, private val pageW: Float = 595f, private val pageH: Float = 842f) {
    private val out = CountingStream(BufferedOutputStream(FileOutputStream(file)))
    private val offsets = HashMap<Int, Long>()
    private var nextObj = 1
    private val pagesObj = reserve()
    private val fontRegular = reserve()
    private val fontBold = reserve()
    private val pageObjs = ArrayList<Int>()

    private var content: ByteArrayOutputStream? = null
    private val pageImages = LinkedHashMap<String, Int>()

    init {
        out.write("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1))
        writeObj(fontRegular, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
        writeObj(fontBold, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
    }

    // ---- images ----

    /** Embeds a JPEG once; returns its object number (reusable on several pages). */
    fun addImage(img: JpegImage): Int {
        val n = reserve()
        val dict = "<< /Type /XObject /Subtype /Image /Width ${img.width} /Height ${img.height} " +
            "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${img.bytes.size} >>"
        writeStream(n, dict, img.bytes)
        return n
    }

    // ---- pages ----

    fun beginPage() {
        content = ByteArrayOutputStream()
        pageImages.clear()
    }

    fun endPage() {
        val data = content!!.toByteArray()
        val contentObj = reserve()
        writeStream(contentObj, "<< /Length ${data.size} >>", data)
        val xobj = if (pageImages.isEmpty()) "" else
            "/XObject << " + pageImages.entries.joinToString(" ") { "/${it.key} ${it.value} 0 R" } + " >>"
        val page = reserve()
        writeObj(
            page,
            "<< /Type /Page /Parent $pagesObj 0 R /MediaBox [0 0 ${f(pageW)} ${f(pageH)}] " +
                "/Resources << /Font << /F1 $fontRegular 0 R /F2 $fontBold 0 R >> $xobj >> /Contents $contentObj 0 R >>"
        )
        pageObjs.add(page)
        content = null
    }

    /** Draws an image object inside the box (top-left x,y; width w; height h). */
    fun drawImage(imageObj: Int, x: Float, y: Float, w: Float, h: Float) {
        val name = "Im$imageObj"
        pageImages[name] = imageObj
        ops("q ${f(w)} 0 0 ${f(h)} ${f(x)} ${f(pageH - y - h)} cm /$name Do Q\n")
    }

    /** One line of text; y is the TOP of the line box. */
    fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, rgb: Int = 0x000000) {
        val baseline = pageH - y - size * 0.8f
        ops("BT /${if (bold) "F2" else "F1"} ${f(size)} Tf ${color(rgb)} rg ${f(x)} ${f(baseline)} Td (")
        content!!.write(escape(encode(s)))
        ops(") Tj ET\n")
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, rgb: Int, width: Float) {
        ops("${color(rgb)} RG ${f(width)} w ${f(x1)} ${f(pageH - y1)} m ${f(x2)} ${f(pageH - y2)} l S\n")
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, rgb: Int, width: Float) {
        ops("${color(rgb)} RG ${f(width)} w ${f(x)} ${f(pageH - y - h)} ${f(w)} ${f(h)} re S\n")
    }

    /** Filled rectangle (no border), top-left x,y. */
    fun fillRect(x: Float, y: Float, w: Float, h: Float, rgb: Int) {
        ops("${color(rgb)} rg ${f(x)} ${f(pageH - y - h)} ${f(w)} ${f(h)} re f\n")
    }

    fun close(title: String) {
        writeObj(pagesObj, "<< /Type /Pages /Kids [${pageObjs.joinToString(" ") { "$it 0 R" }}] /Count ${pageObjs.size} >>")
        val info = reserve()
        val t = String(escape(encode(title)), Charsets.ISO_8859_1)
        writeObj(info, "<< /Title ($t) /Producer (FB Auditor - Free Basic Auditor) /Creator (FB Auditor) >>")
        val catalog = reserve()
        writeObj(catalog, "<< /Type /Catalog /Pages $pagesObj 0 R >>")
        val xref = out.count
        val sb = StringBuilder()
        sb.append("xref\n0 ${nextObj}\n")
        sb.append("0000000000 65535 f \n")
        for (i in 1 until nextObj) sb.append(String.format(Locale.US, "%010d 00000 n \n", offsets[i] ?: 0L))
        sb.append("trailer\n<< /Size $nextObj /Root $catalog 0 R /Info $info 0 R >>\nstartxref\n$xref\n%%EOF\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.close()
    }

    // ---- text measuring and wrapping ----

    fun width(s: String, size: Float, bold: Boolean): Float {
        val table = if (bold) HELVETICA_BOLD else HELVETICA
        var units = 0
        for (b in encode(s)) {
            val c = b.toInt() and 0xFF
            if (c >= 32) units += table[c - 32]
        }
        return units * size / 1000f
    }

    /** Wraps text to maxWidth; at most maxLines lines, the last one ending with "…" if cut. */
    fun wrap(text: String, size: Float, bold: Boolean, maxWidth: Float, maxLines: Int): List<String> {
        val lines = ArrayList<String>()
        for (para in text.replace("\r", "").split("\n")) {
            var cur = ""
            for (word in para.split(" ")) {
                val candidate = if (cur.isEmpty()) word else "$cur $word"
                if (width(candidate, size, bold) <= maxWidth) {
                    cur = candidate
                } else {
                    if (cur.isNotEmpty()) lines.add(cur)
                    var w = word
                    while (width(w, size, bold) > maxWidth && w.length > 1) {   // very long word: break it
                        var k = w.length - 1
                        while (k > 1 && width(w.substring(0, k), size, bold) > maxWidth) k--
                        lines.add(w.substring(0, k))
                        w = w.substring(k)
                    }
                    cur = w
                }
            }
            lines.add(cur)
        }
        if (lines.size <= maxLines) return lines
        val kept = lines.subList(0, maxLines).toMutableList()
        var last = kept[maxLines - 1]
        while (last.isNotEmpty() && width("$last…", size, bold) > maxWidth) last = last.dropLast(1)
        kept[maxLines - 1] = "$last…"
        return kept
    }

    // ---- internals ----

    private fun reserve(): Int = nextObj++

    private fun writeObj(n: Int, body: String) {
        offsets[n] = out.count
        out.write("$n 0 obj\n$body\nendobj\n".toByteArray(Charsets.ISO_8859_1))
    }

    private fun writeStream(n: Int, dict: String, data: ByteArray) {
        offsets[n] = out.count
        out.write("$n 0 obj\n$dict\nstream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(data)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
    }

    private fun ops(s: String) = content!!.write(s.toByteArray(Charsets.ISO_8859_1))

    private fun f(v: Float) = String.format(Locale.US, "%.2f", v)

    private fun color(rgb: Int): String {
        val r = (rgb shr 16 and 0xFF) / 255f
        val g = (rgb shr 8 and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        return String.format(Locale.US, "%.3f %.3f %.3f", r, g, b)
    }

    /** The minus sign (U+2212) is not in WinAnsi: printed as a hyphen. */
    private fun encode(s: String): ByteArray = s.replace('\u2212', '-').toByteArray(WIN_ANSI)

    private fun escape(bytes: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(bytes.size + 8)
        for (b in bytes) {
            when (b.toInt() and 0xFF) {
                '('.code, ')'.code, '\\'.code -> { o.write('\\'.code); o.write(b.toInt()) }
                10, 13, 9 -> o.write(' '.code)
                else -> o.write(b.toInt())
            }
        }
        return o.toByteArray()
    }

    private class CountingStream(private val inner: java.io.OutputStream) : java.io.OutputStream() {
        var count = 0L
            private set

        override fun write(b: Int) {
            inner.write(b); count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            inner.write(b, off, len); count += len
        }

        override fun flush() = inner.flush()
        override fun close() = inner.close()
    }

    companion object {
        private val WIN_ANSI: Charset = Charset.forName("windows-1252")

        // Glyph widths (1/1000 em) for WinAnsi codes 32..255 — standard Adobe Helvetica metrics
        private val HELVETICA = intArrayOf(
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
            1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
            333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584, 350,
            556, 350, 222, 556, 333, 1000, 556, 556, 333, 1000, 667, 333, 1000, 350, 611, 350, 350, 222, 222, 333, 333, 350, 556, 1000, 333, 1000, 500, 333, 944, 350, 500, 667,
            278, 333, 556, 556, 556, 556, 260, 556, 333, 737, 370, 556, 584, 333, 737, 333, 400, 584, 333, 333, 333, 556, 537, 278, 333, 333, 365, 556, 834, 834, 834, 611,
            667, 667, 667, 667, 667, 667, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278, 722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
            556, 556, 556, 556, 556, 556, 889, 500, 556, 556, 556, 556, 278, 278, 278, 278, 556, 556, 556, 556, 556, 556, 556, 584, 611, 556, 556, 556, 556, 500, 556, 500
        )
        private val HELVETICA_BOLD = intArrayOf(
            278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
            975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
            333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611, 611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584, 350,
            556, 350, 278, 556, 500, 1000, 556, 556, 333, 1000, 667, 333, 1000, 350, 611, 350, 350, 278, 278, 500, 500, 350, 556, 1000, 333, 1000, 556, 333, 944, 350, 500, 667,
            278, 333, 556, 556, 556, 556, 280, 556, 333, 737, 370, 556, 584, 333, 737, 333, 400, 584, 333, 333, 333, 611, 556, 278, 333, 333, 365, 556, 834, 834, 834, 611,
            722, 722, 722, 722, 722, 722, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278, 722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
            556, 556, 556, 556, 556, 556, 889, 556, 556, 556, 556, 556, 278, 278, 278, 278, 611, 611, 611, 611, 611, 611, 611, 584, 611, 611, 611, 611, 611, 556, 611, 556
        )
    }
}
