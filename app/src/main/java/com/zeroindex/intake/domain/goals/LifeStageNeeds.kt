package com.zeroindex.intake.domain.goals

/**
 * What pregnancy and breastfeeding add, and the rules that come with them. No deficit is planned for either.
 *
 * Energy (US Institute of Medicine dietary reference intakes, as ACOG and most guides use them): nothing extra in the
 * first trimester, +340 kcal a day in the second and +452 in the third; +330 kcal a day while exclusively
 * breastfeeding in the first six months. Water (EFSA 2010): +300 ml a day pregnant, +700 ml breastfeeding.
 */
object LifeStageNeeds {

    fun extraKcal(stage: LifeStage, trimester: Int): Int = when (stage) {
        LifeStage.NONE -> 0
        LifeStage.PREGNANT -> when (trimester.coerceIn(1, 3)) { 1 -> 0; 2 -> 340; else -> 452 }
        LifeStage.BREASTFEEDING -> 330
    }

    fun extraWaterMl(stage: LifeStage): Int = when (stage) {
        LifeStage.NONE -> 0
        LifeStage.PREGNANT -> 300
        LifeStage.BREASTFEEDING -> 700
    }

    /** "while pregnant", for "Intake does not plan a deficit while pregnant". Null for NONE. */
    fun noDeficitWhy(stage: LifeStage): String? = when (stage) {
        LifeStage.NONE -> null
        LifeStage.PREGNANT -> "while pregnant"
        LifeStage.BREASTFEEDING -> "while breastfeeding"
    }

    /** "the second trimester of pregnancy" or "breastfeeding", for the why line. */
    fun phrase(stage: LifeStage, trimester: Int): String = when (stage) {
        LifeStage.NONE -> ""
        LifeStage.PREGNANT -> "the ${listOf("first", "second", "third")[trimester.coerceIn(1, 3) - 1]} trimester of pregnancy"
        LifeStage.BREASTFEEDING -> "breastfeeding"
    }

    /** The plan's warning: what was done and who to ask. */
    fun warning(stage: LifeStage, trimester: Int): String? = when (stage) {
        LifeStage.NONE -> null
        LifeStage.PREGNANT ->
            "Pregnant: Intake plans your daily burn${extraKcal(stage, trimester).let { if (it > 0) " plus $it kcal" else "" }} and " +
                "no deficit, whatever the phase says, and pauses weight-trend advice because gaining is expected. Your " +
                "doctor or midwife's advice comes first."
        LifeStage.BREASTFEEDING ->
            "Breastfeeding: Intake plans your daily burn plus ${extraKcal(stage, trimester)} kcal and no deficit. That " +
                "is the usual figure for exclusive breastfeeding; with formula as well you may need less. Ask your " +
                "doctor or midwife before trying to lose weight."
    }

    /** During pregnancy, weight gained is not fat, so a burn measured from food and weight would be wrong. */
    fun measuredBurnUsable(stage: LifeStage): Boolean = stage != LifeStage.PREGNANT

    /** Weight-trend calorie advice is paused in pregnancy. */
    fun weightTrendPaused(stage: LifeStage): Boolean = stage == LifeStage.PREGNANT
}
