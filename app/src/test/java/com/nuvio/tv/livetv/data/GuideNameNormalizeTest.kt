package com.nuvio.tv.livetv.data

import kotlin.random.Random
import kotlin.test.*

/** The quick checks in [LiveTvRepository.normalize] only skip searches that would find nothing. */
class GuideNameNormalizeTest {
    private val quality = Regex("""\b(fhd|uhd|hd|sd|4k|8k|hevc|h265|h264|1080p|720p|backup|raw|\d{2,3}\s?fps)\b""")
    private val prefix = Regex("""^[a-z]{2,3}\s*[:|]\s*""")
    private val symbols = Regex("""^[^\p{L}\p{N}\[(|]+""")
    private val brackets = Regex("""\[.*?]|\(.*?\)""")
    private val country = Regex("""(\.(com|co|net|tv))?\.[a-z]{2}$""", RegexOption.IGNORE_CASE)

    private fun full(name: String): String {
        val plain = if (name.all { it.code < 0x80 }) name else com.nuvio.tv.livetv.ui.ChannelNameSort.foldFancy(name)
        return plain.lowercase().trim().replace(symbols, "").replace(prefix, "").replace(brackets, " ")
            .replace(quality, " ").filter { it.isLetterOrDigit() }
    }

    @Test fun sameAnswerAsEverySearchInFull() {
        val parts = listOf("US", "uk", "|", ":", " ", "-", "★", "📺", "½", "[", "]", "(", ")", "HD", "FHD", "4K", "8k", "HEVC",
            "h265", "H264", "1080p", "720P", "backup", "RAW", "60fps", "60 FPS", "Sports", "ᴿᴬᵂ", "Éire", ".com", ".uk", ".tv", "9", "_", "ᴴᴰ")
        val rnd = Random(7)
        repeat(20_000) {
            val name = List(rnd.nextInt(0, 8)) { parts.random(rnd) }.joinToString("")
            assertEquals(full(name), LiveTvRepository.normalize(name), "for \"$name\"")
            assertEquals(full(name.trim().replace(country, "")), LiveTvRepository.idName(name), "id \"$name\"")
        }
    }
}
