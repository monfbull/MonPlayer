package com.nuvio.tv

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.metrics.performance.JankStats
import androidx.metrics.performance.PerformanceMetricsState
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.NuvioScrollDefaults
import com.nuvio.tv.ui.navigation.NuvioNavHost
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.openMenuPage
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.launch

val LocalSidebarExpanded = compositionLocalOf { false }

/** Opens the side menu from a screen (used by Live TV's and Sports' Back). */
val LocalOpenSidebar = compositionLocalOf<() -> Unit> { {} }
val LocalContentFocusRequester = compositionLocalOf { FocusRequester.Default }

private const val MAX_SUPPORTED_FONT_SCALE = 1.15f

private data class MenuEntry(val route: String, val label: String, val icon: ImageVector, val page: Boolean)

/** The pages the side menu switches between (Back on them opens the menu). */
private val MENU = listOf(
    MenuEntry(Screen.LiveTv.route, "Live TV", Icons.Filled.LiveTv, page = true),
    MenuEntry(Screen.Sports.route, "Sports", Icons.Filled.SportsScore, page = true),
    MenuEntry(Screen.Recordings.route, "Recordings", Icons.Filled.FiberManualRecord, page = true),
    MenuEntry(Screen.LiveTvSettings.route, "Live TV settings", Icons.Filled.Settings, page = false),
    MenuEntry(Screen.SportsSettings.route, "Sports settings", Icons.Filled.Tune, page = false)
)
private val MENU_PAGES = MENU.filter { it.page }.map { it.route }.toSet()
/** Everywhere the menu can be opened with Left (Back opens it on [MENU_PAGES] only; on a settings page Back goes back). */
private val MENU_ROUTES = MENU.map { it.route }.toSet()

@AndroidEntryPoint
open class MainActivity : ComponentActivity(), com.nuvio.tv.remote.RemoteInputOwner {

    @Inject
    lateinit var remoteControlStore: com.nuvio.tv.remote.RemoteControlStore

    override val remoteInputRouter by lazy {
        com.nuvio.tv.remote.RemoteInputRouter(
            configuration = { remoteControlStore.state.value.configuration },
            // Replay bypasses our override, so an unchanged half of a custom gesture cannot loop.
            replay = { super.dispatchKeyEvent(it) }
        )
    }

    @Inject
    lateinit var liveTvRecordingScheduler: com.nuvio.tv.livetv.record.LiveTvRecordingScheduler

    // Set up with the app, so the Live TV player's settings and callbacks are in place whatever
    // screen starts a channel (the guide, Sports…).
    @Inject
    lateinit var liveTvPlayerHooks: com.nuvio.tv.livetv.player.LiveTvPlayerHooks

    private lateinit var jankStats: JankStats

    // The side menu is driven from the Activity's key handling (not Compose focus), so the page
    // underneath keeps its highlight and nothing has to be handed back when the menu closes.
    private val menuOpen = mutableStateOf(false)
    private val menuIndex = mutableIntStateOf(0)
    private var menuPick: ((MenuEntry) -> Unit)? = null
    private var menuOpenRequest: (() -> Unit)? = null
    private var menuSelectDown = false
    private var menuSwallowUp = 0

    override fun attachBaseContext(newBase: Context) {
        val tag = LocaleCache.localeTag.takeIf { it != LocaleCache.UNSET }
        if (!tag.isNullOrEmpty()) {
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    @OptIn(ExperimentalFoundationApi::class, ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // A fresh open of the app (not a rebuild of the same screen), so "Start in Full Screen"
        // runs again even if Android kept the app running in the background.
        if (savedInstanceState == null) com.nuvio.tv.livetv.ui.LiveTvAppOpens.count++
        // Start reading the saved channel list and guide as the app opens.
        lifecycleScope.launch { runCatching { com.nuvio.tv.livetv.startup.LiveTvPreload.start(this@MainActivity) } }
        // Scheduled recordings (sets their alarms; series look for new airings).
        runCatching { liveTvRecordingScheduler.start() }
        window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))

        setContent {
            NuvioTheme {
                val systemDensity = LocalDensity.current
                val clampedFontScaleDensity = remember(systemDensity) {
                    Density(
                        density = systemDensity.density,
                        fontScale = systemDensity.fontScale.coerceAtMost(MAX_SUPPORTED_FONT_SCALE)
                    )
                }
                CompositionLocalProvider(
                    LocalDensity provides clampedFontScaleDensity,
                    LocalBringIntoViewSpec provides NuvioScrollDefaults.smoothScrollSpec
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RectangleShape,
                        colors = SurfaceDefaults.colors(containerColor = NuvioTheme.colors.Background)
                    ) {
                        AppShell()
                    }
                }
            }
        }

