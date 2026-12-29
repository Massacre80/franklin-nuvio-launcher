package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.GuideChannelFilters
import com.nuvio.tv.livetv.model.GuideChannelLanguages
import com.nuvio.tv.livetv.model.LiveChannel
import java.util.Locale

/** One choice in a filter list: its key, what it's called, how many channels have it. */
internal data class GuideFacet(val key: String, val label: String, val count: Int)

/** Groups that share a start ("UK | Sports", "UK | News"): listed together under the Groups filter. */
internal data class GuideGroupFamily(val key: String, val label: String, val count: Int, val groups: List<GuideFacet>)

/** Everything the filters and category tabs offer for the channels there are now. */
internal data class GuideFacetCounts(
    val categories: List<GuideFacet> = emptyList(),
    val countries: List<GuideFacet> = emptyList(),
    val qualities: List<GuideFacet> = emptyList(),
    val languages: List<GuideFacet> = emptyList(),
    val families: List<GuideGroupFamily> = emptyList(),
    val catchup: Int = 0,
    val groupCount: Int = 0
)

/**
 * Filters and category tabs from the playlists' own data, nothing provider-specific built in:
 * a group named "UK | Sports" is location UK (when Android knows it as a country) and category
 * Sports; a group with no location part is a category by itself. Quality is the 4K / FHD / HD /
 * SD tag in a name, languages the playlist's language tags, catch-up the provider's archive.
 */
internal object GuideFacets {
    /** A group name split at its separator: where it's from (a country code) and what it is. */
    data class GroupParts(val country: String?, val prefix: String?, val categoryKey: String?, val categoryLabel: String?, val rest: String)

    private val separator = Regex("""\s*(?:\||:|»|›|║|┃|\s[-–—]\s|\s/\s)\s*""")
    private val leadingJunk = Regex("""^[^\p{L}\p{N}]+""")
    private val qualityWord = Regex("""(?i)\b(4k|uhd|2160p?|fhd|1080[pi]?|hd|720p?|sd|hevc|h\.?265|raw|vip|backup|multi|\+)\b|ᴴᴰ|[★☆•●◉]""")
    private val spaces = Regex("""\s+""")
    /** Superscript tags providers put in group names (ᴴᴰ, ᴿᴬᵂ, ᵛᴵᴾ, ʰᵉᵛᶜ): never part of a category. */
    private val modifierLetters = Regex("""[\p{Lm}\u00B2\u00B3\u00B9\u2070-\u209F]+""")

    /** Category words that make good tabs, any provider (they go first when tabs are filled). */
    private val commonKinds = listOf("sport", "news", "movie", "cinema", "film", "kids", "children", "document", "music", "entertain", "series")
    fun isCommonKind(label: String): Boolean = commonKinds.any { label.contains(it, ignoreCase = true) }

    /** A word tab's category value ("topic:cricket"); see [matches]. */
    const val TOPIC = "topic:"
    fun topicWords(raw: String): List<String> =
        raw.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    private val isoCountries: Set<String> by lazy { Locale.getISOCountries().toHashSet() }

    /** Country codes by every way a group starts with one: "GB", "GBR", "UK", "United Kingdom". */
    private val countryByWord: Map<String, String> by lazy {
        val map = HashMap<String, String>()
        for (code in Locale.getISOCountries()) {
            val l = Locale("", code)
            map[code.lowercase()] = code
            runCatching { l.isO3Country }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { map[it.lowercase()] = code }
            l.getDisplayCountry(Locale.ENGLISH).lowercase().takeIf { it.isNotEmpty() }?.let { map[it] = code }
            l.getDisplayCountry(Locale.getDefault()).lowercase().takeIf { it.isNotEmpty() }?.let { map[it] = code }
        }
        // The one common code that isn't ISO.
        map["uk"] = "GB"
        map
    }

    fun countryCode(word: String): String? = countryByWord[word.trim().lowercase()]

    fun countryLabel(code: String): String =
        if (code in isoCountries) Locale("", code).displayCountry.ifEmpty { code } else code

