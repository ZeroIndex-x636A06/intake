package com.zeroindex.intake.data.backup

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.data.db.entity.Audited
import com.zeroindex.intake.domain.backup.BackupCrypto
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

@Serializable
private data class Row(
    override val id: String,
    override val createdAt: Long = 1,
    override val updatedAt: Long = 2,
    override val deletedAt: Long? = null,
    val name: String = "",
) : Audited

class BackupJsonWriterTest {
    // The same settings the app's Json has, pretty printing included: the writer must still produce parseable output.
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true; explicitNulls = false; prettyPrint = true }

    private fun rows(n: Int) = (1..n).map { Row(id = "id-%05d".format(it), deletedAt = if (it % 7 == 0) 99L else null, name = "n\"$it,\né") }

    private fun source(name: String, all: List<Row>, pagesRead: MutableList<Int>? = null) =
        ExportSource(name, Row.serializer(), { it.id }) { after, limit ->
            all.filter { it.id > after }.sortedBy { it.id }.take(limit).also { pagesRead?.add(it.size) }
        }

    private fun write(tables: List<ExportSource<*>>, pageSize: Int, seen: MutableList<Pair<Int, Int>> = mutableListOf()): ByteArray {
        val out = ByteArrayOutputStream()
        runBlocking {
            BackupJsonWriter.write(
                out, json, "intake-export", 1, 7, 1234L, tables,
                JsonObject(mapOf("version" to JsonPrimitive(1))), pageSize, onTable = { d, t -> seen += d to t },
            )
        }
        return out.toByteArray()
    }

    @Test
    fun `round trip keeps every row, soft-deleted ones included, across page boundaries`() {
        for (count in listOf(0, 1, 9, 10, 11, 25)) {
            val all = rows(count)
            val bytes = write(listOf(source("row", all), source("empty", emptyList())), pageSize = 5)
            val root = json.parseToJsonElement(bytes.decodeToString()).jsonObject
            assertThat(root.keys.toList()).containsExactly("format", "formatVersion", "schemaVersion", "exportedAt", "tables", "settings").inOrder()
            assertThat(root.getValue("format").jsonPrimitive.content).isEqualTo("intake-export")
            assertThat(root.getValue("schemaVersion").jsonPrimitive.content).isEqualTo("7")
            assertThat(root.getValue("exportedAt").jsonPrimitive.content).isEqualTo("1234")
            val tables = root.getValue("tables").jsonObject
            val decoded = tables.getValue("row").jsonArray.map { json.decodeFromJsonElement(Row.serializer(), it) }
            assertThat(decoded).isEqualTo(all)
            assertThat(tables.getValue("empty").jsonArray).isEmpty()
        }
    }

    @Test
    fun `reads in pages and reports each table`() {
        val pages = mutableListOf<Int>()
        val seen = mutableListOf<Pair<Int, Int>>()
        write(listOf(source("a", rows(12), pages), source("b", rows(3))), pageSize = 5, seen = seen)
        assertThat(pages).containsExactly(5, 5, 2).inOrder()
        assertThat(seen).containsExactly(0 to 2, 1 to 2, 2 to 2).inOrder()
    }

    @Test
    fun `the new file parses to the same tree the old whole-tree export did`() {
        // The old export was the tree of rows printed with indentation; the new one is the same tree without it.
        val all = rows(6)
        val newText = write(listOf(source("row", all)), pageSize = 4).decodeToString()
        val oldRoot = JsonObject(
            mapOf(
                "format" to JsonPrimitive("intake-export"), "formatVersion" to JsonPrimitive(1), "schemaVersion" to JsonPrimitive(7),
                "exportedAt" to JsonPrimitive(1234L),
                "tables" to JsonObject(mapOf("row" to JsonArray(all.map { json.encodeToJsonElement(Row.serializer(), it) }))),
                "settings" to JsonObject(mapOf("version" to JsonPrimitive(1))),
            ),
        )
        val oldText = json.encodeToString(JsonObject.serializer(), oldRoot)
        assertThat(json.parseToJsonElement(newText)).isEqualTo(json.parseToJsonElement(oldText))
    }

    @Test
    fun `an encrypted stream opens with the same decrypt as a whole-file encrypt`() {
        val plain = write(listOf(source("row", rows(40))), pageSize = 7)
        val pass = "correct horse".toCharArray()
        val sink = ByteArrayOutputStream()
        BackupCrypto.encryptingStream(sink, pass).use { it.write(plain) }
        val sealed = sink.toByteArray()
        assertThat(BackupCrypto.isEncrypted(sealed)).isTrue()
        assertThat(BackupCrypto.decrypt(sealed, pass)).isEqualTo(plain)
    }
}
