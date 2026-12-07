package com.zeroindex.intake.domain.script

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.plan.PlanFileParser
import com.zeroindex.intake.domain.plan.PlanWeekExtras
import com.zeroindex.intake.domain.plan.PlannedMealSlot
import java.time.LocalTime
import org.junit.Test

class MealTimesTest {

    private fun minutes(text: String) = MealPlacement.parseTime(text)

    @Test fun `24 hour and 12 hour times parse`() {
        assertThat(minutes("7:30")).isEqualTo(7 * 60 + 30)
        assertThat(minutes("07:30")).isEqualTo(7 * 60 + 30)
        assertThat(minutes("19:30")).isEqualTo(19 * 60 + 30)
        assertThat(minutes("0:05")).isEqualTo(5)
        assertThat(minutes("7:30am")).isEqualTo(7 * 60 + 30)
        assertThat(minutes("7:30 PM")).isEqualTo(19 * 60 + 30)
        assertThat(minutes("12:15pm")).isEqualTo(12 * 60 + 15)
        assertThat(minutes("12:15am")).isEqualTo(15)
        assertThat(minutes("12pm")).isEqualTo(12 * 60)
        assertThat(minutes("12am")).isEqualTo(0)
        assertThat(minutes("7pm")).isEqualTo(19 * 60)
        assertThat(minutes("7 a.m.")).isEqualTo(7 * 60)
        assertThat(minutes("noon")).isEqualTo(12 * 60)
        assertThat(minutes("midnight")).isEqualTo(0)
    }

    @Test fun `things that are not times are rejected`() {
        listOf("7", "25:00", "7:60", "13pm", "0pm", "soon", "", "7:5", "24:00").forEach {
            assertThat(minutes(it)).isNull()
        }
    }

    private fun ok(value: String) = (MealPlacement.parse(value) as MealPlacement.Parsed.Ok).placement

    @Test fun `a value can hold a time, a meal or both in any order`() {
        assertThat(ok("6:30pm")).isEqualTo(MealPlacement(18 * 60 + 30, null))
        assertThat(ok("at 7:30")).isEqualTo(MealPlacement(7 * 60 + 30, null))
        assertThat(ok("@7:30")).isEqualTo(MealPlacement(7 * 60 + 30, null))
        assertThat(ok("Lunch")).isEqualTo(MealPlacement(null, MealSlot.LUNCH))
        assertThat(ok("supper")).isEqualTo(MealPlacement(null, MealSlot.DINNER))
        assertThat(ok("dinner at 6:30pm")).isEqualTo(MealPlacement(18 * 60 + 30, MealSlot.DINNER))
        assertThat(ok("12:15 pm lunch")).isEqualTo(MealPlacement(12 * 60 + 15, MealSlot.LUNCH))
    }

    @Test fun `bad values explain themselves`() {
        listOf("brunch", "7", "dinner lunch", "7:30 8:30", "").forEach {
            assertThat(MealPlacement.parse(it)).isInstanceOf(MealPlacement.Parsed.Bad::class.java)
        }
    }

    // ---- the script ----

    private fun weekOf(extra: String) = MealPlanScript.parse("# Meal plan: T\n## Week 1: Dish\n$extra\n").also {
        assertThat(it.errors).isEmpty()
    }.document!!.file.weeks.single()

    @Test fun `At sets the planned time`() {
        val w = weekOf("At: 6:30pm")
        assertThat(w.mealTime).isEqualTo("18:30")
        assertThat(w.mealSlot).isEmpty()
    }

    @Test fun `Meal sets the slot and Slot is the same label`() {
        assertThat(weekOf("Meal: breakfast").mealSlot).isEqualTo("BREAKFAST")
        assertThat(weekOf("Slot: snack").mealSlot).isEqualTo("SNACK")
    }

    @Test fun `a slot and a time together`() {
        val w = weekOf("Meal: dinner at 5:45 pm")
        assertThat(w.mealSlot).isEqualTo("DINNER")
        assertThat(w.mealTime).isEqualTo("17:45")
        val v = weekOf("Meal: lunch\nAt: 12:15pm")
        assertThat(v.mealSlot).isEqualTo("LUNCH")
        assertThat(v.mealTime).isEqualTo("12:15")
    }

    @Test fun `no At or Meal line leaves the week exactly as before`() {
        val w = weekOf("Protein: beef\nServings: 4")
        assertThat(w.mealTime).isEmpty()
        assertThat(w.mealSlot).isEmpty()
        assertThat(w.proteinType).isEqualTo("beef")
    }

