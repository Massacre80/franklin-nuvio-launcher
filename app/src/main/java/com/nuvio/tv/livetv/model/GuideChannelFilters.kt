package com.nuvio.tv.livetv.model

import com.nuvio.tv.domain.model.normalizeLanguageCode
import java.text.Normalizer
import java.util.Locale

/**
 * A guide-only view. Changing a filter never rewrites the playlist or hidden channels.
 * Every list is "any of these"; an empty list means everything. [category] is the category tab
 * picked beside All (not a filter you clear: the tabs show it).
 */
internal data class GuideChannelFilters(
    val languages: Set<String> = emptySet(),
    val includeUnknown: Boolean = true,
    val listings: GuideListings = GuideListings.ALL,
    val countries: Set<String> = emptySet(),
    val qualities: Set<String> = emptySet(),
    val groups: Set<String> = emptySet(),
    val catchupOnly: Boolean = false,
    val category: String = ""
) {
    /** The single language picked (the English event guide needs exactly English). */
    val language: String get() = languages.singleOrNull().orEmpty()

    /** How many filters are on (the Filters pill's badge). The category tab isn't counted. */
    val count: Int get() = listOf(languages.isNotEmpty(), listings != GuideListings.ALL, countries.isNotEmpty(),
        qualities.isNotEmpty(), groups.isNotEmpty(), catchupOnly).count { it }

    val active: Boolean get() = count > 0

    /** Anything that narrows the channel list, the category tab included. */
    val narrows: Boolean get() = active || category.isNotEmpty()

    /** Back to everything, keeping the category tab. */
    fun cleared() = GuideChannelFilters(category = category)

    fun matchesLanguage(name: String, group: String, declaredLanguage: String? = null): Boolean {
        if (languages.isEmpty()) return true
        val found = GuideChannelLanguages.forFeed(name, group, declaredLanguage)
        if (found.isEmpty()) return GuideChannelLanguages.UNKNOWN in languages || includeUnknown
        return found.any { it in languages }
    }
}

internal enum class GuideListings { ALL, AVAILABLE, MISSING, PLACEHOLDER }

/** Explicit provider labels are evidence of language. A country or competition name is not. */
internal object GuideChannelLanguages {
    const val UNKNOWN = "unknown"

    private val aliases = mapOf(
        "en" to listOf("en", "eng", "english", "english audio", "english commentary"),
        "es" to listOf("spa", "spanish", "espanol", "castellano", "espanol latino", "latino", "latinoamerica", "deportes"),
        "fr" to listOf("fra", "fre", "french", "francais"),
        "de" to listOf("deu", "ger", "german", "deutsch"),
        "it" to listOf("ita", "italian", "italiano"),
        "pt" to listOf("por", "portuguese", "portugues", "portugues brasileiro"),
        "nl" to listOf("nld", "dut", "dutch", "nederlands"),
        "pl" to listOf("pol", "polish", "polski"),
        "tr" to listOf("tur", "turkish", "turkce"),
        "ar" to listOf("ara", "arabic"),
        "ru" to listOf("rus", "russian", "русский"),
        "hi" to listOf("hin", "hindi", "हिन्दी"),
        "te" to listOf("tel", "telugu", "తెలుగు"),
        "zh" to listOf("zho", "chi", "chinese", "mandarin", "cantonese"),
        "ja" to listOf("jpn", "japanese"),
        "ko" to listOf("kor", "korean")
    )
    private val codeForLabel = aliases.flatMap { (code, names) -> names.map { it to code } }.toMap()
    val codes: Set<String> get() = aliases.keys
    private val isoLanguages = Locale.getISOLanguages().toHashSet()
    private val languageTag = Regex("""[a-z]{2,3}(?:-[a-z0-9]{2,8})*""")

