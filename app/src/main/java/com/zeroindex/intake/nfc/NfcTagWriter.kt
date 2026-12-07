package com.zeroindex.intake.nfc

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.MifareUltralight
import android.nfc.tech.NdefFormatable
import com.zeroindex.intake.domain.nfc.RawRecord
import com.zeroindex.intake.domain.nfc.TagPayload
import com.zeroindex.intake.domain.nfc.TagContent
import com.zeroindex.intake.domain.nfc.TagContents
import com.zeroindex.intake.domain.nfc.TagKind
import com.zeroindex.intake.domain.nfc.Type2Tag
import java.io.IOException

sealed interface TagWriteResult {
    data class Written(val uid: String) : TagWriteResult
    data object ReadOnly : TagWriteResult
    data class TooSmall(val needed: Int, val available: Int) : TagWriteResult
    data class Unsupported(val detail: String) : TagWriteResult
    data class Failed(val reason: String) : TagWriteResult
}

/** What a read-before-write found: the tag's id and what it holds, or why it can't be used. */
sealed interface TagReadResult {
    data class Read(val uid: String, val content: TagContent) : TagReadResult
    data class Unreadable(val result: TagWriteResult) : TagReadResult
}

/**
 * Writes a meal-template link to a tag (amendment §2): a URI record with the
 * link, plus an Android Application Record so tapping the tag opens Intake
 * even when another app would also claim the URI.
 *
 * Runs on the NFC binder thread - the reader-mode callback - never on main.
 */
object NfcTagWriter {

    fun message(uri: String, packageName: String) = NdefMessage(
        TagPayload.records(uri, packageName)
            .map { NdefRecord(it.tnf.toShort(), it.type, ByteArray(0), it.payload) }
            .toTypedArray(),
    )

    fun uidOf(tag: Tag): String = tag.id.joinToString("") { "%02X".format(it) }

