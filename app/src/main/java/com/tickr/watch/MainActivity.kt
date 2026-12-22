package com.tickr.watch

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.tickr.watch.ui.GrantEditScreen
import com.tickr.watch.ui.GrantsScreen
import com.tickr.watch.ui.HomeScreen
import com.tickr.watch.ui.HomeViewModel
import com.tickr.watch.ui.InstrumentEditScreen
import com.tickr.watch.ui.InstrumentsScreen
import com.tickr.watch.ui.SettingsScreen
import com.tickr.watch.ui.SettingsViewModel
import com.tickr.watch.ui.theme.TickrTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val graph = (application as TickrApplication).graph

        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
                HomeViewModel::class.java ->
                    HomeViewModel(graph.config, graph.quotes, graph.ltrp) as T
                SettingsViewModel::class.java -> SettingsViewModel(graph.config) as T
                else -> throw IllegalArgumentException("Unknown ViewModel: $modelClass")
            }
        }
        val homeViewModel = ViewModelProvider(this, factory)[HomeViewModel::class.java]
        val settingsViewModel = ViewModelProvider(this, factory)[SettingsViewModel::class.java]

        setContent {
            TickrTheme {
                val nav = rememberSwipeDismissableNavController()
                val state by homeViewModel.state.collectAsStateWithLifecycle()
                val instruments by settingsViewModel.instruments.collectAsStateWithLifecycle()
                val grants by settingsViewModel.grants.collectAsStateWithLifecycle()

                // Auto-refresh only while the activity is in the foreground.
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> homeViewModel.onForeground()
                            Lifecycle.Event.ON_STOP -> homeViewModel.onBackground()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                SwipeDismissableNavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            state = state,
                            onRefresh = homeViewModel::refresh,
                            onSettings = { nav.navigate("settings") },
                        )
                    }

                    composable("settings") {
                        SettingsScreen(
                            instrumentCount = instruments.size,
                            grantCount = grants.size,
                            onInstruments = { nav.navigate("instruments") },
                            onGrants = { nav.navigate("grants") },
                            onBack = { nav.popBackStack() },
                        )
                    }

                    composable("instruments") {
                        InstrumentsScreen(
                            instruments = instruments,
                            onAdd = { nav.navigate("instrument/new") },
                            onEdit = { symbol ->
                                nav.navigate("instrument/${Uri.encode(symbol)}")
                            },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable("instrument/new") {
                        InstrumentEditScreen(
                            symbolArg = null,
                            instruments = instruments,
                            viewModel = settingsViewModel,
                            onDone = { nav.popBackStack() },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable(
                        route = "instrument/{symbol}",
                        arguments = listOf(navArgument("symbol") { type = NavType.StringType }),
                    ) { entry ->
                        InstrumentEditScreen(
                            symbolArg = entry.arguments?.getString("symbol")?.let(Uri::decode),
                            instruments = instruments,
                            viewModel = settingsViewModel,
                            onDone = { nav.popBackStack() },
                            onBack = { nav.popBackStack() },
                        )
                    }

                    composable("grants") {
                        GrantsScreen(
                            grants = grants,
                            onAdd = { nav.navigate("grant/new") },
                            onEdit = { year -> nav.navigate("grant/$year") },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable("grant/new") {
                        GrantEditScreen(
                            yearArg = null,
                            grants = grants,
                            viewModel = settingsViewModel,
                            onDone = { nav.popBackStack() },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable(
                        route = "grant/{year}",
                        arguments = listOf(navArgument("year") { type = NavType.IntType }),
                    ) { entry ->
                        GrantEditScreen(
                            yearArg = entry.arguments?.getInt("year"),
                            grants = grants,
                            viewModel = settingsViewModel,
                            onDone = { nav.popBackStack() },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}
