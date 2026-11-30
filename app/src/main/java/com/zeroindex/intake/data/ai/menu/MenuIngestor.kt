package com.zeroindex.intake.data.ai.menu

import android.content.Context
import android.net.Uri
import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.AiGateway
import com.zeroindex.intake.data.ai.AiPart
import com.zeroindex.intake.data.ai.S
import com.zeroindex.intake.data.ai.ServerTool
import com.zeroindex.intake.data.db.dao.MenuDao
import androidx.room.withTransaction
import com.zeroindex.intake.data.db.entity.AllergenStatus
import com.zeroindex.intake.data.db.entity.MenuItemEntity
import com.zeroindex.intake.data.db.entity.MenuRunStatus
import com.zeroindex.intake.data.db.entity.MenuSourceEntity
import com.zeroindex.intake.data.db.entity.MenuSourceKind
import com.zeroindex.intake.data.repository.AllergenRepository
import com.zeroindex.intake.domain.ai.AiFeature
import com.zeroindex.intake.domain.ai.AiTrigger
import com.zeroindex.intake.domain.ai.MenuStructured
import com.zeroindex.intake.domain.ai.MenuText
import com.zeroindex.intake.domain.ai.StructuredMenuItem
import com.zeroindex.intake.domain.allergen.ModelAllergenClaim
import com.zeroindex.intake.domain.menu.AllergenChartParser
import com.zeroindex.intake.domain.menu.ChartItem
import com.zeroindex.intake.domain.menu.MenuTableParse
import com.zeroindex.intake.domain.menu.NutritionPrompt
import com.zeroindex.intake.domain.menu.NutritionTableParser
import com.zeroindex.intake.domain.menu.PositionedNutritionTable
import com.zeroindex.intake.domain.menu.MenuAllergenEvidence
import com.zeroindex.intake.domain.menu.StatedAllergens
import com.zeroindex.intake.domain.pdf.PdfChunkPlanner
import com.zeroindex.intake.domain.pdf.PdfDocument
import com.zeroindex.intake.domain.pdf.PdfUnsupportedException
import com.zeroindex.intake.domain.allergen.ModelAllergenPolicy
import com.zeroindex.intake.domain.time.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class ParsedMenu(val items: List<ParsedItem>)

@Serializable
data class ParsedItem(
    val name: String,
    val description: String,
    val ingredients: String,
    val kcal: Double?,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val macrosPublished: Boolean,
    val priceCents: Double?,
    val containsAllergens: List<String>,
    val allergenNotes: String,
)

/** A parsed item with the local engine's verdict, before anything is saved. */
data class StagedItem(val entity: MenuItemEntity, val accepted: Boolean = entity.allergenStatus != AllergenStatus.CONTAINS)

open class MenuImportException(message: String) : Exception(message)

/**
 * The on-phone reader found no nutrition table in a PDF (or this phone cannot read PDF text). Nothing was sent
 * anywhere. The message says why, and the person can choose to have the AI path read the file instead.
 */
class MenuNoTableException(message: String) : MenuImportException(message)

/** How a PDF is read: on the phone first, and whether the AI path may follow. */
enum class PdfRoute {
    /** On the phone; if it finds no table, stop with [MenuNoTableException] so the person can choose AI. */
    PHONE_ONLY,

    /** On the phone; if it finds no table, go on to the AI path (the scheduled refresh, which the person opted into). */
    PHONE_THEN_AI,

    /** Straight to the AI path: the person chose it after the phone found nothing. */
    AI_ONLY,
}

/**
 * Amendment §1 menu ingestion: fetch, extract, parse, then judge every item
 * locally before it can reach Plan B.
 *
 * Rules before models (SPEC-v3 "AI policy"): a page that publishes its menu
 * as schema.org `MenuItem` data is read directly with no model call. Only
 * unstructured text - a pasted menu, a PDF, a page without that data - goes
 * to a large-context model, and the gateway guards that call.
 *
 * Fetching is an ordinary request with an honest user agent. Pages built
 * entirely in JavaScript (Square Online, most ordering sites) come back
 * nearly empty, so for those the model reads the page itself through
 * OpenRouter's web_fetch. The exception is delivery marketplaces whose
 * terms forbid automated access: they get one ordinary request, and if that
 * is refused the import fails with a clear reason and a suggestion to use a
 * PDF or pasted text - it never tries another way in.
 */
