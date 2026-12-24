package com.nuvio.tv.livetv.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.ui.graphics.vector.ImageVector
import com.nuvio.tv.livetv.model.ChannelGroup

/** The icon before a category's name when it has no country flag, from Nuvio + IPTV's Modern Interface. */
internal fun categoryIcon(id: String, title: String): ImageVector {
    when (id) {
        ChannelGroup.FAVORITES -> return Icons.Filled.Star
        ChannelGroup.RECENT -> return Icons.Filled.History
        ChannelGroup.ALL -> return Icons.Filled.GridView
    }
    val t = title.lowercase()
    fun has(vararg words: String) = words.any { it in t }
    return when {
        has("sport", "football", "soccer", "match", "liga", "premier", "nba", "nfl", "ufc", "dazn", "bein") -> Icons.Filled.SportsSoccer
        has("movie", "cinema", "film", "vod") -> Icons.Filled.Movie
        has("news", "info", "actualit") -> Icons.Filled.Info
        has("kid", "child", "cartoon", "junior", "anime") -> Icons.Filled.ChildCare
        has("music", "musique", "mtv", "hits") -> Icons.Filled.MusicNote
        has("radio") -> Icons.Filled.Radio
        has("doc", "discovery", "nature", "history", "explor") -> Icons.Filled.Explore
        has("world", "global", "inter", "4k", "uhd", "hd") -> Icons.Filled.Public
        else -> Icons.Filled.Tv
    }
}
