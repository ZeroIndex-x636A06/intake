package com.zeroindex.intake.domain.nfc

/** What a tapped tag, or an Intake deep link, should do. */
sealed interface TagTap {
    /** One of our tags: offer to log this meal template. */
    data class LogTemplate(val templateId: String) : TagTap

    /** An intake:// link whose id is not one of ours. */
    data object BrokenIntakeLink : TagTap

    /** A tag (or link) that is not an Intake meal tag. Nothing is logged; [message] says so briefly. */
    data class NotOurs(val message: String) : TagTap

    /** Not a tag or link intent at all (launcher start, notification tap). */
    data object Ignore : TagTap
}

/**
 * Pure routing for an intent that may carry a tapped tag. The Android adapter in MainActivity passes the action,
 * the intent's data string, and the NDEF records from the tag's message when the system attached them. The
 * data string wins when present (it is what the manifest filter matched); otherwise the records decide, so a tag
 * delivered by foreground dispatch as a plain tag intent still reaches the log prompt.
 */
object TagTapRouter {
    const val ACTION_NDEF = "android.nfc.action.NDEF_DISCOVERED"
    const val ACTION_TECH = "android.nfc.action.TECH_DISCOVERED"
    const val ACTION_TAG = "android.nfc.action.TAG_DISCOVERED"
    const val ACTION_VIEW = "android.intent.action.VIEW"

    const val BLANK_MESSAGE = "That tag has no Intake meal on it. Write it from Nutrition, Meal templates."
    const val FOREIGN_MESSAGE = "That isn't an Intake meal tag, so nothing was logged."

    fun route(action: String?, dataString: String?, records: List<RawRecord>): TagTap {
        val isTagAction = action == ACTION_NDEF || action == ACTION_TECH || action == ACTION_TAG
        if (!isTagAction && action != ACTION_VIEW) return TagTap.Ignore
        if (dataString != null) {
            if (!dataString.startsWith("${TemplateLink.SCHEME}://", ignoreCase = true)) {
                // A plain link from another app is none of our business; a tag carrying one is a foreign tag.
                return if (isTagAction) TagTap.NotOurs(FOREIGN_MESSAGE) else TagTap.Ignore
            }
            if (!dataString.startsWith("${TemplateLink.SCHEME}://${TemplateLink.HOST}", ignoreCase = true)) {
                return TagTap.NotOurs(FOREIGN_MESSAGE)
            }
            return TemplateLink.parse(dataString)?.let { TagTap.LogTemplate(it) } ?: TagTap.BrokenIntakeLink
        }
        if (!isTagAction) return TagTap.Ignore
        return routeContent(TagContents.classify(records))
    }

    /** Routes what a tag was found to hold (read from the tag itself, or classified from its records). */
    fun routeContent(c: TagContent): TagTap =
        when (c) {
            TagContent.EmptyTag -> TagTap.NotOurs(BLANK_MESSAGE)
            is TagContent.IntakeLink -> TagTap.LogTemplate(c.templateId)
            TagContent.IntakeUnknown -> TagTap.BrokenIntakeLink
            else -> TagTap.NotOurs(FOREIGN_MESSAGE)
        }
}
