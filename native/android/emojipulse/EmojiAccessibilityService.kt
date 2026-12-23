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

        private const val SCREEN_CHECK_CACHE_MS = 350L
        private const val SCROLL_RESEED_WINDOW_MS = 500L
        private const val CHAT_ENTRY_WARMUP_MS = 700L
        private const val CLICK_DEDUP_MS = 450L
        private const val HEADER_CUTOFF_RATIO = 0.14f
        private const val COMPOSER_CUTOFF_RATIO = 0.90f
        private const val MAX_WALK_DEPTH = 14
        private const val MAX_WALK_NODES = 280
        private const val MAX_SENDER_LABELS = 120
        private const val MAX_DEBUG_LOGS = 15

        private val debugLock = Any()
        private val debugLogs = ArrayDeque<String>(MAX_DEBUG_LOGS)

        fun logDebug(message: String) {
            val stamp = android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis())
            synchronized(debugLock) {
                if (debugLogs.size >= MAX_DEBUG_LOGS) {
                    debugLogs.removeFirst()
                }
                debugLogs.addLast("[$stamp] $message")
            }
        }

        fun getDebugLogs(): List<String> = synchronized(debugLock) { debugLogs.toList().reversed() }

        fun clearDebugLogs() = synchronized(debugLock) { debugLogs.clear() }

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

        // Contact / sender / author name IDs: record their text into knownSenderLabels and skip ONLY that node
        private val SENDER_NAME_ID_HINTS = listOf(
            "name_in_group",
            "sender_name",
            "sender_tv",
            "author_name",
            "message_author",
            "msg_author",
            "username",
            "user_name",
            "push_name",
            "display_name",
            "profile_name",
            "participant_name",
            "member_name",
            "conversation_contact_name",
            "conversation_contact",
            "contact_name",
            "contact_title",
            "chat_title",
            "group_name",
            "quoted_title",
            "quoted_author",
            "reply_title",
            "reply_author",
            "header_name",
            "row_name",
            "peer_name",
            "conversation_name",
            "group_participant"
        )

        // Subtrees that NEVER contain chat message text/reactions
        private val IGNORED_SUBTREE_ID_HINTS = listOf(
            "action_bar",
            "toolbar",
            "conversation_header",
            "chat_header",
            "group_header",
            "contact_row",
            "conversations_row",
            "chat_list",
            "tab_layout",
            "bottom_nav",
            "bottom_bar",
            "navigation_bar",
            "voice_note",
            "emoji_picker_btn",
            "send_container",
            "quoted_holder",
            "quoted_message",
            "reply_preview"
        )

        // Individual leaf nodes to skip (without stopping traversal of sibling/child nodes!)
        private val IGNORED_LEAF_ID_HINTS = listOf(
            "quoted_text",
            "subtitle",
            "avatar",
            "contact_photo",
            "profile_photo",
            "status_icon",
            "timestamp"
        )

        // Group/system event strings that frequently embed contact names containing emojis
        private val SYSTEM_EVENT_HINTS = listOf(
            " added ",
            " removed ",
            " left",
            " joined ",
            " changed the subject",
            " changed this group",
            " changed the group",
            " pinned a message",
            " created group",
            " created this group",
            " turned on disappearing",
            " turned off disappearing",
            " is now an admin",
            " messages and calls are end-to-end encrypted",
            " blocked this contact",
            " unblocked this contact"
        )
    }

    private data class Snapshot(
        val allEmojiCounts: Map<String, Int>,
        val reactionEmojiCounts: Map<String, Int>,
        val nodeCount: Int,
        val bottomSignature: String
    )

    private var activePackage: String = ""
    private var activeClassName: String = ""
    private var lastTriggerMs: Long = 0L
    private var lastScrollUpMs: Long = 0L
    private var chatEnteredAtMs: Long = 0L
    private var lastScreenCheckMs: Long = 0L
    private var lastScreenCheckPkg: String = ""
    private var lastScreenIsOpenChat: Boolean = false
    private var needsReseedAfterScrollUp: Boolean = false

    private var lastClickKey: String = ""
    private var lastClickTimeMs: Long = 0L

    private var baselineSnapshot: Snapshot? = null
    private var baselinePackage: String = ""

    private val knownSenderLabels = LinkedHashSet<String>()

    private fun rememberSenderLabel(value: String) {
        val cleaned = value.trim().lowercase()
        if (cleaned.isEmpty() || cleaned.length > 80) return
        if (knownSenderLabels.size >= MAX_SENDER_LABELS) {
            val it = knownSenderLabels.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
        knownSenderLabels.add(cleaned)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        logDebug("Service connected")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isConnected = false
        baselineSnapshot = null
        knownSenderLabels.clear()
        EmojiOverlayManager.release()
        logDebug("Service unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isConnected = false
        baselineSnapshot = null
        knownSenderLabels.clear()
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

        // Track real activity transitions (ignore PopupWindow/FrameLayout reaction pickers)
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
            if (switchedWindow && pkg != packageName && pkg != "com.android.systemui") {
                lastScreenCheckMs = 0L
                baselineSnapshot = null
                baselinePackage = pkg
                knownSenderLabels.clear()
                val settings = EmojiPulseConfig.load(this)
                val openChat = isOpenChatWindow(pkg, activeClassName, settings.insideChatOnly)
                logDebug("Window ${pkg.substringAfterLast('.')} / ${activeClassName.substringAfterLast('.')} openChat=$openChat")
                if (openChat) {
                    chatEnteredAtMs = System.currentTimeMillis()
                    baselineSnapshot = captureChatSnapshot(settings.skipEditable)
                }
            }
            return
        }

        // Ignore our own UI and system chrome
        if (pkg == packageName || pkg == "com.android.systemui") return

        // Handle scroll: only suppress/re-seed when user scrolls UP into old chat history.
        // Auto-scrolling at the bottom when a NEW message arrives must NOT swallow the emoji!
        if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            val itemCount = event.itemCount
            val toIndex = event.toIndex
            val scrollingHistoryUp = itemCount > 0 && toIndex >= 0 && toIndex < itemCount - 2
            if (scrollingHistoryUp) {
                lastScrollUpMs = System.currentTimeMillis()
                needsReseedAfterScrollUp = true
            }
            return
        }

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

        // 1. Instant outgoing reaction when user taps an emoji in the reaction picker
        if (eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            handleClickReaction(event, targetPkg, settings, now)
            return
        }

        // 2. While opening a chat or right after scrolling UP into history, silently refresh baseline
        if (now - chatEnteredAtMs < CHAT_ENTRY_WARMUP_MS) {
            baselineSnapshot = captureChatSnapshot(settings.skipEditable)
            baselinePackage = targetPkg
            return
        }
        if (needsReseedAfterScrollUp) {
            if (now - lastScrollUpMs < SCROLL_RESEED_WINDOW_MS) {
                return
            }
            needsReseedAfterScrollUp = false
            baselineSnapshot = captureChatSnapshot(settings.skipEditable)
            baselinePackage = targetPkg
            logDebug("Reseeded after scroll up")
            return
        }

        // Ignore direct typing in the composer box
        if (settings.skipEditable) {
            val source = try {
                event.source
            } catch (_: Exception) {
                null
            }
            if (source != null) {
                val editable = try {
                    source.isEditable ||
                        source.className?.toString()?.contains("EditText", ignoreCase = true) == true
                } catch (_: Exception) {
                    false
                }
                safeRecycle(source)
                if (editable) return
            }
        }

        // 3. Diff current visible chat emojis against our baseline snapshot
        val current = captureChatSnapshot(settings.skipEditable) ?: return
        val prev = baselineSnapshot
        val prevPkg = baselinePackage
        baselineSnapshot = current
        baselinePackage = targetPkg

        if (prev == null || prevPkg != targetPkg) {
            logDebug("Seeded ${current.allEmojiCounts.size} emojis (${current.nodeCount} nodes)")
            return
        }

        val reactionDeltaEmoji = findIncreasedEmoji(prev.reactionEmojiCounts, current.reactionEmojiCounts)
        val generalDeltaEmoji = if (!settings.reactionsOnly) {
            findIncreasedEmoji(prev.allEmojiCounts, current.allEmojiCounts)
        } else {
            null
        }

        val emojiToPlay = reactionDeltaEmoji ?: generalDeltaEmoji ?: return

        val effectiveCooldown = settings.cooldownMs.coerceAtLeast(300L)
        if (now - lastTriggerMs < effectiveCooldown) {
            logDebug("Cooldown skipped $emojiToPlay")
            return
        }

        val style = EmojiPulseConfig.resolveStyle(emojiToPlay, settings.customRules)
        val played = EmojiOverlayManager.play(
            context = this,
            emoji = emojiToPlay,
            style = style,
            intensity = settings.intensity,
            sizeScale = settings.sizeScale
        )
        if (played) {
            lastTriggerMs = now
            val tag = if (reactionDeltaEmoji != null) "reaction" else "msg"
            logDebug("PLAY $emojiToPlay ($tag/$style) nodes=${current.nodeCount}")
            val appLabel = resolveAppLabel(targetPkg)
            EmojiPulseConfig.recordRecentEvent(this, emojiToPlay, targetPkg, appLabel, style)
        }
    }

    private fun handleClickReaction(
        event: AccessibilityEvent,
        targetPkg: String,
        settings: PulseSettings,
        now: Long
    ) {
        val source = try {
            event.source
        } catch (_: Exception) {
            null
        }
        try {
            if (source != null && isHeaderOrChromeNode(source, checkAncestors = true)) {
                return
            }

            val nodeId = source?.viewIdResourceName?.lowercase().orEmpty()
            val isReactionView = REACTION_ID_HINTS.any { nodeId.contains(it) }

            val rawTexts = mutableListOf<String>()
            event.text?.forEach { cs -> cs?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) } }
            event.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) }
            source?.text?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) }
            source?.contentDescription?.toString()?.trim()?.let { if (it.isNotEmpty()) rawTexts.add(it) }

            for (raw in rawTexts) {
                if (looksLikeSenderOrSystemText(raw)) continue
                if (!isReactionView && !EmojiExtractor.isPureEmoji(raw) && !raw.contains("reaction", ignoreCase = true)) {
                    continue
                }
                val emoji = EmojiExtractor.extractReactionEmoji(raw)
                    ?: EmojiExtractor.extractUnique(raw, maxCount = 1).firstOrNull()
                    ?: continue

                val clickKey = "$targetPkg|$emoji"
                if (clickKey == lastClickKey && now - lastClickTimeMs < CLICK_DEDUP_MS) {
                    return
                }
                lastClickKey = clickKey
                lastClickTimeMs = now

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
                    logDebug("CLICK $emoji ($style) id=${nodeId.substringAfterLast('/')}")
                    val appLabel = resolveAppLabel(targetPkg)
                    EmojiPulseConfig.recordRecentEvent(this, emoji, targetPkg, appLabel, style)
                }
                baselineSnapshot = captureChatSnapshot(settings.skipEditable)
                return
            }
        } finally {
            safeRecycle(source)
        }
    }

    private fun findIncreasedEmoji(prev: Map<String, Int>, curr: Map<String, Int>): String? {
        for ((emoji, count) in curr) {
            val before = prev[emoji] ?: 0
            if (count > before) {
                return emoji
            }
        }
        return null
    }

    private fun looksLikeSenderOrSystemText(candidate: String): Boolean {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase()

        if (lower in knownSenderLabels) return true

        // WhatsApp unsaved group push names start with "~ " (e.g. "~ Ram ˙ᵕ˙~ ♪", "~ Vaishu")
        if (trimmed.startsWith("~ ") || (trimmed.startsWith("~") && trimmed.length <= 42)) {
            return true
        }

        // Ignore group system banners (e.g. "Sravanthi 😍 added Chinnodu 🤩")
        if (!lower.contains("reacted ") && SYSTEM_EVENT_HINTS.any { lower.contains(it) }) {
            return true
        }

        return false
    }

    private fun captureChatSnapshot(skipEditable: Boolean): Snapshot? {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return null

        val screenH = resources.displayMetrics.heightPixels
        val headerCutoffY = (screenH * HEADER_CUTOFF_RATIO).toInt()
        val composerCutoffY = (screenH * COMPOSER_CUTOFF_RATIO).toInt()

        val allCounts = LinkedHashMap<String, Int>()
        val reactionCounts = LinkedHashMap<String, Int>()
        var bottomY = -1
        var bottomSig = ""
        val visited = intArrayOf(0)

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_WALK_DEPTH || visited[0] >= MAX_WALK_NODES) return
            visited[0]++

            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val nodeText = node.text?.toString()?.trim().orEmpty()
            val nodeCd = node.contentDescription?.toString()?.trim().orEmpty()

            // Remember contact/sender names and skip that node completely
            if (SENDER_NAME_ID_HINTS.any { id.contains(it) }) {
                if (nodeText.isNotEmpty()) rememberSenderLabel(nodeText)
                if (nodeCd.isNotEmpty()) rememberSenderLabel(nodeCd)
                return
            }

            // Only prune subtrees we are 100% certain never contain chat message bubbles
            if (IGNORED_SUBTREE_ID_HINTS.any { id.contains(it) }) {
                return
            }

            if (skipEditable && node.isEditable) return

            val rect = Rect()
            var hasBounds = false
            try {
                node.getBoundsInScreen(rect)
                hasBounds = true
            } catch (_: Exception) {
                // Ignore
            }

            if (hasBounds && screenH > 0) {
                if (rect.bottom in 1..headerCutoffY) {
                    if (nodeText.isNotEmpty()) rememberSenderLabel(nodeText)
                    if (nodeCd.isNotEmpty()) rememberSenderLabel(nodeCd)
                    return
                }
                if (rect.top >= composerCutoffY) return
            }

            // Skip text reading for leaf-only chrome IDs (still walk children just in case!)
            val isLeafIgnored = IGNORED_LEAF_ID_HINTS.any { id.contains(it) } ||
                id.endsWith(":id/date")

            if (!isLeafIgnored) {
                val isReactionNode = REACTION_ID_HINTS.any { id.contains(it) }
                val textsToScan = ArrayList<String>(2)
                if (nodeText.isNotEmpty() && nodeText.length <= 280) {
                    textsToScan.add(nodeText)
                }
                if (nodeCd.isNotEmpty() && nodeCd.length <= 160 && nodeCd != nodeText) {
                    textsToScan.add(nodeCd)
                }

                for (candidate in textsToScan) {
                    if (looksLikeSenderOrSystemText(candidate)) continue

                    val reactionEmoji = EmojiExtractor.extractReactionEmoji(candidate)
                    val looksLikeReaction = isReactionNode ||
                        candidate.contains("reacted ", ignoreCase = true) ||
                        candidate.contains("reaction", ignoreCase = true)

                    if (looksLikeReaction && reactionEmoji != null) {
                        val countSuffix = Regex("""(\d{1,3})\s*$""").find(candidate)?.groupValues?.get(1)?.toIntOrNull()
                        val weight = countSuffix?.coerceIn(1, 99) ?: 1
                        reactionCounts[reactionEmoji] = (reactionCounts[reactionEmoji] ?: 0) + weight
                    }

                    if (candidate.contains("reacted ", ignoreCase = true) && reactionEmoji != null) {
                        allCounts[reactionEmoji] = (allCounts[reactionEmoji] ?: 0) + 1
                    } else {
                        val found = EmojiExtractor.extractUnique(candidate, maxCount = 6)
                        for (em in found) {
                            allCounts[em] = (allCounts[em] ?: 0) + 1
                        }
                    }

                    if (hasBounds && rect.bottom > bottomY) {
                        bottomY = rect.bottom
                        bottomSig = candidate
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (visited[0] >= MAX_WALK_NODES) break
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

        return Snapshot(allCounts, reactionCounts, visited[0], bottomSig)
    }

    private fun isOpenChatWindow(pkg: String, className: String, insideChatOnly: Boolean): Boolean {
        if (!insideChatOnly) return true

        val now = System.currentTimeMillis()
        if (pkg == lastScreenCheckPkg && now - lastScreenCheckMs < SCREEN_CHECK_CACHE_MS) {
            return lastScreenIsOpenChat
        }

        val lowerClass = className.lowercase()
        val isWhatsApp = pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"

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

        if (hasAskMetaAiSearch || foundHomeTabCount >= 2) {
            return false
        }
        return hasComposerInput
    }

    private fun isHeaderOrChromeNode(node: AccessibilityNodeInfo, checkAncestors: Boolean): Boolean {
        val screenH = resources.displayMetrics.heightPixels
        val headerCutoffY = (screenH * HEADER_CUTOFF_RATIO).toInt()
        val rect = Rect()
        try {
            node.getBoundsInScreen(rect)
            if (screenH > 0 && rect.bottom in 1..headerCutoffY) {
                return true
            }
        } catch (_: Exception) {
            // Keep checking IDs
        }

        var current: AccessibilityNodeInfo? = node
        var levels = 0
        val maxLevels = if (checkAncestors) 4 else 1
        while (current != null && levels < maxLevels) {
            val id = current.viewIdResourceName?.lowercase().orEmpty()
            if (SENDER_NAME_ID_HINTS.any { id.contains(it) } ||
                IGNORED_SUBTREE_ID_HINTS.any { id.contains(it) }
            ) {
                if (current !== node) safeRecycle(current)
                return true
            }
            val parent = try {
                current.parent
            } catch (_: Exception) {
                null
            }
            if (current !== node) safeRecycle(current)
            current = parent
            levels++
        }
        if (current != null && current !== node) {
            safeRecycle(current)
        }
        return false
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
