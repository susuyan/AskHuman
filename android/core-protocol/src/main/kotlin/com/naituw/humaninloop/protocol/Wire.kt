@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.Bytes
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * Wire protocol v1 constants, MQTT topic builders, and shared lightweight framing types.
 * Mirrors `AHProtocol/Wire.swift` and `src-tauri/src/ios/wire.rs`.
 */
object Wire {
    const val PROTO = 1
    const val KID_TICKET = 0
    const val KID_PAIR = 1

    const val MAX_ENVELOPE_BYTES = 900_000
    const val MAX_PLAIN_BYTES = 512 * 1024
    const val BLOB_HEADER_MAX_BYTES = 4096
    const val INLINE_REQUEST_BYTES = 128 * 1024
    const val THUMB_MAX_BYTES = 24 * 1024
    const val ASSET_CHUNK_BYTES = 192 * 1024
    const val UPLOAD_ACK_EVERY_CHUNKS = 4
    const val MAX_ASSET_BYTES = 10 * 1024 * 1024
    const val MAX_REPLY_ATTACHMENTS = 5
    const val MAX_TASK_SKILLS = 8
    const val MAX_ANSWER_TEXT_CHARS = 64 * 1024
    const val MAX_IMAGE_EDGE = 2048
    const val MAX_ASSET_CHUNKS_PER_GET = 8
    const val MAX_REQUEST_IMAGES = 20
    const val MAX_INLINE_ASSETS = 32
    const val MAX_MESSAGE_REFS = 32

    // Quick reply configuration bounds (mirrors `src-tauri/src/config.rs`).
    const val QUICK_REPLIES_MAX = 10
    const val QUICK_REPLY_MAX_CHARS = 200

    // Default push relay base URL (mirrors `src-tauri/src/config.rs`).
    const val DEFAULT_RELAY_URL = "https://askhuman-relay.maipo.me"
    const val DIRECT_USER = "direct"
    const val MAX_NOTE_ACK_BATCH = 64

    // Todo limits.
    const val TODO_MAX_PENDING = 300
    const val TODO_MAX_HISTORY = 100
    const val TODO_MAX_PROJECTS = 200
    const val TODO_TEXT_MAX_CHARS = 4000
    const val MAX_PICKED_TODOS = TODO_MAX_PENDING
    const val TODO_GONE = "todo gone"

    // Annotation limits.
    const val MAX_ANNOTATIONS = 20
    const val MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET = 50
    const val MAX_TOTAL_ANNOTATIONS = 300
    const val MAX_NOTE_CHARS = 2000
    const val MAX_QUOTE_CHARS = 2000

    // Session history limits.
    const val SESSION_HISTORY_PAGE = 8
    const val SESSION_HISTORY_PAGE_MAX = 20
    const val SESSION_HISTORY_BYTES = 256 * 1024
    const val HISTORY_MESSAGE_MAX_CHARS = 4000
    const val HISTORY_QUESTION_MAX_CHARS = 1000
    const val HISTORY_OPTION_MAX_CHARS = 500
    const val HISTORY_INPUT_MAX_CHARS = 2000
    const val SESSION_TITLE_HISTORY_MAX = 50
    const val SESSION_TITLE_MAX_CHARS = 120
    const val HISTORY_PICTURES_MAX = 12
    const val HISTORY_THUMB_MAX_BYTES = 6 * 1024

    // Transport and sync pacing limits.
    const val PUBLISH_RATE_PER_SEC = 6.0
    const val PUBLISH_BURST = 10.0
    const val WATCH_MIN_INTERVAL_MS = 2_000L
    const val WATCH_FRAME_MAX_BYTES = 8 * 1024
    const val MAX_LIVE_WATCH_PER_PHONE = 2
    const val MAX_FOLLOW = 5
    const val KEEPALIVE_SECS = 30
    const val PUSH_FALLBACK_SECS = 3
    const val HANDLE_REFRESH_DAYS = 90
    const val PAIR_TICKET_SECS = 300
    const val PAIR_DONE_TIMEOUT_SECS = 120
    const val CLOCK_SKEW_MS = 5L * 60L * 1000L
    const val DEDUP_WINDOW_COUNT = 8192
    const val DEDUP_WINDOW_SECS = 12 * 60
    const val PUSH_MAX_AGE_MS = 60L * 60L * 1000L

    // Topic builders.
    fun topicDown(user: String, phoneId: String): String = "ah/$user/d/$phoneId"
    fun topicUp(user: String, macId: String): String = "ah/$user/u/$macId"
    fun topicPresence(user: String, deviceId: String): String = "ah/$user/s/$deviceId"
    fun topicPresenceFilter(user: String): String = "ah/$user/s/+"
    fun topicPair(user: String, ticketId: String): String = "ah/$user/p/$ticketId"

