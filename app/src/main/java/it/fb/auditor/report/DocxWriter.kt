// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.report

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Minimal .docx (Office Open XML) writer: Word styles (Title, Heading 2, Caption) so the report can be
 * extended in the office without reformatting; JPEG images stored as-is.
 */
class DocxWriter(file: File, private val langTag: String) {
    private val zip = ZipOutputStream(BufferedOutputStream(FileOutputStream(file)))
    private val body = StringBuilder()
    private val rels = StringBuilder()
    private var imageCount = 0
    private var drawingId = 0
    private var tableOpen = false
    private var cellsInRow = 0

    init {
        put("[Content_Types].xml", CONTENT_TYPES)
        put("_rels/.rels", ROOT_RELS)
    }

    /** Stores a JPEG in the package; returns its relationship id. */
    fun addImage(img: JpegImage): String {
        imageCount++
        val name = "image$imageCount.jpeg"
        zip.putNextEntry(ZipEntry("word/media/$name"))
        zip.write(img.bytes)
        zip.closeEntry()
        val rid = "rIdImg$imageCount"
        rels.append("<Relationship Id=\"$rid\" Type=\"$R_IMAGE\" Target=\"media/$name\"/>")
        return rid
    }

    fun paragraph(text: String, style: String? = null, keepNext: Boolean = false) {
        closeGrid()
        body.append(p(text, style, keepNext))
    }

    /** Label paragraph (e.g. "F03 · 10:42") followed by a coloured badge ("Da verificare"). */
    fun labelParagraph(text: String, badge: Badge?, style: String = "Heading2", keepNext: Boolean = true) {
        closeGrid()
        body.append(labelP(text, badge, style, keepNext))
    }

    class Badge(val text: String, val fillHex: String, val colorHex: String)

    /** A paragraph holding one or more images (cm sizes); a line break after every `perRow` images. */
    fun imagesParagraph(images: List<Pair<String, Pair<Double, Double>>>, perRow: Int, keepNext: Boolean = true) {
        body.append(imagesP(images, perRow, keepNext))
    }

    /** Room title (Word "Heading 1"), outside any grid. */
    fun sectionHeading(text: String) {
        closeGrid()
        body.append(p(text, "Heading1", true))
    }

    fun pageBreak() {
        body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
    }

    // ---- 2-column grid (4 photos per page) ----

    fun gridCell(content: GridCell) {
        if (!tableOpen) {
            body.append(
                "<w:tbl><w:tblPr><w:tblW w:w=\"$CONTENT_W\" w:type=\"dxa\"/><w:tblLayout w:type=\"fixed\"/></w:tblPr>" +
                    "<w:tblGrid><w:gridCol w:w=\"${CONTENT_W / 2}\"/><w:gridCol w:w=\"${CONTENT_W / 2}\"/></w:tblGrid>"
            )
            tableOpen = true
        }
        if (cellsInRow == 0) body.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
        body.append("<w:tc><w:tcPr><w:tcW w:w=\"${CONTENT_W / 2}\" w:type=\"dxa\"/></w:tcPr>")
        body.append(labelP(content.label, content.badge, "Heading2", true))
        body.append(imagesP(content.images, content.perRow, true))
        body.append(p(content.caption, "Caption", false))
        body.append("</w:tc>")
        cellsInRow++
        if (cellsInRow == 2) {
            body.append("</w:tr>")
            cellsInRow = 0
        }
    }

    class GridCell(
        val label: String, val images: List<Pair<String, Pair<Double, Double>>>, val perRow: Int, val caption: String,
        val badge: Badge? = null
    )

    private fun closeGrid() {
        if (!tableOpen) return
        if (cellsInRow == 1) {
            body.append("<w:tc><w:tcPr><w:tcW w:w=\"${CONTENT_W / 2}\" w:type=\"dxa\"/></w:tcPr><w:p/></w:tc></w:tr>")
            cellsInRow = 0
        }
        body.append("</w:tbl><w:p/>")
        tableOpen = false
    }