    /** Reads what the tag holds without changing it. Runs on the NFC thread. */
    fun read(tag: Tag): TagReadResult {
        val uid = uidOf(tag)
        return try {
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.use {
                    // The message the system read when it found the tag is kept on the Tag. If the card has already moved
                    // out of range by the time this runs (the app was still starting), that copy is still good to log from.
                    val cached = it.cachedNdefMessage
                    val msg = try {
                        it.connect()
                        it.ndefMessage
                    } catch (e: IOException) {
                        cached ?: throw e
                    } catch (e: SecurityException) {
                        cached ?: throw e
                    }
                    val records = msg?.records?.map { r -> RawRecord(r.tnf.toInt(), r.type, r.payload) }.orEmpty()
                    TagReadResult.Read(uid, TagContents.classify(records, msg?.byteArrayLength ?: 0))
                }
            } else if (NdefFormatable.get(tag) != null) {
                TagReadResult.Read(uid, TagContent.EmptyTag)
            } else {
                readType2(tag, uid)
                    ?: TagReadResult.Unreadable(TagWriteResult.Unsupported(TagKind.unsupportedMessage(tag.techList.toList())))
            }
        } catch (e: IOException) {
            TagReadResult.Unreadable(TagWriteResult.Failed("The tag moved away before it could be read. Hold it still and try again."))
        } catch (e: FormatException) {
            TagReadResult.Read(uid, TagContent.Other(0))
        } catch (e: SecurityException) {
            TagReadResult.Unreadable(TagWriteResult.Failed("The tag went out of range. Try again."))
        }
    }

    private fun readType2(tag: Tag, uid: String): TagReadResult? {
        val ul = MifareUltralight.get(tag) ?: return null
        val unknown = TagReadResult.Unreadable(
            TagWriteResult.Failed("This tag has data in a format this app doesn't recognise, so nothing was written."),
        )
        return ul.use {
            it.connect()
            val head = it.readPages(0)
            val cc = head.copyOfRange(Type2Tag.CC_PAGE * 4, Type2Tag.CC_PAGE * 4 + 4)
            if (Type2Tag.isBlankCc(cc)) return@use TagReadResult.Read(uid, TagContent.EmptyTag)
            if (!Type2Tag.hasValidMagic(cc)) return@use unknown
            val first = it.readPages(Type2Tag.FIRST_USER_PAGE)
            val range = Type2Tag.ndefRange(first)
            if (range == null) {
                return@use if (Type2Tag.firstTlvIsReplaceable(first[0])) TagReadResult.Read(uid, TagContent.EmptyTag) else unknown
            }
            val (offset, length) = range
            val total = offset + length
            if (total > Type2Tag.ccUserBytes(cc)) return@use unknown
            var data = first
            var page = Type2Tag.FIRST_USER_PAGE + 4
            while (data.size < total) {
                data += it.readPages(page)
                page += 4
            }
            val msg = try {
                NdefMessage(data.copyOfRange(offset, total))
            } catch (e: FormatException) {
                return@use TagReadResult.Read(uid, TagContent.Other(length))
            }
            val records = msg.records.map { r -> RawRecord(r.tnf.toInt(), r.type, r.payload) }
            TagReadResult.Read(uid, TagContents.classify(records, length))
        }
    }

    fun write(tag: Tag, uri: String, packageName: String): TagWriteResult {
        val message = message(uri, packageName)
        val uid = uidOf(tag)
        return try {
            Ndef.get(tag)?.use { ndef ->
                ndef.connect()
                when {
                    !ndef.isWritable -> TagWriteResult.ReadOnly
                    ndef.maxSize < message.byteArrayLength -> TagWriteResult.TooSmall(message.byteArrayLength, ndef.maxSize)
                    else -> {
                        ndef.writeNdefMessage(message)
                        TagWriteResult.Written(uid)
                    }
                }
            } ?: NdefFormatable.get(tag)?.use { formatable ->
                // A blank tag: format it with the message in one step.
                formatable.connect()
                formatable.format(message)
                TagWriteResult.Written(uid)
            } ?: writeType2(tag, message, uid)
            ?: TagWriteResult.Unsupported(TagKind.unsupportedMessage(tag.techList.toList()))
        } catch (e: IOException) {
            TagWriteResult.Failed("The tag moved away before writing finished. Hold it still and try again.")
        } catch (e: FormatException) {
            TagWriteResult.Failed("The tag could not be formatted.")
        } catch (e: SecurityException) {
            TagWriteResult.Failed("The tag went out of range. Try again.")
        }
    }

    /**
     * Fallback for NFC Forum Type 2 tags that expose no Ndef tech. Returns null
     * when the tag is not a Type 2 tag at all. Refuses rather than guess.
     */
    private fun writeType2(tag: Tag, message: NdefMessage, uid: String): TagWriteResult? {
        val ul = MifareUltralight.get(tag)
        if (ul == null) return null
        val tlv = Type2Tag.buildTlv(message.toByteArray())
        return try {
            ul.use { writeUltralight(it, tlv, uid) }
        } catch (e: IOException) {
            TagWriteResult.Failed("The tag moved away before writing finished. Hold it still and try again.")
        }
    }

    private fun writeUltralight(ul: MifareUltralight, tlv: ByteArray, uid: String): TagWriteResult {
        ul.connect()
        // readPages returns 4 pages (16 bytes) from the given page.
        val head = ul.readPages(0)
        val cc = head.copyOfRange(Type2Tag.CC_PAGE * 4, Type2Tag.CC_PAGE * 4 + 4)
        // Page 3 (the capability container) is one-time-programmable: it is only ever set on a truly blank card, and
        // never rewritten when it already holds a value. The chip size is asked for on every card so a CC is never
        // trusted past what the chip really has.
        val version = ntagVersion(ul)
        val plan = Type2Tag.planWrite(cc, version, tlv.size)
        val writeCc: Boolean
        val ccValue: ByteArray?
        when (plan) {
            is Type2Tag.Plan.Refuse -> return TagWriteResult.Failed(plan.reason)
            Type2Tag.Plan.ReadOnly -> return TagWriteResult.ReadOnly
            is Type2Tag.Plan.TooSmall -> return TagWriteResult.TooSmall(plan.needed, plan.available)
            is Type2Tag.Plan.Write -> {
                writeCc = plan.writeCc
                ccValue = plan.ccValue
            }
        }
        val first = ul.readPages(Type2Tag.FIRST_USER_PAGE)[0]
        if (!Type2Tag.firstTlvIsReplaceable(first)) {
            return TagWriteResult.Failed("This tag has other data at the start, so nothing was written.")
        }
        // Content first, capability container last, so a half-written blank tag stays blank.
        Type2Tag.pages(tlv).forEachIndexed { i, page -> ul.writePage(Type2Tag.FIRST_USER_PAGE + i, page) }
        if (writeCc && ccValue != null) ul.writePage(Type2Tag.CC_PAGE, ccValue)
        return TagWriteResult.Written(uid)
    }

    /** NTAG GET_VERSION; the storage-size byte is index 6 of the reply. */
    private fun ntagVersion(ul: MifareUltralight): Int? = try {
        val r = ul.transceive(byteArrayOf(0x60))
        if (r.size >= 8) r[6].toInt() and 0xFF else null
    } catch (e: IOException) {
        // A card without GET_VERSION can drop the session; reconnect so the write can carry on.
        runCatching { ul.close(); ul.connect() }
        null
    }
}
