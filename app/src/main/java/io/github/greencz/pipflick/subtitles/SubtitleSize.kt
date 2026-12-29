package io.github.greencz.pipflick.subtitles

/** How large subtitles are and where they stand. On the same phone they are as large as on the page. */
object SubtitleSize {
    /** The width of a phone that is held upright, in dp */
    private const val NARROW = 600
    private const val STANDARD_NARROW = 22f
    private const val STANDARD_WIDE = 34f

    /** A small window has no room for what somebody chose for the whole screen */
    private const val SMALL_WINDOW = 300
    private const val SMALL_WINDOW_SHARE = 0.05f

    private const val EDGE = 0.08f

    /** In dp, like the width */
    fun of(width: Float, percent: Int): Float = when {
        width < SMALL_WINDOW -> width * SMALL_WINDOW_SHARE
        width <= NARROW -> STANDARD_NARROW * percent / 100
        else -> STANDARD_WIDE * percent / 100
    }

    fun widthShare(width: Float): Float = if (width <= NARROW) 0.92f else 0.8f

    /** What is left of the height stands above and below the text, so that it never leaves the picture */
    fun top(height: Float, textHeight: Float, percent: Int): Float {
        val left = height * (1 - 2 * EDGE) - textHeight
        return if (left < 0) (height - textHeight).coerceAtLeast(0f) / 2 else height * EDGE + left * (100 - percent) / 100
    }
}
