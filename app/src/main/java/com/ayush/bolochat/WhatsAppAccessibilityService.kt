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
 * Reads only text exposed in WhatsApp's currently visible accessibility tree.
 * Text alignment is a best-effort incoming-message heuristic, not verified sender identity.
 */
class WhatsAppAccessibilityService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var settings: SharedPreferences
    private var translator: HindiTranslator? = null
    private var voice: HindiVoice? = null
    private var previousVisible = emptySet<String>()
    private var hasBaseline = false
    private var processing = false
    private var generation = 0L
    private var lastEventAt = 0L
    private var wasInWhatsApp = false
    private val pending = ArrayDeque<String>()
    private val recentlyQueued = LinkedHashMap<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        settings = AppPreferences.store(this)
        settings.registerOnSharedPreferenceChangeListener(this)
        translator = HindiTranslator()
        voice = HindiVoice(applicationContext)
        applyVoicePreferences()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString()

        // Observe package transitions to stop speech outside WhatsApp. Never inspect other app windows.
        if (packageName != WHATSAPP_PACKAGE) {
            if (wasInWhatsApp) haltAndClearQueue()
            wasInWhatsApp = false
            hasBaseline = false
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
            return
        }

        val current = collectVisibleMessageCandidates(root)
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                previousVisible = current
                hasBaseline = true
                return
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                // Back-scrolling through old messages refreshes the baseline; it never reads history.
                previousVisible = current
                hasBaseline = true
                return
            }
        }

        if (!hasBaseline) {
            previousVisible = current
            hasBaseline = true
            return
        }

        val newlyVisible = current.filter { it !in previousVisible }
        previousVisible = current
        newlyVisible.forEach { message ->
            if (rememberNewMessage(message, now) && pending.size < MAX_PENDING) pending.addLast(message)
        }
        processNext()
    }

    private fun isReadingActive(): Boolean =
        settings.getBoolean(AppPreferences.KEY_AUTO_READ, false) &&
            !settings.getBoolean(AppPreferences.KEY_PAUSED, false)

    private fun isChatScreen(root: AccessibilityNodeInfo): Boolean {
        fun findComposer(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > 24) return false
            val className = node.className?.toString().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty()
            val description = node.contentDescription?.toString().orEmpty()
            if (className.contains("EditText", ignoreCase = true) ||
                viewId.endsWith(":id/entry") ||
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

    private fun collectVisibleMessageCandidates(root: AccessibilityNodeInfo): Set<String> {
        val found = LinkedHashMap<String, Int>()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val incomingOnly = settings.getBoolean(AppPreferences.KEY_INCOMING_ONLY, true)

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_TREE_DEPTH || found.size >= MAX_CANDIDATES) return
            val text = node.text?.toString()?.trim().orEmpty()
            if (isPossibleMessage(text)) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val centerX = (bounds.left + bounds.right) / 2f
                val inMessageArea = !bounds.isEmpty &&
                    bounds.top > screenHeight * 0.12f &&
                    bounds.bottom < screenHeight * 0.92f &&
                    bounds.width() < screenWidth * 0.92f
                val looksIncoming = centerX < screenWidth * 0.60f
                if (inMessageArea && (!incomingOnly || looksIncoming)) found.putIfAbsent(text, bounds.top)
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
            "you", "send", "attach", "camera"
        )
        return ignored.none { text.equals(it, ignoreCase = true) }
    }

    private fun rememberNewMessage(message: String, now: Long): Boolean {
        val key = message.lowercase().replace(Regex("\\s+"), " ").trim()
        recentlyQueued.filterValues { now - it > DEDUPE_WINDOW_MS }.keys.toList()
            .forEach { recentlyQueued.remove(it) }
        if (recentlyQueued.containsKey(key)) return false
        recentlyQueued[key] = now
        while (recentlyQueued.size > MAX_DEDUPE_ITEMS) {
            val oldest = recentlyQueued.entries.firstOrNull()?.key ?: break
            recentlyQueued.remove(oldest)
        }
        return true
    }

    private fun processNext() {
        if (processing || pending.isEmpty() || !isReadingActive()) return
        val message = pending.removeFirst()
        processing = true
        val requestGeneration = generation
        val targetLanguage = settings.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi"

        translator?.translate(
            text = message,
            targetLanguageTag = targetLanguage,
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
        voice?.setRate(settings.getFloat(AppPreferences.KEY_RATE, 1f))
        voice?.setPitch(settings.getFloat(AppPreferences.KEY_PITCH, 1f))
        voice?.setLanguage(settings.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi")
        voice?.setVoiceName(settings.getString(AppPreferences.KEY_VOICE_NAME, "") ?: "")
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
            AppPreferences.KEY_RATE,
            AppPreferences.KEY_PITCH,
            AppPreferences.KEY_TARGET_LANGUAGE,
            AppPreferences.KEY_VOICE_NAME -> applyVoicePreferences()
        }
    }

    override fun onInterrupt() = haltAndClearQueue()

    override fun onDestroy() {
        settings.unregisterOnSharedPreferenceChangeListener(this)
        haltAndClearQueue()
        voice?.close()
        translator?.close()
        voice = null
        translator = null
        super.onDestroy()
    }

    companion object {
        private const val WHATSAPP_PACKAGE = "com.whatsapp"
        private const val EVENT_THROTTLE_MS = 300L
        private const val DEDUPE_WINDOW_MS = 120_000L
        private const val MAX_DEDUPE_ITEMS = 300
        private const val MAX_PENDING = 25
        private const val MAX_TREE_DEPTH = 28
        private const val MAX_CANDIDATES = 250
    }
}
