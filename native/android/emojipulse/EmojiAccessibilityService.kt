package com.emojipulse.app.emojipulse

import android.accessibilityservice.AccessibilityService
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class EmojiAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        private const val DEDUP_WINDOW_MS = 18_000L
        private const val MAX_DEDUP_ENTRIES = 120
        private const val MAX_NODE_VISITS = 14
        private const val MAX_NODE_DEPTH = 3
    }

    private var activePackage: String = ""
    private var lastTriggerMs: Long = 0L

    private val seenMessages = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
            return size > MAX_DEDUP_ENTRIES
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isConnected = false
        EmojiOverlayManager.release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isConnected = false
        EmojiOverlayManager.release()
        super.onDestroy()
    }

    override fun onInterrupt() {
        EmojiOverlayManager.release()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            activePackage = pkg
            return
        }

        // Ignore our own UI and system chrome
        if (pkg == packageName || pkg == "com.android.systemui") return

        val settings = EmojiPulseConfig.load(this)
        if (!settings.enabled) return
        if (!EmojiOverlayManager.canDrawOverlays(this)) return

        val targetPkg = if (pkg.isNotEmpty()) pkg else activePackage
        if (!settings.allApps && targetPkg !in settings.allowedPackages) return

        // Avoid firing while the user is typing in an EditText when skipEditable is on
        val sourceNode = try {
            event.source
        } catch (_: Exception) {
            null
        }

        if (settings.skipEditable && sourceNode != null) {
            val isEditable = try {
                sourceNode.isEditable ||
                    sourceNode.className?.toString()?.contains("EditText", ignoreCase = true) == true
            } catch (_: Exception) {
                false
            }
            if (isEditable) {
                safeRecycle(sourceNode)
                return
            }
        }

        val texts = mutableListOf<String>()
        event.text?.forEach { cs ->
            val s = cs?.toString()?.trim()
            if (!s.isNullOrEmpty() && s.length <= 280) {
                texts.add(s)
            }
        }

        if (texts.isEmpty() && sourceNode != null) {
            val visited = intArrayOf(0)
            collectNodeTexts(sourceNode, texts, 0, visited, settings.skipEditable)
        }
        safeRecycle(sourceNode)

        if (texts.isEmpty()) return

        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < settings.cooldownMs) return

        for (candidate in texts) {
            val emojis = EmojiExtractor.extractUnique(candidate, maxCount = 3)
            if (emojis.isEmpty()) continue

            val dedupKey = "$targetPkg|$candidate"
            val previousTime = synchronized(seenMessages) { seenMessages[dedupKey] }
            if (previousTime != null && now - previousTime < DEDUP_WINDOW_MS) {
                continue
            }

            synchronized(seenMessages) {
                seenMessages[dedupKey] = now
            }

            val firstEmoji = emojis.first()
            val style = EmojiPulseConfig.resolveStyle(firstEmoji, settings.customRules)
            val played = EmojiOverlayManager.play(
                context = this,
                emoji = firstEmoji,
                style = style,
                intensity = settings.intensity,
                sizeScale = settings.sizeScale
            )
            if (played) {
                lastTriggerMs = now
                val appLabel = resolveAppLabel(targetPkg)
                EmojiPulseConfig.recordRecentEvent(this, firstEmoji, targetPkg, appLabel, style)
            }
            break
        }
    }

    private fun collectNodeTexts(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        depth: Int,
        visited: IntArray,
        skipEditable: Boolean
    ) {
        if (depth > MAX_NODE_DEPTH || visited[0] >= MAX_NODE_VISITS) return
        visited[0]++

        if (skipEditable && node.isEditable) return

        val nodeText = node.text?.toString()?.trim()
        if (!nodeText.isNullOrEmpty() && nodeText.length <= 280) {
            out.add(nodeText)
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (visited[0] >= MAX_NODE_VISITS) break
            val child = try {
                node.getChild(i)
            } catch (_: Exception) {
                null
            } ?: continue
            try {
                collectNodeTexts(child, out, depth + 1, visited, skipEditable)
            } finally {
                safeRecycle(child)
            }
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            when (pkg) {
                "com.whatsapp" -> "WhatsApp"
                "com.whatsapp.w4b" -> "WhatsApp Business"
                "org.telegram.messenger", "org.telegram.plus" -> "Telegram"
                "com.instagram.android" -> "Instagram"
                "com.facebook.orca" -> "Messenger"
                "com.snapchat.android" -> "Snapchat"
                "com.discord" -> "Discord"
                "org.thoughtcrime.securesms" -> "Signal"
                "com.google.android.apps.messaging" -> "Messages"
                "com.Slack" -> "Slack"
                "com.microsoft.teams" -> "Teams"
                "com.twitter.android" -> "X"
                else -> pkg.substringAfterLast('.')
            }
        }
    }

    private fun safeRecycle(node: AccessibilityNodeInfo?) {
        if (node == null) return
        try {
            @Suppress("DEPRECATION")
            node.recycle()
        } catch (_: Exception) {
            // Ignored on newer Android versions where recycle is a no-op
        }
    }
}
