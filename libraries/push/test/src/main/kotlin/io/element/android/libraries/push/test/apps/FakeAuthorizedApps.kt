package io.element.android.libraries.push.test.apps

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.api.apps.AuthorizedApp
import io.element.android.libraries.push.api.apps.AuthorizedApps
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeAuthorizedApps(
    private val apps: List<AuthorizedApp> = emptyList(),
) : AuthorizedApps {
    private val shared = MutableStateFlow(emptyMap<Pair<SessionId, RoomId>, Set<String>>())

    override fun installed() = apps

    override fun sharedWith(sessionId: SessionId, roomId: RoomId): Set<String> = shared.value[sessionId to roomId].orEmpty()

    override fun sharedWithFlow(sessionId: SessionId, roomId: RoomId): Flow<Set<String>> = shared.map { it[sessionId to roomId].orEmpty() }

    override fun setShared(sessionId: SessionId, roomId: RoomId, packageName: String, shared: Boolean) {
        val key = sessionId to roomId
        val now = sharedWith(sessionId, roomId).let { if (shared) it + packageName else it - packageName }
        this.shared.value = this.shared.value + (key to now)
    }

    override fun stopSharing(packageName: String) {
        shared.value = shared.value.mapValues { it.value - packageName }
    }
}
