package io.element.android.libraries.push.impl.push

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.push.impl.notifications.DefaultNotificationDrawerManager
import io.element.android.services.appnavstate.api.AppForegroundStateService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Messages read elsewhere, for instance on another device: the homeserver then pushes the new number of unread messages alone,
 * [unread], sent at [sentAt].
 */
fun interface ReadElsewhereCleaner {
    suspend operator fun invoke(sessionId: SessionId, unread: Int, sentAt: Long)
}

/**
 * With nothing unread left, every message notification posted before goes at once. Otherwise a short sync of the rooms with a
 * notification tells which of them were read, and their notifications go.
 */
@ContributesBinding(AppScope::class)
class DefaultReadElsewhereCleaner(
    private val drawerManager: DefaultNotificationDrawerManager,
    private val matrixClientProvider: MatrixClientProvider,
    private val appForegroundStateService: AppForegroundStateService,
    private val opportunisticSyncTracker: OpportunisticSyncTracker,
) : ReadElsewhereCleaner {
    override suspend fun invoke(sessionId: SessionId, unread: Int, sentAt: Long) {
        if (unread == 0) {
            drawerManager.clearMessagesPostedBefore(sessionId, sentAt)
            return
        }
        // In the foreground the sync is running already, and the notifications of the read rooms go with it
        if (appForegroundStateService.isInForeground.value) return
        val roomIds = drawerManager.notifiedRoomIds(sessionId)
        if (roomIds.isEmpty()) return
        // Each read is worth a sync, however recent the last one: it's the only way to know what was read
        opportunisticSyncTracker.syncIfAllowed(sessionId, minInterval = Duration.ZERO) { syncRooms(sessionId, roomIds) }
        drawerManager.clearReadRooms(sessionId)
    }

    /** Syncs the rooms until one of them changes, as when the read receipt comes, for [SYNC_TIMEOUT] at most. */
    private suspend fun syncRooms(sessionId: SessionId, roomIds: List<RoomId>): Boolean = withTimeoutOrNull(SYNC_TIMEOUT) {
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return@withTimeoutOrNull false
        val summaries = client.roomListService.allRooms.summaries
        val before = summaries.first { it.isNotEmpty() }.of(roomIds)
        client.roomListService.subscribeToVisibleRooms(roomIds)
        summaries.first { it.of(roomIds) != before }
        true
    } ?: false

    private fun List<RoomSummary>.of(roomIds: List<RoomId>) = filter { it.roomId in roomIds }

    private companion object {
        val SYNC_TIMEOUT = 8.seconds
    }
}
