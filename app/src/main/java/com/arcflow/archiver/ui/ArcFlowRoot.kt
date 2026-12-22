package com.arcflow.archiver.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arcflow.archiver.engine.TaskStatus
import com.arcflow.archiver.ui.components.CreateArchiveSheet
import com.arcflow.archiver.ui.components.DeleteConfirmDialog
import com.arcflow.archiver.ui.components.FileDetailsSheet
import com.arcflow.archiver.ui.components.NewFolderDialog
import com.arcflow.archiver.ui.components.PasswordDialog
import com.arcflow.archiver.ui.components.RenameDialog
import com.arcflow.archiver.ui.components.SortSheet
import com.arcflow.archiver.ui.components.TestResultDialog
import com.arcflow.archiver.ui.screens.ArchivesScreen
import com.arcflow.archiver.ui.screens.FilesScreen
import com.arcflow.archiver.ui.screens.SettingsScreen
import com.arcflow.archiver.ui.screens.TasksScreen
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcFlowRoot(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val runningTaskCount = tasks.count { it.status == TaskStatus.RUNNING }

    var showFabMenu by remember { mutableStateOf(false) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importAndOpenExternalUri(context, uri)
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionState()
    }

    val manageStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionState()
    }

    fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            manageStorageLauncher.launch(intent)
        } else {
            legacyPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(
        enabled = state.archiveView != null ||
            state.selectedPaths.isNotEmpty() ||
            (state.activeTab == ArcFlowTab.FILES &&
                state.currentDir?.absolutePath != state.rootDir?.absolutePath) ||
            state.activeTab != ArcFlowTab.FILES
    ) {
        if (state.activeTab != ArcFlowTab.FILES) {
            viewModel.setTab(ArcFlowTab.FILES)
        } else {
            viewModel.navigateUp()
        }
    }

    val inSelectionMode = state.activeTab == ArcFlowTab.FILES && state.selectedPaths.isNotEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AnimatedVisibility(visible = inSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                    },
                    title = {
                        Text("${state.selectedPaths.size} selected")
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAllVisible(state.files) }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                        }
                    }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                ArcFlowTab.entries.forEach { tab ->
                    val selected = state.activeTab == tab
                    val (selectedIcon, unselectedIcon) = when (tab) {
                        ArcFlowTab.FILES -> Icons.Rounded.Folder to Icons.Outlined.Folder
                        ArcFlowTab.ARCHIVES -> Icons.Rounded.FolderZip to Icons.Outlined.FolderZip
                        ArcFlowTab.TASKS -> Icons.Rounded.Speed to Icons.Outlined.Speed
                        ArcFlowTab.SETTINGS -> Icons.Rounded.Settings to Icons.Outlined.Settings
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.setTab(tab) },
                        icon = {
                            if (tab == ArcFlowTab.TASKS && runningTaskCount > 0) {
                                BadgedBox(badge = { Badge { Text("$runningTaskCount") } }) {
                                    Icon(if (selected) selectedIcon else unselectedIcon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(if (selected) selectedIcon else unselectedIcon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        },
        floatingActionButton = {
            if (!inSelectionMode && (state.activeTab == ArcFlowTab.FILES && state.archiveView == null || state.activeTab == ArcFlowTab.ARCHIVES)) {
                Box {
                    ExtendedFloatingActionButton(
                        onClick = {
                            if (state.activeTab == ArcFlowTab.ARCHIVES) {
                                viewModel.setTab(ArcFlowTab.FILES)
                            } else {
                                showFabMenu = true
                            }
                        },
                        icon = { Icon(if (state.activeTab == ArcFlowTab.ARCHIVES) Icons.Rounded.Archive else Icons.Rounded.Add, null) },
                        text = { Text(if (state.activeTab == ArcFlowTab.ARCHIVES) "Compress" else "New") },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    DropdownMenu(
                        expanded = showFabMenu,
                        onDismissRequest = { showFabMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("New folder") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = {
                                showFabMenu = false
                                viewModel.setShowNewFolderDialog(true)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Compress current folder") },
                            leadingIcon = { Icon(Icons.Rounded.Archive, null) },
                            onClick = {
                                showFabMenu = false
                                val targets = state.files.map { File(it.path) }
                                viewModel.openCreateArchiveSheet(targets)
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = state.activeTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "ArcFlowTabContent"
            ) { tab ->
                when (tab) {
                    ArcFlowTab.FILES -> FilesScreen(
                        state = state,
                        onSearchChange = viewModel::setSearchQuery,
                        onCategoryClick = viewModel::setCategoryFilter,
                        onToggleGrid = { viewModel.updateDisplaySettings { it.copy(gridView = !it.gridView) } },
                        onOpenSort = { viewModel.setShowSortSheet(true) },
                        onRefresh = viewModel::refreshCurrent,
                        onOpenExternalPicker = { openDocLauncher.launch(arrayOf("*/*")) },
                        onRequestStoragePermission = ::requestStorageAccess,
                        onSwitchWorkspace = viewModel::switchToWorkspace,
                        onNavigateTo = viewModel::navigateTo,
                        onOpenFile = { item ->
                            val file = File(item.path)
                            when {
                                item.isDirectory -> viewModel.navigateTo(file)
                                item.isArchive -> viewModel.openArchive(file)
                                else -> openWithSystemViewer(context, file)
                            }
                        },
                        onToggleSelect = viewModel::toggleSelection,
                        onExtractArchive = viewModel::extractArchive,
                        onCompressItems = viewModel::openCreateArchiveSheet,
                        onTestArchive = viewModel::testArchiveIntegrity,
                        onShowDetails = viewModel::showFileDetails,
                        onRenameItem = viewModel::setRenameTarget,
                        onDeleteItems = viewModel::confirmDelete,
                        onCopyOrMove = viewModel::stageClipboard,
                        onPasteClipboard = viewModel::pasteClipboard,
                        onClearClipboard = viewModel::clearClipboard,
                        onEnterArchiveFolder = viewModel::enterArchiveFolder,
                        onToggleArchiveEntrySelect = viewModel::toggleArchiveEntrySelection,
                        onCloseArchive = viewModel::closeArchiveView,
                        onNavigateUpInArchive = { viewModel.navigateUp() }
                    )

                    ArcFlowTab.ARCHIVES -> ArchivesScreen(
                        state = state,
                        onRescan = viewModel::scanArchives,
                        onOpenExternalPicker = { openDocLauncher.launch(arrayOf("*/*")) },
                        onBrowseArchive = { viewModel.openArchive(it) },
                        onExtractArchive = { viewModel.extractArchive(it, toSubfolder = true) },
                        onTestArchive = { viewModel.testArchiveIntegrity(it) }
                    )

                    ArcFlowTab.TASKS -> TasksScreen(
                        tasks = tasks,
                        onCancelTask = viewModel.taskManager::cancel,
                        onClearCompleted = viewModel.taskManager::clearCompleted,
                        onOpenFolder = { folder ->
                            viewModel.setTab(ArcFlowTab.FILES)
                            viewModel.navigateTo(folder)
                        }
                    )

                    ArcFlowTab.SETTINGS -> SettingsScreen(
                        state = state,
                        onUpdateEngine = viewModel::updateEngineSettings,
                        onUpdateDisplay = viewModel::updateDisplaySettings,
                        onRunBenchmark = viewModel::runBenchmark
                    )
                }
            }

            // Floating Material You multi-select action pill
            AnimatedVisibility(
                visible = inSelectionMode,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
            ) {
                val selectedItems = state.files.filter { it.path in state.selectedPaths }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { viewModel.openCreateArchiveSheet(selectedItems.map { File(it.path) }) }) {
                            Icon(Icons.Rounded.Archive, contentDescription = "Compress")
                        }
                        IconButton(onClick = { viewModel.stageClipboard(state.selectedPaths.toList(), move = false) }) {
                            Icon(Icons.Rounded.FileCopy, contentDescription = "Copy")
                        }
                        IconButton(onClick = { viewModel.stageClipboard(state.selectedPaths.toList(), move = true) }) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move")
                        }
                        IconButton(onClick = { viewModel.confirmDelete(selectedItems) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }

    // Modal Sheets & Dialogs
    if (state.showCreateArchiveSheet) {
        CreateArchiveSheet(
            sources = state.createArchiveSources,
            defaultLevel = state.engineSettings.defaultCompression,
            onDismiss = viewModel::dismissCreateArchiveSheet,
            onCreate = viewModel::createArchive
        )
    }

    if (state.showSortSheet) {
        SortSheet(
            current = state.sortConfig,
            onDismiss = { viewModel.setShowSortSheet(false) },
            onApply = viewModel::updateSort
        )
    }

    state.detailFile?.let { fileItem ->
        FileDetailsSheet(
            item = fileItem,
            checksum = state.activeChecksum,
            isComputingChecksum = state.isComputingChecksum,
            onComputeChecksum = { viewModel.computeChecksums(File(fileItem.path)) },
            onDismiss = viewModel::dismissFileDetails
        )
    }

    state.passwordPrompt?.let { prompt ->
        PasswordDialog(
            prompt = prompt,
            onDismiss = viewModel::dismissPasswordPrompt,
            onSubmit = viewModel::submitPassword
        )
    }

    if (state.showNewFolderDialog) {
        NewFolderDialog(
            onDismiss = { viewModel.setShowNewFolderDialog(false) },
            onCreate = viewModel::createFolder
        )
    }

    state.renameTarget?.let { target ->
        RenameDialog(
            item = target,
            onDismiss = { viewModel.setRenameTarget(null) },
            onRename = { newName -> viewModel.renameItem(target, newName) }
        )
    }

    if (state.deleteConfirmTargets.isNotEmpty()) {
        DeleteConfirmDialog(
            targets = state.deleteConfirmTargets,
            onDismiss = viewModel::dismissDelete,
            onConfirm = viewModel::executeDelete
        )
    }

    state.testResult?.let { result ->
        TestResultDialog(
            result = result,
            onDismiss = viewModel::dismissTestResult
        )
    }
}

private fun openWithSystemViewer(context: android.content.Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = context.contentResolver.getType(uri) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open ${file.name}"))
    } catch (_: Exception) {
        // No app registered for this file type
    }
}
