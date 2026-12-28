package com.aiagent.core.network.cloud

import com.aiagent.core.network.HttpException
import com.aiagent.core.network.get
import com.aiagent.core.network.parse
import com.aiagent.core.network.string
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Uses the app's own folder, Apps/<app name> (scope Files.ReadWrite.AppFolder). */
internal class OneDriveStore(
    http: OkHttpClient,
    tokens: TokenSource,
) : CloudStore {
    private val http = AuthedHttp(http, tokens)

    override suspend fun account(): CloudAccount {
        val me = json(Request.Builder().url("$API/me?\$select=id,mail,userPrincipalName"))
        return CloudAccount(
            id = me["id"].string ?: throw IOException("OneDrive didn't return an account."),
            email = me["mail"].string ?: me["userPrincipalName"].string.orEmpty(),
        )
    }

    override suspend fun list(): List<CloudFile> {
        val files = mutableListOf<CloudFile>()
        var url: String? = "$FOLDER/children?\$top=200&\$select=id,name,cTag,createdDateTime"
        while (url != null) {
            val result = json(Request.Builder().url(url))
            (result["value"] as? JsonArray).orEmpty().mapTo(files) { it.toFile() }
            url = result["@odata.nextLink"].string
        }
        return files
    }

    // Graph redirects to a pre-signed link on another host; OkHttp drops the token on that hop.
    override suspend fun read(id: String): ByteArray = http.bytes(Request.Builder().url("$API/me/drive/items/$id/content"))

    override suspend fun create(
        name: String,
        content: ByteArray,
    ): CloudFile = put("$FOLDER:/$name:/content", content)

    override suspend fun createIfAbsent(
        name: String,
        content: ByteArray,
    ) {
        try {
            put("$FOLDER:/$name:/content?@microsoft.graph.conflictBehavior=fail", content)
        } catch (e: HttpException) {
            if (e.code != 409) throw e
        }
    }

    override suspend fun update(
        file: CloudFile,
        content: ByteArray,
    ): CloudFile = put("$API/me/drive/items/${file.id}/content", content)

    override suspend fun delete(id: String) {
        try {
            http.bytes(Request.Builder().url("$API/me/drive/items/$id").delete())
        } catch (e: HttpException) {
            if (e.code != 404) throw e
        }
    }

    private suspend fun put(
        url: String,
        content: ByteArray,
    ) = json(Request.Builder().url(url).put(content.toRequestBody("application/octet-stream".toMediaType()))).toFile()

    private suspend fun json(request: Request.Builder): JsonElement? = parse(http.bytes(request).decodeToString())

    private fun JsonElement?.toFile() =
        CloudFile(
            id = this["id"].string ?: throw IOException("Unexpected reply from OneDrive."),
            name = this["name"].string.orEmpty(),
            rev = this["cTag"].string.orEmpty(),
            createdAt = this["createdDateTime"].string.orEmpty(),
        )

    private companion object {
        const val API = "https://graph.microsoft.com/v1.0"
        const val FOLDER = "$API/me/drive/special/approot"
    }
}
