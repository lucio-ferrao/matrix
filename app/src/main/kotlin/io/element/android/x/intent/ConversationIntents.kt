/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x.intent

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import io.element.android.appnav.conversation.ConversationTarget
import io.element.android.appnav.room.RoomNavigationTarget
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.asEventId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.x.ConversationActivity
import io.element.android.x.MainActivity

/**
 * MatriX: the intents of the windows. A conversation window is known by its uri, the session and the room, so that
 * Android brings back the same window for the same conversation; where to go in it rides in the extras.
 */
object ConversationIntents {
    private const val SCHEME = "matrix-conversation"
    private const val EXTRA_TARGET = "conversation_target"
    private const val EXTRA_THREAD_ID = "conversation_thread_id"
    private const val EXTRA_EVENT_ID = "conversation_event_id"

    /** Opened from the app: all of [target]. */
    fun conversation(context: Context, target: ConversationTarget): Intent {
        val intent = window(context, target.sessionId, target.roomIdOrAlias).putExtra(EXTRA_TARGET, target)
        if (target.media.isNotEmpty()) {
            // The media shared reach the window with the permission to read them
            intent.clipData = ClipData.newRawUri(null, target.media.first()).apply {
                target.media.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return intent
    }

    /** Opened from a notification or a shortcut: plain strings, which outlive the app. */
    fun conversation(context: Context, sessionId: SessionId, roomId: RoomId, threadId: ThreadId?, eventId: EventId?): Intent {
        val intent = window(context, sessionId, roomId.toRoomIdOrAlias())
        threadId?.let { intent.putExtra(EXTRA_THREAD_ID, it.value) }
        eventId?.let { intent.putExtra(EXTRA_EVENT_ID, it.value) }
        return intent
    }

    /** The window of the room list, as the launcher opens it. */
    fun list(context: Context): Intent {
        return Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** The conversation an intent of [conversation] opens, or null for any other intent. */
    fun target(intent: Intent): ConversationTarget? {
        IntentCompat.getParcelableExtra(intent, EXTRA_TARGET, ConversationTarget::class.java)?.let { return it }
        val segments = intent.data?.takeIf { it.scheme == SCHEME }?.pathSegments ?: return null
        return runCatching {
            val threadId = intent.getStringExtra(EXTRA_THREAD_ID)?.let(::ThreadId)
            val eventId = intent.getStringExtra(EXTRA_EVENT_ID)?.let(::EventId)
            ConversationTarget(
                sessionId = SessionId(segments[0]),
                roomIdOrAlias = RoomIdOrAlias.from(segments[1]) ?: return null,
                // A thread shows on top of its root, in the main timeline
                initialElement = RoomNavigationTarget.Root(eventId = threadId?.asEventId() ?: eventId),
                threadId = threadId,
                threadEventId = eventId,
            )
        }.getOrNull()
    }

    private fun window(context: Context, sessionId: SessionId, roomIdOrAlias: RoomIdOrAlias): Intent {
        return Intent(context, ConversationActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.Builder().scheme(SCHEME).appendPath(sessionId.value).appendPath(roomIdOrAlias.identifier).build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
