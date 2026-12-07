package com.zeroindex.intake.ui.screens.body

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.repository.BodyRepository
import com.zeroindex.intake.data.repository.TdeeRepository
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BodyMetricsUiState(val settings: AppSettings = AppSettings())

@HiltViewModel
class BodyMetricsViewModel @Inject constructor(
    private val bodyRepository: BodyRepository,
    private val tdeeRepository: TdeeRepository,
    private val autoTargets: com.zeroindex.intake.data.profile.AutoTargets,
    private val photos: com.zeroindex.intake.data.photos.ProgressPhotoRepository,
    private val clock: com.zeroindex.intake.domain.time.Clock,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    /** Set when the chosen progress photo could not be read; nothing was saved then. */
    val photoError = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun captureFile(): java.io.File = photos.newCaptureFile()
    fun clearPhotoError() { photoError.value = false }


    val uiState: StateFlow<BodyMetricsUiState> = settingsRepository.settings
        .map { BodyMetricsUiState(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BodyMetricsUiState(),
        )

    /**
     * Converts at the edge (SPEC §3.5) and then nudges the TDEE estimate, since
     * a new weigh-in is exactly what changes it.
     */
    fun save(
        displayWeight: Double,
        bodyFatPercent: Double?,
        displayWaist: Double?,
        displayChest: Double?,
        displayArm: Double?,
        displayThigh: Double?,
        displayHip: Double?,
        notes: String?,
        photoUri: android.net.Uri? = null,
        photoAngle: com.zeroindex.intake.domain.photos.PhotoAngle = com.zeroindex.intake.domain.photos.PhotoAngle.FRONT,
        onSaved: () -> Unit,
    ) = viewModelScope.launch {
        val settings = uiState.value.settings
        // The screen already refuses an implausible weight; this is the backstop so one can never be stored from here.
        val weightKg = settings.weightUnit.toKg(displayWeight)
        if (!com.zeroindex.intake.domain.units.BodyWeight.isPlausibleKg(weightKg)) return@launch
        // The optional progress photo is stored with the weigh-in's own timestamp (that is the link between the two).
        // It goes first: if the picture cannot be read nothing is saved and the person can remove it or pick another.
        val measuredAt = clock.nowMillis()
        if (photoUri != null) {
            val ok = photos.add(photoUri, photoAngle, com.zeroindex.intake.domain.photos.WeighInPhoto.takenAtFor(measuredAt))
            if (!ok) { photoError.value = true; return@launch }
        }
        bodyRepository.save(
            weightKg = weightKg,
            measuredAt = measuredAt,
            bodyFatPercent = bodyFatPercent,
            waistCm = displayWaist?.let { settings.lengthUnit.toCm(it) },
            chestCm = displayChest?.let { settings.lengthUnit.toCm(it) },
            armCm = displayArm?.let { settings.lengthUnit.toCm(it) },
            thighCm = displayThigh?.let { settings.lengthUnit.toCm(it) },
            hipCm = displayHip?.let { settings.lengthUnit.toCm(it) },
            notes = notes,
        )
        tdeeRepository.recalculate()
        autoTargets.refresh()
        onSaved()
    }
}
