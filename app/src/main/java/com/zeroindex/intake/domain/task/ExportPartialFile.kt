package com.zeroindex.intake.domain.task

/** What to do with the file the person's export was being written into when the export did not complete. */
enum class PartialFileAction { DELETE, EMPTY }

/** How an export that did not complete ended. */
enum class ExportEnd { CANCELLED, FAILED, INTERRUPTED }

/**
 * The rule that keeps Retry working without leaving a stray 0-byte file behind. Deleting the picked document would make
 * Retry write into a document that no longer exists, so while a Retry is still on offer the file is only emptied. It is
 * deleted as soon as nothing can use it: the person cancelled, dismissed the failure, or Retry is not possible
 * (a passphrase export cannot be repeated, the passphrase is gone).
 */
object ExportPartialFile {
    fun afterEnd(end: ExportEnd, retryOffered: Boolean): PartialFileAction = when (end) {
        ExportEnd.CANCELLED -> PartialFileAction.DELETE
        ExportEnd.FAILED, ExportEnd.INTERRUPTED -> if (retryOffered) PartialFileAction.EMPTY else PartialFileAction.DELETE
    }

    /** The person dismissed the failure instead of retrying. */
    fun onDismiss(): PartialFileAction = PartialFileAction.DELETE

    /** An export can be retried into the same file only when it needs no passphrase. */
    fun retryOffered(withPassphrase: Boolean): Boolean = !withPassphrase
}
