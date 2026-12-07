package com.zeroindex.intake.domain.nutrition

/** When a protein, carbs and fat split says something: a 2 kcal coffee has a split of "100% protein" that means nothing. */
object MacroSplitRule {
    const val MIN_KCAL = 20.0

    fun worthShowing(kcal: Double): Boolean = kcal >= MIN_KCAL
}
