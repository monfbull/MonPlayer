package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.model.LiveChannel

private const val PORTRAIT = 2f / 3f
/** The widest frame: a wide picture fills it, losing a little at its sides, and the title keeps its room. */
private const val WIDEST = 4f / 3f

/** Each picture's width / height once seen, so its frame has the right shape straight away the next time. */
private val pictureShapes = android.util.LruCache<String, Float>(400)

/** The last show picture's shape: the best guess for one still loading, as a guide's pictures are mostly alike. */
private var lastShape: Float? = null

/** The frame's width / height: the picture's own, from a tall poster to [WIDEST]. A poster's until it is known. */
internal fun posterFrame(picture: Float?): Float = picture?.coerceIn(PORTRAIT, WIDEST) ?: PORTRAIT

/** A channel logo that is really a poster (24/7 channels often have one): it fills the frame. */
internal fun isPosterShaped(picture: Float?): Boolean = picture != null && picture <= 0.85f

/**
 * The show's picture in the Modern guide's top part and full screen's info bar, always as tall as the space there. Listings mostly come with
 * wide pictures: the frame widens to fit one, instead of shrinking it to a strip inside a tall box. With no picture
 * of the show, the channel's logo, as large as the frame allows.
 */
@Composable
internal fun GuidePoster(poster: String?, channel: LiveChannel, modifier: Modifier = Modifier) {
    var failed by remember(poster, channel.key) { mutableStateOf(emptySet<String>()) }
    fun usable(url: String?) = !url.isNullOrBlank() && url !in failed && !DeadLogos.isDead(url)
    val picture = poster?.takeIf(::usable)
    val url = picture ?: channel.logo?.takeIf(::usable) ?: channel.logoBackup?.takeIf(::usable)
    var shape by remember(url) { mutableStateOf(url?.let { pictureShapes.get(it) }) }
    val fills = picture != null || isPosterShaped(shape)
    Box(
        modifier
            .fillMaxHeight()
            .aspectRatio(if (picture != null) posterFrame(shape ?: lastShape) else PORTRAIT, matchHeightConstraintsFirst = true)
            .clip(RoundedCornerShape(ModernLook.GuideCorner))
            .background(ModernLook.Frame),
        contentAlignment = Alignment.Center
    ) {
        if (url != null) coil3.compose.AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = if (fills) ContentScale.Crop else ContentScale.Fit,
            onSuccess = { s ->
                val size = s.painter.intrinsicSize
                if (size.width > 0f && size.height > 0f) (size.width / size.height).let {
                    pictureShapes.put(url, it)
                    if (picture != null) lastShape = it
                    shape = it
                }
            },
            onError = {
                DeadLogos.failed(url, it.result.throwable)
                failed = failed + url
            },
            modifier = Modifier.fillMaxSize().padding(if (fills) 0.dp else 8.dp)
        )
    }
}
