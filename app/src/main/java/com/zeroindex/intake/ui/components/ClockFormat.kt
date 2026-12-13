package com.zeroindex.intake.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** True when the phone is set to a 24 hour clock. Times shown to the person follow it (see ClockLabel). */
@Composable
fun rememberIs24Hour(): Boolean {
    val context = LocalContext.current
    return remember(context) { android.text.format.DateFormat.is24HourFormat(context) }
}
