package io.github.greencz.pipflick.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.greencz.pipflick.notices.ServerCalls
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A film or an episode somebody did not finish. */
@Serializable
data class Started(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("ParentIndexNumber") val season: Int? = null,
    @SerialName("IndexNumber") val episode: Int? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropTags: List<String> = emptyList(),
    @SerialName("ParentBackdropItemId") val parentBackdropId: String? = null,
    @SerialName("UserData") val userData: Progress = Progress(),
) {
    @Serializable
    data class Progress(@SerialName("PlayedPercentage") val percent: Double = 0.0)

    val title: String get() = seriesName ?: name

    /** Which episode, or nothing for a film. */
    val detail: String?
        get() = seriesName?.let { listOfNotNull(if (season != null && episode != null) "$season×$episode" else null, name).joinToString(" · ") }

    /** The widest picture there is. */
    val picture: String?
        get() = when {
            "Thumb" in imageTags -> "/Items/$id/Images/Thumb"
            backdropTags.isNotEmpty() -> "/Items/$id/Images/Backdrop"
            seriesName != null && "Primary" in imageTags -> "/Items/$id/Images/Primary"
            parentBackdropId != null -> "/Items/$parentBackdropId/Images/Backdrop"
            "Primary" in imageTags -> "/Items/$id/Images/Primary"
            else -> null
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

        @Serializable
        private class Answer(@SerialName("Items") val items: List<Started> = emptyList())

        fun parse(text: String): List<Started> = json.decodeFromString<Answer>(text).items
    }
}

/** What somebody can go on with. Remembers it, so that the home screen has something to show without a connection. */
class StartedStore(context: Context, private val calls: ServerCalls) {
    private val kept = context.getSharedPreferences("pipflick_started", Context.MODE_PRIVATE)

    fun getKept(): List<Started> = kept.getString(ITEMS, null)?.let { runCatching { Started.parse(it) }.getOrNull() }.orEmpty()

    /** Null when the server did not answer. */
    suspend fun load(): List<Started>? {
        val text = calls.read("/UserItems/Resume?limit=$LIMIT&mediaTypes=Video&enableUserData=true") ?: return null
        val items = runCatching { Started.parse(text) }.getOrNull() ?: return null
        kept.edit().putString(ITEMS, text).apply()
        return items
    }

    /** After somebody signed out. */
    fun forget() = kept.edit().clear().apply()

    suspend fun loadPicture(item: Started, width: Int): Bitmap? {
        val bytes = calls.readBytes("${item.picture ?: return null}?fillWidth=$width&fillHeight=${width * RATIO_HEIGHT / RATIO_WIDTH}&quality=80") ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private companion object {
        const val ITEMS = "items"
        const val LIMIT = 4
        const val RATIO_WIDTH = 16
        const val RATIO_HEIGHT = 9
    }
}
