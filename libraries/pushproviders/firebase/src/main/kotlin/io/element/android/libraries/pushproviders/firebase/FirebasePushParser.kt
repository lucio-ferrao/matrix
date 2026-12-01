/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.firebase

import dev.zacsweers.metro.Inject
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.api.PushUnreadCount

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

    /** A push without an event, only with the number of unread messages, sent at [sentAt]; null for any other push. */
    fun parseUnreadCount(message: Map<String, String?>, sentAt: Long): PushUnreadCount? {
        if (!message["event_id"].isNullOrEmpty()) return null
        val unread = message["unread"]?.toIntOrNull() ?: return null
        val clientSecret = message["cs"] ?: return null
        return PushUnreadCount(unread = unread, clientSecret = clientSecret, sentAt = sentAt)
    }
}
