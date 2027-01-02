package com.jmrc.jatext

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.ExternalAuthAction
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

// Same project as the web app. The anon key is public by design; row level
// security on the database does the protection.
const val SUPABASE_URL = "https://nhkiigaccmglmhondghp.supabase.co"
const val SUPABASE_ANON_KEY =
    "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im5oa2lpZ2FjY21nbG1ob25kZ2hwIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTg0NTEwMjgsImV4cCI6MjExNDAyNzAyOH0.hs9R9-e4RNImrTwYys3wg7VlrJTsgBpeNGDnGoF8_3c"
const val APP_SCHEME = "com.jmrc.jatext"
const val APP_HOST = "login-callback"
const val APP_REDIRECT = "$APP_SCHEME://$APP_HOST"

val supabase = createSupabaseClient(
    supabaseUrl = SUPABASE_URL,
    supabaseKey = SUPABASE_ANON_KEY,
) {
    install(Auth) {
        scheme = APP_SCHEME
        host = APP_HOST
        // Google sign-in opens in a Custom Tab, not the external browser.
        defaultExternalAuthAction = ExternalAuthAction.CustomTabs()
    }
    install(Postgrest)
    install(Realtime)
    install(Storage)
    install(Functions)
}

// Rows mirror the tables in supabase/schema.sql. Every nullable column has a
// default so partial selects still decode.

@Serializable
data class ProfileRow(
    val id: String,
    val full_name: String? = null,
    val email: String? = null,
    val avatar_url: String? = null,
    val username: String? = null,
    val username_changed_at: String? = null,
    val bio: String? = null,
    val pronouns: String? = null,
    val banner_url: String? = null,
    val custom_status: String? = null,
    /** Chat bubble style the person picked (null = default blue). */
    val bubble_style: String? = null,
)

/** The other person's receipt marks in a chat. Times are server ISO strings. */
@Serializable
data class ParticipantMarks(
    val conversation_id: String? = null,
    val user_id: String? = null,
    val last_delivered_at: String? = null,
    val last_read_at: String? = null,
)

@Serializable
data class ParticipantRow(
    val conversation_id: String,
    val user_id: String,
    /** Set when I deleted this chat for me. Cleared again when someone writes to it. */
    val hidden_at: String? = null,
)

@Serializable
data class ConversationRow(
    val id: String,
    val last_message_at: String,
    /** Chat theme shared by both people. */
    val theme_key: String = "default",
    val theme_url: String? = null,
)

@Serializable
data class MessageRow(
    val id: String,
    val conversation_id: String? = null,
    val sender_id: String,
    val content: String,
    val created_at: String,
    val reply_to: String? = null,
    /** Set when the sender unsent the message for everyone; content is empty then. */
    val unsent_at: String? = null,
    val is_forwarded: Boolean = false,
    val attachments: List<AttachmentRow>? = null,
    /** Poll question and options; votes are in poll_votes. */
    val poll: PollData? = null,
    /** Bubble style copied on send (null = default blue). */
    val bubble_style: String? = null,
)

/** Reads create_poll's row; unknown columns are ignored. */
private val pollJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

@Serializable
data class HiddenRow(val message_id: String)

@Serializable
data class HideInsert(val user_id: String, val message_id: String)

@Serializable
data class PinRow(val message_id: String, val created_at: String? = null)

@Serializable
data class PinInsert(val user_id: String, val message_id: String)

@Serializable
data class StarRow(val message_id: String, val created_at: String? = null)

@Serializable
data class StarInsert(val user_id: String, val message_id: String)

/** One starred message for the Settings list. */
data class StarredMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val content: String,
    val createdAt: String,
    val starredAt: String,
)

@Serializable
data class NotificationRow(
    val id: String,
    val title: String,
    val body: String = "",
    val created_at: String,
)

@Serializable
data class AnnouncementRow(
    val id: String,
    val title: String,
    val body: String = "",
    val created_at: String,
    /** The moderator who sent it, shown as the owner with an OWNER badge. */
    val owner: PersonRef? = null,
)

