package com.nuvio.tv.ui.navigation

/** MonPlayer's pages. */
sealed class Screen(val route: String) {
    data object LiveTv : Screen("live_tv")
    data object LiveTvPlayer : Screen("live_tv_player")
    data object LiveTvMultiview : Screen("live_tv_multiview")
    data object SportsMultiview : Screen("sports_multiview")
    data object LiveTvSettings : Screen("live_tv_settings")
    data object SportsSettings : Screen("sports_settings")
    /** Recorded shows. */
    data object Recordings : Screen("recordings")
    /** Recordings settings on their own, from the gear on Recordings. */
    data object RecordingSettings : Screen("recording_settings")
    /** Scores, schedules and where to watch. */
    data object Sports : Screen("sports")
}
