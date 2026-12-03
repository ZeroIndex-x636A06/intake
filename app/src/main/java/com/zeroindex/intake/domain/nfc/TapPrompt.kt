package com.zeroindex.intake.domain.nfc

import com.zeroindex.intake.domain.model.MealSlot
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One food of a meal template at an amount, with the per-100 g figures the tap prompt totals. Pure data. */
data class PromptFood(
    val name: String,
    val grams: Double,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val proteinListed: Boolean = true,
    val carbsListed: Boolean = true,
    val fatListed: Boolean = true,
)

/**
 * One food of the template that matches the person's allergen profile now: the allergens by name (as the local engine
 * reports them) and whether it is a CONTAINS match ([blocks]) or a softer MAY_CONTAIN one.
 */
data class PromptConflict(val food: String, val allergens: List<String>, val blocks: Boolean)

/**
 * What the repository hands over for a template: its name, its foods, the foods that raised an allergen warning and the
 * conflicts behind them (food, allergen, tier). [conflicts] is what the sheet shows before Log can be pressed.
 */
data class PromptSource(
    val name: String,
    val foods: List<PromptFood>,
    val warn: List<String>,
    val conflicts: List<PromptConflict> = emptyList(),
    /** "Almond milk: check the label for dairy": foods that need a second look but do not conflict. Null when none. */
    val labelNote: String? = null,
)

/** A macro total in whole grams. A food nobody listed the figure for is unknown, not 0 g (same rule as the list). */
data class MacroTotal(val grams: Int, val complete: Boolean, val anyListed: Boolean) {
    val text: String
        get() = when {
            !anyListed -> "not listed"
            complete -> "$grams g"
            else -> "$grams g+"
        }
}

/** The log prompt a tapped tag raises, as the sheet shows it. */
sealed interface TapPrompt {
    /** The tap was understood and the meal is being looked up (the database can take a moment on a cold start). */
    data class Loading(val templateId: String) : TapPrompt

    data class Meal(
        val templateId: String,
        val name: String,
        val kcal: Int,
        val protein: MacroTotal,
        val carbs: MacroTotal,
        val fat: MacroTotal,
        /** The first few food names, then [moreCount] more. */
        val items: List<String>,
        val moreCount: Int,
        val warn: List<String>,
        val slot: MealSlot,
        /** Foods that match the allergen profile, shown as a banner up front. Empty: nothing to confirm. */
        val conflicts: List<PromptConflict> = emptyList(),
        /** A result to show in the sheet itself (a log that was refused), or null. */
        val message: String? = null,
        /** A soft "check the label" note, shown before Log (not a conflict: nothing to confirm). Null when none. */
        val labelNote: String? = null,
        /** A log is running: a second press of Log does nothing. */
        val logging: Boolean = false,
    ) : TapPrompt {
        val hasConflict: Boolean get() = conflicts.isNotEmpty()
        val blocked: Boolean get() = conflicts.any { it.blocks }
    }

    /** Nothing to log: a broken link or a meal that is gone. [message] says why. */
    data class Broken(val message: String) : TapPrompt
}

object TapPromptRules {
    const val MAX_SHOWN_ITEMS = 4
    const val GONE_MESSAGE = "That tag's meal no longer exists. Write the tag again from Food, Library, Meal templates."
    const val BROKEN_MESSAGE = "This tag does not hold a meal Intake can read."

    /** The first few names and how many are left: with 6 foods, 3 names and 3 more; with 4 or fewer, all of them. */
    fun preview(names: List<String>): Pair<List<String>, Int> =
        if (names.size <= MAX_SHOWN_ITEMS) names to 0 else names.take(MAX_SHOWN_ITEMS - 1) to names.size - (MAX_SHOWN_ITEMS - 1)

    fun moreText(count: Int): String? = if (count > 0) "+$count more" else null

