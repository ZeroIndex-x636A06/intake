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
                holder.show(TapPrompt.Loading(id))
                viewModelScope.launch {
                    val source = runCatching { templates.promptSource(id) }.getOrNull()
                    holder.resolve(
                        id,
                        if (source == null) TapPrompt.Broken(TapPromptRules.GONE_MESSAGE)
                        else TapPromptRules.build(id, source, PlannedMealSlot.forTime(LocalTime.now())),
                    )
                }
            }
        }
    }

    /** A tag the system did not parse as NDEF: read the card here, then route what it holds. */
    fun readTag(tag: Tag) {
        viewModelScope.launch {
            when (val read = withContext(Dispatchers.IO) { NfcTagWriter.read(tag) }) {
                is TagReadResult.Read -> onTap(TagTapRouter.routeContent(read.content))
                is TagReadResult.Unreadable -> messages.post(AppMessage(TagTapRouter.FOREIGN_MESSAGE))
            }
        }
    }

    fun pickSlot(slot: MealSlot) = holder.pickSlot(slot)

    fun dismiss() = holder.dismiss()

    fun log(prompt: TapPrompt.Meal) {
        holder.dismiss()
        viewModelScope.launch {
            // Runs to the end even if the screen goes away: a log the person asked for must not be half done.
            withContext(NonCancellable) { logNow(prompt.templateId, prompt.slot) }
        }
    }

    private suspend fun logNow(id: String, slot: MealSlot) {
        when (val result = templates.log(id, slot)) {
            is TemplateLogResult.Logged -> messages.post(
                AppMessage(
                    text = TemplateLogMessage.logged(result.template.name, result.slot, result.allergenNote),
                    actionLabel = "Undo",
                    onAction = { templates.undo(result.logs) },
                ),
            )
            is TemplateLogResult.Blocked -> messages.post(
                AppMessage("Not logged: ${result.foods.joinToString()} now matches your allergen profile"),
            )
            is TemplateLogResult.NeedsReview -> messages.post(
                AppMessage("Not logged: ${result.foods.joinToString()} may contain something you avoid. Open Meal templates to review and log it."),
            )
            TemplateLogResult.NotFound -> messages.post(AppMessage(TapPromptRules.GONE_MESSAGE))
        }
    }
}
