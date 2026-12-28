package io.github.blackrelaxoo.foyarr.core.player.together

import kotlin.math.abs

/** What [InStep] needs of a player. */
interface SteppedPlayer {
    /** There is something to play; before that nothing can be moved. */
    val loaded: Boolean

    /** It can play on from where it is. */
    val ready: Boolean
    val ended: Boolean

    /** It plays, or will as soon as it can. */
    val playing: Boolean
    val positionMs: Long

    /** 0 while unknown. */
    val durationMs: Long

    /** Somebody here looks at something again ("What did they say?"); the group goes on without them meanwhile. */
    val aside: Boolean
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setSpeed(speed: Float)
}

/**
 * Keeps one player where its group is. The group is either held at a position or running since a
 * moment on the server's clock; [step] compares that with the player and does the next small thing
 * about it. A little ahead or behind is made up by playing a touch slower or faster, more than a
 * second by one jump to where the group will be in a moment. A player that has to load tells the
 * group, which then waits.
 */
class InStep(private val serverNow: () -> Long, private val tell: Tell) {
    interface Tell {
        /** This device has to load; the group was at [positionMs]. */
        fun loading(positionMs: Long)

        /** This device can go on from [positionMs]. */
        fun ready(positionMs: Long)
    }

    private sealed interface Goal {
        data class Hold(val positionMs: Long) : Goal
        data class Run(val sinceMs: Long, val positionMs: Long) : Goal
    }

    private var goal: Goal? = null

    /** The group waits until it hears that this device is ready. */
    var owed = false
        private set

    /** The player was put where the goal wants it. */
    private var placed = false

    /** Jumped ahead of the group, to here, and waits for it to come by. */
    private var ahead: Long? = null
    private var stalledSince: Long? = null
    private var speed = 1f

    /** Making up a difference: since when, and how large it was. */
    private var correcting: Pair<Long, Long>? = null

    /** False when this player cannot change its speed, as with sound passed on to a receiver. */
    private var speedWorks = true
    private var lastJump = Long.MIN_VALUE / 2

    var player: SteppedPlayer? = null
        set(value) {
            if (field === value) return
            field = value
            restart()
            speed = 1f
            speedWorks = true
        }

    val running: Boolean get() = goal is Goal.Run

    /** Where the group is now, null while nothing plays. */
    val positionMs: Long?
        get() = when (val now = goal) {
            is Goal.Hold -> now.positionMs
            is Goal.Run -> now.at(serverNow())
            null -> null
        }

    /** Everybody stands at [positionMs]. [answer]: the group waits to hear that this device does too. */
    fun hold(positionMs: Long, answer: Boolean) {
        goal = Goal.Hold(positionMs)
        if (answer) owed = true
        restart()
    }

    /** Everybody plays from [positionMs], since (or from) [sinceMs] on the server's clock. */
    fun run(sinceMs: Long, positionMs: Long) {
        goal = Goal.Run(sinceMs, positionMs)
        owed = false
        restart()
    }

    /** The answer did not arrive: say it again. */
    fun tellAgain() {
        if (goal is Goal.Hold) owed = true
    }

    /** Nothing plays in the group. */
    fun clear() {
        goal = null
        owed = false
        restart()
    }

    private fun restart() {
        placed = false
        ahead = null
        stalledSince = null
        correcting = null
    }

    /** Does what is due and returns after how many milliseconds to look again. */
    fun step(): Long {
        val player = player ?: return TICK_MS
        val goal = goal ?: return TICK_MS
        if (!player.loaded || player.ended) return TICK_MS
        return when (goal) {
            is Goal.Hold -> {
                stand(player, goal.positionMs)
                if (owed && player.ready) {
                    owed = false
                    val here = player.positionMs
                    // A player may stop at the next key frame; the server does not mind half a second.
                    tell.ready(if (abs(here - goal.positionMs) <= SAME_PLACE_MS) goal.positionMs else here)
                }
                TICK_MS
            }
            is Goal.Run -> {
                val early = goal.sinceMs - serverNow()
                if (early > 0) {
                    stand(player, goal.positionMs)
                    early.coerceAtMost(TICK_MS)
                } else {
                    keepUp(player, goal)
                }
            }
        }
    }

