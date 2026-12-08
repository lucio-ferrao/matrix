/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.display

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.TextUtils
import android.system.Os
import android.system.OsConstants
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.appnav.di.SessionGraphFactory
import io.element.android.appnav.loggedin.TypingProvider
import io.element.android.appnav.session.MatrixSessionCache
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.ui.contacts.ContactNicknames
import io.element.android.libraries.mediaupload.api.cleanSpotifyLinks
import io.element.android.services.appnavstate.api.AppForegroundStateService
import io.element.android.services.appnavstate.api.AppNavigationStateService
import io.element.android.services.appnavstate.api.currentRoomId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

/** A conversation as the display of Viewarchy is told of it ([DisplayWindowsProvider]). */
data class DisplayWindow(
    val id: String,
    val title: String,
    /** When it was last left on the phone, in Unix milliseconds. */
    val left: Long,
    /** On the phone's screen now. */
    val front: Boolean,
)

/** An image of a conversation open on the display, and its type; a picture of someone or of the room as a [thumbnail] of that size. */
class DisplayMedia(val source: MediaSource, val type: String, val thumbnail: Long? = null)

/**
 * MatriX: the conversations for the display of Viewarchy, the app that shows on a tablet the windows last left on the
 * phone: those left on the phone, when each was left and which one is on its screen, for [DisplayWindowsProvider] to
 * tell; and a conversation opened for a tile of the display, its last messages sent again as they change, the session
 * kept syncing while it is shown, the app in the background or not.
 */
