package com.aiagent.core.data.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.model.AiProvider
import com.aiagent.core.network.ai.OpenRouterLogin
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject

/** Connects the user's own OpenRouter account in the browser, so no API key has to be copied by hand. */
class OpenRouterAuth
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val login: OpenRouterLogin,
        private val settings: SettingsStore,
    ) {
        /** Suspends until the login is finished. [open] gets the browser page to show. */
        suspend fun connect(open: (Intent) -> Unit) {
            val verifier = random()
            val state = random()
            val code =
                LoopbackListener(path = random(), state = state).use { listener ->
                    open(browser(login.pageUrl(listener.url, challenge(verifier), state)))
                    withTimeoutOrNull(TIMEOUT_MS) { listener.awaitCode() }
                } ?: throw IOException("The login took too long. Try again.")
            val key = login.exchange(code, verifier)
            settings.putSecret(SettingsStore.apiKeyName(AiProvider.OPENROUTER), key.toByteArray())
            settings.setProvider(AiProvider.OPENROUTER)
            returnToApp()
        }

        /** Opens as a tab on top of the app where the browser supports it, so the app stays alive below it. */
        private fun browser(url: String) =
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })

        /** Closes the browser tab. Android may refuse; then the user goes back themselves, as the page says. */
        private fun returnToApp() {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }

        private fun challenge(verifier: String) = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

        private fun random() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })

        private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private companion object {
            const val TIMEOUT_MS = 10 * 60 * 1000L
        }
    }
