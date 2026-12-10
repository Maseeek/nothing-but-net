package com.nothingbutnet.live

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nothingbutnet.live.ui.auth.AuthScreen
import com.nothingbutnet.live.ui.components.EmberBackdrop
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
        setContent {
            NbnTheme {
                // One background for every page, as on the website, so it does not jump between them.
                val nav = rememberNavController()
                val route = nav.currentBackStackEntryAsState().value?.destination?.route
                Box(Modifier.fillMaxSize()) {
                    // Still behind the camera page, where the engine needs the phone's attention.
                    EmberBackdrop(moving = route?.startsWith("live") != true)
                    Navigation(nav)
                }
            }
        }
    }
}

private typealias Scope = AnimatedContentTransitionScope<NavBackStackEntry>

// Forward pages come in from the right and back pages from the left, a short way, while fading.
private val forwardIn: Scope.() -> EnterTransition = {
    fadeIn(tween(220, easing = EaseOut)) + slideInHorizontally(tween(340, easing = EaseOut)) { it / 10 }
}
private val forwardOut: Scope.() -> ExitTransition = { fadeOut(tween(140, easing = EaseOut)) }
private val backIn: Scope.() -> EnterTransition = {
    fadeIn(tween(220, easing = EaseOut)) + slideInHorizontally(tween(340, easing = EaseOut)) { -it / 10 }
}
private val backOut: Scope.() -> ExitTransition = {
    fadeOut(tween(140, easing = EaseOut)) + slideOutHorizontally(tween(220, easing = EaseOut)) { it / 10 }
}

@Composable
private fun Navigation(nav: NavHostController) {
    NavHost(
        nav,
        startDestination = "home",
        enterTransition = forwardIn,
        exitTransition = forwardOut,
        popEnterTransition = backIn,
        popExitTransition = backOut,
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
            // The camera page fades: sliding a live picture sideways looks broken.
            enterTransition = { fadeIn(tween(200, easing = EaseOut)) },
            popExitTransition = { fadeOut(tween(160, easing = EaseOut)) },
            exitTransition = { fadeOut(tween(160, easing = EaseOut)) },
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
