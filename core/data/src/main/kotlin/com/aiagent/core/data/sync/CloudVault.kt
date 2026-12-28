package com.aiagent.core.data.sync

import com.aiagent.core.data.vault.Vault
import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.network.cloud.CloudFile
import com.aiagent.core.network.cloud.CloudStore
import java.io.IOException
import javax.inject.Inject

/** Reads and writes [VaultFile] in the cloud folder, and keeps a sealed copy of it on this phone. */
class CloudVault
    @Inject
    constructor(
        private val settings: SettingsStore,
        private val vault: Vault,
    ) {
        internal suspend fun read(store: CloudStore): VaultFile? =
            oldest(store.list())?.let { VaultFile.decode(store.read(it.id)) }

        /** Uploads a new vault. False if another phone was first; its vault is the one that counts. */
        internal suspend fun publish(
            store: CloudStore,
            file: VaultFile,
        ): Boolean {
            // Something is already there when a retry follows a lost reply.
            if (oldest(store.list()) == null) store.createIfAbsent(VaultFile.NAME, file.encode())
            val all = store.list().filter { it.name == VaultFile.NAME }
            val winner = oldest(all) ?: throw DamagedVaultException()
            if (VaultFile.decode(store.read(winner.id)).fingerprint == file.fingerprint) return true
            // Google Drive allows two files with one name. Remove only ours.
            all.filter { it.id != winner.id }.forEach { other ->
                if (store.read(other.id).contentEquals(file.encode())) store.delete(other.id)
            }
            return false
        }

        /**
         * Makes sure the cloud folder belongs to this phone's chat key before anything is uploaded.
         * [onRestored] runs if the folder had been wiped and the vault was put back from this phone's copy.
         */
        internal suspend fun check(
            store: CloudStore,
            files: List<CloudFile>,
            onRestored: suspend () -> Unit = {},
        ): Pair<CloudFile, VaultFile> {
            val key = vault.key()
            val copy = settings.secret(COPY)
            var file = oldest(files)
            if (file == null) {
                onRestored()
                store.createIfAbsent(VaultFile.NAME, copy ?: throw DamagedVaultException())
                // Another phone may have set up a new vault at the same moment.
                file = oldest(store.list()) ?: throw DamagedVaultException()
            }
            val bytes = store.read(file.id)
            val cloud =
                try {
                    VaultFile.decode(bytes)
                } catch (_: DamagedVaultException) {
                    null
                }
            if (cloud != null && !cloud.isFor(key)) throw VaultReplacedException()
            if (cloud == null || !cloud.isIntact(key)) {
                copy ?: throw DamagedVaultException()
                return store.update(file, copy) to VaultFile.decode(copy)
            }
            // Another phone may have changed the password or code.
            if (!bytes.contentEquals(copy)) settings.putSecret(COPY, bytes)
            return file to cloud
        }

        /** Fails if the vault changed since [old] was read, rather than undoing that change. */
        internal suspend fun replace(
            store: CloudStore,
            old: VaultFile,
            new: VaultFile,
        ) {
            val file = oldest(store.list()) ?: throw DamagedVaultException()
            if (VaultFile.decode(store.read(file.id)) != old) throw IOException("The password was just changed. Try again.")
            store.update(file, new.encode())
        }

        internal suspend fun change(
            store: CloudStore,
            edit: (key: ByteArray, VaultFile) -> VaultFile,
        ) {
            val (file, current) = check(store, store.list())
            val next = edit(vault.key(), current)
            store.update(file, next.encode())
            saveCopy(next)
        }

        internal suspend fun saveCopy(file: VaultFile) = settings.putSecret(COPY, file.encode())

        internal suspend fun hasCopy(): Boolean = settings.secret(COPY) != null

        /** If two phones created a vault at once, both settle on the older one. */
        private fun oldest(files: List<CloudFile>): CloudFile? =
            files.filter { it.name == VaultFile.NAME }.minWithOrNull(compareBy({ it.createdAt }, { it.id }))

        private companion object {
            const val COPY = "vault_file"
        }
    }
