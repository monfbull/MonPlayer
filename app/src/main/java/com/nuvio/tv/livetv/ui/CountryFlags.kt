package com.nuvio.tv.livetv.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Country flags beside category names (the Modern look), from Nuvio + IPTV's Modern Interface.
 * The pictures are HatScripts' circle-flags (MIT, see assets/flags/LICENSE-circle-flags.md).
 */

/** Two capitals that start category names without meaning a country. */
private val notCountryCodes = setOf("TV", "HD", "SD", "FM", "AM", "PM", "AI", "XX", "AR", "EN", "VIP", "PPV", "UHD", "FHD")

private val isoCodes: Set<String> by lazy { java.util.Locale.getISOCountries().toHashSet() }

/** What playlists call countries besides the plain English name ("Moroccan", "UK", "Holland"…). */
private val countryAliases: Map<String, String> = mapOf(
    "usa" to "US", "america" to "US", "american" to "US", "united states of america" to "US",
    "uk" to "GB", "britain" to "GB", "great britain" to "GB", "british" to "GB", "england" to "GB",
    "english" to "GB", "scotland" to "GB", "scottish" to "GB", "wales" to "GB", "welsh" to "GB",
    "northern ireland" to "GB",
    "turkey" to "TR", "turkiye" to "TR", "turkish" to "TR", "czech republic" to "CZ", "czechia" to "CZ",
    "czech" to "CZ", "uae" to "AE", "emirati" to "AE", "holland" to "NL", "dutch" to "NL",
    "burma" to "MM", "myanmar" to "MM", "hong kong" to "HK", "korea" to "KR", "korean" to "KR",
    "ivory coast" to "CI", "cape verde" to "CV", "palestine" to "PS", "palestinian" to "PS",
    "russia" to "RU", "russian" to "RU",
    "moroccan" to "MA", "algerian" to "DZ", "tunisian" to "TN", "egyptian" to "EG", "libyan" to "LY",
    "saudi" to "SA", "qatari" to "QA", "kuwaiti" to "KW", "lebanese" to "LB", "syrian" to "SY",
    "iraqi" to "IQ", "jordanian" to "JO", "omani" to "OM", "bahraini" to "BH", "yemeni" to "YE",
    "sudanese" to "SD", "mauritanian" to "MR", "somali" to "SO",
    "french" to "FR", "spanish" to "ES", "italian" to "IT", "german" to "DE", "portuguese" to "PT",
    "irish" to "IE", "belgian" to "BE", "swiss" to "CH", "austrian" to "AT", "greek" to "GR",
    "ukrainian" to "UA", "polish" to "PL", "romanian" to "RO", "bulgarian" to "BG", "serbian" to "RS",
    "croatian" to "HR", "albanian" to "AL", "bosnian" to "BA", "slovenian" to "SI", "slovak" to "SK",
    "hungarian" to "HU", "swedish" to "SE", "norwegian" to "NO", "danish" to "DK", "finnish" to "FI",
    "icelandic" to "IS", "lithuanian" to "LT", "latvian" to "LV", "estonian" to "EE",     "armenian" to "AM", "azerbaijani" to "AZ", "canadian" to "CA", "mexican" to "MX",
    "brazilian" to "BR", "argentine" to "AR", "argentinian" to "AR", "colombian" to "CO",
    "chilean" to "CL", "peruvian" to "PE", "venezuelan" to "VE", "cuban" to "CU", "indian" to "IN",
    "pakistani" to "PK", "bangladeshi" to "BD", "afghan" to "AF", "iranian" to "IR", "israeli" to "IL",
    "chinese" to "CN", "japanese" to "JP", "thai" to "TH", "vietnamese" to "VN", "filipino" to "PH",
    "indonesian" to "ID", "malaysian" to "MY", "nigerian" to "NG", "ghanaian" to "GH", "kenyan" to "KE",
    "ethiopian" to "ET", "senegalese" to "SN", "cameroonian" to "CM", "ivorian" to "CI",
    "south african" to "ZA", "australian" to "AU", "kosovo" to "XK"
)

/** English country names (lower case) to their two letter code, plus the aliases above. Georgia is left out: usually the US state. */
private val countryNames: Map<String, String> by lazy {
    val m = HashMap<String, String>()
    for (code in java.util.Locale.getISOCountries()) {
        val name = runCatching {
            java.util.Locale.Builder().setRegion(code).build().getDisplayCountry(java.util.Locale.ENGLISH)
        }.getOrDefault("")
        if (name.isNotBlank() && name != code && '(' !in name) m[name.lowercase()] = code
    }
    m.remove("georgia")
    m.putAll(countryAliases)
    m
}

private val notLetters = Regex("[^\\p{L}]+")
/** A code set apart after the name: "Sports | FR", "Cinema - DE". Not "NFL IN HD". */
private val codeAtEnd = Regex("[|:\\-–]\\s*(\\p{Lu}{2})\\s*$")

private fun codeOf(word: String): String? {
    if (word.length != 2 || word != word.uppercase() || word in notCountryCodes) return null
    val code = if (word == "UK") "GB" else word
    return code.takeIf { it in isoCodes }?.lowercase()
}

/** The lower-case country code (the flag's file name) for a category that names a country, or null. */
internal fun countryFlagCode(title: String): String? {
    val words = title.split(notLetters).filter { it.isNotEmpty() }.take(5)
    if (words.isEmpty()) return null
    // "US | Sports", "FR: Cinema".
    codeOf(words[0])?.let { return it }
    // "Moroccan Sports", "Sports France", "South Africa".
    val low = words.map { it.lowercase() }
    for (n in 2 downTo 1) for (i in 0..(low.size - n)) {
        countryNames[low.subList(i, i + n).joinToString(" ")]?.let { return it.lowercase() }
    }
    return codeAtEnd.find(title)?.let { codeOf(it.groupValues[1]) }
}

private val flagCodes = java.util.concurrent.ConcurrentHashMap<String, String>()

/** The flag for a category, or null. Worked out in the background once per title ("" for none), so the list never waits for it. */
@Composable
internal fun groupFlagCode(title: String): String? {
    val code by produceState(flagCodes[title], title) {
        value = flagCodes[title] ?: withContext(Dispatchers.Default) { countryFlagCode(title).orEmpty() }.also { flagCodes[title] = it }
    }
    return code?.ifEmpty { null }
}

private val flagBitmaps = android.util.LruCache<String, ImageBitmap>(80)

/** A round country flag, read once and kept. */
@Composable
internal fun CountryFlag(code: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<ImageBitmap?>(flagBitmaps.get(code), code) {
        value = flagBitmaps.get(code) ?: withContext(Dispatchers.IO) {
            runCatching { context.assets.open("flags/$code.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }?.also { flagBitmaps.put(code, it) }
    }
    val shown = bitmap
    if (shown != null) Image(shown, contentDescription = null, modifier = modifier.size(size).clip(CircleShape))
    else Spacer(modifier.size(size))
}
