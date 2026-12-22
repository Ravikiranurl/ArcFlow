package com.arcflow.archiver.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcflow.archiver.data.StorageStats
import com.arcflow.archiver.data.model.ArchiveEntryItem
import com.arcflow.archiver.data.model.FileCategory
import com.arcflow.archiver.data.model.FileItem
import com.arcflow.archiver.data.model.FormatUtils
import com.arcflow.archiver.ui.ArchiveViewState
import com.arcflow.archiver.ui.MainUiState
import com.arcflow.archiver.ui.components.FileTypeBadge
import java.io.File

@Composable
fun FilesScreen(
    state: MainUiState,
    onSearchChange: (String) -> Unit,
    onCategoryClick: (FileCategory?) -> Unit,
    onToggleGrid: () -> Unit,
    onOpenSort: () -> Unit,
    onRefresh: () -> Unit,
    onOpenExternalPicker: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    onSwitchWorkspace: (Boolean) -> Unit,
    onNavigateTo: (File) -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onExtractArchive: (File, Boolean, Set<String>?, String?) -> Unit,
    onCompressItems: (List<File>) -> Unit,
    onTestArchive: (File, String?) -> Unit,
    onShowDetails: (FileItem) -> Unit,
    onRenameItem: (FileItem) -> Unit,
    onDeleteItems: (List<FileItem>) -> Unit,
    onCopyOrMove: (List<String>, Boolean) -> Unit,
    onPasteClipboard: () -> Unit,
    onClearClipboard: () -> Unit,
    onEnterArchiveFolder: (String) -> Unit,
    onToggleArchiveEntrySelect: (String) -> Unit,
    onCloseArchive: () -> Unit,
    onNavigateUpInArchive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val archiveView = state.archiveView
    if (archiveView != null) {
        ArchiveBrowserContent(
            archiveView = archiveView,
            onBack = onNavigateUpInArchive,
            onClose = onCloseArchive,
            onEnterFolder = onEnterArchiveFolder,
            onToggleSelect = onToggleArchiveEntrySelect,
            onExtractAll = { toSub ->
                onExtractArchive(File(archiveView.metadata.archivePath), toSub, null, archiveView.password)
            },
            onExtractSelected = {
                onExtractArchive(
                    File(archiveView.metadata.archivePath),
                    true,
                    archiveView.selectedEntryPaths,
                    archiveView.password
                )
            },
            onTest = {
                onTestArchive(File(archiveView.metadata.archivePath), archiveView.password)
            },
            modifier = modifier
        )
        return
    }

    val filteredFiles = remember(state.files, state.searchQuery) {
        if (state.searchQuery.isBlank()) {
            state.files
        } else {
            val q = state.searchQuery.trim().lowercase()
            state.files.filter { it.name.lowercase().contains(q) }
        }
    }

    val compact = state.displaySettings.compactDensity
    val isGrid = state.displaySettings.gridView

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Google-style pill Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "Search files & archives",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            FilledTonalIconButton(
                onClick = onOpenExternalPicker,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.FileOpen, contentDescription = "Open external archive")
            }
        }

        // Storage permission / workspace banner
        AnimatedVisibility(visible = !state.hasAllFilesAccess) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Demo workspace active",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Allow All Files Access to manage Downloads & SD card.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Button(
                        onClick = onRequestStoragePermission,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = CircleShape
                    ) {
                        Text("Allow", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Compact Storage & Workspace Switcher Bar
        StorageBarCard(
            stats = state.storageStats,
            isDeviceStorage = state.rootDir?.absolutePath?.contains("ArcFlow Workspace") != true,
            hasAllFilesAccess = state.hasAllFilesAccess,
            onSwitchWorkspace = onSwitchWorkspace,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        // Breadcrumb trail + view controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BreadcrumbBar(
                currentDir = state.currentDir,
                rootDir = state.rootDir,
                onNavigateTo = onNavigateTo,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSort) {
                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
            }
            IconButton(onClick = onToggleGrid) {
                Icon(
                    if (isGrid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                    contentDescription = "Toggle layout"
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
            }
        }

        // Category quick filter chips
        val categories = remember {
            listOf(
                null to "All",
                FileCategory.ARCHIVE to "Archives",
                FileCategory.APK to "APKs",
                FileCategory.DOCUMENT to "Docs",
                FileCategory.IMAGE to "Images",
                FileCategory.VIDEO to "Videos",
                FileCategory.AUDIO to "Audio",
                FileCategory.CODE to "Code"
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { (cat, label) ->
                val selected = state.activeCategory == cat
                FilterChip(
                    selected = selected,
                    onClick = { onCategoryClick(cat) },
                    label = { Text(label) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }
        }

        // Clipboard Paste Banner
        AnimatedVisibility(visible = state.clipboard != null) {
            state.clipboard?.let { clip ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "${clip.paths.size} item(s) staged to ${if (clip.isMove) "move" else "copy"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearClipboard) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = onPasteClipboard,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Paste here")
                        }
                    }
                }
            }
        }

        // Main Directory Content
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoadingFiles || state.isOpeningArchive -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(strokeCap = StrokeCap.Round)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (state.isOpeningArchive) "Inspecting archive..." else "Loading files...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                filteredFiles.isEmpty() -> {
                    EmptyDirectoryState(
                        isSearching = state.searchQuery.isNotBlank() || state.activeCategory != null,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                isGrid -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredFiles, key = { it.path }) { item ->
                            FileGridCard(
                                item = item,
                                selected = item.path in state.selectedPaths,
                                onClick = {
                                    if (state.selectedPaths.isNotEmpty()) onToggleSelect(item.path)
                                    else onOpenFile(item)
                                },
                                onLongClick = { onToggleSelect(item.path) }
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
                    ) {
                        items(filteredFiles, key = { it.path }) { item ->
                            FileListRow(
                                item = item,
                                selected = item.path in state.selectedPaths,
                                compact = compact,
                                onClick = {
                                    if (state.selectedPaths.isNotEmpty()) onToggleSelect(item.path)
                                    else onOpenFile(item)
                                },
                                onLongClick = { onToggleSelect(item.path) },
                                onExtractHere = { onExtractArchive(File(item.path), false, null, null) },
                                onExtractSubfolder = { onExtractArchive(File(item.path), true, null, null) },
                                onTestArchive = { onTestArchive(File(item.path), null) },
                                onCompress = { onCompressItems(listOf(File(item.path))) },
                                onCopy = { onCopyOrMove(listOf(item.path), false) },
                                onMove = { onCopyOrMove(listOf(item.path), true) },
                                onRename = { onRenameItem(item) },
                                onDetails = { onShowDetails(item) },
                                onDelete = { onDeleteItems(listOf(item)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageBarCard(
    stats: StorageStats,
    isDeviceStorage: Boolean,
    hasAllFilesAccess: Boolean,
    onSwitchWorkspace: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isDeviceStorage) "Internal Storage" else "ArcFlow Workspace",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${FormatUtils.formatBytes(stats.freeBytes)} free",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { stats.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                strokeCap = StrokeCap.Round,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            if (hasAllFilesAccess) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { onSwitchWorkspace(true) },
                        label = { Text("Device", style = MaterialTheme.typography.labelMedium) }
                    )
                    AssistChip(
                        onClick = { onSwitchWorkspace(false) },
                        label = { Text("Workspace", style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    currentDir: File?,
    rootDir: File?,
    onNavigateTo: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    val segments = remember(currentDir, rootDir) {
        if (currentDir == null || rootDir == null) return@remember emptyList<Pair<String, File>>()
        val result = mutableListOf<Pair<String, File>>()
        var node: File? = currentDir
        while (node != null && node.absolutePath.length >= rootDir.absolutePath.length) {
            val label = if (node.absolutePath == rootDir.absolutePath) {
                if (rootDir.name == "ArcFlow Workspace") "Workspace" else "Storage"
            } else {
                node.name
            }
            result.add(0, label to node)
            if (node.absolutePath == rootDir.absolutePath) break
            node = node.parentFile
        }
        result
    }

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, (label, file) ->
            val isLast = idx == segments.lastIndex
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onNavigateTo(file) }
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
            if (!isLast) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    item: FileItem,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractSubfolder: () -> Unit,
    onTestArchive: () -> Unit,
    onCompress: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val rowBg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.background
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileTypeBadge(
            category = item.category,
            selected = selected,
            size = if (compact) 38.dp else 44.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isArchive) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = item.archiveFormat.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            val subtitle = if (item.isDirectory) {
                val countPart = item.childCount?.let { "$it items · " } ?: ""
                "$countPart${FormatUtils.formatDate(item.lastModified)}"
            } else {
                "${FormatUtils.formatBytes(item.size)} · ${FormatUtils.formatDate(item.lastModified)}"
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = "Actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                if (item.isArchive) {
                    DropdownMenuItem(
                        text = { Text("Extract here") },
                        leadingIcon = { Icon(Icons.Rounded.Unarchive, null) },
                        onClick = { menuExpanded = false; onExtractHere() }
                    )
                    DropdownMenuItem(
                        text = { Text("Extract to subfolder") },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                        onClick = { menuExpanded = false; onExtractSubfolder() }
                    )
                    DropdownMenuItem(
                        text = { Text("Test integrity") },
                        leadingIcon = { Icon(Icons.Rounded.Verified, null) },
                        onClick = { menuExpanded = false; onTestArchive() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Compress...") },
                    leadingIcon = { Icon(Icons.Rounded.Archive, null) },
                    onClick = { menuExpanded = false; onCompress() }
                )
                DropdownMenuItem(
                    text = { Text("Copy") },
                    leadingIcon = { Icon(Icons.Rounded.FileCopy, null) },
                    onClick = { menuExpanded = false; onCopy() }
                )
                DropdownMenuItem(
                    text = { Text("Move") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                    onClick = { menuExpanded = false; onMove() }
                )
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Rounded.FolderZip, null) },
                    onClick = { menuExpanded = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Details & checksums") },
                    leadingIcon = { Icon(Icons.Rounded.Info, null) },
                    onClick = { menuExpanded = false; onDetails() }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    item: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FileTypeBadge(category = item.category, selected = selected, size = 48.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (item.isDirectory) item.childCount?.let { "$it items" } ?: "Folder"
                else FormatUtils.formatBytes(item.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ArchiveBrowserContent(
    archiveView: ArchiveViewState,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onEnterFolder: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onExtractAll: (Boolean) -> Unit,
    onExtractSelected: () -> Unit,
    onTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val meta = archiveView.metadata
    val entries = remember(archiveView.metadata, archiveView.innerPath) { archiveView.visibleEntries }

    Column(modifier = modifier.fillMaxSize()) {
        // Archive summary hero card
        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = meta.archiveName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${meta.format.displayName} · ${meta.fileCount} files · ${FormatUtils.formatBytes(meta.archiveSize)} → ${FormatUtils.formatBytes(meta.uncompressedSize)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (meta.isEncrypted) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = "Encrypted",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close archive")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (archiveView.selectedEntryPaths.isNotEmpty()) onExtractSelected()
                            else onExtractAll(true)
                        },
                        modifier = Modifier.weight(1f),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Rounded.Unarchive, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (archiveView.selectedEntryPaths.isNotEmpty())
                                "Extract (${archiveView.selectedEntryPaths.size})"
                            else "Extract all"
                        )
                    }
                    FilledTonalButton(
                        onClick = { onExtractAll(false) },
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text("Here")
                    }
                    OutlinedButton(
                        onClick = onTest,
                        shape = CircleShape
                    ) {
                        Icon(Icons.Rounded.Verified, null, modifier = Modifier.size(18.dp))
                    }
                }

                if (archiveView.innerPath.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "/ ${archiveView.innerPath}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(entries, key = { it.fullPath }) { entry ->
                ArchiveEntryRow(
                    entry = entry,
                    selected = entry.fullPath in archiveView.selectedEntryPaths,
                    onClick = {
                        if (entry.isDirectory) onEnterFolder(entry.fullPath)
                        else onToggleSelect(entry.fullPath)
                    }
                )
            }
        }
    }
}

@Composable
private fun ArchiveEntryRow(
    entry: ArchiveEntryItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.background
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileTypeBadge(category = entry.category, selected = selected, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.isEncrypted) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Encrypted",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            val meta = if (entry.isDirectory) {
                "Archive folder"
            } else {
                buildString {
                    append(FormatUtils.formatBytes(entry.size))
                    if (entry.compressedSize > 0L && entry.size > 0L) {
                        val saved = (((entry.size - entry.compressedSize).toDouble() / entry.size) * 100).toInt().coerceIn(0, 99)
                        append(" · -$saved%")
                    }
                    if (entry.method.isNotBlank()) append(" · ${entry.method}")
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyDirectoryState(
    isSearching: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSearching) Icons.Rounded.Search else Icons.Rounded.FolderZip,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (isSearching) "No matching items" else "This folder is empty",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (isSearching) "Try a different search or filter chip." else "Tap + to create a folder or compress files.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
