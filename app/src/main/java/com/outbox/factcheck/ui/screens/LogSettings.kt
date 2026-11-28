package com.outbox.factcheck.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.outbox.factcheck.Graph
import com.outbox.factcheck.analysis.Sensitivity
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.components.Backdrop
import com.outbox.factcheck.ui.components.EmptyState
import com.outbox.factcheck.ui.components.Glass
import com.outbox.factcheck.ui.components.NeonButton
import com.outbox.factcheck.ui.components.OrbButton
import com.outbox.factcheck.ui.components.WordArt
import com.outbox.factcheck.ui.theme.FC

@Composable
fun LogScreen(vm: MainViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val records by vm.records.collectAsStateWithLifecycle()
    val lines = remember(records) { vm.logLines() }
    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, contentDescription = "Back")
                Spacer(Modifier.width(12.dp))
                WordArt("EVIDENCE LOG", fontSize = 20.sp)
                Spacer(Modifier.weight(1f))
                OrbButton(Icons.Rounded.IosShare, {
                    val f = Graph.repo.logFile()
                    if (f.exists()) {
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                        val send = Intent(Intent.ACTION_SEND).setType("text/tab-separated-values").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "Export evidence log"))
                    }
                }, color = FC.Magenta, contentDescription = "Export log")
            }
            Text(
                "Every flag, move, hash and decision, timestamped. Newest first. Moves record the SHA-256 of the file so you can prove it wasn't altered.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp)
            )
            Spacer(Modifier.height(8.dp))
            if (lines.isEmpty()) EmptyState("CLEAN SLATE", "Nothing logged yet. Run a scan.")
            else LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.navigationBarsPadding()) {
                items(lines) { line ->
                    val parts = line.split('\t')
                    val action = parts.getOrNull(1) ?: ""
                    val c = when {
                        action.startsWith("FLAG") || action.startsWith("MOVED") -> FC.Magenta
                        action.contains("FAIL") || action == "ERROR" -> FC.Red
                        action.startsWith("RESTORED") || action == "DISMISSED" -> FC.Lime
                        action.startsWith("SCAN") -> FC.Cyan
                        action.startsWith("MARK") -> FC.Amber
                        else -> FC.Muted
                    }
                    Glass(Modifier.fillMaxWidth(), accent = c, padding = 10.dp) {
                        Row {
                            Text(action, style = MaterialTheme.typography.labelMedium, color = c)
                            Spacer(Modifier.weight(1f))
                            Text(parts.getOrNull(0) ?: "", style = MaterialTheme.typography.bodySmall)
                        }
                        val rest = parts.drop(2).filter { it.isNotBlank() }
                        if (rest.isNotEmpty()) Text(rest.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = FC.Text.copy(alpha = 0.85f)))
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, nav: NavController) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, contentDescription = "Back")
                Spacer(Modifier.width(12.dp))
                WordArt("SETTINGS", fontSize = 22.sp)
            }
            Glass(Modifier.fillMaxWidth(), accent = FC.Magenta) {
                WordArt("HOW HARD TO LOOK", fontSize = 14.sp, colors = listOf(FC.Magenta, Color.White, FC.Magenta))
                Spacer(Modifier.height(6.dp))
                Sensitivity.values().forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.label, style = MaterialTheme.typography.titleSmall, color = if (s == prefs.sensitivity) FC.Magenta else FC.Text)
                            Text(s.blurb, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(s == prefs.sensitivity, { if (it) vm.setSensitivity(s) }, colors = SwitchDefaults.colors(checkedTrackColor = FC.Magenta))
                    }
                }
            }
            Glass(Modifier.fillMaxWidth()) {
                WordArt("BEHAVIOR", fontSize = 14.sp)
                Toggle("Deep video", "Extra pass over in-between frames. Always on in Paranoid.", prefs.deepVideo) { v -> vm.edit { it.copy(deepVideo = v) } }
                Toggle("Move flagged files to Review", "Copied, checksum-verified, then removed from the gallery. Off = flag only.", prefs.autoMove) { v -> vm.edit { it.copy(autoMove = v) } }
                Toggle("Alert for every flag", "Off = one summary when the scan ends.", prefs.notifyEach) { v -> vm.edit { it.copy(notifyEach = v) } }
                Toggle("Only scan while charging", "Scans wait for the charger.", prefs.chargingOnly) { v -> vm.edit { it.copy(chargingOnly = v) } }
                Toggle("Nightly auto-scan", "Checks new files once a day while charging.", prefs.nightly) { v -> vm.edit { it.copy(nightly = v) } }
            }
            Glass(Modifier.fillMaxWidth(), accent = FC.Lime) {
                WordArt("PRIVACY", fontSize = 14.sp, colors = listOf(FC.Lime, Color.White, FC.Cyan))
                Spacer(Modifier.height(6.dp))
                Text(
                    "All analysis runs on this phone with bundled models. The app has no internet permission, so nothing it looks at can be uploaded. Scan history and flagged-frame snapshots stay in app storage and are wiped if you uninstall.",
                    style = MaterialTheme.typography.bodyMedium, color = FC.Text.copy(alpha = 0.85f)
                )
            }
            NeonButton("Clear scan history", { confirmClear = true }, icon = Icons.Rounded.DeleteSweep, filled = false, color = FC.Red, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                containerColor = FC.Panel,
                title = { WordArt("CLEAR HISTORY?", fontSize = 18.sp) },
                text = { Text("Forgets which files were scanned so the next scan re-checks everything. Your photos, videos and the Review folder are not touched. The evidence log is kept.", style = MaterialTheme.typography.bodyMedium) },
                confirmButton = { TextButton({ confirmClear = false; vm.clearHistory() }) { Text("Clear", color = FC.Red) } },
                dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel", color = FC.Muted) } }
            )
        }
    }
}

@Composable
private fun Toggle(title: String, body: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall)
        }
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = FC.Cyan, checkedThumbColor = FC.Void))
    }
}