    fun finish(footerText: String, pageWord: String, ofWord: String, footerLogo: JpegImage? = null) {
        closeGrid()
        val doc = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:document $NS><w:body>$body" +
            "<w:sectPr><w:footerReference w:type=\"default\" r:id=\"rIdFooter\"/>" +
            "<w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
            "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/>" +
            "</w:sectPr></w:body></w:document>"
        put("word/document.xml", doc)
        put(
            "word/_rels/document.xml.rels",
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rIdStyles\" Type=\"$R_STYLES\" Target=\"styles.xml\"/>" +
                "<Relationship Id=\"rIdFooter\" Type=\"$R_FOOTER\" Target=\"footer1.xml\"/>" +
                rels + "</Relationships>"
        )
        put("word/styles.xml", styles(langTag))
        var logoRun = ""
        if (footerLogo != null) {
            zip.putNextEntry(ZipEntry("word/media/footer_logo.jpeg"))
            zip.write(footerLogo.bytes)
            zip.closeEntry()
            put(
                "word/_rels/footer1.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rIdLogo\" Type=\"$R_IMAGE\" Target=\"media/footer_logo.jpeg\"/></Relationships>"
            )
            drawingId = 9000
            logoRun = drawing("rIdLogo", 0.7, 0.7) + "<w:r><w:t xml:space=\"preserve\">  </w:t></w:r>"
        }
        put("word/footer1.xml", footer(logoRun, footerText, pageWord, ofWord))
        zip.close()
    }

    // ---- xml helpers ----

    private fun p(text: String, style: String?, keepNext: Boolean): String {
        val ppr = StringBuilder()
        if (style != null) ppr.append("<w:pStyle w:val=\"$style\"/>")
        if (keepNext) ppr.append("<w:keepNext/>")
        val pPr = if (ppr.isEmpty()) "" else "<w:pPr>$ppr</w:pPr>"
        val runs = text.split("\n").joinToString("<w:br/>") { "<w:t xml:space=\"preserve\">${esc(it)}</w:t>" }
        return "<w:p>$pPr<w:r>$runs</w:r></w:p>"
    }

    private fun labelP(text: String, badge: Badge?, style: String, keepNext: Boolean): String {
        if (badge == null) return p(text, style, keepNext)
        val ppr = "<w:pPr><w:pStyle w:val=\"$style\"/>" + (if (keepNext) "<w:keepNext/>" else "") + "</w:pPr>"
        return "<w:p>$ppr<w:r><w:t xml:space=\"preserve\">${esc(text)}  </w:t></w:r>" +
            "<w:r><w:rPr><w:color w:val=\"${badge.colorHex}\"/><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"${badge.fillHex}\"/></w:rPr>" +
            "<w:t xml:space=\"preserve\"> ${esc(badge.text)} </w:t></w:r></w:p>"
    }

    private fun imagesP(images: List<Pair<String, Pair<Double, Double>>>, perRow: Int, keepNext: Boolean): String {
        val sb = StringBuilder("<w:p><w:pPr>")
        if (keepNext) sb.append("<w:keepNext/>")
        sb.append("<w:spacing w:after=\"60\"/></w:pPr>")
        images.forEachIndexed { i, (rid, size) ->
            if (i > 0) sb.append(if (i % perRow == 0) "<w:r><w:br/></w:r>" else "<w:r><w:t xml:space=\"preserve\"> </w:t></w:r>")
            sb.append(drawing(rid, size.first, size.second))
        }
        sb.append("</w:p>")
        return sb.toString()
    }

    private fun drawing(rid: String, wCm: Double, hCm: Double): String {
        drawingId++
        val cx = (wCm * EMU_PER_CM).roundToLong()
        val cy = (hCm * EMU_PER_CM).roundToLong()
        return "<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
            "<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"$drawingId\" name=\"Picture $drawingId\"/>" +
            "<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>" +
            "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<pic:pic><pic:nvPicPr><pic:cNvPr id=\"$drawingId\" name=\"image$drawingId.jpeg\"/><pic:cNvPicPr/></pic:nvPicPr>" +
            "<pic:blipFill><a:blip r:embed=\"$rid\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
            "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm>" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>" +
            "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r>"
    }

