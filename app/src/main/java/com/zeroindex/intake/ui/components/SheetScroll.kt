package com.zeroindex.intake.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import com.zeroindex.intake.domain.training.SheetScrollRule

/**
 * For a long list inside a ModalBottomSheet: scroll and fling the list could not use at its end stay with the list, so they
 * never reach the sheet's own drag/settle. Pulling down from the top still reaches the sheet, so swipe-to-dismiss works.
 * Put it on the list, or on a container directly around it.
 */
@Composable
fun Modifier.sheetListScrollGuard(): Modifier {
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                Offset(0f, SheetScrollRule.swallow(available.y))

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                Velocity(0f, SheetScrollRule.swallow(available.y))
        }
    }
    return nestedScroll(connection)
}
