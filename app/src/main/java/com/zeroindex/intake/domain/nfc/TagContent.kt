package com.zeroindex.intake.domain.nfc

/** One NDEF record, without Android types so it can be unit-tested. */
class RawRecord(val tnf: Int, val type: ByteArray, val payload: ByteArray)

/** What a tag already holds, read before anything is written to it. */
sealed interface TagContent {
    /** Blank or formatted-and-empty: safe to write without asking. */
    data object EmptyTag : TagContent

    /** An Intake meal link written by [com.zeroindex.intake.nfc.NfcTagWriter]. */
    data class IntakeLink(val templateId: String) : TagContent

    /** An Intake link whose id is not one of ours (malformed id). */
    data object IntakeUnknown : TagContent

    data class Url(val url: String) : TagContent
    data class Text(val text: String) : TagContent
    data class Other(val bytes: Int) : TagContent
}

object TagContents {
    private const val TNF_EMPTY = 0
    private const val TNF_WELL_KNOWN = 1
    private const val TNF_EXTERNAL = 4

    private val URI_PREFIXES = arrayOf(
        "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
        "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://", "sftp://", "smb://", "nfs://", "ftp://", "dav://",
        "news:", "telnet://", "imap:", "rtsp://", "urn:", "pop:", "sip:", "sips:", "tftp:", "btspp://",
        "btl2cap://", "btgoep://", "tcpobex://", "irdaobex://", "file://", "urn:epc:id:", "urn:epc:tag:",
        "urn:epc:pat:", "urn:epc:raw:", "urn:epc:", "urn:nfc:",
    )

    private fun isApplicationRecord(r: RawRecord) =
        r.tnf == TNF_EXTERNAL && String(r.type, Charsets.US_ASCII) == "android.com:pkg"

    private fun isEmptyRecord(r: RawRecord) =
        r.tnf == TNF_EMPTY && r.type.isEmpty() && r.payload.isEmpty()

    /** The URI in a well-known "U" record, or null when [r] is not one. */
    fun uriOf(r: RawRecord): String? {
        if (r.tnf != TNF_WELL_KNOWN || String(r.type, Charsets.US_ASCII) != "U" || r.payload.isEmpty()) return null
        val code = r.payload[0].toInt() and 0xFF
        val prefix = URI_PREFIXES.getOrElse(code) { "" }
        return prefix + String(r.payload, 1, r.payload.size - 1, Charsets.UTF_8)
    }

    /** The text in a well-known "T" record, or null when [r] is not one. */
    fun textOf(r: RawRecord): String? {
        if (r.tnf != TNF_WELL_KNOWN || String(r.type, Charsets.US_ASCII) != "T" || r.payload.isEmpty()) return null
        val status = r.payload[0].toInt() and 0xFF
        val langLen = status and 0x3F
        if (1 + langLen > r.payload.size) return null
        val charset = if (status and 0x80 != 0) Charsets.UTF_16 else Charsets.UTF_8
        return String(r.payload, 1 + langLen, r.payload.size - 1 - langLen, charset)
    }

    /**
     * Classifies a tag from its records. The Android Application Record the
     * writer adds is ignored; the first other record decides. [totalBytes] is
     * the size of the whole message, reported for data this app can't name.
     */
    fun classify(records: List<RawRecord>, totalBytes: Int = records.sumOf { it.payload.size + it.type.size }): TagContent {
        val meaningful = records.filterNot { isEmptyRecord(it) }
        if (meaningful.isEmpty()) return TagContent.EmptyTag
        val first = meaningful.firstOrNull { !isApplicationRecord(it) }
            ?: return TagContent.Other(totalBytes)
        uriOf(first)?.let { uri ->
            if (uri.startsWith("${TemplateLink.SCHEME}://", ignoreCase = true)) {
                val id = TemplateLink.parse(uri)
                return if (id != null) TagContent.IntakeLink(id.lowercase()) else TagContent.IntakeUnknown
            }
            return TagContent.Url(uri)
        }
        textOf(first)?.let { return TagContent.Text(it.trim()) }
        return TagContent.Other(totalBytes)
    }
}

/** What to tell the person before a tag that already holds something is overwritten. */
data class OverwritePrompt(val message: String, val needsConfirm: Boolean)

object OverwriteCopy {
    /**
     * [existingName] and [existingDetail] describe the Intake meal the tag points
     * to, when this phone has it. [sameId] is true when that link is the one being
     * written. Returns null for an empty tag.
     */
    fun prompt(
        content: TagContent,
        newName: String,
        sameId: Boolean,
        existingName: String?,
        existingDetail: String?,
    ): OverwritePrompt? = when (content) {
        TagContent.EmptyTag -> null
        is TagContent.IntakeLink -> when {
            sameId -> OverwritePrompt("This card already has “${existingName ?: newName}”.", needsConfirm = false)
            existingName != null -> OverwritePrompt(
                "This card already has a meal installed: $existingName" +
                    (existingDetail?.let { " ($it)" } ?: "") +
                    ". Do you want to overwrite it with $newName?",
                needsConfirm = true,
            )
            else -> OverwritePrompt(
                "This card already has an Intake meal this phone doesn't have. Do you want to overwrite it with $newName?",
                needsConfirm = true,
            )
        }
        TagContent.IntakeUnknown -> OverwritePrompt(
            "This card already has an Intake meal this phone doesn't have. Do you want to overwrite it with $newName?",
            needsConfirm = true,
        )
        is TagContent.Url -> OverwritePrompt("This card already has the link ${content.url}. Overwrite it?", needsConfirm = true)
        is TagContent.Text -> OverwritePrompt(
            "This card already has the text “${content.text.take(60)}${if (content.text.length > 60) "…" else ""}”. Overwrite it?",
            needsConfirm = true,
        )
        is TagContent.Other -> OverwritePrompt("Data from another app: ${content.bytes} bytes. Overwrite it?", needsConfirm = true)
    }
}
