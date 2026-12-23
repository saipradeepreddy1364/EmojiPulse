package com.emojipulse.app.emojipulse

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class PulseSettings(
    val enabled: Boolean,
    val allApps: Boolean,
    val allowedPackages: Set<String>,
    val skipEditable: Boolean,
    val insideChatOnly: Boolean,
    val reactionsOnly: Boolean,
    val intensity: String,
    val sizeScale: String,
    val cooldownMs: Long,
    val customRules: Map<String, String>
)

object EmojiPulseConfig {
    private const val PREFS_NAME = "emojipulse_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ALL_APPS = "all_apps"
    private const val KEY_ALLOWED_PACKAGES = "allowed_packages"
    private const val KEY_SKIP_EDITABLE = "skip_editable"
    private const val KEY_INSIDE_CHAT_ONLY = "inside_chat_only"
    private const val KEY_REACTIONS_ONLY = "reactions_only"
    private const val KEY_INTENSITY = "intensity"
    private const val KEY_SIZE_SCALE = "size_scale"
    private const val KEY_COOLDOWN_MS = "cooldown_ms"
    private const val KEY_CUSTOM_RULES = "custom_rules"
    private const val KEY_RECENT_EVENTS = "recent_events"
    private const val MAX_RECENT_EVENTS = 20

