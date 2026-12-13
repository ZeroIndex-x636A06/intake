package com.zeroindex.intake.domain.display

/** One display mode as the platform reports it (Display.Mode): its id, resolution and refresh rate. */
data class DisplayModeInfo(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Which display mode the app asks for. Many phones (Samsung especially) keep an app at 60 Hz unless it asks for more.
 *
 * Picks, among the modes with the SAME resolution as the current one (so the screen never switches resolution), the one with
 * the highest refresh rate. Returns 0, meaning "no preference, the system default", when battery saver is on, when the current
 * mode is unknown, or when no mode beats the current one.
 */
object RefreshRatePolicy {
    fun choose(modes: List<DisplayModeInfo>, currentModeId: Int, powerSave: Boolean): Int {
        if (powerSave) return 0
        val current = modes.firstOrNull { it.id == currentModeId } ?: return 0
        val best = modes
            .filter { it.width == current.width && it.height == current.height }
            .maxByOrNull { it.refreshRate } ?: return 0
        return if (best.refreshRate > current.refreshRate + 0.5f) best.id else 0
    }
}
