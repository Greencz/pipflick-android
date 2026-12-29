package io.github.greencz.pipflick.player

import android.content.res.ColorStateList
import android.view.Menu
import android.widget.ImageButton
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import org.jellyfin.mobile.R
import org.jellyfin.mobile.databinding.PlayerCardBinding
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * The moon button with its menu, and the card in the corner of the film.
 */
class PlayerExtrasView(
    private val card: PlayerCardBinding,
    private val sleepButton: ImageButton,
    private val extras: PlayerExtras,
    private val onMenu: (isOpen: Boolean) -> Unit,
) {
    private val context = sleepButton.context
    private var isSmall = false

    init {
        sleepButton.setOnClickListener { openMenu() }
        showChoice()
    }

    /** The small window has no room for a card, and nobody can press it there */
    fun onSmallWindow(isSmall: Boolean) {
        this.isSmall = isSmall
        show(extras.card.value)
    }

    fun show(content: PlayerCard?) {
        card.root.isVisible = content != null && !isSmall
        showChoice()
        card.playerCardNo.isVisible = content != PlayerCard.Lost
        when (content) {
            is PlayerCard.Next -> {
                card.playerCardTitle.text = context.getString(R.string.next_in, seconds(content.startsIn))
                card.playerCardText.text = nameOf(content.item)
                yes(R.string.next_play) { extras.playNext() }
                no(R.string.next_stay) { extras.stay() }
            }
            is PlayerCard.Sleep -> {
                card.playerCardTitle.text = context.getString(R.string.sleep_soon, seconds(content.stopsIn))
                card.playerCardText.text = context.getString(R.string.sleep_soon_text)
                yes(R.string.sleep_more) { extras.sleep(SleepChoice.After(MORE)) }
                no(R.string.sleep_off) { extras.sleep(SleepChoice.Off) }
            }
            PlayerCard.Lost -> {
                card.playerCardTitle.setText(R.string.lost_title)
                card.playerCardText.setText(R.string.lost_text)
                yes(R.string.lost_try) { extras.tryAgain() }
            }
            null -> Unit
        }
    }

    private fun yes(text: Int, onClick: () -> Unit) {
        card.playerCardYes.setText(text)
        card.playerCardYes.setOnClickListener { onClick() }
    }

    private fun no(text: Int, onClick: () -> Unit) {
        card.playerCardNo.setText(text)
        card.playerCardNo.setOnClickListener { onClick() }
    }

    private fun showChoice() {
        val isOn = extras.sleepChoice != SleepChoice.Off
        val color = ContextCompat.getColor(context, if (isOn) R.color.jellyfin_accent else android.R.color.white)
        sleepButton.imageTintList = ColorStateList.valueOf(color)
        sleepButton.contentDescription = context.getString(if (isOn) R.string.sleep_is_on else R.string.sleep_title)
    }

    private fun openMenu() {
        val popup = PopupMenu(context, sleepButton)
        extras.sleepLeft?.let { left ->
            val minutes = ((left + SleepTimer.MINUTE - 1) / SleepTimer.MINUTE).toInt()
            val words = context.resources.getQuantityString(R.plurals.sleep_left, minutes, minutes)
            popup.menu.add(Menu.NONE, Menu.NONE, Menu.NONE, words).isEnabled = false
        }
        CHOICES.forEachIndexed { index, choice ->
            val words = when (choice) {
                SleepChoice.Off -> context.getString(R.string.sleep_none)
                SleepChoice.EndOfThis -> context.getString(R.string.sleep_end)
                is SleepChoice.After -> context.resources.getQuantityString(R.plurals.sleep_after, choice.minutes, choice.minutes)
            }
            popup.menu.add(GROUP, index + 1, Menu.NONE, words).isChecked = choice == extras.sleepChoice
        }
        popup.menu.setGroupCheckable(GROUP, true, true)
        popup.menu.findItem(CHOICES.indexOf(extras.sleepChoice) + 1)?.isChecked = true
        popup.setOnMenuItemClickListener { item ->
            CHOICES.getOrNull(item.itemId - 1)?.let(extras::sleep)
            showChoice()
            true
        }
        popup.setOnDismissListener { onMenu(false) }
        onMenu(true)
        popup.show()
    }

    private fun seconds(milliseconds: Long): Int = ((milliseconds + SECOND - 1) / SECOND).toInt()

    private fun nameOf(item: BaseItemDto): String {
        val season = item.parentIndexNumber
        val episode = item.indexNumber
        val number = if (season != null && episode != null) "$season×$episode" else null
        return listOfNotNull(number, item.name).joinToString("  ")
    }

    private companion object {
        const val GROUP = 1
        const val MORE = 15
        const val SECOND = 1000L
        val CHOICES = listOf(SleepChoice.Off, SleepChoice.EndOfThis) + listOf(15, 30, 45, 60, 90).map { SleepChoice.After(it) }
    }
}
