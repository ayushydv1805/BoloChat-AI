package com.ayush.bolochat

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque
import java.util.LinkedHashMap

/**
 * Inspects visible WhatsApp chat text only. Chat-title filtering is exact and fails closed when
 * a title cannot be read. Left/right placement remains a heuristic, not verified sender identity.
 */
class WhatsAppAccessibilityService : AccessibilityService(),
    SharedPreferences.OnSharedPreferenceChangeListener {
    private var settings: SharedPreferences? = null
    private var translator: HindiTranslator? = null
    private var voice: HindiVoice? = null
    private var previousVisible = emptySet<String>()
    private var activeChatTitle: String? = null
    private var hasBaseline = false
    private var processing = false
    private var generation = 0L
    private var lastEventAt = 0L
    private var wasInWhatsApp = false
    private val pending = ArrayDeque<String>()
    private val recentlyQueued = LinkedHashMap<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        settings = AppPreferences.store(this).also { it.registerOnSharedPreferenceChangeListener(this) }
        translator = HindiTranslator()
        voice = HindiVoice(applicationContext)
        applyVoicePreferences()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString()

        // Observe package identity outside WhatsApp only to stop speech on app switch.
        if (packageName != WHATSAPP_PACKAGE) {
            if (wasInWhatsApp) haltAndClearQueue()
            wasInWhatsApp = false
            hasBaseline = false
            activeChatTitle = null
            return
        }
        wasInWhatsApp = true

        if (!isReadingActive()) {
            haltAndClearQueue()
            hasBaseline = false
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastEventAt < EVENT_THROTTLE_MS) return
        lastEventAt = now

        val root = rootInActiveWindow ?: return
        if (!isChatScreen(root)) {
            haltAndClearQueue()
            hasBaseline = false
            activeChatTitle = null
            return
        }

        val title = extractChatTitle(root)
        if (!isAllowedChat(title)) {
            haltAndClearQueue()
            activeChatTitle = title
            previousVisible = collectVisibleMessages(root)
            hasBaseline = true
            return
        }

        val current = collectVisibleMessages(root)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            !hasBaseline || title != activeChatTitle
        ) {
            if (title != activeChatTitle) haltAndClearQueue()
            activeChatTitle = title
            previousVisible = current
            hasBaseline = true
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            // Back-scrolling through old messages only updates the baseline.
            previousVisible = current
            return
        }

        val newlyVisible = current.filter { it !in previousVisible }
        previousVisible = current
        newlyVisible.forEach { message ->
            if (rememberNewMessage(message, title, now) && pending.size < MAX_PENDING) pending.addLast(message)
        }
        processNext()
    }

    private fun isReadingActive(): Boolean {
        val prefs = settings ?: return false
        return prefs.getBoolean(AppPreferences.KEY_AUTO_READ, false) &&
            !prefs.getBoolean(AppPreferences.KEY_PAUSED, false)
    }

    private fun isAllowedChat(title: String?): Boolean {
        val prefs = settings ?: return false
        return ContactMatcher.isAllowed(
            prefs.getBoolean(AppPreferences.KEY_ALLOW_LIST_ONLY, false),
            title,
            prefs.getString(AppPreferences.KEY_ALLOWED_CONTACTS, "").orEmpty()
        )
    }

    private fun isChatScreen(root: AccessibilityNodeInfo): Boolean {
        val height = resources.displayMetrics.heightPixels
        fun findComposer(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > MAX_TREE_DEPTH) return false
            val className = node.className?.toString().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty()
            val description = node.contentDescription?.toString().orEmpty()
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val lowerEditText = className.contains("EditText", ignoreCase = true) &&
                !bounds.isEmpty && bounds.bottom > height * 0.68f
            if (lowerEditText || viewId.endsWith(":id/entry") ||
                description.contains("type a message", ignoreCase = true)
            ) return true
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                if (findComposer(child, depth + 1)) return true
            }
            return false
        }
        return findComposer(root, 0)
    }

    private fun extractChatTitle(root: AccessibilityNodeInfo): String? {
        fun find(node: AccessibilityNodeInfo, depth: Int): String? {
            if (depth > MAX_TREE_DEPTH) return null
            val resourceName = node.viewIdResourceName.orEmpty().substringAfterLast('/').lowercase()
            val isKnownTitle = resourceName == "conversation_contact_name" ||
                resourceName == "conversation_contact_name_tv" ||
                resourceName == "conversation_title"
            if (isKnownTitle) {
                val value = node.text?.toString()?.trim()
                if (!value.isNullOrBlank()) return value
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                find(child, depth + 1)?.let { return it }
            }
            return null
        }
        return find(root, 0)
    }

    private fun collectVisibleMessages(root: AccessibilityNodeInfo): Set<String> {
        val found = LinkedHashMap<String, Int>()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val incomingOnly = settings?.getBoolean(AppPreferences.KEY_INCOMING_ONLY, true) ?: true

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_TREE_DEPTH || found.size >= MAX_CANDIDATES) return
            val text = node.text?.toString()?.trim().orEmpty()
            if (isPossibleMessage(text)) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val centerX = (bounds.left + bounds.right) / 2f
                val visibleArea = !bounds.isEmpty &&
                    bounds.top > screenHeight * 0.12f &&
                    bounds.bottom < screenHeight * 0.92f &&
                    bounds.width() < screenWidth * 0.92f
                val likelyIncoming = centerX < screenWidth * 0.60f
                if (visibleArea && (!incomingOnly || likelyIncoming)) found.putIfAbsent(text, bounds.top)
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        return found.entries.sortedBy { it.value }.map { it.key }.toSet()
    }

    private fun isPossibleMessage(text: String): Boolean {
        if (text.length !in 2..500) return false
        if (text.matches(Regex("^[0-9:.,/ -]+$"))) return false
        if (text.count { it.isLetterOrDigit() } < 2) return false
        val ignored = listOf(
            "online", "typing", "today", "yesterday", "search", "message",
            "last seen", "end-to-end encrypted", "tap here", "view contact",
            "you", "send", "attach", "camera", "missed voice call",
            "missed video call", "unread messages"
        )
        return ignored.none { text.equals(it, ignoreCase = true) }
    }

    private fun rememberNewMessage(message: String, chatTitle: String?, now: Long): Boolean {
        val key = ContactMatcher.normalize((chatTitle.orEmpty()) + "|" + message)
        recentlyQueued.entries.removeAll { now - it.value > DEDUPE_WINDOW_MS }
        if (recentlyQueued.containsKey(key)) return false
        recentlyQueued[key] = now
        while (recentlyQueued.size > MAX_DEDUPE_ITEMS) recentlyQueued.remove(recentlyQueued.entries.first().key)
        return true
    }

    private fun processNext() {
        if (processing || pending.isEmpty() || !isReadingActive()) return
        val message = pending.removeFirst()
        processing = true
        val requestGeneration = generation
        val prefs = settings ?: run { processing = false; return }
        val targetLanguage = prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi"
        translator?.translate(message, targetLanguage,
            success = { translated ->
                if (requestGeneration == generation && isReadingActive()) voice?.speak(translated)
                processing = false
                processNext()
            },
            failure = {
                processing = false
                processNext()
            }
        ) ?: run { processing = false }
    }

    private fun applyVoicePreferences() {
        val prefs = settings ?: return
        voice?.setRate(prefs.getFloat(AppPreferences.KEY_RATE, 1f))
        voice?.setPitch(prefs.getFloat(AppPreferences.KEY_PITCH, 1f))
        voice?.setLanguage(prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi")
        voice?.setVoiceName(prefs.getString(AppPreferences.KEY_VOICE_NAME, "") ?: "")
    }

    private fun haltAndClearQueue() {
        generation++
        pending.clear()
        processing = false
        voice?.stop()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            AppPreferences.KEY_AUTO_READ, AppPreferences.KEY_PAUSED -> {
                if (!isReadingActive()) haltAndClearQueue()
            }
            AppPreferences.KEY_INCOMING_ONLY,
            AppPreferences.KEY_ALLOW_LIST_ONLY,
            AppPreferences.KEY_ALLOWED_CONTACTS -> {
                haltAndClearQueue()
                hasBaseline = false
            }
            AppPreferences.KEY_RATE,
            AppPreferences.KEY_PITCH,
            AppPreferences.KEY_TARGET_LANGUAGE,
            AppPreferences.KEY_VOICE_NAME -> applyVoicePreferences()
        }
    }

    override fun onInterrupt() = haltAndClearQueue()

    override fun onDestroy() {
        settings?.unregisterOnSharedPreferenceChangeListener(this)
        haltAndClearQueue()
        voice?.close()
        translator?.close()
        voice = null
        translator = null
        super.onDestroy()
    }

    companion object {
        private const val WHATSAPP_PACKAGE = "com.whatsapp"
        private const val EVENT_THROTTLE_MS = 250L
        private const val DEDUPE_WINDOW_MS = 10_000L
        private const val MAX_DEDUPE_ITEMS = 300
        private const val MAX_PENDING = 25
        private const val MAX_TREE_DEPTH = 28
        private const val MAX_CANDIDATES = 250
    }
}
