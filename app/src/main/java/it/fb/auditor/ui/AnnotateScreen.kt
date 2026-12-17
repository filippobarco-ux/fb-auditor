// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import it.fb.auditor.R
import it.fb.auditor.data.Item
import it.fb.auditor.report.ImagePrep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Annotation shapes, in image pixel coordinates. */
sealed class Shape {
    abstract val color: Int
}

data class ArrowShape(val x1: Float, val y1: Float, val x2: Float, val y2: Float, override val color: Int) : Shape()
data class EllipseShape(val x1: Float, val y1: Float, val x2: Float, val y2: Float, override val color: Int) : Shape()
data class FreeShape(val points: List<Offset>, override val color: Int) : Shape()
data class TextShape(val x: Float, val y: Float, val text: String, override val color: Int) : Shape()

private enum class Tool { ARROW, CIRCLE, FREE, TEXT }

private val RED = 0xFFE53935.toInt()
private val YELLOW = 0xFFFFC20E.toInt()
private val WHITE = 0xFFFFFFFF.toInt()

/** Draws the shapes on an Android canvas (used both on screen and when saving at full resolution). */
fun renderShapes(c: android.graphics.Canvas, shapes: List<Shape>, imageWidth: Int) {
    val stroke = max(3f, imageWidth * 0.008f)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (s in shapes) {
        p.color = s.color
        when (s) {
            is ArrowShape -> {
                c.drawLine(s.x1, s.y1, s.x2, s.y2, p)
                val a = atan2(s.y2 - s.y1, s.x2 - s.x1)
                val len = stroke * 5f
                for (d in listOf(2.6f, -2.6f)) {
                    c.drawLine(s.x2, s.y2, s.x2 + len * cos(a + d), s.y2 + len * sin(a + d), p)
                }
            }
            is EllipseShape -> c.drawOval(RectF(min(s.x1, s.x2), min(s.y1, s.y2), max(s.x1, s.x2), max(s.y1, s.y2)), p)
            is FreeShape -> if (s.points.size > 1) {
                val path = Path()
                path.moveTo(s.points[0].x, s.points[0].y)
                for (pt in s.points.drop(1)) path.lineTo(pt.x, pt.y)
                c.drawPath(path, p)
            }
            is TextShape -> {
                val size = imageWidth * 0.045f
                val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = size * 0.15f; color = 0xFF000000.toInt(); textSize = size
                    isFakeBoldText = true
                }
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL; color = s.color; textSize = size; isFakeBoldText = true
                }
                c.drawText(s.text, s.x, s.y, outline)
                c.drawText(s.text, s.x, s.y, fill)
            }
        }
    }
}

/**
 * Annotates a photo. The result is saved as a copy (…_ann.jpg); the original is never modified.
 * onSaved(relativePath) after saving; onSaved(null) when annotations are removed.
 */
