package com.zeroindex.intake.ui

import androidx.compose.ui.unit.dp
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/** Space a list keeps below its last row while a snackbar is up, so the row can be scrolled clear of it. */
val SnackbarClearance = 80.dp

/** A snackbar raised from outside any one screen, with an optional action. */
data class AppMessage(
    val text: String,
    val actionLabel: String? = null,
    /** "Logged X to Lunch" with Undo. Left out while Log food shows its own "Added" bar with Undo for the same thing. */
    val logConfirmation: Boolean = false,
    val onAction: (suspend () -> Unit)? = null,
)

/**
 * Messages from things that happen outside the screen the user is on - an
 * NFC tag tapped with the app closed, a background job finishing, a meal
 * template logged from a sheet. The app shell shows them as snackbars, one
 * after another.
 *
 * A queue, not a replayed shared flow: every posted message is kept until the
 * shell takes it, in order, so a message posted while another snackbar is on
 * screen (or before the shell is collecting) is not dropped.
 */
@Singleton
class AppMessages(private val actionScope: CoroutineScope) {
    @Inject constructor() : this(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val queue = Channel<AppMessage>(Channel.UNLIMITED)
    val events: Flow<AppMessage> = queue.receiveAsFlow()

    fun post(message: AppMessage) {
        if (message.logConfirmation && mealBarShown.value) return
        queue.trySend(message)
    }

    /** True while a snackbar is on screen (set by the app shell): lists keep room to scroll their last row above it. */
    val snackbarVisible = MutableStateFlow(false)

    private val snackbarTapGuard = com.zeroindex.intake.domain.log.SnackbarTapGuard(SNACKBAR_TAP_GUARD_MS)

    /** Called by the app shell when a snackbar appears or goes. */
    fun snackbarChanged(visible: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (visible) synchronized(snackbarTapGuard) { snackbarTapGuard.shown(nowMs) }
        snackbarVisible.value = visible
    }

    /** False for a moment after a snackbar appears, so a late or mis-aimed Undo tap cannot land on a log button. */
    fun logTapAllowed(nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(snackbarTapGuard) { snackbarTapGuard.accept(nowMs) }

    /** True while Log food shows its meal bar, which confirms every add itself (with Undo), so the snackbar stays quiet. */
    val mealBarShown = MutableStateFlow(false)

    /**
     * Runs a message's action (an Undo) in the application's own scope, never in the scope of the screen that posted the
     * message or of the snackbar collector: those are cancelled when the screen leaves, the activity is recreated or the
     * shell recomposes, and an Undo cancelled that way silently does nothing (QA Q6-2). The action also runs to the end
     * once started. Returns the job, or null when the message has no action.
     */
    fun perform(message: AppMessage): Job? {
        val action = message.onAction ?: return null
        return actionScope.launch {
            withContext(NonCancellable) {
                try {
                    action()
                } catch (e: Exception) {
                    runCatching { android.util.Log.w("AppMessages", "Action for \"${message.actionLabel}\" failed", e) }
                }
            }
        }
    }

    /** A screen to open, asked for from outside (a notification tap). Consumed by the app shell. */
    private val _openRequest = MutableStateFlow<String?>(null)
    val openRequest: StateFlow<String?> = _openRequest

    fun requestOpen(name: String) {
        _openRequest.value = name
    }

    companion object {
        const val SNACKBAR_TAP_GUARD_MS = 600L
    }

    fun openConsumed() {
        _openRequest.value = null
    }

    /** A finished menu import to open for review (the "done" notification's tap): the source id. Consumed by the menu screen. */
    private val _reviewRequest = MutableStateFlow<String?>(null)
    val reviewRequest: StateFlow<String?> = _reviewRequest

    fun requestReview(sourceId: String) {
        _reviewRequest.value = sourceId
    }

    fun reviewConsumed() {
        _reviewRequest.value = null
    }
}
