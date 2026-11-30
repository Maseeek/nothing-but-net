package com.nothingbutnet.live

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nothingbutnet.live.ui.auth.AuthScreen
import com.nothingbutnet.live.ui.home.HomeScreen
import com.nothingbutnet.live.ui.live.LiveScreen
import com.nothingbutnet.live.ui.session.SessionScreen
import com.nothingbutnet.live.ui.settings.SettingsScreen
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.NbnTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent { NbnTheme { Navigation(rememberNavController()) } }
    }
}

@Composable
private fun Navigation(nav: NavHostController) {
    NavHost(
        nav,
        startDestination = "home",
        enterTransition = { fadeIn(tween(160, easing = EaseOut)) },
        exitTransition = { fadeOut(tween(100, easing = EaseOut)) },
    ) {
        composable("home") {
            HomeScreen(
                onStart = { nav.open("live") },
                onClip = { nav.open("live?clip=${Uri.encode(it)}") },
                onSession = { nav.open("session/$it") },
                onSettings = { nav.open("settings") },
            )
        }
        composable(
            "live?clip={clip}",
            arguments = listOf(navArgument("clip") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) {
            LiveScreen(
                onClose = { nav.popBackStack("home", false) },
                onFinished = { id -> nav.navigate("session/$id") { popUpTo("home") } },
            )
        }
        composable("session/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            SessionScreen(onBack = { nav.popBackStack("home", false) })
        }
        composable("settings") {
            SettingsScreen(onBack = { nav.popBackStack("home", false) }, onSignIn = { nav.open("sign-in") })
        }
        composable("sign-in") { AuthScreen(onBack = { nav.popBackStack() }) }
    }
}

/** A double tap must not open the same screen twice. */
private fun NavHostController.open(route: String) = navigate(route) { launchSingleTop = true }
