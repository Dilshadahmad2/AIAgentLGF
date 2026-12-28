package com.aiagent.core.data.sync

import com.aiagent.core.network.cloud.CloudStore
import com.aiagent.core.security.AesGcm
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/** The chat key as kept in the user's cloud folder. Anyone who can open that folder can read the chats. */
internal object VaultFile {
    const val NAME = "vault.json"

    @Serializable
    private data class Content(
        val version: Int = 1,
        val key: String,
    )

    fun encode(key: ByteArray): ByteArray =
        Json.encodeToString(Content(key = Base64.getEncoder().encodeToString(key))).toByteArray()

    private fun decode(bytes: ByteArray): ByteArray =
        Base64.getDecoder().decode(Json.decodeFromString<Content>(bytes.decodeToString()).key)

    /** Returns this account's key, creating it on the first device. */
    suspend fun loadOrCreate(store: CloudStore): ByteArray {
        if (store.list().none { it.name == NAME }) store.create(NAME, encode(AesGcm.newKey()))
        // Read back: if two devices raced, both settle on the older file.
        val file = store.list().filter { it.name == NAME }.minWith(compareBy({ it.createdAt }, { it.id }))
        return decode(store.read(file.id))
    }
}
