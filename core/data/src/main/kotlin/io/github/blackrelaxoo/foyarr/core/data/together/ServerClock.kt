package io.github.blackrelaxoo.foyarr.core.data.together

/**
 * The server's clock, as seen from this device. Asking for the time takes a moment on the way there
 * and back; half of it is a good guess for each way, and the quicker the answer, the better the
 * guess, so of the last few answers the quickest one counts. [local] must not jump when somebody
 * sets the TV's clock.
 */
class ServerClock(private val local: () -> Long) {
    private class Answer(val offsetMs: Long, val roundTripMs: Long)

    private val answers = ArrayDeque<Answer>()

    /** Null until the server was asked once. */
    private val best: Answer? get() = answers.minByOrNull { it.roundTripMs }
    val known: Boolean get() = answers.isNotEmpty()

    /** How long a message takes one way. */
    val pingMs: Long get() = (best?.roundTripMs ?: 0) / 2

    /** The server's time now, in milliseconds since 1970. */
    fun now(): Long = local() + (best?.offsetMs ?: 0)

    /** Asks once with [ask]. */
    suspend fun measure(ask: suspend () -> ServerTime) {
        val sent = local()
        val answer = ask()
        add(sent, answer, local())
    }

    fun add(sentAt: Long, answer: ServerTime, backAt: Long) {
        val offset = ((answer.receivedAtMs - sentAt) + (answer.sentAtMs - backAt)) / 2
        val roundTrip = (backAt - sentAt) - (answer.sentAtMs - answer.receivedAtMs)
        answers.addLast(Answer(offset, roundTrip.coerceAtLeast(0)))
        if (answers.size > KEPT) answers.removeFirst()
    }

    fun forget() = answers.clear()

    private companion object {
        const val KEPT = 8
    }
}
