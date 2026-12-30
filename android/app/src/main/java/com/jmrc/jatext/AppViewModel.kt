package com.jmrc.jatext

import android.app.Application
import android.content.Intent
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.filter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class ConvUi(
    val id: String,
    val lastAt: String,
    val other: ProfileRow,
    val last: MessageRow?,
    /** Chat theme key ("default", a preset key, or "custom"). */
    val themeKey: String = "default",
    /** Saved album image for a custom theme. */
    val themeUrl: String? = null,
)

enum class AuthState { Loading, SignedOut, SignedIn }

/** Asks the chat for [convId] to scroll to [messageId] once. [nonce] makes repeat jumps fire. */
data class JumpTo(val convId: String, val messageId: String, val nonce: Long = System.nanoTime())

/** App-wide state: session, the conversation list, and live updates. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("jatext", 0)
    val updater = Updater(app, viewModelScope)

    var auth by mutableStateOf(AuthState.Loading)
    var me by mutableStateOf<ProfileRow?>(null)
    val convs = mutableStateListOf<ConvUi>()
    var requestCount by mutableIntStateOf(0)
    var activeId by mutableStateOf<String?>(null)
    var jump by mutableStateOf<JumpTo?>(null)
    var themePref by mutableStateOf(prefs.getString("theme", "auto") ?: "auto")

    private var rtJob: Job? = null

    init {
        // Every time the socket connects, hand it the current token. Re-joins after a
        // reconnect or a token refresh would otherwise use an old or anon token.
        viewModelScope.launch {
            supabase.realtime.status
                .filter { it == Realtime.Status.CONNECTED }
                .collect { runCatching { supabase.realtime.setAuth() } }
        }
        // Session state drives the whole app: signed in loads data, signed out shows login.
        viewModelScope.launch {
            supabase.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        runCatching { supabase.realtime.setAuth(status.session.accessToken) }
                        refresh()
                        Push.register(getApplication<Application>())
                    }
                    is SessionStatus.NotAuthenticated -> {
                        rtJob?.cancel()
                        rtJob = null
                        me = null
                        convs.clear()
                        auth = AuthState.SignedOut
                    }
                    else -> {}
                }
            }
        }
    }

    fun isDark(system: Boolean): Boolean = when (themePref) {
        "dark" -> true
        "light" -> false
        else -> system
    }

    fun setTheme(pref: String) {
        themePref = pref
        prefs.edit().putString("theme", pref).apply()
    }

    suspend fun refresh() {
        val user = supabase.auth.currentUserOrNull()
        if (user == null) {
            auth = AuthState.SignedOut
            return
        }
        val meta = runCatching { user.userMetadata }.getOrNull()
        fun metaText(key: String): String? =
            runCatching { meta?.get(key)?.toString()?.trim('"') }.getOrNull()

        loadAll(
            uid = user.id,
            email = user.email.orEmpty(),
            fallbackName = metaText("full_name") ?: metaText("name"),
            fallbackAvatar = metaText("avatar_url") ?: metaText("picture"),
        )
        auth = AuthState.SignedIn
        startRealtime()
    }

    /** Loads my profile, every conversation with its last message, and the request count. */
    suspend fun loadAll(uid: String, email: String, fallbackName: String?, fallbackAvatar: String?) {
        var profile = Repo.profile(uid)
        if (profile == null) {
            profile = ProfileRow(id = uid, full_name = fallbackName ?: "", email = email, avatar_url = fallbackAvatar ?: "")
            runCatching { Repo.upsertProfile(profile) }
        }
        me = profile

        val rows = Repo.participants()
        // Chats I deleted stay out of my list until someone writes to them again.
        val hiddenForMe = rows.filter { it.user_id == uid && it.hidden_at != null }
            .map { it.conversation_id }.toSet()
        val ids = rows.map { it.conversation_id }.distinct().filter { it !in hiddenForMe }
        val loaded = mutableListOf<ConvUi>()
        if (ids.isNotEmpty()) {
            val convRows = Repo.conversations(ids)
            val msgs = Repo.recentMessages(ids)
            val others = rows.filter { it.user_id != uid }.map { it.user_id }.distinct()
            val profMap = Repo.profilesIn(others).associateBy { it.id }

            // Messages I cleared or unsent for me must not show as the preview.
            val hiddenByMe = runCatching { Repo.hiddenIds() }.getOrDefault(emptyList()).toSet()
            val lastMap = HashMap<String, MessageRow>()
            for (m in msgs) {
                if (m.id in hiddenByMe) continue
                val cid = m.conversation_id ?: continue
                if (!lastMap.containsKey(cid)) lastMap[cid] = m
            }

            for (id in ids) {
                val otherRow = rows.firstOrNull { it.conversation_id == id && it.user_id != uid } ?: continue
                val other = profMap[otherRow.user_id] ?: ProfileRow(id = otherRow.user_id)
                val last = lastMap[id]
                val convRow = convRows.firstOrNull { it.id == id }
                val lastAt = convRow?.last_message_at
                    ?: last?.created_at
                    ?: java.time.OffsetDateTime.now().toString()
                loaded += ConvUi(
                    id = id,
                    lastAt = lastAt,
                    other = other,
                    last = last,
                    themeKey = convRow?.theme_key ?: "default",
                    themeUrl = convRow?.theme_url,
                )
            }
            loaded.sortByDescending { parseMs(it.lastAt) }
        }
        convs.clear()
        convs.addAll(loaded)
        requestCount = Repo.pendingRequestCount(uid)
    }

    /** Re-pulls the list after a friend or conversation change. */
    fun reload() {
        val uid = me?.id ?: return
        viewModelScope.launch {
            runCatching { loadAll(uid, me?.email.orEmpty(), me?.full_name, me?.avatar_url) }
        }
    }

    fun refreshRequestCount() {
        val uid = me?.id ?: return
        viewModelScope.launch {
            runCatching { requestCount = Repo.pendingRequestCount(uid) }
        }
    }

    /** Live sidebar: new messages re-sort the list, profile edits propagate, requests update the badge. */
    private fun startRealtime() {
        if (rtJob != null) return
        val uid = me?.id ?: return
        rtJob = viewModelScope.launch {
            val ch = supabase.channel("sidebar-$uid")
            val inserts = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                table = "messages"
            }
            val profiles = ch.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
                table = "profiles"
            }
            val requests = ch.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "friend_requests"
            }
            // New notices and announcements move the Settings badge live.
            val notices = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                table = "notifications"
            }
            val announcements = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                table = "announcements"
            }
            val themes = ch.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
                table = "conversations"
            }
            launch {
                inserts.collect { action ->
                    val m = action.decodeRecord<MessageRow>()
                    // Someone else's message reached this device: delivered for them.
                    if (m.sender_id != uid) m.conversation_id?.let { cid -> runCatching { Repo.markDelivered(cid) } }
                    onIncomingMessage(m)
                }
            }
            launch {
                profiles.collect { action ->
                    onProfileUpdate(action.decodeRecord<ProfileRow>())
                }
            }
            launch {
                requests.collect { refreshRequestCount() }
            }
            launch {
                notices.collect { InboxState.refresh() }
            }
            // A theme set by either person updates the list and the open chat live.
            launch {
                themes.collect { action ->
                    val c = action.decodeRecord<ConversationRow>()
                    applyTheme(c.id, c.theme_key, c.theme_url)
                }
            }
            launch {
                announcements.collect { InboxState.refresh() }
            }
            // Opening the app means everything waiting for me has reached this device.
            runCatching { Repo.markDelivered(null) }
            // Presence: online while the app is open, offline when it leaves the foreground.
            launch { PresenceControl.run(uid) }
            ch.subscribe()
        }
    }

    /** Shows a chat's theme in the list and in the open chat. */
    fun applyTheme(convId: String, key: String, url: String?) {
        val idx = convs.indexOfFirst { it.id == convId }
        if (idx >= 0) convs[idx] = convs[idx].copy(themeKey = key, themeUrl = url)
    }

    private fun onIncomingMessage(m: MessageRow) {
        val idx = convs.indexOfFirst { it.id == m.conversation_id }
        if (idx < 0) {
            reload()
            return
        }
        val updated = convs[idx].copy(lastAt = m.created_at, last = m)
        convs.removeAt(idx)
        convs.add(0, updated)
        convs.sortByDescending { parseMs(it.lastAt) }
    }

    private fun onProfileUpdate(p: ProfileRow) {
        if (me?.id == p.id) me = p
        for (i in convs.indices) {
            if (convs[i].other.id == p.id) convs[i] = convs[i].copy(other = p)
        }
    }

    fun updateMe(profile: ProfileRow) {
        me = profile
    }

    /** Google returns to com.jmrc.jatext://login-callback; supabase-kt stores the session from it. */
    fun handleDeeplink(intent: Intent?) {
        if (intent?.data?.scheme != APP_SCHEME) return
        viewModelScope.launch {
            runCatching { supabase.handleDeeplinks(intent) }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            // Stop this device getting the account's notifications. Capped so sign-out never hangs on FCM.
            withTimeoutOrNull(4_000) { Push.unregister() }
            runCatching { supabase.auth.signOut() }
            // sessionStatus emits NotAuthenticated and the collector resets state.
        }
    }
}
