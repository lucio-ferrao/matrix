/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.PushRoomRead

@Inject
class FirebasePushParser {
    fun parse(message: Map<String, String?>): PushData? {
        val pushDataFirebase = PushDataFirebase(
            eventId = message["event_id"],
            roomId = message["room_id"],
            unread = message["unread"]?.toIntOrNull(),
            clientSecret = message["cs"],
        )
        return pushDataFirebase.toPushData()
    }

    /**
     * A push saying a room was read on another client, by its type; null for any other push. The time read up to is in
     * its content, which the gateway flattens into "content_read_up_to"; without it, when the push was sent, [sentAt].
     */
    fun parseRoomRead(message: Map<String, String?>, sentAt: Long): PushRoomRead? {
        if (message["type"] != PushRoomRead.TYPE) return null
        val roomId = message["room_id"]?.let(::RoomId) ?: return null
        val clientSecret = message["cs"] ?: return null
        val readUpTo = message["content_read_up_to"]?.toLongOrNull() ?: sentAt
        return PushRoomRead(roomId = roomId, clientSecret = clientSecret, readUpTo = readUpTo)
    }
}
