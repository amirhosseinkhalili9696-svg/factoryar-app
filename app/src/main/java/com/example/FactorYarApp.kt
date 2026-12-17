package com.example

import android.app.Application
import com.example.data.backup.BackupManager
import com.example.data.export.BrandLogoManager
import com.example.data.export.InvoiceDocumentRenderer
import com.example.data.local.FactorYarDatabase
import com.example.data.repository.FactorYarRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: FactorYarDatabase by lazy {
        FactorYarDatabase.getInstance(application)
    }
    val backupManager: BackupManager by lazy {
        BackupManager(application, database)
    }
    val repository: FactorYarRepository by lazy {
        FactorYarRepository(database, backupManager)
    }
    val documentRenderer: InvoiceDocumentRenderer by lazy {
        InvoiceDocumentRenderer(application)
    }
    val brandLogoManager: BrandLogoManager by lazy {
        BrandLogoManager(application)
    }
}

class FactorYarApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureSettings()
        }
    }
}
