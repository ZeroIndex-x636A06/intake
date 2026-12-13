package com.zeroindex.intake.domain.onboarding

/** A rectangle in pixels, free of Android and Compose types so the placement can be unit-tested. */
data class PxRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class PxPoint(val x: Float, val y: Float)

/**
 * Where the tour bubble goes relative to the highlighted target, and how far to scroll to make room for it.
 *
 * Everything works inside a band: [bandTop] is the lowest y the bubble or target may use at the top (under the status bar and
 * the pinned top bar) and [bandBottom] the highest y at the bottom (above the dock, or the system bar when there is none).
 *
 * - The bubble never overlaps the outline. It goes in the larger free space above or below the target.
 * - A tall, narrow target (the vertical rail on a wide screen) gets the bubble beside it when there is room.
 * - If neither side has room for the bubble, the target is too tall for the screen: the outline is limited to the part
 *   of it that leaves room, and the bubble sits below that part ([Spot.visible]).
 * - Above and below, the bubble is always centred horizontally, so every step has the same side margins.
 *
 * [decide] is called once, from the target's final settled position, and its [Spot.side] is kept for the step. [position]
 * is then a pure function of that spot and the bubble's size, so the bubble cannot flip sides while the outline moves.
 */
object BubblePlacement {
    enum class Side { ABOVE, BELOW, RIGHT, LEFT }

    /** [side] is where the bubble goes; [visible] is the part of the target to outline (all of it unless [clipped]). */
    data class Spot(val side: Side, val visible: PxRect, val clipped: Boolean = false)

    /** The least height of a clipped outline worth drawing; below this the bubble overlaps instead. */
    private const val MIN_VISIBLE = 64f

    fun decide(
        target: PxRect,
        bandTop: Float,
        bandBottom: Float,
        screenWidth: Float,
        bubbleWidth: Float,
        bubbleHeight: Float,
        gap: Float,
        margin: Float,
    ): Spot {
        if (target.height > target.width * 2f) {
            val roomRight = screenWidth - target.right
            val roomLeft = target.left
            val need = bubbleWidth + gap + margin
            if (roomRight >= need) return Spot(Side.RIGHT, target)
            if (roomLeft >= need) return Spot(Side.LEFT, target)
        }
        val need = bubbleHeight + gap
        val below = bandBottom - target.bottom
        val above = target.top - bandTop
        val fitsBelow = below >= need
        val fitsAbove = above >= need
        return when {
            fitsBelow && (!fitsAbove || below >= above) -> Spot(Side.BELOW, target)
            fitsAbove -> Spot(Side.ABOVE, target)
            else -> {
                // Too tall for either side: outline the top of it, down to where the bubble starts.
                val top = maxOf(target.top, bandTop)
                val bottom = bandBottom - bubbleHeight - gap
                if (bottom - top >= MIN_VISIBLE) Spot(Side.BELOW, target.copy(top = top, bottom = minOf(target.bottom, bottom)), clipped = true)
                else Spot(Side.BELOW, target)
            }
        }
    }

    /** The bubble's top-left corner for [spot]. Kept inside the band and the screen's side margins. */
    fun position(
        spot: Spot,
        screenWidth: Float,
        bubbleWidth: Float,
        bubbleHeight: Float,
        bandTop: Float,
        bandBottom: Float,
        gap: Float,
        margin: Float,
    ): PxPoint {
        val minX = margin
        val maxX = (screenWidth - bubbleWidth - margin).coerceAtLeast(minX)
        val minY = bandTop
        val maxY = (bandBottom - bubbleHeight).coerceAtLeast(minY)
        val t = spot.visible
        return when (spot.side) {
            Side.RIGHT -> PxPoint((t.right + gap).coerceIn(minX, maxX), (t.centerY - bubbleHeight / 2f).coerceIn(minY, maxY))
            Side.LEFT -> PxPoint((t.left - gap - bubbleWidth).coerceIn(minX, maxX), (t.centerY - bubbleHeight / 2f).coerceIn(minY, maxY))
            Side.BELOW -> PxPoint(centredX(screenWidth, bubbleWidth, margin), (t.bottom + gap).coerceIn(minY, maxY))
            Side.ABOVE -> PxPoint(centredX(screenWidth, bubbleWidth, margin), (t.top - gap - bubbleHeight).coerceIn(minY, maxY))
        }
    }

    /** The same x for every above/below placement: the bubble in the middle of the screen. */
    fun centredX(screenWidth: Float, bubbleWidth: Float, margin: Float): Float =
        ((screenWidth - bubbleWidth) / 2f).coerceAtLeast(margin.coerceAtMost(screenWidth / 2f))

    /**
     * The vertical shift (positive moves the target up, like a scroll) that leaves room for the bubble next to [target].
     * - Zero when the target is inside the band and one side already has room, so a card that is fine never moves.
     * - When the target and the bubble fit in the band together, the pair is centred in it (bubble below the target).
     * - Otherwise the target's top is aligned to the band's top and the outline is clipped (see [decide]).
     */
    fun scrollShift(target: PxRect, bandTop: Float, bandBottom: Float, bubbleHeight: Float, gap: Float): Float {
        val need = bubbleHeight + gap
        val band = bandBottom - bandTop
        val inside = target.top >= bandTop && target.bottom <= bandBottom
        if (inside && (bandBottom - target.bottom >= need || target.top - bandTop >= need)) return 0f
        if (target.height + need <= band) return target.top - (bandTop + (band - target.height - need) / 2f)
        return target.top - bandTop
    }
}
