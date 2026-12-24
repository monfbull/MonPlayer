package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.ui.theme.LocalNuvioColors
import com.nuvio.tv.ui.theme.NuvioColorScheme
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * The Modern look (Settings › Live TV › Look), from Nuvio + IPTV's Modern Interface
 * (CiroHoodLove, homelessbrian): flat black,
 * plain greys, no glow. The theme still supplies the highlight and accent colours. Only colours and
 * shapes change: the pages, buttons and remote work the same in both looks.
 */
internal object ModernLook {
    /** Copied from the saved settings by the Live TV and Sports view models. */
    var on by mutableStateOf(true)

    val Background = Color(0xFF000000)
    val Panel = Color(0xFF111216)
    val Card = Color(0xFF181A20)
    /** The row that is picked or playing. */
    val CardRaised = Color(0xFF2A2D35)
    val Divider = Color(0xFF26282F)
    val Field = Color(0xFF1B1D23)
    val LiveRed = Color(0xFFFF5A5F)
    /** The guide's shows, categories and channels. */
    val GuideCell = Color(0xFF242424)
    /** The channel of the row you're on. */
    val GuideRowOn = Color(0xFF363636)
    val Frame = Color(0xFF2D2D2D)
    val Star = Color(0xFFF5B041)
    val GuideCorner = 12.dp
    /** Between two shows, side by side, and between two rows. */
    val ShowGap = 3.dp
    /** Laid over the part of a show that has aired. */
    val Elapsed = Color(0x14FFFFFF)
    /** The thin line under the times. */
    val RulerLine = Color(0xFF383838)
    /** The width of the red line at the current time. */
    val NowLine = 1.dp
    /** See-through, so the titles behind the line stay readable. */
    val NowLineColor = LiveRed.copy(alpha = 0.5f)
    val TextSecondary = Color(0xFFB3B3B3)
    val TextTertiary = Color(0xFF808080)
    val TextFaint = Color(0xFF6A6D75)
}

/** The Modern look's greys for everything inside that reads NuvioTheme.colors; the Classic look is left as it is. */
@Composable
internal fun ModernGuideTheme(content: @Composable () -> Unit) {
    val current = NuvioTheme.colors
    val palette = NuvioTheme.palette
    val modern = remember(palette) {
        NuvioColorScheme(
            palette.copy(
                background = ModernLook.Background,
                backgroundElevated = ModernLook.Panel,
                backgroundCard = ModernLook.Card,
                surface = ModernLook.Panel,
                surfaceVariant = ModernLook.CardRaised,
                panel = ModernLook.Panel,
                field = ModernLook.Field,
                menu = ModernLook.Panel,
                modal = ModernLook.Panel
            )
        )
    }
    // Always one provider, so changing the look recolours the page instead of building it again.
    CompositionLocalProvider(LocalNuvioColors provides if (ModernLook.on) modern else current) { content() }
}

/** The small red LIVE tag on the channel that is playing. */
@Composable
internal fun ModernLiveTag(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(5.dp)).background(ModernLook.LiveRed).padding(horizontal = 5.dp, vertical = 1.dp)) {
        LiveText("LIVE", color = Color.White, size = 9.sp, weight = FontWeight.Black)
    }
}

/** On now, or the category on screen: tinted a little with the theme's accent. */
@Composable
internal fun modernTintedCell(): Color = lerp(Color(0xFF0D0D0D), NuvioTheme.colors.Secondary, 0.14f)

/** A show or category in the Modern guide: [idle], or the highlight's lighter grey and ring. */
@Composable
internal fun modernGuideCell(focused: Boolean, idle: Color, idleText: Color): LiveCellColors =
    if (focused) LiveCellColors(lerp(Color(0xFF3C3C3C), NuvioTheme.colors.Secondary, 0.10f), NuvioTheme.colors.FocusRing, NuvioTheme.colors.TextPrimary)
    else LiveCellColors(idle, Color.Transparent, idleText)

/** The short accent bar inside the highlight's left edge. */
internal fun Modifier.modernFocusBar(color: Color): Modifier = drawBehind {
    drawRoundRect(color, Offset(4.dp.toPx(), size.height * 0.25f), Size(3.dp.toPx(), size.height * 0.5f), CornerRadius(1.5.dp.toPx()))
}

/** What has aired of the show on now: a little lighter, up to the now line ([fraction] of the show's time, gaps included). */
internal fun Modifier.modernElapsed(fraction: Float): Modifier = drawBehind {
    val gap = ModernLook.ShowGap.toPx()
    drawRect(ModernLook.Elapsed, size = Size(((size.width + gap) * fraction - gap / 2f).coerceIn(0f, size.width), size.height))
}

/** The thin line along the bottom of the row of times. */
internal fun Modifier.modernRulerLine(): Modifier = drawBehind {
    val line = 1.dp.toPx()
    drawRect(ModernLook.RulerLine, Offset(0f, size.height - line), Size(size.width, line))
}
