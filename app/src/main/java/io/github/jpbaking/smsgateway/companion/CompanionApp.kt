package io.github.jpbaking.smsgateway.companion

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.jpbaking.smsgateway.backup.BackupAppTag
import io.github.jpbaking.smsgateway.backup.BackupHost
import io.github.jpbaking.smsgateway.backup.BackupManager
import io.github.jpbaking.smsgateway.backup.BackupPayload
import io.github.jpbaking.smsgateway.backup.ParsedBackupArchive
import io.github.jpbaking.smsgateway.companion.contacts.Contacts
import io.github.jpbaking.smsgateway.companion.data.CompanionBackupCodec
import io.github.jpbaking.smsgateway.companion.data.PhoneStore
import io.github.jpbaking.smsgateway.companion.manage.Remotes
import io.github.jpbaking.smsgateway.companion.sync.Sessions
import io.github.jpbaking.smsgateway.design.LookStore
import io.github.jpbaking.smsgateway.updater.AppUpdater
import kotlinx.coroutines.launch

class CompanionApp : Application(), BackupHost {
    override val backupAppTag: String = BackupAppTag.COMPANION
    // From the app's former name. With another one, older backups would no longer count as its own, and never be cleaned up.
    override val backupFilePrefix: String = "gateway-sms-companion-backup"
    override lateinit var backupManager: BackupManager
        private set

    lateinit var phoneStore: PhoneStore
        private set
    lateinit var sessions: Sessions
        private set
    internal lateinit var remotes: Remotes
        private set
    lateinit var contacts: Contacts
        private set
    lateinit var updater: AppUpdater
        private set
    lateinit var look: LookStore
        private set

    override fun onCreate() {
        super.onCreate()
        look = LookStore(this)
        phoneStore = PhoneStore(this)
        sessions = Sessions(this, phoneStore)
        remotes = Remotes(ProcessLifecycleOwner.get().lifecycleScope)
        contacts = Contacts(this)
        backupManager = BackupManager(context = this, host = this)
        updater = AppUpdater(
            context = this,
            currentVersion = BuildConfig.VERSION_NAME,
            apkAssetPrefix = "lds-companion-",
            owner = "LazyDroidSMS",
            repo = "lds-companion",
            appName = "LDS Companion",
        )

        // However a phone or its admin key goes away, by hand or with a restored backup, the key doesn't stay in memory.
        ProcessLifecycleOwner.get().lifecycleScope.launch { sessions.state.collect { remotes.retainOnly(it.managed) } }

        // The connections to the gateways live only while the app is on screen (no background service).
        // ProcessLifecycleOwner waits a moment before reporting "stopped", so rotating the screen
        // or switching between this app's screens doesn't drop the connection.
        val process = ProcessLifecycleOwner.get()
        process.lifecycleScope.launch {
            process.repeatOnLifecycle(Lifecycle.State.STARTED) {
                contacts.onPermissionMaybeChanged()
                updater.refreshFromDisk()
                sessions.runWhileVisible()
            }
        }
    }

    override suspend fun exportBackupPayload(reason: String): BackupPayload =
        CompanionBackupCodec.export(this, reason)

    override suspend fun importBackupPayload(archive: ParsedBackupArchive) =
        CompanionBackupCodec.restore(this, archive)
}
