package com.zeroindex.intake.domain.nfc

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TagContentTest {

    private val id = "123e4567-e89b-12d3-a456-426614174000"

    // The same shape NfcTagWriter writes: a URI record with no prefix code, then the application record.
    private fun uri(u: String, code: Int = 0) =
        RawRecord(1, "U".toByteArray(), byteArrayOf(code.toByte()) + u.toByteArray())

    private fun aar() = RawRecord(4, "android.com:pkg".toByteArray(), "com.zeroindex.intake".toByteArray())

    private fun text(t: String, lang: String = "en") =
        RawRecord(1, "T".toByteArray(), byteArrayOf(lang.length.toByte()) + lang.toByteArray() + t.toByteArray())

    @Test
    fun noRecordsOrAnEmptyRecordIsAnEmptyTag() {
        assertThat(TagContents.classify(emptyList())).isEqualTo(TagContent.EmptyTag)
        assertThat(TagContents.classify(listOf(RawRecord(0, ByteArray(0), ByteArray(0))))).isEqualTo(TagContent.EmptyTag)
    }

    @Test
    fun ourOwnLinkIsRecognisedWithItsId() {
        val c = TagContents.classify(listOf(uri(TemplateLink.uriFor(id)), aar()))
        assertThat(c).isEqualTo(TagContent.IntakeLink(id))
    }

    @Test
    fun idIsLowercased() {
        val c = TagContents.classify(listOf(uri(TemplateLink.uriFor(id.uppercase()))))
        assertThat(c).isEqualTo(TagContent.IntakeLink(id))
    }

    @Test
    fun anIntakeLinkWithABadIdIsIntakeUnknown() {
        assertThat(TagContents.classify(listOf(uri("intake://log-template/nope")))).isEqualTo(TagContent.IntakeUnknown)
    }

    @Test
    fun urlsExpandTheirPrefixCode() {
        assertThat(TagContents.classify(listOf(uri("example.com/a", code = 4))))
            .isEqualTo(TagContent.Url("https://example.com/a"))
        assertThat(TagContents.classify(listOf(uri("https://x.org"))))
            .isEqualTo(TagContent.Url("https://x.org"))
    }

    @Test
    fun textIsReadAndTrimmed() {
        assertThat(TagContents.classify(listOf(text("  hello  ")))).isEqualTo(TagContent.Text("hello"))
    }

    @Test
    fun otherDataReportsItsSize() {
        val r = RawRecord(2, "text/vcard".toByteArray(), ByteArray(100))
        assertThat(TagContents.classify(listOf(r), totalBytes = 110)).isEqualTo(TagContent.Other(110))
    }

    @Test
    fun aLoneApplicationRecordIsOtherData() {
        assertThat(TagContents.classify(listOf(aar()), totalBytes = 35)).isEqualTo(TagContent.Other(35))
    }

    @Test
    fun parsingMatchesTheWriterFormat() {
        assertThat(TemplateLink.parse(TemplateLink.uriFor(id))).isEqualTo(id)
    }

    @Test
    fun copyForEachCase() {
        assertThat(OverwriteCopy.prompt(TagContent.EmptyTag, "New", false, null, null)).isNull()

        val same = OverwriteCopy.prompt(TagContent.IntakeLink(id), "New", true, "New", "500 kcal")!!
        assertThat(same.needsConfirm).isFalse()
        assertThat(same.message).contains("already has")

        val other = OverwriteCopy.prompt(TagContent.IntakeLink(id), "New", false, "Old", "500 kcal, 40 g protein")!!
        assertThat(other.needsConfirm).isTrue()
        assertThat(other.message).contains("Old")
        assertThat(other.message).contains("overwrite it with New")

        val missing = OverwriteCopy.prompt(TagContent.IntakeLink(id), "New", false, null, null)!!
        assertThat(missing.message).contains("Intake meal this phone doesn't have")
        assertThat(missing.needsConfirm).isTrue()

        assertThat(OverwriteCopy.prompt(TagContent.Url("https://x.org"), "New", false, null, null)!!.message).contains("https://x.org")
        assertThat(OverwriteCopy.prompt(TagContent.Text("hi"), "New", false, null, null)!!.message).contains("hi")
        assertThat(OverwriteCopy.prompt(TagContent.Other(42), "New", false, null, null)!!.message)
            .isEqualTo("Data from another app: 42 bytes. Overwrite it?")
    }
}
