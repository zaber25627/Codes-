package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.cloud.CloudProjectSnapshot
import com.example.data.cloud.GoogleSignInButton
import com.example.data.local.ProjectEntity
import com.example.data.workspace.ProjectTemplate
import com.example.ui.components.NexaCard
import com.example.ui.components.NexaEmptyState
import com.example.ui.components.NexaPrimaryButton
import com.example.ui.components.NexaSecondaryButton
import com.example.ui.components.NexaStatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsScreen(
    projects: List<ProjectEntity>,
    activeProject: ProjectEntity?,
    backups: List<File>,
    signedInUserId: String?,
    cloudProjects: List<CloudProjectSnapshot>,
    onCreateProject: (String, ProjectTemplate) -> Unit,
    onOpenProject: (ProjectEntity) -> Unit,
    onToggleFavorite: (ProjectEntity) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit,
    onImportZip: (android.net.Uri, String) -> Unit,
    onImportFolder: (android.net.Uri, String) -> Unit,
    onExportZip: (android.net.Uri) -> Unit,
    onCreateBackup: () -> Unit,
    onRestoreBackup: (File) -> Unit,
    onSyncActiveToCloud: (String) -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, FAVORITES, PHP
    var showCreateDialog by remember { mutableStateOf(false) }
    var showBackupsDialog by remember { mutableStateOf(false) }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onImportZip(it, "Imported ZIP ${System.currentTimeMillis() % 1000}") }
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { onImportFolder(it, "Imported Folder ${System.currentTimeMillis() % 1000}") }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri?.let { onExportZip(it) }
    }

    val filtered = projects.filter { proj ->
        val matchesText = searchQuery.isBlank() ||
            proj.name.contains(searchQuery, ignoreCase = true) ||
            proj.frameworkType.contains(searchQuery, ignoreCase = true)
        val matchesTab = when (filterMode) {
            "FAVORITES" -> proj.isFavorite
            "PHP" -> proj.frameworkType == "PHP_APP"
            else -> true
        }
        matchesText && matchesTab
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Project Manager", style = MaterialTheme.typography.headlineMedium)
                NexaPrimaryButton(
                    text = "New Project",
                    icon = Icons.Default.Add,
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("projects_new_button")
                )
            }
        }

        // Import / Export / Backup Action Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NexaSecondaryButton(
                    text = "Import ZIP",
                    icon = Icons.Default.FolderZip,
                    onClick = { importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                    modifier = Modifier.weight(1f).testTag("projects_import_zip")
                )
                NexaSecondaryButton(
                    text = "Import Dir",
                    icon = Icons.Default.DriveFolderUpload,
                    onClick = { importFolderLauncher.launch(null) },
                    modifier = Modifier.weight(1f).testTag("projects_import_dir")
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NexaSecondaryButton(
                    text = "Export ZIP",
                    icon = Icons.Default.Archive,
                    enabled = activeProject != null,
                    onClick = {
                        val name = (activeProject?.name ?: "project").replace(" ", "_")
                        exportZipLauncher.launch("$name.zip")
                    },
                    modifier = Modifier.weight(1f).testTag("projects_export_zip")
                )
                NexaSecondaryButton(
                    text = "Backups (${backups.size})",
                    icon = Icons.Default.Backup,
                    enabled = activeProject != null,
                    onClick = { showBackupsDialog = true },
                    modifier = Modifier.weight(1f).testTag("projects_backups_btn")
                )
            }
        }

        // Optional Cloud Backup & Sync Card (Auth-Gated)
        item {
            NexaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cloud Backup & Sync", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (signedInUserId != null) {
                                "Signed in · ${cloudProjects.size} cloud snapshot(s) synced"
                            } else {
                                "Optional Google Sign-In for Firestore project backups"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (signedInUserId != null) {
                        NexaSecondaryButton(
                            text = "Sync Active",
                            icon = Icons.Default.CloudUpload,
                            enabled = activeProject != null,
                            onClick = { onSyncActiveToCloud(signedInUserId) },
                            modifier = Modifier.testTag("projects_sync_cloud")
                        )
                    } else {
                        GoogleSignInButton(
                            onAuthSuccess = onAuthSuccess,
                            onAuthError = onAuthError
                        )
                    }
                }
            }
        }

        // Search & Filter
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search projects by name or stack...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All (${projects.size})", "FAVORITES" to "Starred", "PHP" to "PHP 8.x").forEach { (key, label) ->
                    FilterChip(
                        selected = filterMode == key,
                        onClick = { filterMode = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                NexaEmptyState(
                    icon = Icons.Default.FolderZip,
                    title = "No matching projects",
                    subtitle = "Create a new project or import an existing ZIP/folder.",
                    actionLabel = "Create Project",
                    onAction = { showCreateDialog = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { proj ->
                val isCurrent = proj.id == activeProject?.id
                val isSynced = cloudProjects.any { it.projectId == proj.id }
                NexaCard(
                    onClick = { onOpenProject(proj) },
                    highlighted = isCurrent,
                    modifier = Modifier.fillMaxWidth().testTag("project_card_${proj.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(proj.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (isCurrent) NexaStatusPill(label = "ACTIVE", color = EmeraldSuccess)
                                if (isSynced) Icon(Icons.Default.CloudDone, contentDescription = "Cloud Synced", tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${proj.frameworkType} · ${proj.entryFile} · ${proj.fileCount} files · ${proj.sizeBytes / 1024} KB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            IconButton(onClick = { onToggleFavorite(proj) }) {
                                Icon(
                                    imageVector = if (proj.isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                    contentDescription = "Favorite",
                                    tint = if (proj.isFavorite) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteProject(proj) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete project",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var selectedTemplate by remember { mutableStateOf(ProjectTemplate.HTML_STARTER) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create New Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Project Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_project_name_input")
                    )
                    Text("Template", style = MaterialTheme.typography.labelLarge)
                    ProjectTemplate.entries.forEach { tpl ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = selectedTemplate == tpl,
                                onClick = { selectedTemplate = tpl }
                            )
                            Column {
                                Text(tpl.label, style = MaterialTheme.typography.bodyMedium)
                                Text(tpl.frameworkType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                NexaPrimaryButton(
                    text = "Create",
                    onClick = {
                        onCreateProject(name.ifBlank { selectedTemplate.label }, selectedTemplate)
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_project")
                )
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showBackupsDialog && activeProject != null) {
        val fmt = remember { SimpleDateFormat("MMM dd, HH:mm:ss", Locale.US) }
        AlertDialog(
            onDismissRequest = { showBackupsDialog = false },
            title = { Text("Backups · ${activeProject.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexaPrimaryButton(
                        text = "Create Backup Snapshot",
                        icon = Icons.Default.Backup,
                        onClick = onCreateBackup,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (backups.isEmpty()) {
                        Text("No snapshots saved yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        backups.take(6).forEach { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${fmt.format(Date(file.lastModified()))} · ${file.length() / 1024} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    onRestoreBackup(file)
                                    showBackupsDialog = false
                                }) {
                                    Icon(Icons.Default.Restore, contentDescription = "Restore backup", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBackupsDialog = false }) { Text("Close") }
            }
        )
    }
}
