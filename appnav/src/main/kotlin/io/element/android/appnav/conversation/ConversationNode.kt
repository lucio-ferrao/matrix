/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.conversation

import android.app.Activity
import android.app.ActivityManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Parcelable
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.bumble.appyx.core.lifecycle.subscribe
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.operation.newRoot
import com.bumble.appyx.navmodel.backstack.operation.push
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import im.vector.app.features.analytics.plan.JoinedRoom as JoinedRoomAnalyticsEvent
import io.element.android.annotations.ContributesNode
import io.element.android.appnav.loggedin.SendQueues
import io.element.android.appnav.room.RoomFlowNode
import io.element.android.appnav.room.RoomNavigationTarget
import io.element.android.appnav.room.joined.JoinedRoomLoadedFlowNode
import io.element.android.features.callnative.api.NativeCallHost
import io.element.android.features.location.api.LocalMapTilerConfig
import io.element.android.features.location.api.LocationService
import io.element.android.features.networkmonitor.api.ui.ConnectivityIndicatorContainer
import io.element.android.features.preferences.api.PreferencesEntryPoint
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.architecture.waitForChildAttached
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.permalink.PermalinkData
import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.matrixmedia.api.ImageLoaderHolder
import io.element.android.libraries.push.api.notifications.NotificationBitmapLoader
import io.element.android.services.appnavstate.api.AppNavigationStateService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import java.util.Optional
import java.util.UUID
import kotlin.jvm.optionals.getOrNull

/**
 * MatriX: the conversation in its own window. Another conversation reached from it (a link, a room upgraded, the room
 * of two with someone) opens in its own window too; the notification settings reached from it show here.
 */
