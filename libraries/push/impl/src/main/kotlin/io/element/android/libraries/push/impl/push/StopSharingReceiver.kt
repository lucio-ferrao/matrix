package io.element.android.libraries.push.impl.push

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.push.api.apps.AuthorizedApps

/**
 * MatriX: an authorized app that wants no more messages ([AuthorizedApps.ACTION_STOP_SHARING]): every room stops
 * going to it, and their switches in the room details turn off. Which app it is comes from the PendingIntent it made.
 */
class StopSharingReceiver : BroadcastReceiver() {
    @Inject lateinit var authorizedApps: AuthorizedApps

    override fun onReceive(context: Context, intent: Intent) {
        val app = IntentCompat.getParcelableExtra(intent, AuthorizedApps.EXTRA_APP, PendingIntent::class.java)?.creatorPackage ?: return
        context.bindings<StopSharingReceiverBindings>().inject(this)
        authorizedApps.stopSharing(app)
    }
}

@ContributesTo(AppScope::class)
interface StopSharingReceiverBindings {
    fun inject(receiver: StopSharingReceiver)
}
