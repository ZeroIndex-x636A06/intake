package com.zeroindex.intake.domain.task

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.pdf.PdfChunkPlanner
import com.zeroindex.intake.domain.training.UpNextSet
import com.zeroindex.intake.domain.units.WeightUnit
import org.junit.Test

class StagePlanTest {
    private val plan = StagePlan(listOf(Stage("a", 10), Stage("b", 70), Stage("c", 20)))

    @Test
    fun `finished stages plus a share of the current one`() {
        val p = plan.progress(1, 0.5f) as TaskProgress.Determinate
        // 10 + 35 of 100
        assertThat(p.fraction).isWithin(0.001f).of(0.45f)
    }

    @Test
    fun `an unknown share in the current stage is indeterminate, never a made-up number`() {
        assertThat(plan.progress(1, null)).isEqualTo(TaskProgress.Indeterminate)
        assertThat(plan.progress(1, Float.NaN)).isEqualTo(TaskProgress.Indeterminate)
    }

    @Test
    fun `out of range values are clamped and the bar never goes backwards across stages`() {
        assertThat(plan.progress(0, 5f).fractionOrNull).isWithin(0.001f).of(0.10f)
        assertThat(plan.progress(9, 1f).fractionOrNull).isWithin(0.001f).of(1f)
        val a = plan.progress(0, 1f).fractionOrNull!!
        val b = plan.progress(1, 0f).fractionOrNull!!
        assertThat(b).isAtLeast(a)
    }

    @Test
    fun `segment lengths add up to the whole bar`() {
        val segments = StagePlan(listOf(Stage("a", 1), Stage("b", 1), Stage("c", 1))).segmentLengths()
        assertThat(segments.sum()).isEqualTo(TaskProgress.PERMILLE.toInt())
        assertThat(MenuImportStages.plan.segmentLengths().sum()).isEqualTo(1000)
    }

    @Test
    fun `progress of unknown total is indeterminate`() {
        assertThat(TaskProgress.of(5, 0)).isEqualTo(TaskProgress.Indeterminate)
        assertThat(TaskProgress.ofFraction(null)).isEqualTo(TaskProgress.Indeterminate)
    }
}

class MenuImportStagesTest {
    @Test
    fun `a large pdf reports one step per request, rising and ending before the allergen stage`() {
        val chunks = PdfChunkPlanner.plan(List(40) { 300_000L })
        val fractions = chunks.indices.map { i ->
            MenuImportStages.update(MenuPhase.READ, "Reading", done = i, total = chunks.size).progress.fractionOrNull!!
        }
        assertThat(fractions).isInOrder()
        assertThat(fractions.first()).isWithin(0.001f).of(0.10f)
        // Before the last request is done, the bar is still short of the end of the reading stage (0.80).
        assertThat(fractions.last()).isLessThan(0.80f)
        val done = MenuImportStages.update(MenuPhase.READ, "Reading", done = chunks.size, total = chunks.size)
        assertThat(done.progress.fractionOrNull).isWithin(0.001f).of(0.80f)
    }

    @Test
    fun `chip text counts the real requests`() {
        val u = MenuImportStages.update(MenuPhase.READ, "Reading pages 3-5 of 12", done = 3, total = 8)
        assertThat(u.chip).isEqualTo("3/8")
    }

    @Test
    fun `a single request with no chunks is indeterminate`() {
        assertThat(MenuImportStages.update(MenuPhase.READ, "Reading the menu").progress).isEqualTo(TaskProgress.Indeterminate)
    }

    @Test
    fun `download bytes move the opening stage, unknown size does not`() {
        val known = MenuImportStages.update(MenuPhase.OPEN, "Downloading", fraction = 0.5f).progress.fractionOrNull!!
        assertThat(known).isWithin(0.001f).of(0.05f)
        assertThat(MenuImportStages.update(MenuPhase.OPEN, "Downloading").progress).isEqualTo(TaskProgress.Indeterminate)
    }

    @Test
    fun `allergen matching names the dishes done over found`() {
        val u = MenuImportStages.update(MenuPhase.MATCH, "x", done = 21, total = 42)
        assertThat(u.stage).isEqualTo("Matching allergens: 21 of 42 dishes")
        assertThat(u.progress.fractionOrNull).isWithin(0.001f).of(0.80f + 0.075f)
    }