@Serializable
data class DismissalRow(val announcement_id: String)

@Serializable
data class DismissalInsert(val user_id: String, val announcement_id: String)

/** Name and avatar fields of a profile embedded in a report or announcement row. */
@Serializable
data class PersonRef(
    val full_name: String? = null,
    val username: String? = null,
    val email: String? = null,
    val avatar_url: String? = null,
)

@Serializable
data class ReportRow(
    val id: String,
    val content: String,
    val created_at: String,
    val status: String = "open",
    val resolution: String? = null,
    /** "message" for a reported message, "user" for a reported person. */
    val kind: String = "message",
    /** Optional image the reporter attached as evidence. */
    val attachment_url: String? = null,
    val reporter: PersonRef? = null,
    val reported: PersonRef? = null,
)
@Serializable
data class BlockIdRow(val blocked_id: String)
/** A blocked person for the Settings list. */
@Serializable
data class BlockedRow(
    val blocked_id: String,
    val blocked: PersonRef? = null,
)

@Serializable
data class SanctionRow(val kind: String, val expires_at: String)

@Serializable
data class FriendRow(val friend_id: String)

@Serializable
data class FriendRequestRow(
    val id: String,
    val sender_id: String,
    val receiver_id: String,
    val status: String,
)

@Serializable
data class NewMessage(
    val conversation_id: String,
    val sender_id: String,
    val content: String,
    val reply_to: String? = null,
    val is_forwarded: Boolean = false,
    val bubble_style: String? = null,
)

object Repo {
    suspend fun profile(uid: String): ProfileRow? =
        supabase.from("profiles").select { filter { eq("id", uid) } }.decodeSingleOrNull<ProfileRow>()

    suspend fun upsertProfile(row: ProfileRow) {
        supabase.from("profiles").upsert(row)
    }

    /** Partial update: only the keys in [fields] are touched. */
    /** Save the chat bubble style on my profile; null goes back to the default blue. */
    suspend fun setBubbleStyle(uid: String, key: String?) {
        updateProfile(uid, buildJsonObject { put("bubble_style", key) })
    }

    suspend fun updateProfile(uid: String, fields: JsonObject) {
        supabase.from("profiles").update(fields) { filter { eq("id", uid) } }
    }

    suspend fun profilesIn(ids: List<String>): List<ProfileRow> =
        if (ids.isEmpty()) emptyList()
        else supabase.from("profiles").select { filter { isIn("id", ids) } }.decodeList<ProfileRow>()

    suspend fun participants(): List<ParticipantRow> =
        supabase.from("conversation_participants").select().decodeList<ParticipantRow>()

    suspend fun conversations(ids: List<String>): List<ConversationRow> =
        supabase.from("conversations").select { filter { isIn("id", ids) } }.decodeList<ConversationRow>()

    suspend fun recentMessages(ids: List<String>): List<MessageRow> =
        supabase.from("messages").select {
            filter { isIn("conversation_id", ids) }
            order("created_at", Order.DESCENDING)
            limit(500)
        }.decodeList<MessageRow>()

    /** Newest 500 messages, returned oldest first. (Ascending + limit gave the oldest 500.) */
    suspend fun messages(conversationId: String): List<MessageRow> =
        supabase.from("messages").select {
            filter { eq("conversation_id", conversationId) }
            order("created_at", Order.DESCENDING)
            limit(500)
        }.decodeList<MessageRow>().reversed()

    /** Messages at or after [since] (inclusive; duplicates are dropped by id on the client). */
    /** Creates a poll (2 to 10 options). The database checks the rules and returns the message. */
    /**
     * Creates a poll. create_poll returns one messages row; PostgREST may send it as an object
     * or as a one-item array, so read the raw JSON and accept both instead of assuming a shape.
     */
    suspend fun createPoll(
        conversationId: String,
        question: String,
        options: List<String>,
        endsAt: String? = null,
    ): MessageRow {
        val raw = supabase.postgrest.rpc("create_poll", buildJsonObject {
            put("p_conversation", conversationId)
            put("p_question", question)
            put("p_options", JsonArray(options.map { JsonPrimitive(it) }))
            put("p_ends_at", endsAt)
        }).decodeAs<JsonElement>()
        val obj = (raw as? JsonArray)?.firstOrNull()?.jsonObject ?: raw.jsonObject
        val row = pollJson.decodeFromJsonElement<MessageRow>(obj)
        Push.notifyRecipients(row.id)
        return row
    }

