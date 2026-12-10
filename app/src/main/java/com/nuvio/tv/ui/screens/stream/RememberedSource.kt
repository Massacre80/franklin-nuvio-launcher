package com.nuvio.tv.ui.screens.stream

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.player.FilenameEpisodeMatcher
import com.nuvio.tv.data.local.CachedStreamLink
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.player.StreamTagSet
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * "Your source": the stream played last for this title (or, for a new episode, for the show),
 * found again among today's results. Matching never uses the old link itself being alive: the
 * same release from the same addon is picked from the fresh results, so it works days later.
 */
internal object RememberedSource {

    /** How long a played source is remembered. */
    const val MAX_AGE_MS: Long = 60L * 24L * 60L * 60L * 1000L

    data class Pick(val stream: Stream, val exact: Boolean)

    /**
     * The stream in [streams] that is [source] again: for the same episode its link, torrent or
     * file; for another episode the same release renamed for it, or the same binge group. When
     * none is, the closest: the same addon's stream with the same name (its quality line).
     */
    fun find(
        streams: List<Stream>,
        source: CachedStreamLink,
        sameEpisode: Boolean,
        season: Int?,
        episode: Int?
    ): Pick? {
        val addon = source.addonName
        val candidates = streams.filter { stream ->
            !stream.isExternal() && (addon == null || stream.addonName.equals(addon, ignoreCase = true))
        }
        if (candidates.isEmpty()) return null

        fun exact(stream: Stream?) = stream?.let { Pick(it, exact = true) }

        if (sameEpisode) {
            exact(candidates.firstOrNull { source.url.isNotBlank() && it.url == source.url })?.let { return it }
            exact(candidates.firstOrNull { stream ->
                source.infoHash != null && stream.infoHash.equals(source.infoHash, ignoreCase = true) &&
                    (source.fileIdx == null || stream.fileIdx == null || stream.fileIdx == source.fileIdx)
            })?.let { return it }
            exact(candidates.firstOrNull { FilenameEpisodeMatcher.matches(it.behaviorHints?.filename, source.filename) })
                ?.let { return it }
        } else {
            val nextFilename = source.filename?.let { filename ->
                FilenameEpisodeMatcher.extractSeasonEpisode(filename)?.let { (s, e) ->
                    if (episode == null) null
                    else FilenameEpisodeMatcher.buildNextFilename(filename, s, e, season ?: s, episode)
                }
            }
            exact(candidates.firstOrNull { FilenameEpisodeMatcher.matches(it.behaviorHints?.filename, nextFilename) })
                ?.let { return it }
        }
        exact(candidates.firstOrNull { stream ->
            source.bingeGroup != null && stream.behaviorHints?.bingeGroup == source.bingeGroup
        })?.let { return it }
        if (sameEpisode) {
            exact(candidates.firstOrNull { it.name == source.streamName && it.description == source.streamDescription })
                ?.let { return it }
        }
        return candidates.firstOrNull { it.name != null && it.name == source.streamName }
            ?.let { Pick(it, exact = false) }
    }

    /**
     * The source Resume / Play will use for this title: its own last source, or for an episode
     * not played yet the show's latest one. Null when there is none or reuse is switched off.
     */
    suspend fun lookup(
        links: StreamLinkCacheDataStore,
        settings: PlayerSettingsDataStore,
        contentType: String,
        videoId: String,
        contentId: String?,
        isEpisode: Boolean
    ): CachedStreamLink? {
        if (videoId.isBlank() || !settings.playerSettings.first().streamReuseLastLinkEnabled) return null
        val key = "${contentType.lowercase()}|$videoId"
        val own = links.getValid(key, MAX_AGE_MS)
        val found = own ?: if (isEpisode) {
            val showId = contentId?.takeIf { it.isNotBlank() } ?: videoId.substringBefore(":")
            links.latestWithPrefix("${contentType.lowercase()}|$showId:", excludeKey = key, maxAgeMs = MAX_AGE_MS)
        } else null
        return found?.takeIf { it.nzbUrl == null }
    }

    /** "4K · Web-DL · HEVC · AIOStreams", read the same way the Sources list reads a stream. */
    fun label(source: CachedStreamLink): String {
        val tags = StreamTagSet.of(source.streamName, source.streamDescription)
        val addon = source.addonName?.trim()?.takeIf { it.isNotEmpty() }
        val what = listOfNotNull(tags.resolution, tags.quality, tags.tags.firstOrNull())
            .ifEmpty {
                source.streamName.lines().map { it.trim() }
                    .filter { it.isNotEmpty() && !it.equals(addon, ignoreCase = true) }
                    .take(2)
            }
        return (what + listOfNotNull(addon)).distinct().joinToString(" · ")
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface RememberedSourceEntryPoint {
    fun streamLinks(): StreamLinkCacheDataStore
    fun playerSettings(): PlayerSettingsDataStore
}

internal suspend fun rememberedSourceLabel(
    context: Context,
    contentType: String,
    videoId: String,
    contentId: String?,
    isEpisode: Boolean
): String? {
    val entry = EntryPointAccessors.fromApplication(context.applicationContext, RememberedSourceEntryPoint::class.java)
    return RememberedSource.lookup(entry.streamLinks(), entry.playerSettings(), contentType, videoId, contentId, isEpisode)
        ?.let(RememberedSource::label)
}

/** [RememberedSource.label] for a title, loaded in the background; null until known or when none. */
@Composable
internal fun rememberRememberedSourceLabel(
    contentType: String?,
    videoId: String?,
    contentId: String?,
    isEpisode: Boolean,
    /** Changes when something was played again (progress saved), so the label is read again. */
    refreshKey: Any? = null
): String? {
    val context = LocalContext.current
    return produceState<String?>(null, contentType, videoId, contentId, isEpisode, refreshKey) {
        value = if (contentType.isNullOrBlank() || videoId.isNullOrBlank()) null
        else runCatching { rememberedSourceLabel(context, contentType, videoId, contentId, isEpisode) }.getOrNull()
    }.value
}