        jankStats = JankStats.createAndTrack(window) { frameData ->
            // Counted per screen for the start-up report (Live TV says guide or full screen).
            val states = frameData.states
            val screen = states.firstOrNull { it.key == "LiveTv" }?.value
                ?: states.firstOrNull { it.key == "Screen" }?.value
            com.nuvio.tv.livetv.model.LiveSmoothness.frame(screen, frameData.isJank)
            if (frameData.isJank && BuildConfig.IS_DEBUG_BUILD) {
                Log.w(
                    "JankStats",
                    "JANK: ${frameData.frameDurationUiNanos / 1_000_000}ms | states: ${frameData.states}"
                )
            }
        }
    }

    @Composable
    private fun AppShell() {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route

        val view = LocalView.current
        LaunchedEffect(currentRoute) {
            val holder = PerformanceMetricsState.getHolderForHierarchy(view)
            if (currentRoute != null) holder.state?.putState("Screen", currentRoute)
        }

        // Full screen happens inside the Live TV page, so the menu has to step aside for it.
        val liveTvFullscreen by com.nuvio.tv.livetv.ui.LiveTvFullscreen.active.collectAsState()
        val menuAllowed = currentRoute in MENU_PAGES && !liveTvFullscreen &&
            !com.nuvio.tv.livetv.ui.LiveTvFullscreen.pending
        val menuReachable = menuAllowed || currentRoute in MENU_ROUTES
        val menuAllowedNow by rememberUpdatedState(menuReachable)
        val routeNow by rememberUpdatedState(currentRoute)
        LaunchedEffect(currentRoute, menuReachable) { if (!menuReachable) menuOpen.value = false }

        val openMenu = remember {
            {
                if (menuAllowedNow && !menuOpen.value) {
                    menuIndex.intValue = MENU.indexOfFirst { it.route == routeNow }.coerceAtLeast(0)
                    menuSelectDown = false
                    menuOpen.value = true
                }
            }
        }
        LaunchedEffect(navController) {
            menuOpenRequest = openMenu
            menuPick = { entry ->
                menuOpen.value = false
                if (entry.route != routeNow) {
                    // Leaving a settings page for somewhere else: close it first. Left on the stack, it
                    // was saved with the page under it and came back on top the next time that page opened.
                    if (routeNow !in MENU_PAGES && routeNow in MENU_ROUTES) navController.popBackStack()
                    if (entry.page) navController.openMenuPage(entry.route)
                    else navController.navigate(entry.route) { launchSingleTop = true }
                }
            }
        }

        // Back on a menu page that didn't handle it itself: the menu. Back in the menu: leave the app.
        BackHandler(enabled = menuAllowed && !menuOpen.value) { openMenu() }
        // The menu opened with Left on a settings page: Back just closes it.
        BackHandler(enabled = !menuAllowed && menuOpen.value) { menuOpen.value = false }
        BackHandler(enabled = menuAllowed && menuOpen.value) {
            if (longPressBackHeld.value) return@BackHandler
            finishAffinity()
            finishAndRemoveTask()
        }

        val contentFocusRequester = remember { FocusRequester() }
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalSidebarExpanded provides menuOpen.value,
                LocalContentFocusRequester provides contentFocusRequester,
                LocalOpenSidebar provides openMenu
            ) {
                NuvioNavHost(navController = navController, startDestination = remember { startRoute() })
            }
            if (menuOpen.value) SideMenu(selectedRoute = currentRoute, highlighted = menuIndex.intValue)
        }
    }

    /** "Open the App On" (Live TV settings): Sports when chosen, otherwise the guide. */
    private fun startRoute(): String =
        if (com.nuvio.tv.livetv.startup.StartPage.cachedRoute(this) == Screen.Sports.route) Screen.Sports.route
        else Screen.LiveTv.route

    @Composable
    private fun SideMenu(selectedRoute: String?, highlighted: Int) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(260.dp)
                    .background(NuvioTheme.colors.Background)
                    .padding(horizontal = 14.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "MonPlayer",
                    color = NuvioTheme.colors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 12.dp, bottom = 14.dp)
                )
                MENU.forEachIndexed { i, entry ->
                    if (i > 0 && entry.page != MENU[i - 1].page) Spacer(modifier = Modifier.height(14.dp))
                    val focused = i == highlighted
                    val selected = entry.route == selectedRoute
                    val shape = RoundedCornerShape(10.dp)
                    val color = when {
                        focused -> NuvioTheme.colors.TextPrimary
                        selected -> NuvioTheme.colors.Secondary
                        else -> NuvioTheme.colors.TextSecondary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(if (focused) NuvioTheme.colors.FocusBackground else Color.Transparent, shape)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = entry.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = entry.label,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }

    /** Keys while the side menu is open. Back is left to the menu's BackHandler. */
    private fun menuKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) menuIndex.intValue = (menuIndex.intValue - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) menuIndex.intValue = (menuIndex.intValue + 1).coerceAtMost(MENU.lastIndex)
            KeyEvent.KEYCODE_DPAD_LEFT -> Unit
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) {
                // Closes the menu; the page never sees this press's release.
                menuSwallowUp = event.keyCode
                menuOpen.value = false
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (down) menuSelectDown = true
                else if (menuSelectDown) {
                    menuSelectDown = false
                    MENU.getOrNull(menuIndex.intValue)?.let { menuPick?.invoke(it) }
                }
            }
            else -> return false
        }
        return true
    }

    override fun onResume() {
        super.onResume()
        if (::jankStats.isInitialized) jankStats.isTrackingEnabled = true
    }

    override fun onPause() {
        remoteInputRouter.cancelPending()
        super.onPause()
        if (::jankStats.isInitialized) jankStats.isTrackingEnabled = false
    }

    // Tracks whether a long-press Back sequence is in progress. When true, all Back
    // key events are consumed at the Activity level so that repeated DOWN events from a
    // held Back key don't cascade through Compose BackHandlers (e.g. opening the menu
    // and then immediately exiting the app).
    val longPressBackHeld = mutableStateOf(false)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (longPressBackHeld.value) {
                if (event.action == KeyEvent.ACTION_UP) longPressBackHeld.value = false
                return true
            }
        }
        if (menuSwallowUp != 0 && event.keyCode == menuSwallowUp && event.action == KeyEvent.ACTION_UP) {
            menuSwallowUp = 0
            return true
        }
        if (menuOpen.value && menuKey(event)) return true
        if (remoteInputRouter.dispatch(event)) return true
        val handled = super.dispatchKeyEvent(event)
        // Left with nothing further left to move to: the menu (a fresh press only, so holding Left
        // to run back along a row stops at the edge).
        if (!handled && event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && event.action == KeyEvent.ACTION_DOWN &&
            event.repeatCount == 0 && !menuOpen.value) {
            menuOpenRequest?.invoke()
            if (menuOpen.value) return true
        }
        return handled
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) remoteInputRouter.cancelPending()
        super.onWindowFocusChanged(hasFocus)
    }

    override fun onDestroy() {
        remoteInputRouter.close()
        super.onDestroy()
    }
}

object LocaleCache {
    const val UNSET = "__UNSET__"

    @Volatile
    var localeTag: String = UNSET
}