    /** Ends a poll you sent now. Everyone in the chat sees it ended on their next refresh or realtime update. */
    suspend fun endPoll(messageId: String) {
        supabase.postgrest.rpc("end_poll", buildJsonObject {
            put("p_message", messageId)
        })
    }

    /** Current poll bodies, to pick up an early end. */
    suspend fun pollEndings(messageIds: List<String>): List<PollEndRow> =
        if (messageIds.isEmpty()) emptyList()
        else supabase.from("messages").select(Columns.raw("id, poll")) {
            filter { isIn("id", messageIds) }
        }.decodeList<PollEndRow>()

    /** One vote per person; a second tap leaves the first vote in place. */
    suspend fun votePoll(messageId: String, option: Int) {
        supabase.postgrest.rpc("vote_poll", buildJsonObject {
            put("p_message", messageId)
            put("p_option", option)
        })
    }

    /** Votes for these polls. Only people in the chat can read them. */
    suspend fun pollVotes(messageIds: List<String>): List<PollVoteRow> =
        if (messageIds.isEmpty()) emptyList()
        else supabase.from("poll_votes").select { filter { isIn("message_id", messageIds) } }.decodeList<PollVoteRow>()

    suspend fun messagesSince(conversationId: String, since: String?): List<MessageRow> =
        supabase.from("messages").select {
            filter {
                eq("conversation_id", conversationId)
                if (since != null) gte("created_at", since)
            }
            order("created_at", Order.ASCENDING)
            limit(100)
        }.decodeList<MessageRow>()

    /** The other person's delivered and read marks in a chat. */
    suspend fun otherMarks(conversationId: String, meId: String): ParticipantMarks? =
        supabase.from("conversation_participants").select(
            Columns.raw("conversation_id, user_id, last_delivered_at, last_read_at")
        ) {
            filter {
                eq("conversation_id", conversationId)
                neq("user_id", meId)
            }
        }.decodeSingleOrNull<ParticipantMarks>()

    /** I have the chat open: everything in it has been read (and delivered). */
    suspend fun markRead(conversationId: String) {
        supabase.postgrest.rpc("mark_read", buildJsonObject { put("p_conv", conversationId) })
    }

    /** A message reached this device. Null means every chat (app start). */
    suspend fun markDelivered(conversationId: String?) {
        supabase.postgrest.rpc("mark_delivered", buildJsonObject { put("p_conv", conversationId) })
    }

    suspend fun sendMessage(
        conversationId: String,
        senderId: String,
        content: String,
        replyTo: String? = null,
        forwarded: Boolean = false,
        bubbleStyle: String? = null,
    ): MessageRow =
        supabase.from("messages")
            .insert(NewMessage(conversationId, senderId, content, replyTo, forwarded, bubbleStyle)) { select() }
            .decodeSingle<MessageRow>()
            .also { Push.notifyRecipients(it.id) }

    /** Unsend for everyone: the row stays, its content is cleared, and every user sees the notice. */
    suspend fun unsendMessage(id: String) {
        supabase.postgrest.rpc("unsend_message", buildJsonObject { put("p_message", id) })
    }

    /** Undo an unsend within the database's 60-second window; [content] is the original text. */
    suspend fun restoreMessage(id: String, content: String) {
        supabase.postgrest.rpc("restore_message", buildJsonObject {
            put("p_message", id)
            put("p_content", content)
        })
    }

    /** Ids I have unsent just for me. */
    suspend fun hiddenIds(): List<String> =
        supabase.from("message_hides").select().decodeList<HiddenRow>().map { it.message_id }

