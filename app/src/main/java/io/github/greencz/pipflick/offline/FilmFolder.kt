package io.github.greencz.pipflick.offline

import android.content.Context
import android.net.Uri
import androidx.core.net.toFile
import androidx.documentfile.provider.DocumentFile
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Where films are on the phone when nobody chose a folder: in the place that belongs to the app. It needs no permission, and
 * Android deletes it together with the app.
 */
object FilmFolder {
    private const val LONGEST = 80
    private const val ID = 8
    private val NOT_IN_A_NAME = Regex("""[\\/:*?"<>|\p{Cntrl}\s]+""")

    fun own(context: Context): DocumentFile? = context.getExternalFilesDir("films")?.let(DocumentFile::fromFile)

    fun fileAt(context: Context, uri: Uri): DocumentFile? = when (uri.scheme) {
        "file" -> DocumentFile.fromFile(uri.toFile())
        else -> DocumentFile.fromSingleUri(context, uri)
    }

    /**
     * A name for the folder of one film. Two episodes are often both called "Episode 1", and not every sign may be in a name.
     */
    fun nameFor(item: BaseItemDto): String {
        val season = item.parentIndexNumber
        val episode = item.indexNumber
        val number = if (season != null && episode != null) "S${season}E$episode" else null
        return nameFor(listOfNotNull(item.seriesName, number, item.name), item.id.toString())
    }

    fun nameFor(parts: List<String>, id: String): String {
        val words = parts.joinToString(" ").replace(NOT_IN_A_NAME, " ").trim().take(LONGEST).trim(' ', '.')
        return "$words [${id.take(ID)}]".trim()
    }
}
