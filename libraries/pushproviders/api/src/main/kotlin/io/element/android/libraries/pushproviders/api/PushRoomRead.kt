package io.element.android.libraries.pushproviders.api

import io.element.android.libraries.matrix.api.core.RoomId

/**
 * A push from another client of the account saying a room was read there: the notifications of its messages until then
 * are stale. It comes through the same push gateway as the others, as a push of an event of the room with the type [TYPE].
 *
 * @property roomId the room read.
 * @property clientSecret data used when the pusher was configured, to be able to determine the session.
 * @property readUpTo the time of the last message read, in milliseconds since the epoch.
 */
data class PushRoomRead(
    val roomId: RoomId,
    val clientSecret: String,
    val readUpTo: Long,
) {
    companion object {
        const val TYPE = "org.ferrao.matrix.read"
    }
}
