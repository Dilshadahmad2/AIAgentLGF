package com.aiagent.core.data.auth

import android.content.Intent
import android.content.IntentSender
import com.aiagent.core.data.ChatRepository
import com.aiagent.core.data.sync.SyncManager
import com.aiagent.core.data.sync.SyncScheduler
import com.aiagent.core.data.sync.VaultFile
import com.aiagent.core.data.vault.Vault
import com.aiagent.core.database.DocumentDao
import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.model.Account
import com.aiagent.core.model.StorageType
import com.aiagent.core.model.SyncState
import com.aiagent.core.security.AesGcm
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

sealed interface SignInStep {
    data class OpenScreen(
        val intent: Intent,
    ) : SignInStep

    data class OpenPicker(
        val sender: IntentSender,
    ) : SignInStep

    data object Done : SignInStep
}

class AuthRepository
    @Inject
    constructor(
        private val settings: SettingsStore,
        private val google: GoogleAuth,
        private val microsoft: MicrosoftAuth,
        private val session: CloudSession,
        private val vault: Vault,
        private val dao: DocumentDao,
        private val syncManager: SyncManager,
        private val scheduler: SyncScheduler,
        private val chats: ChatRepository,
    ) {
        val account: Flow<Account?> = settings.settings.map { it.account }

        val syncState: StateFlow<SyncState> = syncManager.state

        suspend fun useDeviceOnly() {
            if (!vault.hasKey()) vault.setKey(AesGcm.newKey())
            settings.setAccount(Account(StorageType.DEVICE, id = "device", email = ""))
        }

        suspend fun begin(type: StorageType): SignInStep =
            when (type) {
                StorageType.DEVICE -> {
                    useDeviceOnly()
                    SignInStep.Done
                }
                StorageType.GOOGLE_DRIVE -> {
                    val picker = google.begin()
                    if (picker != null) {
                        SignInStep.OpenPicker(picker)
                    } else {
                        connect(type)
                        SignInStep.Done
                    }
                }
                StorageType.ONEDRIVE -> SignInStep.OpenScreen(microsoft.begin())
            }

        suspend fun complete(
            type: StorageType,
            data: Intent?,
        ) {
            when (type) {
                StorageType.DEVICE -> return
                StorageType.GOOGLE_DRIVE -> google.complete(data)
                StorageType.ONEDRIVE -> microsoft.complete(data)
            }
            connect(type)
        }

        fun syncSoon() = scheduler.request()

        suspend fun syncNow() = syncManager.sync()

        /** Number of changes that exist only on this phone. Tries to upload them first. */
        suspend fun unsyncedChanges(): Int {
            if (dao.pendingCount() > 0) syncManager.sync()
            return dao.pendingCount()
        }

        /** Removes everything from this phone, API keys included. The cloud copy stays. */
        suspend fun signOut() {
            chats.stopAll()
            scheduler.cancel()
            syncManager.exclusive {
                dao.clear()
                settings.clear()
                vault.forget()
                google.forget()
                syncManager.reset()
            }
        }

        private suspend fun connect(type: StorageType) {
            syncManager.exclusive {
                val store = checkNotNull(session.store(type, email = null))
                val cloud = store.account()
                val current = settings.current().account
                if (current != null && current.type != StorageType.DEVICE && current.id != cloud.id) {
                    // Drop the new token, or the next sync would write to the wrong account.
                    google.forget()
                    microsoft.forget()
                    throw IOException("That's a different account. Sign out first to switch.")
                }
                vault.setKey(VaultFile.loadOrCreate(store))
                // Chats started before connecting move into the account.
                if (current?.type == StorageType.DEVICE) dao.markAllDirty()
                settings.setAccount(Account(type, cloud.id, cloud.email))
            }
            scheduler.request()
        }
    }
