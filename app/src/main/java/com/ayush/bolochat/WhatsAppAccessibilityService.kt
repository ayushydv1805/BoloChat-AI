package com.ayush.bolochat

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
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
    private val tracker = VisibleMessageTracker()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingScan: Runnable? = null
    private var baselineOnlyPendingScan = false
    private var screenLocked = false
    private var receiverRegistered = false
    private var processing = false
    private var generation = 0L
    private var wasInWhatsApp = false
    private val pending = ArrayDeque<String>()

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenLocked = true
                    cancelPendingScan()
                    tracker.resetBaseline()
                    haltAndClearQueue()
                }
                Intent.ACTION_USER_PRESENT -> {
                    screenLocked = false
                    tracker.resetBaseline()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        settings = AppPreferences.store(this).also {
            it.registerOnSharedPreferenceChangeListener(this)
        }
        translator = HindiTranslator()
        voice = HindiVoice(applicationContext).also {
            it.setStatusListener(::recordReaderStatus)
        }
        applyVoicePreferences()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenStateReceiver, filter)
        receiverRegistered = true
        screenLocked = !isDeviceInteractive()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString()

        // Outside WhatsApp, package identity is observed only to stop speech and reset the reader.
        if (packageName != WHATSAPP_PACKAGE) {
            if (wasInWhatsApp) haltAndClearQueue()
            wasInWhatsApp = false
            tracker.resetBaseline()
            cancelPendingScan()
            return
        }
        wasInWhatsApp = true

        if (!isReadingActive() || screenLocked || !isDeviceInteractive()) {
            haltAndClearQueue()
            tracker.resetBaseline()
            return
        }

        // Debounce bursts instead of dropping events inside a fixed throttle window. The scan
        // reads the latest visible tree after WhatsApp has finished updating its UI.
        scheduleScan(event.eventType)
    }

    private fun scheduleScan(eventType: Int) {
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
        ) {
            baselineOnlyPendingScan = true
        }

        pendingScan?.let(mainHandler::removeCallbacks)
        val task = Runnable {
            pendingScan = null
            val baselineOnly = baselineOnlyPendingScan
            baselineOnlyPendingScan = false
            scanCurrentChat(baselineOnly)
        }
        pendingScan = task
        mainHandler.postDelayed(task, SCAN_DEBOUNCE_MS)
    }

    private fun cancelPendingScan() {
        pendingScan?.let(mainHandler::removeCallbacks)
        pendingScan = null
        baselineOnlyPendingScan = false
    }

    private fun scanCurrentChat(baselineOnly: Boolean) {
        if (!isReadingActive() || screenLocked || !isDeviceInteractive()) {
            haltAndClearQueue()
            tracker.resetBaseline()
            return
        }

        val root = rootInActiveWindow ?: return
        if (!isChatScreen(root)) {
            haltAndClearQueue()
            tracker.resetBaseline()
            return
        }

        val title = extractChatTitle(root)
        val messages = collectVisibleMessages(root)
        val update = tracker.observe(
            chatTitle = title,
            visibleMessages = messages,
            nowMillis = SystemClock.elapsedRealtime(),
            baselineOnly = baselineOnly,
            allowed = isAllowedChat(title)
        )

        if (update.chatChanged) haltAndClearQueue()
        if (!isAllowedChat(title)) {
            haltAndClearQueue()
            return
        }

        var dropped = 0
        update.newMessages.forEach { message ->
            if (pending.size < MAX_PENDING) pending.addLast(message) else dropped++
        }
        if (dropped > 0) {
            recordReaderStatus("The reading queue was full. Some newly visible messages were skipped.")
        }
        processNext()
    }

    private fun isReadingActive(): Boolean {
        val prefs = settings ?: return false
        return prefs.getBoolean(AppPreferences.KEY_AUTO_READ, false) &&
            !prefs.getBoolean(AppPreferences.KEY_PAUSED, false)
    }

    private fun isDeviceInteractive(): Boolean {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return powerManager?.isInteractive ?: true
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

    private fun collectVisibleMessages(root: AccessibilityNodeInfo): List<String> {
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
        return found.entries.sortedBy { it.value }.map { it.key }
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

    private fun processNext() {
        if (processing || pending.isEmpty() || !isReadingActive() ||
            screenLocked || !isDeviceInteractive()
        ) return

        val message = pending.removeFirst()
        val activeTranslator = translator
        val prefs = settings
        if (activeTranslator == null || prefs == null) {
            recordReaderStatus("The translation service is not ready. Reopen BoloChat AI and try again.")
            return
        }

        processing = true
        val requestGeneration = generation
        val targetLanguage = prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi"
        activeTranslator.translate(
            message,
            targetLanguage,
            success = { translated ->
                // An old ML Kit callback must never unlock or advance a newer queue generation.
                if (requestGeneration != generation) return@translate
                if (isReadingActive() && !screenLocked && isDeviceInteractive()) {
                    if (voice?.speak(translated) == true) {
                        clearReaderStatus()
                    }
                }
                processing = false
                processNext()
            },
            failure = { error ->
                if (requestGeneration != generation) return@translate
                recordReaderStatus(error)
                processing = false
                processNext()
            }
        )
    }

    private fun applyVoicePreferences() {
        val prefs = settings ?: return
        voice?.setRate(prefs.getFloat(AppPreferences.KEY_RATE, 1f))
        voice?.setPitch(prefs.getFloat(AppPreferences.KEY_PITCH, 1f))
        voice?.setLanguage(prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi")
        voice?.setVoiceName(prefs.getString(AppPreferences.KEY_VOICE_NAME, "") ?: "")
    }

    private fun recordReaderStatus(message: String) {
        settings?.edit()?.putString(AppPreferences.KEY_LAST_READER_STATUS, message)?.apply()
    }

    private fun clearReaderStatus() {
        settings?.edit()?.remove(AppPreferences.KEY_LAST_READER_STATUS)?.apply()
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
                tracker.resetBaseline()
            }
            AppPreferences.KEY_INCOMING_ONLY,
            AppPreferences.KEY_ALLOW_LIST_ONLY,
            AppPreferences.KEY_ALLOWED_CONTACTS -> {
                haltAndClearQueue()
                tracker.resetBaseline()
            }
            AppPreferences.KEY_TARGET_LANGUAGE -> {
                haltAndClearQueue()
                applyVoicePreferences()
            }
            AppPreferences.KEY_RATE,
            AppPreferences.KEY_PITCH,
            AppPreferences.KEY_VOICE_NAME -> applyVoicePreferences()
        }
    }

    override fun onInterrupt() {
        cancelPendingScan()
        tracker.resetBaseline()
        haltAndClearQueue()
    }

    override fun onDestroy() {
        cancelPendingScan()
        if (receiverRegistered) {
            unregisterReceiver(screenStateReceiver)
            receiverRegistered = false
        }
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
        private const val SCAN_DEBOUNCE_MS = 140L
        private const val MAX_PENDING = 25
        private const val MAX_TREE_DEPTH = 28
        private const val MAX_CANDIDATES = 250
    }
}
