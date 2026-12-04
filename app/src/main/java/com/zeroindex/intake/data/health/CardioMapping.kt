package com.zeroindex.intake.data.health

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.zeroindex.intake.domain.cardio.CardioType
import com.zeroindex.intake.domain.cardio.HcKind

/**
 * Which Health Connect exercise types Intake imports as cardio, and which it only links to a strength workout. A type not listed
 * (yoga, golf, a sport) is ignored: Intake does not invent a record for something it has no place for.
 */
object CardioMapping {
    private val cardio: Map<Int, CardioType> = mapOf(
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING to CardioType.RUN,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL to CardioType.RUN,
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING to CardioType.WALK,
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING to CardioType.HIKE,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING to CardioType.CYCLE,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY to CardioType.CYCLE,
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING to CardioType.ROW,
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE to CardioType.ROW,
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL to CardioType.ELLIPTICAL,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER to CardioType.SWIM,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL to CardioType.SWIM,
        ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING to CardioType.OTHER,
        ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE to CardioType.OTHER,
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING to CardioType.OTHER,
        ExerciseSessionRecord.EXERCISE_TYPE_SKIING to CardioType.OTHER,
        ExerciseSessionRecord.EXERCISE_TYPE_ICE_SKATING to CardioType.OTHER,
        ExerciseSessionRecord.EXERCISE_TYPE_DANCING to CardioType.OTHER,
    )

    private val strength: Set<Int> = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
    )

    /** The kind and cardio type for an exercise type, or null when Intake does not import it. */
    fun classify(exerciseType: Int): Pair<HcKind, CardioType>? = when {
        exerciseType in strength -> HcKind.STRENGTH to CardioType.OTHER
        else -> cardio[exerciseType]?.let { HcKind.CARDIO to it }
    }
}
