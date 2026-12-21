// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.fb.auditor.R
import it.fb.auditor.data.AppSettings
import it.fb.auditor.data.Level
import it.fb.auditor.device.LevelReading
import it.fb.auditor.device.LevelSensor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Two-reading calibration (reversal method): reading 1, phone turned by 180° on the same spot, reading 2.
 * The tilt of the surface changes sign between the two, the sensor error does not:
 * the average of the two readings is the sensor error, saved and subtracted from every reading.
 */
@Composable
fun LevelCalibrationDialog(settings: AppSettings, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sensor = remember { LevelSensor(ctx) }   // without calibration
    var live by remember { mutableStateOf<LevelReading?>(null) }
    var step by remember { mutableIntStateOf(0) }   // 0 = reading 1, 1 = reading 2, 2 = done
    var measuring by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf<FloatArray?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        sensor.start { live = it }
        onDispose { sensor.stop() }
    }

    fun deg(a: Float, z: Float) = Math.toDegrees(atan2(a.toDouble(), abs(z.toDouble())))

    fun isFlat(g: FloatArray): Boolean {
        val n = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        return n > 1f && g[2] > 0f && Math.toDegrees(acos((g[2] / n).toDouble())) < 10.0
    }

    /** Waits for the phone to settle, then averages the filtered gravity for 1.5 s. */
    fun measure(then: (FloatArray) -> Unit) {
        measuring = true
        error = null
        scope.launch {
            delay(700)
            val sum = FloatArray(3)
            var n = 0
            repeat(30) {
                val g = sensor.rawGravity
                for (i in 0..2) sum[i] += g[i]
                n++
                delay(50)
            }
            measuring = false
            then(FloatArray(3) { sum[it] / n })
        }
    }

    fun onMeasure() {
        if (step == 0) measure { g ->
            if (!isFlat(g)) {
                error = ctx.getString(R.string.cal_error_flat)
            } else {
                first = g
                step = 1
            }
        } else if (step == 1) measure { g2 ->
            val g1 = first ?: return@measure
            if (!isFlat(g2)) {
                error = ctx.getString(R.string.cal_error_flat); return@measure
            }
            val bx = (g1[0] + g2[0]) / 2f
            val by = (g1[1] + g2[1]) / 2f
            if (hypot(bx, by) > 0.6f) {   // over ~3.5°: the phone moved or was not turned on the same spot
                error = ctx.getString(R.string.cal_error_moved)
                first = null
                step = 0
                return@measure
            }
            val z = (g1[2] + g2[2]) / 2f
            settings.setLevelCalibration(bx, by)
            val corr = Level(Level.FLAT, x = LevelReading.round1(deg(bx, z)), y = LevelReading.round1(deg(by, z))).text()
            val surf = Level(
                Level.FLAT,
                x = LevelReading.round1(deg((g1[0] - g2[0]) / 2f, z)),
                y = LevelReading.round1(deg((g1[1] - g2[1]) / 2f, z))
            ).text()
            result = ctx.getString(R.string.cal_done, corr, surf)
            step = 2
        }
    }

    AlertDialog(
        onDismissRequest = { if (!measuring) onDone() },
        title = { Text(stringResource(R.string.cal_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!sensor.available) {
                    Text(stringResource(R.string.level_unavailable))
                    return@Column
                }
                Text(stringResource(R.string.cal_step1), fontWeight = if (step == 0) FontWeight.Bold else FontWeight.Normal)
                Text(stringResource(R.string.cal_step2), fontWeight = if (step == 1) FontWeight.Bold else FontWeight.Normal)
                live?.let { r ->
                    Text(stringResource(R.string.cal_live, r.toLevel().text()), style = MaterialTheme.typography.bodySmall)
                }
                if (measuring) Text(stringResource(R.string.cal_measuring), color = MaterialTheme.colorScheme.primary)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                result?.let { Text(it, fontWeight = FontWeight.Bold) }
                Text(stringResource(R.string.cal_note), style = MaterialTheme.typography.bodySmall)
                if (step < 2) Button(
                    onClick = { onMeasure() },
                    enabled = !measuring,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(if (step == 0) R.string.cal_measure1 else R.string.cal_measure2)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDone, enabled = !measuring) {
                Text(stringResource(if (step == 2) R.string.ok else R.string.cancel))
            }
        }
    )
}