@SingleIn(AppScope::class)
@Inject
class DisplayWindows(
    private val matrixSessionCache: MatrixSessionCache,
    private val sessionGraphFactory: SessionGraphFactory,
    private val appNavigationStateService: AppNavigationStateService,
    private val appForegroundStateService: AppForegroundStateService,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) {
    private val feeds = CopyOnWriteArrayList<Feed>()
    private val shown = AtomicInteger()

    /** The conversations left on the phone, of the session open in the app. */
    fun windows(): List<DisplayWindow> {
        val client = matrixSessionCache.matrixClients.value.firstOrNull() ?: return emptyList()
        val rooms = client.roomListService.allRooms.summaries.replayCache.lastOrNull().orEmpty().associateBy { it.roomId.value }
        val nicknames = nicknamesOf(client)
        val front = appNavigationStateService.appNavigationState.value.navigationState.currentRoomId()?.value
        return TypingProvider.left().mapNotNull { (roomId, left) ->
            val room = rooms[roomId] ?: return@mapNotNull null
            DisplayWindow(windowId(client.sessionId, roomId), titleOf(room.info, nicknames), left, roomId == front)
        }
    }

    /** The conversation [id] opened for a tile: a socket with [WindowFrames] both ways, its messages one way. */
    fun open(id: String): ParcelFileDescriptor? {
        val sessionId = id.substringBefore(' ').takeIf { it.isNotEmpty() }?.let(::SessionId) ?: return null
        val roomId = id.substringAfter(' ', "").takeIf { it.isNotEmpty() }?.let(::RoomId) ?: return null
        val (ours, theirs) = ParcelFileDescriptor.createSocketPair()
        val feed = Feed(id, ours)
        appCoroutineScope.launch(Dispatchers.IO) { feed.run(sessionId, roomId) }
        return theirs
    }

    /** The image [item] of the conversation [id], open in a tile. */
    fun media(id: String, item: String): DisplayMedia? = feeds.firstNotNullOfOrNull { it.takeIf { feed -> feed.id == id }?.media?.get(item) }

    /** Opens [media] for the conversation [id]: the pipe it comes down, written as it loads. */
    fun openMedia(id: String, media: DisplayMedia): ParcelFileDescriptor? {
        val client = feeds.firstOrNull { it.id == id }?.client ?: return null
        val (read, write) = ParcelFileDescriptor.createReliablePipe()
        appCoroutineScope.launch(Dispatchers.IO) {
            val loader = client.matrixMediaLoader
            val bytes = media.thumbnail.let { size ->
                if (size == null) loader.loadMediaContent(media.source) else loader.loadMediaThumbnail(media.source, size, size)
            }.getOrNull()
            if (bytes == null) {
                runCatching { write.closeWithError("Could not load the image") }
            } else {
                runCatching { ParcelFileDescriptor.AutoCloseOutputStream(write).use { it.write(bytes) } }
            }
        }
        return read
    }

    private fun nicknamesOf(client: MatrixClient): Map<UserId, String> =
        (sessionGraphFactory.create(client) as? DisplaySessionBindings)?.contactNicknames()?.all?.value.orEmpty()

    /** A conversation open for a tile of the display, until the display closes it. */
    private inner class Feed(val id: String, private val socket: ParcelFileDescriptor) {
        private val output = FileOutputStream(socket.fileDescriptor)

        @Volatile
        var client: MatrixClient? = null

        /** The images of the messages sent, by item, and the pictures of the people and of the room, by address. */
        @Volatile
        var media: Map<String, DisplayMedia> = emptyMap()
        private var sent: String? = null

        @OptIn(FlowPreview::class)
        suspend fun run(sessionId: SessionId, roomId: RoomId) {
            val client = matrixSessionCache.getOrRestore(sessionId).getOrNull()
            val room = client?.getJoinedRoom(roomId)
            if (room == null) return close()
            this.client = client
            feeds += this
            appForegroundStateService.updateIsShowingOnDisplay(shown.incrementAndGet() > 0)
            try {
                coroutineScope {
                    launch { room.subscribeToSync() }
                    launch { fill(room.liveTimeline) }
                    // the members, for the pictures of who wrote and who read
                    launch { room.updateMembers() }
                    launch {
                        combine(
                            room.liveTimeline.timelineItems,
                            room.roomTypingMembersFlow.onStart { emit(emptyList()) },
                            room.membersStateFlow,
                        ) { items, typing, members -> Triple(items, typing, members.roomMembers().orEmpty().associateBy { it.userId }) }
                            .debounce(UPDATE_DELAY)
                            .collect { (items, typing, members) -> send(room, client, items, typing, members) }
                    }
                    // the display closing the window ends it; what is written there meanwhile is sent
                    val conversation = this
                    withContext(Dispatchers.IO) { untilClosed { text -> conversation.launch { write(room, text) } } }
                    coroutineContext.cancelChildren()
                }
            } finally {
                feeds -= this
                appForegroundStateService.updateIsShowingOnDisplay(shown.decrementAndGet() > 0)
                room.destroy()
                close()
            }
        }

        /** Enough messages to fill a tile, loaded from the server if the timeline has fewer. */
        private suspend fun fill(timeline: Timeline) {
            repeat(MAX_PAGINATIONS) {
                val count = timeline.timelineItems.first().count { it is MatrixTimelineItem.Event }
                if (count >= SHOWN_MESSAGES) return
                val atStart = timeline.paginate(Timeline.PaginationDirection.BACKWARDS).getOrNull() ?: return
                if (atStart) return
            }
        }

        private fun send(
            room: JoinedRoom,
            client: MatrixClient,
            items: List<MatrixTimelineItem>,
            typing: List<UserId>,
            members: Map<UserId, RoomMember>,
        ) {
            val nicknames = nicknamesOf(client)
            val images = mutableMapOf<String, DisplayMedia>()
            fun picture(url: String?) = url?.also { images[it] = DisplayMedia(MediaSource(it), AVATAR_TYPE, AVATAR_SIZE) }
            fun person(userId: UserId) = JSONObject()
                .put("id", userId.value)
                .put("name", nicknames[userId] ?: members[userId]?.displayName ?: userId.value)
                .putOpt("avatar", picture(members[userId]?.avatarUrl))
            val events = items.filterIsInstance<MatrixTimelineItem.Event>()
            val shown = events.mapNotNull { item -> messageOf(item, nicknames, client.sessionId)?.let { item to it } }.takeLast(SHOWN_MESSAGES)
            val readMark = readMark(events, shown.map { it.first.uniqueId }.toSet(), client.sessionId)
            val messages = JSONArray()
            shown.forEach { (item, message) ->
                pictureOf(item.event.content)?.let { images[item.uniqueId.value] = it.media }
                // the picture of the message answered, small beside its quote
                ((item.event.content as? MessageContent)?.inReplyTo as? InReplyTo.Ready)?.let { reply ->
                    pictureOf(reply.content)?.let { replied ->
                        val key = "${item.uniqueId.value} reply"
                        images[key] = replied.media
                        message.optJSONObject("reply")?.put("image", key)
                    }
                }
                picture(message.optString("avatar").takeIf { it.isNotEmpty() })
                readMark?.takeIf { it.first == item.uniqueId }?.let { message.put("read", person(it.second)) }
                messages.put(message)
            }
            // the names of the people mentioned, for their pills
            val names = JSONObject()
            shown.flatMap { (_, message) -> mentionsIn(message.optString("html")) }.distinct().forEach { userId ->
                (nicknames[userId] ?: members[userId]?.displayName)?.let { names.put(userId.value, it) }
            }
            val info = room.info()
            val json = JSONObject()
                .put("type", "chat")
                .put("me", client.sessionId.value)
                .put("dm", info.isDm)
                .put("names", names)
                .putOpt("avatar", picture(info.avatarUrl))
                .put("typing", JSONArray(typing.filter { it != client.sessionId }.map { person(it).getString("name") }))
                .put("items", messages)
                .toString()
            media = images
            if (json == sent) return
            sent = json
            try {
                WindowFrames.write(output, WindowFrames.JSON, json.toByteArray())
            } catch (_: IOException) {
                close()
            }
        }

        /** What comes from the display until it closes: the messages written in the tile, to [onWrite]. */
        private fun untilClosed(onWrite: (String) -> Unit) {
            val input = DataInputStream(BufferedInputStream(FileInputStream(socket.fileDescriptor)))
            try {
                while (true) {
                    val (type, data) = WindowFrames.read(input) ?: break
                    if (type != WindowFrames.JSON) continue
                    // a new size is of no matter to a conversation
                    val said = runCatching { JSONObject(data.toString(Charsets.UTF_8)) }.getOrNull() ?: continue
                    val text = said.optString("text").takeIf { said.optString("type") == "send" && it.isNotBlank() } ?: continue
                    onWrite(text)
                }
            } catch (_: IOException) {
                // closed
            }
        }

        /** A message written on the display, sent as the phone sends one: markdown, the links of Spotify clean. */
        private suspend fun write(room: JoinedRoom, text: String) {
            room.liveTimeline.sendMessage(body = cleanSpotifyLinks(text), htmlBody = null, intentionalMentions = emptyList())
        }

        fun close() {
            runCatching { Os.shutdown(socket.fileDescriptor, OsConstants.SHUT_RDWR) }
            runCatching { socket.close() }
        }
    }

    private companion object {
        /** The pictures of people and of the room: thumbnails of this size, in pixels. */
        const val AVATAR_SIZE = 128L
        const val AVATAR_TYPE = "image/jpeg"

        /** The last messages of a conversation the display shows. */
        const val SHOWN_MESSAGES = 60
        const val MAX_PAGINATIONS = 5
        val UPDATE_DELAY = 150.milliseconds
    }
}

