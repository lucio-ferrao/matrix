/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:Suppress("SameParameterValue")

package io.element.android.x.intent

import android.content.Context
import android.content.Intent
import com.google.common.truth.Truth.assertThat
import io.element.android.appnav.conversation.ConversationTarget
import io.element.android.appnav.room.RoomNavigationTarget
import io.element.android.libraries.deeplink.api.DeepLinkCreator
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.asEventId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.x.ConversationActivity
import io.element.android.x.MainActivity
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class DefaultIntentProviderTest : RobolectricTest() {
    @Test
    fun `test getViewRoomIntent with data`() {
        val deepLinkCreator = lambdaRecorder<SessionId, RoomId?, ThreadId?, EventId?, String> { _, _, _, _ -> "deepLinkCreatorResult" }
        val sut = createDefaultIntentProvider(
            deepLinkCreator = { sessionId, roomId, threadId, eventId -> deepLinkCreator.invoke(sessionId, roomId, threadId, eventId) },
        )
        val result = sut.getViewRoomIntent(
            sessionId = A_SESSION_ID,
            roomId = null,
            threadId = null,
            eventId = null,
        )
        assertThat(result.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(result.component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(result.data.toString()).isEqualTo("deepLinkCreatorResult")
        deepLinkCreator.assertions().isCalledOnce().with(
            value(A_SESSION_ID),
            value(null),
            value(null),
            value(null),
        )
    }

    @Test
    fun `a room opens in its own window, at the thread and the event`() {
        val sut = createDefaultIntentProvider()
        val result = sut.getViewRoomIntent(
            sessionId = A_SESSION_ID,
            roomId = A_ROOM_ID,
            threadId = A_THREAD_ID,
            eventId = AN_EVENT_ID,
        )
        assertThat(result.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(result.component?.className).isEqualTo(ConversationActivity::class.java.name)
        assertThat(ConversationIntents.target(result)).isEqualTo(
            ConversationTarget(
                sessionId = A_SESSION_ID,
                roomIdOrAlias = A_ROOM_ID.toRoomIdOrAlias(),
                initialElement = RoomNavigationTarget.Root(eventId = A_THREAD_ID.asEventId()),
                threadId = A_THREAD_ID,
                threadEventId = AN_EVENT_ID,
            )
        )
    }

    @Test
    fun `the window of a room is the same whatever the event, and another room has another window`() {
        val sut = createDefaultIntentProvider()
        val room = sut.getViewRoomIntent(sessionId = A_SESSION_ID, roomId = A_ROOM_ID, threadId = null, eventId = null)
        val event = sut.getViewRoomIntent(sessionId = A_SESSION_ID, roomId = A_ROOM_ID, threadId = A_THREAD_ID, eventId = AN_EVENT_ID)
        val otherRoom = sut.getViewRoomIntent(sessionId = A_SESSION_ID, roomId = A_ROOM_ID_2, threadId = null, eventId = null)
        assertThat(event.data).isEqualTo(room.data)
        assertThat(otherRoom.data).isNotEqualTo(room.data)
    }

    private fun createDefaultIntentProvider(
        deepLinkCreator: DeepLinkCreator = DeepLinkCreator { _, _, _, _ -> "" },
    ): DefaultIntentProvider {
        return DefaultIntentProvider(
            context = RuntimeEnvironment.getApplication() as Context,
            deepLinkCreator = deepLinkCreator,
        )
    }
}
