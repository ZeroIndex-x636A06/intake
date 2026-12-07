package com.zeroindex.intake.domain.cardio

/** Where a record came from. A manual record that was later matched with Health Connect keeps [MANUAL] and gains a Health Connect id. */
enum class CardioSource { MANUAL, HEALTH_CONNECT }

/** How a type is paced: running-like activities by time per distance, cycling by speed, swimming and rowing by time per short distance. */
enum class PaceStyle { PER_DISTANCE, SPEED, PER_100M, PER_500M, NONE }

/**
 * The kinds of cardio Intake logs. The stored name is the enum name, so a value must never be renamed. Unknown names read back as
 * [OTHER] ([fromStored]), so a file from a newer version still opens.
 */
enum class CardioType(val label: String, val paceStyle: PaceStyle, val group: Int) {
    RUN("Run", PaceStyle.PER_DISTANCE, 1),
    WALK("Walk", PaceStyle.PER_DISTANCE, 1),
    HIKE("Hike", PaceStyle.PER_DISTANCE, 1),
    CYCLE("Cycling", PaceStyle.SPEED, 2),
    ROW("Rowing", PaceStyle.PER_500M, 3),
    ELLIPTICAL("Elliptical", PaceStyle.NONE, 4),
    SWIM("Swimming", PaceStyle.PER_100M, 5),
    OTHER("Other cardio", PaceStyle.NONE, 0),
    ;

    /**
     * Two records of these types may be the same effort. Equal types are; "other" is compatible with anything (a watch that
     * only knows "workout"); and run, walk and hike are one family, because a watch and a person often disagree on which it was.
     */
    fun compatibleWith(other: CardioType): Boolean = this == other || this == OTHER || other == OTHER || (group != 0 && group == other.group)

    companion object {
        fun fromStored(name: String?): CardioType = entries.firstOrNull { it.name == name } ?: OTHER
    }
}
