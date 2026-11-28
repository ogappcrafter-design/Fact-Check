package com.outbox.factcheck

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Snackbar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.screens.DetailScreen
import com.outbox.factcheck.ui.screens.HomeScreen
import com.outbox.factcheck.ui.screens.IntroScreen
import com.outbox.factcheck.ui.screens.LogScreen
import com.outbox.factcheck.ui.screens.OnboardingScreen
import com.outbox.factcheck.ui.screens.ReviewScreen
import com.outbox.factcheck.ui.screens.SettingsScreen
import com.outbox.factcheck.ui.screens.ViewerScreen
import com.outbox.factcheck.ui.theme.FC
import com.outbox.factcheck.ui.theme.FactCheckTheme

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_RECORD = "record"
        const val EXTRA_OPEN_REVIEW = "openReview"
        // Record ids are content:// URIs full of % escapes. Base64 (URL-safe) survives navigation untouched,
        // so the id that comes out is byte-for-byte the id that went in.
        fun enc(s: String): String = android.util.Base64.encodeToString(s.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        fun dec(s: String): String = runCatching { String(android.util.Base64.decode(s, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)) }.getOrDefault(s)
    }

    private val vm: MainViewModel by viewModels()
    private val pendingRecord: MutableState<String?> = mutableStateOf(null)
    private val pendingReview = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        handle(intent)
        setContent {
            FactCheckTheme {
                val nav = rememberNavController()
                val prefs by vm.prefs.collectAsStateWithLifecycle()
                val snack = remember { SnackbarHostState() }
                LaunchedEffect(Unit) { vm.toast.collect { snack.showSnackbar(it) } }

                val openRecord by pendingRecord
                val openReview by pendingReview
                val entry by nav.currentBackStackEntryAsState()
                val route = entry?.destination?.route
                LaunchedEffect(openRecord, openReview, route) {
                    if (route == null || route == "intro" || route == "onboarding") return@LaunchedEffect
                    val id = openRecord
                    if (id != null) {
                        nav.navigate("detail/${enc(id)}") { launchSingleTop = true }
                        pendingRecord.value = null; pendingReview.value = false
                    } else if (openReview) {
                        nav.navigate("review") { launchSingleTop = true }
                        pendingReview.value = false
                    }
                }

                Box(Modifier.fillMaxSize()) {
                    NavHost(
                        nav,
                        startDestination = "intro",
                        enterTransition = { fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.96f) },
                        exitTransition = { fadeOut(tween(220)) },
                        popEnterTransition = { fadeIn(tween(260)) },
                        popExitTransition = { fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.96f) }
                    ) {
                        composable("intro") {
                            IntroScreen(onDone = {
                                val target = if (prefs.onboarded) "home" else "onboarding"
                                nav.navigate(target) { popUpTo("intro") { inclusive = true } }
                            })
                        }
                        composable("onboarding") {
                            OnboardingScreen(vm, onDone = {
                                vm.finishOnboarding()
                                nav.navigate("home") { popUpTo("onboarding") { inclusive = true } }
                            })
                        }
                        composable("home") { HomeScreen(vm, nav) }
                        composable("review?tab={tab}", arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })) { e ->
                            ReviewScreen(vm, nav, e.arguments?.getInt("tab") ?: 0)
                        }
                        composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                            DetailScreen(vm, nav, dec(e.arguments?.getString("id") ?: ""))
                        }
                        composable(
                            "viewer/{id}?t={t}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("t") { type = NavType.LongType; defaultValue = 0L })
                        ) { e ->
                            ViewerScreen(vm, nav, dec(e.arguments?.getString("id") ?: ""), e.arguments?.getLong("t") ?: 0L)
                        }
                        composable(
                            "triage?tab={tab}&filter={filter}&sort={sort}",
                            arguments = listOf(
                                navArgument("tab") { type = NavType.IntType; defaultValue = 0 },
                                navArgument("filter") { type = NavType.IntType; defaultValue = 0 },
                                navArgument("sort") { type = NavType.BoolType; defaultValue = true }
                            )
                        ) { e ->
                            com.outbox.factcheck.ui.screens.TriageScreen(vm, nav, e.arguments?.getInt("tab") ?: 0, e.arguments?.getInt("filter") ?: 0, e.arguments?.getBoolean("sort") ?: true)
                        }
                        composable("log") { LogScreen(vm, nav) }
                        composable("settings") { SettingsScreen(vm, nav) }
                    }
                    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)) { d ->
                        Snackbar(d, containerColor = FC.Panel, contentColor = FC.Text)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_RECORD)?.let { pendingRecord.value = it }
        if (intent.getBooleanExtra(EXTRA_OPEN_REVIEW, false)) pendingReview.value = true
    }
}
