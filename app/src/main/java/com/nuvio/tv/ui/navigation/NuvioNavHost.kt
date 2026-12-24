package com.nuvio.tv.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.nuvio.tv.ui.theme.NuvioMotion

/** Opens (or returns to) a menu page, keeping the other pages as they were. */
internal fun NavHostController.openMenuPage(route: String) {
    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun NuvioNavHost(
    navController: NavHostController,
    startDestination: String = Screen.LiveTv.route
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.medium)) },
        exitTransition = { fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.medium)) },
        popEnterTransition = { fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.medium)) },
        popExitTransition = { fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.medium)) }
    ) {
        composable(Screen.LiveTv.route) {
            com.nuvio.tv.livetv.ui.LiveTvGuideScreen(
                // Only these sit on top of the guide and come back to it; anywhere else counts as leaving Live TV.
                leftLiveTv = {
                    navController.currentDestination?.route !in setOf(
                        Screen.LiveTvPlayer.route, Screen.LiveTvSettings.route, Screen.Recordings.route,
                        Screen.LiveTvMultiview.route, Screen.SportsMultiview.route
                    )
                },
                onOpenFullscreen = {
                    navController.navigate(Screen.LiveTvPlayer.route) { launchSingleTop = true }
                },
                onOpenSettings = { navController.navigate(Screen.LiveTvSettings.route) },
                // Recordings opens from the guide (Back comes back to the guide).
                onOpenRecordings = { navController.navigate(Screen.Recordings.route) { launchSingleTop = true } },
                onOpenMultiview = { navController.navigate(Screen.LiveTvMultiview.route) { launchSingleTop = true } },
                onOpenSportsMultiview = { panes, channelKey ->
                    com.nuvio.tv.livetv.sports.SportsWatchLaunch.request(panes, channelKey)
                    navController.navigate(Screen.SportsMultiview.route) { launchSingleTop = true }
                },
                onReturnToSports = { navController.openMenuPage(Screen.Sports.route) },
                // Full screen, the Games list: the game you're watching on its Sports page (the
                // picture carries on in the page's window); Back there goes back to full screen.
                onOpenSportsGame = { id ->
                    com.nuvio.tv.livetv.sports.SportsLaunch.openEvent(
                        id, com.nuvio.tv.livetv.sports.SportsLaunch.Origin(com.nuvio.tv.livetv.sports.SportsLaunch.LIVE_FULLSCREEN, "Live TV")
                    )
                    navController.openMenuPage(Screen.Sports.route)
                },
                // A recording played full screen: Back goes to the screen it was picked on.
                onReturnTo = { route ->
                    if (!navController.popBackStack(route, inclusive = false)) {
                        navController.navigate(route) { launchSingleTop = true }
                    }
                }
            )
        }

        composable(Screen.Recordings.route) {
            // Recorded shows, played full screen in Live TV's own player (its seek bar, 30 s
            // skips); Back comes back here.
            com.nuvio.tv.livetv.record.RecordingsScreen(
                onPlay = { _, _, poster, recordingId, fromStart ->
                    com.nuvio.tv.livetv.record.RecordingLaunch.open(recordingId, fromStart, Screen.Recordings.route, poster)
                    navController.navigate(Screen.LiveTvPlayer.route) { launchSingleTop = true }
                },
                onOpenSettings = { navController.navigate(Screen.RecordingSettings.route) { launchSingleTop = true } },
                onLeave = null
            )
        }

        composable(Screen.RecordingSettings.route) {
            com.nuvio.tv.ui.screens.settings.RecordingSettingsScreen()
        }

        composable(Screen.Sports.route) { sportsEntry ->
            // A Sports page that isn't the one on screen (left behind by a page switch that got
            // cut short) stays drawn and working out of sight, a second copy alongside the real one,
            // until Sports is picked again. Once it's been off screen longer than a page fade, it's
            // closed (its lists, video window and timers with it).
            val currentEntry by navController.currentBackStackEntryAsState()
            val onScreen = currentEntry?.id == sportsEntry.id
            var sportsShown by remember { mutableStateOf(true) }
            LaunchedEffect(onScreen) {
                if (onScreen) sportsShown = true
                else {
                    kotlinx.coroutines.delay(1_500)
                    if (sportsShown) com.nuvio.tv.livetv.model.LiveTvLoadReport.add("Sports: an extra copy of the page was left open off screen; closed it")
                    sportsShown = false
                }
            }
            // The Sports page (scores, schedules, which of your channels show each game).
            if (sportsShown) com.nuvio.tv.livetv.ui.ModernGuideTheme { com.nuvio.tv.livetv.sports.SportsScreen(
                onOpenLive = { com.nuvio.tv.livetv.sports.openLiveTvFullscreen(navController) },
                onOpenMultiview = { channelKey ->
                    com.nuvio.tv.livetv.sports.SportsWatchLaunch.request(2, channelKey)
                    navController.navigate(Screen.SportsMultiview.route) { launchSingleTop = true }
                },
                // Back on a game opened from another page: that page again, as it was (like
                // picking it in the side menu).
                onReturnTo = { route ->
                    if (route == com.nuvio.tv.livetv.sports.SportsLaunch.LIVE_FULLSCREEN) {
                        // Opened from full screen (the Games list): back to full screen.
                        com.nuvio.tv.livetv.sports.openLiveTvFullscreen(navController)
                    } else if (route == Screen.LiveTvMultiview.route || route == Screen.SportsMultiview.route) {
                        // Multiview is still under this page: go back to it, the pages beneath stay as they were.
                        if (!navController.popBackStack(route, inclusive = false)) {
                            runCatching { navController.navigate(route) { launchSingleTop = true } }
                        }
                    } else runCatching { navController.openMenuPage(route) }
                }
            ) }
        }

        composable(Screen.LiveTvMultiview.route) {
            com.nuvio.tv.livetv.multiview.MultiviewScreen(
                onBack = { navController.popBackStack() },
                onOpenGame = { id ->
                    com.nuvio.tv.livetv.sports.SportsLaunch.openEvent(
                        id, com.nuvio.tv.livetv.sports.SportsLaunch.Origin(Screen.LiveTvMultiview.route, "Multiview")
                    )
                    navController.navigate(Screen.Sports.route) { launchSingleTop = true }
                }
            )
        }

        composable(Screen.SportsMultiview.route) {
            // Opened from the Sports hub: Back goes back to the hub. Opened from Live TV: Back
            // goes to the single screen with the focused channel.
            val fromSportsHub = remember {
                navController.previousBackStackEntry?.destination?.route == Screen.Sports.route
            }
            com.nuvio.tv.livetv.multiview.MultiviewScreen(
                onBack = { navController.popBackStack() },
                startOnSports = true,
                returnToSingle = !fromSportsHub,
                onOpenGame = { id ->
                    com.nuvio.tv.livetv.sports.SportsLaunch.openEvent(
                        id, com.nuvio.tv.livetv.sports.SportsLaunch.Origin(Screen.SportsMultiview.route, "Multiview")
                    )
                    navController.navigate(Screen.Sports.route) { launchSingleTop = true }
                },
                onSingle = {
                    // Return directly to the guide. Restoring its saved stack can resurrect a
                    // previous Multiview child that would release the incoming single player.
                    if (!navController.popBackStack(Screen.LiveTv.route, inclusive = false)) {
                        navController.navigate(Screen.LiveTv.route) {
                            popUpTo(Screen.SportsMultiview.route) { inclusive = true }
                            launchSingleTop = true
                            restoreState = false
                        }
                    }
                },
            )
        }

        composable(Screen.LiveTvPlayer.route) {
            // Full screen happens inside the guide (one video view that just grows), so this
            // route hands over to the guide in full screen.
            LaunchedEffect(Unit) {
                com.nuvio.tv.livetv.ui.LiveTvFullscreen.request()
                if (!navController.popBackStack(Screen.LiveTv.route, inclusive = false)) {
                    navController.navigate(Screen.LiveTv.route) {
                        popUpTo(Screen.LiveTvPlayer.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }

        composable(Screen.LiveTvSettings.route) {
            com.nuvio.tv.ui.screens.settings.LiveTvSettingsScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.SportsSettings.route) {
            com.nuvio.tv.ui.screens.settings.SportsSettingsScreen(
                onOpenTeams = {
                    com.nuvio.tv.livetv.sports.SportsLaunch.openPicker()
                    navController.navigate(Screen.Sports.route) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                    }
                }
            )
        }
    }
    // "Remind me" messages, shown on top of whatever screen you're on.
    com.nuvio.tv.livetv.reminders.LiveTvReminderHost(navController)
    // "Loading channels…" pill while things download.
    com.nuvio.tv.livetv.ui.LiveTvLoadingHost(navController)
    // Sports reminders and scoring alerts, on top of whatever screen you're on.
    com.nuvio.tv.livetv.sports.SportsHost(navController)
    // Pinned game scoreboards in the corner while something plays.
    com.nuvio.tv.livetv.sports.SportsPinsHost(navController)
}