/** What a menu import produced: the staged items, and plain notes about anything that could not be read. */
data class StageOutcome(
    val items: List<StagedItem>,
    val warnings: List<String> = emptyList(),
    /** True when the items were read on this phone from the PDF's own text, with no AI. */
    val readOnPhone: Boolean = false,
    /** Set when the file was an allergen chart (no nutrition values): the line the review sheet shows instead of a count. */
    val chartNote: String? = null,
)

/** Where an import is up to, for the progress line. [fraction] is null when it cannot be told. */
data class MenuProgress(
    val message: String,
    val fraction: Float? = null,
    /** Which step this is, and how many of how many (requests, dishes): the real counts behind the progress bar. */
    val phase: com.zeroindex.intake.domain.task.MenuPhase = com.zeroindex.intake.domain.task.MenuPhase.OPEN,
    val done: Int = 0,
    val total: Int = 0,
)

@Singleton
class MenuIngestor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fetcher: MenuFetcher,
    private val gateway: AiGateway,
    private val phonePdf: PhonePdfText,
    private val allergens: AllergenRepository,
    private val menuDao: MenuDao,
    private val clock: Clock,
    private val db: com.zeroindex.intake.data.db.IntakeDatabase,
) {
    /**
     * Fetches and parses one source into staged items. Writes nothing. [trigger] says why a model may be
     * called: a person tapping Import, or the weekly refresh they switched on.
     *
     * Everything here runs off the main thread, whichever scope called it: the download and the cap, reading
     * and splitting a PDF, the allergen check of every item, and the model calls themselves. [onProgress] says
     * where it is up to, and cancelling the caller cancels the download or the request in flight.
     */
    suspend fun stage(
        source: MenuSourceEntity,
        trigger: AiTrigger,
        onProgress: (MenuProgress) -> Unit = {},
        pdfRoute: PdfRoute = PdfRoute.PHONE_THEN_AI,
        /**
         * False for the no-AI step of the nearby search: a page that publishes no structured menu, which would go to
         * the model, stops with [MenuNoTableException] instead. PDFs are governed by [pdfRoute].
         */
        allowAi: Boolean = true,
    ): StageOutcome = withContext(Dispatchers.Default) {
        val avoided = allergens.avoidedAllergens()
        val parts: List<AiPart>
        val tools: List<ServerTool>
        when (source.kind) {
            MenuSourceKind.TEXT -> {
                parts = listOf(AiPart.Text(source.pastedText.orEmpty().take(MenuText.MAX_CHARS)))
                tools = emptyList()
            }
            MenuSourceKind.PDF -> {
                onProgress(MenuProgress("Opening the PDF…"))
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(Uri.parse(source.location))?.use { readPdfStream(it) }
                } ?: throw MenuImportException("The PDF could not be opened. Pick it again.")
                return@withContext stagePdf(source, bytes, avoided, trigger, onProgress, pdfRoute)
            }
            MenuSourceKind.URL -> {
                onProgress(MenuProgress("Downloading…"))
                val fetched = fetcher.fetch(source.location) { read, total ->
                    onProgress(
                        MenuProgress(
                            "Downloading… ${read / 1024} KB" + (total?.let { " of ${it / 1024} KB" } ?: ""),
                            total?.let { (read.toFloat() / it).coerceIn(0f, 1f) },
                        ),
                    )
                }
                if (fetched is Fetched.Refused) throw MenuImportException(fetched.message)
                if (fetched is Fetched.Pdf) return@withContext stagePdf(source, fetched.bytes, avoided, trigger, onProgress, pdfRoute)
                val page = fetched as? Fetched.Page
                // The deterministic path: structured menu data on the page needs no model.
                val structured = page?.html?.let(MenuStructured::parse).orEmpty()
                if (structured.isNotEmpty()) {
                    return@withContext StageOutcome(stageItems(source, structured.map(::toParsed), avoided, structured = true))
                }
                if (!allowAi) {
                    throw MenuNoTableException("That page does not publish its menu in a form that can be read without AI.")
                }
                val text = page?.text
                if (text != null && !MenuText.looksBlocked(text)) {
                    parts = listOf(AiPart.Text("Menu page text from ${source.location}:\n\n$text"))
                    tools = emptyList()
                } else if (MenuText.forbidsScraping(source.location)) {
                    throw MenuImportException(
                        "This site blocks automated access and its terms forbid scraping. " +
                            "Save the menu as a PDF or paste its text instead.",
                    )
                } else {
                    parts = listOf(AiPart.Text("Read the menu at ${source.location} and extract it."))
                    tools = listOf(ServerTool.WebFetch(maxUses = 4, maxContentTokens = 60_000))
                }
            }
        }

        onProgress(MenuProgress("Reading ${source.restaurantName}'s menu…", phase = com.zeroindex.intake.domain.task.MenuPhase.READ))
        val parsed = gateway.structured(
            feature = AiFeature.MENU_IMPORT,
            trigger = trigger,
            serializer = ParsedMenu.serializer(),
            schema = MenuPrompts.schema,
            system = MenuPrompts.system(source.restaurantName, avoided),
            parts = parts,
            tools = tools,
        ).value

        StageOutcome(stageItems(source, parsed.items, avoided, structured = false, onProgress = onProgress))
    }

    /**
     * Items an AI model estimated from a menu's wording when no nutrition page could be found. They are labelled as
     * estimates, never as published nutrition, and no estimate is ever "clear": with no ingredient list the verdict is
     * at best "check the label". The local allergen engine and the raise-only model policy still apply.
     */
    suspend fun stageEstimates(source: MenuSourceEntity, items: List<ParsedItem>): List<StagedItem> {
        val avoided = allergens.avoidedAllergens()
        val marked = items.filter { it.kcal != null && it.protein != null }.map {
            it.copy(
                macrosPublished = false,
                // The model's ingredient list is a guess too: it moves into the description, so the item carries no
                // ingredient text and can never read as "ingredients listed". What the model says the item contains is
                // kept as a stated "May contain" line, so it raises a warning now and whenever the allergens change.
                description = listOf(
                    MenuAllergenEvidence.ESTIMATE_NOTE,
                    it.description,
                    it.ingredients.takeIf { g -> g.isNotBlank() }?.let { g -> "Guessed ingredients: $g" }.orEmpty(),
                ).filter { d -> d.isNotBlank() }.joinToString(" · "),
                ingredients = MenuAllergenEvidence.claimsAsText(it.containsAllergens),
            )
        }
        return stageItems(source, marked, avoided, structured = true).map { st ->
            val e = st.entity
            st.copy(entity = e.copy(allergenStatus = com.zeroindex.intake.data.db.entity.worseOf(AllergenStatus.CHECK_LABEL, e.allergenStatus) ?: AllergenStatus.CHECK_LABEL))
        }
    }

    /**
     * A PDF, from a link or a picked file. It is split into a few pages per request ([PdfChunkPlanner]) and
     * each piece goes to OpenRouter's PDF input with the free text engine, so no request is huge and a failure
     * costs one piece, not the import. The pieces' items are merged ([MenuMerge]) and every item is then judged
     * by the local allergen engine; a "Contains:" line in the PDF can only raise a warning, never clear one.
     */
    private suspend fun stagePdf(
        source: MenuSourceEntity,
        bytes: ByteArray,
        avoided: Set<String>,
        trigger: AiTrigger,
        onProgress: (MenuProgress) -> Unit,
        route: PdfRoute,
    ): StageOutcome {
        if (route != PdfRoute.AI_ONLY) {
            readOnPhone(source, bytes, route, onProgress)?.let { return it }
        }
        onProgress(MenuProgress("Reading the PDF's pages…", phase = com.zeroindex.intake.domain.task.MenuPhase.READ))
        val doc = try {
            PdfDocument.parse(bytes)
        } catch (e: PdfUnsupportedException) {
            throw MenuImportException("${e.message} Choose a different PDF, or paste the menu text instead.")
        }
        if (doc.pageCount > PdfChunkPlanner.MAX_PAGES) {
            throw MenuImportException(
                "This PDF has ${doc.pageCount} pages, and the limit is ${PdfChunkPlanner.MAX_PAGES}. " +
                    "Use a shorter PDF, or paste the part of the menu you want.",
            )
        }
        val chunks = PdfChunkPlanner.plan((0 until doc.pageCount).map(doc::estimatedBytes))
        val results = ArrayList<List<ParsedItem>>()
        val warnings = ArrayList<String>()
        var stoppedBy: AiError? = null
        var firstFailure: AiError? = null

        for ((i, chunk) in chunks.withIndex()) {
            coroutineContext.ensureActive()
            onProgress(
                MenuProgress(
                    "Reading ${chunk.label} of ${doc.pageCount} (request ${i + 1} of ${chunks.size})…",
                    i.toFloat() / chunks.size,
                    phase = com.zeroindex.intake.domain.task.MenuPhase.READ, done = i, total = chunks.size,
                ),
            )
            val part = doc.extract(chunk.from, chunk.to)
            try {
                val parsed = gateway.structured(
                    feature = AiFeature.MENU_IMPORT,
                    trigger = trigger,
                    serializer = ParsedMenu.serializer(),
                    schema = MenuPrompts.schema,
                    system = MenuPrompts.system(source.restaurantName, avoided, pdfPages = "${chunk.label} of ${doc.pageCount}"),
                    parts = listOf(
                        AiPart.Pdf(part, "menu-p${chunk.from + 1}-${chunk.to + 1}.pdf"),
                        AiPart.Text("Extract every menu item on ${chunk.label} of this ${doc.pageCount}-page PDF."),
                    ),
                    // A page of a nutrition table is dozens of rows; leave room for all of them.
                    maxTokens = 16_000,
                ).value
                results += parsed.items
            } catch (e: AiError) {
                if (e.endsImport()) {
                    stoppedBy = e
                    break
                }
                if (firstFailure == null) firstFailure = e
                warnings += "${chunk.label.replaceFirstChar { it.uppercase() }} could not be read (${e.failureKind.label.lowercase()})."
            }
        }

        val merged = MenuMerge.merge(results)
        // Say what really happened: the request that failed, not "no items" when every request failed.
        if (merged.isEmpty()) {
            throw stoppedBy ?: firstFailure
                ?: MenuImportException("The AI read the PDF but found no menu items in it. If it is an allergen chart with no nutrition values, only a phone that can read PDF text (Android 15 or later) can import it.")
        }
        stoppedBy?.let {
            warnings += "Stopped early: ${it.message} The items below are the pages read so far."
        }
        return StageOutcome(stageItems(source, merged, avoided, structured = false, onProgress = onProgress), warnings)
    }

    /**
     * The no-AI route: the platform's PDF reader gives the text, [NutritionTableParser] reads the table, and every row
     * is judged by the local allergen engine. Returns null when no table was found and the AI path may follow
     * ([PdfRoute.PHONE_THEN_AI]); throws [MenuNoTableException] when the person is to be asked first.
     */
    private suspend fun readOnPhone(
        source: MenuSourceEntity,
        bytes: ByteArray,
        route: PdfRoute,
        onProgress: (MenuProgress) -> Unit,
    ): StageOutcome? {
        onProgress(MenuProgress("Reading the PDF on this phone…", phase = com.zeroindex.intake.domain.task.MenuPhase.READ))
        val why: String = when (val read = phonePdf.read(bytes)) {
            is PhonePdfText.Result.Pages -> {
                onProgress(MenuProgress("Looking for a nutrition table…", phase = com.zeroindex.intake.domain.task.MenuPhase.READ))
                // Two readers: the line reader, and one that works from where each word sits on the page, for wide tables
                // whose headings are rotated and whose names wrap round the numbers. The one that reads more rows wins.
                val lineTable = NutritionTableParser.parse(read.pages)
                val placedTable = if (read.fragments.isNotEmpty()) PositionedNutritionTable.parse(read.fragments) else null
                val table = if (placedTable != null && placedTable.rows.size > lineTable.rows.size) placedTable else lineTable
                if (table.foundTable) {
                    val warnings = if (table.skipped > 0) {
                        listOf(
                            "${table.skipped} line${if (table.skipped == 1) "" else "s"} that looked like menu items were left out because their numbers did not fit the columns. Nothing was guessed.",
                        )
                    } else {
                        emptyList()
                    }
                    return StageOutcome(stageTable(source, table, onProgress), warnings, readOnPhone = true)
                }
                val chart = AllergenChartParser.parse(read.fragments)
                if (chart.foundChart) {
                    val warnings = buildList {
                        if (chart.skippedTables > 0) add("${chart.skippedTables} table${if (chart.skippedTables == 1) "" else "s"} in the chart could not be matched to its allergen columns and were left out.")
                        val unplaced = chart.items.count { !it.marksPlaced }
                        if (unplaced > 0) add("$unplaced row${if (unplaced == 1) "" else "s"} had marks that could not be placed under one allergen exactly. Check those with the restaurant.")
                    }
                    return StageOutcome(
                        stageChart(source, chart.items, onProgress), warnings, readOnPhone = true,
                        chartNote = "Allergen chart: ${chart.items.size} items, no calories or macros in this file.",
                    )
                }
                "The reader on this phone found no nutrition table in that file. It needs a PDF with selectable text."
            }
            is PhonePdfText.Result.Unsupported -> read.reason
            is PhonePdfText.Result.Failed -> read.reason
        }
        if (route == PdfRoute.PHONE_ONLY) throw MenuNoTableException(why)
        return null
    }

    /** Judges each table row with the local engine, handing it the restaurant's stated allergens as structured inputs. */
    private suspend fun stageTable(source: MenuSourceEntity, table: MenuTableParse, onProgress: (MenuProgress) -> Unit = {}): List<StagedItem> {
        val now = clock.nowMillis()
        val scan = allergens.menuScanner()
        return table.rows.mapIndexed { index, row ->
            coroutineContext.ensureActive()
            matching(onProgress, index, table.rows.size)
            // A chart lists the major allergens an item contains. An item it lists none for says so in words, so the
            // item carries ingredient information and is not shown as "ingredients not listed".
            // A table with no allergen column says nothing about allergens: the item keeps "ingredients not listed".
            val ingredients = if (row.allergensStated) row.stated.toText().ifBlank { CHART_LISTS_NONE } else ""
            val description = listOfNotNull(
                row.category,
                row.servingWeightG?.let { "${num(it)} g serving" } ?: row.servingLabel,
                "saturated fat ${num(row.saturatedFatG)} g",
                "sodium ${num(row.sodiumMg)} mg",
                "fibre ${num(row.fiberG)} g",
                "sugars ${num(row.sugarsG)} g",
                "cooked or made where other allergens are present".takeIf { row.sharedFacility },
            ).joinToString(" · ")
            val verdict = withContext(Dispatchers.Default) { scan(row.name, description, ingredients) }
            StagedItem(
                MenuItemEntity(
                    sourceId = source.id,
                    restaurantName = source.restaurantName,
                    name = row.name,
                    description = description,
                    ingredientsText = ingredients,
                    kcal = row.kcal,
                    proteinG = row.proteinG,
                    carbsG = row.carbsG,
                    fatG = row.fatG,
                    macrosPublished = true,
                    allergenStatus = when {
                        verdict.blocks -> AllergenStatus.CONTAINS
                        verdict.mayContain.isNotEmpty() -> AllergenStatus.MAY_CONTAIN
                        verdict.checkLabel.isNotEmpty() || !row.allergensStated -> AllergenStatus.CHECK_LABEL
                        else -> AllergenStatus.CLEAR
                    },
                    allergenMatches = verdict.matches.map { it.matchedTerm }.distinct().joinToString(", "),
                    importedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    /**
     * An allergen chart has names, sizes and tick marks but no nutrition. Every item keeps "check the label" at best:
     * a blank cell only means the chart marks nothing there, never that the item is free of it. Ticks and asterisks
     * reach the engine as structured contains and may-contain inputs, so they can only raise a verdict.
     */
    private suspend fun stageChart(source: MenuSourceEntity, items: List<ChartItem>, onProgress: (MenuProgress) -> Unit = {}): List<StagedItem> {
        val now = clock.nowMillis()
        val scan = allergens.menuScanner()
        return items.mapIndexed { index, row ->
            coroutineContext.ensureActive()
            matching(onProgress, index, items.size)
            val label = if (row.size != null) "${row.name} (${row.size})" else row.name
            val ingredients = row.stated.toText()
            val description = listOfNotNull(
                row.category,
                "vegan".takeIf { row.vegan },
                "vegetarian".takeIf { row.vegetarian },
                "nutrition not listed in this chart",
                "marks in this row could not be placed exactly: check with the restaurant".takeIf { !row.marksPlaced },
            ).joinToString(" · ")
            val verdict = withContext(Dispatchers.Default) { scan(label, description, ingredients) }
            StagedItem(
                MenuItemEntity(
                    sourceId = source.id,
                    restaurantName = source.restaurantName,
                    name = label,
                    description = description,
                    ingredientsText = ingredients,
                    kcal = null,
                    proteinG = null,
                    carbsG = null,
                    fatG = null,
                    macrosPublished = false,
                    allergenStatus = when {
                        verdict.blocks -> AllergenStatus.CONTAINS
                        verdict.mayContain.isNotEmpty() -> AllergenStatus.MAY_CONTAIN
                        else -> AllergenStatus.CHECK_LABEL
                    },
                    allergenMatches = verdict.matches.map { it.matchedTerm }.distinct().joinToString(", "),
                    importedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    private fun num(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else "%.1f".format(java.util.Locale.US, v)

    /** Problems with the account or the connection stop the whole import; a bad page only costs that page. */
    /** One dish is about to be checked against the allergens: [index] of [total] are done. */
    private fun matching(onProgress: (MenuProgress) -> Unit, index: Int, total: Int) =
        onProgress(MenuProgress("Checking allergens on this phone…", index.toFloat() / total, phase = com.zeroindex.intake.domain.task.MenuPhase.MATCH, done = index, total = total))

    private fun AiError.endsImport(): Boolean = when (this) {
        AiError.NoKey, AiError.Off, is AiError.BudgetReached, is AiError.NotAllowed, AiError.Unauthorized,
            AiError.InsufficientCredits, is AiError.Network, is AiError.RateLimited, is AiError.NoModel,
            // The gateway already tried the other compatible models; every page would fail the same way.
            AiError.NoEndpointForPrivacy, AiError.NoEndpointForParameters -> true
        AiError.Timeout, is AiError.Refused, is AiError.Server, is AiError.BadResponse -> false
    }

    private fun toParsed(item: StructuredMenuItem) = ParsedItem(
        name = item.name,
        description = item.description,
        ingredients = "",
        kcal = item.kcal,
        protein = item.protein,
        carbs = item.carbs,
        fat = item.fat,
        macrosPublished = item.kcal != null,
        priceCents = item.priceCents,
        containsAllergens = emptyList(),
        allergenNotes = "",
    )

    /**
     * Judges each parsed dish with the local allergen engine. Dishes read straight from structured data have
     * no ingredient panel and no model second opinion, so they are never marked clear: at best "check the
     * label", which keeps them out of Plan B's offers until the person has looked.
     */
    private suspend fun stageItems(
        source: MenuSourceEntity,
        items: List<ParsedItem>,
        avoided: Set<String>,
        structured: Boolean,
        onProgress: (MenuProgress) -> Unit = {},
    ): List<StagedItem> {
        if (items.isEmpty()) throw MenuImportException("No menu items were found on that page.")
        val now = clock.nowMillis()
        return items.mapIndexed { index, item ->
            coroutineContext.ensureActive()
            matching(onProgress, index, items.size)
            // A "Contains: ... ; May contain: ..." line in the text is also handed over as structured allergens.
            val stated = StatedAllergens.parse(item.ingredients)
            val local = allergens.scan(
                name = item.name,
                ingredients = listOf(item.description, item.ingredients).filter { it.isNotBlank() }.joinToString("\n"),
                structuredContains = stated.contains,
                structuredTraces = stated.mayContain,
            )
            val verdict = ModelAllergenPolicy.merge(
                local = listOf(local),
                claims = listOf(ModelAllergenClaim(item.name, item.containsAllergens, item.allergenNotes)),
                avoided = avoided,
                source = "Menu import",
                aliases = allergens.engineAliases(),
            ).scan
            StagedItem(
                MenuItemEntity(
                    sourceId = source.id,
                    restaurantName = source.restaurantName,
                    name = item.name,
                    description = item.description,
                    ingredientsText = item.ingredients,
                    kcal = item.kcal,
                    proteinG = item.protein,
                    carbsG = item.carbs,
                    fatG = item.fat,
                    macrosPublished = item.macrosPublished,
                    allergenStatus = when {
                        verdict.blocks -> AllergenStatus.CONTAINS
                        verdict.mayContain.isNotEmpty() -> AllergenStatus.MAY_CONTAIN
                        verdict.checkLabel.isNotEmpty() || item.ingredients.isBlank() -> AllergenStatus.CHECK_LABEL
                        else -> AllergenStatus.CLEAR
                    },
                    allergenMatches = verdict.matches.map { it.matchedTerm }.distinct().joinToString(", "),
                    priceCents = item.priceCents?.toInt(),
                    importedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    /** Replaces the source's items with [items]; the previous run is soft deleted. */
    suspend fun commit(source: MenuSourceEntity, items: List<MenuItemEntity>) {
        val now = clock.nowMillis()
        val toSave = keepNutritionOnRefresh(source, items, now)
        menuDao.softDeleteItemsOf(source.id, now)
        menuDao.upsertItems(toSave)
        menuDao.upsertSource(
            source.copy(lastRunAt = now, lastStatus = MenuRunStatus.OK, lastError = null, itemCount = toSave.size, updatedAt = now),
        )
    }

    /**
     * Keeps a finished import for review ([StagedImports]): the staged items are stored under the source's hidden staging
     * source and the source reads "To review". Called for every import path, so closing the review loses nothing. A
     * previous staged import of the same source is replaced (soft deleted).
     */
    suspend fun persistStaged(source: MenuSourceEntity, items: List<StagedItem>) {
        val now = clock.nowMillis()
        val stagingId = StagedImports.stagingId(source.id)
        // One transaction: a process that dies half way leaves the previous state, never half a staged import.
        db.withTransaction {
            menuDao.softDeleteItemsOf(stagingId, now)
            menuDao.upsertSource(StagedImports.stagingSource(source, items.size, now))
            menuDao.upsertItems(StagedImports.toRows(source, items, now))
            menuDao.upsertSource(StagedImports.markToReview(source, now))
        }
    }

    /** The staged items kept for [source], or an empty list when there are none. */
    suspend fun loadStaged(source: MenuSourceEntity): List<StagedItem> =
        StagedImports.fromRows(source, menuDao.itemsOf(StagedImports.stagingId(source.id)))

    /** The person accepted: saves [items]' accepted ones to [source], then clears the staged copy (soft delete). */
    suspend fun commitStaged(source: MenuSourceEntity, items: List<StagedItem>) {
        commit(source, StagedImports.acceptedEntities(source, items))
        clearStaged(source.id)
    }

    /** "Discard import": the staged items are soft deleted and the source goes back to how it read before. */
    suspend fun discardStaged(source: MenuSourceEntity) {
        val now = clock.nowMillis()
        clearStaged(source.id)
        val current = menuDao.source(source.id) ?: return
        val saved = menuDao.itemsOf(source.id).size
        menuDao.upsertSource(current.copy(lastStatus = StagedImports.statusAfterDiscard(saved), lastError = null, updatedAt = now))
    }

    private suspend fun clearStaged(sourceId: String) {
        val now = clock.nowMillis()
        val stagingId = StagedImports.stagingId(sourceId)
        menuDao.softDeleteItemsOf(stagingId, now)
        menuDao.softDeleteSource(stagingId, now)
    }

    /**
     * Re-reading an allergen chart must not throw away the nutrition added to it earlier: the fresh chart rows are
     * merged with what is saved, so nutrition stays and the allergens are refreshed (the union, raise only).
     */
    private suspend fun keepNutritionOnRefresh(source: MenuSourceEntity, items: List<MenuItemEntity>, now: Long): List<MenuItemEntity> {
        if (!NutritionPrompt.isAllergenOnly(items.map { it.kcal })) return items
        val saved = menuDao.itemsOf(source.id).filter { it.kcal != null }
        if (saved.isEmpty()) return items
        return MenuNutritionMerge.merge(chart = items, nutrition = saved, sourceId = source.id, now = now).items
    }

    suspend fun markFailed(source: MenuSourceEntity, reason: String) {
        val now = clock.nowMillis()
        menuDao.upsertSource(source.copy(lastRunAt = now, lastStatus = MenuRunStatus.FAILED, lastError = reason, updatedAt = now))
    }

    /**
     * The scheduled run: no one is there to review, so items the local engine
     * found to contain an allergen are stored but marked, and Plan B only
     * ever offers items marked clear.
     */
    suspend fun runScheduled(): Int {
        var ok = 0
        menuDao.sources().filter { it.enabled && it.kind != MenuSourceKind.TEXT && !StagedImports.needsReview(it.lastStatus) }.forEach { source ->
            runCatching { stage(source, AiTrigger.OPT_IN_SCHEDULE) }
                .onSuccess { staged -> commit(source, staged.items.map { it.entity }); ok++ }
                .onFailure { markFailed(source, (it as? AiError)?.message ?: it.message ?: "Import failed") }
        }
        return ok
    }
}

internal const val CHART_LISTS_NONE = "Restaurant allergen chart: no major allergens listed"

/** The menu-import prompt and schema, shared with the in-app benchmark so both measure the same request. */
internal object MenuPrompts {
    fun system(restaurant: String, avoided: Set<String>, pdfPages: String? = null) = buildString {
        appendLine("You extract a restaurant menu into structured items. The restaurant is $restaurant.")
        appendLine("One entry per orderable dish or drink. Skip section headers, prices-only lines and boilerplate.")
        appendLine("Copy ingredients and descriptions as written. Never invent dishes.")
        appendLine(
            "Use nutrition the menu publishes (macrosPublished true). Otherwise estimate per standard serving from the " +
                "description, or use null when there is too little to go on.",
        )
        if (pdfPages != null) {
            appendLine(
                "You are reading $pdfPages of a restaurant's nutrition and allergen PDF. Each table row is one menu " +
                    "item. Take calories, total fat, total carbohydrate and protein from the column the header names, " +
                    "in kcal and grams, and set macrosPublished to true. If a row says \"Contains: ...\", copy that line " +
                    "exactly into ingredients and list the same allergens in containsAllergens. If the PDF prints no nutrition " +
                    "values (an allergen chart of ticks and asterisks), set kcal, protein, carbs and fat to null and " +
                    "macrosPublished to false: never estimate or invent numbers for a PDF, and never list an allergen the " +
                    "chart does not mark. Section titles, " +
                    "footnotes and column headers are not items. Skip a row that is cut off by the page edge.",
            )
        }
        appendLine(
            "For every item also list in containsAllergens each major allergen (milk, egg, wheat, soy, peanut, tree nut, fish, " +
                "shellfish, sesame) you know it contains, for example a McDonald's Hotcakes item contains milk, egg and wheat. " +
                "Leaving one out never means the item is free of it.",
        )
        if (avoided.isNotEmpty()) {
            appendLine(
                "The user avoids ${avoided.joinToString()}. For each item list any of these it contains or is likely " +
                    "to contain - cheese, butter, cream, sauces, dressings - in containsAllergens with a short reason.",
            )
        }
        append("Reply with JSON only, matching the schema.")
    }

    val schema = S.obj(
        "items" to S.array(
            S.obj(
                "name" to S.string(),
                "description" to S.string(),
                "ingredients" to S.string("As listed; empty if none"),
                "kcal" to S.nullableNumber(),
                "protein" to S.nullableNumber(),
                "carbs" to S.nullableNumber(),
                "fat" to S.nullableNumber(),
                "macrosPublished" to S.boolean(),
                "priceCents" to S.nullableNumber(),
                "containsAllergens" to S.array(S.string()),
                "allergenNotes" to S.string(),
            ),
        ),
    )
}
