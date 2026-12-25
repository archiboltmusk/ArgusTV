package app.argus.tv.data

import java.text.Normalizer
import java.util.Locale

/**
 * Hard-locked family-safe content filter ported from Argus Mac (`adult-filter.ts`).
 * Always active with zero unlock toggle so no adult addons, titles, searches, or streams
 * can ever appear on the family projector.
 */
object AdultContentFilter {
    private val SUBSTRING_TERMS = arrayOf(
        "porn", "pornhub", "pornography", "porno", "porntv", "xhamster", "xnxx",
        "xvideos", "redtube", "youporn", "spankbang", "brazzers", "naughtyamerica",
        "bangbros", "realitykings", "evilangel", "digitalplayground", "fakehub",
        "playboy", "penthouse", "hustler", "rule34", "rule35", "hentai", "ahegao",
        "doujin", "doujinshi", "ecchi", "futanari", "futa", "yiff", "lewd", "smut",
        "fapping", "milf", "gilf", "dilf", "shemale", "ladyboy", "tranny", "femdom",
        "dominatrix", "bondage", "bdsm", "fetish", "fetlife", "kink", "kinky",
        "raunchy", "vulgar", "obscene", "softcore", "hardcore", "uncensored",
        "explicit", "chaturbate", "myfreecams", "stripchat", "bongacams", "livejasmin",
        "camsoda", "flirt4free", "camgirl", "camgirls", "camboy", "camboys", "camshow",
        "camshows", "webcamshow", "webcamshows", "onlyfans", "fansly", "manyvids",
        "clips4sale", "iwantclips", "modelhub", "incall", "outcall", "blowjob",
        "handjob", "footjob", "cumshot", "creampie", "cumming", "ejaculation",
        "ejaculate", "stripper", "stripping", "striptease", "lapdance", "lustful",
        "horny", "javhd", "boobs", "boobies", "titties", "nipples", "asshole",
        "buttplug", "dildo", "vibrator", "deepthroat", "gangbang", "threesome",
        "foursome", "orgy", "orgies", "rimjob", "watersports", "incest", "stepmom",
        "stepsis", "stepbro", "barelylegal", "teenporn", "milfporn", "amateurporn"
    )

    private val WORD_TERMS = listOf(
        "xxx", "nsfw", "sex", "sexy", "sexual", "erotic", "erotica", "nude", "nudes",
        "nudity", "naked", "topless", "anal", "anus", "tit", "tits", "boob", "cum",
        "cums", "jizz", "fuck", "fucker", "fucking", "fucked", "pussy", "pussies",
        "vagina", "vulva", "clit", "clitoris", "dick", "cock", "cocks", "penis",
        "fap", "wank", "jerkoff", "edging", "jav", "escort", "escorts", "slut",
        "sluts", "whore", "whores"
    )

    private val WORD_TERMS_RX = Regex(
        """(?:^| )(?:${WORD_TERMS.joinToString("|")})(?:$| )""",
        RegexOption.IGNORE_CASE
    )

    private val ADULT_GENRES = setOf("hentai", "erotica", "adult", "porn", "xxx", "ecchi")
    private val NON_ALPHA_RX = Regex("[^a-z]+")
    private val NON_ALNUM_RX = Regex("[^a-z0-9]+")
    private val COMBINING_RX = Regex("\\p{InCombiningDiacriticalMarks}+")

    private fun mapLeet(input: String): String {
        val lower = Normalizer.normalize(input, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
        val noMarks = COMBINING_RX.replace(lower, "")
        val sb = StringBuilder(noMarks.length)
        for (c in noMarks) {
            sb.append(
                when (c) {
                    '0' -> 'o'
                    '1' -> 'i'
                    '3' -> 'e'
                    '4' -> 'a'
                    '5' -> 's'
                    '7' -> 't'
                    '8' -> 'b'
                    '@' -> 'a'
                    '$' -> 's'
                    '!' -> 'i'
                    else -> c
                }
            )
        }
        return sb.toString()
    }

    fun isAdultText(vararg fields: String?): Boolean {
        val normalized = buildString {
            for (f in fields) {
                if (f.isNullOrBlank()) continue
                append(NON_ALPHA_RX.replace(mapLeet(f), ""))
                append(' ')
            }
        }
        if (normalized.isNotBlank()) {
            for (term in SUBSTRING_TERMS) {
                if (normalized.contains(term)) return true
            }
        }
        val tokens = buildString {
            for (f in fields) {
                if (f.isNullOrBlank()) continue
                append(' ')
                append(NON_ALNUM_RX.replace(mapLeet(f), " ").trim())
                append(' ')
            }
        }
        return tokens.isNotBlank() && WORD_TERMS_RX.containsMatchIn(tokens)
    }

    fun isAdultGenreList(genres: Collection<String>): Boolean =
        genres.any { it.trim().lowercase(Locale.ROOT) in ADULT_GENRES }

    fun isAdultMedia(name: String?, description: String? = null, genres: Collection<String> = emptyList()): Boolean =
        isAdultGenreList(genres) || isAdultText(name, description)
}
