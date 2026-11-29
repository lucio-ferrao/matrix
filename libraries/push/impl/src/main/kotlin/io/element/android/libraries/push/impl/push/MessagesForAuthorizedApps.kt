package io.element.android.libraries.push.impl.push

import android.content.Context
import android.content.Intent
import dev.zacsweers.metro.Inject
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.push.api.apps.AuthorizedApps
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent

/**
 * MatriX: each new message that arrives by push, from someone else, goes to the authorized apps the user shared its
 * room with, before the notifications decide whether to show it: also for the room open on the screen. Edits, the
 * user's own messages and the other rooms stay here.
 */
@Inject
class MessagesForAuthorizedApps(
    @ApplicationContext private val context: Context,
    private val authorizedApps: AuthorizedApps,
) {
    fun deliver(events: List<NotifiableEvent>) {
        val messages = events.filterIsInstance<NotifiableMessageEvent>()
            .filter { !it.outGoingMessage && it.editedEventId == null && it.senderId.value != it.sessionId.value }
        for (message in messages) {
            for (app in authorizedApps.sharedWith(message.sessionId, message.roomId)) {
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
                context.sendBroadcast(intent, AuthorizedApps.PERMISSION)
            }
        }
    }
}
