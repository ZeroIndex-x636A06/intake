package com.zeroindex.intake.domain.settings

/**
 * When a Settings row puts its control under the text instead of beside it. The rule is about widths only, so it holds for
 * any control: a row never leaves its text a narrow strip.
 */
object SettingRowLayout {
    /** The text keeps at least this share of the row when the control sits beside it. */
    const val MIN_TEXT_SHARE = 0.6f
    private const val SHARE_TENTHS = 6

    /** Gap kept between the text and the control, in the same unit as the widths. */
    fun stackControl(rowWidth: Int, controlWidth: Int, gap: Int = 0): Boolean {
        if (rowWidth <= 0) return false
        // Whole numbers, so a share that lands exactly on the limit does not depend on float rounding.
        return (rowWidth - controlWidth - gap) * 10L < rowWidth.toLong() * SHARE_TENTHS
    }
}
