package com.ayush.bolochat

import java.util.LinkedHashMap

/**
 * Turns visible chat snapshots into newly appearing messages.
 *
 * First snapshots, chat switches, and scroll snapshots only establish a baseline. The tracker
 * keeps a small time-based dedupe cache so repeated accessibility events do not enqueue the
 * same bubble again. Message text is held only in memory.
 */
internal class VisibleMessageTracker(
    private val dedupeWindowMs: Long = 10_000L,
    private val maxDedupeItems: Int = 300
) {
    internal data class Update(
        val chatChanged: Boolean,
        val newMessages: List<String>
    )

    private var hasBaseline = false
    private var activeChatTitle: String? = null
    private var previousVisible = emptySet<String>()
    private val recentlyAccepted = LinkedHashMap<String, Long>()

    init {
        require(dedupeWindowMs >= 0L) { "Dedupe window cannot be negative." }
        require(maxDedupeItems > 0) { "Dedupe cache must hold at least one item." }
    }

    fun observe(
        chatTitle: String?,
        visibleMessages: List<String>,
        nowMillis: Long,
        baselineOnly: Boolean = false,
        allowed: Boolean = true
    ): Update {
        val normalizedTitle = chatTitle?.let(ContactMatcher::normalize)
        val chatChanged = hasBaseline && normalizedTitle != activeChatTitle

        if (!allowed || !hasBaseline || chatChanged || baselineOnly) {
            activeChatTitle = normalizedTitle
            previousVisible = visibleMessages.toSet()
            hasBaseline = true
            return Update(chatChanged = chatChanged, newMessages = emptyList())
        }

        val newlyVisible = visibleMessages.filter { it !in previousVisible }
        previousVisible = visibleMessages.toSet()

        recentlyAccepted.entries.removeAll { nowMillis - it.value > dedupeWindowMs }
        val accepted = newlyVisible.filter { message ->
            val key = (normalizedTitle.orEmpty()) + "|" + message
            if (recentlyAccepted.containsKey(key)) {
                false
            } else {
                recentlyAccepted[key] = nowMillis
                while (recentlyAccepted.size > maxDedupeItems) {
                    recentlyAccepted.remove(recentlyAccepted.entries.first().key)
                }
                true
            }
        }
        return Update(chatChanged = false, newMessages = accepted)
    }

    /** Forces the next snapshot to be a silent baseline without discarding dedupe history. */
    fun resetBaseline() {
        hasBaseline = false
        activeChatTitle = null
        previousVisible = emptySet()
    }
}
