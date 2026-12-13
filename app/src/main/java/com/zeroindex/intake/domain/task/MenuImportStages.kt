package com.zeroindex.intake.domain.task

/** Where a menu import is, in the order it happens. */
enum class MenuPhase { OPEN, READ, MATCH }

/**
 * The stages of a menu import and how far each is: opening or downloading the file, reading it (a few pages at a time for
 * a PDF), matching every dish against the person's allergens on this phone, then saving. The numbers are real counts
 * (bytes downloaded, requests done over requests planned, dishes checked over dishes found).
 */
object MenuImportStages {
    val plan = StagePlan(
        listOf(
            Stage("Opening", 10),
            Stage("Reading the menu", 70),
            Stage("Matching allergens", 15),
            Stage("Saving", 5),
        ),
    )
    private const val OPEN = 0
    private const val READ = 1
    private const val MATCH = 2
    private const val SAVE = 3

    /**
     * [message] is the importer's own line ("Reading pages 1-3 of 12 (request 1 of 4)…"). [done] and [total] count the
     * unit of the phase (requests, dishes); [fraction] is a known 0..1 share such as bytes downloaded, or null.
     */
    fun update(phase: MenuPhase, message: String, done: Int = 0, total: Int = 0, fraction: Float? = null): StageUpdate = when (phase) {
        MenuPhase.OPEN -> StageUpdate(message, plan.progress(OPEN, fraction))
        MenuPhase.READ -> StageUpdate(
            message,
            plan.progress(READ, if (total > 0) done.toFloat() / total else fraction),
            chip = if (total > 0) "$done/$total" else null,
        )
        MenuPhase.MATCH -> StageUpdate(
            if (total > 0) "Matching allergens: $done of $total dishes" else message,
            plan.progress(MATCH, if (total > 0) done.toFloat() / total else null),
            chip = if (total > 0) "$done/$total" else null,
        )
    }

    /** The write at the end: a single transaction, so there is no honest fraction inside it. */
    fun saving(dishes: Int): StageUpdate = StageUpdate(
        "Saving $dishes ${if (dishes == 1) "dish" else "dishes"}",
        plan.progress(SAVE, 0f),
    )

    fun finished(): StageUpdate = StageUpdate("Done", plan.complete())

    /** "42 dishes read from Joe's Diner. Review them to save." */
    fun doneSummary(dishes: Int, restaurant: String): String =
        "$dishes ${if (dishes == 1) "dish" else "dishes"} read from $restaurant. Review them to save."
}
