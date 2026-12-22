package com.arcflow.archiver.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arcflow.archiver.ArcFlowApp
import com.arcflow.archiver.data.DisplaySettings
import com.arcflow.archiver.data.StorageStats
import com.arcflow.archiver.data.model.ArchiveEntryItem
import com.arcflow.archiver.data.model.ArchiveFormat
import com.arcflow.archiver.data.model.ArchiveMetadata
import com.arcflow.archiver.data.model.BenchmarkResult
import com.arcflow.archiver.data.model.ChecksumResult
import com.arcflow.archiver.data.model.CompressionLevel
import com.arcflow.archiver.data.model.EngineSettings
import com.arcflow.archiver.data.model.FileCategory
import com.arcflow.archiver.data.model.FileItem
import com.arcflow.archiver.data.model.FormatUtils
import com.arcflow.archiver.data.model.SortConfig
import com.arcflow.archiver.data.model.SplitVolumeOption
import com.arcflow.archiver.engine.ArchiveTestResult
import com.arcflow.archiver.engine.ChecksumEngine
import com.arcflow.archiver.engine.CompressRequest
import com.arcflow.archiver.engine.ExtractRequest
import com.arcflow.archiver.engine.InvalidPasswordException
import com.arcflow.archiver.engine.OperationTask
import com.arcflow.archiver.engine.PasswordRequiredException
import com.arcflow.archiver.engine.PathSecurity
import com.arcflow.archiver.engine.TaskKind
import com.arcflow.archiver.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ArcFlowTab(val label: String) {
    FILES("Files"),
    ARCHIVES("Archives"),
    TASKS("Tasks"),
    SETTINGS("Settings")
}

data class ClipboardState(
    val paths: List<String>,
    val isMove: Boolean
)

data class PasswordPromptState(
    val archiveFile: File,
    val destinationDir: File? = null,
    val selectedEntries: Set<String>? = null,
    val openAfterUnlock: Boolean = false,
    val error: String? = null
)

data class ArchiveViewState(
    val metadata: ArchiveMetadata,
    val innerPath: String = "",
    val password: String? = null,
    val selectedEntryPaths: Set<String> = emptySet()
) {
    val visibleEntries: List<ArchiveEntryItem>
        get() {
            val prefix = if (innerPath.isEmpty()) "" else "${innerPath.trimEnd('/')}/"
            val folders = LinkedHashMap<String, ArchiveEntryItem>()
            val files = mutableListOf<ArchiveEntryItem>()

            for (entry in metadata.entries) {
                val norm = entry.fullPath.replace('\\', '/')
                if (prefix.isNotEmpty() && !norm.startsWith(prefix)) continue
                val rest = norm.removePrefix(prefix).trimStart('/')
                if (rest.isEmpty()) continue
                val slashIdx = rest.indexOf('/')
                if (slashIdx >= 0) {
                    val folderName = rest.substring(0, slashIdx)
                    val folderFullPath = "$prefix$folderName/"
                    if (folderName !in folders) {
                        folders[folderName] = ArchiveEntryItem(
                            fullPath = folderFullPath,
                            name = folderName,
                            isDirectory = true,
                            size = 0L,
                            compressedSize = 0L,
                            lastModified = entry.lastModified
                        )
                    }
                } else if (!entry.isDirectory) {
                    files += entry.copy(name = rest)
                }
            }
            return folders.values.sortedBy { it.name.lowercase() } + files.sortedBy { it.name.lowercase() }
        }
}