    /**
     * Extracts the device id from a presence topic `ah/{user}/s/{device}`, or `null` if it does not match.
     */
    fun presenceDevice(user: String, topic: String): String? {
        val prefix = "ah/$user/s/"
        if (!topic.startsWith(prefix)) return null
        val rest = topic.substring(prefix.length)
        return if (rest.isNotEmpty() && !rest.contains('/')) rest else null
    }

    /**
     * Broker usernames become a topic level, so only ASCII alphanumerics (1..64 bytes) are permitted.
     */
    fun isValidBrokerUser(user: String): Boolean {
        if (user.isEmpty() || user.length > 64) return false
        for (i in user.indices) {
            val c = user[i].code
            val ok = (c in 0x30..0x39) || (c in 0x41..0x5A) || (c in 0x61..0x7A)
            if (!ok) return false
        }
        return true
    }

    /**
     * Canonical wire message type identifiers.
     */
    object T {
        const val PAIR_REQUEST = "pair.request"
        const val PAIR_PENDING = "pair.pending"
        const val PAIR_REJECT = "pair.reject"
        const val PAIR_ACCEPT = "pair.accept"
        const val PAIR_DONE = "pair.done"

        const val HELLO = "hello"
        const val HELLO_ACK = "hello.ack"
        const val ERROR = "error"
        const val RESYNC = "resync"
        const val PING = "ping"
        const val PONG = "pong"
        const val MAC_INFO = "mac.info"
        const val UNPAIR = "unpair"
        const val UNPAIRED = "unpaired"
        const val PUSH_REGISTER = "push.register"
        const val PUSH_STATE = "push.state"
        const val PUSH_DELIVER = "push.deliver"
        const val PUSH_ACK = "push.ack"
        const val PUSH_UNREGISTER = "push.unregister"
        const val PUSH_PROBE = "push.probe"
        const val PUSH_PROBE_ACK = "push.probe.ack"

        const val INBOX_SNAPSHOT = "inbox.snapshot"
        const val REQUEST_NEW = "request.new"
        const val REQUEST_GET = "request.get"
        const val REQUEST_FULL = "request.full"
        const val REQUEST_ACK = "request.ack"
        const val REQUEST_SEEN = "request.seen"
        const val REQUEST_RESOLVED = "request.resolved"
        const val ANSWER_SUBMIT = "answer.submit"
        const val ANSWER_ACK = "answer.ack"
        const val NOTE_ACK_BATCH = "note.ackBatch"
        const val NOTE_ACK_BATCH_ACK = "note.ackBatchAck"
        const val CONFIRM_DECIDE = "confirm.decide"
        const val CONFIRM_ACK = "confirm.ack"

        const val AGENTS_SNAPSHOT = "agents.snapshot"
        const val AGENTS_DELTA = "agents.delta"
        const val FOLLOW_SET = "follow.set"
        const val FOLLOW_STATE = "follow.state"
        const val FOLLOW_EVENT = "follow.event"
        const val WATCH_OPEN = "watch.open"
        const val WATCH_CLOSE = "watch.close"
        const val WATCH_FRAME = "watch.frame"
        const val WATCH_CLOSED = "watch.closed"
        const val INTERJECT_SEND = "interject.send"
        const val INTERJECT_ACK = "interject.ack"
        const val INTERJECT_CLEAR = "interject.clear"
        const val INTERJECT_QUERY = "interject.query"
        const val INTERJECT_STATE = "interject.state"
        const val INTERJECT_CONSUMED = "interject.consumed"

        const val TASK_OPTIONS_GET = "task.options.get"
        const val TASK_OPTIONS = "task.options"
        const val TASK_WORKSPACE_EDIT = "task.workspace.edit"
        const val TASK_WORKSPACE_EDIT_RESULT = "task.workspace.edit.result"
        const val TASK_WORKSPACE_BROWSE = "task.workspace.browse"
        const val TASK_WORKSPACE_BROWSE_RESULT = "task.workspace.browse.result"
        const val TASK_WORKSPACE_ADD = "task.workspace.add"
        const val TASK_WORKSPACE_ADD_RESULT = "task.workspace.add.result"
        const val TASK_TODOS_GET = "task.todos.get"
        const val TASK_TODOS = "task.todos"
        const val TASK_SKILLS_GET = "task.skills.get"
        const val TASK_SKILLS = "task.skills"
        const val TASK_CREATE = "task.create"
        const val TASK_STATUS = "task.status"
        const val SLOT_TAKE = "slot.take"
        const val SLOT_STATE = "slot.state"

        const val AWAY_STATE = "away.state"
        const val AWAY_SET = "away.set"
        const val AWAY_SESSION_SET = "away.session.set"
        const val AWAY_AGENT_SET = "away.agent.set"
        const val AWAY_MUTE_ACK = "away.mute.ack"

