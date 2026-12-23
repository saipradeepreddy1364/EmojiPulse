package com.emojipulse.app.emojipulse

import android.accessibilityservice.AccessibilityService
import android.content.pm.PackageManager
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class EmojiAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        private const val DEDUP_WINDOW_MS = 20_000L
        private const val MAX_DEDUP_ENTRIES = 160
        private const val MAX_NODE_VISITS = 22
        private const val MAX_NODE_DEPTH = 4
        private const val SCREEN_CHECK_CACHE_MS = 350L
        private const val SCROLL_QUIET_WINDOW_MS = 450L
        private const val CHAT_ENTRY_WARMUP_MS = 650L
        private const val HEADER_CUTOFF_RATIO = 0.14f

        private val HOME_LIST_TAB_LABELS = setOf(
            "chats",
            "updates",
            "communities",
            "calls",
            "status",
            "channels",
            "ask meta ai or search"
        )

        private val KNOWN_HOME_ACTIVITY_HINTS = listOf(
            "homeactivity",
            "mainactivity",
            "conversationslist",
            "chatslist",
            "calllog",
            "statusplayback",
            "settings",
            "contactpicker",
            "profileinfo",
            "mediagallery",
            "gallery",
            "camera",
            "searchactivity",
            "inbox",
            "notifications"
        )

        private val KNOWN_CHAT_ACTIVITY_HINTS = listOf(
            "conversation",
            "chatactivity",
            "directthread",
            "threadactivity",
            "messageactivity",
            "messagesactivity",
            "dmactivity",
            "channelactivity"
        )

        private val CHAT_COMPOSER_ID_HINTS = listOf(
            "entry",
            "message_text",
            "compose_message",
            "composer",
            "row_thread_composer",
            "chat_input",
            "chat_edit",
            "input_text",
            "message_input",
            "text_input"
        )

        private val REACTION_ID_HINTS = listOf(
            "reaction",
            "reactions",
            "emoji_picker",
            "reaction_tray",
            "reaction_bubble",
            "reaction_pill",
            "emoji_badge",
            "msg_reaction"
        )

        private val IGNORED_ID_HINTS = listOf(
            "conversation_contact_name",
            "action_bar",
            "toolbar",
            "contact_row",
            "conversations_row",
            "chat_list",
            "tab_layout",
            "bottom_nav",
            "bottom_bar",
            "navigation_bar"
        )
    }

    private data class Candidate(
        val text: String,
        val isReactionSignal: Boolean,
        val dedupKeySuffix: String
    )

    private var activePackage: String = ""
    private var activeClassName: String = ""
    private var lastTriggerMs: Long = 0L
    private var lastScrollMs: Long = 0L
    private var chatEnteredAtMs: Long = 0L
    private var lastScreenCheckMs: Long = 0L
    private var lastScreenCheckPkg: String = ""
    private var lastScreenIsOpenChat: Boolean = false

    private val seenMessages = object : LinkedHashMap<String, Long>(96, 0.75f, true) {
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
        val eventType = event.eventType

        // Track window transitions immediately
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val newClass = event.className?.toString().orEmpty()
            val isRealActivity = newClass.isNotEmpty() &&
                !newClass.startsWith("android.widget.") &&
                !newClass.startsWith("android.view.")
            val switchedWindow = pkg != activePackage || (isRealActivity && newClass != activeClassName)
            activePackage = pkg
            if (isRealActivity) {
                activeClassName = newClass
            }
            if (switchedWindow) {
                lastScreenCheckMs = 0L
                val settings = EmojiPulseConfig.load(this)
                if (isOpenChatWindow(pkg, activeClassName, settings.insideChatOnly)) {
                    chatEnteredAtMs = System.currentTimeMillis()
                    seedVisibleMessagesAsSeen(pkg)
                }
            }
            return
        }

        // Ignore scrolling storms so old chat history doesn't spam animations
        if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            lastScrollMs = System.currentTimeMillis()
            return
        }

        // Ignore our own UI and system chrome
        if (pkg == packageName || pkg == "com.android.systemui") return

        val settings = EmojiPulseConfig.load(this)
        if (!settings.enabled) return
        if (!EmojiOverlayManager.canDrawOverlays(this)) return

        val targetPkg = if (pkg.isNotEmpty()) pkg else activePackage
        if (!settings.allApps && targetPkg !in settings.allowedPackages) return

        // Strict open-chat filter: blocks WhatsApp Chats list, Updates, Communities, Calls, etc.
        if (settings.insideChatOnly && !isOpenChatWindow(targetPkg, activeClassName, true)) {
            return
        }

        val now = System.currentTimeMillis()

        // Avoid firing right as you open an existing chat full of old emojis (unless you tap a reaction)
        val isClickEvent = eventType == AccessibilityEvent.TYPE_VIEW_CLICKED
        if (!isClickEvent) {
            if (now - chatEnteredAtMs < CHAT_ENTRY_WARMUP_MS) {
                seedVisibleMessagesAsSeen(targetPkg)
                return
            }
            if (now - lastScrollMs < SCROLL_QUIET_WINDOW_MS) {
                return
            }
        }

        val sourceNode = try {
            event.source
        } catch (_: Exception) {
            null
        }

        try {
            // Skip header/toolbar nodes (e.g. contact name like "Chinnodu 🤩🤩" or group name)
            if (sourceNode != null && isHeaderOrIgnoredNode(sourceNode)) {
                return
            }

            // Avoid firing while the user is typing in an EditText when skipEditable is on
            if (settings.skipEditable && sourceNode != null) {
                val isEditable = try {
                    sourceNode.isEditable ||
                        sourceNode.className?.toString()?.contains("EditText", ignoreCase = true) == true
                } catch (_: Exception) {
                    false
                }
                if (isEditable) return
            }

            // Collect candidate messages / reactions from the event
            val candidates = mutableListOf<Candidate>()

            if (isClickEvent) {
                // Instant trigger when the user taps a reaction emoji (sending a reaction)
                collectClickReactionCandidates(event, sourceNode, candidates)
            } else {
                event.text?.forEach { cs ->
                    val s = cs?.toString()?.trim()
                    if (!s.isNullOrEmpty() && s.length <= 280) {
                        val isReaction = isReactionTextOrNode(s, sourceNode)
                        candidates.add(Candidate(s, isReaction, s))
                    }
                }
                val cd = event.contentDescription?.toString()?.trim()
                if (!cd.isNullOrEmpty() && cd.length <= 160) {
                    val isReaction = isReactionTextOrNode(cd, sourceNode)
                    candidates.add(Candidate(cd, isReaction, "cd|$cd"))
                }

                if (candidates.isEmpty() && sourceNode != null) {
                    val visited = intArrayOf(0)
                    collectNodeCandidates(sourceNode, candidates, 0, visited, settings.skipEditable)
                }
            }

            if (candidates.isEmpty()) return
            if (now - lastTriggerMs < settings.cooldownMs) return

            // Prioritize reaction signals first!
            val ordered = candidates.sortedByDescending { it.isReactionSignal }

            for (candidate in ordered) {
                val reactionEmoji = EmojiExtractor.extractReactionEmoji(candidate.text)
                val emoji = when {
                    reactionEmoji != null -> reactionEmoji
                    settings.reactionsOnly && !candidate.isReactionSignal -> null
                    else -> EmojiExtractor.extractUnique(candidate.text, maxCount = 1).firstOrNull()
                } ?: continue

                // Never fire on WhatsApp's "reacted X to Y" chat-list preview accidentally
                val dedupKey = "$targetPkg|${candidate.dedupKeySuffix}"
                val previousTime = synchronized(seenMessages) { seenMessages[dedupKey] }
                if (!isClickEvent && previousTime != null && now - previousTime < DEDUP_WINDOW_MS) {
                    continue
                }
                // For click reactions, apply a tighter 700ms guard against double-dispatch
                if (isClickEvent && previousTime != null && now - previousTime < 700L) {
                    continue
                }

                synchronized(seenMessages) {
                    seenMessages[dedupKey] = now
                }

                val style = EmojiPulseConfig.resolveStyle(emoji, settings.customRules)
                val played = EmojiOverlayManager.play(
                    context = this,
                    emoji = emoji,
                    style = style,
                    intensity = settings.intensity,
                    sizeScale = settings.sizeScale
                )
                if (played) {
                    lastTriggerMs = now
                    val appLabel = resolveAppLabel(targetPkg)
                    EmojiPulseConfig.recordRecentEvent(this, emoji, targetPkg, appLabel, style)
                }
                break
            }
        } finally {
            safeRecycle(sourceNode)
        }
    }

    private fun isOpenChatWindow(pkg: String, className: String, insideChatOnly: Boolean): Boolean {
        if (!insideChatOnly) return true

        val now = System.currentTimeMillis()
        if (pkg == lastScreenCheckPkg && now - lastScreenCheckMs < SCREEN_CHECK_CACHE_MS) {
            return lastScreenIsOpenChat
        }

        val lowerClass = className.lowercase()
        val isWhatsApp = pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"

        // Explicit blocklist for home/list/tabs/settings activities
        val looksLikeHomeClass = KNOWN_HOME_ACTIVITY_HINTS.any { lowerClass.contains(it) }
        val looksLikeChatClass = KNOWN_CHAT_ACTIVITY_HINTS.any { lowerClass.contains(it) }

        val result = when {
            isWhatsApp && lowerClass.contains("conversation") -> true
            isWhatsApp && (lowerClass.contains("homeactivity") || looksLikeHomeClass) -> false
            looksLikeChatClass -> true
            else -> inspectWindowLooksLikeOpenChat(looksLikeHomeClass)
        }

        lastScreenCheckPkg = pkg
        lastScreenCheckMs = now
        lastScreenIsOpenChat = result
        return result
    }

    private fun inspectWindowLooksLikeOpenChat(looksLikeHomeClass: Boolean): Boolean {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return !looksLikeHomeClass

        var foundHomeTabCount = 0
        var hasAskMetaAiSearch = false
        var hasComposerInput = false
        val visited = intArrayOf(0)

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 6 || visited[0] >= 55) return
            visited[0]++

            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val cd = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()

            if (text == "ask meta ai or search" || cd == "ask meta ai or search") {
                hasAskMetaAiSearch = true
            }
            if (text in HOME_LIST_TAB_LABELS || cd in HOME_LIST_TAB_LABELS) {
                foundHomeTabCount++
            }
            if (id.contains("conversations_list") || id.contains("conversations_row")) {
                foundHomeTabCount += 2
            }

            val isEditableField = node.isEditable ||
                node.className?.toString()?.contains("EditText", ignoreCase = true) == true
            if (isEditableField) {
                val isSearchBar = id.contains("search") ||
                    text.contains("search") ||
                    cd.contains("search") ||
                    cd.contains("ask meta ai")
                val looksLikeComposer = CHAT_COMPOSER_ID_HINTS.any { id.contains(it) }
                if (looksLikeComposer || !isSearchBar) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    val screenH = resources.displayMetrics.heightPixels
                    // Chat message composers sit in the lower portion of the screen (not top search bar)
                    if (looksLikeComposer || rect.top > screenH * 0.45f) {
                        hasComposerInput = true
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (visited[0] >= 55) break
                val child = try {
                    node.getChild(i)
                } catch (_: Exception) {
                    null
                } ?: continue
                try {
                    walk(child, depth + 1)
                } finally {
                    safeRecycle(child)
                }
            }
        }

        try {
            walk(root, 0)
        } finally {
            safeRecycle(root)
        }

        // Definite chats list / home screen
        if (hasAskMetaAiSearch || foundHomeTabCount >= 2) {
            return false
        }
        return hasComposerInput
    }

    private fun seedVisibleMessagesAsSeen(pkg: String) {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return

        val now = System.currentTimeMillis()
        val visited = intArrayOf(0)

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 6 || visited[0] >= 65) return
            visited[0]++

            val t = node.text?.toString()?.trim()
            if (!t.isNullOrEmpty() && t.length <= 280) {
                synchronized(seenMessages) {
                    seenMessages["$pkg|$t"] = now
                }
            }
            val cd = node.contentDescription?.toString()?.trim()
            if (!cd.isNullOrEmpty() && cd.length <= 160) {
                synchronized(seenMessages) {
                    seenMessages["$pkg|cd|$cd"] = now
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (visited[0] >= 65) break
                val child = try {
                    node.getChild(i)
                } catch (_: Exception) {
                    null
                } ?: continue
                try {
                    walk(child, depth + 1)
                } finally {
                    safeRecycle(child)
                }
            }
        }

        try {
            walk(root, 0)
        } finally {
            safeRecycle(root)
        }
    }

    private fun isHeaderOrIgnoredNode(node: AccessibilityNodeInfo): Boolean {
        val id = node.viewIdResourceName?.lowercase().orEmpty()
        if (IGNORED_ID_HINTS.any { id.contains(it) }) return true

        val rect = Rect()
        try {
            node.getBoundsInScreen(rect)
            val screenH = resources.displayMetrics.heightPixels
            if (screenH > 0 && rect.bottom in 1..(screenH * HEADER_CUTOFF_RATIO).toInt()) {
                return true
            }
        } catch (_: Exception) {
            // Keep going if bounds unavailable
        }
        return false
    }

    private fun isReactionTextOrNode(text: String, node: AccessibilityNodeInfo?): Boolean {
        val lower = text.lowercase()
        if (lower.contains("reacted ") || lower.contains("reaction")) return true
        val id = node?.viewIdResourceName?.lowercase().orEmpty()
        if (REACTION_ID_HINTS.any { id.contains(it) }) return true
        return EmojiExtractor.extractReactionEmoji(text) != null && EmojiExtractor.isPureEmoji(text)
    }

    private fun collectClickReactionCandidates(
        event: AccessibilityEvent,
        sourceNode: AccessibilityNodeInfo?,
        out: MutableList<Candidate>
    ) {
        val nodeId = sourceNode?.viewIdResourceName?.lowercase().orEmpty()
        val isReactionViewId = REACTION_ID_HINTS.any { nodeId.contains(it) }

        val rawTexts = mutableListOf<String>()
        event.text?.forEach { cs -> cs?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) } }
        event.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) }
        sourceNode?.text?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) }
        sourceNode?.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) }

        for (raw in rawTexts) {
            if (isReactionViewId || EmojiExtractor.isPureEmoji(raw) || raw.contains("reaction", ignoreCase = true)) {
                out.add(Candidate(raw, isReactionSignal = true, dedupKeySuffix = "click|$raw"))
            }
        }
    }

    private fun collectNodeCandidates(
        node: AccessibilityNodeInfo,
        out: MutableList<Candidate>,
        depth: Int,
        visited: IntArray,
        skipEditable: Boolean
    ) {
        if (depth > MAX_NODE_DEPTH || visited[0] >= MAX_NODE_VISITS) return
        visited[0]++

        if (isHeaderOrIgnoredNode(node)) return
        if (skipEditable && node.isEditable) return

        val nodeText = node.text?.toString()?.trim()
        if (!nodeText.isNullOrEmpty() && nodeText.length <= 280) {
            out.add(Candidate(nodeText, isReactionTextOrNode(nodeText, node), nodeText))
        }

        val nodeCd = node.contentDescription?.toString()?.trim()
        if (!nodeCd.isNullOrEmpty() && nodeCd.length <= 160 && nodeCd != nodeText) {
            val looksRelevant = isReactionTextOrNode(nodeCd, node) ||
                EmojiExtractor.extractReactionEmoji(nodeCd) != null
            if (looksRelevant) {
                out.add(Candidate(nodeCd, true, "cd|$nodeCd"))
            }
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
                collectNodeCandidates(child, out, depth + 1, visited, skipEditable)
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