@Composable
fun AnnotateScreen(dir: File, item: Item, onSaved: (String?) -> Unit, onCancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    val base by produceState<Bitmap?>(initialValue = null, item.id) {
        value = withContext(Dispatchers.IO) { ImagePrep.loadUpright(ImagePrep.source(dir, item), 2048) }
    }
    val shapes = remember { mutableStateListOf<Shape>() }
    var current by remember { mutableStateOf<Shape?>(null) }
    var tool by remember { mutableStateOf(Tool.ARROW) }
    var color by remember { mutableIntStateOf(RED) }
    var textAt by remember { mutableStateOf<Offset?>(null) }
    var saving by remember { mutableStateOf(false) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text("← " + stringResource(R.string.back)) }
            Text(item.label(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { if (shapes.isNotEmpty()) shapes.removeAt(shapes.size - 1) }, enabled = shapes.isNotEmpty()) {
                Text(stringResource(R.string.annot_undo))
            }
            Button(enabled = shapes.isNotEmpty() && !saving && base != null, onClick = onClick@{
                val b = base ?: return@onClick
                saving = true
                val toDraw = shapes.toList()
                scope.launch {
                    val rel = withContext(Dispatchers.IO) {
                        val out = b.copy(Bitmap.Config.ARGB_8888, true)
                        renderShapes(android.graphics.Canvas(out), toDraw, out.width)
                        val name = File(item.file).nameWithoutExtension + "_ann.jpg"
                        val f = File(dir, "media/$name")
                        FileOutputStream(f).use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        out.recycle()
                        "media/$name"
                    }
                    saving = false
                    onSaved(rel)
                }
            }) { Text(stringResource(R.string.annot_save)) }
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().background(Color.Black).onSizeChanged { box = it }
        ) {
            val b = base
            if (b != null && box.width > 0) {
                val img = remember(b) { b.asImageBitmap() }
                val scale = min(box.width / b.width.toFloat(), box.height / b.height.toFloat())
                val offX = (box.width - b.width * scale) / 2f
                val offY = (box.height - b.height * scale) / 2f
                fun toImg(o: Offset) = Offset((o.x - offX) / scale, (o.y - offY) / scale)

                Canvas(
                    Modifier.fillMaxSize().pointerInput(tool, color, scale, offX, offY) {
                        if (tool == Tool.TEXT) {
                            detectTapGestures { pos -> textAt = toImg(pos) }
                        } else {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    val q = toImg(pos)
                                    current = when (tool) {
                                        Tool.ARROW -> ArrowShape(q.x, q.y, q.x, q.y, color)
                                        Tool.CIRCLE -> EllipseShape(q.x, q.y, q.x, q.y, color)
                                        else -> FreeShape(listOf(q), color)
                                    }
                                },
                                onDrag = { change, _ ->
                                    val q = toImg(change.position)
                                    current = when (val cur = current) {
                                        is ArrowShape -> cur.copy(x2 = q.x, y2 = q.y)
                                        is EllipseShape -> cur.copy(x2 = q.x, y2 = q.y)
                                        is FreeShape -> cur.copy(points = cur.points + q)
                                        else -> cur
                                    }
                                    change.consume()
                                },
                                onDragEnd = {
                                    current?.let { shapes.add(it) }
                                    current = null
                                },
                                onDragCancel = { current = null }
                            )
                        }
                    }
                ) {
                    drawImage(
                        image = img,
                        dstOffset = IntOffset(offX.toInt(), offY.toInt()),
                        dstSize = IntSize((b.width * scale).toInt(), (b.height * scale).toInt())
                    )
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        nc.save()
                        nc.translate(offX, offY)
                        nc.scale(scale, scale)
                        renderShapes(nc, shapes.toList() + listOfNotNull(current), b.width)
                        nc.restore()
                    }
                }
            }
        }

        // Tools and colours
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Tool.ARROW to R.string.annot_arrow,
                Tool.CIRCLE to R.string.annot_circle,
                Tool.FREE to R.string.annot_free,
                Tool.TEXT to R.string.annot_text
            ).forEach { (t, label) ->
                if (tool == t) Button(onClick = { tool = t }) { Text(stringResource(label)) }
                else OutlinedButton(onClick = { tool = t }) { Text(stringResource(label)) }
            }
            Spacer(Modifier.size(8.dp))
            listOf(RED, YELLOW, WHITE).forEach { c ->
                Box(
                    Modifier.size(36.dp)
                        .background(Color(c), CircleShape)
                        .border(if (color == c) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .clickable { color = c }
                )
            }
        }
        if (item.annotated != null) {
            TextButton(onClick = {
                File(dir, item.annotated).delete()
                onSaved(null)
            }, modifier = Modifier.padding(start = 8.dp)) { Text(stringResource(R.string.annot_remove)) }
        }
    }

    textAt?.let { pos ->
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { textAt = null },
            title = { Text(stringResource(R.string.annot_text_prompt)) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    shapes.add(TextShape(pos.x, pos.y, text.trim(), color))
                    textAt = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { textAt = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