    @Test
    fun `saving and done wording`() {
        assertThat(MenuImportStages.saving(42).stage).isEqualTo("Saving 42 dishes")
        assertThat(MenuImportStages.saving(1).stage).isEqualTo("Saving 1 dish")
        assertThat(MenuImportStages.doneSummary(42, "Joe's Diner")).isEqualTo("42 dishes read from Joe's Diner. Review them to save.")
        assertThat(MenuImportStages.finished().progress.fractionOrNull).isEqualTo(1f)
    }

    @Test
    fun `stage order is open, read, match, save`() {
        val a = MenuImportStages.update(MenuPhase.OPEN, "o", fraction = 1f).progress.fractionOrNull!!
        val b = MenuImportStages.update(MenuPhase.READ, "r", done = 1, total = 1).progress.fractionOrNull!!
        val c = MenuImportStages.update(MenuPhase.MATCH, "m", done = 1, total = 1).progress.fractionOrNull!!
        val d = MenuImportStages.saving(3).progress.fractionOrNull!!
        assertThat(listOf(a, b, c, d)).isInOrder()
    }
}

class TaskCodecTest {
    private fun snapshot(phase: WorkPhase, progress: Map<String, Any?> = emptyMap(), output: Map<String, Any?> = emptyMap()) = WorkSnapshot(
        id = "w1", phase = phase, progress = progress, output = output,
        tags = TaskCodec.tags("w1", TaskKind.MENU_IMPORT, "src-1", "Menu import: Joe's"),
    )

    @Test
    fun `running reads the live progress`() {
        val update = MenuImportStages.update(MenuPhase.READ, "Reading pages 1-3", done = 1, total = 4)
        val t = TaskCodec.toTask(snapshot(WorkPhase.RUNNING, TaskCodec.progressMap(update)))!!
        assertThat(t.state).isEqualTo(TaskState.RUNNING)
        assertThat(t.stage).isEqualTo("Reading pages 1-3")
        assertThat(t.progress.fractionOrNull).isWithin(0.002f).of(update.progress.fractionOrNull!!)
        assertThat(t.chip).isEqualTo("1/4")
        assertThat(t.key).isEqualTo("src-1")
        assertThat(t.title).isEqualTo("Menu import: Joe's")
    }

    @Test
    fun `indeterminate progress survives the round trip`() {
        val t = TaskCodec.toTask(snapshot(WorkPhase.RUNNING, TaskCodec.progressMap(StageUpdate("Reading", TaskProgress.Indeterminate))))!!
        assertThat(t.progress).isEqualTo(TaskProgress.Indeterminate)
    }

    @Test
    fun `done carries the summary and the link`() {
        val out = TaskCodec.outputMap(TaskOutcome.Done("42 dishes read", TaskLink.menuReview("src-1")))
        val t = TaskCodec.toTask(snapshot(WorkPhase.SUCCEEDED, output = out))!!
        assertThat(t.state).isEqualTo(TaskState.DONE)
        assertThat(t.summary).isEqualTo("42 dishes read")
        assertThat(t.resultLink).isEqualTo("menu-review:src-1")
        assertThat(t.outcome).isEqualTo("ok")
    }

    @Test
    fun `failed carries the reason, whether it can be retried, and the outcome code`() {
        val out = TaskCodec.outputMap(TaskOutcome.Failed("The page blocked us.", retryable = false, outcome = "no_table"))
        val t = TaskCodec.toTask(snapshot(WorkPhase.FAILED, output = out))!!
        assertThat(t.state).isEqualTo(TaskState.FAILED)
        assertThat(t.failure).isEqualTo("The page blocked us.")
        assertThat(t.retryable).isFalse()
        assertThat(t.outcome).isEqualTo("no_table")
    }

    @Test
    fun `a failure the system caused, with no output, is still a plain sentence that can be retried`() {
        val t = TaskCodec.toTask(snapshot(WorkPhase.FAILED))!!
        assertThat(t.failure).isNotEmpty()
        assertThat(t.retryable).isTrue()
    }

