/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

sealed interface RoomDetailsEvent {
    data class LeaveRoom(val needsConfirmation: Boolean) : RoomDetailsEvent
    data object MuteNotification : RoomDetailsEvent
    data object UnmuteNotification : RoomDetailsEvent
    data class CopyToClipboard(val text: String) : RoomDetailsEvent
    data object CopyRoomId : RoomDetailsEvent
    data class SetFavorite(val isFavorite: Boolean) : RoomDetailsEvent
    data object MarkAsRead : RoomDetailsEvent
    data object MarkAsUnread : RoomDetailsEvent

    /** MatriX: gives a private name to the other person of a room of two, or removes it when blank. */
    data class SetContactNickname(val nickname: String) : RoomDetailsEvent

    /** MatriX: whether the room's new messages go to an app the user authorized to read them. */
    data class SetSharedWithApp(val packageName: String, val shared: Boolean) : RoomDetailsEvent
}
