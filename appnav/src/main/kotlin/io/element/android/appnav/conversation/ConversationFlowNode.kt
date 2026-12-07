/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.conversation

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.operation.newRoot
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.appnav.session.MatrixSessionCache
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.architecture.waitForChildAttached
import io.element.android.libraries.ui.common.nodes.EmptyState
import io.element.android.libraries.ui.common.nodes.emptyNode
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

/**
 * MatriX: the root of the window of a conversation. The session is restored first (the window may be the first thing
 * the app shows, from a notification), then the conversation shows in it; without a session the window closes.
 */
@ContributesNode(AppScope::class)
@AssistedInject
class ConversationFlowNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val matrixSessionCache: MatrixSessionCache,
) : BaseFlowNode<ConversationFlowNode.NavTarget>(
    // Not restored: once the process is gone, the session has to be restored again before the conversation shows
    backstack = BackStack(
        initialElement = NavTarget.Loading,
        savedStateMap = null,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    data class Inputs(val target: ConversationTarget) : NodeInputs

    private val inputs: Inputs = inputs()
    private val callback: ConversationNode.Callback = callback()

    sealed interface NavTarget : Parcelable {
        @Parcelize
        data object Loading : NavTarget

        @Parcelize
        data object Session : NavTarget
    }

    override fun onBuilt() {
        super.onBuilt()
        lifecycleScope.launch {
            matrixSessionCache.getOrRestore(inputs.target.sessionId).fold(
                onSuccess = { backstack.newRoot(NavTarget.Session) },
                onFailure = {
                    Timber.w(it, "No session for the conversation window")
                    callback.onDone()
                },
            )
        }
    }

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node {
        val matrixClient = matrixSessionCache.getOrNull(inputs.target.sessionId)
        return when {
            navTarget == NavTarget.Session && matrixClient != null -> {
                val sessionInputs = ConversationSessionNode.Inputs(matrixClient = matrixClient, target = inputs.target)
                createNode<ConversationSessionNode>(buildContext, plugins = listOf(sessionInputs, callback))
            }
            else -> emptyNode(buildContext, state = EmptyState(delayBeforeShowingContent = 500.milliseconds))
        }
    }

    /** The window brought to the front again, by a notification say: the conversation at [target]. */
    fun show(target: ConversationTarget) {
        lifecycleScope.launch {
            waitForChildAttached<ConversationSessionNode, NavTarget> { it == NavTarget.Session }.show(target)
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        BackstackView(modifier = modifier)
    }
}
