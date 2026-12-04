package com.zeroindex.intake.ui.screens.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.db.entity.SetLogEntity
import com.zeroindex.intake.data.db.entity.WorkoutSessionEntity
import com.zeroindex.intake.data.repository.ExercisePrescription
import com.zeroindex.intake.data.repository.TrainingRepository
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.training.WorkoutPauseStore
import com.zeroindex.intake.domain.training.BestSet
import com.zeroindex.intake.domain.training.RepTarget
import com.zeroindex.intake.domain.training.UpNext
import com.zeroindex.intake.domain.training.UpNextExercise
import com.zeroindex.intake.domain.training.UpNextSet
import com.zeroindex.intake.domain.training.SlotId
import com.zeroindex.intake.domain.training.equipment.EquipmentCheck
import com.zeroindex.intake.domain.training.WorkoutPause
import com.zeroindex.intake.domain.training.WorkoutSlots
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.training.PlateCalculator
import com.zeroindex.intake.domain.training.PlateLoad
import com.zeroindex.intake.domain.training.ExerciseRecordsCalc
import com.zeroindex.intake.domain.training.PrDetector
import com.zeroindex.intake.domain.training.PrKind
import com.zeroindex.intake.domain.training.Prescription
import com.zeroindex.intake.domain.training.RankedSwap
import com.zeroindex.intake.domain.training.SessionProgress
import com.zeroindex.intake.domain.training.SetResult
import com.zeroindex.intake.domain.training.SwapCandidate
import com.zeroindex.intake.domain.training.SwapRanking
import com.zeroindex.intake.domain.training.SwapWeight
import com.zeroindex.intake.domain.training.WarmupGenerator
import com.zeroindex.intake.domain.training.WarmupSet
import com.zeroindex.intake.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ActiveWorkoutUiState(
    val sessionId: String = "",
    val session: WorkoutSessionEntity? = null,
    val title: String = "Workout",
    val settings: AppSettings = AppSettings(),
    val prescriptions: List<ExercisePrescription> = emptyList(),
    val loggedSets: List<SetLogEntity> = emptyList(),
    /** Working sets of earlier sessions per exercise: what the live PR flag compares with. */
    val history: Map<String, List<SetResult>> = emptyMap(),
    /** Set id to the record it set (only sets that are one). */
    val records: Map<String, PrKind> = emptyMap(),
    /** "+ Add set" taps per workout entry this session (keyed by [slotKey]). */
    val extraRows: Map<String, Int> = emptyMap(),
    /** Rest length per workout entry (keyed by [slotKey]) chosen in this session only (0 is no timer); the program is not changed. */
    val restOverrides: Map<String, Int> = emptyMap(),
    /** Pause state of this workout's clock, or null when it was never paused. */
    val pause: WorkoutPause? = null,
    /** The exercise the person picked from Up next, or null to follow the first one with sets left. */
    val picked: Int? = null,
    val loading: Boolean = true,
    /** True when the session has no program day: exercises are picked as you go. */
    val isFreestyle: Boolean = false,
) {
    /** At least one working set has been logged. */
    val hasWorkingSets: Boolean get() = loggedSets.any { !it.isWarmup }

    /** The entries of the workout, in order. The same exercise can appear twice; each entry owns its own sets. */
    val slotIds: List<SlotId>
        get() = prescriptions.map { SlotId(it.programExercise?.id, it.exercise.id) }

    /** The logged sets of each entry, in entry order, each sorted by set number. */
    private val slotSets: List<List<SetLogEntity>> by lazy(LazyThreadSafetyMode.NONE) {
        WorkoutSlots.group(slotIds, loggedSets, { it.programExerciseId }, { it.exerciseId })
            .map { list -> list.sortedBy { it.setIndex } }
    }

    private val slots: List<SessionProgress.Slot>
        get() = prescriptions.mapIndexed { i, p ->
            SessionProgress.Slot(
                plannedSets = (p.prescription?.sets ?: 0) + (extraRows[slotKey(p)] ?: 0),
                loggedWorkingSets = slotSets.getOrNull(i).orEmpty().count { !it.isWarmup },
            )
        }

    /** The key of one entry for per-entry session state (extra rows, rest overrides). */
    fun slotKey(p: ExercisePrescription): String = SlotId(p.programExercise?.id, p.exercise.id).key

    /** Sets planned and logged for each entry, in entry order: what the workout's live notification draws as segments. */
    val entryProgress: List<com.zeroindex.intake.domain.task.EntryProgress>
        get() = slots.map { com.zeroindex.intake.domain.task.EntryProgress(it.plannedSets, it.loggedWorkingSets) }

    val totalSets: Int get() = SessionProgress.total(slots)
    val doneSets: Int get() = SessionProgress.done(slots)

    /** Index of the exercise shown expanded. */
    val currentIndex: Int
        get() = (picked ?: SessionProgress.currentIndex(slots)).coerceIn(0, maxOf(0, prescriptions.lastIndex))

    val current: ExercisePrescription? get() = prescriptions.getOrNull(currentIndex)

    /** Seconds of rest after a set of [p]: this session's choice, else the program's, else the exercise's own. */
    fun restSecFor(p: ExercisePrescription): Int =
        restOverrides[slotKey(p)] ?: p.programExercise?.restSec ?: p.exercise.defaultRestSec

    /** The next set still to do, with the plan's target numbers: what the rest strip shows as Up next. */
    val upNext: UpNextSet?
        get() = UpNext.find(
            prescriptions.mapIndexed { i, p ->
                val pr = p.prescription
                val amrap = pr != null && RepTarget.isAmrap(pr.repsMin, pr.repsMax)
                val last = BestSet.heaviest(p.lastSession, { it.weightKg }, { it.reps })
                UpNextExercise(
                    name = p.exercise.name,
                    loggedSetIndexes = slotSets.getOrNull(i).orEmpty().filter { !it.isWarmup }.map { it.setIndex }.toSet(),
                    plannedSets = (pr?.sets ?: 0) + (extraRows[slotKey(p)] ?: 0),
                    weightKg = pr?.weightKg?.takeIf { it > 0 } ?: last?.weightKg ?: 0.0,
                    reps = if (amrap) null else pr?.repsMin ?: last?.reps,
                    bodyweight = p.exercise.isBodyweight,
                    exerciseId = p.exercise.id,
                    programExerciseId = p.programExercise?.id,
                    photoPath = p.exercise.photoPath,
                )
            },
            currentIndex,
        )

    /**
     * "Needs a leg press, not in your equipment" for an exercise the person cannot do with the equipment they ticked, else
     * null. Never for bodyweight or unnamed equipment, and never until they have set their equipment (My equipment).
     */
    fun equipmentNote(p: ExercisePrescription): String? {
        val profile = settings.profile
        if (!EquipmentCheck.hasBeenSet(profile.equipmentItems)) return null
        return EquipmentCheck.note(p.exercise.name, p.exercise.equipment, profile.effectiveEquipmentItems)
    }

    /** The sets logged against workout entry [index] (not every set of that exercise: a repeated exercise has one entry each). */
    fun setsForSlot(index: Int): List<SetLogEntity> = slotSets.getOrNull(index).orEmpty()

    /** The sets logged against the entry [p]. */
    fun setsFor(p: ExercisePrescription): List<SetLogEntity> =
        setsForSlot(prescriptions.indexOfFirst { slotKey(it) == slotKey(p) })

    /** SPEC §10: which plates per side for a weight. */
    fun plateLoad(weightKg: Double): PlateLoad = PlateCalculator.calculate(
        targetKg = weightKg,
        barWeightKg = settings.barWeightKg,
        availablePlatesKg = settings.platesKgList,
    )

    fun warmups(weightKg: Double): List<WarmupSet> = WarmupGenerator.generate(
        workingWeightKg = weightKg,
        barWeightKg = settings.barWeightKg,
        incrementKg = settings.platesKgList.minOrNull()?.times(2) ?: 2.5,
    )
}

