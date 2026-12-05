package com.zeroindex.intake.domain.task

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StaleNotificationsTest {
    private fun tag(kind: TaskKind, key: String) = StaleNotifications.tag(kind, key)

    @Test
    fun `a later export clears an earlier failed export`() {
        assertThat(StaleNotifications.isStale(tag(TaskKind.BACKUP_EXPORT, "export"), TaskKind.BACKUP_EXPORT, "export")).isTrue()
    }

    @Test
    fun `an import settles the backup-read review notification`() {
        assertThat(StaleNotifications.isStale(tag(TaskKind.BACKUP_READ, "import"), TaskKind.BACKUP_APPLY, "import")).isTrue()
        assertThat(StaleNotifications.isStale(tag(TaskKind.BACKUP_APPLY, "import"), TaskKind.BACKUP_APPLY, "import")).isTrue()
    }

    @Test
    fun `starting a read does not clear an unrelated export notification`() {
        assertThat(StaleNotifications.isStale(tag(TaskKind.BACKUP_EXPORT, "export"), TaskKind.BACKUP_READ, "import")).isFalse()
    }

    @Test
    fun `per-item kinds only replace their own key`() {
        assertThat(StaleNotifications.isStale(tag(TaskKind.VIDEO_DOWNLOAD, "a"), TaskKind.VIDEO_DOWNLOAD, "a")).isTrue()
        assertThat(StaleNotifications.isStale(tag(TaskKind.VIDEO_DOWNLOAD, "a"), TaskKind.VIDEO_DOWNLOAD, "b")).isFalse()
        assertThat(StaleNotifications.isStale(null, TaskKind.BACKUP_EXPORT, "export")).isFalse()
    }
}
