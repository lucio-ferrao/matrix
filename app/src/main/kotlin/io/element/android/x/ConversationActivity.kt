/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x

import android.content.Intent
import android.os.Bundle
import androidx.activity.addCallback
import androidx.compose.runtime.Composable
import com.bumble.appyx.core.plugin.NodeReadyObserver
import io.element.android.appnav.conversation.ConversationNode
import io.element.android.libraries.architecture.appyx.DebugNavStateNodeHost
import io.element.android.x.intent.ConversationIntents

/**
 * MatriX: the window of one conversation, a task of its own among Android's recent apps (a document, in Android's
 * words: see `documentLaunchMode` in the manifest), beside the window of the room list, [MainActivity]. Opening the
 * same conversation again brings back its window, through [onNewIntent].
 */
class ConversationActivity : MainActivity() {
    // The intent the window was opened with, which says its conversation; the later ones come through onNewIntent
    private var opening: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        opening = intent
        super.onCreate(savedInstanceState)
        if (ConversationIntents.target(intent) == null) finishAndRemoveTask()
        // Back with nothing left to go back to in the conversation (the nodes come after, so they go first)
        onBackPressedDispatcher.addCallback(this) { finish() }
    }

    @Composable
    override fun RootNodeHost() {
        val target = opening?.let(ConversationIntents::target) ?: return
        DebugNavStateNodeHost(integrationPoint = appyxV1IntegrationPoint) {
            ConversationRootNode(
                buildContext = it,
                plugins = listOf(
                    object : NodeReadyObserver<ConversationRootNode> {
                        override fun init(node: ConversationRootNode) {
                            onRootNodeReady(node::handleIntent)
                            // One that came while the window was being restored
                            if (intent !== opening) node.handleIntent(intent)
                        }
                    },
                    object : ConversationNode.Callback {
                        override fun onDone() = finish()

                        override fun onReplaced() = finishAndRemoveTask()
                    },
                ),
                target = target,
                context = applicationContext,
            )
        }
    }

    /** Closing the window of a conversation (back, say) shows the room list, as back from a conversation always did. */
    override fun finish() {
        startActivity(ConversationIntents.list(this))
        finishAndRemoveTask()
    }
}
