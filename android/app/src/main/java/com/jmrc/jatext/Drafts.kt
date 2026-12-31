package com.jmrc.jatext

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf

/**
 * Unsent message text per conversation, kept on the device so a draft survives leaving the chat
 * and closing the app. The conversation list shows it as "Draft: ...". Compose reads the map,
 * so the list updates as the text changes.
 */
object Drafts {
    private val texts = mutableStateMapOf<String, String>()
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("jatext-drafts", Context.MODE_PRIVATE)
        prefs = p
        p.all.forEach { (id, value) -> (value as? String)?.let { texts[id] = it } }
    }

    fun get(conversationId: String): String = texts[conversationId].orEmpty()

    fun set(conversationId: String, text: String) {
        if (text.isBlank()) texts.remove(conversationId) else texts[conversationId] = text
        val p = prefs ?: return
        val editor = p.edit()
        if (text.isBlank()) editor.remove(conversationId) else editor.putString(conversationId, text)
        editor.apply()
    }
}
