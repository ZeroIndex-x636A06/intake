package com.zeroindex.intake.domain.motion

/**
 * Where the floating rest bubble sits relative to its floating place at the bottom of the list. The list ends in a slot as
 * tall as the bubble; while that slot is below the floating place the bubble floats (offset 0), and once scrolled higher the
 * bubble follows it, so at the end of the list it is in the list. All values are pixels from the top of the list viewport.
 */
object RestBubbleDock {
    /** 0 while floating, negative (up) once the end slot is above [floatingTop]. */
    fun offset(slotTop: Int, floatingTop: Int): Int = minOf(0, slotTop - floatingTop)

    /** Opacity of the bubble fill where there is no blur (below API 31): nearly opaque so text behind it cannot show through. */
    const val FALLBACK_ALPHA = 0.96f

    /** Top of the floating bubble: [viewport] tall list, bubble [bubbleHeight] tall, [margin] kept free under it. */
    fun floatingTop(viewport: Int, bubbleHeight: Int, margin: Int): Int = viewport - bubbleHeight - margin
}