    val DEFAULT_CHAT_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "org.telegram.plus",
        "com.instagram.android",
        "com.facebook.orca",
        "com.snapchat.android",
        "com.discord",
        "org.thoughtcrime.securesms",
        "com.google.android.apps.messaging",
        "com.Slack",
        "com.microsoft.teams",
        "com.twitter.android"
    )

    private val RAIN_EMOJIS = setOf(
        "❤️", "❤", "🩷", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎",
        "💕", "💞", "💓", "💗", "💖", "💘", "💝", "♥️", "♥", "🌹",
        "😢", "😭", "💧", "💦", "🌧️", "🌧", "❄️", "❄", "🌸", "🌺", "🍂"
    )

    private val BURST_EMOJIS = setOf(
        "🎉", "🎊", "🥳", "✨", "💥", "🎆", "🎇", "⭐", "🌟", "💫",
        "🍾", "🥂", "🎯", "💣", "⚡", "🌈", "🎁", "🎂", "🍰"
    )

    private val BOUNCE_EMOJIS = setOf(
        "😂", "🤣", "😀", "😃", "😄", "😁", "😆", "😊", "😍", "🤩",
        "😮", "😲", "😱", "🤯", "😜", "🤪", "🥺", "🥳",
        "👍", "👎", "👏", "🙌", "🤝", "✌️", "✌", "👌", "🫶", "💀", "☠️", "☠", "🤡"
    )

    private val RISE_EMOJIS = setOf(
        "🔥", "❤️‍🔥", "🚀", "🙏", "💯", "👑", "😎", "🎶", "🎵", "🎈",
        "🦋", "🕊️", "🕊", "💪", "😇", "🥰", "😘", "🤗"
    )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): PulseSettings {
        val p = prefs(context)
        val allowed = p.getStringSet(KEY_ALLOWED_PACKAGES, null) ?: DEFAULT_CHAT_PACKAGES
        val rulesJson = p.getString(KEY_CUSTOM_RULES, "{}") ?: "{}"
        val customRules = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(rulesJson)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                customRules[k] = obj.optString(k, "rise")
            }
        } catch (_: Exception) {
            // Keep empty map on corrupt JSON
        }

        return PulseSettings(
            enabled = p.getBoolean(KEY_ENABLED, true),
            allApps = p.getBoolean(KEY_ALL_APPS, false),
            allowedPackages = HashSet(allowed),
            skipEditable = p.getBoolean(KEY_SKIP_EDITABLE, true),
            insideChatOnly = p.getBoolean(KEY_INSIDE_CHAT_ONLY, true),
            reactionsOnly = p.getBoolean(KEY_REACTIONS_ONLY, false),
            intensity = p.getString(KEY_INTENSITY, "normal") ?: "normal",
            sizeScale = p.getString(KEY_SIZE_SCALE, "medium") ?: "medium",
            cooldownMs = p.getLong(KEY_COOLDOWN_MS, 1200L).coerceIn(250L, 10000L),
            customRules = customRules
        )
    }

    fun save(
        context: Context,
        enabled: Boolean? = null,
        allApps: Boolean? = null,
        allowedPackages: Set<String>? = null,
        skipEditable: Boolean? = null,
        insideChatOnly: Boolean? = null,
        reactionsOnly: Boolean? = null,
        intensity: String? = null,
        sizeScale: String? = null,
        cooldownMs: Long? = null,
        customRules: Map<String, String>? = null
    ) {
        val editor = prefs(context).edit()
        enabled?.let { editor.putBoolean(KEY_ENABLED, it) }
        allApps?.let { editor.putBoolean(KEY_ALL_APPS, it) }
        allowedPackages?.let { editor.putStringSet(KEY_ALLOWED_PACKAGES, HashSet(it)) }
        skipEditable?.let { editor.putBoolean(KEY_SKIP_EDITABLE, it) }
        insideChatOnly?.let { editor.putBoolean(KEY_INSIDE_CHAT_ONLY, it) }
        reactionsOnly?.let { editor.putBoolean(KEY_REACTIONS_ONLY, it) }
        intensity?.let { editor.putString(KEY_INTENSITY, it) }
        sizeScale?.let { editor.putString(KEY_SIZE_SCALE, it) }
        cooldownMs?.let { editor.putLong(KEY_COOLDOWN_MS, it.coerceIn(250L, 10000L)) }
        customRules?.let { rules ->
            val obj = JSONObject()
            for ((emoji, style) in rules) {
                if (emoji.isNotBlank() && isValidStyle(style)) {
                    obj.put(emoji.trim(), style)
                }
            }
            editor.putString(KEY_CUSTOM_RULES, obj.toString())
        }
        editor.apply()
    }

    fun isValidStyle(style: String): Boolean =
        style == "rain" || style == "burst" || style == "bounce" || style == "rise"

    fun resolveStyle(emoji: String, customRules: Map<String, String>): String {
        val normalized = emoji.replace("\uFE0F", "")
        customRules[emoji]?.let { if (isValidStyle(it)) return it }
        customRules[normalized]?.let { if (isValidStyle(it)) return it }

        if (emoji in RAIN_EMOJIS || normalized in RAIN_EMOJIS) return "rain"
        if (emoji in BURST_EMOJIS || normalized in BURST_EMOJIS) return "burst"
        if (emoji in BOUNCE_EMOJIS || normalized in BOUNCE_EMOJIS) return "bounce"
        if (emoji in RISE_EMOJIS || normalized in RISE_EMOJIS) return "rise"
        return "rise"
    }

    fun recordRecentEvent(
        context: Context,
        emoji: String,
        packageName: String,
        appLabel: String,
        style: String
    ) {
        val p = prefs(context)
        val raw = p.getString(KEY_RECENT_EVENTS, "[]") ?: "[]"
        val oldArr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
        val newArr = JSONArray()
        val entry = JSONObject().apply {
            put("emoji", emoji)
            put("packageName", packageName)
            put("appLabel", appLabel)
            put("style", style)
            put("timestamp", System.currentTimeMillis())
        }
        newArr.put(entry)
        val keep = (MAX_RECENT_EVENTS - 1).coerceAtMost(oldArr.length())
        for (i in 0 until keep) {
            oldArr.optJSONObject(i)?.let { newArr.put(it) }
        }
        p.edit().putString(KEY_RECENT_EVENTS, newArr.toString()).apply()
    }

    fun getRecentEvents(context: Context): JSONArray {
        val raw = prefs(context).getString(KEY_RECENT_EVENTS, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun clearRecentEvents(context: Context) {
        prefs(context).edit().putString(KEY_RECENT_EVENTS, "[]").apply()
    }
}
