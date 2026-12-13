package com.zeroindex.intake.data.db

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * Runs every migration's real SQL against a database built from the committed
 * schema JSON, then checks the result is exactly the schema Room expects for
 * the next version: same tables, columns, types, nullability, defaults,
 * primary keys, indices and foreign keys. That is the same comparison Room
 * makes when it opens the database on a phone, where a mismatch is a crash on
 * launch - so this is the test that a migration will not brick the app.
 *
 * Runs on the JVM with sqlite-jdbc rather than as an instrumented test, so it
 * runs on every build instead of only when a device is attached.
 */
class MigrationSchemaTest {

    private val schemaDir = listOf(
        File("../schemas/com.zeroindex.intake.data.db.IntakeDatabase"),
        File("schemas/com.zeroindex.intake.data.db.IntakeDatabase"),
    ).first { it.isDirectory }

    private fun schema(version: Int): JsonObject =
        Json.parseToJsonElement(File(schemaDir, "$version.json").readText())
            .jsonObject["database"]!!.jsonObject

    private fun entities(version: Int): Map<String, JsonObject> =
        schema(version)["entities"]!!.jsonArray.associate {
            val e = it.jsonObject
            e["tableName"]!!.jsonPrimitive.content to e
        }

    private fun JsonObject.sql(key: String, table: String) =
        this[key]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table)

    private fun createAt(version: Int): Connection {
        val connection = DriverManager.getConnection("jdbc:sqlite::memory:")
        connection.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            entities(version).forEach { (table, entity) ->
                st.execute(entity.sql("createSql", table))
                entity["indices"]?.jsonArray?.forEach { index ->
                    st.execute(index.jsonObject.sql("createSql", table))
                }
            }
        }
        return connection
    }

    /** The columns a table has now, as the 3 -> 4 repair reads them on a phone. */
    private fun columnsOf(c: Connection, table: String): Set<String> =
        c.rows("PRAGMA table_info(`$table`)").map { it["name"] as String }.toSet()

    /** The migration's statements; version 3 is computed from the file's current columns. */
    private fun statementsFrom(from: Int, c: Connection): List<String> =
        if (from == 3) migrateRepair_3_4 { columnsOf(c, it) } else MIGRATION_STATEMENTS.getValue(from)

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.rows(sql: String): List<Map<String, Any?>> =
        createStatement().use { st ->
            st.executeQuery(sql).use { rs ->
                val meta = rs.metaData
                buildList {
                    while (rs.next()) {
                        add((1..meta.columnCount).associate { meta.getColumnName(it) to rs.getObject(it) })
                    }
                }
            }
        }

    @Test
    fun everyMigrationProducesTheSchemaRoomExpects() {
        val latest = IntakeDatabase.VERSION
        for (from in 1 until latest) {
            val connection = createAt(from)
            statementsFrom(from, connection).forEach { connection.exec(it) }
            assertMatches(connection, from + 1)
            connection.close()
        }
    }

    @Test
    fun chainedFromVersionOneReachesTheLatestSchema() {
        val connection = createAt(1)
        for (from in 1 until IntakeDatabase.VERSION) {
            statementsFrom(from, connection).forEach { connection.exec(it) }
        }
        assertMatches(connection, IntakeDatabase.VERSION)
        connection.close()
    }

    @Test
    fun migrationTwoToThreeAddsTheContributionTimestampAndKeepsFoods() {
        val c = createAt(2)
        c.exec(
            "INSERT INTO food (id, name, brand, barcode, servingSizeGrams, servingLabel, kcalPer100g, " +
                "proteinPer100g, carbsPer100g, fatPer100g, fiberPer100g, sugarPer100g, sodiumPer100g, " +
                "saturatedFatPer100g, source, allergenTags, isVerified, isFavorite, timesLogged, createdAt, updatedAt) " +
                "VALUES ('f1', 'Oat bar', NULL, '0894700010137', 40, '1 bar', 400, 10, 60, 12, 5, 20, 100, 3, " +
                "'BARCODE', '', 0, 0, 2, 1, 1)",
        )
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }
        val food = c.rows("SELECT * FROM food WHERE id = 'f1'").single()
        assertThat(food["name"]).isEqualTo("Oat bar")
        assertThat(food["timesLogged"]).isEqualTo(2)
        assertThat(food["offContributedAt"]).isNull()
        assertMatches(c, 3)
    }

    @Test
    fun migrationTwoToThreeAddsANullableFoodImageUrlAndKeepsEveryFood() {
        val c = createAt(2)
        assertThat(entities(2).getValue("food")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content })
            .doesNotContain("imageUrl")
        c.exec(
            "INSERT INTO food (id, name, servingSizeGrams, servingLabel, kcalPer100g, proteinPer100g, carbsPer100g, " +
                "fatPer100g, fiberPer100g, sugarPer100g, sodiumPer100g, saturatedFatPer100g, source, allergenTags, " +
                "isVerified, isFavorite, timesLogged, createdAt, updatedAt) " +
                "VALUES ('f9', 'Oats', 100, '100 g', 370, 13, 60, 7, 10, 1, 5, 1, 'MANUAL', '', 0, 0, 1, 1, 1)",
        )
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }
        val food = c.rows("SELECT * FROM food WHERE id = 'f9'").single()
        assertThat(food["name"]).isEqualTo("Oats")
        assertThat(food["imageUrl"]).isNull()
        assertMatches(c, 3)
        c.close()
    }

    @Test
    fun migrationTwoToThreeCreatesTheCoachHistoryTableEmptyAndUsable() {
        val v2 = createAt(2)
        assertThat(entities(2)).doesNotContainKey("coach_suggestion")
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        assertThat(v2.rows("SELECT COUNT(*) AS n FROM coach_suggestion").single()["n"]).isEqualTo(0)
        v2.exec(
            "INSERT INTO coach_suggestion (id, checkInDay, suggestionKey, kind, title, why, details, actionJson, priority, status, " +
                "decidedAt, aiTitle, aiWhy, createdAt, updatedAt, deletedAt) VALUES ('c1', 20000, 'cal:down', 'WEIGHT_TREND', " +
                "'Eat 150 fewer calories', 'why', NULL, '{}', 10, 'PENDING', NULL, NULL, NULL, 1, 1, NULL)",
        )
        assertThat(v2.rows("SELECT status FROM coach_suggestion").single()["status"]).isEqualTo("PENDING")
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun migrationTwoToThreeCreatesTheProgressPhotoTableEmptyAndUsable() {
        val v2 = createAt(2)
        assertThat(entities(2)).doesNotContainKey("progress_photo")
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        assertThat(v2.rows("SELECT COUNT(*) AS n FROM progress_photo").single()["n"]).isEqualTo(0)
        v2.exec(
            "INSERT INTO progress_photo (id, takenAt, angle, fileName, createdAt, updatedAt, deletedAt) " +
                "VALUES ('p1', 1700000000000, 'FRONT', 'p1.jpg', 1, 1, NULL)",
        )
        assertThat(v2.rows("SELECT angle FROM progress_photo").single()["angle"]).isEqualTo("FRONT")
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun migrationTwoToThreeAddsTheAllDayActiveCaloriesToHealthSummariesAndKeepsOldRows() {
        val v2 = createAt(2)
        v2.exec(
            "INSERT INTO health_daily_summary (id, dayStartMillis, steps, sleepMinutes, syncedAt, createdAt, updatedAt, deletedAt) " +
                "VALUES ('h1', 1700000000000, 8000, 450, 1, 1, 1, NULL)",
        )
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        val row = v2.rows("SELECT steps, sleepMinutes, activeKcalDay FROM health_daily_summary").single()
        assertThat(row["steps"]).isEqualTo(8000)
        assertThat(row["sleepMinutes"]).isEqualTo(450)
        assertThat(row["activeKcalDay"]).isNull()
        v2.exec("UPDATE health_daily_summary SET activeKcalDay = 412.5 WHERE id = 'h1'")
        assertThat(v2.rows("SELECT activeKcalDay FROM health_daily_summary").single()["activeKcalDay"]).isEqualTo(412.5)
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun migrationTwoToThreeAddsTheDeloadCadenceAndLeavesExistingProgramsWithoutOne() {
        val v2 = createAt(2)
        v2.exec(
            "INSERT INTO program (id, name, description, isActive, currentWeek, currentDayIndex, createdAt, updatedAt, deletedAt) " +
                "VALUES ('p1', 'Upper lower', '', 1, 5, 0, 1, 1, NULL)",
        )
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        val row = v2.rows("SELECT name, currentWeek, deloadEveryWeeks FROM program").single()
        assertThat(row["currentWeek"]).isEqualTo(5)
        assertThat(row["deloadEveryWeeks"]).isNull()
        v2.exec("UPDATE program SET deloadEveryWeeks = 6 WHERE id = 'p1'")
        assertThat(v2.rows("SELECT deloadEveryWeeks FROM program").single()["deloadEveryWeeks"]).isEqualTo(6)
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun migrationTwoToThreeAddsTheVideoTablesAndTheWorkoutVideoLinkAndKeepsEveryProgram() {
        val v2 = createAt(2)
        fun programColumns(v: Int) = entities(v).getValue("program")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(programColumns(2)).doesNotContain("videoId")
        assertThat(entities(2)).doesNotContainKey("saved_video")
        v2.exec(
            "INSERT INTO program (id, name, description, isActive, currentWeek, currentDayIndex, createdAt, updatedAt, deletedAt) " +
                "VALUES ('p1', 'Upper lower', '', 1, 2, 1, 1, 1, NULL)",
        )
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        // The old program is untouched and has no video.
        val row = v2.rows("SELECT name, isActive, currentWeek, videoId FROM program").single()
        assertThat(row["name"]).isEqualTo("Upper lower")
        assertThat(row["currentWeek"]).isEqualTo(2)
        assertThat(row["videoId"]).isNull()
        // The new tables are empty and usable.
        assertThat(v2.rows("SELECT COUNT(*) AS n FROM video_cache").single()["n"]).isEqualTo(0)
        assertThat(v2.rows("SELECT COUNT(*) AS n FROM video_search").single()["n"]).isEqualTo(0)
        v2.exec(
            "INSERT INTO saved_video (id, videoId, title, createdAt, updatedAt, deletedAt) VALUES ('s1', 'dQw4w9WgXcQ', 'Leg day', 5, 5, NULL)",
        )
        v2.exec("UPDATE program SET videoId = 'dQw4w9WgXcQ' WHERE id = 'p1'")
        assertThat(v2.rows("SELECT videoId FROM program").single()["videoId"]).isEqualTo("dQw4w9WgXcQ")
        assertThat(v2.rows("SELECT title FROM saved_video").single()["title"]).isEqualTo("Leg day")
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun migrationFiveToSixKeepsCachedVideosAddsTheirPlayerSizeAndCreatesDownloads() {
        val v5 = createAt(5)
        assertThat(entities(5)).doesNotContainKey("downloaded_video")
        v5.exec(
            "INSERT INTO video_cache (videoId, title, description, channelTitle, categoryId, durationSec, thumbnailUrl, publishedAt, viewCount, fetchedAt) " +
                "VALUES ('dQw4w9WgXcQ', 'Back day', '', 'Coach', '17', 62, NULL, '', NULL, 9)",
        )
        v5.exec("INSERT INTO saved_video (id, videoId, title, createdAt, updatedAt, deletedAt) VALUES ('s1', 'dQw4w9WgXcQ', 'Back day', 5, 5, NULL)")
        MIGRATION_5_6_STATEMENTS.forEach { v5.exec(it) }
        // The cached row is kept, its player size is unknown (so Hide Shorts falls back to the length rule), and saves are untouched.
        val cached = v5.rows("SELECT title, durationSec, embedWidth, embedHeight FROM video_cache").single()
        assertThat(cached["title"]).isEqualTo("Back day")
        assertThat(cached["durationSec"]).isEqualTo(62)
        assertThat(cached["embedWidth"]).isNull()
        assertThat(cached["embedHeight"]).isNull()
        assertThat(v5.rows("SELECT title FROM saved_video").single()["title"]).isEqualTo("Back day")
        // The downloads table is empty and usable, and a new cached row can carry a player size.
        assertThat(v5.rows("SELECT COUNT(*) AS n FROM downloaded_video").single()["n"]).isEqualTo(0)
        v5.exec(
            "INSERT INTO downloaded_video (id, videoId, title, channelTitle, durationSec, thumbnailUrl, fileName, sizeBytes, createdAt, updatedAt, deletedAt) " +
                "VALUES ('d1', 'dQw4w9WgXcQ', 'Back day', 'Coach', 62, NULL, 'dQw4w9WgXcQ.mp4', 1048576, 7, 7, NULL)",
        )
        assertThat(v5.rows("SELECT sizeBytes FROM downloaded_video").single()["sizeBytes"]).isEqualTo(1048576)
        v5.exec("UPDATE video_cache SET embedWidth = 360, embedHeight = 640")
        assertThat(v5.rows("SELECT embedHeight FROM video_cache").single()["embedHeight"]).isEqualTo(640)
        assertMatches(v5, 6)
        v5.close()
    }

    @Test
    fun migrationSixToSevenAddsANullableVideoStartToWorkoutExercisesAndKeepsEveryRow() {
        val v6 = createAt(6)
        assertThat(entities(6).getValue("program_exercise")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content })
            .doesNotContain("videoStartSec")
        v6.exec("INSERT INTO exercise (id, name, primaryMuscle, secondaryMuscles, equipment, isBodyweight, defaultRestSec, notes, createdAt, updatedAt) VALUES ('e1', 'Plank', 'core', '', '', 1, 60, '', 1, 1)")
        v6.exec("INSERT INTO program (id, name, description, isActive, currentWeek, currentDayIndex, isStandalone, videoId, createdAt, updatedAt) VALUES ('w1', 'HIIT', '', 0, 1, 0, 1, 'dQw4w9WgXcQ', 1, 1)")
        v6.exec("INSERT INTO program_day (id, programId, dayIndex, name, createdAt, updatedAt) VALUES ('d1', 'w1', 0, 'HIIT', 1, 1)")
        v6.exec("INSERT INTO program_exercise (id, programDayId, exerciseId, displayOrder, targetSets, targetRepsMin, targetRepsMax, restSec, createdAt, updatedAt) VALUES ('x1', 'd1', 'e1', 0, 3, 1, 1, 30, 1, 1)")
        MIGRATION_6_7_STATEMENTS.forEach { v6.exec(it) }
        // The old row is kept and has no video time; a new one can carry it.
        val old = v6.rows("SELECT targetSets, restSec, videoStartSec FROM program_exercise WHERE id = 'x1'").single()
        assertThat(old["targetSets"]).isEqualTo(3)
        assertThat(old["restSec"]).isEqualTo(30)
        assertThat(old["videoStartSec"]).isNull()
        v6.exec("INSERT INTO program_exercise (id, programDayId, exerciseId, displayOrder, targetSets, targetRepsMin, targetRepsMax, restSec, videoStartSec, createdAt, updatedAt) VALUES ('x2', 'd1', 'e1', 1, 3, 1, 1, 30, 135, 1, 1)")
        assertThat(v6.rows("SELECT videoStartSec FROM program_exercise WHERE id = 'x2'").single()["videoStartSec"]).isEqualTo(135)
        assertMatches(v6, 7)
        v6.close()
    }

    @Test
    fun migrationTwoToThreeCreatesTheAiUsageLogEmptyAndUsable() {
        val v2 = createAt(2)
        assertThat(entities(2)).doesNotContainKey("ai_usage")
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        assertThat(v2.rows("SELECT COUNT(*) AS n FROM ai_usage").single()["n"]).isEqualTo(0)
        v2.exec(
            "INSERT INTO ai_usage (id, feature, model, triggerKind, promptTokens, completionTokens, costUsd, costReported, " +
                "success, at, createdAt, updatedAt, deletedAt) VALUES ('u1', 'PLAN_B', 'a/b', 'USER_ACTION', 1200, 300, 0.0042, 1, " +
                "1, 1700000000000, 1, 1, NULL)",
        )
        v2.exec(
            "INSERT INTO ai_usage (id, feature, model, triggerKind, promptTokens, completionTokens, costUsd, costReported, " +
                "success, at, createdAt, updatedAt) VALUES ('u2', 'PLAN_B', 'a/b', 'USER_ACTION', NULL, NULL, 0.0, 0, 0, 1700000001000, 1, 1)",
        )
        assertThat(v2.rows("SELECT SUM(costUsd) AS s FROM ai_usage WHERE deletedAt IS NULL").single()["s"]).isEqualTo(0.0042)
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun migrationTwoToThreeAddsTheAiFailureKindColumnAndOldRowsKeepNull() {
        val v2 = createAt(2)
        MIGRATION_2_3_STATEMENTS.forEach { v2.exec(it) }
        v2.exec(
            "INSERT INTO ai_usage (id, feature, model, triggerKind, costUsd, costReported, success, failureKind, at, createdAt, updatedAt) " +
                "VALUES ('f1', 'PHOTO_ESTIMATE', 'a/b', 'USER_ACTION', 0.0, 0, 0, 'TIMEOUT', 1700000000000, 1, 1)",
        )
        v2.exec(
            "INSERT INTO ai_usage (id, feature, model, triggerKind, costUsd, costReported, success, at, createdAt, updatedAt) " +
                "VALUES ('f2', 'PLAN_B', 'a/b', 'USER_ACTION', 0.001, 1, 1, 1700000001000, 1, 1)",
        )
        assertThat(v2.rows("SELECT failureKind AS k FROM ai_usage WHERE id = 'f1'").single()["k"]).isEqualTo("TIMEOUT")
        assertThat(v2.rows("SELECT failureKind AS k FROM ai_usage WHERE id = 'f2'").single()["k"]).isNull()
        assertMatches(v2, 3)
        v2.close()
    }

    @Test
    fun releasedVersionTwoSchemaIsFrozen() {
        // 2.json is the schema of the installed APK (built at 4952404). Nothing later may touch it.
        val v2 = entities(2)
        assertThat(v2).doesNotContainKey("allergen_definition")
        val aliasColumns = v2.getValue("allergen_alias")["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(aliasColumns).containsExactly("id", "allergen", "aliasTerm", "createdAt", "updatedAt", "deletedAt")
        val foodColumns = v2.getValue("food")["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(foodColumns).doesNotContain("offContributedAt")
        assertThat(v2.keys).containsAtLeast("sync_conflict", "hydration_log", "backup_run")
    }

    @Test
    fun releasedVersionTwoUpgradesToThreeWithAllergenAndFoodChanges() {
        val c = createAt(2)
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }
        assertMatches(c, 3)
        c.close()
    }

    @Test
    fun migrationTwoToThreeMarksNonSeedKeywordsCustomAndLeavesFoodsUncontributed() {
        val c = createAt(2)
        c.exec(
            "INSERT INTO allergen_alias (id, allergen, aliasTerm, createdAt, updatedAt) VALUES " +
                "('seed-dairy-whey', 'dairy', 'whey', 1, 1), ('3f2a-user-typed', 'dairy', 'oat creamer', 2, 2)",
        )
        c.exec(
            "INSERT INTO food (id, name, servingSizeGrams, servingLabel, kcalPer100g, proteinPer100g, carbsPer100g, " +
                "fatPer100g, fiberPer100g, sugarPer100g, sodiumPer100g, saturatedFatPer100g, source, allergenTags, " +
                "isVerified, isFavorite, timesLogged, createdAt, updatedAt) " +
                "VALUES ('f1', 'Rice', 100, '100 g', 130, 2.7, 28, 0.3, 0.4, 0, 1, 0.1, 'MANUAL', '', 0, 0, 0, 1, 1)",
        )
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }

        val seed = c.rows("SELECT * FROM allergen_alias WHERE id = 'seed-dairy-whey'").single()
        assertThat(seed["isCustom"]).isEqualTo(0)
        assertThat(seed["isEnabled"]).isEqualTo(1)
        assertThat(seed["level"]).isEqualTo("CONTAINS")
        val typed = c.rows("SELECT * FROM allergen_alias WHERE id = '3f2a-user-typed'").single()
        assertThat(typed["isCustom"]).isEqualTo(1)
        assertThat(typed["isEnabled"]).isEqualTo(1)
        assertThat(typed["level"]).isEqualTo("CONTAINS")
        assertThat(typed["aliasTerm"]).isEqualTo("oat creamer")
        assertThat(c.rows("SELECT * FROM food WHERE id = 'f1'").single()["offContributedAt"]).isNull()
        assertThat(c.rows("SELECT COUNT(*) AS n FROM allergen_definition").single()["n"]).isEqualTo(0)
        c.close()
    }

    @Test
    fun migrationTwoToThreeTurnsExistingWaterIntoPlainWaterAndKeepsEveryTotal() {
        val c = createAt(2)
        c.exec("INSERT INTO hydration_log (id, loggedAt, volumeMl, presetId, createdAt, updatedAt) VALUES ('h1', 10, 500, 'p1', 1, 1)")
        c.exec("INSERT INTO hydration_log (id, loggedAt, volumeMl, createdAt, updatedAt, deletedAt) VALUES ('h2', 20, 250, 1, 1, 5)")
        c.exec("INSERT INTO hydration_preset (id, name, volumeMl, displayOrder, createdAt, updatedAt) VALUES ('p1', 'Bottle', 500, 1, 1, 1)")
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }

        val rows = c.rows("SELECT * FROM hydration_log ORDER BY id")
        assertThat(rows).hasSize(2)
        rows.forEach {
            assertThat(it["drinkType"]).isEqualTo("WATER")
            assertThat((it["hydrationFactor"] as Number).toDouble()).isEqualTo(1.0)
            assertThat((it["caffeineMg"] as Number).toDouble()).isEqualTo(0.0)
            assertThat((it["alcoholMl"] as Number).toDouble()).isEqualTo(0.0)
        }
        assertThat((rows[0]["volumeMl"] as Number).toDouble()).isEqualTo(500.0)
        assertThat(rows[1]["deletedAt"]).isEqualTo(5)
        assertThat(c.rows("SELECT drinkType FROM hydration_preset").single()["drinkType"]).isEqualTo("WATER")
        assertMatches(c, 3)
        c.close()
    }

    @Test
    fun hydrationColumnsAreOnlyInVersionThree() {
        val v2 = entities(2).getValue("hydration_log")["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(v2).containsExactly("id", "loggedAt", "volumeMl", "presetId", "createdAt", "updatedAt", "deletedAt")
        val v3 = entities(3).getValue("hydration_log")["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(v3).containsAtLeast("drinkType", "hydrationFactor", "caffeineMg", "alcoholMl")
    }

    @Test
    fun migrationTwoToThreeAddsExerciseColumnsAndKeepsEveryExistingRow() {
        val c = createAt(2)
        c.exec("INSERT INTO exercise (id, name, primaryMuscle, secondaryMuscles, equipment, isBodyweight, defaultRestSec, notes, createdAt, updatedAt) VALUES ('e1', 'Arm circles', 'shoulders', '', '', 1, 60, 'mine', 1, 1)")
        c.exec("INSERT INTO program (id, name, description, isActive, currentWeek, currentDayIndex, createdAt, updatedAt) VALUES ('p1', 'Old plan', '', 1, 3, 1, 1, 1)")
        c.exec("INSERT INTO program_day (id, programId, dayIndex, name, createdAt, updatedAt) VALUES ('d1', 'p1', 0, 'Day 1', 1, 1)")
        c.exec("INSERT INTO progression_rule (id, name, type, params, createdAt, updatedAt) VALUES ('r1', 'DP', 'DOUBLE_PROGRESSION', '{}', 1, 1)")
        c.exec("INSERT INTO program_exercise (id, programDayId, exerciseId, displayOrder, targetSets, targetRepsMin, targetRepsMax, progressionRuleId, restSec, createdAt, updatedAt) VALUES ('x1', 'd1', 'e1', 0, 3, 8, 12, 'r1', 60, 1, 1)")
        assertThat(entities(2).getValue("exercise")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }).doesNotContain("photoPath")

        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }

        val e = c.rows("SELECT * FROM exercise WHERE id = 'e1'").single()
        assertThat(e["photoPath"]).isNull()
        assertThat(e["notes"]).isEqualTo("mine")
        val p = c.rows("SELECT * FROM program WHERE id = 'p1'").single()
        assertThat(p["isStandalone"]).isEqualTo(0)
        assertThat(p["isActive"]).isEqualTo(1)
        assertThat(c.rows("SELECT weekday FROM program_day WHERE id = 'd1'").single()["weekday"]).isNull()
        assertThat(c.rows("SELECT notes FROM program_exercise WHERE id = 'x1'").single()["notes"]).isNull()
        // A saved workout is a standalone program with one day; the program list query leaves it out.
        c.exec("INSERT INTO program (id, name, description, isActive, currentWeek, currentDayIndex, isStandalone, createdAt, updatedAt) VALUES ('w1', 'Arm day', '', 0, 1, 0, 1, 1, 1)")
        assertThat(c.rows("SELECT id FROM program WHERE deletedAt IS NULL AND isStandalone = 0").map { it["id"] }).containsExactly("p1")
        assertMatches(c, 3)
        c.close()
    }

    @Test
    fun exerciseColumnsAreOnlyInVersionThree() {
        fun cols(v: Int, table: String) = entities(v).getValue(table)["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(cols(2, "program")).doesNotContain("isStandalone")
        assertThat(cols(2, "program_day")).doesNotContain("weekday")
        assertThat(cols(2, "program_exercise")).doesNotContain("notes")
        assertThat(cols(3, "program")).contains("isStandalone")
        assertThat(cols(3, "program_day")).contains("weekday")
        assertThat(cols(3, "program_exercise")).contains("notes")
        assertThat(cols(3, "exercise")).contains("photoPath")
    }

    private fun planWeek(c: Connection, id: String, number: Int, dish: String, notes: String = "", deleted: String = "NULL") =
        c.exec(
            "INSERT INTO plan_week (id, weekNumber, mainDishName, proteinType, notes, createdAt, updatedAt, deletedAt) " +
                "VALUES ('$id', $number, '$dish', 'Chicken', '${notes.replace("'", "''")}', 1, 1, $deleted)",
        )

    @Test
    fun migrationTwoToThreeAddsRecipeImportColumnsAsNullAndKeepsEveryRecipeIngredientAndShoppingItem() {
        val c = createAt(2)
        fun cols(table: String) = entities(2).getValue(table)["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(cols("recipe")).containsNoneOf("notes", "prepMinutes", "cookMinutes", "imageUrl", "fiberPerServing", "ingredientGroups")
        assertThat(cols("recipe_ingredient")).doesNotContain("groupLabel")
        assertThat(cols("shopping_list_item")).doesNotContain("note")

        c.exec(
            "INSERT INTO food (id, name, servingSizeGrams, servingLabel, kcalPer100g, proteinPer100g, carbsPer100g, " +
                "fatPer100g, fiberPer100g, sugarPer100g, sodiumPer100g, saturatedFatPer100g, source, allergenTags, " +
                "isVerified, isFavorite, timesLogged, createdAt, updatedAt) " +
                "VALUES ('f1', 'Rice', 100, '100 g', 130, 2.7, 28, 0.3, 0, 0, 0, 0, 'MANUAL', '', 0, 0, 0, 1, 1)",
        )
        c.exec(
            "INSERT INTO recipe (id, name, servings, instructions, totalTimeMinutes, origin, sourceUrl, ingredientsText, " +
                "kcalPerServing, createdAt, updatedAt) VALUES ('r1', 'Rice bowl', 2, 'Cook.', 30, 'LINK', 'https://example.test/r', " +
                "'1 cup rice\n1 egg', 400, 1, 2)",
        )
        c.exec("INSERT INTO recipe_ingredient (id, recipeId, foodId, quantityGrams, displayOrder, createdAt, updatedAt) VALUES ('i1', 'r1', 'f1', 200, 0, 1, 1)")
        planWeek(c, "w1", 1, "Bowls")
        c.exec("INSERT INTO shopping_list_item (id, planWeekId, name, quantity, category, isChecked, isPantryStaple, createdAt, updatedAt) VALUES ('s1', 'w1', 'Rice', '200 g', 'PANTRY', 0, 1, 1, 1)")

        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }

        val r = c.rows("SELECT * FROM recipe WHERE id = 'r1'").single()
        assertThat(r["name"]).isEqualTo("Rice bowl")
        assertThat(r["ingredientsText"]).isEqualTo("1 cup rice\n1 egg")
        assertThat(r["kcalPerServing"]).isEqualTo(400.0)
        listOf("notes", "prepMinutes", "cookMinutes", "imageUrl", "fiberPerServing", "sugarPerServing", "sodiumMgPerServing", "saturatedFatPerServing", "ingredientGroups")
            .forEach { assertWithMessage("recipe.$it").that(r[it]).isNull() }
        assertThat(c.rows("SELECT * FROM recipe_ingredient WHERE id = 'i1'").single()["groupLabel"]).isNull()
        val shop = c.rows("SELECT * FROM shopping_list_item WHERE id = 's1'").single()
        assertThat(shop["quantity"]).isEqualTo("200 g")
        assertThat(shop["note"]).isNull()
        assertMatches(c, 3)
        c.close()
    }

    @Test
    fun migrationTwoToThreeTurnsExistingPlanWeeksIntoMyPlanAndMovesTheWeekZeroData() {
        val c = createAt(2)
        planWeek(c, "w0", 0, "Every week", """{"intro":"Hello","pantry":["rice"]}""")
        planWeek(c, "w1", 1, "Taco bowls", "a note")
        planWeek(c, "w2", 2, "Burgers")
        planWeek(c, "w3", 3, "Removed week", deleted = "5")
        c.exec("INSERT INTO shopping_list_item (id, planWeekId, name, quantity, category, isChecked, isPantryStaple, createdAt, updatedAt) VALUES ('s1', 'w1', 'Onions', '', 'PRODUCE', 1, 0, 1, 1)")
        c.exec("INSERT INTO eat_out_option (id, planWeekId, venueName, whatToOrder, cautionNote, estimatedKcal, estimatedProtein, createdAt, updatedAt) VALUES ('e1', 'w1', 'Subway', 'Bowl', '', 500, 30, 1, 1)")

        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }
        assertMatches(c, 3)

        val plan = c.rows("SELECT * FROM meal_plan").single()
        assertThat(plan["id"]).isEqualTo("plan-default")
        assertThat(plan["name"]).isEqualTo("My plan")
        assertThat(plan["isActive"]).isEqualTo(1)
        assertThat(plan["loopMode"]).isEqualTo("NONE")
        assertThat(plan["deletedAt"]).isNull()
        assertThat(plan["metaJson"]).isEqualTo("""{"intro":"Hello","pantry":["rice"]}""")
        val day = (plan["startDate"] as Number).toLong()
        assertThat(day).isGreaterThan(19_000L) // an epoch day, not millis
        assertThat(day).isLessThan(100_000L)

        // Every week, the removed one included, belongs to the plan; week 0 is retired softly, never deleted.
        val weeks = c.rows("SELECT * FROM plan_week ORDER BY weekNumber")
        assertThat(weeks.map { it["planId"] }.toSet()).containsExactly("plan-default")
        assertThat(weeks.map { it["weekNumber"] }).containsExactly(0, 1, 2, 3).inOrder()
        assertThat(weeks.first { it["weekNumber"] == 0 }["deletedAt"]).isNotNull()
        assertThat(weeks.first { it["weekNumber"] == 1 }["deletedAt"]).isNull()
        assertThat(weeks.first { it["weekNumber"] == 1 }["notes"]).isEqualTo("a note")
        assertThat(weeks.first { it["weekNumber"] == 3 }["deletedAt"]).isEqualTo(5)

        // Children keep pointing at their weeks.
        assertThat(c.rows("SELECT isChecked FROM shopping_list_item WHERE id = 's1'").single()["isChecked"]).isEqualTo(1)
        assertThat(c.rows("SELECT planWeekId FROM eat_out_option WHERE id = 'e1'").single()["planWeekId"]).isEqualTo("w1")
        c.close()
    }

    @Test
    fun migrationTwoToThreeMakesNoPlanWhenThereAreNoPlanWeeks() {
        val c = createAt(2)
        // Only a retired week: nothing live to build a plan from.
        planWeek(c, "w1", 1, "Old", deleted = "5")
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }
        assertMatches(c, 3)
        assertThat(c.rows("SELECT COUNT(*) AS n FROM meal_plan").single()["n"]).isEqualTo(0)
        c.close()
    }

    /**
     * The launch crash on the owner's phone: version 3 was edited in place after a preview build had created a version-3
     * file, so the newer build found an old file under the same version number and Room refused to open it. This builds
     * such a file (2 -> 3 without the columns added later), puts rows in it, runs the 3 -> 4 repair and checks the
     * result is exactly the current schema with every row kept.
     */
    @Test
    fun versionThreeFileFromAnEarlierBuildIsRepairedByThreeToFour() {
        val later = setOf("deloadEveryWeeks", "activeKcalDay")
        val c = createAt(2)
        MIGRATION_2_3_STATEMENTS.filterNot { sql -> later.any { it in sql } }.forEach { c.exec(it) }
        assertThat(columnsOf(c, "program")).doesNotContain("deloadEveryWeeks")
        assertThat(columnsOf(c, "health_daily_summary")).doesNotContain("activeKcalDay")
        c.exec(
            "INSERT INTO health_daily_summary (id, dayStartMillis, syncedAt, createdAt, updatedAt) VALUES ('h1', 20000, 1, 1, 1)",
        )
        val before = c.rows("SELECT * FROM health_daily_summary").single()
        statementsFrom(3, c).forEach { c.exec(it) }
        assertMatches(c, 4)
        val after = c.rows("SELECT * FROM health_daily_summary").single()
        assertThat(after["id"]).isEqualTo(before["id"])
        assertThat(after["activeKcalDay"]).isNull()
        c.close()
    }

    @Test
    fun threeToFourOnACurrentVersionThreeFileDoesNothing() {
        val c = createAt(3)
        val statements = migrateRepair_3_4 { columnsOf(c, it) }
        assertThat(statements.filter { it.startsWith("ALTER", ignoreCase = true) }).isEmpty()
        statements.forEach { c.exec(it) }
        assertMatches(c, 4)
        // And again: a repair that has run once is a no-op.
        migrateRepair_3_4 { columnsOf(c, it) }.forEach { c.exec(it) }
        assertMatches(c, 4)
        c.close()
    }

    @Test
    fun versionFourSchemaIsTheCurrentVersionThreeSchema() {
        assertThat(entities(4).keys).isEqualTo(entities(3).keys)
    }

    @Test
    fun fullChainOneToTwoToThreeMatchesTheCurrentSchema() {
        val c = createAt(1)
        MIGRATION_1_2_STATEMENTS.forEach { c.exec(it) }
        assertMatches(c, 2)
        MIGRATION_2_3_STATEMENTS.forEach { c.exec(it) }
        assertMatches(c, 3)
        // 3 -> 4 repairs a file from an earlier build of 3 and changes nothing on a current one.
        statementsFrom(3, c).forEach { c.exec(it) }
        assertMatches(c, 4)
        // 4 -> 5 adds the saved custom drinks' recipe column.
        statementsFrom(4, c).forEach { c.exec(it) }
        assertMatches(c, 5)
        // 5 -> 6 adds the video player size and the downloaded videos table.
        statementsFrom(5, c).forEach { c.exec(it) }
        assertMatches(c, 6)
        // 6 -> 7 adds the video start second on workout exercises.
        statementsFrom(6, c).forEach { c.exec(it) }
        assertMatches(c, 7)
        // 7 -> 8 adds the program entry a set was logged against.
        statementsFrom(7, c).forEach { c.exec(it) }
        assertMatches(c, 8)
        // 8 -> 9 adds the serving count and weight behind a logged entry.
        statementsFrom(8, c).forEach { c.exec(it) }
        assertMatches(c, 9)
        // 9 -> 10 adds the amount and unit a recipe ingredient was entered in.
        statementsFrom(9, c).forEach { c.exec(it) }
        assertMatches(c, 10)
        // 10 -> 11 adds the cardio table and the Health Connect id on workouts.
        statementsFrom(10, c).forEach { c.exec(it) }
        assertMatches(c, 11)
        assertThat(IntakeDatabase.VERSION).isEqualTo(11)
        c.close()
    }

    /**
     * 10 -> 11 (cardio): a new `cardio_session` table and one nullable column on `workout_session`. Every existing workout and set
     * is kept untouched, and a cardio row (manual or from Health Connect) fits the new table.
     */
    @Test
    fun migrationTenToElevenAddsCardioSessionsAndKeepsEveryWorkout() {
        fun cols(v: Int, table: String) = entities(v).getValue(table)["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(entities(10)).doesNotContainKey("cardio_session")
        assertThat(entities(11)).containsKey("cardio_session")
        assertThat(cols(10, "workout_session")).doesNotContain("healthConnectId")
        assertThat(cols(11, "workout_session")).contains("healthConnectId")
        assertThat(entities(11).keys - entities(10).keys).containsExactly("cardio_session")

        val c = createAt(10)
        c.exec("INSERT INTO exercise (id, name, primaryMuscle, secondaryMuscles, equipment, isBodyweight, defaultRestSec, notes, createdAt, updatedAt) VALUES ('e1', 'Deadlift', 'back', '', 'barbell', 0, 120, '', 1, 1)")
        c.exec("INSERT INTO workout_session (id, programDayId, startedAt, finishedAt, notes, createdAt, updatedAt) VALUES ('s1', NULL, 1000, 5000, 'legs', 1, 1)")
        c.exec("INSERT INTO set_log (id, sessionId, exerciseId, setIndex, weightKg, reps, isWarmup, isFailure, completedAt, createdAt, updatedAt) VALUES ('l1', 's1', 'e1', 0, 100.0, 5, 0, 0, 2, 2, 2)")
        statementsFrom(10, c).forEach { c.exec(it) }
        assertMatches(c, 11)

        val session = c.rows("SELECT * FROM workout_session WHERE id = 's1'").single()
        assertThat(session["notes"]).isEqualTo("legs")
        assertThat(session["finishedAt"]).isEqualTo(5000)
        assertThat(session["healthConnectId"]).isNull()
        assertThat(c.rows("SELECT weightKg FROM set_log WHERE id = 'l1'").single()["weightKg"]).isEqualTo(100.0)
        assertThat(c.rows("SELECT COUNT(*) AS n FROM cardio_session").single()["n"]).isEqualTo(0)

        // A manual run, a live timer (no end yet), and a run imported from Health Connect all fit.
        c.exec("INSERT INTO cardio_session (id, type, startedAt, endedAt, durationSec, distanceM, source, createdAt, updatedAt) VALUES ('c1', 'RUN', 10000, 1810000, 1800, 5000.0, 'MANUAL', 3, 3)")
        c.exec("INSERT INTO cardio_session (id, type, startedAt, endedAt, durationSec, source, createdAt, updatedAt) VALUES ('c2', 'WALK', 20000, NULL, 0, 'MANUAL', 4, 4)")
        c.exec(
            "INSERT INTO cardio_session (id, type, startedAt, endedAt, durationSec, distanceM, avgHeartRate, maxHeartRate, activeKcal, elevationGainM, notes, source, " +
                "healthConnectId, dataOrigin, syncedFields, createdAt, updatedAt, deletedAt) VALUES ('c3', 'CYCLE', 30000, 3630000, 3600, 20000.0, 140, 170, 520.0, 85.0, NULL, " +
                "'HEALTH_CONNECT', 'hc-1', 'com.example.watch', 'time,distance', 5, 5, NULL)",
        )
        val imported = c.rows("SELECT * FROM cardio_session WHERE id = 'c3'").single()
        assertThat(imported["healthConnectId"]).isEqualTo("hc-1")
        assertThat(imported["maxHeartRate"]).isEqualTo(170)
        c.exec("UPDATE workout_session SET healthConnectId = 'hc-9' WHERE id = 's1'")
        assertThat(c.rows("SELECT healthConnectId FROM workout_session WHERE id = 's1'").single()["healthConnectId"]).isEqualTo("hc-9")
        c.close()
    }

    /** 9 -> 10: two nullable columns on `recipe_ingredient`; every existing ingredient is kept, in grams, with no entered unit. */
    @Test
    fun migrationNineToTenAddsTheEnteredAmountToRecipeIngredientsAndKeepsEveryRow() {
        fun cols(v: Int) = entities(v).getValue("recipe_ingredient")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(cols(9)).containsNoneOf("enteredAmount", "enteredUnit")
        assertThat(cols(10)).containsAtLeast("enteredAmount", "enteredUnit")
        assertThat(entities(10).keys).isEqualTo(entities(9).keys)

        val c = createAt(9)
        c.exec("INSERT INTO recipe (id, name, servings, instructions, totalTimeMinutes, createdAt, updatedAt) VALUES ('r1', 'Pancakes', 2, 'Cook.', 20, 1, 1)")
        c.exec(
            "INSERT INTO food (id, name, servingSizeGrams, servingLabel, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, " +
                "fiberPer100g, sugarPer100g, sodiumPer100g, saturatedFatPer100g, source, allergenTags, isVerified, isFavorite, timesLogged, " +
                "unlistedNutrients, createdAt, updatedAt) VALUES ('f1', 'Flour', 100, '100 g', 364, 10, 76, 1, 0, 0, 0, 0, 'MANUAL', '', 0, 0, 0, '', 1, 1)",
        )
        c.exec(
            "INSERT INTO recipe_ingredient (id, recipeId, foodId, quantityGrams, displayOrder, groupLabel, createdAt, updatedAt) " +
                "VALUES ('i1', 'r1', 'f1', 250.0, 0, NULL, 1, 1)",
        )
        statementsFrom(9, c).forEach { c.exec(it) }
        assertMatches(c, 10)
        val old = c.rows("SELECT * FROM recipe_ingredient WHERE id = 'i1'").single()
        assertThat(old["quantityGrams"]).isEqualTo(250.0)
        assertThat(old["enteredAmount"]).isNull()
        assertThat(old["enteredUnit"]).isNull()
        // A new row keeps what was typed beside the grams it works out to.
        c.exec(
            "INSERT INTO recipe_ingredient (id, recipeId, foodId, quantityGrams, displayOrder, enteredAmount, enteredUnit, createdAt, updatedAt) " +
                "VALUES ('i2', 'r1', 'f1', 30.0, 1, 2.0, 'TABLESPOON', 2, 2)",
        )
        val fresh = c.rows("SELECT quantityGrams, enteredAmount, enteredUnit FROM recipe_ingredient WHERE id = 'i2'").single()
        assertThat(fresh["quantityGrams"]).isEqualTo(30.0)
        assertThat(fresh["enteredAmount"]).isEqualTo(2.0)
        assertThat(fresh["enteredUnit"]).isEqualTo("TABLESPOON")
        c.close()
    }

    /** 8 -> 9: two nullable columns on `food_log`; every existing entry is kept and records no servings. */
    @Test
    fun migrationEightToNineAddsServingColumnsToTheFoodLogAndKeepsEveryEntry() {
        fun logColumns(v: Int) = entities(v).getValue("food_log")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(logColumns(8)).containsNoneOf("servings", "servingGrams")
        assertThat(logColumns(9)).containsAtLeast("servings", "servingGrams")
        assertThat(entities(9).keys).isEqualTo(entities(8).keys)

        val c = createAt(8)
        c.exec(
            "INSERT INTO food_log (id, foodId, loggedAt, mealSlot, quantityGrams, foodNameAtLog, servingLabelAtLog, kcal, protein, carbs, fat, " +
                "fiber, sugar, sodium, saturatedFat, unlistedNutrients, wasEdited, createdAt, updatedAt) VALUES " +
                "('l1', NULL, 1000, 'LUNCH', NULL, 'Chicken McNuggets · McDonald''s', NULL, 410, 23, 24, 25, 0, 0, 0, 0, '', 0, 1, 1)",
        )
        statementsFrom(8, c).forEach { c.exec(it) }
        assertMatches(c, 9)
        val old = c.rows("SELECT * FROM food_log WHERE id = 'l1'").single()
        assertThat(old["kcal"]).isEqualTo(410.0)
        assertThat(old["foodNameAtLog"]).isEqualTo("Chicken McNuggets · McDonald's")
        assertThat(old["servings"]).isNull()
        assertThat(old["servingGrams"]).isNull()
        // A new entry can record its servings and what one weighed.
        c.exec(
            "INSERT INTO food_log (id, foodId, loggedAt, mealSlot, quantityGrams, foodNameAtLog, servingLabelAtLog, kcal, protein, carbs, fat, " +
                "fiber, sugar, sodium, saturatedFat, unlistedNutrients, servings, servingGrams, wasEdited, createdAt, updatedAt) VALUES " +
                "('l2', NULL, 2000, 'LUNCH', NULL, 'Chicken McNuggets', NULL, 820, 46, 48, 50, 0, 0, 0, 0, '', 2.0, 162.0, 0, 2, 2)",
        )
        val fresh = c.rows("SELECT servings, servingGrams FROM food_log WHERE id = 'l2'").single()
        assertThat(fresh["servings"]).isEqualTo(2.0)
        assertThat(fresh["servingGrams"]).isEqualTo(162.0)
        c.close()
    }

    @Test
    fun migrationSevenToEightAddsANullableProgramEntryToSetsAndKeepsEveryRow() {
        val v7 = createAt(7)
        assertThat(entities(7).getValue("set_log")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content })
            .doesNotContain("programExerciseId")
        v7.exec("INSERT INTO exercise (id, name, primaryMuscle, secondaryMuscles, equipment, isBodyweight, defaultRestSec, notes, createdAt, updatedAt) VALUES ('e1', 'Deadlift', 'back', '', 'barbell', 0, 120, '', 1, 1)")
        v7.exec("INSERT INTO workout_session (id, programDayId, startedAt, notes, createdAt, updatedAt) VALUES ('s1', NULL, 1, '', 1, 1)")
        v7.exec("INSERT INTO set_log (id, sessionId, exerciseId, setIndex, weightKg, reps, isWarmup, isFailure, completedAt, createdAt, updatedAt) VALUES ('l1', 's1', 'e1', 0, 100.0, 5, 0, 0, 2, 2, 2)")
        MIGRATION_7_8_STATEMENTS.forEach { v7.exec(it) }
        // The old set is kept and names no entry (it counts for the first entry of its exercise); a new one can name its entry.
        val old = v7.rows("SELECT weightKg, reps, programExerciseId FROM set_log WHERE id = 'l1'").single()
        assertThat(old["weightKg"]).isEqualTo(100.0)
        assertThat(old["reps"]).isEqualTo(5)
        assertThat(old["programExerciseId"]).isNull()
        v7.exec("INSERT INTO set_log (id, sessionId, exerciseId, setIndex, weightKg, reps, programExerciseId, isWarmup, isFailure, completedAt, createdAt, updatedAt) VALUES ('l2', 's1', 'e1', 0, 90.0, 8, 'pe2', 0, 0, 3, 3, 3)")
        assertThat(v7.rows("SELECT programExerciseId FROM set_log WHERE id = 'l2'").single()["programExerciseId"]).isEqualTo("pe2")
        assertMatches(v7, 8)
        v7.close()
    }

    /** 4 -> 5 (round 4, custom drinks): one nullable column on `food`; every existing food is kept and has no recipe. */
    @Test
    fun migrationFourToFiveAddsTheCustomDrinkColumnAndKeepsEveryFood() {
        fun foodColumns(v: Int) = entities(v).getValue("food")["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertThat(foodColumns(4)).doesNotContain("customDrink")
        assertThat(foodColumns(5)).contains("customDrink")
        assertThat(entities(5).keys).isEqualTo(entities(4).keys)

        val c = createAt(4)
        c.exec(
            "INSERT INTO food (id, name, servingSizeGrams, servingLabel, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, " +
                "fiberPer100g, sugarPer100g, sodiumPer100g, saturatedFatPer100g, source, allergenTags, isVerified, isFavorite, timesLogged, " +
                "unlistedNutrients, drinkCategory, createdAt, updatedAt) VALUES ('f1', 'Coffee, black', 240, '1 cup', 1, 0.1, 0, 0, 0, 0, 2, 0, " +
                "'DATABASE', '', 1, 0, 3, '', 'COFFEE', 1, 1)",
        )
        c.exec(
            "INSERT INTO food_log (id, foodId, loggedAt, mealSlot, quantityGrams, foodNameAtLog, servingLabelAtLog, kcal, protein, carbs, fat, " +
                "fiber, sugar, sodium, saturatedFat, unlistedNutrients, wasEdited, createdAt, updatedAt) VALUES " +
                "('l1', 'f1', 1000, 'LUNCH', 240, 'Coffee, black', '240 ml', 2, 0, 0, 0, 0, 0, 5, 0, '', 0, 1, 1)",
        )
        statementsFrom(4, c).forEach { c.exec(it) }
        assertMatches(c, 5)
        val food = c.rows("SELECT * FROM food WHERE id = 'f1'").single()
        assertThat(food["name"]).isEqualTo("Coffee, black")
        assertThat(food["timesLogged"]).isEqualTo(3)
        assertThat(food["customDrink"]).isNull()
        // Existing history keeps its meal: nothing is rewritten, and the new slot value is only ever added.
        assertThat(c.rows("SELECT mealSlot AS s FROM food_log WHERE id = 'l1'").single()["s"]).isEqualTo("LUNCH")
        // A saved custom drink fits the column.
        c.exec("UPDATE food SET customDrink = '{\"baseFoodId\":\"f1\"}' WHERE id = 'f1'")
        assertThat(c.rows("SELECT customDrink AS d FROM food").single()["d"]).isEqualTo("{\"baseFoodId\":\"f1\"}")
        c.close()
    }

    @Test
    fun migrationOneToTwoKeepsExistingRowsAndFillsDefaults() {
        val c = createAt(1)
        c.exec(
            "INSERT INTO recipe (id, name, servings, instructions, totalTimeMinutes, sourceWeekNumber, " +
                "createdAt, updatedAt, deletedAt) VALUES ('r1', 'Chicken rice', 4, 'Cook.', 35, 5, 1, 2, NULL)",
        )
        c.exec(
            "INSERT INTO body_metric (id, measuredAt, weightKg, bodyFatPercent, createdAt, updatedAt) " +
                "VALUES ('b1', 1000, 84.0, 18.5, 1, 1)",
        )
        c.exec(
            "INSERT INTO eat_out_option (id, planWeekId, venueName, whatToOrder, cautionNote, estimatedKcal, " +
                "estimatedProtein, createdAt, updatedAt) VALUES ('e1', NULL, 'Chipotle', 'Chicken bowl', '', 620, 42, 1, 1)",
        )
        c.exec("INSERT INTO meal_template (id, name, createdAt, updatedAt) VALUES ('m1', 'Prep box A', 1, 1)")

        MIGRATION_1_2_STATEMENTS.forEach { c.exec(it) }

        val recipe = c.rows("SELECT * FROM recipe WHERE id = 'r1'").single()
        assertThat(recipe["name"]).isEqualTo("Chicken rice")
        assertThat(recipe["sourceWeekNumber"]).isEqualTo(5)
        assertThat(recipe["origin"]).isEqualTo("USER")
        assertThat(recipe["ingredientsText"]).isEqualTo("")
        assertThat(recipe["kcalPerServing"]).isNull()

        val body = c.rows("SELECT * FROM body_metric WHERE id = 'b1'").single()
        assertThat(body["weightKg"]).isEqualTo(84.0)
        assertThat(body["bodyFatPercent"]).isEqualTo(18.5)
        assertThat(body["source"]).isEqualTo("MANUAL")
        assertThat(body["skeletalMuscleKg"]).isNull()

        val eatOut = c.rows("SELECT * FROM eat_out_option WHERE id = 'e1'").single()
        assertThat(eatOut["estimatedKcal"]).isEqualTo(620)
        assertThat(eatOut["estimatedCarbs"]).isEqualTo(0)
        assertThat(eatOut["origin"]).isEqualTo("PLAN")

        val template = c.rows("SELECT * FROM meal_template WHERE id = 'm1'").single()
        assertThat(template["name"]).isEqualTo("Prep box A")
        assertThat(template["nfcTagUid"]).isNull()

        // The new tables accept rows, foreign keys included.
        c.exec(
            "INSERT INTO menu_source (id, restaurantName, kind, location, enabled, lastStatus, itemCount, " +
                "createdAt, updatedAt) VALUES ('s1', 'Cava', 'URL', 'https://example.com', 1, 'NEVER_RUN', 0, 1, 1)",
        )
        c.exec(
            "INSERT INTO menu_item (id, sourceId, restaurantName, name, description, ingredientsText, " +
                "macrosPublished, allergenStatus, allergenMatches, importedAt, createdAt, updatedAt) " +
                "VALUES ('i1', 's1', 'Cava', 'Greens bowl', '', '', 0, 'CLEAR', '', 1, 1, 1)",
        )
        assertThat(c.rows("SELECT COUNT(*) AS n FROM menu_item").single()["n"]).isEqualTo(1)
        c.close()
    }

    // ----------------------------------------------------------------------

    private fun assertMatches(c: Connection, version: Int) {
        val expected = entities(version)
        val actualTables = c.rows(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
        ).map { it["name"] as String }.toSet()
        assertWithMessage("tables at v$version").that(actualTables).isEqualTo(expected.keys)

        expected.forEach { (table, entity) ->
            assertColumns(c, table, entity, version)
            assertIndices(c, table, entity, version)
            assertForeignKeys(c, table, entity, version)
        }
    }

    private fun assertColumns(c: Connection, table: String, entity: JsonObject, version: Int) {
        val actual = c.rows("PRAGMA table_info(`$table`)").associateBy { it["name"] as String }
        val pk = entity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content }
        val fields = entity["fields"]!!.jsonArray.map { it.jsonObject }
        assertWithMessage("columns of $table at v$version")
            .that(actual.keys).isEqualTo(fields.map { it["columnName"]!!.jsonPrimitive.content }.toSet())

        fields.forEach { f ->
            val name = f["columnName"]!!.jsonPrimitive.content
            val col = actual.getValue(name)
            val where = "$table.$name at v$version"
            assertWithMessage("type of $where").that(col["type"])
                .isEqualTo(f["affinity"]!!.jsonPrimitive.content)
            val notNull = f["notNull"]?.jsonPrimitive?.booleanOrNull ?: false
            assertWithMessage("NOT NULL of $where").that(col["notnull"] == 1).isEqualTo(notNull)
            assertWithMessage("primary key of $where").that((col["pk"] as Int) > 0).isEqualTo(name in pk)
            // Room only checks defaults the entity declares; so does this.
            f["defaultValue"]?.jsonPrimitive?.contentOrNull?.let { default ->
                assertWithMessage("default of $where").that(col["dflt_value"]).isEqualTo(default)
            }
        }
    }

    private fun assertIndices(c: Connection, table: String, entity: JsonObject, version: Int) {
        val expected = entity["indices"]?.jsonArray?.associate {
            val i = it.jsonObject
            i["name"]!!.jsonPrimitive.content to
                (i["unique"]!!.jsonPrimitive.boolean to i["columnNames"]!!.jsonArray.map { n -> n.jsonPrimitive.content })
        }.orEmpty()
        val actual = c.rows("PRAGMA index_list(`$table`)")
            .filter { it["origin"] == "c" } // skip the automatic primary-key index
            .associate { row ->
                val name = row["name"] as String
                val columns = c.rows("PRAGMA index_info(`$name`)")
                    .sortedBy { it["seqno"] as Int }
                    .map { it["name"] as String }
                name to ((row["unique"] as Int == 1) to columns)
            }
        assertWithMessage("indices of $table at v$version").that(actual).isEqualTo(expected)
    }

    private fun assertForeignKeys(c: Connection, table: String, entity: JsonObject, version: Int) {
        val expected = entity["foreignKeys"]?.jsonArray?.map {
            val fk = it.jsonObject
            Triple(
                fk["table"]!!.jsonPrimitive.content,
                fk["columns"]!!.jsonArray.map { n -> n.jsonPrimitive.content },
                fk["referencedColumns"]!!.jsonArray.map { n -> n.jsonPrimitive.content },
            )
        }.orEmpty().toSet()
        val actual = c.rows("PRAGMA foreign_key_list(`$table`)")
            .groupBy { it["id"] as Int }
            .values
            .map { group ->
                val ordered = group.sortedBy { it["seq"] as Int }
                Triple(
                    ordered.first()["table"] as String,
                    ordered.map { it["from"] as String },
                    ordered.map { it["to"] as String },
                )
            }.toSet()
        assertWithMessage("foreign keys of $table at v$version").that(actual).isEqualTo(expected)
    }
}
