package io.github.greencz.pipflick.notices

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a server sends. Without a notification, the one with this tag is taken back. */
@Serializable
data class PushPayload(
    @SerialName("Tag") val tag: String,
    @SerialName("Notification") val notice: Notice? = null,
    @SerialName("IsInBell") val isInBell: Boolean = false,
) {
    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun parse(text: String): PushPayload = json.decodeFromString(text)
    }
}

@Serializable
data class Notice(
    @SerialName("Id") val id: Long = 0,
    @SerialName("Kind") val kind: String = "",
    @SerialName("Event") val event: String = "",
    @SerialName("Who") val who: String? = null,
    @SerialName("Details") val details: NoticeDetails = NoticeDetails(),
    @SerialName("Date") val date: String? = null,
) {
    /** Whose poster belongs to it: the film, or the series of an episode. */
    val poster: String?
        get() = when {
            kind == "NewEpisode" -> details.parentId ?: details.targetId
            event == "RequestHere" || event == "RequestPartlyHere" -> details.targetId
            else -> details.pictureId
        }
}

@Serializable
data class NoticeDetails(
    @SerialName("Title") val title: String? = null,
    @SerialName("AskedBy") val askedBy: String? = null,
    @SerialName("Place") val place: String? = null,
    @SerialName("TargetId") val targetId: String? = null,
    @SerialName("ParentId") val parentId: String? = null,
    @SerialName("PictureId") val pictureId: String? = null,
    @SerialName("Count") val count: Int = 0,
    @SerialName("Season") val season: Int? = null,
    @SerialName("Episode") val episode: Int? = null,
    @SerialName("EpisodesHere") val episodesHere: Int? = null,
    @SerialName("EpisodesWanted") val episodesWanted: Int? = null,
    @SerialName("Reason") val reason: String? = null,
    @SerialName("Problem") val problem: String? = null,
    @SerialName("Quality") val quality: String? = null,
    @SerialName("StartsAt") val startsAt: String? = null,
    @SerialName("Text") val text: String? = null,
)