    @Test
    fun `cancelled and queued states`() {
        assertThat(TaskCodec.toTask(snapshot(WorkPhase.CANCELLED))!!.state).isEqualTo(TaskState.CANCELLED)
        assertThat(TaskCodec.toTask(snapshot(WorkPhase.ENQUEUED))!!.state).isEqualTo(TaskState.QUEUED)
        assertThat(TaskState.CANCELLED.isFinished).isTrue()
        assertThat(TaskState.RUNNING.isFinished).isFalse()
    }

    @Test
    fun `work that is not one of ours is ignored`() {
        val other = WorkSnapshot("x", WorkPhase.RUNNING, emptyMap(), emptyMap(), setOf("something"))
        assertThat(TaskCodec.toTask(other)).isNull()
    }

    @Test
    fun `a running task wins over an older finished one for the same kind and key`() {
        val old = BackgroundTask("a", TaskKind.MENU_IMPORT, "k", "t", state = TaskState.FAILED)
        val now = BackgroundTask("b", TaskKind.MENU_IMPORT, "k", "t", state = TaskState.RUNNING)
        val other = BackgroundTask("c", TaskKind.MENU_IMPORT, "k2", "t", state = TaskState.DONE)
        val latest = TaskCodec.latestPerKey(listOf(old, now, other))
        assertThat(latest.map { it.id }).containsExactly("b", "c")
    }

    @Test
    fun `no secret is part of the codec`() {
        val keys = TaskCodec.progressMap(StageUpdate("s", TaskProgress.Indeterminate)).keys +
            TaskCodec.outputMap(TaskOutcome.Done("x")).keys + TaskCodec.outputMap(TaskOutcome.Failed("x")).keys
        assertThat(keys.none { it.contains("pass", ignoreCase = true) || it.contains("key", ignoreCase = true) }).isTrue()
    }

    @Test
    fun `only downloads and captions may start again by themselves`() {
        assertThat(TaskKind.entries.filter { it.resumable }).containsExactly(TaskKind.VIDEO_DOWNLOAD, TaskKind.TRANSCRIPT)
        assertThat(TaskKind.MENU_IMPORT.resumable).isFalse()
        assertThat(TaskKind.VIDEO_WORKOUT_AI.resumable).isFalse()
    }
}

class TaskNotificationTextTest {
    private val running = BackgroundTask(
        "1", TaskKind.MENU_IMPORT, "k", "Menu import: Joe's", stage = "Reading pages 1-3 (request 2 of 4)",
        progress = TaskProgress.of(450, 1000), state = TaskState.RUNNING, chip = "2/4",
    )

    @Test
    fun `running shows title, stage, a determinate bar and Cancel`() {
        val s = TaskNotificationText.running(running)
        assertThat(s.title).isEqualTo("Menu import: Joe's")
        assertThat(s.text).isEqualTo("Reading pages 1-3 (request 2 of 4)")
        assertThat(s.indeterminate).isFalse()
        assertThat(s.progressMax).isEqualTo(100)
        assertThat(s.progressValue).isEqualTo(45)
        assertThat(s.showCancel).isTrue()
        assertThat(s.ongoing).isTrue()
        assertThat(s.chip).isEqualTo("2/4")
    }

    @Test
    fun `unknown progress is an indeterminate bar, not a percentage`() {
        val s = TaskNotificationText.running(running.copy(progress = TaskProgress.Indeterminate, chip = null))
        assertThat(s.indeterminate).isTrue()
        assertThat(s.progressMax).isEqualTo(0)
        assertThat(s.chip).isNull()
    }

    @Test
    fun `chip falls back to a whole percent and stays short`() {
        assertThat(TaskNotificationText.chip(running.copy(chip = null))).isEqualTo("45%")
        assertThat(TaskNotificationText.chip(running.copy(chip = "far too long for a chip"))).isEqualTo("45%")
    }

    @Test
    fun `done replaces the bar with the summary and no actions`() {
        val s = TaskNotificationText.done(running.copy(state = TaskState.DONE, summary = "42 dishes read from Joe's Diner. Review them to save."))
        assertThat(s.text).startsWith("42 dishes read from Joe's Diner")
        assertThat(s.ongoing).isFalse()
        assertThat(s.showCancel).isFalse()
        assertThat(s.showRetry).isFalse()
    }

