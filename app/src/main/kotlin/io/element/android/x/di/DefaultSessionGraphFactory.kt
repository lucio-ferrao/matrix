/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x.di

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.appnav.di.SessionGraphFactory
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId

/**
 * MatriX: one graph for each client, shared by the window of the room list and the windows of the conversations, so
 * that they share the state of the session too (who left a room, the send queues...). A new client of the same
 * session, after signing in again, gets a new graph.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultSessionGraphFactory(
    private val appGraph: AppGraph,
) : SessionGraphFactory {
    private val graphs = mutableMapOf<SessionId, Pair<MatrixClient, Any>>()

    @Synchronized
    override fun create(client: MatrixClient): Any {
        graphs[client.sessionId]?.takeIf { it.first === client }?.let { return it.second }
        return appGraph.sessionGraphFactory.create(client).also { graphs[client.sessionId] = client to it }
    }
}
