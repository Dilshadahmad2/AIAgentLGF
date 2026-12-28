package com.aiagent.core.data.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.aiagent.core.data.MicrosoftClientId
import com.aiagent.core.datastore.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Browser sign-in with PKCE. Asks only for the app's own OneDrive folder. */
@Singleton
class MicrosoftAuth
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @MicrosoftClientId private val clientId: String,
        private val settings: SettingsStore,
    ) {
        private val mutex = Mutex()
        private val endpoints =
            AuthorizationServiceConfiguration(Uri.parse("$AUTHORITY/authorize"), Uri.parse("$AUTHORITY/token"))

        fun begin(): Intent {
            if (clientId.isBlank()) throw IOException("OneDrive isn't set up for this build yet. See SETUP.md.")
            val request =
                AuthorizationRequest
                    .Builder(endpoints, clientId, ResponseTypeValues.CODE, Uri.parse(REDIRECT))
                    .setScope(SCOPES)
                    .setPrompt("select_account")
                    .build()
            val service = AuthorizationService(context)
            return try {
                service.getAuthorizationRequestIntent(request)
            } finally {
                service.dispose()
            }
        }

        suspend fun complete(data: Intent?) {
            if (data == null) throw SignInCancelledException()
            val response = AuthorizationResponse.fromIntent(data)
            val error = AuthorizationException.fromIntent(data)
            if (response == null) throw error?.readable() ?: SignInCancelledException()
            val state = AuthState(response, error)
            withService { service ->
                suspendCancellableCoroutine { continuation ->
                    service.performTokenRequest(response.createTokenExchangeRequest()) { token, failure ->
                        state.update(token, failure)
                        if (failure == null) continuation.resume(Unit) else continuation.resumeWithException(failure.readable())
                    }
                }
            }
            save(state)
        }

        suspend fun token(refresh: Boolean): String =
            mutex.withLock {
                val stored = settings.secret(SECRET)?.decodeToString() ?: throw SignInNeededException("OneDrive")
                val state = AuthState.jsonDeserialize(stored)
                if (refresh) state.needsTokenRefresh = true
                val token =
                    withService { service ->
                        suspendCancellableCoroutine { continuation ->
                            state.performActionWithFreshTokens(service) { accessToken, _, failure ->
                                when {
                                    accessToken != null -> continuation.resume(accessToken)
                                    failure?.type == AuthorizationException.TYPE_OAUTH_TOKEN_ERROR ->
                                        continuation.resumeWithException(SignInNeededException("OneDrive"))
                                    else ->
                                        continuation.resumeWithException(
                                            failure?.readable() ?: SignInNeededException("OneDrive"),
                                        )
                                }
                            }
                        }
                    }
                if (state.jsonSerializeString() != stored) save(state)
                token
            }

        suspend fun forget() = settings.removeSecret(SECRET)

        private suspend fun save(state: AuthState) = settings.putSecret(SECRET, state.jsonSerializeString().toByteArray())

        private suspend fun <T> withService(block: suspend (AuthorizationService) -> T): T =
            withContext(Dispatchers.Main) {
                val service = AuthorizationService(context)
                try {
                    block(service)
                } finally {
                    service.dispose()
                }
            }

        private fun AuthorizationException.readable(): IOException =
            when (this) {
                AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW -> SignInCancelledException()
                AuthorizationException.GeneralErrors.NETWORK_ERROR ->
                    IOException("Can't reach Microsoft. Check your internet.")
                else -> IOException("Microsoft sign-in failed. ${errorDescription.orEmpty().lineSequence().first()}".trim())
            }

        private companion object {
            const val AUTHORITY = "https://login.microsoftonline.com/common/oauth2/v2.0"
            const val REDIRECT = "com.aiagent.app://oauth"
            const val SCOPES = "Files.ReadWrite.AppFolder User.Read offline_access"
            const val SECRET = "microsoft_auth"
        }
    }
