package com.zeroindex.intake.domain.nfc

/**
 * Pure byte-building for NFC Forum Type 2 tags (NTAG21x, MIFARE Ultralight)
 * that expose no Ndef tech. Pages are 4 bytes; user memory starts at page 4,
 * and page 3 holds the 4-byte capability container (CC).
 */
object Type2Tag {
    const val PAGE_SIZE = 4
    const val CC_PAGE = 3
    const val FIRST_USER_PAGE = 4

    private const val CC_MAGIC = 0xE1
    private const val CC_VERSION_1_0 = 0x10
    private const val TLV_NDEF = 0x03
    private const val TLV_TERMINATOR = 0xFE
    private const val TLV_NULL = 0x00

    /** NTAG NDEF area in bytes (what the CC declares), from the GET_VERSION storage-size byte. */
    fun ntagUserBytes(storageSizeByte: Int): Int? = when (storageSizeByte) {
        0x0F -> 144 // NTAG213
        0x11 -> 496 // NTAG215: 504 bytes of user memory, but the NFC Forum CC (0x3E) declares 496; the last 8 are lock/config pages
        0x13 -> 888 // NTAG216
        else -> null
    }

    /** Real user memory of the chip in bytes (the CC for NTAG215 declares 8 fewer). */
    fun ntagChipBytes(storageSizeByte: Int): Int? = when (storageSizeByte) {
        0x0F -> 144
        0x11 -> 504
        0x13 -> 888
        else -> null
    }

    /** What to do with page 3 and the user pages for one write. Decided before anything is written. */
    sealed interface Plan {
        /** [writeCc] is true only for a truly blank page 3. [limit] is the most the TLV may use. */
        data class Write(val writeCc: Boolean, val limit: Int, val ccValue: ByteArray?) : Plan
        data object ReadOnly : Plan
        data class TooSmall(val needed: Int, val available: Int) : Plan
        data class Refuse(val reason: String) : Plan
    }

    /**
     * The one-time-programmable capability container is never rewritten: a card that already has one keeps it and only
     * the NDEF TLV goes into user pages, within the size the CC declares and the chip really has. Only an all-zero page
     * 3 is set up, with the NFC Forum value for that chip.
     */
    fun planWrite(cc: ByteArray, storageSizeByte: Int?, tlvSize: Int): Plan {
        val chip = storageSizeByte?.let { ntagChipBytes(it) }
        if (isBlankCc(cc)) {
            val bytes = storageSizeByte?.let { ntagUserBytes(it) }
                ?: return Plan.Refuse("Couldn't tell this tag's size, so nothing was written. Use an NTAG213, NTAG215 or NTAG216 sticker or card.")
            return if (tlvSize > bytes) Plan.TooSmall(tlvSize, bytes) else Plan.Write(true, bytes, buildCc(bytes))
        }
        if (!hasValidMagic(cc)) {
            return Plan.Refuse("This tag has data in a format this app doesn't recognise, so nothing was written.")
        }
        if (!ccWritable(cc)) return Plan.ReadOnly
        val declared = ccUserBytes(cc)
        val limit = if (chip != null) minOf(declared, chip) else declared
        return if (tlvSize > limit) Plan.TooSmall(tlvSize, limit) else Plan.Write(false, limit, null)
    }

    fun isBlankCc(cc: ByteArray): Boolean = cc.size >= 4 && cc.take(4).all { it.toInt() == 0 }

    /** A standard CC: magic, version 1.0, size in 8-byte units, free read and write. */
    fun buildCc(userBytes: Int): ByteArray =
        byteArrayOf(CC_MAGIC.toByte(), CC_VERSION_1_0.toByte(), (userBytes / 8).toByte(), 0x00)

    fun hasValidMagic(cc: ByteArray): Boolean = cc.size >= 4 && (cc[0].toInt() and 0xFF) == CC_MAGIC

    /** User memory in bytes declared by a CC. */
    fun ccUserBytes(cc: ByteArray): Int = (cc[2].toInt() and 0xFF) * 8

    /** The CC says writes are unrestricted (write-access nibble 0). */
    fun ccWritable(cc: ByteArray): Boolean = (cc[3].toInt() and 0x0F) == 0

    /** True when the first user-page byte is a TLV we can safely replace. */
    fun firstTlvIsReplaceable(firstByte: Byte): Boolean {
        val b = firstByte.toInt() and 0xFF
        return b == TLV_NDEF || b == TLV_NULL || b == TLV_TERMINATOR
    }

    /**
     * From the first 4 user bytes: where the NDEF message sits inside the user
     * memory as (offset, length), or null when the first TLV is not an NDEF one.
     */
    fun ndefRange(first: ByteArray): Pair<Int, Int>? {
        if (first.size < 4 || (first[0].toInt() and 0xFF) != TLV_NDEF) return null
        val b1 = first[1].toInt() and 0xFF
        return if (b1 != 0xFF) 2 to b1 else 4 to (((first[2].toInt() and 0xFF) shl 8) or (first[3].toInt() and 0xFF))
    }

    /** NDEF TLV: 0x03, length (1 or 3 bytes), message, 0xFE terminator. */
    fun buildTlv(ndef: ByteArray): ByteArray {
        val n = ndef.size
        val header = if (n < 0xFF) {
            byteArrayOf(TLV_NDEF.toByte(), n.toByte())
        } else {
            byteArrayOf(TLV_NDEF.toByte(), 0xFF.toByte(), (n shr 8).toByte(), (n and 0xFF).toByte())
        }
        return header + ndef + byteArrayOf(TLV_TERMINATOR.toByte())
    }

    /** Splits [tlv] into 4-byte pages, zero-padding the last one. */
    fun pages(tlv: ByteArray): List<ByteArray> =
        tlv.toList().chunked(PAGE_SIZE).map { chunk ->
            ByteArray(PAGE_SIZE) { i -> chunk.getOrElse(i) { 0 } }
        }

    fun fits(tlv: ByteArray, userBytes: Int): Boolean = tlv.size <= userBytes
}

/** Names the kind of card from Tag.techList so a failed write can say what it met. */
object TagKind {
    private const val PREFIX = "android.nfc.tech."
    private const val USE = "Use an NTAG213, NTAG215 or NTAG216 sticker or card."

    fun unsupportedMessage(techList: List<String>): String {
        val t = techList.map { it.removePrefix(PREFIX) }.toSet()
        return when {
            "MifareClassic" in t ->
                "This is a MIFARE Classic card. Many phones can't write these. $USE"
            "IsoDep" in t && "MifareUltralight" !in t && "Ndef" !in t ->
                "This looks like a bank, transit or ID card, which can't hold a link."
            "NfcV" in t -> "This is an NFC-V (ISO 15693) tag, which this app can't write. $USE"
            "NfcF" in t -> "This is an NFC-F (FeliCa) card, which this app can't write. $USE"
            "NfcB" in t -> "This looks like an ID or transit card, which can't hold a link."
            else -> "This tag can't hold a link. $USE"
        }
    }
}