    @Test
    fun `failed names the reason and offers Retry only when retrying can help`() {
        val failed = running.copy(state = TaskState.FAILED, failure = "No internet.", retryable = true)
        val s = TaskNotificationText.failed(failed)
        assertThat(s.title).isEqualTo("Menu import failed")
        assertThat(s.text).isEqualTo("No internet.")
        assertThat(s.showRetry).isTrue()
        assertThat(TaskNotificationText.failed(failed.copy(retryable = false)).showRetry).isFalse()
    }

    @Test
    fun `cancelled leaves no notification`() {
        assertThat(TaskNotificationText.forTask(running.copy(state = TaskState.CANCELLED))).isNull()
        assertThat(TaskNotificationText.forTask(running.copy(state = TaskState.QUEUED))!!.ongoing).isTrue()
    }

    @Test
    fun `byte text`() {
        assertThat(TaskNotificationText.bytes(12_897_484, 83_886_080)).isEqualTo("12.3 of 80.0 MB")
        assertThat(TaskNotificationText.bytes(1_048_576, null)).isEqualTo("1.0 MB")
    }
}

class ProgressThrottleTest {
    @Test
    fun `the first update goes through, a burst does not, a new stage or a real step does`() {
        val t = ProgressThrottle(minIntervalMs = 500, minStep = 0.05f)
        assertThat(t.shouldPublish(0, "a", TaskProgress.of(0, 100))).isTrue()
        assertThat(t.shouldPublish(100, "a", TaskProgress.of(1, 100))).isFalse()
        assertThat(t.shouldPublish(600, "a", TaskProgress.of(2, 100))).isFalse() // moved less than a step
        assertThat(t.shouldPublish(700, "a", TaskProgress.of(10, 100))).isTrue()
        assertThat(t.shouldPublish(800, "b", TaskProgress.of(10, 100))).isFalse() // too soon after the last post
        assertThat(t.shouldPublish(1300, "b", TaskProgress.of(10, 100))).isTrue()
        assertThat(t.shouldPublish(1301, "b", TaskProgress.of(10, 100), force = true)).isTrue()
    }
}

class BackupStagesTest {
    @Test
    fun `export collects tables then writes bytes, rising throughout`() {
        val steps = (0..4).map { BackupStages.exportCollecting(false, it, 4).progress.fractionOrNull!! } +
            listOf(0L, 50L, 100L).map { BackupStages.exportWriting(false, it, 100).progress.fractionOrNull!! }
        assertThat(steps).isInOrder()
        assertThat(steps.last()).isWithin(0.001f).of(1f)
    }

    @Test
    fun `encryption cannot say how far it is`() {
        assertThat(BackupStages.exportEncrypting().progress).isEqualTo(TaskProgress.Indeterminate)
        assertThat(BackupStages.readUnlocking().progress).isEqualTo(TaskProgress.Indeterminate)
    }

    @Test
    fun `apply counts tables written`() {
        val u = BackupStages.applying(10, 40)
        assertThat(u.progress.fractionOrNull).isWithin(0.001f).of(0.25f)
        assertThat(u.chip).isEqualTo("10/40")
        assertThat(BackupStages.applying(0, 0).progress).isEqualTo(TaskProgress.Indeterminate)
    }

    @Test
    fun `reading an unsized file is a megabyte count with an unknown share`() {
        val u = BackupStages.readFile(false, 2_097_152, -1)
        assertThat(u.stage).contains("2.0 MB")
        assertThat(u.progress).isEqualTo(TaskProgress.Indeterminate)
    }
}

class TaskLinkTest {
    @Test
    fun `links round trip`() {
        assertThat(TaskLink.parse(TaskLink.menuReview("s1"))).isEqualTo(TaskLink.Destination.MenuReview("s1"))
        assertThat(TaskLink.parse(TaskLink.makeWorkout("v1"))).isEqualTo(TaskLink.Destination.MakeWorkout("v1"))
        assertThat(TaskLink.parse(TaskLink.video("v1"))).isEqualTo(TaskLink.Destination.Video("v1"))
        assertThat(TaskLink.parse(TaskLink.workout("w1"))).isEqualTo(TaskLink.Destination.Workout("w1"))
        assertThat(TaskLink.parse(TaskLink.MENU_SOURCES)).isEqualTo(TaskLink.Destination.MenuSources)
        assertThat(TaskLink.parse(TaskLink.BACKUP)).isEqualTo(TaskLink.Destination.Backup)
        assertThat(TaskLink.parse("coach")).isNull()
        assertThat(TaskLink.parse("menu-review:")).isNull()
        assertThat(TaskLink.parse(null)).isNull()
    }

