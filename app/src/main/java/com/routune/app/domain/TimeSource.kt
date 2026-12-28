package com.routune.app.domain

/** Both of the phone's clocks, injected so tests can move time by hand. */
interface TimeSource {
    /** UTC. Can jump when the user or the network corrects it. */
    fun wallMs(): Long

    /** Since boot. Never jumps, but starts again after a reboot. */
    fun elapsedMs(): Long
    fun zoneId(): String
}

/**
 * Converts since-boot times to one wall clock for a whole recording session. GPS fixes and media callbacks
 * are both stamped since boot, so songs and places line up even if the phone's clock is corrected on the way.
 */
class SessionClock(time: TimeSource) {
    private val offsetMs = time.wallMs() - time.elapsedMs()

    fun toWallMs(elapsedMs: Long): Long = elapsedMs + offsetMs
}
