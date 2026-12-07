/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.conversation

/**
 * MatriX: each conversation has a window of its own, a task in Android's recent apps, beside the window of the room
 * list; switching between conversations is switching between windows.
 */
interface ConversationWindows {
    /** Brings the window of the conversation of [target] to the front, at [target], opening it when there is none. */
    fun open(target: ConversationTarget)

    /** Brings the window of the room list to the front. */
    fun openList()
}
