package com.zeroindex.intake.domain.nfc

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Type2TagTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun shortTlvHasOneByteLengthAndTerminator() {
        val tlv = Type2Tag.buildTlv(bytes(1, 2, 3))
        assertThat(tlv).isEqualTo(bytes(0x03, 3, 1, 2, 3, 0xFE))
    }

    @Test
    fun longTlvUsesThreeByteLength() {
        val tlv = Type2Tag.buildTlv(ByteArray(300) { 7 })
        assertThat(tlv.take(4)).containsExactly(0x03.toByte(), 0xFF.toByte(), 0x01.toByte(), 0x2C.toByte()).inOrder()
        assertThat(tlv.size).isEqualTo(4 + 300 + 1)
        assertThat(tlv.last()).isEqualTo(0xFE.toByte())
    }

    @Test
    fun lengthOf254StaysShortForm() {
        val tlv = Type2Tag.buildTlv(ByteArray(254))
        assertThat(tlv[1]).isEqualTo(0xFE.toByte())
        assertThat(tlv.size).isEqualTo(2 + 254 + 1)
    }

    @Test
    fun pagesArePaddedToFourBytes() {
        val pages = Type2Tag.pages(bytes(1, 2, 3, 4, 5, 6))
        assertThat(pages).hasSize(2)
        assertThat(pages[0]).isEqualTo(bytes(1, 2, 3, 4))
        assertThat(pages[1]).isEqualTo(bytes(5, 6, 0, 0))
    }

    @Test
    fun ccForNtagSizes() {
        assertThat(Type2Tag.buildCc(144)).isEqualTo(bytes(0xE1, 0x10, 0x12, 0x00))
        assertThat(Type2Tag.buildCc(496)).isEqualTo(bytes(0xE1, 0x10, 0x3E, 0x00))
        assertThat(Type2Tag.buildCc(888)).isEqualTo(bytes(0xE1, 0x10, 0x6F, 0x00))
    }

    @Test
    fun storageSizeByteMapsToUserBytes() {
        assertThat(Type2Tag.ntagUserBytes(0x0F)).isEqualTo(144)
        assertThat(Type2Tag.ntagUserBytes(0x11)).isEqualTo(496)
        assertThat(Type2Tag.ntagUserBytes(0x13)).isEqualTo(888)
        assertThat(Type2Tag.ntagUserBytes(0x00)).isNull()
    }

    @Test
    fun ccParsing() {
        assertThat(Type2Tag.isBlankCc(bytes(0, 0, 0, 0))).isTrue()
        assertThat(Type2Tag.isBlankCc(bytes(0xE1, 0x10, 0x12, 0))).isFalse()
        assertThat(Type2Tag.hasValidMagic(bytes(0xE1, 0x10, 0x12, 0))).isTrue()
        assertThat(Type2Tag.ccUserBytes(bytes(0xE1, 0x10, 0x12, 0))).isEqualTo(144)
        assertThat(Type2Tag.ccWritable(bytes(0xE1, 0x10, 0x12, 0x00))).isTrue()
        assertThat(Type2Tag.ccWritable(bytes(0xE1, 0x10, 0x12, 0x0F))).isFalse()
    }

    @Test
    fun sizeCheck() {
        assertThat(Type2Tag.fits(Type2Tag.buildTlv(ByteArray(140)), 144)).isTrue()
        assertThat(Type2Tag.fits(Type2Tag.buildTlv(ByteArray(142)), 144)).isFalse()
    }

    @Test
    fun onlyKnownFirstTlvsAreReplaceable() {
        assertThat(Type2Tag.firstTlvIsReplaceable(0x03)).isTrue()
        assertThat(Type2Tag.firstTlvIsReplaceable(0x00)).isTrue()
        assertThat(Type2Tag.firstTlvIsReplaceable(0xFE.toByte())).isTrue()
        assertThat(Type2Tag.firstTlvIsReplaceable(0x01)).isFalse()
    }

    @Test
    fun ndefRangeReadsShortAndLongLengths() {
        assertThat(Type2Tag.ndefRange(bytes(0x03, 34, 0xD1, 0x01))).isEqualTo(2 to 34)
        assertThat(Type2Tag.ndefRange(bytes(0x03, 0xFF, 0x01, 0x2C))).isEqualTo(4 to 300)
        assertThat(Type2Tag.ndefRange(bytes(0x00, 0, 0, 0))).isNull()
    }

    private fun msg(vararg tech: String) = TagKind.unsupportedMessage(tech.map { "android.nfc.tech.$it" })

    @Test
    fun namesTheKindOfCard() {
        assertThat(msg("NfcA", "MifareClassic", "NdefFormatable")).contains("MIFARE Classic")
        assertThat(msg("IsoDep", "NfcA")).contains("bank, transit or ID card")
        assertThat(msg("NfcV")).contains("NFC-V")
        assertThat(msg("NfcF")).contains("FeliCa")
        assertThat(msg("NfcA")).contains("can't hold a link")
        assertThat(msg()).contains("NTAG213")
    }

    @Test
    fun writtenTlvPagesReadBackToTheSameMessage() {
        val msg = ByteArray(70) { it.toByte() }
        val pages = Type2Tag.pages(Type2Tag.buildTlv(msg))
        val flat = pages.fold(ByteArray(0)) { a, p -> a + p }
        val (offset, length) = Type2Tag.ndefRange(flat)!!
        assertThat(flat.copyOfRange(offset, offset + length)).isEqualTo(msg)
    }

    private val blank = bytes(0, 0, 0, 0)

    @Test
    fun anExistingCcIsNeverRewritten() {
        // Including the 0x3F value an earlier build wrote to NTAG215 cards.
        for (cc in listOf(bytes(0xE1, 0x10, 0x3F, 0), bytes(0xE1, 0x10, 0x3E, 0), bytes(0xE1, 0x10, 0x12, 0))) {
            val plan = Type2Tag.planWrite(cc, 0x11, 70) as Type2Tag.Plan.Write
            assertThat(plan.writeCc).isFalse()
            assertThat(plan.ccValue).isNull()
        }
    }

    @Test
    fun aBlankCcGetsTheCorrectValueForTheChip() {
        val p213 = Type2Tag.planWrite(blank, 0x0F, 70) as Type2Tag.Plan.Write
        assertThat(p213.writeCc).isTrue()
        assertThat(p213.ccValue).isEqualTo(bytes(0xE1, 0x10, 0x12, 0x00))
        val p215 = Type2Tag.planWrite(blank, 0x11, 70) as Type2Tag.Plan.Write
        assertThat(p215.ccValue).isEqualTo(bytes(0xE1, 0x10, 0x3E, 0x00))
        val p216 = Type2Tag.planWrite(blank, 0x13, 70) as Type2Tag.Plan.Write
        assertThat(p216.ccValue).isEqualTo(bytes(0xE1, 0x10, 0x6F, 0x00))
    }

    @Test
    fun blankCardOfUnknownSizeIsRefusedNotGuessed() {
        assertThat(Type2Tag.planWrite(blank, null, 70)).isInstanceOf(Type2Tag.Plan.Refuse::class.java)
    }

    @Test
    fun theTlvStaysWithinTheDeclaredSizeAndTheChip() {
        // CC declares 48 bytes: a 70 byte TLV does not fit and nothing is written.
        assertThat(Type2Tag.planWrite(bytes(0xE1, 0x10, 0x06, 0), 0x11, 70)).isEqualTo(Type2Tag.Plan.TooSmall(70, 48))
        // CC declares more than an NTAG213 has: the chip's 144 bytes is the limit.
        val p = Type2Tag.planWrite(bytes(0xE1, 0x10, 0x3F, 0), 0x0F, 70) as Type2Tag.Plan.Write
        assertThat(p.limit).isEqualTo(144)
        // The old 0x3F card on an NTAG215: 504 declared and present.
        assertThat((Type2Tag.planWrite(bytes(0xE1, 0x10, 0x3F, 0), 0x11, 70) as Type2Tag.Plan.Write).limit).isEqualTo(504)
        assertThat(Type2Tag.planWrite(blank, 0x0F, 200)).isEqualTo(Type2Tag.Plan.TooSmall(200, 144))
    }

    @Test
    fun readOnlyOrForeignCcIsLeftAlone() {
        assertThat(Type2Tag.planWrite(bytes(0xE1, 0x10, 0x3E, 0x0F), 0x11, 70)).isEqualTo(Type2Tag.Plan.ReadOnly)
        assertThat(Type2Tag.planWrite(bytes(0x12, 0x34, 0x56, 0x78), 0x11, 70)).isInstanceOf(Type2Tag.Plan.Refuse::class.java)
    }
}
