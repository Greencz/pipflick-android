package io.github.greencz.pipflick.subtitles

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.PlayerView

/**
 * Draws subtitles the way somebody chose. The player's own view cannot make an outline thicker, and stays for subtitles
 * that are pictures or keep their own look.
 */
class SubtitleLookView(context: Context, private val look: SubtitleLook) : View(context), Player.Listener {
    private val density = resources.displayMetrics.density
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(FONTS[look.font] ?: "sans-serif", if (look.isBold) Typeface.BOLD else Typeface.NORMAL)
        strokeJoin = Paint.Join.ROUND
    }
    private val textColor = Color.parseColor(look.color)
    private val outlineColor = Color.parseColor(look.outlineColor)
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(Color.parseColor(look.backgroundColor), look.background * 255 / 100)
    }

    private var playerView: PlayerView? = null
    private var player: Player? = null
    private var text: CharSequence = ""
    private var layout: StaticLayout? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Below the controls and above the picture */
    fun attach(to: PlayerView) {
        val own = to.subtitleView ?: return
        val parent = own.parent as? FrameLayout ?: return
        playerView = to
        parent.addView(this, parent.indexOfChild(own) + 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun follow(next: Player?) {
        player?.removeListener(this)
        player = next
        next?.addListener(this)
        show(next?.currentCues)
    }

    override fun onCues(cueGroup: CueGroup) = show(cueGroup)

    override fun onTracksChanged(tracks: Tracks) = show(player?.currentCues)

    private fun show(group: CueGroup?) {
        val lines = group?.cues.orEmpty().mapNotNull { it.text?.trim() }.filter { it.isNotEmpty() && !isDrawing(it) }
        val isOurs = lines.isNotEmpty() && (look.isForStyled || player?.let(::isStyled) != true)
        playerView?.subtitleView?.visibility = if (isOurs) INVISIBLE else VISIBLE
        val next = if (isOurs) lines.map(::keepSlant).joinTo(SpannableStringBuilder(), "\n") else ""
        if (next == text) return
        text = next
        layout = null
        invalidate()
    }

    /** Italics say something, colours and sizes of the file are what the chosen look replaces */
    private fun keepSlant(line: CharSequence): CharSequence {
        if (line !is Spanned) return line
        val plain = SpannableString(line.toString())
        line.getSpans(0, line.length, StyleSpan::class.java).filter { it.style and Typeface.ITALIC != 0 }.forEach {
            plain.setSpan(StyleSpan(Typeface.ITALIC), line.getSpanStart(it), line.getSpanEnd(it), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return plain
    }

    private fun isStyled(player: Player) = player.currentTracks.groups.any { group ->
        group.type == C.TRACK_TYPE_TEXT && (0 until group.length).any { i ->
            val format = group.getTrackFormat(i)
            group.isTrackSelected(i) && (format.sampleMimeType == MimeTypes.TEXT_SSA || format.codecs == MimeTypes.TEXT_SSA)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layout = null
    }

    private fun makeLayout(): StaticLayout {
        paint.textSize = SubtitleSize.of(width / density, look.size) * density
        val room = (width * SubtitleSize.widthShare(width / density) - 2 * paint.textSize * PADDING_SIDE).toInt().coerceAtLeast(1)
        @Suppress("DEPRECATION")
        return StaticLayout(text, paint, room, Layout.Alignment.ALIGN_CENTER, LINE_SPACING, 0f, true)
    }

    override fun onDraw(canvas: Canvas) {
        if (text.isEmpty() || width == 0 || height == 0) return
        val layout = layout ?: makeLayout().also { layout = it }
        val em = paint.textSize
        val top = SubtitleSize.top(height.toFloat(), layout.height + 2 * em * PADDING_TOP, look.height)

        if (look.background > 0) {
            val half = (0 until layout.lineCount).maxOf(layout::getLineWidth) / 2 + em * PADDING_SIDE
            val corner = em * CORNER
            canvas.drawRoundRect(width / 2f - half, top, width / 2f + half, top + layout.height + 2 * em * PADDING_TOP, corner, corner, boxPaint)
        }
        canvas.withTranslation((width - layout.width) / 2f, top + em * PADDING_TOP) {
            if (look.outline > 0) {
                paint.style = Paint.Style.STROKE
                // Half of it is hidden below the letters
                paint.strokeWidth = 2 * look.outline * OUTLINE_STEP * em
                paint.color = outlineColor
                layout.draw(this)
            }
            paint.style = Paint.Style.FILL
            paint.color = textColor
            layout.draw(this)
        }
    }

    private companion object {
        /** The same as on the page, see subtitleLook.ts and style.scss of the web player */
        const val OUTLINE_STEP = 0.018f
        const val PADDING_SIDE = 0.4f
        const val PADDING_TOP = 0.1f
        const val CORNER = 0.15f
        const val LINE_SPACING = 1.1f
        val FONTS = mapOf(
            "print" to "serif",
            "typewriter" to "serif-monospace",
            "console" to "monospace",
            "casual" to "casual",
            "cursive" to "cursive",
            "smallcaps" to "sans-serif-smallcaps",
        )
    }
}