    /** Unsend for me only. */
    suspend fun hideMessages(uid: String, ids: List<String>) {
        if (ids.isEmpty()) return
        supabase.from("message_hides").insert(ids.map { HideInsert(uid, it) })
    }

    /** My pinned message ids, newest pin first. RLS limits this to my own pins. */
    suspend fun pinnedIds(): List<String> =
        supabase.from("message_pins").select { order("created_at", Order.DESCENDING) }
            .decodeList<PinRow>().map { it.message_id }

    /** Pin for me only. Other people in the chat never see it. */
    suspend fun pin(uid: String, messageId: String) {
        supabase.from("message_pins").insert(PinInsert(uid, messageId))
    }

    suspend fun unpin(uid: String, messageId: String) {
        supabase.from("message_pins").delete {
            filter {
                eq("user_id", uid)
                eq("message_id", messageId)
            }
        }
    }

    /** My starred message ids, newest star first. */
    suspend fun starredIds(): List<String> =
        supabase.from("message_stars").select { order("created_at", Order.DESCENDING) }
            .decodeList<StarRow>().map { it.message_id }

    suspend fun star(uid: String, messageId: String) {
        supabase.from("message_stars").insert(StarInsert(uid, messageId))
    }

    suspend fun unstar(uid: String, messageId: String) {
        supabase.from("message_stars").delete {
            filter {
                eq("user_id", uid)
                eq("message_id", messageId)
            }
        }
    }

    /**
     * My starred messages, newest star first. A message removed for everyone is gone
     * (its star cascades), and one I unsent for myself is dropped here.
     */
    suspend fun starredMessages(): List<StarredMessage> {
        val stars = supabase.from("message_stars").select { order("created_at", Order.DESCENDING) }
            .decodeList<StarRow>()
        if (stars.isEmpty()) return emptyList()
        val ids = stars.map { it.message_id }
        val messages = supabase.from("messages").select { filter { isIn("id", ids) } }
            .decodeList<MessageRow>().associateBy { it.id }
        val hidden = supabase.from("message_hides").select { filter { isIn("message_id", ids) } }
            .decodeList<HiddenRow>().map { it.message_id }.toSet()
        return stars.mapNotNull { s ->
            val m = messages[s.message_id] ?: return@mapNotNull null
            if (s.message_id in hidden || m.conversation_id == null || m.unsent_at != null) {
                return@mapNotNull null
            }
            StarredMessage(
                id = m.id,
                conversationId = m.conversation_id,
                senderId = m.sender_id,
                content = m.content,
                createdAt = m.created_at,
                starredAt = s.created_at.orEmpty(),
            )
        }
    }

    // ---- Reports, sanctions, inbox, announcements -----------------------

    /** True only for the moderator account. The database decides. */
    suspend fun isModerator(): Boolean =
        supabase.postgrest.rpc("is_moderator").decodeAs<Boolean>()

    /** Report another person's message. The database notifies me. Already reported is a no-op. */
    suspend fun reportMessage(messageId: String) {
        supabase.postgrest.rpc("report_message", buildJsonObject { put("p_message", messageId) })
    }

    /** Moderator action. [sanction] is "none", "timeout", or "ban". [amount] and [unit] apply to timeouts and bans. */
    suspend fun moderateReport(
        reportId: String,
        takedown: Boolean,
        sanction: String,
        amount: Int?,
        unit: String?,
    ) {
        supabase.postgrest.rpc("moderate_report", buildJsonObject {
            put("p_report", reportId)
            put("p_takedown", takedown)
            put("p_sanction", sanction)
            put("p_amount", amount)
            put("p_unit", unit)
        })
    }

    /** Block a person. Their messages go out of my view, and I cannot send in our shared chats. */
    suspend fun block(uid: String) {
        supabase.postgrest.rpc("block_user", buildJsonObject { put("p_user", uid) })
    }

    suspend fun unblock(uid: String) {
        supabase.postgrest.rpc("unblock_user", buildJsonObject { put("p_user", uid) })
    }