    private fun stand(player: SteppedPlayer, positionMs: Long) {
        setSpeed(player, 1f)
        if (player.playing) player.pause()
        if (placed) return
        placed = true
        if (abs(player.positionMs - positionMs) > EXACT_MS) player.seekTo(positionMs)
    }

    private fun keepUp(player: SteppedPlayer, goal: Goal.Run): Long {
        val now = serverNow()
        val target = goal.at(now)
        if (player.aside) {
            setSpeed(player, 1f)
            restart()
            if (!player.playing) player.play()
            return TICK_MS
        }
        ahead?.let { return waitThere(player, it, target) }
        val behind = target - player.positionMs
        if (!player.playing) {
            if (abs(behind) > JUMP_MS) jump(player, target, now) else player.play()
            return TICK_MS
        }
        if (!player.ready) {
            val since = stalledSince ?: now.also { stalledSince = it }
            // A short hiccup is made up afterwards; for more the others wait.
            if (now - since > STALL_MS) hold(target)
            return TICK_MS
        }
        stalledSince = null
        correct(player, behind, target, now)
        return TICK_MS
    }

    private fun waitThere(player: SteppedPlayer, at: Long, target: Long): Long {
        if (target < at) return (at - target).coerceAtMost(TICK_MS)
        if (player.ready) {
            ahead = null
            player.play()
        } else if (target - at > STALL_MS) {
            hold(target)
        }
        return SOON_MS
    }

    /** This device cannot keep up now: the group waits for it at [target]. */
    private fun hold(target: Long) {
        hold(target, answer = true)
        tell.loading(target)
    }

    private fun correct(player: SteppedPlayer, behind: Long, target: Long, now: Long) {
        val off = abs(behind)
        when {
            off > JUMP_MS || (!speedWorks && off > AUDIBLE_MS && now - lastJump > JUMP_AGAIN_MS) -> jump(player, target, now)
            !speedWorks -> Unit
            correcting != null && off < IN_STEP_MS -> {
                correcting = null
                setSpeed(player, 1f)
            }
            correcting != null || off > OUT_OF_STEP_MS -> {
                val (since, before) = correcting ?: (now to off).also { correcting = it }
                if (now - since > GIVE_UP_MS && off > before * 3 / 4) {
                    // Sound that goes to the receiver as it is cannot be played any faster.
                    speedWorks = false
                    correcting = null
                    setSpeed(player, 1f)
                    return
                }
                val by = if (off > AUDIBLE_MS) QUICK else GENTLE
                setSpeed(player, if (behind > 0) 1f + by else 1f - by)
            }
        }
    }

    /** One jump to where the group will be shortly, so that loading there does not leave it behind again. */
    private fun jump(player: SteppedPlayer, target: Long, now: Long) {
        restart()
        setSpeed(player, 1f)
        lastJump = now
        val length = player.durationMs
        val at = if (length > 0) (target + LEAD_MS).coerceAtMost(length) else target + LEAD_MS
        player.pause()
        player.seekTo(at)
        ahead = at
    }

    private fun setSpeed(player: SteppedPlayer, next: Float) {
        if (speed == next) return
        speed = next
        player.setSpeed(next)
    }

    /** The player had a speed of its own before it came here. */
    fun normalSpeed() {
        speed = 1f
        player?.setSpeed(1f)
    }

    private fun Goal.Run.at(now: Long): Long = positionMs + (now - sinceMs).coerceAtLeast(0)

    companion object {
        const val TICK_MS = 100L
        private const val SOON_MS = 20L

        /** Standing still, this much difference is not worth loading again. */
        const val EXACT_MS = 100L

        /** What the server takes for the same place. */
        private const val SAME_PLACE_MS = 1_000L

        /** From here on it is made up; up to there it is in step. */
        const val OUT_OF_STEP_MS = 60L
        const val IN_STEP_MS = 20L
        private const val AUDIBLE_MS = 400L
        const val JUMP_MS = 1_000L
        const val LEAD_MS = 1_500L
        private const val JUMP_AGAIN_MS = 30_000L

        /** Loading for longer than this makes the others wait. */
        const val STALL_MS = 2_000L
        private const val GIVE_UP_MS = 10_000L
        private const val GENTLE = 0.02f
        private const val QUICK = 0.05f
    }
}
