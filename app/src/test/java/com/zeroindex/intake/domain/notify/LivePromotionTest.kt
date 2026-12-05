package com.zeroindex.intake.domain.notify

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LivePromotionTest {
    @Test fun `promotion is requested from Android 16 whatever the system says`() {
        assertThat(LivePromotion.requestsPromotion(36)).isTrue()
        assertThat(LivePromotion.requestsPromotion(37)).isTrue()
        assertThat(LivePromotion.requestsPromotion(35)).isFalse()
    }

    @Test fun `samsung extras on samsung by manufacturer or brand, any case`() {
        val expected = mapOf(
            "android.ongoingActivityNoti.automation" to true,
            "android.ongoingActivityNoti.automationPackage" to "com.x",
        )
        assertThat(LivePromotion.samsungExtras("samsung", "samsung", "com.x")).isEqualTo(expected)
        assertThat(LivePromotion.samsungExtras("SAMSUNG", null, "com.x")).isEqualTo(expected)
        assertThat(LivePromotion.samsungExtras("other", "Samsung", "com.x")).isEqualTo(expected)
    }

    @Test fun `other phones get no extras and the style key is never set`() {
        assertThat(LivePromotion.samsungExtras("Google", "google", "com.x")).isEmpty()
        assertThat(LivePromotion.samsungExtras(null, null, "com.x")).isEmpty()
        assertThat(LivePromotion.samsungExtras("samsung", "samsung", "com.x").keys)
            .doesNotContain("android.ongoingActivityNoti.style")
    }

    @Test fun `one ui version parsing`() {
        assertThat(LivePromotion.oneUiVersion("80500")).isEqualTo(80500)
        assertThat(LivePromotion.oneUiVersion(" 80000 ")).isEqualTo(80000)
        assertThat(LivePromotion.oneUiVersion("")).isNull()
        assertThat(LivePromotion.oneUiVersion("  ")).isNull()
        assertThat(LivePromotion.oneUiVersion(null)).isNull()
        assertThat(LivePromotion.oneUiVersion("abc")).isNull()
        assertThat(LivePromotion.oneUiVersion("0")).isNull()
    }

    @Test fun `one ui label`() {
        assertThat(LivePromotion.oneUiLabel(80500)).isEqualTo("8.5")
        assertThat(LivePromotion.oneUiLabel(80000)).isEqualTo("8.0")
        assertThat(LivePromotion.oneUiLabel(90000)).isEqualTo("9.0")
    }

    @Test fun `support below android 16`() {
        assertThat(LivePromotion.support(35, false, null, true)).isEqualTo(LiveSupport.BELOW_ANDROID_16)
        assertThat(LivePromotion.support(35, true, 80500, true)).isEqualTo(LiveSupport.BELOW_ANDROID_16)
    }

    @Test fun `support on samsung depends on the one ui version`() {
        assertThat(LivePromotion.support(36, true, 80000, false)).isEqualTo(LiveSupport.NEEDS_ONE_UI_8_5)
        assertThat(LivePromotion.support(36, true, 80000, true)).isEqualTo(LiveSupport.NEEDS_ONE_UI_8_5)
        assertThat(LivePromotion.support(36, true, 80500, false)).isEqualTo(LiveSupport.SUPPORTED)
        assertThat(LivePromotion.support(36, true, 90000, true)).isEqualTo(LiveSupport.SUPPORTED)
        // Unknown version: Samsung's canPost false alone is not "off in settings".
        assertThat(LivePromotion.support(36, true, null, false)).isEqualTo(LiveSupport.SUPPORTED)
    }

    @Test fun `support elsewhere follows the system setting`() {
        assertThat(LivePromotion.support(36, false, null, false)).isEqualTo(LiveSupport.OFF_IN_SETTINGS)
        assertThat(LivePromotion.support(36, false, null, true)).isEqualTo(LiveSupport.SUPPORTED)
    }

    @Test fun `samsung extras need the build flag, the setting and a Samsung phone`() {
        assertThat(LivePromotion.addSamsungExtras(buildFlag = true, setting = true, isSamsung = true)).isTrue()
        assertThat(LivePromotion.addSamsungExtras(buildFlag = false, setting = true, isSamsung = true)).isFalse()
        assertThat(LivePromotion.addSamsungExtras(buildFlag = true, setting = false, isSamsung = true)).isFalse()
        assertThat(LivePromotion.addSamsungExtras(buildFlag = true, setting = true, isSamsung = false)).isFalse()
        assertThat(LivePromotion.addSamsungExtras(buildFlag = false, setting = false, isSamsung = false)).isFalse()
    }
}