    fun build(templateId: String, source: PromptSource, slot: MealSlot): TapPrompt.Meal {
        val foods = source.foods
        fun amount(f: PromptFood, per100: Double) = (per100 * f.grams / 100.0).takeIf { it.isFinite() } ?: 0.0
        fun macro(listed: (PromptFood) -> Boolean, per100: (PromptFood) -> Double): MacroTotal {
            val on = foods.filter(listed)
            return MacroTotal(
                grams = on.sumOf { amount(it, per100(it)) }.roundToInt(),
                complete = foods.isNotEmpty() && on.size == foods.size,
                anyListed = on.isNotEmpty(),
            )
        }
        val (shown, more) = preview(foods.map { it.name })
        return TapPrompt.Meal(
            templateId = templateId,
            name = source.name,
            kcal = foods.sumOf { amount(it, it.kcalPer100g) }.roundToInt(),
            protein = macro({ it.proteinListed }, { it.proteinPer100g }),
            carbs = macro({ it.carbsListed }, { it.carbsPer100g }),
            fat = macro({ it.fatListed }, { it.fatPer100g }),
            items = shown,
            moreCount = more,
            warn = source.warn,
            slot = slot,
            conflicts = source.conflicts,
            labelNote = source.labelNote,
        )
    }

    /** "dairy" or "dairy and egg" or "dairy, egg and soy": the distinct allergens of [conflicts], in order. */
    fun allergenList(conflicts: List<PromptConflict>): String {
        val names = conflicts.flatMap { it.allergens }.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        return when (names.size) {
            0 -> "something you avoid"
            1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
    }

    /** The banner headline: names the allergen, and says contains or may contain as the engine decided. */
    fun bannerTitle(conflicts: List<PromptConflict>): String {
        val hard = conflicts.filter { it.blocks }
        return if (hard.isNotEmpty()) "Contains ${allergenList(hard)}, which you avoid"
        else "May contain ${allergenList(conflicts)}, which you avoid"
    }

    /** The banner body: the foods, each with its allergen. */
    fun bannerBody(conflicts: List<PromptConflict>): String =
        conflicts.joinToString("; ") { c ->
            c.food + if (c.allergens.isEmpty()) "" else " (" + c.allergens.joinToString(", ") + ")"
        }

    /**
     * The words under "Log anyway": the warning is not cleared, it stays on the entry. Same wording as the standard
     * "Log it anyway" path (`AllergenOverride`).
     */
    fun confirmText(name: String, conflicts: List<PromptConflict>): String =
        "$name has ${allergenList(conflicts)} in it, which you avoid. The warning stays on the entry: it is logged as " +
            "\"Logged despite: ${allergenList(conflicts)}\". Only log it if you have checked it is safe for you."

    /**
     * True when everything in [fresh] was already shown to the person. A confirmation covers only the conflicts they
     * saw; if the profile changed in between and a new food now conflicts, the sheet is refreshed and asks again.
     */
    fun confirmationCovers(shown: List<PromptConflict>, fresh: List<PromptConflict>): Boolean =
        fresh.all { f ->
            shown.any { s ->
                s.food == f.food && (s.blocks || !f.blocks) &&
                    f.allergens.all { a -> s.allergens.any { it.equals(a, ignoreCase = true) } }
            }
        }

    const val CHANGED_MESSAGE = "This meal's allergen warnings changed. Read them again before you log."
    const val UNREADABLE_MESSAGE = "Intake could not open your meals just now. Tap the card again."
    const val TAG_MOVED_MESSAGE = "Intake could not read that card. Hold it flat against the back of the phone for a second and tap again."

    fun withSlot(p: TapPrompt?, slot: MealSlot): TapPrompt? = if (p is TapPrompt.Meal) p.copy(slot = slot) else p
}

/**
 * The one tap prompt waiting for the person. It lives in a ViewModel, not in the Activity, so a tap that arrives
 * before the UI is composed is kept until the UI shows it, and it stays through rotation. A prompt stays until the
 * person answers it ([dismiss]) or a newer tap replaces it.
 */
class TapPromptHolder {
    private val state = MutableStateFlow<TapPrompt?>(null)
    val prompt: StateFlow<TapPrompt?> = state

    /** A tap arrived: show the sheet now (looking up) or the broken-link message. A newer tap replaces an older one. */
    fun show(p: TapPrompt) {
        state.value = p
    }

    /**
     * A tap for [templateId] arrived. Returns true when a lookup should start (the Loading sheet is now showing). A tap
     * for the meal that is already loading or already on screen is a no-op (the card is often read twice while it is held
     * against the phone, and a second read must not reset the sheet or its slot choice); a tap for another meal replaces
     * the sheet.
     */
    fun tapped(templateId: String): Boolean {
        when (val now = state.value) {
            is TapPrompt.Loading -> if (now.templateId == templateId) return false
            is TapPrompt.Meal -> if (now.templateId == templateId) return false
            else -> Unit
        }
        state.value = TapPrompt.Loading(templateId)
        return true
    }

