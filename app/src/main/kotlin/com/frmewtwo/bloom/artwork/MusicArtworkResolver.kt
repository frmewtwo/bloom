package com.frmewtwo.bloom.artwork

import com.frmewtwo.bloom.discord.PresenceValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URLEncoder
import java.text.Normalizer

@Serializable
data class ItunesSearchResponse(
    val results: List<ItunesTrack> = emptyList(),
)

@Serializable
data class ItunesTrack(
    val trackName: String = "",
    val artistName: String = "",
    val artworkUrl100: String = "",
)

@Serializable
data class DeezerSearchResponse(
    val data: List<DeezerTrack> = emptyList(),
)

@Serializable
data class DeezerTrack(
    val title: String = "",
    val artist: DeezerArtist = DeezerArtist(),
    val album: DeezerAlbum = DeezerAlbum(),
)

@Serializable
data class DeezerArtist(
    val name: String = "",
)

@Serializable
data class DeezerAlbum(
    val cover_xl: String? = null,
    val cover_big: String? = null,
)

/**
 * Pure Kotlin normalizer + iTunes/Deezer artwork parser + YouTube stale-thumbnail state guard.
 */
object MusicArtworkResolver {
    private val json = Json { ignoreUnknownKeys = true }

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PAREN_NOISE_REGEX = Regex(
        "\\s*[\\[(][^\\])]*(official|video|audio|lyrics?|lyric|mv|hd|4k|remaster|visualizer|explicit|clean|feat\\.?|ft\\.?|live|topic|vevo)[^\\])]*[])]",
        RegexOption.IGNORE_CASE,
    )
    private val FEAT_INLINE_REGEX = Regex("\\s+(feat\\.?|ft\\.?)\\s+.*$", RegexOption.IGNORE_CASE)
    private val TOPIC_SUFFIX_REGEX = Regex("\\s*-\\s*topic$", RegexOption.IGNORE_CASE)
    private val VEVO_SUFFIX_REGEX = Regex("vevo$", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val SIZE_SEGMENT_REGEX = Regex("\\d+x\\d+bb(\\.[a-zA-Z0-9]+)?")

    fun normalizePart(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        return decomposed
            .replace(DIACRITICS_REGEX, "")
            .replace(PAREN_NOISE_REGEX, " ")
            .replace(FEAT_INLINE_REGEX, "")
            .replace(TOPIC_SUFFIX_REGEX, "")
            .replace(VEVO_SUFFIX_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .lowercase()
    }

    fun cacheKey(title: String, artist: String): String =
        "t:${normalizePart(title)}|${normalizePart(artist)}"

    fun buildQueryTerm(title: String, artist: String): String {
        val normTitle = normalizePart(title)
        val normArtist = normalizePart(artist)
        val combined = listOf(normTitle, normArtist).filter { it.isNotBlank() }.joinToString(" ")
        return URLEncoder.encode(combined, "UTF-8")
    }

    fun buildItunesUrl(title: String, artist: String): String =
        "https://itunes.apple.com/search?media=music&entity=song&limit=3&term=${buildQueryTerm(title, artist)}"

    fun buildDeezerUrl(title: String, artist: String): String =
        "https://api.deezer.com/search?q=${buildQueryTerm(title, artist)}&limit=3"

    fun upgradeItunesArtwork(url: String): String {
        if (url.isBlank()) return ""
        return url.replace(SIZE_SEGMENT_REGEX, "600x600bb.jpg")
    }

    fun parseItunesArtworkUrl(
        body: String,
        expectedTitle: String,
        expectedArtist: String,
    ): String? {
        val parsed = runCatching { json.decodeFromString<ItunesSearchResponse>(body) }.getOrNull() ?: return null
        if (parsed.results.isEmpty()) return null

        val normTitle = normalizePart(expectedTitle)
        val normArtist = normalizePart(expectedArtist)

        val ranked = parsed.results
            .filter { it.artworkUrl100.isNotBlank() }
            .sortedByDescending { track ->
                scoreMatch(
                    candidateTitle = track.trackName,
                    candidateArtist = track.artistName,
                    expectedTitle = normTitle,
                    expectedArtist = normArtist,
                )
            }

        for (track in ranked) {
            val score = scoreMatch(track.trackName, track.artistName, normTitle, normArtist)
            if (score <= 0 && ranked.size > 1) continue
            val upgraded = PresenceValidator.sanitizeImageUrl(upgradeItunesArtwork(track.artworkUrl100))
            if (upgraded.isNotEmpty()) return upgraded
        }
        return null
    }

    fun parseDeezerArtworkUrl(
        body: String,
        expectedTitle: String,
        expectedArtist: String,
    ): String? {
        val parsed = runCatching { json.decodeFromString<DeezerSearchResponse>(body) }.getOrNull() ?: return null
        if (parsed.data.isEmpty()) return null

        val normTitle = normalizePart(expectedTitle)
        val normArtist = normalizePart(expectedArtist)

        val ranked = parsed.data
            .filter { !it.album.cover_xl.isNullOrBlank() || !it.album.cover_big.isNullOrBlank() }
            .sortedByDescending { track ->
                scoreMatch(track.title, track.artist.name, normTitle, normArtist)
            }

        for (track in ranked) {
            val candidate = track.album.cover_xl?.takeIf { it.isNotBlank() }
                ?: track.album.cover_big.orEmpty()
            val valid = PresenceValidator.sanitizeImageUrl(candidate)
            if (valid.isNotEmpty()) return valid
        }
        return null
    }

    private fun scoreMatch(
        candidateTitle: String,
        candidateArtist: String,
        expectedTitle: String,
        expectedArtist: String,
    ): Int {
        val ct = normalizePart(candidateTitle)
        val ca = normalizePart(candidateArtist)
        var score = 0
        if (expectedTitle.isNotEmpty()) {
            if (ct == expectedTitle) score += 3
            else if (ct.contains(expectedTitle) || expectedTitle.contains(ct)) score += 2
        }
        if (expectedArtist.isNotEmpty()) {
            if (ca == expectedArtist) score += 3
            else if (ca.contains(expectedArtist) || expectedArtist.contains(ca)) score += 2
        }
        return score
    }

    fun isYouTubeVideoPackage(packageName: String): Boolean {
        val lower = packageName.lowercase()
        if (lower.contains("youtube.music") || lower.contains("ytmusic") || lower.contains("apps.youtube.music")) {
            return false
        }
        return lower == "com.google.android.youtube" ||
            lower.contains("revanced.android.youtube") ||
            lower.contains("youtube.revanced") ||
            lower.endsWith(".youtube")
    }

    fun isMusicPackage(packageName: String): Boolean {
        if (isYouTubeVideoPackage(packageName)) return false
        val lower = packageName.lowercase()
        return lower.contains("spotify") || lower.contains("lastwave") ||
            lower.contains("music") || lower.contains("apple") ||
            lower.contains("tidal") || lower.contains("deezer") ||
            lower.contains("soundcloud") || lower.contains("poweramp") ||
            lower.contains("musicolet") || lower.contains("symfonium") ||
            lower.contains("retro") || lower.contains("auxio") ||
            lower.contains("gramophone") || lower.contains("metrolist") ||
            lower.contains("inner") || lower.contains("simpmusic")
    }
}

/**
 * Guards against YouTube emitting a track/video title change while MediaMetadata still holds
 * the previous video's thumbnail bitmap.
 */
class YouTubeThumbnailGuard {
    private var lastTitle: String = ""
    private var lastBitmapHash: String = ""

    /**
     * Returns true if the bitmap looks stale (title changed, bitmap bytes identical to prior video).
     */
    fun isStaleOnTitleChange(newTitle: String, newBitmapHash: String): Boolean {
        val titleChanged = lastTitle.isNotEmpty() && newTitle != lastTitle
        val sameImage = lastBitmapHash.isNotEmpty() && newBitmapHash == lastBitmapHash
        return titleChanged && sameImage
    }

    fun commit(title: String, bitmapHash: String) {
        lastTitle = title
        if (bitmapHash.isNotEmpty()) {
            lastBitmapHash = bitmapHash
        }
    }

    fun reset() {
        lastTitle = ""
        lastBitmapHash = ""
    }
}
