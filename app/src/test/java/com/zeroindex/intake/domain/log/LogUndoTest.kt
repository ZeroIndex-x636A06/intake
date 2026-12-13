package com.zeroindex.intake.domain.log

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LogUndoTest {
    @Test
    fun `a food undoes its food row only`() {
        assertThat(LogUndoTarget.food("f1").steps()).containsExactly(LogUndoTarget.Step(LogUndoTarget.Kind.FOOD_LOG, "f1"))
    }

    @Test
    fun `water undoes its hydration row only`() {
        assertThat(LogUndoTarget.water("h1").steps()).containsExactly(LogUndoTarget.Step(LogUndoTarget.Kind.HYDRATION, "h1"))
    }

    @Test
    fun `a drink with nutrition undoes the hydration row and its food row`() {
        assertThat(LogUndoTarget.drink("h1", "f1").steps()).containsExactly(
            LogUndoTarget.Step(LogUndoTarget.Kind.HYDRATION, "h1"),
            LogUndoTarget.Step(LogUndoTarget.Kind.FOOD_LOG, "f1"),
        ).inOrder()
        assertThat(LogUndoTarget.drink("h1", null).steps()).hasSize(1)
    }

    @Test
    fun `an empty target does nothing`() {
        assertThat(LogUndoTarget().steps()).isEmpty()
    }

    @Test
    fun `an undo asked before the write finishes waits for its ids`() = runTest {
        val token = LogUndoToken()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { token.await() }
        assertThat(waiting.isCompleted).isFalse()
        token.complete(LogUndoTarget.drink("h1", "f1"))
        assertThat(waiting.await().hydrationId).isEqualTo("h1")
        assertThat(token.isReady).isTrue()
    }
}