    fun parts(group: String): GroupParts {
        val clean = group.replace(modifierLetters, " ").replace(leadingJunk, "").trim()
        val segments = clean.split(separator).map { it.trim() }.filter { it.isNotEmpty() }
        var country: String? = null
        var prefix: String? = null
        var rest = clean
        if (segments.size > 1) {
            prefix = segments.first()
            country = countryCode(prefix)
            rest = segments.drop(1).joinToString(" ")
        } else {
            // "UK SPORTS": a country code as the first word (written in capitals), then the rest.
            val first = clean.substringBefore(' ')
            if (first != clean && first.length in 2..3 && first.all { it.isUpperCase() }) {
                countryCode(first)?.let { country = it; prefix = first; rest = clean.substringAfter(' ').trim() }
            }
        }
        val label = categoryLabel(rest, country)
        return GroupParts(country, prefix, label?.lowercase(), label, rest)
    }

    /** "SPORTS FHD" -> "Sports": quality tags, the country's own name and stray symbols left out. */
    private fun categoryLabel(raw: String, country: String?): String? {
        var t = raw.replace(qualityWord, " ")
        if (country != null) {
            val words = t.split(' ').filter { w -> w.isNotEmpty() && countryCode(w) != country }
            t = words.joinToString(" ")
        }
        t = t.replace(leadingJunk, "").replace(Regex("""[^\p{L}\p{N}&'+/ ]"""), " ").replace(spaces, " ").trim(' ', '/', '+', '-', '\'')
        if (t.count { it.isLetter() } < 2 || t.all { it.isDigit() }) return null
        // A country by itself ("NZ| NEW ZEALAND") is a location (the Location filter), not a category.
        if (countryCode(t) != null) return null
        val label = t.split(' ').joinToString(" ") { w ->
            if (w.length <= 3 && w.all { it.isUpperCase() || it.isDigit() }) w
            else w.lowercase().replaceFirstChar { it.titlecase(Locale.getDefault()) }
        }
        return if (label.length > 22) label.take(21).trimEnd() + "…" else label
    }

    /** Seen when the channel last played (see LiveTvViewModel.recordQuality), by its key. */
    @Volatile var measured: Map<String, String> = emptyMap()

    fun qualityOf(channel: LiveChannel, parts: GroupParts? = null): String? =
        measured[com.nuvio.tv.livetv.model.ChannelPlacement.baseKeyOf(channel.key)]
            ?: backupQuality(channel.name) ?: channel.tvgName?.let(::backupQuality) ?: parts?.let { backupQuality(channel.group) }

    fun countryOf(channel: LiveChannel, parts: GroupParts): String? =
        parts.country ?: channel.name.takeIf { n -> n.any { it in separatorChars } }
            ?.split(separator)?.takeIf { it.size > 1 }?.first()?.let { countryCode(it) }

    /** Every character [separator] can start a match on: a name with none of them isn't split. */
    private const val separatorChars = "|:»›║┃-–—/"

    /** Whether [channel] passes [f] (languages and listings are checked by the caller). */
    fun matches(
        channel: LiveChannel, f: GuideChannelFilters, hiddenCategories: Set<String>,
        cache: HashMap<String, GroupParts>, airingTopic: Set<String> = emptySet()
    ): Boolean {
        val p = cache.getOrPut(channel.groupId) { parts(channel.group) }
        val category = p.categoryKey
        if (category != null && category in hiddenCategories) return false
        if (f.category.startsWith(TOPIC)) {
            // A word tab: named with the word, or showing it now (by the guide).
            val word = f.category.removePrefix(TOPIC)
            if (channel.key !in airingTopic && !channel.name.contains(word, ignoreCase = true) &&
                !channel.group.contains(word, ignoreCase = true)) return false
        } else if (f.category.isNotEmpty() && category != f.category) return false
        if (f.groups.isNotEmpty() && channel.groupId !in f.groups) return false
        if (f.catchupOnly && channel.catchup == null) return false
        if (f.countries.isNotEmpty() && (countryOf(channel, p) ?: "") !in f.countries) return false
        if (f.qualities.isNotEmpty() && (qualityOf(channel, p) ?: "") !in f.qualities) return false
        return true
    }

