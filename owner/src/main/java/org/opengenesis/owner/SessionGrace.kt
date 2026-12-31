package org.opengenesis.owner

/** Activity-local only. All timestamps use elapsedRealtime, including time asleep. */
internal class SessionGrace {
    companion object { const val TIMEOUT_MS = 5 * 60_000L }

    private var stoppedAt: Long? = null

    fun background(now: Long) {
        if (stoppedAt == null) stoppedAt = now
    }

    fun expired(now: Long): Boolean {
        val start = stoppedAt ?: return false
        return now < start || now - start >= TIMEOUT_MS
    }

    fun clear() { stoppedAt = null }
}
