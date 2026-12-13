package com.zeroindex.intake.domain.task

/** One named step of a task with its share of the bar. */
data class Stage(val label: String, val weight: Int)

/**
 * A task made of named stages, each worth a share ([Stage.weight]) of the whole bar. The overall fraction is the weights
 * of the finished stages plus the current stage's own fraction times its weight. When the current stage cannot say how
 * far it is, the whole bar is [TaskProgress.Indeterminate]: a number that is not known is never shown.
 */
class StagePlan(val stages: List<Stage>) {
    init {
        require(stages.isNotEmpty() && stages.all { it.weight > 0 }) { "a plan needs stages with positive weights" }
    }

    private val total = stages.sumOf { it.weight }

    /** [within] is the current stage's own 0..1 fraction, or null when unknown. */
    fun progress(stageIndex: Int, within: Float?): TaskProgress {
        if (within == null || within.isNaN()) return TaskProgress.Indeterminate
        val index = stageIndex.coerceIn(0, stages.lastIndex)
        val before = stages.take(index).sumOf { it.weight }
        val inside = within.coerceIn(0f, 1f) * stages[index].weight
        return TaskProgress.of(((before + inside) / total * TaskProgress.PERMILLE).toLong(), TaskProgress.PERMILLE)
    }

    /** Each stage's share of a bar that runs 0..[TaskProgress.PERMILLE]: the segments of a segmented progress bar. */
    fun segmentLengths(): List<Int> {
        val lengths = stages.map { (it.weight.toLong() * TaskProgress.PERMILLE / total).toInt() }.toMutableList()
        lengths[lengths.lastIndex] += TaskProgress.PERMILLE.toInt() - lengths.sum()
        return lengths
    }

    /** Every stage finished. */
    fun complete(): TaskProgress = TaskProgress.of(TaskProgress.PERMILLE, TaskProgress.PERMILLE)
}

/** The line and bar for one moment of a task. */
data class StageUpdate(val stage: String, val progress: TaskProgress, val chip: String? = null)
