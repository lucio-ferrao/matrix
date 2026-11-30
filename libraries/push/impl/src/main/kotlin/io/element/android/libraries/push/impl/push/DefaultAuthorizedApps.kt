package io.element.android.libraries.push.impl.push

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.api.apps.AuthorizedApp
import io.element.android.libraries.push.api.apps.AuthorizedApps
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import timber.log.Timber

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultAuthorizedApps(
    @ApplicationContext private val context: Context,
) : AuthorizedApps {
    private val prefs = context.getSharedPreferences("authorized_apps", Context.MODE_PRIVATE)
    private val changes = MutableStateFlow(0)

    override fun installed(): List<AuthorizedApp> {
        val packageManager = context.packageManager
        return packageManager.queryBroadcastReceivers(Intent(AuthorizedApps.ACTION_MESSAGE), 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName && isAuthorized(it.packageName) }
            .map { AuthorizedApp(it.packageName, it.loadLabel(packageManager).toString(), it.loadIcon(packageManager)) }
    }

    override fun sharedWith(sessionId: SessionId, roomId: RoomId): Set<String> =
        prefs.getStringSet(key(sessionId, roomId), null).orEmpty().filterTo(mutableSetOf(), ::isAuthorized)

    override fun sharedWithFlow(sessionId: SessionId, roomId: RoomId): Flow<Set<String>> =
        changes.map { sharedWith(sessionId, roomId) }.distinctUntilChanged()

    override fun setShared(sessionId: SessionId, roomId: RoomId, packageName: String, shared: Boolean) {
        val key = key(sessionId, roomId)
        val packages = prefs.getStringSet(key, null).orEmpty().let { if (shared) it + packageName else it - packageName }
        prefs.edit { if (packages.isEmpty()) remove(key) else putStringSet(key, packages) }
        changes.update { it + 1 }
        tell(packageName, sessionId, roomId, shared)
    }

    override fun stopSharing(packageName: String) {
        prefs.edit {
            for ((key, value) in prefs.all) {
                val packages = (value as? Set<*>)?.filterIsInstance<String>()?.toSet() ?: continue
                if (packageName !in packages) continue
                val left = packages - packageName
                if (left.isEmpty()) remove(key) else putStringSet(key, left)
            }
        }
        changes.update { it + 1 }
    }

    /** The app's activity for it, started now that the user is here: an app in the background may not start much. */
    private fun tell(packageName: String, sessionId: SessionId, roomId: RoomId, shared: Boolean) {
        val rooms = prefs.all.values.count { (it as? Set<*>)?.contains(packageName) == true }
        val intent = Intent(AuthorizedApps.ACTION_SHARING)
            .setPackage(packageName)
            .putExtra("session", sessionId.value)
            .putExtra("room", roomId.value)
            .putExtra("shared", shared)
            .putExtra("rooms", rooms)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return
        runCatching { context.startActivity(intent) }.onFailure { Timber.w(it, "Couldn't tell $packageName") }
    }

    private fun isAuthorized(packageName: String) =
        context.packageManager.checkPermission(AuthorizedApps.PERMISSION, packageName) == PackageManager.PERMISSION_GRANTED

    private fun key(sessionId: SessionId, roomId: RoomId) = "${sessionId.value} ${roomId.value}"
}
