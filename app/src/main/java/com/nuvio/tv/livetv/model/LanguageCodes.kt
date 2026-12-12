package com.nuvio.tv.livetv.model

/** Normalize a language string (full name, ISO 639-2/3, etc.) to ISO 639-1 when possible. */
internal fun normalizeLanguageCode(language: String?): String? {
    val normalized = language?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    if (normalized.length == 2) return normalized
    return LANGUAGE_NORMALIZATION_MAP[normalized] ?: normalized
}

private val LANGUAGE_NORMALIZATION_MAP = mapOf(
    // ISO 639-2 / 639-3
    "jpn" to "ja", "kor" to "ko", "zho" to "zh", "chi" to "zh",
    "fra" to "fr", "fre" to "fr", "deu" to "de", "ger" to "de",
    "ita" to "it", "spa" to "es", "por" to "pt", "rus" to "ru",
    "hin" to "hi", "tur" to "tr", "pol" to "pl", "nld" to "nl",
    "dut" to "nl", "swe" to "sv", "nor" to "no", "dan" to "da",
    "fin" to "fi", "tha" to "th", "ara" to "ar", "heb" to "he", "hbo" to "he", "iw" to "he",
    "ces" to "cs", "cze" to "cs", "ron" to "ro", "rum" to "ro",
    "hun" to "hu", "ukr" to "uk", "ell" to "el", "gre" to "el",
    "eng" to "en", "vie" to "vi", "ind" to "id", "msa" to "ms",
    "may" to "ms", "tam" to "ta", "tel" to "te", "ben" to "bn",
    // Full names
    "japanese" to "ja", "korean" to "ko", "chinese" to "zh",
    "mandarin" to "zh", "cantonese" to "zh", "french" to "fr",
    "german" to "de", "italian" to "it", "spanish" to "es",
    "portuguese" to "pt", "russian" to "ru", "hindi" to "hi",
    "turkish" to "tr", "polish" to "pl", "dutch" to "nl",
    "swedish" to "sv", "norwegian" to "no", "danish" to "da",
    "finnish" to "fi", "thai" to "th", "arabic" to "ar",
    "hebrew" to "he", "czech" to "cs", "romanian" to "ro",
    "hungarian" to "hu", "ukrainian" to "uk", "greek" to "el",
    "english" to "en", "vietnamese" to "vi", "indonesian" to "id",
    "malay" to "ms", "tamil" to "ta", "telugu" to "te",
    "bengali" to "bn"
)