/** A conversation's window id: its session and its room. */
private fun windowId(sessionId: SessionId, roomId: String) = "${sessionId.value} $roomId"

/** The conversation's name, the one given to the other person in a room of two. */
private fun titleOf(info: RoomInfo, nicknames: Map<UserId, String>): String {
    val other = if (info.isDm) info.heroes.firstOrNull()?.userId else null
    return other?.let(nicknames::get) ?: info.name ?: info.id.value
}

private fun nameOf(sender: UserId, profile: ProfileDetails, nicknames: Map<UserId, String>): String =
    nicknames[sender] ?: (profile as? ProfileDetails.Ready)?.displayName ?: sender.value

/**
 * A message as the display shows it, or null for what the timeline shows otherwise (members, changes of the room). A
 * removed message, or one not yet decrypted, is a [note] the display words itself.
 */
private fun messageOf(item: MatrixTimelineItem.Event, nicknames: Map<UserId, String>, me: UserId): JSONObject? {
    val event = item.event
    val message = JSONObject()
        .put("id", item.uniqueId.value)
        .put("mine", event.isOwn)
        .put("time", event.timestamp)
        .put("sending", !event.isRemote)
    if (event.localSendState is LocalEventSendState.Failed) message.put("failed", true)
    if (!event.isOwn) {
        message.put("sender", nameOf(event.sender, event.senderProfile, nicknames)).put("senderId", event.sender.value)
        (event.senderProfile as? ProfileDetails.Ready)?.avatarUrl?.let { message.put("avatar", it) }
    }
    when (val content = event.content) {
        is MessageContent -> {
            val text = when (val type = content.type) {
                is TextMessageType -> type.body
                is NoticeMessageType -> type.body
                is EmoteMessageType -> "* ${nameOf(event.sender, event.senderProfile, nicknames)} ${type.body}"
                is ImageMessageType -> type.caption
                is StickerMessageType -> null
                is VideoMessageType -> "🎬 ${type.bestDescription}"
                is AudioMessageType -> "🎵 ${type.bestDescription}"
                is VoiceMessageType -> "🎤"
                is FileMessageType -> "📎 ${type.bestDescription}"
                is LocationMessageType -> "📍 ${type.description ?: type.body}"
                else -> content.body
            }
            text?.let { message.put("text", it) }
            htmlOf(content.type)?.let { html ->
                val emote = content.type is EmoteMessageType
                message.put("html", if (emote) "* ${TextUtils.htmlEncode(nameOf(event.sender, event.senderProfile, nicknames))} $html" else html)
            }
            if (content.isEdited) message.put("edited", true)
            (content.inReplyTo as? InReplyTo.Ready)?.let { reply ->
                message.put(
                    "reply",
                    JSONObject()
                        .put("sender", nameOf(reply.senderId, reply.senderProfile, nicknames))
                        .put("text", (reply.content as? MessageContent)?.body ?: (reply.content as? StickerContent)?.body.orEmpty()),
                )
            }
        }
        is StickerContent -> message.put("sticker", true)
        is PollContent -> message.put("text", "📊 ${content.question}")
        is RedactedContent -> message.put("note", "removed")
        is UnableToDecryptContent -> message.put("note", "waiting")
        else -> return null
    }
    pictureOf(event.content)?.let { picture ->
        message.put("image", JSONObject().put("w", picture.width).put("h", picture.height))
        if ((event.content as? MessageContent)?.type is StickerMessageType) message.put("sticker", true)
    }
    if (event.reactions.isNotEmpty()) {
        message.put(
            "reactions",
            JSONArray(
                event.reactions.map { reaction ->
                    JSONObject()
                        .put("key", reaction.key)
                        .put("count", reaction.senders.size)
                        .put("mine", reaction.senders.any { it.senderId == me })
                },
            ),
        )
    }
    return message
}

