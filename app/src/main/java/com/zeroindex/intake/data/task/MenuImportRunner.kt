package com.zeroindex.intake.data.task

import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.domain.ai.AiTrigger
import com.zeroindex.intake.data.ai.menu.MenuImportException
import com.zeroindex.intake.data.ai.menu.MenuIngestor
import com.zeroindex.intake.data.ai.menu.MenuNoTableException
import com.zeroindex.intake.data.ai.menu.MenuNutritionMerge
import com.zeroindex.intake.data.ai.menu.MenuProgress
import com.zeroindex.intake.data.ai.menu.PdfRoute
import com.zeroindex.intake.data.ai.menu.StagedItem
import com.zeroindex.intake.data.db.dao.MenuDao
import com.zeroindex.intake.data.db.entity.MenuRunStatus
import com.zeroindex.intake.data.db.entity.MenuSourceEntity
import com.zeroindex.intake.domain.menu.NutritionPrompt
import com.zeroindex.intake.domain.task.MenuImportStages
import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.TaskOutcome
import com.zeroindex.intake.domain.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the review screen needs besides the staged items, kept so a screen opened later shows the same notes. */
@Serializable
data class MenuImportNotes(val warnings: List<String> = emptyList(), val readOnPhone: Boolean = false, val chartNote: String? = null)

/**
 * A menu import as a background task. It runs the same [MenuIngestor.stage] as before with the same allergen rules (the local
 * engine judges every item; a model can only raise a warning), then saves the staged items in one transaction. The
 * person reviews them afterwards, exactly as before: nothing reaches the saved menu until they accept.
 *
 * The AI is called only because the person tapped Import or "Read it with AI"; the key is read from encrypted storage by the
 * gateway. The task's input holds the source's details, never a key.
 */
class MenuImportRunner @Inject constructor(
    private val ingestor: MenuIngestor,
    private val menuDao: MenuDao,
    private val clock: Clock,
    private val store: TaskInputStore,
) : TaskRunner {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val route = runCatching { PdfRoute.valueOf(input.params[P_ROUTE].orEmpty()) }.getOrDefault(PdfRoute.PHONE_ONLY)
        val source = json.decodeFromString(MenuSourceEntity.serializer(), input.params.getValue(P_SOURCE))
        val chart = input.params[P_CHART]?.let { json.decodeFromString(MenuSourceEntity.serializer(), it) }
        return if (chart != null) nutrition(chart, source, route, report) else main(source, route, report)
    }

    private fun toUpdate(p: MenuProgress): StageUpdate = MenuImportStages.update(p.phase, p.message, p.done, p.total, p.fraction)

    private suspend fun main(source: MenuSourceEntity, route: PdfRoute, report: (StageUpdate) -> Unit): TaskOutcome {
        // A source that is not saved yet is a new import: it is written only when the import succeeds, and a failed one
        // leaves no row behind. A saved source keeps its status, as before.
        val saved = menuDao.source(source.id) != null
        if (saved) menuDao.upsertSource(source.copy(lastStatus = MenuRunStatus.RUNNING, updatedAt = clock.nowMillis()))
        try {
            val outcome = ingestor.stage(source, AiTrigger.USER_ACTION, onProgress = { report(toUpdate(it)) }, pdfRoute = route)
            report(MenuImportStages.saving(outcome.items.size))
            ingestor.persistStaged(source, outcome.items)
            store.putResult(TaskKind.MENU_IMPORT, source.id, json.encodeToString(MenuImportNotes.serializer(), MenuImportNotes(outcome.warnings, outcome.readOnPhone, outcome.chartNote)))
            return TaskOutcome.Done(MenuImportStages.doneSummary(outcome.items.size, source.restaurantName), TaskLink.menuReview(source.id))
        } catch (e: MenuNoTableException) {
            // Nothing was sent anywhere. The screen says why and lets the person choose the AI path.
            if (saved) ingestor.markFailed(source, e.message ?: "No nutrition table was found.")
            return TaskOutcome.Failed(e.message ?: "No nutrition table was found.", retryable = false, outcome = NO_TABLE, link = TaskLink.MENU_SOURCES)
        } catch (e: CancellationException) {
            // Cancel was pressed: the source goes back to how it was before this run.
            if (saved) withContext(NonCancellable) { menuDao.upsertSource(source) }
            throw e
        } catch (e: Exception) {
            val reason = (e as? AiError)?.message ?: (e as? MenuImportException)?.message ?: "The import failed. Try again, or paste the menu text."
            if (saved) ingestor.markFailed(source, reason)
            return TaskOutcome.Failed(reason, link = TaskLink.MENU_SOURCES)
        }
    }

    /** The nutrition menu for an allergen chart: read as a source that is never saved, merged into the chart's items, kept for review. */
    private suspend fun nutrition(chart: MenuSourceEntity, staging: MenuSourceEntity, route: PdfRoute, report: (StageUpdate) -> Unit): TaskOutcome {
        try {
            val outcome = ingestor.stage(staging, AiTrigger.USER_ACTION, onProgress = { report(toUpdate(it)) }, pdfRoute = route)
            val nutrition = outcome.items.map { it.entity }
            if (NutritionPrompt.isAllergenOnly(nutrition.map { it.kcal })) {
                return TaskOutcome.Failed(
                    "That file has no calories either: it is another allergen chart. Choose the nutrition menu.",
                    retryable = false, link = TaskLink.MENU_SOURCES,
                )
            }
            val merged = MenuNutritionMerge.merge(menuDao.itemsOf(chart.id), nutrition, chart.id, clock.nowMillis())
            val warnings = outcome.warnings + buildList {
                if (merged.nutritionOnly > 0) add("${merged.nutritionOnly} item${if (merged.nutritionOnly == 1) "" else "s"} in the nutrition menu are not in the allergen chart. They are kept with their own allergen information only.")
            }
            val items = merged.items.map(::StagedItem)
            report(MenuImportStages.saving(items.size))
            ingestor.persistStaged(chart, items)
            store.putResult(TaskKind.MENU_IMPORT, chart.id, json.encodeToString(MenuImportNotes.serializer(), MenuImportNotes(warnings, false, merged.summary)))
            return TaskOutcome.Done(MenuImportStages.doneSummary(items.size, chart.restaurantName), TaskLink.menuReview(chart.id))
        } catch (e: MenuNoTableException) {
            return TaskOutcome.Failed(e.message ?: "No nutrition table was found.", retryable = false, outcome = NO_TABLE, link = TaskLink.MENU_SOURCES)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = (e as? AiError)?.message ?: (e as? MenuImportException)?.message ?: "The nutrition menu could not be read. Try again."
            return TaskOutcome.Failed(reason, link = TaskLink.MENU_SOURCES)
        }
    }

    companion object {
        const val P_SOURCE = "source"
        const val P_CHART = "chart"
        const val P_ROUTE = "route"
        const val NO_TABLE = "no_table"
    }
}