    /** True when I have blocked [uid]. */
    suspend fun isBlocked(uid: String): Boolean =
        supabase.from("user_blocks").select(Columns.raw("blocked_id")) {
            filter { eq("blocked_id", uid) }
        }.decodeList<BlockIdRow>().isNotEmpty()

    /** People I have blocked, newest first. */
    suspend fun blockedUsers(): List<BlockedRow> =
        supabase.from("user_blocks").select(
            Columns.raw("blocked_id, blocked:profiles!blocked_id(full_name, username, email, avatar_url)")
        ) {
            order("created_at", Order.DESCENDING)
        }.decodeList<BlockedRow>()

    /** Report a person. [reason] needs 10 to 200 words; the database checks it too. */
    suspend fun reportUser(uid: String, reason: String, attachment: String?) {
        supabase.postgrest.rpc("report_user", buildJsonObject {
            put("p_user", uid)
            put("p_reason", reason)
            put("p_attachment", attachment)
        })
    }

    /** Uploads a report's image to the report-attachments bucket, in my own folder. Returns its public URL. */
    suspend fun uploadReportImage(uid: String, bytes: ByteArray, mime: String): String {
        val ext = mime.substringAfter('/', "jpg").filter { it.isLetterOrDigit() }.ifEmpty { "jpg" }
        val path = "$uid/${java.util.UUID.randomUUID()}.$ext"
        supabase.storage.from("report-attachments").upload(path, bytes) {
            contentType = ContentType.parse(mime)
        }
        return supabase.storage.from("report-attachments").publicUrl(path)
    }

    /** Sets the chat theme for both people. [url] is set only for an album image. */
    suspend fun setChatTheme(convId: String, key: String, url: String?) {
        supabase.postgrest.rpc("set_chat_theme", buildJsonObject {
            put("p_conv", convId)
            put("p_key", key)
            put("p_url", url?.let { JsonPrimitive(it) } ?: JsonNull)
        })
    }

    /** Uploads an album image for a chat theme, in my own folder. Returns its public URL. */
    suspend fun uploadChatTheme(uid: String, bytes: ByteArray, mime: String): String {
        val ext = mime.substringAfter('/', "jpg").filter { it.isLetterOrDigit() }.ifEmpty { "jpg" }
        val path = "$uid/${java.util.UUID.randomUUID()}.$ext"
        supabase.storage.from("chat-themes").upload(path, bytes) {
            contentType = ContentType.parse(mime)
        }
        return supabase.storage.from("chat-themes").publicUrl(path)
    }

    /** Clear chat, for me only: hides every message in the conversation from my side. The chat stays. */
    suspend fun clearConversation(id: String) {
        supabase.postgrest.rpc("clear_conversation", buildJsonObject { put("p_conv", id) })
    }

    /** Delete chat, for me only: I leave the conversation. The other person keeps it. */
    suspend fun deleteConversation(id: String) {
        supabase.postgrest.rpc("delete_conversation", buildJsonObject { put("p_conv", id) })
    }

    /** Moderator: announcement for every user's inbox. */
    suspend fun sendAnnouncement(title: String, body: String) {
        supabase.postgrest.rpc("send_announcement", buildJsonObject {
            put("p_title", title)
            put("p_body", body)
        })
    }

    /** Open reports only. A resolved report leaves the list. */
    suspend fun reports(): List<ReportRow> =
        supabase.from("message_reports").select(
            Columns.raw(
                "id, content, created_at, status, resolution, kind, attachment_url, " +
                    "reporter:profiles!reporter_id(full_name, username, email, avatar_url), " +
                    "reported:profiles!reported_user_id(full_name, username, email, avatar_url)"
            )
        ) {
            filter { eq("status", "open") }
            order("created_at", Order.DESCENDING)
            limit(200)
        }.decodeList<ReportRow>()

    suspend fun notifications(): List<NotificationRow> =
        supabase.from("notifications").select {
            order("created_at", Order.DESCENDING)
            limit(200)
        }.decodeList<NotificationRow>()

