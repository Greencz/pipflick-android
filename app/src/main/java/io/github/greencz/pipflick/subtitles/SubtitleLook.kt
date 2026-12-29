package io.github.greencz.pipflick.subtitles

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * How somebody wants subtitles to look. The page of the server has the settings for it and says what they are, see
 * subtitleLook.ts there. Sizes and strengths are in percent.
 */
@Serializable
data class SubtitleLook(
    val size: Int = 100,
    val color: String = WHITE,
    /** How strong the background is, 0 is none */
    val background: Int = 0,
    val backgroundColor: String = BLACK,
    /** How thick, 0 is none */
    val outline: Int = 2,
    val outlineColor: String = BLACK,
    val isBold: Boolean = false,
    val font: String = "plain",
    /** 0 is the bottom of the picture, 100 the top */
    val height: Int = 0,
    /** Subtitles that bring a look of their own get this one instead */
    val isForStyled: Boolean = false,
) {
    /** What comes from a newer page may be more than this app can draw */
    fun clean() = copy(
        size = size.coerceIn(MIN_SIZE, MAX_SIZE),
        color = color.takeIf(COLOR::matches) ?: WHITE,
        background = background.coerceIn(0, 100),
        backgroundColor = backgroundColor.takeIf(COLOR::matches) ?: BLACK,
        outline = outline.coerceIn(0, MAX_OUTLINE),
        outlineColor = outlineColor.takeIf(COLOR::matches) ?: BLACK,
        height = height.coerceIn(0, 100),
    )

    companion object {
        const val MIN_SIZE = 50
        const val MAX_SIZE = 300
        const val MAX_OUTLINE = 5
        private const val WHITE = "#ffffff"
        private const val BLACK = "#000000"
        private val COLOR = Regex("#[0-9a-fA-F]{6}")
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun read(text: String?): SubtitleLook = try {
            text?.let { json.decodeFromString<SubtitleLook>(it).clean() } ?: SubtitleLook()
        } catch (_: SerializationException) {
            SubtitleLook()
        }
    }
}

/** Kept on the phone, because a film that is here also plays without the server. */
class SubtitleLookStore(context: Context) {
    private val kept = context.getSharedPreferences("pipflick_subtitles", Context.MODE_PRIVATE)

    val look: SubtitleLook get() = SubtitleLook.read(kept.getString(LOOK, null))

    fun keep(text: String) = kept.edit { putString(LOOK, text) }

    private companion object {
        const val LOOK = "look"
    }
}

private val DRAWING = Regex("""m( -?[\d.]+){2} [mnlbspc]\b.*""", RegexOption.DOT_MATCHES_ALL)

/** Styled subtitles can carry shapes; without their own look only the code of the shape would be left */
fun isDrawing(line: CharSequence) = DRAWING.matches(line)
