package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.streams.ReleaseNameValues
import com.nuvio.tv.core.streams.StreamRankingFacts
import java.util.Locale

/**
 * What a stream's own name and description say about it, as the Paper chips show it
 * ("4K" "DV" "ATMOS 7.1", then "Web-DL · 8.8 GB"). Read with the app's release-name parser
 * ([ReleaseNameValues]); nothing is shown that the text does not contain.
 */
@Immutable
internal data class StreamTagSet(
    /** "4K", "1080", "720"… or null. */
    val resolution: String?,
    /** DV, HDR10+, HDR10, HDR, HLG, IMAX; the codec (HEVC) when there are none. */
    val tags: List<String>,
    /** "ATMOS 7.1", "AAC 5.1", "DTS-HD MA"… or null. */
    val audio: String?,
    /** Web-DL, BluRay REMUX… or null. */
    val quality: String?,
    /** "8.8 GB" as written in the stream's text, or null. */
    val size: String?,
    /** ISO-ish language codes the name lists, upper-cased (EN, HI…). */
    val languages: List<String>,
) {
    /** Resolution first, then the picture tags, then the sound: the chip row. */
    val chips: List<String> get() = listOfNotNull(resolution) + tags + listOfNotNull(audio)
    val isEmpty: Boolean get() = chips.isEmpty() && quality == null && size == null

    companion object {
        val EMPTY = StreamTagSet(null, emptyList(), null, null, null, emptyList())

        private val SIZE = Regex("(?<![0-9.])(\\d{1,4}(?:[.,]\\d{1,2})?)\\s?(TB|GB|MB)\\b", RegexOption.IGNORE_CASE)
        private val VISUAL_SHOWN = setOf("DV", "HDR10+", "HDR10", "HDR", "HLG", "IMAX")

        fun of(vararg texts: String?): StreamTagSet {
            val text = texts.filterNotNull().filter { it.isNotBlank() }.joinToString(" ").take(2048)
            if (text.isBlank()) return EMPTY
            val facts = runCatching { StreamRankingFacts.parse(text) }.getOrNull() ?: return EMPTY
            val values = runCatching { ReleaseNameValues.of(text, languageEmoji = { it }, facts = facts) }.getOrNull() ?: return EMPTY
            val resolution = facts.resolution.takeIf { it > 0 }?.let { if (it >= 2160) "4K" else it.toString() }
            @Suppress("UNCHECKED_CAST")
            val visual = (values["stream.visualTags"] as? List<String>).orEmpty()
                .filter { it.uppercase(Locale.ROOT) in VISUAL_SHOWN }
                .map { it.uppercase(Locale.ROOT) }
            val codec = (values["stream.encode"] as? String)?.uppercase(Locale.ROOT)
                ?.takeIf { it.isNotBlank() && visual.isEmpty() }
            @Suppress("UNCHECKED_CAST")
            val audioTag = (values["stream.audioTags"] as? List<String>).orEmpty().firstOrNull()
            @Suppress("UNCHECKED_CAST")
            val channels = (values["stream.audioChannels"] as? List<String>).orEmpty().firstOrNull()
            val audio = listOfNotNull(audioTag?.uppercase(Locale.ROOT), channels).joinToString(" ").takeIf { it.isNotBlank() }
            val size = SIZE.find(text)?.let { "${it.groupValues[1].replace(',', '.')} ${it.groupValues[2].uppercase(Locale.ROOT)}" }
            @Suppress("UNCHECKED_CAST")
            val languages = (values["stream.languages"] as? List<String>).orEmpty().map { it.uppercase(Locale.ROOT) }
            return StreamTagSet(
                resolution = resolution,
                tags = visual + listOfNotNull(codec),
                audio = audio,
                quality = values["stream.quality"] as? String,
                size = size,
                languages = languages,
            )
        }
    }
}
