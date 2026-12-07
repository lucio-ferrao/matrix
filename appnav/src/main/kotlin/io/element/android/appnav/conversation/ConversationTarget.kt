/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.conversation

import android.net.Uri
import android.os.Parcelable
import im.vector.app.features.analytics.plan.JoinedRoom as JoinedRoomAnalyticsEvent
import io.element.android.appnav.room.RoomNavigationTarget
import io.element.android.features.roomdirectory.api.RoomDescription
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import kotlinx.parcelize.Parcelize

/**
 * MatriX: a conversation to show in a window of its own, and where in it: an event, its details or its notification
 * settings ([initialElement]), a thread ([threadId], at [threadEventId]), or the [media] shared to it, to preview
 * before sending ([mediaTypes] are their mime types, in the same order).
 */
@Parcelize
data class ConversationTarget(
    val sessionId: SessionId,
    val roomIdOrAlias: RoomIdOrAlias,
    val serverNames: List<String> = emptyList(),
    val trigger: JoinedRoomAnalyticsEvent.Trigger? = null,
    val roomDescription: RoomDescription? = null,
    val initialElement: RoomNavigationTarget = RoomNavigationTarget.Root(),
    val threadId: ThreadId? = null,
    val threadEventId: EventId? = null,
    val media: List<Uri> = emptyList(),
    val mediaTypes: List<String> = emptyList(),
) : Parcelable