    /**
     * Log was pressed. Returns the meal to log, or null when there is none or a log is already running, so the first
     * press logs and a second does nothing. The sheet stays up (showing "Logging") until [dismiss] or [refused].
     */
    fun beginLog(): TapPrompt.Meal? {
        val now = state.value as? TapPrompt.Meal ?: return null
        if (now.logging) return null
        val next = now.copy(logging = true, message = null)
        state.value = next
        return next
    }

    /** The log was refused: show [fresh] (the meal as it checks now) with [message] in the sheet, keeping the person's slot. */
    fun refused(templateId: String, fresh: TapPrompt.Meal, message: String) {
        val now = state.value as? TapPrompt.Meal ?: return
        if (now.templateId != templateId) return
        state.value = fresh.copy(slot = now.slot, message = message, logging = false)
    }

    /**
     * The lookup for [templateId] finished. Applied only while that tap is still the one on screen and still looking up,
     * so a slow lookup cannot bring back a prompt the person already dismissed or overwrite a newer tap.
     */
    fun resolve(templateId: String, result: TapPrompt) {
        val now = state.value
        if (now is TapPrompt.Loading && now.templateId == templateId) state.value = result
    }

    /** Shows [p] unless a meal is already on screen (a failed card read must not wipe a sheet that is open). */
    fun showUnlessMeal(p: TapPrompt) {
        if (state.value !is TapPrompt.Meal) state.value = p
    }

    fun pickSlot(slot: MealSlot) {
        state.value = TapPromptRules.withSlot(state.value, slot)
    }

    fun dismiss() {
        state.value = null
    }
}

/**
 * Whether an Activity should act on its intent. Not on a recreation from saved state (the system replays the launch
 * intent after rotation or process death and the tap was already answered), and not when the intent was already
 * consumed (marked by the caller once handled), so a tap raises its prompt exactly once.
 */
object TapIntentGuard {
    /**
     * An intent is handled unless it was already consumed. A recreation does NOT count as consumed on its own: the
     * activity can be recreated before its first onResume (a configuration change during the start), and then the first
     * instance never answered the tap. Only an intent that was actually handled is marked, and that mark is carried across
     * a recreation by [carryOver].
     */
    fun shouldHandle(alreadyConsumed: Boolean): Boolean = !alreadyConsumed

    /** The consumed mark the new instance's intent has: set when either the old instance saved it or the intent carries it. */
    fun carryOver(savedConsumed: Boolean, intentConsumed: Boolean): Boolean = savedConsumed || intentConsumed
}

/** What the activity does with an intent it is handed. */
sealed interface TapIntentPlan {
    /** Nothing to do (already answered, or not a tag or link intent). */
    data object Skip : TapIntentPlan

    /** Apply this routing decision. */
    data class Route(val tap: TagTap) : TapIntentPlan

    /** A tag the system did not parse (TECH or TAG discovered, no data, no records): read the card itself. */
    data object ReadTag : TapIntentPlan
}

/**
 * Every way an NFC intent can reach MainActivity, as a pure function over what the Android adapter reads off the Intent.
 *
 * - NDEF_DISCOVERED with data (the manifest filter matched the tag's URI): routed by the link.
 * - NDEF_DISCOVERED with only EXTRA_NDEF_MESSAGES (no data URI, or a MIME type): routed by the records.
 * - TECH_DISCOVERED / TAG_DISCOVERED carrying records: routed by the records.
 * - TECH_DISCOVERED / TAG_DISCOVERED with only EXTRA_TAG ([hasTag]): [TapIntentPlan.ReadTag], the app reads the card itself.
 * - ACTION_MAIN (launcher, or the application record alone): [TapIntentPlan.Skip]. No tag data reaches the app, so nothing
 *   can be done.
 */
object TapIntentPlanner {
    fun plan(
        action: String?,
        dataString: String?,
        records: List<RawRecord>,
        hasTag: Boolean,
        alreadyConsumed: Boolean,
    ): TapIntentPlan {
        if (!TapIntentGuard.shouldHandle(alreadyConsumed)) return TapIntentPlan.Skip
        val tap = TagTapRouter.route(action, dataString, records)
        return when {
            tap is TagTap.Ignore -> TapIntentPlan.Skip
            tap is TagTap.NotOurs && hasTag && records.isEmpty() && dataString == null -> TapIntentPlan.ReadTag
            else -> TapIntentPlan.Route(tap)
        }
    }
}
