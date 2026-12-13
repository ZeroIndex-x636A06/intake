package com.zeroindex.intake.domain.task

/**
 * The named stages of a backup export, of reading a backup file, and of applying it, with real counts: tables collected over
 * tables in the app, bytes written over bytes to write, tables merged over tables in the file.
 */
object BackupStages {
    // Export: collect, [encrypt], write.
    private fun exportPlan(encrypted: Boolean) =
        if (encrypted) StagePlan(listOf(Stage("Collecting your data", 50), Stage("Encrypting", 25), Stage("Writing the file", 25)))
        else StagePlan(listOf(Stage("Collecting your data", 70), Stage("Writing the file", 30)))

    fun exportCollecting(encrypted: Boolean, tablesDone: Int, tables: Int) = StageUpdate(
        "Collecting your data: $tablesDone of $tables tables",
        exportPlan(encrypted).progress(0, if (tables > 0) tablesDone.toFloat() / tables else null),
        chip = if (tables > 0) "$tablesDone/$tables" else null,
    )

    /** Key derivation is slow on purpose and cannot say how far it is: the bar is indeterminate. */
    fun exportEncrypting() = StageUpdate("Encrypting with your passphrase", TaskProgress.Indeterminate)

    fun exportWriting(encrypted: Boolean, bytesDone: Long, bytesTotal: Long) = StageUpdate(
        "Writing the file: ${TaskNotificationText.bytes(bytesDone, bytesTotal)}",
        exportPlan(encrypted).progress(if (encrypted) 2 else 1, if (bytesTotal > 0) bytesDone.toFloat() / bytesTotal else null),
    )

    // Read a backup: read the file, [unlock], parse.
    private fun readPlan(encrypted: Boolean) =
        if (encrypted) StagePlan(listOf(Stage("Reading the file", 20), Stage("Unlocking", 30), Stage("Checking each table", 50)))
        else StagePlan(listOf(Stage("Reading the file", 30), Stage("Checking each table", 70)))

    fun readFile(encrypted: Boolean, bytesDone: Long, bytesTotal: Long) = StageUpdate(
        "Reading the file: ${TaskNotificationText.bytes(bytesDone, bytesTotal.takeIf { it > 0 })}",
        readPlan(encrypted).progress(0, if (bytesTotal > 0) bytesDone.toFloat() / bytesTotal else null),
    )

    fun readUnlocking() = StageUpdate("Unlocking the backup", TaskProgress.Indeterminate)

    fun readTables(encrypted: Boolean, tablesDone: Int, tables: Int) = StageUpdate(
        "Checking each table: $tablesDone of $tables",
        readPlan(encrypted).progress(if (encrypted) 2 else 1, if (tables > 0) tablesDone.toFloat() / tables else null),
        chip = if (tables > 0) "$tablesDone/$tables" else null,
    )

    /** Apply: tables written over tables, inside one transaction (nothing is kept unless all of it is). */
    fun applying(tablesDone: Int, tables: Int) = StageUpdate(
        "Importing: table $tablesDone of $tables",
        TaskProgress.of(tablesDone.toLong(), tables.toLong()),
        chip = if (tables > 0) "$tablesDone/$tables" else null,
    )
}