    @Test fun `the shipped sample and old scripts still parse and a week keeps no time unless given`() {
        val r = MealPlanScript.parse("# Meal plan: Old\n## Week 1: Tacos\nTime: 45 min\nIngredients:\n- 3 lb beef\n")
        assertThat(r.errors).isEmpty()
        assertThat(r.document!!.file.weeks.single().mealTime).isEmpty()
    }

    private fun firstError(extra: String) =
        MealPlanScript.parse("# Meal plan: T\n## Week 1: Dish\n$extra\n").errors.first()

    @Test fun `a bad time is bad-meal-time and a bad meal name is bad-meal-slot`() {
        assertThat(firstError("At: 7").code).isEqualTo(DiagnosticCode.BAD_MEAL_TIME)
        assertThat(firstError("At: 25:00").code).isEqualTo(DiagnosticCode.BAD_MEAL_TIME)
        assertThat(firstError("Meal: brunch").code).isEqualTo(DiagnosticCode.BAD_MEAL_SLOT)
    }

    @Test fun `a time or meal given twice is a duplicate`() {
        assertThat(firstError("At: 7:30\nAt: 8:30").code).isEqualTo(DiagnosticCode.DUPLICATE_KEY)
        assertThat(firstError("Meal: lunch\nSlot: dinner").code).isEqualTo(DiagnosticCode.DUPLICATE_KEY)
        assertThat(firstError("At: 7:30\nMeal: dinner at 8:00").code).isEqualTo(DiagnosticCode.DUPLICATE_KEY)
    }

    @Test fun `time and slot round trip through the printer and the plan file validates`() {
        val doc = MealPlanScript.parse("# Meal plan: T\n## Week 1: Dish\nMeal: dinner\nAt: 18:30\n").document!!
        assertThat(MealPlanScript.print(doc)).contains("Meal: dinner\nAt: 18:30")
        assertThat(MealPlanScript.parse(MealPlanScript.print(doc)).document).isEqualTo(doc)
        assertThat(PlanFileParser.validate(doc.file)).isEmpty()
    }

    @Test fun `a plan file with a malformed time or slot is invalid`() {
        val good = MealPlanScript.parse("# Meal plan: T\n## Week 1: Dish\nAt: 7:30\n").document!!.file
        val badTime = good.copy(weeks = good.weeks.map { it.copy(mealTime = "7:30pm") })
        val badSlot = good.copy(weeks = good.weeks.map { it.copy(mealSlot = "BRUNCH") })
        assertThat(PlanFileParser.validate(badTime)).isNotEmpty()
        assertThat(PlanFileParser.validate(badSlot)).isNotEmpty()
    }

    // ---- storage and slot choice ----

    @Test fun `week extras keep the time and slot, and old notes still decode`() {
        val e = PlanWeekExtras(note = "n", mealTime = "07:30", mealSlot = "BREAKFAST")
        val back = PlanWeekExtras.decode(e.encode())
        assertThat(back.mealTime).isEqualTo("07:30")
        assertThat(back.mealSlot).isEqualTo("BREAKFAST")
        assertThat(back.note).isEqualTo("n")
        assertThat(PlanWeekExtras.decode("plain old note").note).isEqualTo("plain old note")
        assertThat(PlanWeekExtras(note = "just a note").encode()).isEqualTo("just a note")
    }

    private fun slot(name: String, time: String, now: LocalTime) =
        PlannedMealSlot.resolve(MealPlacement.slotOfName(name), MealPlacement.parseStored(time), now)

    @Test fun `an explicit slot wins, then an explicit time, then the clock`() {
        val evening = LocalTime.of(19, 0)
        assertThat(slot("LUNCH", "", evening)).isEqualTo(MealSlot.LUNCH)
        assertThat(slot("LUNCH", "07:30", evening)).isEqualTo(MealSlot.LUNCH)
        assertThat(slot("", "07:30", evening)).isEqualTo(MealSlot.BREAKFAST)
        assertThat(slot("", "12:15", evening)).isEqualTo(MealSlot.LUNCH)
        assertThat(slot("", "18:45", LocalTime.of(7, 0))).isEqualTo(MealSlot.DINNER)
        assertThat(slot("", "22:30", LocalTime.of(7, 0))).isEqualTo(MealSlot.DINNER)
        // no time, no slot: the nearest meal to the clock, exactly as before
        assertThat(slot("", "", LocalTime.of(7, 0))).isEqualTo(MealSlot.BREAKFAST)
        assertThat(slot("", "", evening)).isEqualTo(MealSlot.DINNER)
        assertThat(slot("", "", LocalTime.of(22, 0))).isEqualTo(PlannedMealSlot.forTime(LocalTime.of(22, 0)))
    }
}
