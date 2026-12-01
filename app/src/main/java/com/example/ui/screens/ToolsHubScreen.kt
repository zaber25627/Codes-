package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.IdeSettings
import com.example.data.local.ProjectEntity
import com.example.runtime.PhpEngineState
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.ElectricOrange
import com.example.ui.theme.EmeraldSuccess
import com.example.viewmodel.IdeMainViewModel
import com.example.viewmodel.ToolsAndBuilderViewModel

enum class ToolRoute(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
) {
    PHP_SERVER("PHP", "PHP 8.x Engine", "Local/Remote PHP runtime, CLI & logs", Icons.Default.Code, EmeraldSuccess),
    TERMINAL("TERMINAL", "Workspace Terminal", "Multi-session PHP, Git & lint CLI", Icons.Default.Terminal, CyanInfo),
    DATABASE("DATABASE", "Database Studio", "SQLite + Remote MySQL/PG bridge", Icons.Default.Storage, AmberWarning),
    GIT("GIT", "Git & GitHub", "Local commits, branches, diff & push", Icons.Default.VpnKey, ElectricOrange),
    AI("AI", "AI Code Studio", "Built-in Gemini & custom BYOK", Icons.Default.AutoAwesome, ElectricOrange),
    DESIGN("DESIGN", "UI Design Studio", "HTML/CSS blocks, SVGs & gradients", Icons.Default.Palette, CyanInfo),
    DEPLOY("DEPLOY", "Deploy & FTP", "FTP/FTPS sync & hosting webhooks", Icons.Default.CloudUpload, EmeraldSuccess),
    BUILDER("BUILDER", "APK / AAB Builder", "Module 23 Android project & signing", Icons.Default.Android, EmeraldSuccess)
}

@Composable
fun ToolsHubScreen(
    selectedToolId: String?,
    onSelectTool: (String?) -> Unit,
    activeProject: ProjectEntity?,
    settings: IdeSettings,
    phpState: PhpEngineState,
    ideViewModel: IdeMainViewModel,
    toolsViewModel: ToolsAndBuilderViewModel,
    onJumpToEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTool = ToolRoute.entries.firstOrNull { it.id == selectedToolId }

    if (activeTool != null) {
        BackHandler { onSelectTool(null) }
        Column(modifier = modifier.fillMaxSize()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onSelectTool(null) },
                        modifier = Modifier.testTag("tools_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Tools Hub"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeTool.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            activeProject?.name?.let { "Workspace: $it" } ?: "No active workspace",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when (activeTool) {
                ToolRoute.PHP_SERVER -> PhpServerToolPanel(
                    activeProject = activeProject,
                    settings = settings,
                    phpState = phpState,
                    ideViewModel = ideViewModel,
                    toolsViewModel = toolsViewModel,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.TERMINAL -> TerminalToolPanel(
                    activeProject = activeProject,
                    toolsViewModel = toolsViewModel,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.DATABASE -> DatabaseStudioPanel(
                    activeProject = activeProject,
                    toolsViewModel = toolsViewModel,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.GIT -> GitHubToolPanel(
                    activeProject = activeProject,
                    toolsViewModel = toolsViewModel,
                    ideViewModel = ideViewModel,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.AI -> AiAssistantPanel(
                    activeProject = activeProject,
                    settings = settings,
                    ideViewModel = ideViewModel,
                    toolsViewModel = toolsViewModel,
                    onJumpToEditor = onJumpToEditor,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.DESIGN -> DesignStudioPanel(
                    activeProject = activeProject,
                    ideViewModel = ideViewModel,
                    onJumpToEditor = onJumpToEditor,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.DEPLOY -> DeploymentToolPanel(
                    activeProject = activeProject,
                    toolsViewModel = toolsViewModel,
                    modifier = Modifier.weight(1f)
                )
                ToolRoute.BUILDER -> AppBuilderScreen(
                    activeProject = activeProject,
                    settings = settings,
                    toolsViewModel = toolsViewModel,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text("Developer Tools Hub", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Full-stack engineering suite for PHP 8, SQLite/SQL, Git, AI, UI Design & Android APK/AAB builds",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 164.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(ToolRoute.entries, key = { it.id }) { tool ->
                    NexaCard(
                        onClick = { onSelectTool(tool.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tool_card_${tool.id.lowercase()}")
                    ) {
                        Icon(
                            tool.icon,
                            contentDescription = null,
                            tint = tool.accent,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(tool.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tool.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            minLines = 2
                        )
                        if (tool == ToolRoute.PHP_SERVER) {
                            Spacer(Modifier.height(8.dp))
                            val pill = when (phpState) {
                                is PhpEngineState.RunningLocal -> "Local :${phpState.port}" to EmeraldSuccess
                                is PhpEngineState.ConnectedRemote -> "Remote Connected" to CyanInfo
                                is PhpEngineState.NotConfigured -> "Setup Needed" to AmberWarning
                                is PhpEngineState.Error -> "Error" to MaterialTheme.colorScheme.error
                                PhpEngineState.Stopped -> "Idle" to MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            NexaStatusPill(label = pill.first, color = pill.second)
                        }
                    }
                }
            }
        }
    }
}