data class MainUiState(
    val activeTab: ArcFlowTab = ArcFlowTab.FILES,
    val hasAllFilesAccess: Boolean = false,
    val currentDir: File? = null,
    val rootDir: File? = null,
    val files: List<FileItem> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val searchQuery: String = "",
    val activeCategory: FileCategory? = null,
    val sortConfig: SortConfig = SortConfig(),
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: ClipboardState? = null,
    val storageStats: StorageStats = StorageStats(0L, 0L, 0L),
    val discoveredArchives: List<FileItem> = emptyList(),
    val isScanningArchives: Boolean = false,
    val archiveView: ArchiveViewState? = null,
    val isOpeningArchive: Boolean = false,
    val engineSettings: EngineSettings = EngineSettings(),
    val displaySettings: DisplaySettings = DisplaySettings(),
    val passwordPrompt: PasswordPromptState? = null,
    val activeChecksum: ChecksumResult? = null,
    val isComputingChecksum: Boolean = false,
    val detailFile: FileItem? = null,
    val testResult: ArchiveTestResult? = null,
    val benchmarkResult: BenchmarkResult? = null,
    val isBenchmarking: Boolean = false,
    val showCreateArchiveSheet: Boolean = false,
    val createArchiveSources: List<File> = emptyList(),
    val showSortSheet: Boolean = false,
    val showNewFolderDialog: Boolean = false,
    val renameTarget: FileItem? = null,
    val deleteConfirmTargets: List<FileItem> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ArcFlowApp
    private val repo = app.fileRepository
    private val engine = app.archiveEngine
    private val settingsStore = app.settingsStore
    val taskManager = app.taskManager

    private val _uiState = MutableStateFlow(
        MainUiState(
            engineSettings = settingsStore.loadEngineSettings(),
            displaySettings = settingsStore.loadDisplaySettings()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val tasks: StateFlow<List<OperationTask>> = taskManager.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var loadJob: Job? = null
    private var archiveScanJob: Job? = null

    init {
        viewModelScope.launch {
            repo.ensureDemoWorkspace()
            refreshPermissionState(initial = true)
        }
    }

    fun refreshPermissionState(initial: Boolean = false) {
        val granted = hasStoragePermission(getApplication())
        val currentRoot = if (granted) repo.primaryExternalRoot else repo.demoRoot
        val stats = repo.getStorageStats(currentRoot)

        _uiState.update { state ->
            val targetDir = when {
                initial || state.currentDir == null -> currentRoot
                !granted && state.currentDir.absolutePath.startsWith(repo.primaryExternalRoot.absolutePath) -> repo.demoRoot
                else -> state.currentDir
            }
            state.copy(
                hasAllFilesAccess = granted,
                rootDir = currentRoot,
                currentDir = targetDir,
                storageStats = stats
            )
        }
        _uiState.value.currentDir?.let { loadDirectory(it) }
        scanArchives()
    }

    fun switchToWorkspace(useDeviceStorage: Boolean) {
        if (useDeviceStorage && !hasStoragePermission(getApplication())) {
            emitMessage("Grant All Files Access to browse device storage")
            return
        }
        val target = if (useDeviceStorage) repo.primaryExternalRoot else repo.demoRoot
        _uiState.update {
            it.copy(
                rootDir = target,
                currentDir = target,
                archiveView = null,
                selectedPaths = emptySet(),
                activeCategory = null,
                searchQuery = "",
                storageStats = repo.getStorageStats(target)
            )
        }
        loadDirectory(target)
    }

    fun setTab(tab: ArcFlowTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == ArcFlowTab.ARCHIVES && _uiState.value.discoveredArchives.isEmpty()) {
            scanArchives()
        }
    }

    fun navigateTo(dir: File) {
        _uiState.update {
            it.copy(
                currentDir = dir,
                archiveView = null,
                selectedPaths = emptySet(),
                searchQuery = ""
            )
        }
        loadDirectory(dir)
    }

    fun navigateUp(): Boolean {
        val state = _uiState.value
        // First navigate up inside an open archive
        val arch = state.archiveView
        if (arch != null) {
            if (arch.innerPath.isNotEmpty()) {
                val parent = arch.innerPath.trimEnd('/').substringBeforeLast('/', "")
                _uiState.update { it.copy(archiveView = arch.copy(innerPath = parent, selectedEntryPaths = emptySet())) }
            } else {
                _uiState.update { it.copy(archiveView = null) }
            }
            return true
        }
        if (state.selectedPaths.isNotEmpty()) {
            _uiState.update { it.copy(selectedPaths = emptySet()) }
            return true
        }
        val current = state.currentDir ?: return false
        val root = state.rootDir ?: return false
        if (current.absolutePath == root.absolutePath) return false
        val parent = current.parentFile ?: return false
        navigateTo(parent)
        return true
    }

    fun loadDirectory(dir: File = _uiState.value.currentDir ?: repo.demoRoot) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFiles = true) }
            val state = _uiState.value
            val items = repo.listDirectory(
                directory = dir,
                sort = state.sortConfig,
                showHidden = state.engineSettings.showHiddenFiles,
                categoryFilter = state.activeCategory
            )
            _uiState.update {
                it.copy(
                    currentDir = dir,
                    files = items,
                    isLoadingFiles = false,
                    storageStats = repo.getStorageStats(dir)
                )
            }
        }
    }

    fun refreshCurrent() {
        repo.invalidateCache(_uiState.value.currentDir)
        _uiState.value.currentDir?.let { loadDirectory(it) }
        scanArchives()
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setCategoryFilter(category: FileCategory?) {
        _uiState.update { it.copy(activeCategory = if (it.activeCategory == category) null else category) }
        loadDirectory()
    }

    fun updateSort(config: SortConfig) {
        _uiState.update { state ->
            state.copy(
                sortConfig = config,
                files = repo.sortItems(state.files, config),
                showSortSheet = false
            )
        }
    }

    fun toggleSelection(path: String) {
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (!next.add(path)) next.remove(path)
            state.copy(selectedPaths = next)
        }
    }

    fun selectAllVisible(visible: List<FileItem>) {
        _uiState.update { state ->
            val allSelected = visible.isNotEmpty() && visible.all { it.path in state.selectedPaths }
            state.copy(selectedPaths = if (allSelected) emptySet() else visible.map { it.path }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun scanArchives() {
        archiveScanJob?.cancel()
        archiveScanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningArchives = true) }
            val roots = buildList {
                add(repo.demoRoot)
                if (hasStoragePermission(getApplication())) {
                    val dl = File(repo.primaryExternalRoot, "Download")
                    if (dl.exists()) add(dl)
                    val docs = File(repo.primaryExternalRoot, "Documents")
                    if (docs.exists()) add(docs)
                    add(repo.primaryExternalRoot)
                }
            }
            val found = repo.scanArchives(roots, maxDepth = 4, maxResults = 120)
            _uiState.update { it.copy(discoveredArchives = found, isScanningArchives = false) }
        }
    }

    fun openArchive(archiveFile: File, password: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isOpeningArchive = true) }
            try {
                val metadata = engine.inspectArchive(archiveFile, password)
                _uiState.update {
                    it.copy(
                        activeTab = ArcFlowTab.FILES,
                        archiveView = ArchiveViewState(metadata = metadata, password = password),
                        isOpeningArchive = false,
                        passwordPrompt = null
                    )
                }
            } catch (_: PasswordRequiredException) {
                _uiState.update {
                    it.copy(
                        isOpeningArchive = false,
                        passwordPrompt = PasswordPromptState(
                            archiveFile = archiveFile,
                            openAfterUnlock = true
                        )
                    )
                }
            } catch (_: InvalidPasswordException) {
                _uiState.update {
                    it.copy(
                        isOpeningArchive = false,
                        passwordPrompt = PasswordPromptState(
                            archiveFile = archiveFile,
                            openAfterUnlock = true,
                            error = "Incorrect password"
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isOpeningArchive = false) }
                emitMessage("Could not open archive: ${e.message}")
            }
        }
    }

    fun importAndOpenExternalUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val name = resolveDisplayName(context, uri) ?: "imported_archive.zip"
                val destFile = withContext(Dispatchers.IO) {
                    val cacheFolder = File(context.cacheDir, "imported_archives").apply { mkdirs() }
                    val out = File(cacheFolder, name)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(out).use { fos -> input.copyTo(fos, 256 * 1024) }
                    }
                    out
                }
                openArchive(destFile)
            } catch (e: Exception) {
                emitMessage("Failed to read archive: ${e.message}")
            }
        }
    }

    fun enterArchiveFolder(folderFullPath: String) {
        _uiState.update { state ->
            val arch = state.archiveView ?: return@update state
            state.copy(archiveView = arch.copy(innerPath = folderFullPath.trimEnd('/'), selectedEntryPaths = emptySet()))
        }
    }

    fun toggleArchiveEntrySelection(fullPath: String) {
        _uiState.update { state ->
            val arch = state.archiveView ?: return@update state
            val next = arch.selectedEntryPaths.toMutableSet()
            if (!next.add(fullPath)) next.remove(fullPath)
            state.copy(archiveView = arch.copy(selectedEntryPaths = next))
        }
    }

    fun closeArchiveView() {
        _uiState.update { it.copy(archiveView = null) }
    }

    fun extractArchive(
        archiveFile: File,
        toSubfolder: Boolean,
        selectedEntries: Set<String>? = null,
        password: String? = null
    ) {
        val parentDir = if (archiveFile.absolutePath.startsWith(getApplication<Application>().cacheDir.absolutePath)) {
            repo.demoRoot
        } else {
            archiveFile.parentFile ?: repo.demoRoot
        }
        val destDir = if (toSubfolder) {
            PathSecurity.uniqueDestinationFolder(parentDir, PathSecurity.stripArchiveExtension(archiveFile.name))
        } else {
            parentDir
        }

        val settings = _uiState.value.engineSettings
        taskManager.launchTask(
            kind = TaskKind.EXTRACT,
            title = archiveFile.name,
            subtitle = "To ${destDir.name} · ${settings.workerThreads} threads · ${settings.bufferSizeBytes / 1024} KB buf",
            destinationPath = destDir.absolutePath,
            onPasswordRequired = { err ->
                _uiState.update {
                    it.copy(
                        passwordPrompt = PasswordPromptState(
                            archiveFile = archiveFile,
                            destinationDir = destDir,
                            selectedEntries = selectedEntries,
                            openAfterUnlock = false,
                            error = err
                        )
                    )
                }
            },
            onCompleted = {
                viewModelScope.launch {
                    repo.invalidateCache(destDir)
                    repo.invalidateCache(parentDir)
                    loadDirectory()
                    scanArchives()
                    emitMessage("Extracted ${archiveFile.name}")
                }
            }
        ) { onProgress ->
            val count = engine.extract(
                ExtractRequest(
                    archiveFile = archiveFile,
                    destinationDir = destDir,
                    selectedEntryPaths = selectedEntries,
                    password = password,
                    settings = settings
                ),
                onProgress = onProgress
            )
            "Extracted $count items to ${destDir.name}"
        }
        emitMessage("Extraction started in Tasks")
    }

    fun submitPassword(password: String) {
        val prompt = _uiState.value.passwordPrompt ?: return
        _uiState.update { it.copy(passwordPrompt = null) }
        if (prompt.openAfterUnlock) {
            openArchive(prompt.archiveFile, password)
        } else {
            val arch = prompt.archiveFile
            val toSub = prompt.destinationDir != arch.parentFile
            extractArchive(arch, toSubfolder = toSub, selectedEntries = prompt.selectedEntries, password = password)
        }
    }

    fun dismissPasswordPrompt() {
        _uiState.update { it.copy(passwordPrompt = null) }
    }

    fun openCreateArchiveSheet(sources: List<File>) {
        if (sources.isEmpty()) {
            emitMessage("Select at least one file or folder first")
            return
        }
        _uiState.update { it.copy(showCreateArchiveSheet = true, createArchiveSources = sources) }
    }

    fun dismissCreateArchiveSheet() {
        _uiState.update { it.copy(showCreateArchiveSheet = false, createArchiveSources = emptyList()) }
    }

    fun createArchive(
        archiveName: String,
        format: ArchiveFormat,
        level: CompressionLevel,
        password: String?,
        splitOption: SplitVolumeOption
    ) {
        val state = _uiState.value
        val sources = state.createArchiveSources
        if (sources.isEmpty()) return
        val destParent = state.currentDir ?: repo.demoRoot
        val cleanName = archiveName.trim().ifEmpty { "Archive" }.removeSuffix(".${format.extension}")
        val outputFile = File(destParent, "$cleanName.${format.extension}")
        val settings = state.engineSettings

        _uiState.update { it.copy(showCreateArchiveSheet = false, createArchiveSources = emptyList(), selectedPaths = emptySet()) }

        taskManager.launchTask(
            kind = TaskKind.COMPRESS,
            title = outputFile.name,
            subtitle = "${format.displayName} · ${level.label}" + (if (!password.isNullOrEmpty()) " · AES-256" else ""),
            destinationPath = destParent.absolutePath,
            onCompleted = {
                viewModelScope.launch {
                    repo.invalidateCache(destParent)
                    loadDirectory()
                    scanArchives()
                    emitMessage("Created ${outputFile.name}")
                }
            }
        ) { onProgress ->
            val result = engine.compress(
                CompressRequest(
                    sourceFiles = sources,
                    outputFile = outputFile,
                    format = format,
                    compressionLevel = level,
                    password = password,
                    splitOption = splitOption,
                    settings = settings
                ),
                onProgress = onProgress
            )
            "Created ${result.name} (${FormatUtils.formatBytes(result.length())})"
        }
        emitMessage("Compression started in Tasks")
    }

    fun testArchiveIntegrity(archiveFile: File, password: String? = null) {
        viewModelScope.launch {
            val result = engine.testArchive(archiveFile, password, _uiState.value.engineSettings)
            _uiState.update { it.copy(testResult = result) }
        }
    }

    fun dismissTestResult() {
        _uiState.update { it.copy(testResult = null) }
    }

    fun showFileDetails(item: FileItem) {
        _uiState.update { it.copy(detailFile = item, activeChecksum = null, isComputingChecksum = false) }
    }

    fun dismissFileDetails() {
        _uiState.update { it.copy(detailFile = null, activeChecksum = null, isComputingChecksum = false) }
    }

    fun computeChecksums(file: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isComputingChecksum = true) }
            try {
                val res = ChecksumEngine.compute(file, _uiState.value.engineSettings.bufferSizeBytes)
                _uiState.update { it.copy(activeChecksum = res, isComputingChecksum = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isComputingChecksum = false) }
                emitMessage("Checksum failed: ${e.message}")
            }
        }
    }

    fun stageClipboard(paths: List<String>, move: Boolean) {
        if (paths.isEmpty()) return
        _uiState.update { it.copy(clipboard = ClipboardState(paths, move), selectedPaths = emptySet()) }
        emitMessage("${paths.size} item(s) ready to ${if (move) "move" else "copy"}")
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboard() {
        val clip = _uiState.value.clipboard ?: return
        val dest = _uiState.value.currentDir ?: return
        _uiState.update { it.copy(clipboard = null) }

        taskManager.launchTask(
            kind = if (clip.isMove) TaskKind.MOVE else TaskKind.COPY,
            title = if (clip.isMove) "Move ${clip.paths.size} items" else "Copy ${clip.paths.size} items",
            subtitle = "To ${dest.name}",
            destinationPath = dest.absolutePath,
            onCompleted = {
                viewModelScope.launch {
                    loadDirectory(dest)
                    emitMessage("${if (clip.isMove) "Moved" else "Copied"} to ${dest.name}")
                }
            }
        ) {
            val count = repo.copyOrMove(clip.paths.map(::File), dest, clip.isMove)
            "${if (clip.isMove) "Moved" else "Copied"} $count item(s)"
        }
    }

    fun createFolder(name: String) {
        val parent = _uiState.value.currentDir ?: return
        viewModelScope.launch {
            try {
                repo.createFolder(parent, name)
                _uiState.update { it.copy(showNewFolderDialog = false) }
                loadDirectory(parent)
                emitMessage("Created folder \"$name\"")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Could not create folder")
            }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            try {
                repo.rename(File(item.path), newName)
                _uiState.update { it.copy(renameTarget = null, selectedPaths = emptySet()) }
                loadDirectory()
                scanArchives()
                emitMessage("Renamed to $newName")
            } catch (e: Exception) {
                emitMessage(e.message ?: "Rename failed")
            }
        }
    }

    fun confirmDelete(items: List<FileItem>) {
        _uiState.update { it.copy(deleteConfirmTargets = items) }
    }

    fun executeDelete() {
        val targets = _uiState.value.deleteConfirmTargets
        _uiState.update { it.copy(deleteConfirmTargets = emptyList(), selectedPaths = emptySet()) }
        viewModelScope.launch {
            val count = repo.deleteAll(targets.map { File(it.path) })
            loadDirectory()
            scanArchives()
            emitMessage("Deleted $count item(s)")
        }
    }

    fun dismissDelete() = _uiState.update { it.copy(deleteConfirmTargets = emptyList()) }
    fun setShowNewFolderDialog(show: Boolean) = _uiState.update { it.copy(showNewFolderDialog = show) }
    fun setShowSortSheet(show: Boolean) = _uiState.update { it.copy(showSortSheet = show) }
    fun setRenameTarget(item: FileItem?) = _uiState.update { it.copy(renameTarget = item) }

    fun updateEngineSettings(transform: (EngineSettings) -> EngineSettings) {
        val next = transform(_uiState.value.engineSettings)
        settingsStore.saveEngineSettings(next)
        _uiState.update { it.copy(engineSettings = next) }
        loadDirectory()
    }

    fun updateDisplaySettings(transform: (DisplaySettings) -> DisplaySettings) {
        val next = transform(_uiState.value.displaySettings)
        settingsStore.saveDisplaySettings(next)
        _uiState.update { it.copy(displaySettings = next) }
    }

    fun toggleThemeMode() {
        val next = when (_uiState.value.displaySettings.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        updateDisplaySettings { it.copy(themeMode = next) }
    }

    fun runBenchmark() {
        if (_uiState.value.isBenchmarking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBenchmarking = true) }
            try {
                val res = engine.runBenchmark(getApplication<Application>().cacheDir, _uiState.value.engineSettings)
                _uiState.update { it.copy(benchmarkResult = res, isBenchmarking = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isBenchmarking = false) }
                emitMessage("Benchmark failed: ${e.message}")
            }
        }
    }

    private fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    companion object {
        fun hasStoragePermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        }
    }
}