    @Test
    fun `a running task opens the screen that shows it`() {
        assertThat(TaskLink.parse(TaskLink.forRunning(TaskKind.MENU_IMPORT, "s"))).isEqualTo(TaskLink.Destination.MenuSources)
        assertThat(TaskLink.parse(TaskLink.forRunning(TaskKind.BACKUP_APPLY, "import"))).isEqualTo(TaskLink.Destination.Backup)
        assertThat(TaskLink.parse(TaskLink.forRunning(TaskKind.VIDEO_DOWNLOAD, "v"))).isEqualTo(TaskLink.Destination.Video("v"))
    }
}

class WorkoutLiveTextTest {
    private val entries = listOf(EntryProgress(planned = 3, logged = 3), EntryProgress(4, 1), EntryProgress(2, 0))

    @Test
    fun `one segment per entry as long as its sets, progress is sets done`() {
        assertThat(WorkoutLiveText.segments(entries)).containsExactly(3, 4, 2).inOrder()
        assertThat(WorkoutLiveText.max(entries)).isEqualTo(9)
        assertThat(WorkoutLiveText.progress(entries)).isEqualTo(4)
    }

    @Test
    fun `extra sets never push the bar past full and an empty entry still shows`() {
        assertThat(WorkoutLiveText.progress(listOf(EntryProgress(3, 5)))).isEqualTo(3)
        assertThat(WorkoutLiveText.segments(listOf(EntryProgress(0, 0)))).containsExactly(1)
    }

    @Test
    fun `set line names the set in hand`() {
        assertThat(WorkoutLiveText.setLine(EntryProgress(4, 1))).isEqualTo("Set 2 of 4")
        assertThat(WorkoutLiveText.setLine(EntryProgress(4, 4))).isEqualTo("Set 4 of 4")
        assertThat(WorkoutLiveText.setLine(EntryProgress(4, 0))).isEqualTo("Set 1 of 4")
    }

    @Test
    fun `rest clock and chip text`() {
        assertThat(WorkoutLiveText.clock(72)).isEqualTo("1:12")
        assertThat(WorkoutLiveText.clock(5)).isEqualTo("0:05")
        assertThat(WorkoutLiveText.clock(3725)).isEqualTo("1:02:05")
        assertThat(WorkoutLiveText.clock(-3)).isEqualTo("0:00")
        assertThat(WorkoutLiveText.clock(48)).isEqualTo("0:48")
        // A frozen (paused) rest shows its time; a ticking one shows none, the chronometer is the chip.
        assertThat(WorkoutLiveText.shortCriticalText(48, restTicking = false, entries = entries)).isEqualTo("0:48")
        assertThat(WorkoutLiveText.shortCriticalText(48, restTicking = true, entries = entries)).isNull()
        assertThat(WorkoutLiveText.shortCriticalText(null, restTicking = false, entries = entries)).isEqualTo("4/9")
        assertThat(WorkoutLiveText.shortCriticalText(0, restTicking = false, entries = entries)).isEqualTo("4/9")
        assertThat(WorkoutLiveText.shortCriticalText(null, restTicking = false, entries = emptyList())).isNull()
    }

    @Test
    fun `three exercises of 5, 3 and 4 sets make segments of 5, 3 and 4 and count the sets done`() {
        val three = listOf(EntryProgress(5, 5), EntryProgress(3, 2), EntryProgress(4, 0))
        assertThat(WorkoutLiveText.segments(three)).containsExactly(5, 3, 4).inOrder()
        assertThat(WorkoutLiveText.max(three)).isEqualTo(12)
        assertThat(WorkoutLiveText.progress(three)).isEqualTo(7)
        assertThat(WorkoutLiveText.completedPerEntry(three)).containsExactly(5, 2, 0).inOrder()
        assertThat(WorkoutLiveText.completedPerEntry(listOf(EntryProgress(3, 9)))).containsExactly(3)
        assertThat(WorkoutLiveText.shortCriticalText(null, false, three)).isEqualTo("7/12")
    }

