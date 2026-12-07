/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x.intent

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.appnav.conversation.ConversationTarget
import io.element.android.appnav.conversation.ConversationWindows
import io.element.android.libraries.di.annotations.ApplicationContext

@ContributesBinding(AppScope::class)
class DefaultConversationWindows(
    @ApplicationContext private val context: Context,
) : ConversationWindows {
    override fun open(target: ConversationTarget) {
        context.startActivity(ConversationIntents.conversation(context, target))
    }

    override fun openList() {
        context.startActivity(ConversationIntents.list(context))
    }
}
