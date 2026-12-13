package com.zeroindex.intake.ui.tagtap

import android.nfc.Tag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.repository.MealTemplateRepository
import com.zeroindex.intake.data.repository.TemplateLogResult
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nfc.TagTap
import com.zeroindex.intake.domain.nfc.TagTapRouter
import com.zeroindex.intake.domain.nfc.TapPrompt
import com.zeroindex.intake.domain.nfc.TapPromptHolder
import com.zeroindex.intake.domain.nfc.TapPromptRules
import com.zeroindex.intake.domain.plan.PlannedMealSlot
import com.zeroindex.intake.domain.template.TemplateLogMessage
import com.zeroindex.intake.nfc.NfcTagWriter
import com.zeroindex.intake.nfc.TagReadResult
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the tag-tap prompt. A tap handed in by the Activity (cold start, warm start, or foreground dispatch) is kept here,
 * not in the Activity, so it is still waiting when the UI is composed and survives rotation. The sheet appears at once,
 * looking up, and fills in when the meal is read; the database can take a moment to open on a cold start.
 */
@HiltViewModel
class TagTapViewModel @Inject constructor(
    private val templates: MealTemplateRepository,
    private val messages: AppMessages,
) : ViewModel() {
    private val holder = TapPromptHolder()
    val prompt: StateFlow<TapPrompt?> = holder.prompt

    /** Applies what the router decided for a tapped tag or deep link. */
    fun onTap(tap: TagTap) {
        when (tap) {
            TagTap.Ignore -> Unit
            is TagTap.NotOurs -> messages.post(AppMessage(tap.message))
            TagTap.BrokenIntakeLink -> holder.show(TapPrompt.Broken(TapPromptRules.BROKEN_MESSAGE))
            is TagTap.LogTemplate -> {
                val id = tap.templateId
                // A tap for the meal already loading or on screen does nothing; another meal replaces the sheet.
                if (!holder.tapped(id)) return
                viewModelScope.launch { holder.resolve(id, lookup(id)) }
            }
        }
    }

    /** Looks the meal up as it checks now: the meal, "gone", or "could not open". Never throws. */
    private suspend fun lookup(id: String): TapPrompt {
        val source = try {
            templates.promptSource(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return TapPrompt.Broken(TapPromptRules.UNREADABLE_MESSAGE)
        }
        return if (source == null) TapPrompt.Broken(TapPromptRules.GONE_MESSAGE)
        else TapPromptRules.build(id, source, PlannedMealSlot.forTime(LocalTime.now()))
    }

    /** A tag the system did not parse as NDEF: read the card here, then route what it holds. */
    fun readTag(tag: Tag) {
        viewModelScope.launch {
            when (val read = withContext(Dispatchers.IO) { NfcTagWriter.read(tag) }) {
                is TagReadResult.Read -> onTap(TagTapRouter.routeContent(read.content))
                // The app opened and the card could not be read (it moved away): say so in the sheet, unless a meal
                // is already on screen from an earlier read.
                is TagReadResult.Unreadable -> holder.showUnlessMeal(TapPrompt.Broken(TapPromptRules.TAG_MOVED_MESSAGE))
            }
        }
    }

    fun pickSlot(slot: MealSlot) = holder.pickSlot(slot)

    fun dismiss() = holder.dismiss()

    /**
     * Log was pressed ([confirmed]: the person chose "Log anyway" after reading the warning banner). The first press logs;
     * a second while it runs does nothing. The sheet stays up until the result: logged closes it, a refusal is shown in it.
     */
    fun log(confirmed: Boolean = false) {
        val shown = holder.beginLog() ?: return
        viewModelScope.launch {
            // Runs to the end even if the screen goes away: a log the person asked for must not be half done.
            withContext(NonCancellable) { logNow(shown, confirmed) }
        }
    }

    private suspend fun logNow(shown: TapPrompt.Meal, confirmedByPerson: Boolean) {
        val id = shown.templateId
        // Check again as the profile is now. A confirmation covers only the conflicts the person saw on the banner.
        val fresh = lookup(id)
        if (fresh !is TapPrompt.Meal) {
            holder.dismiss()
            if (fresh is TapPrompt.Broken) messages.post(AppMessage(fresh.message))
            return
        }
        val needsConfirm = fresh.hasConflict
        if (needsConfirm && !(confirmedByPerson && TapPromptRules.confirmationCovers(shown.conflicts, fresh.conflicts))) {
            holder.refused(id, fresh, TapPromptRules.CHANGED_MESSAGE)
            return
        }
        val override = needsConfirm && confirmedByPerson
        when (val result = templates.log(id, shown.slot, allergenOverride = override, noteDespite = override)) {
            is TemplateLogResult.Logged -> {
                holder.dismiss()
                messages.post(
                    AppMessage(
                        text = TemplateLogMessage.logged(result.template.name, result.slot, result.allergenNote),
                        actionLabel = "Undo",
                        onAction = { templates.undo(result.logs, result.hydrationOnlyIds) },
                    ),
                )
            }
            // Refused between the check and the log (the profile changed in that instant): show why in the sheet.
            is TemplateLogResult.Blocked, is TemplateLogResult.NeedsReview -> {
                val again = lookup(id)
                if (again is TapPrompt.Meal) holder.refused(id, again, TapPromptRules.CHANGED_MESSAGE)
                else holder.dismiss()
            }
            TemplateLogResult.NotFound -> {
                holder.dismiss()
                messages.post(AppMessage(TapPromptRules.GONE_MESSAGE))
            }
        }
    }
}
