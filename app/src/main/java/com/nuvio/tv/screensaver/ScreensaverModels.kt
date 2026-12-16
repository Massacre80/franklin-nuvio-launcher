package com.nuvio.tv.screensaver

import android.graphics.Bitmap

/** Where a piece of art comes from; decides its caption and its place in the rotation. */
enum class ArtSource {
    CONTINUE_WATCHING,
    WATCHED,
    CALENDAR,
    POPULAR,
    PACK;

    val isPersonal: Boolean
        get() = this == CONTINUE_WATCHING || this == WATCHED || this == CALENDAR
}

/**
 * One artwork the screensaver can show. [imageUrl] is the high-res background (metahub "large",
 * TMDB "original"); [key] names its layers on disk. [eyebrow] / [title] say what it is
 * ("TONIGHT 02:30 · S2 E5" / "The Last of Us").
 */
data class ArtItem(
    val key: String,
    val source: ArtSource,
    val imageUrl: String?,
    val logoUrl: String?,
    val eyebrow: String,
    val title: String,
    val meta: String? = null,
    /** Every genre of the film or show (the layouts pick their letterforms by genre group). */
    val genres: List<String> = emptyList(),
)

/**
 * The two layers of one artwork, decoded at display size. [foreground] is the subject cut out of
 * the same frame (transparent around it), placed at [fgX],[fgY] in 1920x1080 frame pixels; null
 * when there is no usable cut-out; [plan] then picks one of the layouts without a cut-out.
 */
class ArtLayers(
    val item: ArtItem,
    val background: Bitmap,
    val foreground: Bitmap?,
    val fgX: Int,
    val fgY: Int,
    /** The layout picked for this showing (ArtPlanner.choose), with where its clock goes. */
    val plan: ArtPlan,
    /** The stored analysis (hues, crop centre) the tonal layouts take their colours from. */
    val ana: org.json.JSONObject? = null,
    /** What the planner measured for the art (genre group, logo ink, Window's cover). */
    val fits: org.json.JSONObject = org.json.JSONObject(),
    /** The title's logo (cropped to its ink), when the art has one. */
    val logo: Bitmap? = null,
) {
    val depth: Boolean get() = foreground != null

    fun recycle() {
        background.recycle()
        foreground?.recycle()
        logo?.recycle()
    }
}

/** A small two-line note on screen: "● LIVE  INDIA V AUSTRALIA · 3RD ODI" / "IND 245/6 · AUS 289". */
data class ContextNote(
    val eyebrow: String,
    val line: String,
    val live: Boolean = false,
)

/** A followed game that is on now, for the Scoreboard layout (design 08). */
data class LiveGame(
    val id: String,
    /** "India v Australia · 3rd ODI · Sydney" */
    val heading: String,
    /** The big dot-matrix figure ("245/6", "2-1"). */
    val bigScore: String,
    val leadName: String,
    val leadColor: Long?,
    /** "BATTING", "72'", "Q3 4:12". */
    val leadTag: String?,
    /** Under the lead team: "42.3 ov", or the game status. */
    val leadDetail: String?,
    val otherName: String,
    val otherColor: Long?,
    val otherScore: String?,
    val otherDetail: String?,
    /** "Need 45 off 45 balls", "DET ball · 2nd & 7". */
    val situation: String?,
    /** 0..1 when the feed gives the game clock. */
    val progress: Float?,
)

/** Everything on screen besides the art. */
data class ScreensaverContext(
    val live: LiveGame? = null,
    /** Left corner: the live score or the next followed game / planned show. */
    val left: ContextNote? = null,
    /** "NEXT LIVE  Arsenal v Chelsea  Premier League · Sat 21:00" under the scoreboard. */
    val nextLive: ContextNote? = null,
)
