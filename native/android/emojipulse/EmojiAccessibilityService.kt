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
        private const val SCROLL_RESEED_WINDOW_MS = 550L
        private const val CHAT_ENTRY_WARMUP_MS = 750L
        private const val CLICK_DEDUP_MS = 450L
        private const val HEADER_CUTOFF_RATIO = 0.145f
        private const val COMPOSER_CUTOFF_RATIO = 0.89f
        private const val MAX_WALK_DEPTH = 14
        private const val MAX_WALK_NODES = 260
        private const val MAX_SENDER_LABELS = 100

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

        // IDs that contain contact names, sender names, headers, quoted authors/texts, or chrome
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

        private val HEADER_OR_CHROME_ID_HINTS = SENDER_NAME_ID_HINTS + listOf(
            "action_bar",
            "toolbar",
            "header",
            "subtitle",
            "contact_row",
            "conversations_row",
            "chat_list",
            "tab_layout",
            "bottom_nav",
            "bottom_bar",
            "navigation_bar",
            "footer",
            "voice_note",
            "emoji_picker_btn",
            "send_container",
            "quoted_text",
            "quoted_message",
            "reply_preview",
            "quoted_holder",
            "avatar",
            "contact_photo",
            "profile_photo",
            "date",
            "timestamp",
            "status_icon"
        )

        // Strict allowlist for WhatsApp chat message & reaction content nodes
        private val WHATSAPP_CONTENT_ID_HINTS = listOf(
            "message_text",
            "conversation_row_text",
            "caption",
            "reaction",
            "reactions",
            "emoji_badge",
            "reaction_tray",
            "reaction_bubble",
            "reaction_pill",
            "msg_reaction",
            "animated_emoji",
            "single_emoji",
            "lottie"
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
        val bottomSignature: String
    )

    private var activePackage: String = ""
    private var activeClassName: String = ""
    private var lastTriggerMs: Long = 0L
    private var lastScrollMs: Long = 0L
    private var chatEnteredAtMs: Long = 0L
    private var lastScreenCheckMs: Long = 0L
    private var lastScreenCheckPkg: String = ""
    private var lastScreenIsOpenChat: Boolean = false
    private var needsReseedAfterScroll: Boolean = false

    private var lastClickKey: String = ""
    private var lastClickTimeMs: Long = 0L

    private var baselineSnapshot: Snapshot? = null
    private var baselinePackage: String = ""

    // Remembers contact/sender names encountered in the active chat (cleared when switching chats)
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
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isConnected = false
        baselineSnapshot = null
        knownSenderLabels.clear()
        EmojiOverlayManager.release()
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
            if (switchedWindow) {
                lastScreenCheckMs = 0L
                baselineSnapshot = null
                baselinePackage = pkg
                knownSenderLabels.clear()
                val settings = EmojiPulseConfig.load(this)
                if (isOpenChatWindow(pkg, activeClassName, settings.insideChatOnly)) {
                    chatEnteredAtMs = System.currentTimeMillis()
                    baselineSnapshot = captureChatSnapshot(pkg, settings.skipEditable)
                }
            }
            return
        }

        // Ignore scrolling storms and re-seed baseline after scrolling stops
        if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            lastScrollMs = System.currentTimeMillis()
            needsReseedAfterScroll = true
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

        // 1. Instant outgoing reaction when user taps an emoji in the reaction picker
        if (eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            handleClickReaction(event, targetPkg, settings, now)
            return
        }

        // 2. While opening a chat or right after scrolling, silently refresh baseline snapshot
        if (now - chatEnteredAtMs < CHAT_ENTRY_WARMUP_MS) {
            baselineSnapshot = captureChatSnapshot(targetPkg, settings.skipEditable)
            baselinePackage = targetPkg
            return
        }
        if (needsReseedAfterScroll) {
            if (now - lastScrollMs < SCROLL_RESEED_WINDOW_MS) {
                return
            }
            needsReseedAfterScroll = false
            baselineSnapshot = captureChatSnapshot(targetPkg, settings.skipEditable)
            baselinePackage = targetPkg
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
        val current = captureChatSnapshot(targetPkg, settings.skipEditable) ?: return
        val prev = baselineSnapshot
        val prevPkg = baselinePackage
        baselineSnapshot = current
        baselinePackage = targetPkg

        if (prev == null || prevPkg != targetPkg) {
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
        if (now - lastTriggerMs < effectiveCooldown) return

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
                    val appLabel = resolveAppLabel(targetPkg)
                    EmojiPulseConfig.recordRecentEvent(this, emoji, targetPkg, appLabel, style)
                }
                baselineSnapshot = captureChatSnapshot(targetPkg, settings.skipEditable)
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

        // Never match an exact contact/sender label already seen in header / name_in_group_tv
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

    private fun isAllowedWhatsAppContentId(id: String): Boolean {
        if (id.isEmpty()) return false
        if (WHATSAPP_CONTENT_ID_HINTS.any { id.contains(it) }) return true
        return id.endsWith(":id/emoji")
    }

    private fun captureChatSnapshot(targetPkg: String, skipEditable: Boolean): Snapshot? {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return null

        val isWhatsApp = targetPkg == "com.whatsapp" || targetPkg == "com.whatsapp.w4b"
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

            // Remember contact/sender names so we never mistake them for emojis anywhere in this chat
            if (SENDER_NAME_ID_HINTS.any { id.contains(it) }) {
                if (nodeText.isNotEmpty()) rememberSenderLabel(nodeText)
                if (nodeCd.isNotEmpty()) rememberSenderLabel(nodeCd)
                return
            }

            if (HEADER_OR_CHROME_ID_HINTS.any { id.contains(it) }) {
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

            // Capture header-zone contact names into knownSenderLabels, then skip the entire header subtree
            if (hasBounds && screenH > 0) {
                if (rect.bottom in 1..headerCutoffY) {
                    if (nodeText.isNotEmpty()) rememberSenderLabel(nodeText)
                    if (nodeCd.isNotEmpty()) rememberSenderLabel(nodeCd)
                    return
                }
                if (rect.top >= composerCutoffY) return
            }

            // On WhatsApp, ONLY inspect actual message text, captions, emoji bubbles, and reaction pills.
            // This strictly eliminates per-message sender names (name_in_group_tv / push_name / etc.)!
            val shouldReadThisNode = if (isWhatsApp) {
                isAllowedWhatsAppContentId(id)
            } else {
                true
            }

            if (shouldReadThisNode) {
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

        return Snapshot(allCounts, reactionCounts, bottomSig)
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
            if (HEADER_OR_CHROME_ID_HINTS.any { id.contains(it) }) {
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
