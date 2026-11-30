package com.zeroindex.intake.ui.screens.videos

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.video.VideoWorkoutAi
import com.zeroindex.intake.data.remote.youtube.VideoError
import com.zeroindex.intake.data.repository.TrainingRepository
import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.data.video.VideoRepository
import com.zeroindex.intake.domain.training.RankedSwap
import com.zeroindex.intake.domain.training.SwapCandidate
import com.zeroindex.intake.domain.training.equipment.EquipmentCheck
import com.zeroindex.intake.domain.training.equipment.EquipmentItems
import com.zeroindex.intake.data.video.direct.TranscriptRepository
import com.zeroindex.intake.data.video.direct.TranscriptResult
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.videos.ChapterParser
import com.zeroindex.intake.domain.videos.DraftItem
import com.zeroindex.intake.domain.videos.DraftKind
import com.zeroindex.intake.domain.videos.DraftSource
import com.zeroindex.intake.domain.videos.ExerciseEntry
import com.zeroindex.intake.domain.videos.MuscleGuess
import com.zeroindex.intake.domain.videos.ParsedExerciseLine
import com.zeroindex.intake.domain.videos.Transcript
import com.zeroindex.intake.domain.videos.TranscriptParser
import com.zeroindex.intake.domain.videos.VideoMeta
import com.zeroindex.intake.domain.videos.VideoWorkoutDrafter
import com.zeroindex.intake.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.zeroindex.intake.data.ai.video.AiWorkoutExercise
import com.zeroindex.intake.data.task.BackgroundTaskManager
import com.zeroindex.intake.data.task.TranscriptRunner
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskState
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MakeWorkoutState(
    val loading: Boolean = true,
    val videoId: String = "",
    val meta: VideoMeta? = null,
    val name: String = "",
    val source: DraftSource = DraftSource.NOTHING,
    val items: List<DraftItem> = emptyList(),
    /** How many exercises the last pasted text gave, or null when nothing has been pasted. */
    val pastedFound: Int? = null,
    val hasDescription: Boolean = false,
    val aiAvailable: Boolean = false,
    /** A workout is already running: only one session at a time, so "Save and start" is off. */
    val workoutRunning: Boolean = false,
    val aiBusy: Boolean = false,
    val aiStartedAt: Long = 0L,
    val aiError: String? = null,
    val saving: Boolean = false,
    val error: String? = null,
    /** The captions the drafts were read with (fetched with yt-dlp, or pasted with times), or null. */
    val transcript: Transcript? = null,
    /** True when the yt-dlp opt-in (Settings > Videos) is on, so "Get transcript" can run. */
    val directOn: Boolean = false,
    val transcriptBusy: Boolean = false,
    /** Plain-words result of the last "Get transcript" tap (no captions, failed, ...), or null. */
    val transcriptNote: String? = null,
    /** The person's equipment items (the profile's), and whether they have ever set them (until then nothing is flagged). */
    val ownedItems: Set<String> = emptySet(),
    val equipmentSet: Boolean = false,
    /** Library exercise id to its equipment kind, so a matched row can be checked against the equipment. */
    val exerciseKinds: Map<String, String> = emptyMap(),
) {
    /** What a row needs that the person does not have ("Needs a leg press, not in your equipment"), or null. */
    fun equipmentNote(item: DraftItem): String? {
        if (!equipmentSet || item.exerciseId == null || item.kind != DraftKind.MATCHED || item.keepWithoutEquipment) return null
        val kind = exerciseKinds[item.exerciseId] ?: return null
        return EquipmentCheck.note(item.exerciseName, kind, ownedItems)
    }

    /** Included rows that need equipment that is not owned and have not been kept or swapped yet. */
    val flaggedCount: Int get() = items.count { it.include && equipmentNote(it) != null }

    val includedCount: Int get() = items.count { it.include && it.exerciseName.isNotBlank() }
}

/**
 * Make this a workout (IA v5 7c). The draft is read on this phone first (chapters, then lines of the description) and
 * matched to the exercise library; the person reviews and edits every row. "Improve with AI" is a separate tap that runs
 * through the AI gateway; its answer only replaces the draft, and nothing is saved until Save.
 */
