package com.nuvio.tv.assistant

import android.app.SearchManager

/**
 * What [AssistantSearchProvider] answers with. Authority: `<applicationId>.search`
 * (`com.franklin.tv.search` on the box). Reads need android.permission.GLOBAL_SEARCH.
 *
 * Paths (each takes `limit`, default [DEFAULT_LIMIT], at most [MAX_LIMIT]):
 *  - `search_suggest_query/<q>` or `search_suggest_query?q=`: Android's global search. Live
 *    channels, Continue Watching, add-on catalog results, then Calendar.
 *  - `live?q=&group=&nowOnly=1`, `continue?q=`, `calendar?from=&to=&q=`, `catalog?q=&type=`.
 *  - `status`: one row, [STATUS_COLUMNS].
 */
object AssistantSearchContract {
    const val AUTHORITY_SUFFIX = ".search"

    const val PATH_SUGGEST = SearchManager.SUGGEST_URI_PATH_QUERY // "search_suggest_query"
    const val PATH_LIVE = "live"
    const val PATH_CONTINUE = "continue"
    const val PATH_CALENDAR = "calendar"
    const val PATH_CATALOG = "catalog"
    const val PATH_STATUS = "status"

    const val PARAM_QUERY = "q"
    const val PARAM_LIMIT = "limit"
    const val PARAM_GROUP = "group"
    const val PARAM_NOW_ONLY = "nowOnly"
    const val PARAM_FROM = "from"
    const val PARAM_TO = "to"
    const val PARAM_TYPE = "type"

    const val DEFAULT_LIMIT = 20
    const val MAX_LIMIT = 50

    // Result rows, in this order.
    const val COLUMN_ID = "_id"
    const val COLUMN_TEXT_1 = SearchManager.SUGGEST_COLUMN_TEXT_1 // "suggest_text_1"
    const val COLUMN_TEXT_2 = SearchManager.SUGGEST_COLUMN_TEXT_2 // "suggest_text_2"
    const val COLUMN_CARD_IMAGE = SearchManager.SUGGEST_COLUMN_RESULT_CARD_IMAGE // "suggest_result_card_image"
    const val COLUMN_INTENT_ACTION = SearchManager.SUGGEST_COLUMN_INTENT_ACTION // "suggest_intent_action"
    const val COLUMN_INTENT_DATA = SearchManager.SUGGEST_COLUMN_INTENT_DATA // "suggest_intent_data"
    const val COLUMN_CONTENT_TYPE = SearchManager.SUGGEST_COLUMN_CONTENT_TYPE // "suggest_content_type"
    const val COLUMN_IS_LIVE = SearchManager.SUGGEST_COLUMN_IS_LIVE // "suggest_is_live"
    const val COLUMN_PRODUCTION_YEAR = SearchManager.SUGGEST_COLUMN_PRODUCTION_YEAR // "suggest_production_year"
    const val COLUMN_DURATION = SearchManager.SUGGEST_COLUMN_DURATION // "suggest_duration"
    const val COLUMN_INTENT_EXTRA_DATA = SearchManager.SUGGEST_COLUMN_INTENT_EXTRA_DATA // "suggest_intent_extra_data"
    const val COLUMN_KIND = "franklin_kind"
    const val COLUMN_INTENT = "franklin_intent"
    const val COLUMN_BACKDROP = "franklin_backdrop"
    const val COLUMN_LOGO = "franklin_logo"
    const val COLUMN_CHANNEL_NUMBER = "franklin_channel_number"
    const val COLUMN_GROUP = "franklin_group"
    const val COLUMN_NOW_TITLE = "franklin_now_title"
    const val COLUMN_NOW_END_MS = "franklin_now_end_ms"
    const val COLUMN_PROGRESS = "franklin_progress"
    const val COLUMN_AIR_MS = "franklin_air_ms"
    const val COLUMN_SOURCE = "franklin_source"
    const val COLUMN_RATING = "franklin_rating"
    const val COLUMN_GENRES = "franklin_genres"
    const val COLUMN_OVERVIEW = "franklin_overview"
    const val COLUMN_NOW_START_MS = "franklin_now_start_ms"
    const val COLUMN_MEDIA_TYPE = "franklin_media_type"

    @JvmField
    val COLUMNS: Array<String> = arrayOf(
        COLUMN_ID,
        COLUMN_TEXT_1,
        COLUMN_TEXT_2,
        COLUMN_CARD_IMAGE,
        COLUMN_INTENT_ACTION,
        COLUMN_INTENT_DATA,
        COLUMN_CONTENT_TYPE,
        COLUMN_IS_LIVE,
        COLUMN_PRODUCTION_YEAR,
        COLUMN_DURATION,
        COLUMN_INTENT_EXTRA_DATA,
        COLUMN_KIND,
        COLUMN_INTENT,
        COLUMN_BACKDROP,
        COLUMN_LOGO,
        COLUMN_CHANNEL_NUMBER,
        COLUMN_GROUP,
        COLUMN_NOW_TITLE,
        COLUMN_NOW_END_MS,
        COLUMN_PROGRESS,
        COLUMN_AIR_MS,
        COLUMN_SOURCE,
        COLUMN_RATING,
        COLUMN_GENRES,
        COLUMN_OVERVIEW,
        COLUMN_NOW_START_MS,
        COLUMN_MEDIA_TYPE
    )

    // franklin_kind values.
    const val KIND_LIVE = "live"
    const val KIND_MOVIE = "movie"
    const val KIND_SERIES = "series"
    const val KIND_CONTINUE = "continue"
    const val KIND_CALENDAR = "calendar"

    // suggest_content_type values.
    const val CONTENT_TYPE_LIVE = "video/x-live"
    const val CONTENT_TYPE_MOVIE = "video/movie"
    const val CONTENT_TYPE_SERIES = "video/series"
    const val CONTENT_TYPE_EPISODE = "video/episode"

    // The status row: 1/0 for each Settings → Assistant switch, then counts.
    const val STATUS_ADDONS = "addons"
    const val STATUS_LIVE = "live"
    const val STATUS_CALENDAR = "calendar"
    const val STATUS_CONTINUE = "continue"
    const val STATUS_HOME_ONLY = "home_only"
    const val STATUS_ADDON_COUNT = "addon_count"
    const val STATUS_CHANNEL_COUNT = "channel_count"

    @JvmField
    val STATUS_COLUMNS: Array<String> = arrayOf(
        STATUS_ADDONS,
        STATUS_LIVE,
        STATUS_CALENDAR,
        STATUS_CONTINUE,
        STATUS_HOME_ONLY,
        STATUS_ADDON_COUNT,
        STATUS_CHANNEL_COUNT
    )
}
