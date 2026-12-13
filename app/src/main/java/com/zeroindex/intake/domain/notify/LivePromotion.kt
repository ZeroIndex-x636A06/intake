package com.zeroindex.intake.domain.notify

/** Whether the workout notification can become an Android 16 Live Update, and what to say when it cannot. Pure Kotlin. */
enum class LiveSupport { SUPPORTED, NEEDS_ONE_UI_8_5, BELOW_ANDROID_16, OFF_IN_SETTINGS }

object LivePromotion {
    const val ANDROID_16 = 36
    const val ONE_UI_8_5 = 80500

    const val EXTRA_AUTOMATION = "android.ongoingActivityNoti.automation"
    const val EXTRA_AUTOMATION_PACKAGE = "android.ongoingActivityNoti.automationPackage"

    /** Asking is harmless: an unpromoted request is an ordinary ongoing notification. So it does not depend on what the system says. */
    fun requestsPromotion(sdkInt: Int): Boolean = sdkInt >= ANDROID_16

    fun isSamsung(manufacturer: String?, brand: String?): Boolean =
        manufacturer.equals("samsung", ignoreCase = true) || brand.equals("samsung", ignoreCase = true)

    /**
     * Whether the workout notification gets Samsung's extras: the build must carry the workaround (Personal edition), the
     * person must have it switched on, and the phone must be a Samsung. Any one false means no extras.
     */
    /**
     * The stored "Show workout in the Now Bar" setting, kept current by the settings flow. A notification posted before the
     * workout screen has sent its own snapshot (a process restart, the launch placeholder) reads it from here.
     */
    @Volatile var nowBarSetting: Boolean = true

    fun addSamsungExtras(buildFlag: Boolean, setting: Boolean, isSamsung: Boolean): Boolean = buildFlag && setting && isSamsung

    /**
     * Samsung's SystemUI promotes only allow-listed apps unless these extras are present. Never add the "style" key
     * (android.ongoingActivityNoti.style): a value of 1 or more cancels the bypass. Other phones get nothing.
     */
    fun samsungExtras(manufacturer: String?, brand: String?, packageName: String): Map<String, Any> =
        if (isSamsung(manufacturer, brand)) {
            mapOf(EXTRA_AUTOMATION to true, EXTRA_AUTOMATION_PACKAGE to packageName)
        } else {
            emptyMap()
        }

    /** The value of `ro.build.version.oneui` ("80500"), or null when blank or not a positive number. */
    fun oneUiVersion(raw: String?): Int? = raw?.trim()?.toIntOrNull()?.takeIf { it > 0 }

    /** 80500 to "8.5", 80000 to "8.0", 90000 to "9.0". */
    fun oneUiLabel(v: Int): String = "${v / 10000}.${(v / 100) % 100}"

    fun support(sdkInt: Int, isSamsung: Boolean, oneUi: Int?, canPost: Boolean): LiveSupport = when {
        sdkInt < ANDROID_16 -> LiveSupport.BELOW_ANDROID_16
        isSamsung && oneUi != null && oneUi < ONE_UI_8_5 -> LiveSupport.NEEDS_ONE_UI_8_5
        // Samsung reports false even where the bypass works, so its answer alone says nothing.
        !canPost && !isSamsung -> LiveSupport.OFF_IN_SETTINGS
        else -> LiveSupport.SUPPORTED
    }
}
