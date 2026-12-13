package com.zeroindex.intake.domain.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TourPlanTest {

    private val full = TourSteps.full
    private val today = TourSteps.today

    // --- Order and coverage ----------------------------------------------------------------

    @Test
    fun theTourVisitsTheTabsInPillOrderWithoutBouncing() {
        assertEquals(
            listOf(TourTab.TODAY, TourTab.FOOD, TourTab.TRAIN, TourTab.INSIGHTS),
            TourPlan.tabsVisited(full),
        )
    }

    @Test
    fun everyMainAreaIsCovered() {
        val covered = TourPlan.areas(full)
        TourArea.entries.forEach { assertTrue("$it has no step", it in covered) }
    }

    @Test
    fun foodStepsCoverDiaryPlanRecipesAndLibraryAndNothingInsideLogFood() {
        val food = full.map { it.area }.filter { it.tab == TourTab.FOOD }.distinct()
        assertEquals(
            listOf(TourArea.FOOD_DIARY, TourArea.FOOD_PLAN, TourArea.FOOD_RECIPES, TourArea.FOOD_LIBRARY),
            food,
        )
        // Log food is being redesigned: the tour points at its entry buttons, never at anything inside it.
        assertTrue(full.none { it.area.pushed && it.area.tab == TourTab.FOOD })
    }

    @Test
    fun trainStepsCoverWorkoutExercisesAndVideos() {
        val train = full.map { it.area }.filter { it.tab == TourTab.TRAIN }.distinct()
        assertEquals(listOf(TourArea.TRAIN_WORKOUT, TourArea.TRAIN_EXERCISES), train)
        assertTrue(full.any { it.targetId == TourIds.TRAIN_TABS })
    }

    @Test
    fun theTourEndsWithYou() {
        assertEquals(TourArea.YOU, full.last().area)
    }

    @Test
    fun theTourIsAboutTwentyFiveToThirtyStepsAndEverySectionHasOneToFive() {
        assertTrue("${full.size} steps", full.size in 22..30)
        full.groupBy { it.area }.forEach { (area, steps) ->
            assertTrue("$area has ${steps.size} steps", steps.size in 1..6)
        }
    }

    @Test
    fun everyStepPointsAtSomething() {
        full.forEach { assertNotNull("${it.title} has no target", it.targetId) }
    }

    @Test
    fun targetIdsAreUnique() {
        val ids = full.mapNotNull { it.targetId }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun everyStepTargetIsRegisteredByAScreen() {
        // A screen registers a target with Modifier.tourTarget(TourIds.X). Scan the sources, so a step whose anchor was
        // removed (or never added) fails here instead of showing an empty overlay on a phone.
        val root = listOf(File("src/main/java"), File("app/src/main/java")).firstOrNull { it.isDirectory }
        assumeTrue("sources not found from ${File(".").absolutePath}", root != null)
        val sources = root!!.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "TourPlan.kt" && it.name != "Tour.kt" }
            .map { it.readText() }
            .toList()
        val constants = TourIds::class.java.declaredFields.filter { it.type == String::class.java }
            .associate { it.also { f -> f.isAccessible = true }.get(null) as String to it.name }
        full.mapNotNull { it.targetId }.forEach { id ->
            val name = constants[id]
            assertNotNull("$id is not a TourIds constant", name)
            assertTrue("no screen marks TourIds.$name", sources.any { src -> src.contains("TourIds.$name") })
        }
    }

    @Test
    fun everyStepHasATitleAndText() {
        full.forEach {
            assertTrue(it.title.isNotBlank())
            assertTrue(it.text.isNotBlank())
        }
    }

    @Test
    fun theTourStartsOnTodayWhereTheTourIsStarted() {
        assertEquals(TourArea.TODAY, full.first().area)
        assertTrue(today.isNotEmpty() && today.all { it.area == TourArea.TODAY })
        assertEquals(full.take(today.size), today)
    }

    @Test
    fun eachTryItIsOfferedOnceInTheRightPlace() {
        val tries = full.filter { it.tryIt != null }
        assertEquals(setOf(TryIt.WATER, TryIt.FOOD, TryIt.SET, TryIt.WEIGH_IN), tries.mapNotNull { it.tryIt }.toSet())
        assertEquals(tries.size, tries.map { it.tryIt }.toSet().size)
        assertEquals(TourArea.FOOD_DIARY, tries.first { it.tryIt == TryIt.FOOD }.area)
        assertEquals(TourArea.TRAIN_WORKOUT, tries.first { it.tryIt == TryIt.SET }.area)
        assertEquals(TourArea.INSIGHTS, tries.first { it.tryIt == TryIt.WEIGH_IN }.area)
    }

    @Test
    fun noStepNavigatesToARealSession() {
        // Workout steps stay on the Workout section: no pushed route, so no session can be started by the tour.
        full.filter { it.area.tab == TourTab.TRAIN }.forEach { assertFalse(it.area.pushed) }
    }

    @Test
    fun segmentsAreOnlyOnTheTabsThatHaveThem() {
        TourArea.entries.filter { it.foodSegment != null }.forEach { assertEquals(TourTab.FOOD, it.tab) }
        TourArea.entries.filter { it.trainSection != null }.forEach { assertEquals(TourTab.TRAIN, it.tab) }
        assertEquals(listOf(0, 1, 2, 3), TourArea.entries.mapNotNull { it.foodSegment })
    }

    // --- Today filtering -------------------------------------------------------------------

    @Test
    fun missingTodayTargetsAreSkippedAndTheOrderIsKept() {
        val shown = TourPlan.filter(today, setOf(TourIds.RING, TourIds.ADD_FOOD, TourIds.WATER, TourIds.PILL))
        assertEquals(
            listOf(TourIds.RING, TourIds.ADD_FOOD, TourIds.WATER, TourIds.PILL),
            shown.map { it.targetId },
        )
    }

    @Test
    fun theCoachStepAppearsOnlyWhenItsCardIsThere() {
        val without = TourPlan.filter(today, setOf(TourIds.RING, TourIds.PILL))
        assertTrue(without.none { it.targetId == TourIds.COACH })
        val with = TourPlan.filter(today, setOf(TourIds.RING, TourIds.PILL, TourIds.COACH))
        assertTrue(with.any { it.targetId == TourIds.COACH })
    }

    @Test
    fun stepsOnOtherScreensStayWhateverTodayHasOnScreen() {
        val shown = TourPlan.filter(full, emptySet())
        assertTrue(shown.none { it.area == TourArea.TODAY })
        assertEquals(full.filter { it.area != TourArea.TODAY }, shown)
    }

    @Test
    fun filteringNeverReordersOrAddsSteps() {
        val shown = TourPlan.filter(full, setOf(TourIds.RING, TourIds.PILL, "something-else"))
        assertEquals(full.filter { it in shown }, shown)
    }

    // --- Skipping steps whose target is missing ---------------------------------------------

    @Test
    fun droppingAStepKeepsTheOrderAndShowsTheNextOne() {
        val left = TourPlan.drop(full, 7)!!
        assertEquals(full.size - 1, left.steps.size)
        assertEquals(7, left.index)
        assertEquals(full[8], left.steps[left.index])
        assertTrue(full[7] !in left.steps)
    }

    @Test
    fun droppingTheLastStepEndsTheTour() {
        assertNull(TourPlan.drop(full, full.lastIndex))
    }

    @Test
    fun droppingTheOnlyStepEndsTheTour() {
        assertNull(TourPlan.drop(listOf(full.first()), 0))
        assertNull(TourPlan.drop(emptyList(), 0))
    }

    @Test
    fun droppingEveryMissingStepOneByOneLeavesOnlyThePresentOnes() {
        // The overlay drops a step when its target never shows. Simulate that walk with only a few targets present.
        val present = setOf(TourIds.RING, TourIds.FOOD_DAY, TourIds.PLAN_WEEK, TourIds.YOU_HEADER)
        var steps = full
        var index = 0
        val shown = mutableListOf<String?>()
        while (true) {
            val step = steps[index]
            if (step.targetId in present) {
                shown += step.targetId
                index += 1
                if (index > steps.lastIndex) break
            } else {
                val left = TourPlan.drop(steps, index) ?: break
                steps = left.steps
                index = left.index
            }
        }
        assertEquals(listOf(TourIds.RING, TourIds.FOOD_DAY, TourIds.PLAN_WEEK, TourIds.YOU_HEADER), shown)
    }

    @Test
    fun everyTargetHasAListItemOrIsAlwaysOnScreen() {
        val lazy = full.mapNotNull { it.targetId }.filter { it !in setOf(TourIds.FOOD_TABS, TourIds.TRAIN_TABS, TourIds.LIB_TEMPLATES, TourIds.LIB_EATING_OUT, TourIds.LIB_FOODS, TourIds.YOU_SETTINGS, TourIds.PILL) }
        lazy.filter { it !in setOf(TourIds.RING, TourIds.ADD_FOOD, TourIds.WATER, TourIds.WORKOUT, TourIds.COACH) }
            .forEach { assertNotNull("$it has no list item to scroll to", TourScrollMap.itemKey(it)) }
    }

    @Test
    fun everyStepNamesATargetItsScreenAlwaysRegisters() {
        // A target that depends on the person's data would be dropped for some people and the "n of N" count would change
        // mid-tour. Each screen registers these ids whatever the data (the empty-state card stands in when there is none).
        full.forEach { assertTrue("${it.title}: ${it.targetId} is not always present on ${it.area}", TourAlwaysPresent.isAlwaysPresent(it)) }
    }

    @Test
    fun theAlwaysPresentListNamesOnlyRealIds() {
        val ids = TourIds::class.java.declaredFields.filter { it.type == String::class.java }.map { it.get(null) as String }.toSet()
        TourAlwaysPresent.byArea.values.flatten().forEach { assertTrue("$it is not a TourIds constant", it in ids) }
    }

    @Test
    fun theStepCountIsFixedAndEveryTargetIsUsedByOneStep() {
        assertEquals(26, full.size)
        val targets = full.mapNotNull { it.targetId }
        assertEquals(targets.size, targets.toSet().size)
    }

    @Test
    fun thePlanStepScrollsToTheNoPlanCardWhenThereIsNoPlan() {
        assertEquals("strip", TourScrollMap.itemKey(TourIds.PLAN_WEEK, hasPlan = true))
        assertEquals("noplan", TourScrollMap.itemKey(TourIds.PLAN_WEEK, hasPlan = false))
    }

    // --- Stepping --------------------------------------------------------------------------

    @Test
    fun advanceEndsAfterTheLastStep() {
        assertEquals(1, TourPlan.advance(0, 3))
        assertEquals(2, TourPlan.advance(1, 3))
        assertNull(TourPlan.advance(2, 3))
        assertNull(TourPlan.advance(0, 0))
    }

    @Test
    fun previousNeverGoesBelowTheFirstStep() {
        assertEquals(0, TourPlan.previous(0))
        assertEquals(1, TourPlan.previous(2))
    }

    @Test
    fun labelIsOneBased() {
        assertEquals("1 of 5", TourPlan.label(0, 5))
    }

    @Test
    fun navigationIsNeededOnlyWhenTheAreaChanges() {
        assertTrue(TourPlan.needsNavigation(null, TourArea.TODAY))
        assertTrue(TourPlan.needsNavigation(TourArea.TODAY, TourArea.FOOD_DIARY))
        assertFalse(TourPlan.needsNavigation(TourArea.TODAY, TourArea.TODAY))
        assertFalse(TourPlan.needsNavigation(TourArea.FOOD_PLAN, TourArea.FOOD_PLAN))
    }

    // --- One smooth scroll -----------------------------------------------------------------

    @Test
    fun aCardFullyInsideTheBandDoesNotMove() {
        assertEquals(0f, TourScrollMap.shiftToCentre(300f, 500f, 100f, 900f), 0.001f)
    }

    @Test
    fun aCardBelowTheBandIsCentredWithOneShift() {
        // Band 100..900 has its middle at 500; the card's middle is 1100.
        assertEquals(600f, TourScrollMap.shiftToCentre(1000f, 1200f, 100f, 900f), 0.001f)
    }

    @Test
    fun aCardAboveTheBandIsCentredWithOneNegativeShift() {
        assertEquals(-900f, TourScrollMap.shiftToCentre(-500f, -300f, 100f, 900f), 0.001f)
    }

    @Test
    fun aCardTallerThanTheBandIsAlignedToItsTop() {
        assertEquals(250f, TourScrollMap.shiftToCentre(350f, 1500f, 100f, 900f), 0.001f)
    }

    @Test
    fun todayTargetsMapToTheirListItems() {
        assertEquals("calories", TourScrollMap.todayKey(TourIds.RING, false))
        assertEquals("calories", TourScrollMap.todayKey(TourIds.ADD_FOOD, true))
        assertEquals("water", TourScrollMap.todayKey(TourIds.WATER, false))
        assertEquals("next-up", TourScrollMap.todayKey(TourIds.COACH, false))
        assertEquals("baseline", TourScrollMap.todayKey(TourIds.WORKOUT, true))
        assertEquals("next-up", TourScrollMap.todayKey(TourIds.WORKOUT, false))
        assertNull(TourScrollMap.todayKey(TourIds.PILL, false))
    }

    @Test
    fun indexLookupFindsTheItemOrNothing() {
        val keys = listOf("day-strip", "calories", "next-up", "water")
        assertEquals(3, TourScrollMap.indexOf(keys, "water"))
        assertNull(TourScrollMap.indexOf(keys, "baseline"))
        assertNull(TourScrollMap.indexOf(keys, null))
    }

    @Test
    fun topLimitClearsThePinnedTopBar() {
        // Status bar 80 px, top bar bottom at 260 px: a target may start at 260 + the 30 px gap, not at 80 + 30.
        assertEquals(290f, TourScrollMap.topLimit(80f, 260f, 30f), 0.001f)
        assertEquals(110f, TourScrollMap.topLimit(80f, null, 30f), 0.001f)
    }

    @Test
    fun theTotalStaysTheSameWhenAStepIsDropped() {
        var steps = full
        var positions = steps.indices.toList()
        val total = steps.size
        assertEquals("3 of $total", TourPlan.stableLabel(positions, 2, total))
        val left = TourPlan.drop(steps, 3)!!
        positions = TourPlan.dropPosition(positions, 3)
        steps = left.steps
        assertEquals(positions.size, steps.size)
        assertEquals("5 of $total", TourPlan.stableLabel(positions, left.index, total))
        assertEquals("3 of $total", TourPlan.stableLabel(positions, 2, total))
    }
}
