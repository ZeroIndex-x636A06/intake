package com.zeroindex.intake

import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.zeroindex.intake.data.health.HealthSync
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.data.settings.ThemeMode
import com.zeroindex.intake.domain.display.DisplayModeInfo
import com.zeroindex.intake.domain.display.RefreshRatePolicy
import com.zeroindex.intake.domain.nfc.RawRecord
import com.zeroindex.intake.domain.nfc.TagTap
import com.zeroindex.intake.domain.nfc.TagTapRouter
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.ui.IntakeApp
import com.zeroindex.intake.ui.tagtap.TagTapSheet
import com.zeroindex.intake.ui.tagtap.TagTapViewModel
import com.zeroindex.intake.domain.nfc.TapIntentGuard
import com.zeroindex.intake.domain.nfc.TapIntentPlan
import com.zeroindex.intake.domain.nfc.TapIntentPlanner
import androidx.activity.viewModels
import com.zeroindex.intake.ui.adaptive.LocalWindowSizeClass
import com.zeroindex.intake.ui.theme.IntakeTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The only Activity in the app (SPEC §1: single-Activity, Navigation Compose
 * for routing, no Fragments and no XML layouts).
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var messages: AppMessages
    @Inject lateinit var healthSync: HealthSync

    /**
     * Holds the tap prompt. It is a ViewModel, not a field here, so a tap handed in before the UI exists (a cold start
     * from a tag) waits for the sheet to be composed and survives rotation.
     */
    private val tagTap: TagTapViewModel by viewModels()

    /** Battery saver on or off: drop the high refresh-rate request (or make it again). */
    private val powerSaveReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) = applyRefreshRate()
    }

    override fun onStart() {
        super.onStart()
        // Registered only while the activity is visible, and dropped in onStop, so it never outlives the screen.
        androidx.core.content.ContextCompat.registerReceiver(
            this, powerSaveReceiver,
            android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        applyRefreshRate()
    }

    override fun onStop() {
        runCatching { unregisterReceiver(powerSaveReceiver) }
        super.onStop()
    }

    /**
     * Asks for the display's highest refresh rate at the current resolution (many phones keep an app at 60 Hz unless it asks),
     * except while battery saver is on, when the system default is restored. The choice is [RefreshRatePolicy.choose]. Only a
     * request: the system may still pick another rate (for example its own adaptive or battery rules).
     */
    private fun applyRefreshRate() {
        runCatching {
            val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
            display ?: return
            val power = getSystemService(android.os.PowerManager::class.java)
            val modes = display.supportedModes.map { DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
            val id = RefreshRatePolicy.choose(modes, display.mode.modeId, power?.isPowerSaveMode == true)
            if (window.attributes.preferredDisplayModeId != id) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = id }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        enableTagDispatch()
        // Belt and braces: if the system delivered a tag intent without calling onNewIntent, take it now. An intent that
        // was already handled is marked consumed, so this does nothing twice.
        handleTagIntent(intent)
        // SPEC §12: sync on resume (rate-limited inside), never on a timer.
        healthSync.onResume()
    }

    override fun onPause() {
        // Must be released here or the system throws; the write sheet's reader mode has its own lifecycle.
        runCatching { NfcAdapter.getDefaultAdapter(this)?.disableForegroundDispatch(this) }
        super.onPause()
    }

    /**
     * While Intake is on screen, every tag comes straight to this activity (onNewIntent) instead of depending on the
     * system's manifest/AAR matching, so a tap on any screen reaches the log prompt. Reader mode, which the write
     * sheet turns on, takes precedence over this, so writing still writes.
     */
    private fun enableTagDispatch() {
        runCatching {
            val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
            val pending = android.app.PendingIntent.getActivity(
                this, 0,
                Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE,
            )
            adapter.enableForegroundDispatch(this, pending, null, null)
        }
    }

    /** The NDEF records the system attached to a tag intent, if any. */
    @Suppress("DEPRECATION")
    private fun ndefRecords(intent: Intent): List<RawRecord> {
        val raw = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES) ?: return emptyList()
        return raw.filterIsInstance<android.nfc.NdefMessage>()
            .flatMap { m -> m.records.map { r -> RawRecord(r.tnf.toInt(), r.type, r.payload) } }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreation (process death, or a configuration change) replays the launch intent. It is marked consumed ONLY if
        // the previous instance actually answered it (saved below). It is NOT marked just because this is a recreation: the
        // activity can be recreated during the start, before the first onResume, and then nobody has answered the tap yet.
        // A fresh launch (cold start from a tag) is never marked here; it is handled in onResume, once the UI is on its way.
        val savedConsumed = savedInstanceState?.getBoolean(EXTRA_TAP_CONSUMED, false) ?: false
        if (savedConsumed) intent?.putExtra(EXTRA_TAP_CONSUMED, true)
        setContent {
            val settings by settingsRepository.settings.collectAsState(initial = AppSettings())
            val windowSize = calculateWindowSizeClass(this)
            // The status and navigation bar icons follow the app's own theme, not the phone's: an app on Dark over a light
            // phone would otherwise get dark icons on a dark bar and a light grey navigation bar (Q10-6).
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val appDark = when (settings.themeMode) {
                com.zeroindex.intake.data.settings.ThemeMode.SYSTEM -> systemDark
                com.zeroindex.intake.data.settings.ThemeMode.LIGHT -> false
                com.zeroindex.intake.data.settings.ThemeMode.DARK -> true
            }
            androidx.compose.runtime.LaunchedEffect(appDark) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = androidx.activity.SystemBarStyle.auto(transparent, transparent) { appDark },
                    navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                        android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF),
                        android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b),
                    ) { appDark },
                )
            }
            IntakeTheme(
                themeMode = settings.themeMode,
                themeColour = settings.themeColour,
            ) {
                CompositionLocalProvider(LocalWindowSizeClass provides windowSize) {
                    IntakeApp(messages = messages)
                    val prompt by tagTap.prompt.collectAsState()
                    prompt?.let {
                        TagTapSheet(it, tagTap::pickSlot, { confirmed -> tagTap.log(confirmed) }, tagTap::dismiss)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Carry "this launch intent was answered" across a recreation, so only an answered tap is not replayed.
        outState.putBoolean(EXTRA_TAP_CONSUMED, intent?.getBooleanExtra(EXTRA_TAP_CONSUMED, false) ?: false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Make the new intent the activity's current one, so a later onResume or recreation sees it (and its consumed
        // mark) instead of the launch intent.
        setIntent(intent)
        handleTagIntent(intent)
    }

    /**
     * Amendment §2: a tapped meal-prep tag asks first. The prompt is a sheet (TagTapSheet) that names the meal, shows
     * its calories and macros, offers the meal slots (the time of day is only the starting choice) and logs on Log, with
     * Undo. The allergen gate is unchanged: a food that now matches the profile is never logged here, and the message
     * says which. A tag whose meal is gone says so.
     *
     * Called from onResume and onNewIntent, so a cold start, a warm start and a foreground-dispatch tap all arrive
     * here. The intent is marked consumed as soon as it is taken, so no path raises the prompt twice.
     */
    private fun handleTagIntent(intent: Intent?) {
        if (intent == null) return
        val consumed = intent.getBooleanExtra(EXTRA_TAP_CONSUMED, false)
        if (!TapIntentGuard.shouldHandle(consumed)) return
        val records = ndefRecords(intent)
        val tag = tagOf(intent)
        // Decide first, then mark: a fresh intent is marked consumed only here, after it has been planned and handed on.
        val plan = TapIntentPlanner.plan(intent.action, intent.dataString, records, hasTag = tag != null, alreadyConsumed = consumed)
        intent.putExtra(EXTRA_TAP_CONSUMED, true)
        intent.getStringExtra(com.zeroindex.intake.work.CoachNotifier.EXTRA_OPEN)?.let {
            messages.requestOpen(it)
            intent.removeExtra(com.zeroindex.intake.work.CoachNotifier.EXTRA_OPEN)
        }
        when (plan) {
            TapIntentPlan.Skip -> Unit
            // The system gave no readable message (a card its NFC stack does not parse as NDEF, such as some NTAG cards):
            // read the card here, while it is still in range, instead of giving up.
            TapIntentPlan.ReadTag -> tag?.let { tagTap.readTag(it) }
            is TapIntentPlan.Route -> tagTap.onTap(plan.tap)
        }
    }

    @Suppress("DEPRECATION")
    private fun tagOf(intent: Intent): android.nfc.Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)

    private companion object {
        const val EXTRA_TAP_CONSUMED = "com.zeroindex.intake.TAP_CONSUMED"
    }
}
