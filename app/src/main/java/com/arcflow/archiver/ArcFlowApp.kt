package com.arcflow.archiver

import android.app.Application
import com.arcflow.archiver.data.FileRepository
import com.arcflow.archiver.data.SettingsStore
import com.arcflow.archiver.engine.ArchiveEngine
import com.arcflow.archiver.engine.TaskManager

class ArcFlowApp : Application() {
    lateinit var archiveEngine: ArchiveEngine
        private set
    lateinit var fileRepository: FileRepository
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var taskManager: TaskManager
        private set

    override fun onCreate() {
        super.onCreate()
        archiveEngine = ArchiveEngine()
        fileRepository = FileRepository(this, archiveEngine)
        settingsStore = SettingsStore(this)
        taskManager = TaskManager()
    }
}
