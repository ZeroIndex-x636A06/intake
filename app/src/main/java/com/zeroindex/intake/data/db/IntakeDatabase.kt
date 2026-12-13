package com.zeroindex.intake.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.zeroindex.intake.data.db.dao.AiCorrectionDao
import com.zeroindex.intake.data.db.dao.AiInsightDao
import com.zeroindex.intake.data.db.dao.AiUsageDao
import com.zeroindex.intake.data.db.dao.AllergenDao
import com.zeroindex.intake.data.db.dao.BodyMetricDao
import com.zeroindex.intake.data.db.dao.ExerciseDao
import com.zeroindex.intake.data.db.dao.ExportDao
import com.zeroindex.intake.data.db.dao.CoachDao
import com.zeroindex.intake.data.db.dao.ProgressPhotoDao
import com.zeroindex.intake.data.db.entity.ProgressPhotoEntity
import com.zeroindex.intake.data.db.dao.SyncConflictDao
import com.zeroindex.intake.data.db.dao.FoodDao
import com.zeroindex.intake.data.db.dao.FoodLogDao
import com.zeroindex.intake.data.db.dao.HealthSummaryDao
import com.zeroindex.intake.data.db.dao.HydrationDao
import com.zeroindex.intake.data.db.dao.MealTemplateDao
import com.zeroindex.intake.data.db.dao.MenuDao
import com.zeroindex.intake.data.db.dao.NutritionTargetDao
import com.zeroindex.intake.data.db.dao.PerformanceDao
import com.zeroindex.intake.data.db.dao.PlanDao
import com.zeroindex.intake.data.db.dao.ProgramDao
import com.zeroindex.intake.data.db.dao.ProgressionRuleDao
import com.zeroindex.intake.data.db.dao.RecipeDao
import com.zeroindex.intake.data.db.dao.ShoppingListDao
import com.zeroindex.intake.data.db.dao.TdeeEstimateDao
import com.zeroindex.intake.data.db.dao.WorkoutDao
import com.zeroindex.intake.data.db.entity.AiCorrectionEntity
import com.zeroindex.intake.data.db.entity.AiInsightEntity
import com.zeroindex.intake.data.db.entity.AiUsageEntity
import com.zeroindex.intake.data.db.entity.AllergenAliasEntity
import com.zeroindex.intake.data.db.entity.AllergenDefinitionEntity
import com.zeroindex.intake.data.db.entity.AllergenProfileEntity
import com.zeroindex.intake.data.db.entity.BackupRunEntity
import com.zeroindex.intake.data.db.entity.SEED_TIMESTAMP
import com.zeroindex.intake.data.db.entity.SyncConflictEntity
import com.zeroindex.intake.data.db.entity.BodyMetricEntity
import com.zeroindex.intake.data.db.entity.EatOutOptionEntity
import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.db.entity.FoodLogEntity
import com.zeroindex.intake.data.db.entity.HealthDailySummaryEntity
import com.zeroindex.intake.data.db.entity.HydrationLogEntity
import com.zeroindex.intake.data.db.entity.HydrationPresetEntity
import com.zeroindex.intake.data.db.entity.MealTemplateEntity
import com.zeroindex.intake.data.db.entity.MealTemplateItemEntity
import com.zeroindex.intake.data.db.entity.MenuItemEntity
import com.zeroindex.intake.data.db.entity.MenuSourceEntity
import com.zeroindex.intake.data.db.entity.ModelBenchmarkEntity
import com.zeroindex.intake.data.db.entity.NutritionTargetEntity
import com.zeroindex.intake.data.db.entity.PerformanceMetricEntity
import com.zeroindex.intake.data.db.entity.MealPlanEntity
import com.zeroindex.intake.data.db.entity.PlanWeekEntity
import com.zeroindex.intake.data.db.entity.PlanWeekRecipeEntity
import com.zeroindex.intake.data.db.entity.ProgramDayEntity
import com.zeroindex.intake.data.db.entity.ProgramEntity
import com.zeroindex.intake.data.db.entity.ProgramExerciseEntity
import com.zeroindex.intake.data.db.entity.ProgressionRuleEntity
import com.zeroindex.intake.data.db.entity.RecipeEntity
import com.zeroindex.intake.data.db.entity.RecipeIngredientEntity
import com.zeroindex.intake.data.db.entity.CoachSuggestionEntity
import com.zeroindex.intake.data.db.entity.SetLogEntity
import com.zeroindex.intake.data.db.entity.ShoppingListItemEntity
import com.zeroindex.intake.data.db.entity.TdeeEstimateEntity
import com.zeroindex.intake.data.db.entity.WorkoutSessionEntity

