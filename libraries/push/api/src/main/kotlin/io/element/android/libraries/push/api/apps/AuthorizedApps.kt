package io.element.android.libraries.push.api.apps

import android.graphics.drawable.Drawable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow

/**
 * MatriX: the installed apps the user let read new messages (they hold [PERMISSION] and listen for [ACTION_MESSAGE]),
 * and the rooms whose new messages each of them gets, chosen in the room's details and kept on this phone only.
 * An app is told, with [ACTION_SHARING], when a room starts or stops going to it. It may react to a message it got,
 * as the user, with the [EXTRA_REACT] that came with it, and stop all its rooms with [ACTION_STOP_SHARING].
 */
interface AuthorizedApps {
    fun installed(): List<AuthorizedApp>

    /** The packages that get the room's new messages. */
    fun sharedWith(sessionId: SessionId, roomId: RoomId): Set<String>

    fun sharedWithFlow(sessionId: SessionId, roomId: RoomId): Flow<Set<String>>

    fun setShared(sessionId: SessionId, roomId: RoomId, packageName: String, shared: Boolean)

    /** Every room stops going to the app, which asked for it: it isn't told. */
    fun stopSharing(packageName: String)

    companion object {
        const val PERMISSION = "org.ferrao.matrix.permission.READ_MESSAGES"

        /**
         * A broadcast with each new message: session, room, room_name, sender, sender_name, body, timestamp, event,
         * and [EXTRA_REACT].
         */
        const val ACTION_MESSAGE = "org.ferrao.matrix.action.MESSAGE"

        /**
         * A PendingIntent that reacts to that message, and only to it: sent with the reaction in [EXTRA_REACTION]
         * ("✓"), it goes into the room as the user's.
         */
        const val EXTRA_REACT = "react"
        const val EXTRA_REACTION = "reaction"

        /**
         * A broadcast from an app that wants no more messages, from any room: [EXTRA_APP] holds a PendingIntent the app
         * made, whose creator Android vouches for, saying which app it is.
         */
        const val ACTION_STOP_SHARING = "org.ferrao.matrix.action.STOP_SHARING"
        const val EXTRA_APP = "app"

        /** An activity of the app, started when a room starts or stops going to it: session, room, shared, rooms. */
        const val ACTION_SHARING = "org.ferrao.matrix.action.SHARING"
    }
}

data class AuthorizedApp(
    val packageName: String,
    val label: String,
    val icon: Drawable,
)
