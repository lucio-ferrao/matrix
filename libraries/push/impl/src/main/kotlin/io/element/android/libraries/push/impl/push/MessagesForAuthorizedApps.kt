package io.element.android.libraries.push.impl.push

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.zacsweers.metro.Inject
import io.element.android.libraries.androidutils.uri.createIgnoredUri
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.push.api.apps.AuthorizedApps
import io.element.android.libraries.push.impl.notifications.NotificationActionIds
import io.element.android.libraries.push.impl.notifications.NotificationBroadcastReceiver
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent

/**
 * MatriX: each new message that arrives by push, from someone else, goes to the authorized apps the user shared its
 * room with, before the notifications decide whether to show it: also for the room open on the screen. Edits, the
 * user's own messages and the other rooms stay here. With it goes the means to react to it, and to nothing else.
 */
@Inject
class MessagesForAuthorizedApps(
    @ApplicationContext private val context: Context,
    private val authorizedApps: AuthorizedApps,
    private val actionIds: NotificationActionIds,
) {
    fun deliver(events: List<NotifiableEvent>) {
        val messages = events.filterIsInstance<NotifiableMessageEvent>()
            .filter { !it.outGoingMessage && it.editedEventId == null && it.senderId.value != it.sessionId.value }
        for (message in messages) {
            val apps = authorizedApps.sharedWith(message.sessionId, message.roomId)
            if (apps.isEmpty()) continue
            val react = reactPendingIntent(message)
            for (app in apps) {
                val intent = Intent(AuthorizedApps.ACTION_MESSAGE)
                    .setPackage(app)
                    .putExtra("session", message.sessionId.value)
                    .putExtra("room", message.roomId.value)
                    .putExtra("room_name", message.roomName)
                    .putExtra("sender", message.senderId.value)
                    .putExtra("sender_name", message.senderDisambiguatedDisplayName)
                    .putExtra("body", message.body)
                    .putExtra("timestamp", message.timestamp)
                    .putExtra("event", message.eventId.value)
                    .putExtra(AuthorizedApps.EXTRA_REACT, react)
                context.sendBroadcast(intent, AuthorizedApps.PERMISSION)
            }
        }
    }

    /**
     * Mutable only for the reaction: the extras already set (session, room, message) win over the app's, and the
     * receiver is fixed. The address tells one message's apart from another's.
     */
    private fun reactPendingIntent(message: NotifiableMessageEvent): PendingIntent {
        val intent = Intent(context, NotificationBroadcastReceiver::class.java)
            .setAction(actionIds.react)
            .setData(createIgnoredUri("react/${message.sessionId}/${message.roomId}/${message.eventId}"))
            .putExtra(NotificationBroadcastReceiver.KEY_SESSION_ID, message.sessionId.value)
            .putExtra(NotificationBroadcastReceiver.KEY_ROOM_ID, message.roomId.value)
            .putExtra(NotificationBroadcastReceiver.KEY_EVENT_ID, message.eventId.value)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    }
}
