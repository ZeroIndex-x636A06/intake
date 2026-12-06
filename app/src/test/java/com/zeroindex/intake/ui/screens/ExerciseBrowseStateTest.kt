package com.zeroindex.intake.ui.screens

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.ui.screens.train.browseStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExerciseBrowseStateTest {
    private fun ex(name: String) = ExerciseEntity(name = name, primaryMuscle = "chest", createdAt = 1L, updatedAt = 1L)

    @Test
    fun emitsFullListWithEmptyQueryAndNoUserInput() = runTest {
        val catalog = listOf(ex("Bench Press"), ex("Squat"), ex("Deadlift"))
        val filters = MutableStateFlow<Array<Any?>>(arrayOf("", null, null, false, false))
        val state = browseStateFlow(flowOf(catalog), flowOf(catalog), filters, flowOf(AppSettings())).first()
        assertThat(state.loaded).isTrue()
        assertThat(state.query).isEmpty()
        assertThat(state.shown.map { it.name }).containsExactly("Bench Press", "Squat", "Deadlift")
        assertThat(state.total).isEqualTo(3)
    }

    @Test
    fun emptyCatalogIsLoadedNotLoading() = runTest {
        val filters = MutableStateFlow<Array<Any?>>(arrayOf("", null, null, false, false))
        val state = browseStateFlow(flowOf(emptyList()), flowOf(emptyList()), filters, flowOf(AppSettings())).first()
        assertThat(state.loaded).isTrue()
        assertThat(state.shown).isEmpty()
    }
}