    private val deadlift = UpNextSet("Deadlift", setNumber = 3, weightKg = 100.0, reps = 5, bodyweight = false, plannedSets = 5)

    @Test
    fun `rest says Rest and what is next, in kg or lb, and never repeats itself`() {
        val kg = WorkoutLiveText.restLines(deadlift, WeightUnit.KILOGRAMS, 48, chronometerShown = true, workoutName = "Pull day")
        assertThat(kg.title).isEqualTo("Rest")
        assertThat(kg.text).isEqualTo("Next: Deadlift · set 3 of 5 · 100 kg × 5")
        assertThat(kg.subText).isEqualTo("Pull day")
        val lb = WorkoutLiveText.restLines(deadlift, WeightUnit.POUNDS, 48, chronometerShown = true)
        assertThat(lb.text).isEqualTo("Next: Deadlift · set 3 of 5 · 220.5 lb × 5")
        assertThat(lb.subText).isNull()
        assertThat(lb.title).doesNotContain("Deadlift")
    }

    @Test
    fun `a paused rest has its time in the title, an unknown weight or no next set is handled`() {
        assertThat(WorkoutLiveText.restLines(deadlift, WeightUnit.KILOGRAMS, 48, chronometerShown = false).title).isEqualTo("Rest · 0:48")
        val noWeight = deadlift.copy(weightKg = 0.0, reps = null)
        assertThat(WorkoutLiveText.restLines(noWeight, WeightUnit.KILOGRAMS, 10, true).text).isEqualTo("Next: Deadlift · set 3 of 5")
        val bw = UpNextSet("Pull-up", 2, 0.0, 8, bodyweight = true, plannedSets = 3)
        assertThat(WorkoutLiveText.restLines(bw, WeightUnit.POUNDS, 10, true).text).isEqualTo("Next: Pull-up · set 2 of 3 · BW × 8")
        assertThat(WorkoutLiveText.restLines(null, WeightUnit.KILOGRAMS, 10, true).text).isEqualTo("All sets done")
    }

    @Test
    fun `during a set the title is the exercise and the text is the set and its target`() {
        val lines = WorkoutLiveText.setLines("Pull day", "Deadlift", EntryProgress(5, 2), deadlift, WeightUnit.KILOGRAMS)
        assertThat(lines.title).isEqualTo("Deadlift")
        assertThat(lines.text).isEqualTo("Set 3 of 5 · 100 kg × 5")
        assertThat(lines.subText).isEqualTo("Pull day")
        // No target for another exercise's set: the set line of the entry in hand.
        assertThat(WorkoutLiveText.setLines(null, "Squat", EntryProgress(4, 1), deadlift, WeightUnit.KILOGRAMS).text).isEqualTo("Set 2 of 4")
        assertThat(WorkoutLiveText.setLines(null, "Squat", EntryProgress(4, 4), deadlift, WeightUnit.KILOGRAMS).text).isEqualTo("All sets done")
        assertThat(WorkoutLiveText.setLines("Pull day", null, null, null, WeightUnit.KILOGRAMS).title).isEqualTo("Pull day")
    }

    @Test
    fun `lines never repeat each other`() {
        val same = WorkoutLiveText.LiveLines.of("Rest", "rest", subText = "Rest")
        assertThat(same.text).isEqualTo("In progress")
        assertThat(same.subText).isNull()
        assertThat(WorkoutLiveText.LiveLines.of("Squat", "", "Squat").text).isEqualTo("In progress")
        // A workout named like its exercise does not show twice.
        assertThat(WorkoutLiveText.setLines("Squat", "Squat", EntryProgress(3, 0), null, WeightUnit.KILOGRAMS).subText).isNull()
    }

