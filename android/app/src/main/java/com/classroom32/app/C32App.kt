package com.classroom32.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.classroom32.app.core.common.Settings
import com.classroom32.app.core.database.AppDatabase
import com.classroom32.app.core.security.AppLock
import com.classroom32.app.core.security.KeyVault
import com.classroom32.app.data.Repo
import com.classroom32.app.integration.ai.AiService

/** Hand-wired dependencies. No dependency-injection library is used. */
class AppContainer(val app: Application) {
    val settings = Settings(app)
    val keyVault = KeyVault()
    val lock = AppLock(settings)
    val db: AppDatabase by lazy { AppDatabase.build(app) }
    val repo: Repo by lazy { Repo(app, db, settings) }
    val ai: AiService by lazy { AiService(settings, keyVault, repo) }

    /** Set when the user opens a lesson link. On return the app asks whether they attended. */
    var pendingLink: PendingLink? by mutableStateOf(null)

    /** Counts how often the app came back to the foreground. */
    var resumeCount: Int by mutableIntStateOf(0)
}

data class PendingLink(val title: String, val openedAt: Long, val resumeAtOpen: Int)

class C32App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