@HiltViewModel
class ActiveWorkoutViewModel @Inject constructor(
    private val repository: TrainingRepository,
    private val settingsRepository: SettingsRepository,
    private val pauseStore: WorkoutPauseStore,
    private val swapStore: com.zeroindex.intake.data.training.WorkoutSwapStore,
    private val messages: com.zeroindex.intake.ui.AppMessages,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val sessionId: String =
        savedStateHandle.toRoute<Route.ActiveWorkout>().sessionId

    private val prescriptions = MutableStateFlow<List<ExercisePrescription>>(emptyList())
    private val history = MutableStateFlow<Map<String, List<SetResult>>>(emptyMap())
    private val extraRows = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val picked = MutableStateFlow<Int?>(null)
    private val restOverrides = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val meta = MutableStateFlow(Triple<WorkoutSessionEntity?, String, Boolean>(null, "Workout", false))
    private val loading = MutableStateFlow(true)

    val uiState: StateFlow<ActiveWorkoutUiState> = combine(
        combine(repository.observeSets(sessionId), settingsRepository.settings) { sets, settings -> sets to settings },
        prescriptions,
        combine(history, extraRows, picked) { h, e, p -> Triple(h, e, p) },
        combine(meta, loading) { m, l -> m to l },
        combine(restOverrides, pauseStore.state) { r, p -> r to p },
    ) { (sets, settings), list, (hist, extra, pick), (m, isLoading), (rests, pauseState) ->
        ActiveWorkoutUiState(
            sessionId = sessionId,
            session = m.first,
            title = m.second,
            settings = settings,
            prescriptions = list,
            loggedSets = sets,
            history = hist,
            records = records(sets, hist),
            extraRows = extra,
            restOverrides = rests,
            pause = pauseState?.takeIf { it.sessionId == sessionId },
            picked = pick,
            loading = isLoading,
            isFreestyle = m.third,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ActiveWorkoutUiState(sessionId = sessionId),
    )

    private var liveJob: kotlinx.coroutines.Job? = null

    /** The session is ending: stop following the state and take the notification down first, so no late emission can post it again. */
    private fun endLive() {
        liveJob?.cancel()
        com.zeroindex.intake.timer.WorkoutLiveUpdate.clear(appContext, sessionId)
    }

    init {
        load()
        com.zeroindex.intake.timer.WorkoutLiveUpdate.begin(sessionId)
        // The workout's live notification follows the state: a post per change (a set, a pick, a pause), never per second.
        liveJob = viewModelScope.launch {
            uiState.map { s ->
                val session = s.session
                if (s.loading || session == null || session.finishedAt != null) null
                else com.zeroindex.intake.timer.WorkoutLiveUpdate.Snapshot(
                    sessionId = sessionId,
                    workoutName = s.title,
                    exercise = s.current?.exercise?.name,
                    exerciseId = s.current?.exercise?.id,
                    exercisePhotoPath = s.current?.exercise?.photoPath,
                    restSeconds = s.current?.let { s.restSecFor(it) } ?: 0,
                    restVibrate = s.settings.restTimerVibrate,
                    restSound = s.settings.restEndSound,
                    samsungNowBar = s.settings.samsungNowBar,
                    entries = s.entryProgress,
                    currentIndex = s.currentIndex,
                    next = s.upNext,
                    weightUnit = s.settings.weightUnit,
                    startedAtMs = session.startedAt,
                    pausedMs = s.pause?.pausedMs ?: 0L,
                    pausedSince = s.pause?.pausedSince,
                )
            }.distinctUntilChanged().collect { snap ->
                // Building the notification decodes the exercise's picture, so it must not run on the main thread: adding an
                // exercise with a photo made the workout screen stall for a moment.
                if (snap != null) withContext(Dispatchers.Default) { com.zeroindex.intake.timer.WorkoutLiveUpdate.update(appContext, snap) }
            }
        }
    }

    /** Which of the logged sets set a record, in the order they were done: earlier sets of the day count as history too. */
    private fun records(sets: List<SetLogEntity>, hist: Map<String, List<SetResult>>): Map<String, PrKind> {
        val out = mutableMapOf<String, PrKind>()
        sets.filter { !it.isWarmup }.groupBy { it.exerciseId }.forEach { (exerciseId, rows) ->
            val past = hist[exerciseId].orEmpty().toMutableList()
            val today = mutableListOf<SetResult>()
            val earlier = hist[exerciseId].orEmpty()
            rows.sortedBy { it.completedAt }.forEach { s ->
                var kind = PrDetector.check(s.weightKg, s.reps, past)
                val result = SetResult(s.weightKg, s.reps)
                // The fourth record, the best session volume, goes to the set that takes the day past the old best.
                if (kind == PrKind.NONE &&
                    ExerciseRecordsCalc.volumeRecord(earlier, today) == null &&
                    ExerciseRecordsCalc.volumeRecord(earlier, today + result) != null
                ) {
                    kind = PrKind.BEST_VOLUME
                }
                if (kind != PrKind.NONE) out[s.id] = kind
                past += result
                today += result
            }
        }
        return out
    }

    /** The phone's clock was set back past this workout's start: moves the start to now so the timer counts again (Q8-10). */
    fun reanchorClock(wallNow: Long = System.currentTimeMillis()) = viewModelScope.launch {
        val session = repository.reanchorClock(sessionId, wallNow) ?: return@launch
        meta.value = meta.value.copy(first = session)
    }

    private fun load() = viewModelScope.launch {
        val session = repository.reanchorClock(sessionId, System.currentTimeMillis()) ?: repository.session(sessionId)
        val dayId = session?.programDayId
        val title = dayId?.let { repository.dayName(it) } ?: "Workout"
        meta.value = Triple(session, title, dayId == null)
        val fromProgram = repository.prescriptionsFor(
            programDayId = dayId,
            // The current session's own sets must not feed its prescriptions.
            excludeSessionId = sessionId,
        )
        // Swaps made earlier in this workout are kept in preferences, so a restart does not bring the old exercise back (Q15-1).
        val replay = com.zeroindex.intake.domain.training.SessionSwaps.collapse(
            fromProgram.map { SlotId(it.programExercise?.id, it.exercise.id) },
            swapStore.forSession(sessionId),
        )
        val base = fromProgram.mapIndexed { i, old -> replay[i]?.let { swapped(old, it) } ?: old }
        // Exercises that were added or swapped in and already have sets (this is a resumed session) stay in the list.
        val have = base.map { it.exercise.id }.toSet()
        // A repeated blank workout starts with last time's exercises, with no sets logged yet.
        val seeded = repository.takeRepeatSeed(sessionId)
        val extra = (repository.sets(sessionId).sortedBy { it.completedAt }.map { it.exerciseId } + seeded).distinct()
            .filter { it !in have }
            .mapNotNull { repository.freestylePrescription(it, sessionId) }
        val all = base + extra
        prescriptions.value = all
        history.value = repository.historyBefore(sessionId, all.map { it.exercise.id })
        loading.value = false
    }

    fun pick(index: Int) { picked.value = index }

    /** Adds an exercise to this workout (any workout, not just freestyle) and jumps to it. */
    fun addExercise(exerciseId: String) = viewModelScope.launch {
        val existing = prescriptions.value.indexOfFirst { it.exercise.id == exerciseId }
        if (existing >= 0) {
            picked.value = existing
            return@launch
        }
        val added = repository.freestylePrescription(exerciseId, sessionId) ?: return@launch
        prescriptions.value = prescriptions.value + added
        history.value = history.value + repository.historyBefore(sessionId, listOf(exerciseId))
        picked.value = prescriptions.value.lastIndex
    }

    /** "+ Add set": one more row for this exercise. */
    fun addSet(slotKey: String) {
        extraRows.value = extraRows.value + (slotKey to ((extraRows.value[slotKey] ?: 0) + 1))
        messages.post(com.zeroindex.intake.ui.AppMessage("Set added to this exercise.", "Undo") { undoAddSet(slotKey) })
    }

    /** Undo for [addSet]: takes the extra row out again, unless a set has been logged into it since (nothing logged is ever hidden). */
    private fun undoAddSet(slotKey: String) {
        val state = uiState.value
        val p = state.prescriptions.firstOrNull { state.slotKey(it) == slotKey } ?: return
        val planned = p.prescription?.sets ?: 0
        val extra = extraRows.value[slotKey] ?: 0
        val logged = state.setsFor(p).count { !it.isWarmup }
        if (extra > 0 && planned + extra > logged) extraRows.value = extraRows.value + (slotKey to extra - 1)
    }

    /** Move an exercise one place earlier or later (a rack might be taken). */
    fun move(index: Int, delta: Int) {
        val list = prescriptions.value.toMutableList()
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(index))
        prescriptions.value = list
        picked.value = to
    }

    /** The exercises that could stand in for [exerciseId], best first: same muscles, then what the person owns. */
    suspend fun swapOptions(exerciseId: String): List<RankedSwap> {
        val current = prescriptions.value.firstOrNull { it.exercise.id == exerciseId }?.exercise ?: return emptyList()
        // (A repeated exercise has the same alternatives at each entry, so the first entry is enough.)
        val profile = settingsRepository.settings.first().profile
        val owned = profile.equipment
        val inSession = prescriptions.value.map { it.exercise.id }.toSet()
        return SwapRanking.rank(
            current = current.toCandidate(),
            candidates = repository.exercises().map { it.toCandidate() },
            owned = owned,
            excludeIds = inSession,
            ownedItems = profile.effectiveEquipmentItems,
        )
    }

    /**
     * Replaces [exerciseId] with [newId] for this session only. The new exercise keeps the plan's sets and rep range; the
     * weight is its own last working weight, or a conservative estimate from the weight of the one it replaces.
     */
    fun swap(slotKey: String, newId: String) = viewModelScope.launch {
        val index = prescriptions.value.indexOfFirst { SlotId(it.programExercise?.id, it.exercise.id).key == slotKey }
        if (index < 0) return@launch
        val old = prescriptions.value[index]
        val replaced = swapped(old, newId) ?: return@launch
        swapStore.add(sessionId, com.zeroindex.intake.domain.training.SlotSwap(slotKey, newId))
        prescriptions.value = prescriptions.value.toMutableList().also { it[index] = replaced }
        history.value = history.value + repository.historyBefore(sessionId, listOf(newId))
        picked.value = index
    }

    /** [old] with [newId] in its place: the plan's sets and rep range, and a weight carried over from the old exercise. */
    private suspend fun swapped(old: ExercisePrescription, newId: String): ExercisePrescription? {
        val fresh = repository.freestylePrescription(newId, sessionId) ?: return null
        val step = settingsRepository.settings.first().platesKgList.minOrNull()?.times(2) ?: 2.5
        val ownLast = fresh.lastSession.maxOfOrNull { it.weightKg }?.takeIf { it > 0 }
        val oldWeight = old.prescription?.weightKg ?: old.lastSession.maxOfOrNull { it.weightKg }
        val weight = SwapWeight.carryOver(ownLast, oldWeight, old.exercise.equipment, fresh.exercise.equipment, step)
        val plan = old.prescription
        val prescription = Prescription(
            weightKg = weight ?: 0.0,
            sets = plan?.sets ?: fresh.prescription?.sets ?: 3,
            repsMin = plan?.repsMin ?: fresh.prescription?.repsMin ?: 8,
            repsMax = plan?.repsMax ?: fresh.prescription?.repsMax ?: 12,
            targetRpe = plan?.targetRpe,
            reason = when {
                ownLast != null -> "Swapped in for ${old.exercise.name}. Your last weight on this one."
                weight != null -> "Swapped in for ${old.exercise.name}. A cautious estimate from that weight: change it as you like."
                else -> "Swapped in for ${old.exercise.name}. Pick a starting weight."
            },
        )
        return fresh.copy(programExercise = null, prescription = prescription)
    }

    /** "Save as workout": keeps this session as a saved single-session workout in My workouts. */
    fun saveAsWorkout(name: String, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(repository.saveSessionAsWorkout(sessionId, name) != null)
    }

    fun logSet(
        exerciseId: String,
        setIndex: Int,
        weightKg: Double,
        reps: Int,
        rpe: Double?,
        isWarmup: Boolean,
        isFailure: Boolean,
        restTakenSec: Int?,
        programExerciseId: String? = null,
    ) = viewModelScope.launch {
        repository.logSet(
            sessionId = sessionId,
            exerciseId = exerciseId,
            programExerciseId = programExerciseId,
            setIndex = setIndex,
            weightKg = weightKg,
            reps = reps,
            rpe = rpe,
            isWarmup = isWarmup,
            isFailure = isFailure,
            restTakenSec = restTakenSec,
        )
    }

    fun deleteSet(id: String) = viewModelScope.launch { repository.deleteSet(id) }

    /** Rates (or clears) the effort of a logged set. [rpe] is the stored value, 10 minus reps in reserve. */
    fun setEffort(setId: String, rpe: Double?) = viewModelScope.launch { repository.setEffort(setId, rpe) }

    /** Rest length for one exercise for the rest of this session. 0 is no timer. */
    fun setRest(slotKey: String, seconds: Int) {
        restOverrides.value = restOverrides.value + (slotKey to seconds.coerceAtLeast(0))
    }

    /** Pauses the workout clock, or carries on. The rest timer follows (the screen tells the timer service). */
    fun setPaused(paused: Boolean) {
        val now = System.currentTimeMillis()
        if (paused) pauseStore.pause(sessionId, now) else pauseStore.resume(sessionId, now)
    }

    /** Finishes the session, then reports its id so the screen can open the summary. */
    fun finish(onFinished: (sessionId: String) -> Unit) = viewModelScope.launch {
        endLive()
        val paused = pauseStore.finish(sessionId, System.currentTimeMillis())
        swapStore.clear(sessionId)
        repository.finishSession(sessionId, pausedMs = paused.pausedMs, reopenGapMs = paused.reopenGapMs, reopenedAt = paused.reopenedAt)
        com.zeroindex.intake.timer.WorkoutLiveUpdate.clear(appContext, sessionId)
        onFinished(sessionId)
    }

    /** "Still training?" > "Finish it": ends the workout at [finishAt] (the last set and its rest), not now. */
    fun finishAt(finishAt: Long?, onFinished: (sessionId: String) -> Unit) = viewModelScope.launch {
        endLive()
        val reopen = pauseStore.forSession(sessionId)
        swapStore.clear(sessionId)
        repository.finishSession(sessionId, finishAt, reopenGapMs = reopen?.reopenGapMs ?: 0L, reopenedAt = reopen?.reopenedAt)
        com.zeroindex.intake.timer.WorkoutLiveUpdate.clear(appContext, sessionId)
        onFinished(sessionId)
    }

    /** "Discard": the session and its sets are hidden (a soft delete). */
    fun discard(onDone: () -> Unit) = viewModelScope.launch {
        endLive()
        repository.discardSession(sessionId)
        pauseStore.clear(sessionId)
        com.zeroindex.intake.timer.WorkoutLiveUpdate.clear(appContext, sessionId)
        swapStore.clear(sessionId)
        onDone()
    }

    private fun ExerciseEntity.toCandidate() = SwapCandidate(
        id = id,
        name = name,
        primaryMuscle = primaryMuscle,
        secondaryMuscles = secondaryMuscles.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        equipment = equipment,
    )
}
