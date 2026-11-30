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

/** What the repository hands over for a template: its name, its foods and the foods that raised an allergen warning. */
data class PromptSource(val name: String, val foods: List<PromptFood>, val warn: List<String>)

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
    ) : TapPrompt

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
        )
    }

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
     * The lookup for [templateId] finished. Applied only while that tap is still the one on screen and still looking up,
     * so a slow lookup cannot bring back a prompt the person already dismissed or overwrite a newer tap.
     */
    fun resolve(templateId: String, result: TapPrompt) {
        val now = state.value
        if (now is TapPrompt.Loading && now.templateId == templateId) state.value = result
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
    fun shouldHandle(recreatedFromSavedState: Boolean, alreadyConsumed: Boolean): Boolean =
        !recreatedFromSavedState && !alreadyConsumed
}
