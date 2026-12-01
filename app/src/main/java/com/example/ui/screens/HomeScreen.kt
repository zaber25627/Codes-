package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ProjectEntity
import com.example.data.workspace.ProjectTemplate
import com.example.runtime.PhpEngineState
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaSecondaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.ElectricOrange
import com.example.ui.theme.EmeraldSuccess

@Composable
fun HomeScreen(
    activeProject: ProjectEntity?,
    projects: List<ProjectEntity>,
    staticPort: Int?,
    phpState: PhpEngineState,
    onOpenEditor: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenProject: (ProjectEntity) -> Unit,
    onCreateFromTemplate: (String, ProjectTemplate) -> Unit,
    onStartPhp: () -> Unit,
    onStopPhp: () -> Unit,
    onLaunchTool: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Hero & Active Workspace Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "NEXA CODE STUDIO",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                activeProject?.name ?: "No Active Workspace",
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                activeProject?.let { "${it.frameworkType} · ${it.fileCount} files · ${it.sizeBytes / 1024} KB" }
                                    ?: "Create or import a web/PHP project to start coding",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (staticPort != null) {
                            NexaStatusPill(label = "HTTP :$staticPort", color = EmeraldSuccess)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NexaPrimaryButton(
                            text = "Open Editor",
                            icon = Icons.Default.Code,
                            onClick = onOpenEditor,
                            modifier = Modifier.weight(1f).testTag("home_open_editor")
                        )
                        NexaSecondaryButton(
                            text = "Live Preview",
                            icon = Icons.Default.PlayArrow,
                            onClick = onOpenPreview,
                            modifier = Modifier.weight(1f).testTag("home_open_preview")
                        )
                    }
                }
            }
        }

        // PHP Runtime Status Bar
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PHP 8.x Execution Engine", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        val (label, color) = when (phpState) {
                            is PhpEngineState.RunningLocal -> "Local PHP ${phpState.phpVersion} :${phpState.port}" to EmeraldSuccess
                            is PhpEngineState.ConnectedRemote -> "Remote PHP ${phpState.phpVersion}" to CyanInfo
                            is PhpEngineState.NotConfigured -> "Setup Required (${phpState.supportedAbis})" to AmberWarning
                            is PhpEngineState.Error -> phpState.message to MaterialTheme.colorScheme.error
                            PhpEngineState.Stopped -> "Idle · Tap Start to probe local/remote" to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        NexaStatusPill(label = label, color = color)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (phpState is PhpEngineState.RunningLocal || phpState is PhpEngineState.ConnectedRemote) {
                        NexaSecondaryButton(text = "Stop", icon = Icons.Default.Stop, onClick = onStopPhp)
                    } else {
                        NexaSecondaryButton(text = "Start PHP", icon = Icons.Default.PlayArrow, onClick = onStartPhp)
                    }
                }
            }
        }

        // Quick Tool Shortcuts
        item {
            Text("Studio Accelerators", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NexaCard(
                    onClick = { onLaunchTool("AI") },
                    modifier = Modifier.weight(1f).testTag("home_tool_ai")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricOrange)
                    Spacer(Modifier.height(8.dp))
                    Text("AI Assistant", style = MaterialTheme.typography.titleMedium)
                    Text("Gemini & BYOK", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                NexaCard(
                    onClick = { onLaunchTool("BUILDER") },
                    modifier = Modifier.weight(1f).testTag("home_tool_builder")
                ) {
                    Icon(Icons.Default.Android, contentDescription = null, tint = EmeraldSuccess)
                    Spacer(Modifier.height(8.dp))
                    Text("APK / AAB", style = MaterialTheme.typography.titleMedium)
                    Text("Module 23 Builder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                NexaCard(
                    onClick = { onLaunchTool("TERMINAL") },
                    modifier = Modifier.weight(1f).testTag("home_tool_terminal")
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null, tint = CyanInfo)
                    Spacer(Modifier.height(8.dp))
                    Text("Terminal", style = MaterialTheme.typography.titleMedium)
                    Text("PHP / Git CLI", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Recent Projects
        if (projects.isNotEmpty()) {
            item {
                Text("Recent Workspaces", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(projects.take(8), key = { it.id }) { proj ->
                        NexaCard(
                            onClick = { onOpenProject(proj) },
                            highlighted = proj.id == activeProject?.id,
                            modifier = Modifier.width(210.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                if (proj.isFavorite) {
                                    Icon(Icons.Default.Star, contentDescription = "Favorite", tint = AmberWarning, modifier = Modifier.size(16.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(proj.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${proj.frameworkType} · ${proj.entryFile}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Starter Templates
        item {
            Text("Quick-Start Templates", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ProjectTemplate.entries.forEach { tpl ->
                    NexaCard(
                        onClick = { onCreateFromTemplate(tpl.label.substringBefore(" +"), tpl) },
                        modifier = Modifier.fillMaxWidth().testTag("template_${tpl.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tpl.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(tpl.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.Add, contentDescription = "Create from template", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
