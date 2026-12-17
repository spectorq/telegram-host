package com.example

import android.app.Application
import com.example.data.db.TeleMDatabase
import com.example.data.repository.BotRepository
import com.example.data.repository.HostSettingsRepository
import com.example.engine.python.PythonRuntimeManager
import com.example.engine.storage.ProjectStorageManager

class TeleMHostApp : Application() {

    lateinit var database: TeleMDatabase
        private set

    lateinit var settingsRepository: HostSettingsRepository
        private set

    lateinit var botRepository: BotRepository
        private set

    lateinit var storageManager: ProjectStorageManager
        private set

    lateinit var pythonManager: PythonRuntimeManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = TeleMDatabase.getInstance(this)
        settingsRepository = HostSettingsRepository(this)
        botRepository = BotRepository(
            botProfileDao = database.botProfileDao(),
            aiChatDao = database.aiChatDao(),
            recentEventDao = database.recentEventDao()
        )
        storageManager = ProjectStorageManager(this)
        pythonManager = PythonRuntimeManager(this)
    }
}