    /** Just the categories, from the groups (a few ms even for tens of thousands of channels). */
    fun quick(channels: List<LiveChannel>): GuideFacetCounts {
        val perGroup = HashMap<String, Int>()
        val names = HashMap<String, String>()
        for (ch in channels) {
            perGroup[ch.groupId] = (perGroup[ch.groupId] ?: 0) + 1
            if (ch.groupId !in names) names[ch.groupId] = ch.group
        }
        val categories = HashMap<String, Pair<String, Int>>()
        for ((id, n) in perGroup) {
            val p = parts(names[id].orEmpty())
            val k = p.categoryKey ?: continue
            categories[k] = (categories[k]?.first ?: p.categoryLabel!!) to ((categories[k]?.second ?: 0) + n)
        }
        return GuideFacetCounts(
            categories = categories.map { (k, v) -> GuideFacet(k, v.first, v.second) }.sortedByDescending { it.count },
            groupCount = perGroup.size
        )
    }

    fun count(channels: List<LiveChannel>): GuideFacetCounts {
        val cache = HashMap<String, GroupParts>()
        val categories = HashMap<String, Pair<String, Int>>()
        val countries = HashMap<String, Int>()
        val qualities = HashMap<String, Int>()
        val languages = HashMap<String, Int>()
        val groups = LinkedHashMap<String, Triple<String, String, Int>>() // id -> family, title, count
        var catchup = 0
        val groupLanguages = HashMap<String, Set<String>>()
        for (ch in channels) {
            val p = cache.getOrPut(ch.groupId) { parts(ch.group) }
            p.categoryKey?.let { k -> categories[k] = (categories[k]?.first ?: p.categoryLabel!!) to ((categories[k]?.second ?: 0) + 1) }
            countryOf(ch, p)?.let { countries[it] = (countries[it] ?: 0) + 1 }
            qualityOf(ch, p)?.let { qualities[it] = (qualities[it] ?: 0) + 1 }
            GuideChannelLanguages.forFeed(ch.name, ch.group, ch.guideLanguage, groupLanguages).forEach { languages[it] = (languages[it] ?: 0) + 1 }
            if (ch.catchup != null) catchup++
            val g = groups[ch.groupId]
            groups[ch.groupId] = if (g != null) g.copy(third = g.third + 1)
                else Triple(p.prefix.orEmpty(), p.rest.ifEmpty { ch.group }, 1)
        }
        // Families: a start shared by at least two groups (a country or the provider's own label).
        val prefixUse = groups.values.groupingBy { it.first.lowercase() }.eachCount()
        val families = groups.entries.groupBy { (_, v) -> v.first.lowercase().takeIf { it.isNotEmpty() && (prefixUse[it] ?: 0) >= 2 }.orEmpty() }
            .map { (key, entries) ->
                val label = when {
                    key.isEmpty() -> ""
                    else -> countryCode(key)?.let(::countryLabel) ?: entries.first().value.first
                }
                GuideGroupFamily(
                    key = key,
                    label = label,
                    count = entries.sumOf { it.value.third },
                    groups = entries.map { (id, v) -> GuideFacet(id, if (key.isEmpty()) v.second else v.second.ifEmpty { v.first }, v.third) }
                        .sortedByDescending { it.count }
                )
            }
            .sortedWith(compareBy<GuideGroupFamily> { it.key.isEmpty() }.thenByDescending { it.count })
        val qualityOrder = listOf("4K", "FHD", "HD", "SD")
        return GuideFacetCounts(
            categories = categories.map { (k, v) -> GuideFacet(k, v.first, v.second) }.sortedByDescending { it.count },
            countries = countries.map { (k, n) -> GuideFacet(k, countryLabel(k), n) }.sortedByDescending { it.count },
            qualities = qualities.map { (k, n) -> GuideFacet(k, if (k == "FHD") "Full HD" else k, n) }
                .sortedBy { qualityOrder.indexOf(it.key).let { i -> if (i < 0) 99 else i } },
            languages = languages.map { (k, n) -> GuideFacet(k, k, n) }.sortedByDescending { it.count },
            families = families,
            catchup = catchup,
            groupCount = groups.size
        )
    }
}

