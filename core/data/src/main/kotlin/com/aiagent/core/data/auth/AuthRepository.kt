package com.aiagent.core.data.auth

import android.content.Intent
import android.content.IntentSender
import com.aiagent.core.data.ChatRepository
import com.aiagent.core.data.sync.CloudVault
import com.aiagent.core.data.sync.DamagedVaultException
import com.aiagent.core.data.sync.SyncManager
import com.aiagent.core.data.sync.SyncScheduler
import com.aiagent.core.data.sync.VaultFile
import com.aiagent.core.data.vault.DocumentStore
import com.aiagent.core.data.vault.Vault
import com.aiagent.core.database.DocumentDao
import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.model.Account
import com.aiagent.core.model.StorageType
import com.aiagent.core.model.SyncState
import com.aiagent.core.network.cloud.CloudStore
import com.aiagent.core.security.AesGcm
import com.aiagent.core.security.RecoveryCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

sealed interface SignInStep {
    data class OpenScreen(
        val intent: Intent,
    ) : SignInStep

    data class OpenPicker(
        val sender: IntentSender,
    ) : SignInStep

    /** First phone on this account: choose a password with [AuthRepository.prepareVault]. */
    data class NewPassword(
        val email: String,
    ) : SignInStep

    /** The account already has chats: [AuthRepository.unlock] or [AuthRepository.recover]. */
    data class Unlock(
        val email: String,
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
        private val cloudVault: CloudVault,
        private val documents: DocumentStore,
        private val dao: DocumentDao,
        private val syncManager: SyncManager,
        private val scheduler: SyncScheduler,
        private val chats: ChatRepository,
    ) {
        /** Logged in, but not in the settings yet: that happens once the vault is unlocked. */
        private class Pending(
            val account: Account,
            val store: CloudStore,
        ) {
            var key: ByteArray? = null
            var file: VaultFile? = null
        }

        private var pending: Pending? = null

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
                    }
                }
                StorageType.ONEDRIVE -> SignInStep.OpenScreen(microsoft.begin())
            }

        suspend fun complete(
            type: StorageType,
            data: Intent?,
        ): SignInStep {
            when (type) {
                StorageType.DEVICE -> return SignInStep.Done
                StorageType.GOOGLE_DRIVE -> google.complete(data)
                StorageType.ONEDRIVE -> microsoft.complete(data)
            }
            return connect(type)
        }

        /** Makes the chat key and returns the recovery code to show. Nothing is uploaded yet. */
        suspend fun prepareVault(password: String): String {
            val pending = requirePending()
            val key = AesGcm.newKey()
            val code = RecoveryCode.create()
            pending.file = withContext(Dispatchers.Default) { VaultFile.create(key, password, code) }
            pending.key = key
            return code
        }

        /**
         * Uploads the vault once the user has saved the code. Returns [SignInStep.Unlock] if another phone set
         * up the account meanwhile. The prepared code is worthless then.
         */
        suspend fun createVault(): SignInStep {
            val pending = requirePending()
            val key = checkNotNull(pending.key)
            val file = checkNotNull(pending.file)
            val first = syncManager.exclusive { cloudVault.publish(pending.store, file) }
            if (!first) {
                pending.key = null
                pending.file = null
                return SignInStep.Unlock(pending.account.email)
            }
            finish(pending, key, file)
            return SignInStep.Done
        }

        suspend fun unlock(password: String) {
            val pending = requirePending()
            val file = cloudVault.read(pending.store) ?: throw startAgain()
            val key =
                withContext(Dispatchers.Default) { file.openWithPassword(password) }
                    ?: throw IOException("Wrong password. Try again.")
            finish(pending, key, file)
        }

        /** Opens the vault with the recovery code and sets a new password. */
        suspend fun recover(
            code: String,
            newPassword: String,
        ) {
            val pending = requirePending()
            val file = cloudVault.read(pending.store) ?: throw startAgain()
            val key =
                withContext(Dispatchers.Default) { file.openWithCode(code) }
                    ?: throw IOException("Wrong recovery code. If you made a newer code, use that one.")
            val next = withContext(Dispatchers.Default) { file.withPassword(key, newPassword) }
            cloudVault.replace(pending.store, file, next)
            finish(pending, key, next)
        }

        /** Forgets a login that didn't get as far as unlocking. */
        suspend fun cancelPending() {
            val dropped = pending ?: return
            pending = null
            val current = settings.current().account
            if (current?.type != dropped.account.type) forgetTokens()
        }

        /** The phone is already unlocked, so the old password isn't needed. */
        suspend fun changePassword(password: String) = changeVault { key, file -> file.withPassword(key, password) }

        fun newRecoveryCode(): String = RecoveryCode.create()

        /** Cancels the old code. */
        suspend fun useRecoveryCode(code: String) = changeVault { key, file -> file.withCode(key, code) }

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

        private suspend fun changeVault(edit: (ByteArray, VaultFile) -> VaultFile) =
            syncManager.exclusive {
                val store = session.store() ?: throw IOException("Connect Google Drive or OneDrive first.")
                withContext(Dispatchers.Default) { cloudVault.change(store, edit) }
            }

        private suspend fun connect(type: StorageType): SignInStep {
            val step =
                syncManager.exclusive {
                    val cloud = checkNotNull(session.store(type, email = null)).account()
                    val current = settings.current().account
                    if (current != null && current.type != StorageType.DEVICE && current.id != cloud.id) {
                        // Drop the new token, or the next sync would write to the wrong account.
                        forgetTokens()
                        throw IOException("That's a different account. Sign out first to switch.")
                    }
                    val account = Account(type, cloud.id, cloud.email)
                    val store = checkNotNull(session.store(type, cloud.email.ifBlank { null }))
                    if (current?.id == cloud.id && stillUnlocked(store)) {
                        settings.setAccount(account)
                        SignInStep.Done
                    } else {
                        pending = Pending(account, store)
                        if (cloudVault.read(store) == null) {
                            SignInStep.NewPassword(cloud.email)
                        } else {
                            SignInStep.Unlock(cloud.email)
                        }
                    }
                }
            if (step == SignInStep.Done) scheduler.request()
            return step
        }

        /** True if this phone only had to log in again. A wiped or damaged vault is repaired by the next sync. */
        private suspend fun stillUnlocked(store: CloudStore): Boolean {
            if (!vault.hasKey()) return false
            return try {
                cloudVault.read(store)?.isFor(vault.key()) ?: cloudVault.hasCopy()
            } catch (e: DamagedVaultException) {
                if (cloudVault.hasCopy()) true else throw e
            }
        }

        private suspend fun finish(
            unlocked: Pending,
            key: ByteArray,
            file: VaultFile,
        ) {
            syncManager.exclusive {
                // Chats already on this phone move into the account, under its key.
                dao.markAllDirty()
                documents.changeKey(key)
                cloudVault.saveCopy(file)
                settings.setAccount(unlocked.account)
                pending = null
            }
            scheduler.request()
        }

        private suspend fun forgetTokens() {
            google.forget()
            microsoft.forget()
        }

        private fun requirePending() = pending ?: throw startAgain()

        private fun startAgain() = IOException("Something changed. Go back and sign in again.")
    }
