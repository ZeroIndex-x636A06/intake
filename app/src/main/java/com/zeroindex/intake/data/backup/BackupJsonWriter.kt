package com.zeroindex.intake.data.backup

import java.io.OutputStream
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** One table as the writer sees it: a name and rows, handed over a page at a time. */
class ExportSource<T : Any>(
    val name: String,
    private val serializer: KSerializer<T>,
    private val idOf: (T) -> String,
    private val page: suspend (afterId: String, limit: Int) -> List<T>,
) {
    /** Every row as its JSON text, in id order, never more than [pageSize] rows held at once. */
    suspend fun rows(json: Json, pageSize: Int, emit: suspend (String) -> Unit) {
        var after = ""
        while (true) {
            val rows = page(after, pageSize)
            if (rows.isEmpty()) return
            rows.forEach { emit(json.encodeToString(serializer, it)) }
            if (rows.size < pageSize) return
            after = idOf(rows.last())
        }
    }
}

/**
 * Streams the export file (docs/SYNC-EXPORT.md) straight to the output: `{"format", "formatVersion", "schemaVersion",
 * "exportedAt", "tables": {name: [row, ...]}, "settings": {...}}`, the same keys in the same order as before, so the
 * importer and every older reader keep working. Rows are read in pages and written as they come; the file as a whole is
 * never in memory. The text is compact (no indentation), which is smaller and parses the same.
 */
object BackupJsonWriter {
    const val PAGE_SIZE = 500

    suspend fun write(
        out: OutputStream,
        json: Json,
        format: String,
        formatVersion: Int,
        schemaVersion: Int,
        exportedAt: Long,
        tables: List<ExportSource<*>>,
        settings: JsonElement,
        pageSize: Int = PAGE_SIZE,
        onTable: (Int, Int) -> Unit = { _, _ -> },
    ) {
        val compact = Json(from = json) { prettyPrint = false }
        val w = out.bufferedWriter(Charsets.UTF_8)
        w.write("{\"format\":")
        w.write(compact.encodeToString(String.serializer(), format))
        w.write(",\"formatVersion\":$formatVersion,\"schemaVersion\":$schemaVersion,\"exportedAt\":$exportedAt,\"tables\":{")
        tables.forEachIndexed { index, table ->
            onTable(index, tables.size)
            if (index > 0) w.write(",")
            w.write(compact.encodeToString(String.serializer(), table.name))
            w.write(":[")
            var first = true
            table.rows(compact, pageSize) { row ->
                if (!first) w.write(",")
                first = false
                w.write(row)
            }
            w.write("]")
        }
        onTable(tables.size, tables.size)
        w.write("},\"settings\":")
        w.write(compact.encodeToString(JsonElement.serializer(), settings))
        w.write("}")
        w.flush()
    }
}