    private fun put(name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    companion object {
        const val CONTENT_W = 9638           // A4 width minus 2 cm margins, in twips
        const val EMU_PER_CM = 360000.0

        /** Fits an image (pixel size) in a box (cm), keeping proportions. */
        fun fitCm(pxW: Int, pxH: Int, maxWcm: Double, maxHcm: Double): Pair<Double, Double> {
            val s = min(maxWcm / pxW, maxHcm / pxH)
            return Pair(pxW * s, pxH * s)
        }

        fun esc(s: String): String = buildString {
            for (c in s) {
                when {
                    c == '&' -> append("&amp;")
                    c == '<' -> append("&lt;")
                    c == '>' -> append("&gt;")
                    c == '"' -> append("&quot;")
                    c.code < 0x20 && c != '\t' -> append(' ')      // control chars are not allowed in XML
                    else -> append(c)
                }
            }
        }

        private const val NS =
            "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
                "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\""

        private const val R_IMAGE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/image"
        private const val R_STYLES = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles"
        private const val R_FOOTER = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer"

        private const val CONTENT_TYPES =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                "<Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>" +
                "</Types>"

        private const val ROOT_RELS =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "</Relationships>"

        private fun styles(lang: String) =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                "<w:docDefaults><w:rPrDefault><w:rPr>" +
                "<w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Calibri\" w:cs=\"Calibri\"/>" +
                "<w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/><w:lang w:val=\"${esc(lang)}\"/>" +
                "</w:rPr></w:rPrDefault>" +
                "<w:pPrDefault><w:pPr><w:spacing w:after=\"80\" w:line=\"259\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault>" +
                "</w:docDefaults>" +
                "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
                "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/>" +
                "<w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:spacing w:before=\"120\" w:after=\"60\"/></w:pPr>" +
                "<w:rPr><w:b/><w:color w:val=\"0B2D6B\"/><w:sz w:val=\"36\"/><w:szCs w:val=\"36\"/></w:rPr></w:style>" +
                "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/>" +
                "<w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"280\" w:after=\"80\"/><w:outlineLvl w:val=\"0\"/></w:pPr>" +
                "<w:rPr><w:b/><w:color w:val=\"F28C00\"/><w:sz w:val=\"28\"/><w:szCs w:val=\"28\"/></w:rPr></w:style>" +
                "<w:style w:type=\"paragraph\" w:styleId=\"Heading2\"><w:name w:val=\"heading 2\"/><w:basedOn w:val=\"Normal\"/>" +
                "<w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"200\" w:after=\"40\"/><w:outlineLvl w:val=\"1\"/></w:pPr>" +
                "<w:rPr><w:b/><w:color w:val=\"0B2D6B\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:style>" +
                "<w:style w:type=\"paragraph\" w:styleId=\"Caption\"><w:name w:val=\"caption\"/><w:basedOn w:val=\"Normal\"/>" +
                "<w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:spacing w:after=\"160\"/></w:pPr>" +
                "<w:rPr><w:sz w:val=\"21\"/><w:szCs w:val=\"21\"/></w:rPr></w:style>" +
                "<w:style w:type=\"paragraph\" w:customStyle=\"1\" w:styleId=\"Info\"><w:name w:val=\"Info\"/><w:basedOn w:val=\"Normal\"/>" +
                "<w:qFormat/><w:pPr><w:spacing w:after=\"0\"/></w:pPr><w:rPr><w:color w:val=\"444444\"/><w:sz w:val=\"19\"/><w:szCs w:val=\"19\"/></w:rPr></w:style>" +
                "<w:style w:type=\"paragraph\" w:styleId=\"Footer\"><w:name w:val=\"footer\"/><w:basedOn w:val=\"Normal\"/>" +
                "<w:pPr><w:spacing w:after=\"0\"/></w:pPr><w:rPr><w:color w:val=\"666666\"/><w:sz w:val=\"15\"/><w:szCs w:val=\"16\"/></w:rPr></w:style>" +
                "<w:style w:type=\"table\" w:default=\"1\" w:styleId=\"TableNormal\"><w:name w:val=\"Normal Table\"/>" +
                "<w:tblPr><w:tblInd w:w=\"0\" w:type=\"dxa\"/><w:tblCellMar><w:top w:w=\"0\" w:type=\"dxa\"/>" +
                "<w:left w:w=\"108\" w:type=\"dxa\"/><w:bottom w:w=\"0\" w:type=\"dxa\"/><w:right w:w=\"108\" w:type=\"dxa\"/>" +
                "</w:tblCellMar></w:tblPr></w:style>" +
                "</w:styles>"

        private fun field(code: String) =
            "<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r>" +
                "<w:r><w:instrText xml:space=\"preserve\"> $code </w:instrText></w:r>" +
                "<w:r><w:fldChar w:fldCharType=\"separate\"/></w:r>" +
                "<w:r><w:t>1</w:t></w:r>" +
                "<w:r><w:fldChar w:fldCharType=\"end\"/></w:r>"

        private fun footer(logoRun: String, text: String, pageWord: String, ofWord: String) =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<w:ftr $NS><w:p><w:pPr><w:pStyle w:val=\"Footer\"/></w:pPr>" + logoRun +
                "<w:r><w:t xml:space=\"preserve\">${esc(text)} · ${esc(pageWord)} </w:t></w:r>" +
                field("PAGE") +
                "<w:r><w:t xml:space=\"preserve\"> ${esc(ofWord)} </w:t></w:r>" +
                field("NUMPAGES") +
                "</w:p></w:ftr>"
    }
}
