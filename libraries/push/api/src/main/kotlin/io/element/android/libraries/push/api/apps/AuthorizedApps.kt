package io.element.android.libraries.push.api.apps

import android.graphics.drawable.Drawable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow

/**
 * MatriX: the installed apps the user let read new messages (they hold [PERMISSION] and listen for [ACTION_MESSAGE]),
 * and the rooms whose new messages each of them gets, chosen in the room's details and kept on this phone only.
 * An app is told, with [ACTION_SHARING], when a room starts or stops going to it.
 */
interface AuthorizedApps {
    fun installed(): List<AuthorizedApp>

    /** The packages that get the room's new messages. */
    fun sharedWith(sessionId: SessionId, roomId: RoomId): Set<String>

    fun sharedWithFlow(sessionId: SessionId, roomId: RoomId): Flow<Set<String>>

    fun setShared(sessionId: SessionId, roomId: RoomId, packageName: String, shared: Boolean)

    companion object {
        const val PERMISSION = "org.ferrao.matrix.permission.READ_MESSAGES"

        /** A broadcast with each new message: session, room, room_name, sender, sender_name, body, timestamp, event. */
        const val ACTION_MESSAGE = "org.ferrao.matrix.action.MESSAGE"

        /** An activity of the app, started when a room starts or stops going to it: session, room, shared, rooms. */
        const val ACTION_SHARING = "org.ferrao.matrix.action.SHARING"
    }
}

data class AuthorizedApp(
    val packageName: String,
    val label: String,
    val icon: Drawable,
)
