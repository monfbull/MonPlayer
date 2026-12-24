package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.ui.LiveText

// From Nuvio + IPTV's Modern Interface (CiroHoodLove, homelessbrian), fitted to MonPlayer's cards.

/** Each team's colour glowing from its own side. The brushes are kept until the size or a colour changes. */
private fun Modifier.teamGlow(left: Color, right: Color): Modifier = drawWithCache {
    val radius = (size.width * 0.75f).coerceAtLeast(1f)
    val fromLeft = Brush.radialGradient(listOf(left.copy(alpha = 0.55f), Color.Transparent), Offset(size.width * 0.18f, size.height * 0.5f), radius)
    val fromRight = Brush.radialGradient(listOf(right.copy(alpha = 0.55f), Color.Transparent), Offset(size.width * 0.82f, size.height * 0.5f), radius)
    onDrawBehind {
        drawRect(fromLeft)
        drawRect(fromRight)
    }
}

/**
 * The two teams of a game card in the Modern look, in the place of the Classic look's two bands: a
 * logo and short name at each side and the score (or "@" / "v") between them. The rest of the card
 * (league, status, channel) is the same in both looks.
 */
@Composable
internal fun ModernMatchup(
    ev: SportsEvent,
    sport: Sport,
    sides: List<Side>,
    hideScores: Boolean,
    modifier: Modifier = Modifier,
    follows: SportsFollows? = null,
    logo: Dp = 34.dp,
    name: TextUnit = 11.sp,
    score: TextUnit = 17.sp,
    showRecords: Boolean = false
) {
    if (sides.size != 2) return
    val showScore = ev.hasScore && !hideScores
    val first = sides[0].score?.toDoubleOrNull()
    val second = sides[1].score?.toDoubleOrNull()

    @Composable
    fun words(side: Side, align: Alignment.Horizontal, modifier: Modifier) {
        Column(modifier, horizontalAlignment = align) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveText(
                    side.rankedName(side.team.abbr.ifBlank { side.team.name }), modifier = Modifier.weight(1f, fill = false),
                    color = Color.White, size = name, weight = FontWeight.ExtraBold
                )
                if (follows?.followsTeam(ev.leagueId, side.team.id) == true) LiveText(" ★", color = Color(0xFFF5C400), size = name * 0.8f)
                if (side.onOffense && ev.state == GameState.LIVE && !hideScores) OffensiveMarker(sport, side, name * 0.8f)
            }
            if (showRecords) side.record?.takeIf { it.isNotBlank() }?.let {
                LiveText(it, color = Color.White.copy(alpha = 0.7f), size = name * 0.75f, weight = FontWeight.SemiBold)
            }
        }
    }

    Row(
        modifier.teamGlow(bandColor(teamColor(sides[0].team)), bandColor(teamColor(sides[1].team))).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TeamLogo(sides[0].team, logo)
        Spacer(Modifier.width(6.dp))
        // The score gets the room it needs; a long name is the one cut short.
        words(sides[0], Alignment.Start, Modifier.weight(1f))
        if (showScore) {
            ScoreLabel(ev.id, sides[0].score.orEmpty(), dim = first != null && second != null && first < second, size = score, teamId = sides[0].team.id)
            LiveText("–", color = SportsLook.Dim, size = score * 0.8f, weight = FontWeight.Black)
            ScoreLabel(ev.id, sides[1].score.orEmpty(), dim = first != null && second != null && second < first, size = score, teamId = sides[1].team.id)
        } else LiveText(
            if (sport.homeFirst) "v" else "@", modifier = Modifier.padding(horizontal = 6.dp),
            color = SportsLook.Dim, size = score * 0.8f, weight = FontWeight.Black
        )
        words(sides[1], Alignment.End, Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
        TeamLogo(sides[1].team, logo)
    }
}
