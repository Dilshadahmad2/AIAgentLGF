package com.aiagent.core.network.cloud

import com.aiagent.core.network.HttpException
import com.aiagent.core.network.get
import com.aiagent.core.network.parse
import com.aiagent.core.network.string
import com.aiagent.core.network.toBody
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Uses Drive's hidden app data folder (scope drive.appdata). */
internal class GoogleDriveStore(
    http: OkHttpClient,
    tokens: TokenSource,
) : CloudStore {
    private val http = AuthedHttp(http, tokens)

    override suspend fun account(): CloudAccount {
        val user = json(Request.Builder().url("$API/about?fields=user(permissionId,emailAddress)"))["user"]
        return CloudAccount(
            id = user["permissionId"].string ?: throw IOException("Google Drive didn't return an account."),
            email = user["emailAddress"].string.orEmpty(),
        )
    }

    override suspend fun list(): List<CloudFile> {
        val files = mutableListOf<CloudFile>()
        var page: String? = null
        do {
            val url =
                "$API/files"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("spaces", "appDataFolder")
                    .addQueryParameter("pageSize", "1000")
                    .addQueryParameter("fields", "nextPageToken,files($FIELDS)")
                    .apply { page?.let { addQueryParameter("pageToken", it) } }
                    .build()
            val result = json(Request.Builder().url(url))
            (result["files"] as? JsonArray).orEmpty().mapTo(files) { it.toFile() }
            page = result["nextPageToken"].string
        } while (page != null)
        return files
    }

    override suspend fun read(id: String): ByteArray = http.bytes(Request.Builder().url("$API/files/$id?alt=media"))

    override suspend fun create(
        name: String,
        content: ByteArray,
    ): CloudFile {
        val metadata =
            buildJsonObject {
                put("name", name)
                putJsonArray("parents") { add("appDataFolder") }
            }
        val body =
            MultipartBody
                .Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadata.toBody())
                .addPart(content.toRequestBody(BINARY))
                .build()
        return json(Request.Builder().url("$UPLOAD/files?uploadType=multipart&fields=$FIELDS").post(body)).toFile()
    }

    override suspend fun createIfAbsent(
        name: String,
        content: ByteArray,
    ) {
        create(name, content)
    }

    override suspend fun update(
        file: CloudFile,
        content: ByteArray,
    ): CloudFile {
        val url = "$UPLOAD/files/${file.id}?uploadType=media&fields=$FIELDS"
        return json(Request.Builder().url(url).patch(content.toRequestBody(BINARY))).toFile()
    }

    override suspend fun delete(id: String) {
        try {
            http.bytes(Request.Builder().url("$API/files/$id").delete())
        } catch (e: HttpException) {
            if (e.code != 404) throw e
        }
    }

    private suspend fun json(request: Request.Builder): JsonElement? = parse(http.bytes(request).decodeToString())

    private fun JsonElement?.toFile() =
        CloudFile(
            id = this["id"].string ?: throw IOException("Unexpected reply from Google Drive."),
            name = this["name"].string.orEmpty(),
            rev = this["md5Checksum"].string.orEmpty(),
            createdAt = this["createdTime"].string.orEmpty(),
        )

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        const val FIELDS = "id,name,md5Checksum,createdTime"
        val BINARY = "application/octet-stream".toMediaType()
    }
}