/**
 * Which categories are tabs beside All (at most [MAX] with Favorites), which wait in More, and
 * which are hidden. Saved as one "key|t" (tab), "key|m" (More) or "key|h" (hidden) line each, in
 * tab order; categories it doesn't name follow [autoFill]: the biggest fill empty tabs.
 */
internal object GuideCategoryTabs {
    /** Tabs beside All (Favorites and word tabs included); More follows them in the same group. */
    const val MAX = 3
    const val TAB = "t"
    const val MORE = "m"
    const val HIDDEN = "h"

    fun parse(raw: String): List<Pair<String, String>> = raw.lines().mapNotNull { l ->
        val bar = l.lastIndexOf('|')
        if (bar < 1) null else l.substring(0, bar) to l.substring(bar + 1)
    }.filter { it.second in setOf(TAB, MORE, HIDDEN) }.distinctBy { it.first }

    fun encode(entries: List<Pair<String, String>>): String = entries.joinToString("\n") { "${it.first}|${it.second}" }

    fun hidden(raw: String): Set<String> = parse(raw).filter { it.second == HIDDEN }.mapTo(HashSet()) { it.first }

    fun stateOf(raw: String, key: String): String? = parse(raw).firstOrNull { it.first == key }?.second

    /** The tabs (in order) and the rest for More, for [categories] (biggest first). */
    fun split(raw: String, autoFill: Boolean, categories: List<GuideFacet>, favoritesTab: Boolean, words: Int = 0): Pair<List<GuideFacet>, List<GuideFacet>> {
        val saved = parse(raw)
        val byKey = categories.associateBy { it.key }
        val slots = (MAX - (if (favoritesTab) 1 else 0) - words).coerceAtLeast(0)
        val tabs = saved.filter { it.second == TAB }.mapNotNull { byKey[it.first] }.take(slots).toMutableList()
        val named = saved.mapTo(HashSet()) { it.first }
        if (autoFill) {
            // Common kinds (Sports, News, Movies…) first, then the biggest.
            for (c in categories.sortedByDescending { GuideFacets.isCommonKind(it.label) }) {
                if (tabs.size >= slots) break
                if (c.key !in named && tabs.none { it.key == c.key }) tabs += c
            }
        }
        val hidden = saved.filter { it.second == HIDDEN }.mapTo(HashSet()) { it.first }
        val tabKeys = tabs.mapTo(HashSet()) { it.key }
        return tabs to categories.filter { it.key !in tabKeys && it.key !in hidden }
    }

    /** [key] set to [state]; a tab beyond the limit stays in More. */
    fun with(raw: String, key: String, state: String, autoFill: Boolean, categories: List<GuideFacet>, favoritesTab: Boolean, words: Int = 0): String {
        val list = parse(raw).filter { it.first != key }.toMutableList()
        if (state == TAB) {
            val (tabs, _) = split(raw, autoFill, categories, favoritesTab, words)
            val slots = MAX - (if (favoritesTab) 1 else 0) - words
            // Pinning one keeps the tabs shown now (pinned too) and adds it, if there's room.
            val kept = tabs.filter { it.key != key }.map { it.key to TAB }
            if (kept.size >= slots) return raw
            list.removeAll { e -> kept.any { it.first == e.first } }
            return encode(kept + (key to TAB) + list)
        }
        list += key to state
        return encode(list)
    }

    /** [key] (a tab) moved [by] places among the tabs. */
    fun move(raw: String, key: String, by: Int, autoFill: Boolean, categories: List<GuideFacet>, favoritesTab: Boolean, words: Int = 0): String {
        val (tabs, _) = split(raw, autoFill, categories, favoritesTab, words)
        val order = tabs.map { it.key }.toMutableList()
        val i = order.indexOf(key)
        val j = i + by
        if (i < 0 || j !in order.indices) return raw
        order.add(j, order.removeAt(i))
        val others = parse(raw).filter { e -> e.second != TAB && e.first !in order }
        return encode(order.map { it to TAB } + others)
    }
}