        const val MARKS_STATE = "marks.state"
        const val SESSION_EDIT = "session.edit"
        const val SESSION_EDIT_RESULT = "session.edit.result"

        const val TODO_PROJECTS_GET = "todo.projects.get"
        const val TODO_PROJECTS = "todo.projects"
        const val TODO_LIST_GET = "todo.list.get"
        const val TODO_LIST = "todo.list"
        const val TODO_OP = "todo.op"
        const val TODO_ACK = "todo.ack"
        const val TODO_GET = "todo.get"
        const val TODO_DETAIL = "todo.detail"
        const val TODO_WATCH = "todo.watch"
        const val TODO_CHANGED = "todo.changed"

        const val HISTORY_SESSION_GET = "history.session.get"
        const val HISTORY_SESSION = "history.session"
        const val HISTORY_EXCHANGE_GET = "history.exchange.get"
        const val HISTORY_EXCHANGE = "history.exchange"

        const val ASSET_LINK_GET = "asset.link.get"
        const val ASSET_LINK = "asset.link"
        const val ASSET_HTML_GET = "asset.html.get"
        const val ASSET_HTML_CHUNK = "asset.html.chunk"
        const val ASSET_GET = "asset.get"
        const val ASSET_CHUNK = "asset.chunk"
        const val ASSET_ERROR = "asset.error"
        const val UPLOAD_BEGIN = "upload.begin"
        const val UPLOAD_CHUNK = "upload.chunk"
        const val UPLOAD_ACK = "upload.ack"
        const val UPLOAD_CANCEL = "upload.cancel"

        const val TRAFFIC_USAGE = "traffic.usage"

        const val DIRECT_REQUEST = "direct.request"
        const val DIRECT_OFFER = "direct.offer"
        const val PREVIEW_START = "preview.start"
        const val PREVIEW_READY = "preview.ready"
        const val PREVIEW_DATA = "preview.data"
        const val PREVIEW_END = "preview.end"
    }
}

/**
 * Normalizes a session title for display: trimmed, and blank counts as absent (`null`).
 */
object SessionTitle {
    fun clean(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        return trimmed.ifEmpty { null }
    }
}

/**
 * Retained plaintext presence message published to `ah/{user}/s/{deviceId}` (and used as MQTT LWT).
 */
@Serializable
data class Presence(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val o: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val t: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val r: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val fg: Int = 0,
    val e: String? = null,
    val u: String? = null,
)

/**
 * `ahpair1.` + base64url(JSON): everything a phone needs to pair with a Mac (also encoded in QR codes).
 */
@Serializable
data class PairCode(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val v: Int,
    val h: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val p: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val w: Int,
    val u: String,
    val pw: String,
    val r: String,
    val m: String,
    val mn: String,
    val t: String,
    val ts: String,
    val ek: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val x: Long,
    val dm: Boolean = false,
    val dh: List<String> = emptyList(),
    val dp: Int = 0,
    val df: String? = null,
) {
    val isDirect: Boolean get() = dm

    fun encode(): String {
        val jsonBytes = AhJson.encodeToString(serializer(), this).toByteArray(Charsets.UTF_8)
        return PREFIX + Bytes.b64u(jsonBytes)
    }

    companion object {
        const val PREFIX = "ahpair1."

        fun decode(text: String): PairCode? {
            val trimmed = text.trim()
            if (!trimmed.startsWith(PREFIX)) return null
            val bytes = Bytes.b64uDecode(trimmed.substring(PREFIX.length)) ?: return null
            return try {
                AhJson.decodeFromString(serializer(), bytes.toString(Charsets.UTF_8))
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Encrypted plaintext carried inside a push notification payload.
 */
@Serializable
data class PushPlain(
    val eid: String? = null,
    val k: String,
    val rid: String? = null,
    val mac: String,
    val agent: String,
    val project: String,
    val session: String? = null,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ts: Long,
) {
    data class HeaderLines(val title: String, val subtitle: String)

    /**
     * Two header lines displayed above the notification body.
     * When a non-blank session title is present, it leads and the Mac name is placed last so narrow
     * notifications truncate the Mac name first.
     */
    val headerLines: HeaderLines
        get() {
            val who = listOf(agent, project).filter { it.isNotEmpty() }.joinToString(" · ")
            val title = SessionTitle.clean(session)
            if (title != null) {
                return HeaderLines(
                    title = title,
                    subtitle = listOf(who, mac).filter { it.isNotEmpty() }.joinToString(" · "),
                )
            }
            return HeaderLines(
                title = who.ifEmpty { mac },
                subtitle = if (who.isEmpty()) "" else mac,
            )
        }
}
