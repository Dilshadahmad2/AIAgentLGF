package com.aiagent.core.data.auth

import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.model.StorageType
import com.aiagent.core.network.cloud.CloudStore
import com.aiagent.core.network.cloud.CloudStores
import java.io.IOException
import javax.inject.Inject

class SignInNeededException(
    service: String,
) : IOException("Sign in to $service again to keep syncing.")

class SignInCancelledException : IOException("Sign-in was cancelled.")

/** Opens the cloud folder of the signed-in account. */
class CloudSession
    @Inject
    constructor(
        private val stores: CloudStores,
        private val settings: SettingsStore,
        private val google: GoogleAuth,
        private val microsoft: MicrosoftAuth,
    ) {
        suspend fun store(): CloudStore? = settings.current().account?.let { store(it.type, it.email) }

        fun store(
            type: StorageType,
            email: String?,
        ): CloudStore? =
            when (type) {
                StorageType.DEVICE -> null
                StorageType.GOOGLE_DRIVE -> stores.googleDrive { refresh -> google.token(email, refresh) }
                StorageType.ONEDRIVE -> stores.oneDrive { refresh -> microsoft.token(refresh) }
            }
    }
