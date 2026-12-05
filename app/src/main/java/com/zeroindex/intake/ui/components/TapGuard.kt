package com.zeroindex.intake.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role

/**
 * A click that a drag or fling can never become (Q22-2). Compose's tap detection treats a pointer-up as a tap even when the
 * up event arrives far from the down (a fast fling delivered as down, few moves, up, the last of them batched), because the
 * scroll container never saw a move past the touch slop. Here the gesture is watched on the initial pass: if the finger ended
 * farther than the touch slop from where it landed, the click is dropped.
 *
 * A tap that merely stops a running fling is left to the scroll container, which consumes that touch.
 */
fun Modifier.dragSafeClickable(role: Role = Role.Button, onClick: () -> Unit): Modifier = composed {
    val slop = LocalViewConfiguration.current.touchSlop
    var dragged by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(onClick)
    this
        .pointerInput(slop) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                dragged = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if ((change.position - down.position).getDistance() > slop) dragged = true
                    if (!change.pressed) break
                }
            }
        }
        .clickable(role = role) { if (!dragged) current() }
}
