package org.opengenesis.core

enum class Stage { SIGNED_OUT, VERIFY, READY, EXPIRED, LIMITED }

interface SignIn {
    fun begin(): Stage
    fun verify(): Stage
    fun clear()
}

// No credentials or codes are accepted by this simulator.
class DemoSignIn(private val mode: Scenario) : SignIn {
    private var pending = false

    override fun begin(): Stage {
        pending = mode != Scenario.LIMITED
        return if (pending) Stage.VERIFY else Stage.LIMITED
    }

    override fun verify(): Stage {
        if (!pending) return Stage.SIGNED_OUT
        clear()
        return if (mode == Scenario.EXPIRED) Stage.EXPIRED else Stage.READY
    }

    override fun clear() { pending = false }
}

class OwnerFlow(private val auth: SignIn, private val source: StatusSource) {
    var stage = Stage.SIGNED_OUT
        private set

    fun begin() {
        if (stage == Stage.SIGNED_OUT) stage = auth.begin()
    }

    fun verify() {
        if (stage == Stage.VERIFY) stage = auth.verify()
    }

    fun signOut() {
        auth.clear()
        stage = Stage.SIGNED_OUT
    }

    fun vehicles() = if (stage == Stage.READY) source.vehicles() else emptyList()

    fun refresh(session: Session, now: java.time.Instant): Session =
        if (session.selected in vehicles()) session.refresh(source, now)
        else session.select(null)
}