/**
 * The single source of truth for the whole app (SPEC §1). Everything the UI
 * shows is observed off this database; nothing polls.
 */
@Database(
    version = IntakeDatabase.VERSION,
    exportSchema = true,
    entities = [
        FoodEntity::class,
        FoodLogEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class,
        MealTemplateEntity::class,
        MealTemplateItemEntity::class,
        BodyMetricEntity::class,
        NutritionTargetEntity::class,
        TdeeEstimateEntity::class,
        ExerciseEntity::class,
        ProgramEntity::class,
        ProgramDayEntity::class,
        ProgramExerciseEntity::class,
        ProgressionRuleEntity::class,
        WorkoutSessionEntity::class,
        SetLogEntity::class,
        MealPlanEntity::class,
        PlanWeekEntity::class,
        PlanWeekRecipeEntity::class,
        EatOutOptionEntity::class,
        ShoppingListItemEntity::class,
        AllergenProfileEntity::class,
        AllergenAliasEntity::class,
        AllergenDefinitionEntity::class,
        AiCorrectionEntity::class,
        // Version 2 (SPEC amendments).
        HydrationLogEntity::class,
        HydrationPresetEntity::class,
        PerformanceMetricEntity::class,
        MenuSourceEntity::class,
        MenuItemEntity::class,
        AiInsightEntity::class,
        ModelBenchmarkEntity::class,
        HealthDailySummaryEntity::class,
        BackupRunEntity::class,
        SyncConflictEntity::class,
        // Version 3.
        CoachSuggestionEntity::class,
        AiUsageEntity::class,
        ProgressPhotoEntity::class,
        // Train and Videos.
        com.zeroindex.intake.data.db.entity.VideoCacheEntity::class,
        com.zeroindex.intake.data.db.entity.VideoSearchEntity::class,
        com.zeroindex.intake.data.db.entity.SavedVideoEntity::class,
        com.zeroindex.intake.data.db.entity.DownloadedVideoEntity::class,
        // Version 11.
        com.zeroindex.intake.data.db.entity.CardioSessionEntity::class,
    ],
)
abstract class IntakeDatabase : RoomDatabase() {

    abstract fun foodDao(): FoodDao
    abstract fun foodLogDao(): FoodLogDao
    abstract fun recipeDao(): RecipeDao
    abstract fun mealTemplateDao(): MealTemplateDao
    abstract fun bodyMetricDao(): BodyMetricDao
    abstract fun nutritionTargetDao(): NutritionTargetDao
    abstract fun tdeeEstimateDao(): TdeeEstimateDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun programDao(): ProgramDao
    abstract fun progressionRuleDao(): ProgressionRuleDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun planDao(): PlanDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun allergenDao(): AllergenDao
    abstract fun aiCorrectionDao(): AiCorrectionDao
    abstract fun hydrationDao(): HydrationDao
    abstract fun performanceDao(): PerformanceDao
    abstract fun menuDao(): MenuDao
    abstract fun aiInsightDao(): AiInsightDao
    abstract fun healthSummaryDao(): HealthSummaryDao
    abstract fun exportDao(): ExportDao
    abstract fun syncConflictDao(): SyncConflictDao
    abstract fun coachDao(): CoachDao
    abstract fun aiUsageDao(): AiUsageDao
    abstract fun progressPhotoDao(): ProgressPhotoDao
    abstract fun videoDao(): com.zeroindex.intake.data.db.dao.VideoDao
    abstract fun cardioDao(): com.zeroindex.intake.data.db.dao.CardioDao

    companion object {
        const val VERSION = 11
        const val NAME = "intake.db"

        /** Seeds the allergen alias table the moment the database is created. */
        fun seedCallback(): Callback =
            object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    AllergenSeed.seed(db, SEED_TIMESTAMP)
                }

                /** Idempotent: new built-in allergens and keywords reach existing installs here. */
                override fun onOpen(db: SupportSQLiteDatabase) {
                    AllergenSeed.topUp(db, SEED_TIMESTAMP)
                }
            }
    }
}