    @Test
    fun `task text never repeats the title`() {
        val spec = NotificationSpec(title = "Menu import", text = "menu import", ongoing = true)
        assertThat(TaskNotificationText.nonRepeating(spec, finished = false)).isEqualTo("Working")
        assertThat(TaskNotificationText.nonRepeating(spec, finished = true)).isEqualTo("Done")
        assertThat(TaskNotificationText.nonRepeating(spec.copy(text = "Reading the menu"), false)).isEqualTo("Reading the menu")
    }

    @Test
    fun `the countdown chronometer ends at the rest end time and the elapsed one counts from the moved start`() {
        assertThat(WorkoutLiveText.restEndsAt(1_000_000, 72)).isEqualTo(1_072_000)
        assertThat(WorkoutLiveText.restEndsAt(1_000_000, -5)).isEqualTo(1_000_000)
        assertThat(WorkoutLiveText.elapsedBase(5_000, 2_000)).isEqualTo(7_000)
    }

    @Test
    fun `the notification accent follows the theme colour and is none for the wallpaper choice`() {
        assertThat(com.zeroindex.intake.domain.theme.NotificationAccent.argb("lime")).isEqualTo(0xFFD4F25A.toInt())
        assertThat(com.zeroindex.intake.domain.theme.NotificationAccent.argb("crimson")).isEqualTo(0xFFF76486.toInt())
        assertThat(com.zeroindex.intake.domain.theme.NotificationAccent.argb("wallpaper")).isNull()
    }
}

class WorkoutLiveGuardTest {
    @Test
    fun `an ended session can never post again, a reopened one can`() {
        val guard = WorkoutLiveGuard()
        assertThat(guard.isEnded("a")).isFalse()
        guard.end("a")
        assertThat(guard.isEnded("a")).isTrue()
        assertThat(guard.isEnded("b")).isFalse()
        guard.end("a")
        assertThat(guard.isEnded("a")).isTrue()
        guard.begin("a")
        assertThat(guard.isEnded("a")).isFalse()
    }

    @Test
    fun `the rest-done alert is dropped once the session ended or no workout is open`() {
        val guard = WorkoutLiveGuard()
        assertThat(guard.allowsRestAlert("a")).isTrue()
        assertThat(guard.allowsRestAlert(null)).isFalse()
        guard.end("a")
        assertThat(guard.allowsRestAlert("a")).isFalse()
        guard.begin("a")
        assertThat(guard.allowsRestAlert("a")).isTrue()
    }

    @Test
    fun `a tap opens the session in progress, never the id on the notification, and no session means a stale notification`() {
        assertThat(WorkoutLiveTap.target("live")).isEqualTo("live")
        assertThat(WorkoutLiveTap.target(null)).isNull()
        assertThat(WorkoutLiveTap.isStale(null)).isTrue()
        assertThat(WorkoutLiveTap.isStale("live")).isFalse()
    }
}

class ExportPartialFileTest {
    @Test
    fun `a failed export that can be retried keeps its file emptied, so Retry has somewhere to write`() {
        assertThat(ExportPartialFile.afterEnd(ExportEnd.FAILED, retryOffered = true)).isEqualTo(PartialFileAction.EMPTY)
        assertThat(ExportPartialFile.afterEnd(ExportEnd.INTERRUPTED, retryOffered = true)).isEqualTo(PartialFileAction.EMPTY)
    }

    @Test
    fun `cancelling, dismissing, or a failure with no Retry deletes the file so no 0-byte file is left`() {
        assertThat(ExportPartialFile.afterEnd(ExportEnd.CANCELLED, retryOffered = true)).isEqualTo(PartialFileAction.DELETE)
        assertThat(ExportPartialFile.afterEnd(ExportEnd.FAILED, retryOffered = false)).isEqualTo(PartialFileAction.DELETE)
        assertThat(ExportPartialFile.afterEnd(ExportEnd.INTERRUPTED, retryOffered = false)).isEqualTo(PartialFileAction.DELETE)
        assertThat(ExportPartialFile.onDismiss()).isEqualTo(PartialFileAction.DELETE)
    }

    @Test
    fun `only a plain export can be retried into the same file`() {
        assertThat(ExportPartialFile.retryOffered(withPassphrase = false)).isTrue()
        assertThat(ExportPartialFile.retryOffered(withPassphrase = true)).isFalse()
    }
}
