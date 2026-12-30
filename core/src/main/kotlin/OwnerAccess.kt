package org.opengenesis.core

/** Only explicitly scheduled operations can run while the device is locked. */
object OwnerAccess {
    enum class Source { WIDGET, NOTIFICATION, AUTOMATION }

    fun acceptsBiometric(unlocked: Boolean, biometricResult: Boolean, now: Long, deadline: Long) =
        unlocked && biometricResult && now < deadline

    fun allows(
        registered: Boolean, saved: Boolean,
        unlocked: Boolean, source: Source, command: String?, biometricApproved: Boolean = false
    ): Boolean {
        if (!registered || !saved) return false
        return when (source) {
            Source.WIDGET -> unlocked && biometricApproved && command in setOf("LOCK", "CLIMATE_TOGGLE", "WARMUP_PRESET")
            Source.NOTIFICATION -> unlocked && command in setOf(
                "LOCK_NOW", "EXTEND", "STOP_CLIMATE", "STOP_CHARGE", "IGNORE_DOORS", "IGNORE_OPENINGS"
            )
            Source.AUTOMATION -> command == null
        }
    }
}

/** A widget PendingIntent may outlive the app. Approval never does. */
class WidgetApproval {
    private data class Grant(val token: String, val car: String, val widget: Int, val command: String, val time: Long)
    private var pending: Grant? = null

    @Synchronized fun issue(car: String, widget: Int, command: String, now: Long): String {
        val token = java.util.UUID.randomUUID().toString()
        pending = Grant(token, car, widget, command, now)
        return token
    }

    @Synchronized fun consume(token: String?, car: String, widget: Int, command: String?, now: Long): Boolean {
        val grant = pending ?: return false
        if (token != grant.token) return false
        pending = null
        return grant.car == car && grant.widget == widget && grant.command == command &&
            now - grant.time in 0L until 5_000L
    }
}
