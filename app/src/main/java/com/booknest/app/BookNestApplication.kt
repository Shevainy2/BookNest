package com.booknest.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.data.work.BackupScheduler
import com.booknest.app.ui.reader.ReaderPageCache
import com.booknest.app.ui.reader.ReaderPageCountStore
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class BookNestApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var repository: LibraryRepository
    @Inject lateinit var settingsRepository: SettingsRepository

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        ReaderPageCache.init(this)
        ReaderPageCountStore.init(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            repository.ensureDefaults()
            val settings = settingsRepository.current()
            BackupScheduler.update(this@BookNestApplication, settings.autoBackupEnabled)
        }
    }
}
