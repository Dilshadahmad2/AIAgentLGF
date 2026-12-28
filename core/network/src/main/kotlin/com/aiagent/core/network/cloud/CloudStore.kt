package com.aiagent.core.network.cloud

import com.aiagent.core.network.CloudHttp
import okhttp3.OkHttpClient
import javax.inject.Inject

/** One file in the app's private folder. [rev] changes whenever the content does. */
data class CloudFile(
    val id: String,
    val name: String,
    val rev: String,
    val createdAt: String,
)

data class CloudAccount(
    val id: String,
    val email: String,
)

/** Supplies access tokens. [refresh] is true after the service rejected the last one. */
fun interface TokenSource {
    suspend fun token(refresh: Boolean): String
}

/** The app's own folder in the user's cloud account. It can't see any other files there. */
interface CloudStore {
    suspend fun account(): CloudAccount

    suspend fun list(): List<CloudFile>

    suspend fun read(id: String): ByteArray

    suspend fun create(
        name: String,
        content: ByteArray,
    ): CloudFile

    /** Never replaces an existing file. Google Drive may end up with two; OneDrive keeps the first. */
    suspend fun createIfAbsent(
        name: String,
        content: ByteArray,
    )

    suspend fun update(
        file: CloudFile,
        content: ByteArray,
    ): CloudFile

    suspend fun delete(id: String)
}

class CloudStores
    @Inject
    constructor(
        @CloudHttp private val http: OkHttpClient,
    ) {
        fun googleDrive(tokens: TokenSource): CloudStore = GoogleDriveStore(http, tokens)

        fun oneDrive(tokens: TokenSource): CloudStore = OneDriveStore(http, tokens)
    }
