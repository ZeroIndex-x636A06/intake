package com.zeroindex.intake.domain.training

/** A finished workout that holds no sets is not kept. */
object EmptyWorkout {
    fun discardOnDone(setCount: Int): Boolean = setCount <= 0
}