@ContributesNode(SessionScope::class)
@AssistedInject
class ConversationNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val matrixClient: MatrixClient,
    private val conversationWindows: ConversationWindows,
    private val appNavigationStateService: AppNavigationStateService,
    private val preferencesEntryPoint: PreferencesEntryPoint,
    private val sendQueues: SendQueues,
    private val syncService: SyncService,
    private val nativeCallHost: NativeCallHost,
    private val locationService: LocationService,
    private val imageLoaderHolder: ImageLoaderHolder,
    private val bitmapLoader: NotificationBitmapLoader,
) : BaseFlowNode<ConversationNode.NavTarget>(
    backstack = BackStack(
        initialElement = NavTarget.Room(plugins.filterIsInstance<Inputs>().first().target),
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    interface Callback : Plugin {
        /** Done with the conversation: its window closes, and the room list shows. */
        fun onDone()

        /** The conversation gave way to another one, which has its own window: this window closes. */
        fun onReplaced()
    }

    data class Inputs(val target: ConversationTarget) : NodeInputs

    private val callback: Callback = callback()
    private val window = plugins.filterIsInstance<Inputs>().first().target.roomIdOrAlias

    sealed interface NavTarget : Parcelable {
        @Parcelize
        data class Room(
            val target: ConversationTarget,
            val targetId: UUID = UUID.randomUUID(),
        ) : NavTarget

        @Parcelize
        data class Settings(val initialElement: PreferencesEntryPoint.InitialTarget) : NavTarget
    }

    override fun onBuilt() {
        super.onBuilt()
        lifecycle.subscribe(
            // The notifications leave alone the conversation on screen: this one, only while its window is
            onStart = { appNavigationStateService.onNavigateToSession(id, matrixClient.sessionId) },
            onStop = { appNavigationStateService.onLeavingSession(id) },
        )
        // The window may be the only one left: the messages that failed to send are tried again from here too
        sendQueues.launchIn(lifecycleScope)
        openInside(plugins.filterIsInstance<Inputs>().first().target)
    }

    /** The conversation at [target] again, from a notification say. */
    fun show(target: ConversationTarget) {
        backstack.newRoot(NavTarget.Room(target))
        openInside(target)
    }

    /** The thread or the preview of the media of [target], once its room is there. */
    private fun openInside(target: ConversationTarget) {
        if (target.threadId == null && target.media.isEmpty()) return
        lifecycleScope.launch {
            val room = waitForChildAttached<RoomFlowNode, NavTarget> { it is NavTarget.Room && it.target == target }
            target.threadId?.let { room.attachThread(it, target.threadEventId) }
            if (target.media.isNotEmpty()) room.attachMediaPreview(target.media.zip(target.mediaTypes))
        }
    }

    private fun open(
        roomIdOrAlias: RoomIdOrAlias,
        serverNames: List<String> = emptyList(),
        trigger: JoinedRoomAnalyticsEvent.Trigger? = null,
        initialElement: RoomNavigationTarget = RoomNavigationTarget.Root(),
    ) {
        conversationWindows.open(
            ConversationTarget(
                sessionId = matrixClient.sessionId,
                roomIdOrAlias = roomIdOrAlias,
                serverNames = serverNames,
                trigger = trigger,
                initialElement = initialElement,
            )
        )
    }

    /** Another conversation took the place of this one; a link to this same one only moves in it. */
    private fun replacedBy(roomIdOrAlias: RoomIdOrAlias) {
        if (roomIdOrAlias != window) callback.onReplaced()
    }

    private val roomCallback = object : JoinedRoomLoadedFlowNode.Callback {
        override fun onDone() {
            callback.onDone()
        }

        override fun navigateToRoom(roomId: RoomId, serverNames: List<String>, clearBackStack: Boolean) {
            open(roomIdOrAlias = roomId.toRoomIdOrAlias(), serverNames = serverNames)
            if (clearBackStack) replacedBy(roomId.toRoomIdOrAlias())
        }

        override fun handlePermalinkClick(data: PermalinkData, pushToBackstack: Boolean) {
            when (data) {
                is PermalinkData.RoomLink -> {
                    open(
                        roomIdOrAlias = data.roomIdOrAlias,
                        serverNames = data.viaParameters,
                        trigger = JoinedRoomAnalyticsEvent.Trigger.Timeline,
                        initialElement = RoomNavigationTarget.Root(data.eventId),
                    )
                    if (!pushToBackstack) replacedBy(data.roomIdOrAlias)
                }
                // Handled by MessagesNode
                is PermalinkData.UserLink,
                is PermalinkData.FallbackLink,
                is PermalinkData.RoomEmailInviteLink -> Unit
            }
        }

        override fun navigateToGlobalNotificationSettings() {
            backstack.push(NavTarget.Settings(PreferencesEntryPoint.InitialTarget.NotificationSettings))
        }

        override fun navigateToDeveloperSettings() {
            backstack.push(NavTarget.Settings(PreferencesEntryPoint.InitialTarget.DeveloperSettings))
        }
    }

    // The account and the devices are seen from the window of the room list
    private val settingsCallback = object : PreferencesEntryPoint.Callback {
        override fun navigateToAddAccount() = conversationWindows.openList()

        override fun navigateToSession(sessionId: SessionId) = conversationWindows.openList()

        override fun navigateToLinkNewDevice() = conversationWindows.openList()

        override fun navigateToBugReport() = conversationWindows.openList()

        override fun navigateToSecureBackup() = conversationWindows.openList()

        override fun navigateToRoomNotificationSettings(roomId: RoomId) {
            open(roomIdOrAlias = roomId.toRoomIdOrAlias(), initialElement = RoomNavigationTarget.NotificationSettings)
        }

        override fun navigateToEvent(roomId: RoomId, eventId: EventId) {
            open(roomIdOrAlias = roomId.toRoomIdOrAlias(), initialElement = RoomNavigationTarget.Root(eventId))
        }
    }

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node {
        return when (navTarget) {
            is NavTarget.Room -> {
                val target = navTarget.target
                val inputs = RoomFlowNode.Inputs(
                    roomIdOrAlias = target.roomIdOrAlias,
                    roomDescription = Optional.ofNullable(target.roomDescription),
                    serverNames = target.serverNames,
                    trigger = Optional.ofNullable(target.trigger),
                    initialElement = target.initialElement,
                )
                createNode<RoomFlowNode>(buildContext, plugins = listOf(inputs, roomCallback))
            }
            is NavTarget.Settings -> preferencesEntryPoint.createNode(
                parentNode = this,
                buildContext = buildContext,
                params = PreferencesEntryPoint.Params(navTarget.initialElement),
                callback = settingsCallback,
            )
        }
    }

    /**
     * The window among the recent apps: the name of the conversation and its picture, instead of the app's. The
     * label from Android 13, the picture from Android 17.
     */
    private suspend fun describeWindow(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val roomId = (window as? RoomIdOrAlias.Id)?.roomId
        if (roomId == null) {
            activity.setTaskDescription(ActivityManager.TaskDescription.Builder().setLabel(window.identifier).build())
            return
        }
        val iconSize = activity.getSystemService(ActivityManager::class.java).launcherLargeIconSize
        matrixClient.getRoomInfoFlow(roomId)
            .mapNotNull { it.getOrNull() }
            .map { (it.name ?: roomId.value) to it.avatarUrl }
            .distinctUntilChanged()
            .collect { (name, avatarUrl) ->
                val description = ActivityManager.TaskDescription.Builder().setLabel(name)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
                    bitmapLoader.getRoomBitmap(
                        avatarData = AvatarData(id = roomId.value, name = name, url = avatarUrl, size = AvatarSize.RoomDetailsHeader),
                        imageLoader = imageLoaderHolder.get(matrixClient),
                        targetSize = iconSize.toLong(),
                    )?.let { description.setIcon(Icon.createWithBitmap(it)) }
                }
                activity.setTaskDescription(description.build())
            }
    }

    @Composable
    override fun View(modifier: Modifier) {
        val activity = LocalActivity.current
        LaunchedEffect(activity) {
            activity?.let { describeWindow(it) }
        }
        val mapTilerConfig by locationService.mapTilerConfig.collectAsState()
        val isOnline by syncService.isOnline.collectAsState()
        CompositionLocalProvider(LocalMapTilerConfig provides mapTilerConfig) {
            nativeCallHost.Render(modifier = modifier) { callContentModifier ->
                ConnectivityIndicatorContainer(
                    isOnline = isOnline,
                    modifier = callContentModifier,
                ) { contentModifier ->
                    BackstackView(modifier = contentModifier)
                }
            }
        }
    }
}
