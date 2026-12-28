package com.aiagent.core.data.auth

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Asks Google Play services for access to the app's own Drive folder, and nothing else. */
@Singleton
class GoogleAuth
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val client get() = Identity.getAuthorizationClient(context)

        @Volatile private var token: String? = null

        /** Returns the account picker to show, or null if access was granted without one. */
        suspend fun begin(): IntentSender? {
            val request = request().setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT).build()
            val result = authorize(request)
            if (result.hasResolution()) return result.pendingIntent?.intentSender
            token = result.accessToken
            return null
        }

        fun complete(data: Intent?) {
            token =
                try {
                    client.getAuthorizationResultFromIntent(data ?: throw SignInCancelledException()).accessToken
                } catch (e: ApiException) {
                    throw e.readable()
                } ?: throw IOException("Google didn't grant access to Drive.")
        }

        suspend fun token(
            email: String?,
            refresh: Boolean,
        ): String {
            val current = token
            if (!refresh && current != null) return current
            if (email == null) throw SignInNeededException("Google Drive")
            if (current != null) client.clearToken(ClearTokenRequest.builder().setToken(current).build()).await()
            val result = authorize(request().setAccount(Account(email, "com.google")).build())
            return result.accessToken?.also { token = it } ?: throw SignInNeededException("Google Drive")
        }

        fun forget() {
            token = null
        }

        private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_APPDATA)))

        private suspend fun authorize(request: AuthorizationRequest): AuthorizationResult =
            try {
                client.authorize(request).await()
            } catch (e: ApiException) {
                throw e.readable()
            }

        private fun ApiException.readable(): IOException =
            when (statusCode) {
                CommonStatusCodes.CANCELED -> SignInCancelledException()
                CommonStatusCodes.NETWORK_ERROR -> IOException("Can't reach Google. Check your internet.")
                CommonStatusCodes.DEVELOPER_ERROR ->
                    IOException("Google sign-in isn't set up for this build yet. See SETUP.md.")
                else -> IOException("Google sign-in failed (code $statusCode). If this is a new build, see SETUP.md.")
            }

        private companion object {
            const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        }
    }
