package io.github.greencz.pipflick.home

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.greencz.pipflick.links.LinkOpener
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.R

/** What appears when somebody holds the icon of the app. */
class Shortcuts(private val context: Context) {
    fun update(items: List<Started>) {
        val last = items.firstOrNull()
        val shortcuts = listOfNotNull(
            last?.let {
                make("continue", R.drawable.shortcut_continue, context.getString(R.string.shortcut_continue, it.title)) { putExtra(LinkOpener.EXTRA_PLAY, it.id) }
            },
            make("together", R.drawable.shortcut_together, context.getString(R.string.shortcut_together)) { putExtra(LinkOpener.EXTRA_ROUTE, "/together") },
            make("search", R.drawable.shortcut_search, context.getString(R.string.shortcut_search)) { putExtra(LinkOpener.EXTRA_ROUTE, "/search") },
            make("downloads", R.drawable.shortcut_downloads, context.getString(R.string.offline_downloads)) { putExtra(LinkOpener.EXTRA_DOWNLOADS, true) },
        )
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    private fun make(id: String, icon: Int, label: String, change: Intent.() -> Unit) = ShortcutInfoCompat.Builder(context, id)
        .setShortLabel(label)
        .setIcon(IconCompat.createWithResource(context, icon))
        .setIntent(Intent(context, MainActivity::class.java).setAction("shortcut:$id").apply(change))
        .build()
}
