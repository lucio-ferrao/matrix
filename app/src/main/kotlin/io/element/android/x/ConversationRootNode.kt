/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x

import android.content.Context
import android.content.Intent
import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.bumble.appyx.core.composable.Children
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.navigation.model.permanent.PermanentNavModel
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.node.ParentNode
import com.bumble.appyx.core.plugin.Plugin
import io.element.android.appnav.conversation.ConversationFlowNode
import io.element.android.appnav.conversation.ConversationNode
import io.element.android.appnav.conversation.ConversationTarget
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.architecture.waitForChildAttached
import io.element.android.libraries.di.DependencyInjectionGraphOwner
import io.element.android.x.intent.ConversationIntents
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize

/** MatriX: the root of the window of a conversation, as [MainNode] is of the window of the room list. */
class ConversationRootNode(
    buildContext: BuildContext,
    plugins: List<Plugin>,
    private val target: ConversationTarget,
    context: Context,
) : ParentNode<ConversationRootNode.RootNavTarget>(
    navModel = PermanentNavModel(
        navTargets = setOf(RootNavTarget),
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
),
    DependencyInjectionGraphOwner {
    override val graph = (context as DependencyInjectionGraphOwner).graph
    private val callback: ConversationNode.Callback = callback()

    override fun resolve(navTarget: RootNavTarget, buildContext: BuildContext): Node {
        return createNode<ConversationFlowNode>(buildContext, plugins = listOf(ConversationFlowNode.Inputs(target), callback))
    }

    @Composable
    override fun View(modifier: Modifier) {
        Children(navModel = navModel)
    }

    /** The window opened again, for its conversation (Android brings back the window of the same conversation only). */
    fun handleIntent(intent: Intent) {
        val target = ConversationIntents.target(intent) ?: return
        lifecycleScope.launch {
            waitForChildAttached<ConversationFlowNode>().show(target)
        }
    }

    @Parcelize
    object RootNavTarget : Parcelable
}