@HiltViewModel
class MakeWorkoutViewModel @Inject constructor(
    private val videos: VideoRepository,
    private val training: TrainingRepository,
    private val ai: VideoWorkoutAi,
    private val clock: Clock,
    private val transcripts: TranscriptRepository,
    private val settingsRepository: SettingsRepository,
    private val tasks: BackgroundTaskManager,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val videoId: String = savedStateHandle.toRoute<Route.MakeWorkout>().videoId

    private val _state = MutableStateFlow(MakeWorkoutState(videoId = videoId))
    val state: StateFlow<MakeWorkoutState> = _state.asStateFlow()

    private var library: List<ExerciseEntry> = emptyList()
    private var entities: List<ExerciseEntity> = emptyList()
    private var aiJob: Job? = null

    init {
        observeTasks()
        viewModelScope.launch {
            entities = training.exercises()
            library = entities.map { ExerciseEntry(it.id, it.name) }
            var error: String? = null
            val meta = try {
                videos.video(videoId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is VideoError) e.message else "Could not reach YouTube just now."
                null
            }
            val video = meta ?: VideoMeta(id = videoId, title = "YouTube video")
            // A transcript fetched earlier is read from app storage: no network, no yt-dlp, no tap needed.
            val transcript = transcripts.cached(videoId)
            val draft = VideoWorkoutDrafter.draft(video, library, transcript)
            val equipment = _state.value
            _state.value = MakeWorkoutState(
                loading = false,
                videoId = videoId,
                meta = video,
                name = video.title.take(60),
                source = draft.source,
                items = draft.items,
                hasDescription = video.description.isNotBlank(),
                aiAvailable = ai.isAvailable(),
                workoutRunning = training.observeInProgress().first() != null,
                error = error,
                transcript = transcript,
                directOn = transcripts.directOn(),
                exerciseKinds = entities.associate { it.id to it.equipment },
                ownedItems = equipment.ownedItems,
                equipmentSet = equipment.equipmentSet,
            )
        }
        // The equipment list follows the profile, so ticking something in My equipment updates the flags at once.
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _state.update {
                    it.copy(
                        ownedItems = settings.profile.effectiveEquipmentItems,
                        equipmentSet = EquipmentCheck.hasBeenSet(settings.profile.equipmentItems),
                    )
                }
            }
        }
    }

    /**
     * The best exercise [item] could be swapped for: same muscles, and one the person can do with their equipment. Null when
     * the row is not flagged or nothing owned fits. Computed on this phone from the library; nothing here talks to AI.
     */
    fun bestSwap(item: DraftItem): RankedSwap? {
        val s = _state.value
        val id = item.exerciseId ?: return null
        val current = entities.firstOrNull { it.id == id }?.toCandidate() ?: return null
        val profile = s.ownedItems
        return EquipmentCheck.bestOwnedSwap(
            current = current,
            candidates = entities.map { it.toCandidate() },
            ownedKinds = EquipmentItems.kindsOf(profile),
            ownedItems = profile,
            excludeIds = s.items.mapNotNull { it.exerciseId }.toSet(),
        )
    }

    /** One tap: replaces the row's exercise with [bestSwap], and says on the row what it replaced. Never silent. */
    fun swapToOwned(key: Int) {
        val item = _state.value.items.firstOrNull { it.key == key } ?: return
        val swap = bestSwap(item)?.candidate ?: return
        val old = item.exerciseName
        edit(key) {
            it.copy(
                exerciseId = swap.id, exerciseName = swap.name, kind = DraftKind.MATCHED, primaryMuscle = swap.primaryMuscle,
                include = true, keepWithoutEquipment = false, swappedFrom = old,
            )
        }
    }

    /** "Keep it": the exercise stays as the video had it, and the row is not flagged again. */
    fun keepWithoutEquipment(key: Int) = edit(key) { it.copy(keepWithoutEquipment = true) }

    private fun ExerciseEntity.toCandidate() = SwapCandidate(
        id = id,
        name = name,
        primaryMuscle = primaryMuscle,
        secondaryMuscles = secondaryMuscles.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        equipment = equipment,
    )

    fun setName(text: String) = _state.update { it.copy(name = text) }

    fun edit(key: Int, change: (DraftItem) -> DraftItem) =
        _state.update { s -> s.copy(items = s.items.map { if (it.key == key) change(it) else it }) }

    fun move(key: Int, delta: Int) = _state.update { s ->
        val list = s.items.toMutableList()
        val from = list.indexOfFirst { it.key == key }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@update s
        list.add(to, list.removeAt(from))
        s.copy(items = list)
    }

    fun remove(key: Int) = _state.update { s -> s.copy(items = s.items.filter { it.key != key }) }

    /** A blank row for an exercise the video did not name. */
    fun addBlank() = _state.update { s ->
        val key = (s.items.maxOfOrNull { it.key } ?: -1) + 1
        s.copy(
            items = s.items + DraftItem(
                key = key, text = "", kind = DraftKind.NEW, exerciseId = null, exerciseName = "", sets = VideoWorkoutDrafter.DEFAULT_SETS,
                reps = VideoWorkoutDrafter.DEFAULT_REPS, seconds = null, restSec = VideoWorkoutDrafter.DEFAULT_REST_SEC, include = true,
            ),
        )
    }

    /** Points a row at an exercise the person picked from the library. */
    fun pickExercise(key: Int, exerciseId: String) = viewModelScope.launch {
        val e = training.exerciseAnyState(exerciseId) ?: return@launch
        edit(key) {
            it.copy(
                exerciseId = e.id, exerciseName = e.name, kind = DraftKind.MATCHED, primaryMuscle = e.primaryMuscle, include = true,
                keepWithoutEquipment = false, swappedFrom = null,
            )
        }
    }

    /** Rename a row that will be created (not a library match): its muscle guess follows the name until it is changed. */
    fun rename(key: Int, name: String) = edit(key) { it.copy(exerciseName = name, primaryMuscle = MuscleGuess.of(name), exerciseId = null, kind = DraftKind.NEW) }

    /** "Improve with AI": one explicit tap, one gateway call. The answer replaces the list, marked "AI suggested". */
    /**
     * The person pasted what the video itself says (its transcript, or the exercise list from a pinned comment). YouTube
     * gives an app only the title and description, never the spoken or on-screen content, so this is how that content
     * gets in. It is read on this phone like a description, and it is what "Improve with AI" is sent if that is tapped.
     */
    /**
     * "Get transcript": one explicit tap. Asks yt-dlp for the video's captions (Settings > Videos opt-in; no API key), keeps
     * them on the phone and re-reads the draft with them. Nothing here talks to AI.
     */
    fun getTranscript() {
        val s = _state.value
        val meta = s.meta ?: return
        if (s.transcriptBusy) return
        _state.update { it.copy(transcriptBusy = true, transcriptNote = null) }
        // A background task: it carries on if this screen is left, and the captions are waiting in app storage when back.
        tasks.start(TaskKind.TRANSCRIPT, videoId, "Captions: ${meta.title.take(40)}", replace = true)
    }

    private fun applyTranscript(meta: VideoMeta, transcript: Transcript) {
        val draft = VideoWorkoutDrafter.draft(meta, library, transcript)
        _state.update {
            it.copy(
                transcriptBusy = false,
                transcript = transcript,
                source = draft.source,
                items = draft.items.ifEmpty { it.items },
                transcriptNote = if (draft.items.isEmpty()) "Got the captions (${transcript.segments.size} lines) but found no exercises in them. You can still add them by hand or ask AI." else null,
            )
        }
    }

    fun usePastedText(text: String) {
        val meta = _state.value.meta ?: return
        // A transcript copied from YouTube has times: keep them, so each exercise knows where it is in the video.
        val timed = TranscriptParser.parsePasted(text)
        if (timed.isNotEmpty()) {
            val t = Transcript(videoId, "pasted", auto = false, segments = timed)
            val draft = VideoWorkoutDrafter.draft(meta, library, t)
            val shown = if (draft.source == DraftSource.TRANSCRIPT) DraftSource.PASTED_TRANSCRIPT else draft.source
            _state.update { it.copy(transcript = t, source = shown, items = draft.items.ifEmpty { it.items }, pastedFound = draft.items.size) }
            return
        }
        val pasted = text.trim().take(MAX_PASTE)
        if (pasted.isEmpty()) return
        // Pasted text goes first: it is what the person chose to give, and the AI step reads only the start of long text.
        val video = meta.copy(description = (pasted + "\n" + meta.description).trim())
        val draft = VideoWorkoutDrafter.draft(video, library)
        _state.update {
            it.copy(meta = video, source = draft.source, items = draft.items.ifEmpty { it.items }, hasDescription = true, pastedFound = draft.items.size)
        }
    }

    /** "Improve with AI": one request, from this tap only. It runs as a background task and its answer waits here when back. */
    fun improveWithAi() {
        val s = _state.value
        val meta = s.meta ?: return
        if (s.aiBusy) return
        _state.update { it.copy(aiBusy = true, aiError = null, aiStartedAt = clock.nowMillis()) }
        val params = buildMap {
            put("title", meta.title)
            put("description", meta.description)
            put("duration", meta.durationSec.toString())
            s.transcript?.let { put("transcript", Json.encodeToString(Transcript.serializer(), it)) }
        }
        tasks.start(TaskKind.VIDEO_WORKOUT_AI, videoId, "Workout draft: ${meta.title.take(40)}", params, replace = true)
    }

    fun cancelAi() {
        aiTaskId?.let(tasks::cancel)
        _state.update { it.copy(aiBusy = false) }
    }

    private var aiTaskId: String? = null
    private val trackedTasks = HashSet<String>()
    private val handledTasks = HashSet<String>()

    private fun observeTasks() {
        viewModelScope.launch {
            tasks.observe(TaskKind.TRANSCRIPT, videoId).collect { t ->
                if (t == null) return@collect
                if (t.isRunning) {
                    trackedTasks += t.id
                    _state.update { it.copy(transcriptBusy = true) }
                } else if (t.id in trackedTasks && handledTasks.add(t.id)) onTranscriptDone(t)
            }
        }
        viewModelScope.launch {
            tasks.observe(TaskKind.VIDEO_WORKOUT_AI, videoId).collect { t ->
                if (t == null) return@collect
                if (t.isRunning) {
                    trackedTasks += t.id
                    aiTaskId = t.id
                    _state.update { it.copy(aiBusy = true) }
                } else if (t.id in trackedTasks && handledTasks.add(t.id)) onAiDone(t)
            }
        }
    }

    private suspend fun onTranscriptDone(t: BackgroundTask) {
        val meta = _state.value.meta
        when {
            t.state == TaskState.DONE && meta != null -> {
                val transcript = transcripts.cached(videoId)
                if (transcript != null) applyTranscript(meta, transcript) else _state.update { it.copy(transcriptBusy = false) }
            }
            t.outcome == TranscriptRunner.NOT_ENABLED -> _state.update {
                it.copy(transcriptBusy = false, directOn = false, transcriptNote = t.failure)
            }
            t.state == TaskState.FAILED -> _state.update { it.copy(transcriptBusy = false, transcriptNote = t.failure) }
            else -> _state.update { it.copy(transcriptBusy = false) }
        }
    }

    private fun onAiDone(t: BackgroundTask) {
        if (t.state == TaskState.FAILED) {
            _state.update { it.copy(aiBusy = false, aiError = t.failure) }
            return
        }
        if (t.state != TaskState.DONE) {
            _state.update { it.copy(aiBusy = false) }
            return
        }
        val result = tasks.result(TaskKind.VIDEO_WORKOUT_AI, videoId)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(AiWorkoutExercise.serializer()), it) }.getOrNull() }
        tasks.dismiss(t)
        if (result.isNullOrEmpty()) {
            _state.update { it.copy(aiBusy = false, aiError = "AI did not find a workout in this video's title and description.") }
            return
        }
        val lines = result.map {
            ParsedExerciseLine(
                rawText = it.name, name = it.name, sets = it.sets.takeIf { n -> n > 0 }, reps = it.reps.takeIf { n -> n > 0 },
                seconds = it.seconds, restSec = it.restSec, startSec = it.startSec?.toInt()?.takeIf { n -> n >= 0 },
            )
        }
        val draft = VideoWorkoutDrafter.fromLines(lines, library, DraftSource.AI)
        // A time the model left out is kept from the deterministic draft when the same exercise was in it.
        val before = _state.value.items
        val items = draft.items.map { n ->
            if (n.startSec != null) n else n.copy(startSec = before.firstOrNull { b ->
                (n.exerciseId != null && n.exerciseId == b.exerciseId) || b.exerciseName.equals(n.exerciseName, ignoreCase = true)
            }?.startSec)
        }
        _state.update { it.copy(aiBusy = false, source = DraftSource.AI, items = items) }
    }

    /** Saves the reviewed list as a My workout linked to the video. [start] also opens a session on it. */
    fun save(start: Boolean, onSaved: (programId: String, sessionId: String?) -> Unit) {
        val s = _state.value
        if (s.saving || s.includedCount == 0) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val program = training.saveVideoWorkout(s.name, videoId, s.items)
            if (program == null) {
                _state.update { it.copy(saving = false, error = "Turn on at least one exercise to save.") }
                return@launch
            }
            val session = if (start) {
                training.days(program.id).firstOrNull()?.let { training.startSession(it.id).id }
            } else {
                null
            }
            _state.update { it.copy(saving = false) }
            onSaved(program.id, session)
        }
    }

    /** "Add by hand": an empty workout linked to the video, opened in the builder. */
    fun addByHand(onCreated: (programId: String) -> Unit) {
        val s = _state.value
        viewModelScope.launch { onCreated(training.createVideoWorkout(s.name, videoId).id) }
    }

    private companion object {
        /** A long video's transcript is tens of thousands of characters; this is plenty for the exercise names. */
        const val MAX_PASTE = 20_000
    }
}
