package com.zeroindex.intake.domain.nfc

/**
 * The NDEF records an Intake tag holds, as plain data: a well-known URI record (no abbreviation code, so the stored
 * bytes are the link as written), then an Android Application Record naming the app. NfcTagWriter turns these into
 * the real NDEF message, so what is tested here is what is written.
 */
object TagPayload {
    const val TNF_WELL_KNOWN = 1
    const val TNF_EXTERNAL = 4

    fun records(uri: String, packageName: String): List<RawRecord> = listOf(
        RawRecord(TNF_WELL_KNOWN, "U".toByteArray(Charsets.US_ASCII), byteArrayOf(0) + uri.toByteArray(Charsets.UTF_8)),
        RawRecord(TNF_EXTERNAL, "android.com:pkg".toByteArray(Charsets.US_ASCII), packageName.toByteArray(Charsets.UTF_8)),
    )
}
