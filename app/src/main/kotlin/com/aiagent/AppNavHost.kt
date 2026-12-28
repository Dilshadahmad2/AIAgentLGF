package com.aiagent

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aiagent.core.data.auth.AuthRepository
import com.aiagent.feature.auth.AuthRoute
import com.aiagent.feature.chat.ChatRoute
import com.aiagent.feature.settings.SettingsRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
private object Welcome

@Serializable
private object ConnectStorage

@Serializable
private object Chat

@Serializable
private object Settings

@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        auth: AuthRepository,
    ) : ViewModel() {
        /** Null until settings have been read. */
        val signedIn: StateFlow<Boolean?> =
            auth.account.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }

@Composable
fun AppNavHost(viewModel: AppViewModel = hiltViewModel()) {
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        val ready = signedIn ?: return@Surface
        val nav = rememberNavController()
        val start = remember { if (ready) Chat else Welcome }

        NavHost(nav, startDestination = start) {
            composable<Welcome> { AuthRoute(onDone = {}, onBack = null) }
            composable<ConnectStorage> {
                AuthRoute(onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() })
            }
            composable<Chat> { ChatRoute(onOpenSettings = { nav.navigate(Settings) { launchSingleTop = true } }) }
            composable<Settings> {
                SettingsRoute(onBack = { nav.popBackStack() }, onConnectStorage = { nav.navigate(ConnectStorage) })
            }
        }

        // The account decides which side of the app is shown; this covers both sign-in and sign-out.
        LaunchedEffect(ready) {
            val onWelcome = nav.currentDestination?.hasRoute<Welcome>() == true
            if (ready == onWelcome) {
                nav.navigate(if (ready) Chat else Welcome) { popUpTo(nav.graph.id) { inclusive = true } }
            }
        }
    }
}
