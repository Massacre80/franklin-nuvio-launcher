package com.nuvio.tv.domain.deeplink

sealed interface AppDeepLink {
    data class Meta(
        val type: String,
        val id: String,
        /** The add-on that serves this title (`?addon=`), for ids only that add-on resolves (kitsu:, tmdb:…). */
        val addonBaseUrl: String? = null
    ) : AppDeepLink

    /** `nuvio://search?q=<query>`: the Search screen with [query] typed in and submitted. */
    data class Search(
        val query: String
    ) : AppDeepLink

    data class AddonInstall(
        val manifestUrl: String
    ) : AppDeepLink

    data class Party(
        val code: String
    ) : AppDeepLink
}
