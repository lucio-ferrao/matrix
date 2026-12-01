package io.element.android.libraries.pushproviders.api

/**
 * A push with only the new number of unread messages, which the homeserver sends when it changes without a new message: for
 * instance when messages are read on another device.
 *
 * @property unread the number of unread messages, all rooms together.
 * @property clientSecret data used when the pusher was configured, to be able to determine the session.
 * @property sentAt when the push was sent, in milliseconds since the epoch.
 */
data class PushUnreadCount(
    val unread: Int,
    val clientSecret: String,
    val sentAt: Long,
)