/** The formatted text of a message (its caption, for an image), when it is HTML. */
private fun htmlOf(type: MessageType): String? = when (type) {
    is TextMessageType -> type.formatted
    is NoticeMessageType -> type.formatted
    is EmoteMessageType -> type.formatted
    is ImageMessageType -> type.formattedCaption
    else -> null
}?.takeIf { it.format == MessageFormat.HTML }?.body

private val USER_LINK = Regex("""matrix\.to/#/((?:@|%40)[^"'<>?/\s]+)""")

/** The people a formatted text mentions, by their links. */
private fun mentionsIn(html: String): List<UserId> =
    USER_LINK.findAll(html).mapNotNull { runCatching { UserId(Uri.decode(it.groupValues[1])) }.getOrNull() }.toList()

/**
 * The latest message shown that the others have read, mine or theirs, as MatriX marks it: the latest one at or before
 * their read receipts, with the one of them whose receipt is the latest.
 */
private fun readMark(events: List<MatrixTimelineItem.Event>, shown: Set<UniqueId>, me: UserId): Pair<UniqueId, UserId>? {
    val readers = LinkedHashSet<UserId>()
    for (item in events.asReversed()) {
        item.event.receipts.forEach { if (it.userId != me) readers += it.userId }
        if (readers.isNotEmpty() && item.uniqueId in shown) return item.uniqueId to readers.first()
    }
    return null
}

private class Picture(val media: DisplayMedia, val width: Long, val height: Long)

/** The image a message shows (its thumbnail, when it has one), with its size. */
private fun pictureOf(content: EventContent?): Picture? {
    val (source, info) = when {
        content is StickerContent -> content.source to content.info
        content is MessageContent && content.type is ImageMessageType -> (content.type as ImageMessageType).let { it.source to it.info }
        content is MessageContent && content.type is StickerMessageType -> (content.type as StickerMessageType).let { it.source to it.info }
        else -> return null
    }
    val thumbnail = info?.thumbnailSource
    val type = (if (thumbnail != null) info?.thumbnailInfo?.mimetype else info?.mimetype) ?: "image/jpeg"
    return Picture(DisplayMedia(thumbnail ?: source, type), info?.width ?: 0, info?.height ?: 0)
}

/** What [DisplayWindows] needs of the app. */
@ContributesTo(AppScope::class)
interface DisplayWindowsBindings {
    fun displayWindows(): DisplayWindows
}

/** What [DisplayWindows] needs of a session. */
@ContributesTo(SessionScope::class)
interface DisplaySessionBindings {
    fun contactNicknames(): ContactNicknames
}
