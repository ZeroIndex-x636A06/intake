package com.zeroindex.intake.ui.screens.cardio

import androidx.compose.ui.graphics.vector.ImageVector
import com.zeroindex.intake.domain.cardio.CardioType
import com.zeroindex.intake.ui.theme.IntakeIcons

/** The icon for a cardio type: runs and walks share one, hikes get the mountain, and the rest a heartbeat line. */
fun cardioIcon(type: CardioType): ImageVector = when (type) {
    CardioType.RUN, CardioType.WALK -> IntakeIcons.Run
    CardioType.HIKE -> IntakeIcons.Mountain
    CardioType.CYCLE -> IntakeIcons.Bike
    CardioType.SWIM -> IntakeIcons.Swim
    CardioType.ROW, CardioType.ELLIPTICAL, CardioType.OTHER -> IntakeIcons.Pulse
}