    suspend fun announcements(): List<AnnouncementRow> =
        supabase.from("announcements").select(
            Columns.raw(
                "id, title, body, created_at, " +
                    "owner:profiles!created_by(full_name, username, email, avatar_url)"
            )
        ) {
            order("created_at", Order.DESCENDING)
            limit(100)
        }.decodeList<AnnouncementRow>()

    /** Opening an item marks it read. [kind] is "notice" or "announcement". */
    suspend fun markInboxRead(kind: String, id: String) {
        supabase.postgrest.rpc("mark_inbox_read", buildJsonObject {
            put("p_kind", kind)
            put("p_id", id)
        })
    }

    /** Unread notices plus announcements I have neither read nor deleted. */
    suspend fun inboxUnreadCount(): Int =
        supabase.postgrest.rpc("inbox_unread_count").decodeAs<Int>()

    suspend fun dismissedAnnouncementIds(): List<String> =
        supabase.from("announcement_dismissals").select().decodeList<DismissalRow>()
            .map { it.announcement_id }

    suspend fun deleteNotification(id: String) {
        supabase.from("notifications").delete { filter { eq("id", id) } }
    }

    /** Hides an announcement for me only. */
    suspend fun dismissAnnouncement(uid: String, announcementId: String) {
        supabase.from("announcement_dismissals").insert(DismissalInsert(uid, announcementId))
    }

    /** My active timeout or ban, if any. */
    suspend fun activeSanction(): SanctionRow? =
        supabase.from("user_sanctions").select {
            filter { gt("expires_at", java.time.OffsetDateTime.now().toString()) }
            order("expires_at", Order.DESCENDING)
            limit(1)
        }.decodeList<SanctionRow>().firstOrNull()

    suspend fun pendingRequestCount(uid: String): Int =
        supabase.from("friend_requests").select {
            filter {
                eq("receiver_id", uid)
                eq("status", "pending")
            }
        }.decodeList<FriendRequestRow>().size

    /** Pending requests I sent or received (RLS already limits the rows). */
    suspend fun pendingRequests(): List<FriendRequestRow> =
        supabase.from("friend_requests").select { filter { eq("status", "pending") } }
            .decodeList<FriendRequestRow>()

    suspend fun friendIds(uid: String): List<String> =
        supabase.from("friends").select { filter { eq("user_id", uid) } }
            .decodeList<FriendRow>().map { it.friend_id }

    suspend fun search(term: String, meId: String): List<ProfileRow> {
        // Keep the value safe inside the PostgREST or() filter syntax.
        val q = term.filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '.' || it == '@' || it == '-' }
        return supabase.from("profiles").select {
            filter {
                or {
                    ilike("full_name", "%$q%")
                    ilike("username", "%$q%")
                    ilike("email", "%$q%")
                }
                neq("id", meId)
            }
            limit(12)
        }.decodeList<ProfileRow>()
    }

    suspend fun sendRequest(receiverId: String) {
        supabase.postgrest.rpc("send_friend_request", buildJsonObject { put("p_receiver", receiverId) })
    }

    suspend fun respond(requestId: String, accept: Boolean) {
        supabase.postgrest.rpc("respond_friend_request", buildJsonObject {
            put("p_request", requestId)
            put("p_accept", accept)
        })
    }

    suspend fun deleteRequest(requestId: String) {
        supabase.from("friend_requests").delete { filter { eq("id", requestId) } }
    }

    suspend fun openConversation(otherId: String): String =
        supabase.postgrest.rpc("get_or_create_conversation", buildJsonObject { put("other_user", otherId) })
            .decodeAs<String>()

    suspend fun setUsername(name: String) {
        supabase.postgrest.rpc("set_username", buildJsonObject { put("p_username", name) })
    }

    /** Uploads to the public avatars bucket and returns a cache-busted URL. */
    suspend fun uploadImage(uid: String, kind: String, bytes: ByteArray, mime: String): String {
        val path = "$uid/$kind"
        supabase.storage.from("avatars").upload(path, bytes) {
            upsert = true
            contentType = ContentType.parse(mime)
        }
        return supabase.storage.from("avatars").publicUrl(path) + "?v=" + System.currentTimeMillis()
    }
}
