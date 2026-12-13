package com.zeroindex.intake.domain.onboarding

/**
 * The maths behind the tour's moving outline, free of Compose types so it can be unit-tested.
 *
 * The outline is drawn at [displayed]: the target's live rectangle (read every frame, so it rides along with a scrolling list)
 * blended from where the outline was when the step changed. The blend runs 0 to 1 over the step's animation, so position and
 * size move together, while the live rectangle keeps moving under it.
 */
object TourRects {
    /** The rectangle [t] of the way from [from] to [to]; [t] is clamped to 0..1. Position and size blend at the same rate. */
    fun lerp(from: PxRect, to: PxRect, t: Float): PxRect {
        val f = t.coerceIn(0f, 1f)
        return PxRect(
            from.left + (to.left - from.left) * f,
            from.top + (to.top - from.top) * f,
            from.right + (to.right - from.right) * f,
            from.bottom + (to.bottom - from.bottom) * f,
        )
    }

    /** The smallest rectangle that holds every one of [rects]; null for none. A target made of several parts is drawn as this. */
    fun union(rects: Collection<PxRect>): PxRect? =
        rects.reduceOrNull { a, b -> PxRect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }

    /** [rect] grown by [amount] on every side. */
    fun inflate(rect: PxRect, amount: Float): PxRect =
        PxRect(rect.left - amount, rect.top - amount, rect.right + amount, rect.bottom + amount)

    /**
     * What to draw. [live] is the target's bounds right now (null if it is not laid out), [from] is the outline where the step
     * began (null for the first outline), [t] is the animation progress.
     * - No target yet: keep showing [from] so the outline does not vanish mid-scroll.
     * - No starting point: sit on the target.
     * - Otherwise blend from [from] to the live rectangle.
     */
    fun displayed(from: PxRect?, live: PxRect?, t: Float): PxRect? = when {
        live == null -> from
        from == null -> live
        else -> lerp(from, live, t)
    }

    /** The corner radius for the outline: [maxCorner], but never more than half the shorter side. */
    fun corner(rect: PxRect, maxCorner: Float): Float = minOf(maxCorner, minOf(rect.width, rect.height) / 2f).coerceAtLeast(0f)
}
