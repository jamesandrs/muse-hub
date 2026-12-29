package com.bidunnn.musehub.feature.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bidunnn.musehub.core.database.SkillKind
import com.bidunnn.musehub.core.ui.components.MusePlusIcon
import com.bidunnn.musehub.core.ui.components.SlimSearchBar
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@Composable
fun VaultRoute(
    onBack: () -> Unit,
    onOpenBroadcast: () -> Unit,
    viewModel: VaultViewModel = hiltViewModel(),
) {
    val colors = MuseHubTheme.colors
    val items by viewModel.items.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFromUri(uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportTeamJsonToUri(uri)
    }

    val activeKind = when (tab) { 0 -> SkillKind.SKILL; 1 -> SkillKind.PROMPT; else -> SkillKind.STOCK }
    val q = query.trim().lowercase()
    val filtered = items.filter { it.kind == activeKind && (q.isEmpty() || it.title.lowercase().contains(q) || it.body.lowercase().contains(q) || (it.slashCommand ?: "").contains(q)) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                    Text("<-", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                }
                Text("Vault & skills", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
                Box(Modifier.size(48.dp).clickable { showAdd = true }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(colors.ctaContainer), contentAlignment = Alignment.Center) {
                        MusePlusIcon(tint = colors.ctaOnContainer, size = 16.dp)
                    }
                }
            }
        }
        notice?.let { msg ->
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, style = MuseHubTextStyles.Meta, color = colors.textSecondary, modifier = Modifier.weight(1f))
                    Text("Dismiss", style = MuseHubTextStyles.Control, color = colors.textPrimary, modifier = Modifier.clickable(onClick = viewModel::clearNotice).padding(start = 8.dp))
                }
            }
        }
        item { SlimSearchBar(query, { query = it }, "Filter skills, /commands, stock") }
        item {
            val sCount = items.count { it.kind == SkillKind.SKILL }
            val pCount = items.count { it.kind == SkillKind.PROMPT }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Skills $sCount", "Prompts $pCount", "Stock").forEachIndexed { i, lbl ->
                    val sel = tab == i
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).background(if (sel) colors.ctaContainer else colors.bgSurface).clickable { tab = i }, contentAlignment = Alignment.Center) {
                        Text(lbl, style = MuseHubTextStyles.Control, color = if (sel) colors.ctaOnContainer else colors.textSecondary)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)).clickable { importLauncher.launch(arrayOf("text/*", "application/json", "*/*")) }, contentAlignment = Alignment.Center) {
                    Text("Import .md/.txt/.json", style = MuseHubTextStyles.Control, color = colors.textPrimary)
                }
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)).clickable { exportLauncher.launch("musehub_skills.json") }, contentAlignment = Alignment.Center) {
                    Text("Export team JSON", style = MuseHubTextStyles.Control, color = colors.statusOk)
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Nothing saved here yet", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text("Import a .md/.txt/.json file or tap + to add a reusable command.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
                }
            }
        } else {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))) {
                    filtered.forEachIndexed { idx, sp ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                        Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(sp.title, style = MuseHubTextStyles.RowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                                sp.slashCommand?.let {
                                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(colors.bgWell).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                        Text(it, style = MuseHubTextStyles.MonoData, color = colors.statusOk)
                                    }
                                }
                                Text(".${sp.format.name.lowercase()}", style = MuseHubTextStyles.MonoData, color = colors.textTertiary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(sp.body, style = MuseHubTextStyles.Meta, color = colors.textSecondary, maxLines = 1, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text("Delete", style = MuseHubTextStyles.Control, color = colors.statusDanger, modifier = Modifier.clickable { viewModel.deleteItem(sp.id) }.padding(horizontal = 6.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(colors.statusOkContainer).clickable(onClick = onOpenBroadcast), contentAlignment = Alignment.Center) {
                Text("Open Broadcast & Cross-Account Handoff ->", style = MuseHubTextStyles.Control, color = colors.statusOk)
            }
        }
    }

    if (showAdd) {
        var title by remember { mutableStateOf("") }
        var slash by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = colors.bgSurface,
            title = { Text("Add ${activeKind.name.lowercase()}", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(slash, { slash = it }, label = { Text("/command (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(body, { body = it }, label = { Text("Content") }, maxLines = 4, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.addItem(activeKind, title, slash, body); showAdd = false }, enabled = title.isNotBlank() && body.isNotBlank()) { Text("Save", color = colors.textPrimary) } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel", color = colors.textSecondary) } },
        )
    }
}
