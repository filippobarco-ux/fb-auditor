// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.fb.auditor.AppInfo
import it.fb.auditor.R

/** First start only: auditor name, Gboard tip, why permissions are asked. */
@Composable
fun WelcomeDialog(initialName: String, onStart: (String) -> Unit, onGuide: (String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = {},
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.fbau_logo), contentDescription = null, modifier = Modifier.size(40.dp).padding(end = 8.dp))
                Text(stringResource(R.string.welcome_title))
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.welcome_text))
                OutlinedTextField(
                    name, { name = it },
                    label = { Text(stringResource(R.string.auditor_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.tip_gboard), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.welcome_perms), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.welcome_editable), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = { Button(onClick = { onStart(name) }) { Text(stringResource(R.string.start)) } },
        dismissButton = { TextButton(onClick = { onGuide(name) }) { Text(stringResource(R.string.quick_guide)) } }
    )
}

/** Built-in quick guide: short sections, text only (the extended PDF guide has screenshots). */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val sections = listOf(
        R.string.help_1_t to R.string.help_1_b,
        R.string.help_2_t to R.string.help_2_b,
        R.string.help_3_t to R.string.help_3_b,
        R.string.help_4_t to R.string.help_4_b,
        R.string.help_5_t to R.string.help_5_b,
        R.string.help_6_t to R.string.help_6_b,
        R.string.help_7_t to R.string.help_7_b,
        R.string.help_8_t to R.string.help_8_b,
        R.string.help_9_t to R.string.help_9_b,
        R.string.help_10_t to R.string.help_10_b,
        R.string.help_11_t to R.string.help_11_b,
        R.string.help_12_t to R.string.help_12_b,
        R.string.help_photo_t to R.string.help_photo_b,
        R.string.help_13_t to R.string.help_13_b,
        R.string.help_14_t to R.string.help_14_b,
        R.string.help_15_t to R.string.help_15_b,
        R.string.help_16_t to R.string.help_16_b,
        R.string.help_17_t to R.string.help_17_b
    )
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← " + stringResource(R.string.back)) }
            Text(stringResource(R.string.quick_guide), style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(sections) { (t, b) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(t), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(b), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** About: name, version, author, licence, source code, donations. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
    fun open(url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.fbau_logo), contentDescription = null, modifier = Modifier.size(40.dp).padding(end = 8.dp))
                Text(stringResource(R.string.about_title))
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.about_line), fontWeight = FontWeight.Bold)
                if (version.isNotBlank()) Text(stringResource(R.string.version, version), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.license_text), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { open(AppInfo.LICENSE_URL) }, modifier = Modifier.fillMaxWidth()) {
                    Text(AppInfo.LICENSE_NAME)
                }
                if (AppInfo.SOURCE_URL.isNotBlank()) {
                    OutlinedButton(onClick = { open(AppInfo.SOURCE_URL) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.source_code))
                    }
                }
                if (AppInfo.DONATE_URL.isNotBlank()) {
                    Text(stringResource(R.string.donate_text), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { open(AppInfo.DONATE_URL) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.donate))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
