package com.zeroindex.intake.ui.screens.cardio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.zeroindex.intake.data.cardio.CardioDraft
import com.zeroindex.intake.data.cardio.CardioRepository
import com.zeroindex.intake.data.db.entity.CardioSessionEntity
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.cardio.CardioFigures
import com.zeroindex.intake.domain.cardio.CardioType
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CardioUiState(
    val loaded: Boolean = false,
    /** The record being viewed or edited; null for a new one. */
    val row: CardioSessionEntity? = null,
    val settings: AppSettings = AppSettings(),
)

/** One cardio session: the live timer, the entry form and the editor. [Route.Cardio] with no id opens a blank new one. */
@HiltViewModel
class CardioViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CardioRepository,
    settingsRepository: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {
    private val cardioId: String? = savedStateHandle.toRoute<Route.Cardio>().cardioId

    val state: StateFlow<CardioUiState> = combine(
        cardioId?.let { repository.observe(it) } ?: flowOf(null),
        settingsRepository.settings,
    ) { row, settings -> CardioUiState(true, row, settings) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardioUiState())

    fun today(): LocalDate = clock.today()
    fun nowMillis(): Long = clock.nowMillis()
    fun zone() = clock.zone()

    /** Starts the timer (or resumes the one already running) and reports its id. */
    fun startTimer(type: CardioType, onStarted: (String) -> Unit) {
        viewModelScope.launch { onStarted(repository.startTimer(type).id) }
    }

    fun stopTimer() {
        val id = cardioId ?: return
        viewModelScope.launch { repository.stopTimer(id) }
    }

    fun save(figures: CardioFigures, notes: String?, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.save(CardioDraft(cardioId, figures, notes))
            onDone()
        }
    }

    /** Deletes (hides) the record, or throws away a timer that was started by mistake. */
    fun delete(onDone: () -> Unit) {
        val id = cardioId ?: return onDone()
        viewModelScope.launch {
            repository.delete(id)
            onDone()
        }
    }
}
