package com.assetvault.app

import android.app.Application
import com.assetvault.app.crypto.VaultCryptoEngine
import com.assetvault.app.data.db.AssetVaultDbHelper
import com.assetvault.app.data.repo.AssetVaultRepository
import com.assetvault.app.sync.CloudflareSyncEngine
import com.assetvault.app.worker.ReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AssetVaultApp : Application() {

    lateinit var dbHelper: AssetVaultDbHelper
        private set
    lateinit var repository: AssetVaultRepository
        private set
    lateinit var cryptoEngine: VaultCryptoEngine
        private set
    lateinit var syncEngine: CloudflareSyncEngine
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        dbHelper = AssetVaultDbHelper(this)
        repository = AssetVaultRepository(this, dbHelper)
        cryptoEngine = VaultCryptoEngine(this).apply {
            tryAutoUnlockFromKeystore()
        }
        syncEngine = CloudflareSyncEngine(this, repository, cryptoEngine)

        ReminderWorker.ensureChannel(this)
        ReminderWorker.schedulePeriodic(this)

        appScope.launch {
            repository.seedStarterTemplatesIfEmpty()
        }
    }
}
