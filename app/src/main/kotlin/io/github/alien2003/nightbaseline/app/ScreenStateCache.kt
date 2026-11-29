package io.github.alien2003.nightbaseline.app

import java.util.concurrent.ConcurrentHashMap

/**
 * The last UI state each screen built, in memory for the process (ADR 0011 round 8, item 3): a page that opens seeds
 * its ViewModel's state from here synchronously, so it slides in with what it showed last time (or what a prefetch
 * started by the tap built) instead of empty. Every ViewModel that builds a screen's state writes it here; the
 * two-pane Home detail pane and the pushed Metric page share the same entries. Never persisted, holds no raw values
 * beyond what the screens already hold.
 */
class ScreenStateCache {
    private val states = ConcurrentHashMap<String, Any>()

    /** The state last built for [key], or null. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String): T? = states[key] as? T

    /** Records [state] as the last one built for [key]. */
    fun put(
        key: String,
        state: Any,
    ) {
        states[key] = state
    }
}