    private val bracketTag = Regex("""[\[(]([^\])]{2,32})[\])]""")
    private val explicitTag = Regex("""\b(?:lang(?:uage)?|audio)\s*[:=]\s*([\p{L}-]+)""")
    private val marks = Regex("""\p{M}+""")
    private val inSpanish = Regex("""\ben\s+espanol\b""")
    private val inEnglish = Regex("""\bin\s+english\b""")
    private val labelBoundary = Regex("""[:|/·]""")
    private val datedSuffix = Regex("""\s*\(\d{4}-\d{2}-\d{2}[^)]*\)\s*$""")

    /**
     * [groupCache]: when the caller goes through a whole playlist (tens of thousands of channels in
     * a few thousand groups), a group's own answer is worked out once.
     */
    fun forFeed(
        name: String, group: String, declaredLanguage: String? = null,
        groupCache: MutableMap<String, Set<String>>? = null
    ): Set<String> =
        declaredLanguage?.take(256)?.split(',', ';', '/', '|')?.mapNotNullTo(HashSet(), ::declaredCode).orEmpty()
            .ifEmpty { evidence(name.take(512)) }
            .ifEmpty { groupCache?.getOrPut(group) { evidence(group.take(256)) } ?: evidence(group.take(256)) }

    private fun declaredCode(value: String): String? {
        val raw = fold(value.trim()).replace('_', '-')
        return codeForLabel[raw] ?: normalizeLanguageCode(
            if (languageTag.matches(raw)) raw.substringBefore('-') else raw
        )?.takeIf { it in isoLanguages }
    }

    private fun evidence(label: String): Set<String> = buildSet {
        fun lookup(raw: String) {
            val text = raw.trim().lowercase(Locale.ROOT)
            val folded = fold(text)
            (codeForLabel[text] ?: codeForLabel[folded]
                ?: normalizeLanguageCode(folded)?.takeIf { folded.length > 3 && it in isoLanguages })?.let { add(it) }
        }
        // Only whole segments, such as ": English" and "| Español |". A show called
        // "English Football League" is a competition name, not a track label.
        // Each pattern only runs on a label that has the character or word it needs: this is
        // called for every channel of the playlist (57,000 on a large one), and running all six
        // on each kept a processor core and the garbage collector busy for most of a minute.
        val undated = if (label.trimEnd().endsWith(')')) label.replace(datedSuffix, "") else label
        if (undated.any { it == ':' || it == '|' || it == '/' || it == '·' }) labelBoundary.split(undated).forEach(::lookup)
        else lookup(undated)
        if (label.any { it == '[' || it == '(' }) bracketTag.findAll(label).forEach { lookup(it.groupValues[1]) }
        val text = fold(label)
        if (text.contains("lang") || text.contains("audio")) {
            explicitTag.findAll(text).forEach {
                declaredCode(it.groupValues[1])?.let { code -> add(code) }
            }
        }
        if (text.contains("espanol") && inSpanish.containsMatchIn(text)) add("es")
        if (text.contains("english") && inEnglish.containsMatchIn(text)) add("en")
    }

    private fun fold(value: String): String {
        val lower = value.lowercase(Locale.ROOT)
        // Plain ASCII has no accents to take off.
        if (lower.all { it.code < 0x80 }) return lower
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(marks, "")
    }
}

/** The other guide filters, saved in one setting: one "key=a,b" line each. */
internal fun GuideChannelFilters.encodeMore(): String = buildList {
    fun put(key: String, values: Collection<String>) { if (values.isNotEmpty()) add(key + "=" + values.joinToString(",") { it.replace(",", " ").replace("\n", " ") }) }
    put("country", countries)
    put("quality", qualities)
    put("group", groups)
    if (catchupOnly) add("catchup=1")
    if (category.isNotEmpty()) add("category=$category")
}.joinToString("\n")

internal fun GuideChannelFilters.withMore(raw: String): GuideChannelFilters {
    if (raw.isBlank()) return this
    val map = raw.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
    fun set(key: String) = map[key]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
    return copy(
        countries = set("country"),
        qualities = set("quality"),
        groups = set("group"),
        catchupOnly = map["catchup"] == "1",
        category = map["category"].orEmpty()
    )
}
