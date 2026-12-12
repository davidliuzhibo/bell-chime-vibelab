package com.vrgames.bianzhong.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * v0.5.0 (device feedback on 0.4.1): the mallets are no longer held at the end of the arm (the bells hang 1.3-1.55 m
 * away, the arm reaches about 0.9 m: nothing could be reached). Each mallet now hovers at the bell the player looks at
 * and is worked from afar by its hand: the left one at the bell's 侧鼓 (left side of the face), the right one at its
 * 正鼓 (middle). A short push of the hand forward and down (about 7.5 cm) swings the mallet's head into the face; pulling
 * the hand back raises it. Pure Kotlin in the hall's frame (x right, y up, -z ahead, eyes about 1.2 m up), times in
 * seconds, tested on the server.
 */

/**
 * A mallet hanging from its [pivot] (where the hand icon is): the handle runs [length] from the pivot to the head's
 * middle along [dir], swung by [theta] degrees from straight down toward the player. At theta 0 the head's flat face
 * lies on the bell's face; [scale] sizes the whole mallet to the bell's tier.
 */
data class MalletPose(val pivot: Vec3, val facing: Vec3, val right: Vec3, val length: Double, val scale: Double, val theta: Double) {
    val dir: Vec3 get() {
        val a = Math.toRadians(theta)
        return Vec3.UP * (-cos(a)) + facing * sin(a)
    }
    val head: Vec3 get() = pivot + dir * length

    /** The point of the head's striking face (the flat end of its drum, toward the bell). */
    val face: Vec3 get() = head + axes.third * (MalletGeometry.HEAD_HALF * scale)

    /**
     * The mallet's own axes in the hall: x the bell's right, y along the handle (pivot to head), z out of the head's
     * striking face (the head's drum lies along z). Right-handed (z = x × y).
     */
    val axes: Triple<Vec3, Vec3, Vec3> get() {
        val d = dir
        return Triple(right, d, right.cross(d))
    }
}

object MalletGeometry {
    /** Handle length (pivot to the head's middle) on the middle row. */
    const val BASE_LENGTH = 0.30
    /** Half the head drum's length and its radius, at scale 1 (render/MalletView builds it to these). */
    const val HEAD_HALF = 0.0375
    const val HEAD_RADIUS = 0.026
    /** The angle of a mallet whose hand is at rest. */
    const val REST_DEG = 45.0

    /** Bigger mallets for the big bells, smaller for the small ones. */
    fun scale(tier: Int) = when (tier) { 0 -> 1.2; 1 -> 1.0; else -> 0.75 }

    /** The part mallet [hand] strikes: left 侧鼓, right 正鼓. */
    fun part(hand: Int) = if (hand == 0) Part.SIDE else Part.MIDDLE

    /** Mallet [hand] at bell [spot], swung to [thetaDeg], shifted [lateral] metres along the bell's right. */
    fun pose(spot: BellSpot, hand: Int, thetaDeg: Double, lateral: Double = 0.0): MalletPose {
        val s = scale(spot.tier)
        val l = BASE_LENGTH * s
        val q = spot.strikePoint(hand) + spot.right * lateral
        val pivot = q + spot.facing * (HEAD_HALF * s) + Vec3.UP * l
        return MalletPose(pivot, spot.facing, spot.right, l, s, thetaDeg)
    }
}

/**
 * One hand working one mallet from afar. Its palm is measured from a rest position, taken when the hand first holds
 * still: moving it along the swing axis (toward the bell and down) turns the mallet's angle down to the face, back
 * raises it. A strike is the angle crossing [STRIKE_DEG] on the way down with the hand moving fast enough along the
 * axis; a slow push only touches. Readings that repeat (a tracker frozen on its last frame) never strike.
 */
class RemoteMallet(val hand: Int) {
    enum class Status(val zh: String) { NO_HAND("Not detected"), CALIBRATING("Aligning"), READY("Ready"), FROZEN("Tracking paused") }

    sealed interface Event {
        /** Struck at [at] (the crossing, interpolated between readings) with the hand at [speed] m/s along the swing. */
        data class Strike(val at: Double, val speed: Double, val before: Double, val after: Double) : Event
        /** The head came down onto the face too slowly to sound. */
        data class Touch(val speed: Double, val before: Double, val after: Double) : Event
        data class Changed(val status: Status, val why: String) : Event
    }

    var status = Status.NO_HAND; private set
    var rest: Vec3? = null; private set
    /** The mallet's angle (degrees): 0 the face on the bell, [MalletGeometry.REST_DEG] at rest. */
    var theta = MalletGeometry.REST_DEG; private set
    /** Sideways shift of the mallet (metres along the bell's right). */
    var lateral = 0.0; private set
    /** The hand's speed along the swing axis and in all (m/s, over the last [WINDOW_S]). */
    var speedAlong = 0.0; private set
    var handSpeed = 0.0; private set
    var palm: Vec3? = null; private set
    private var armed = true
    private val times = ArrayDeque<Double>()
    private val palms = ArrayDeque<Vec3>()
    private var lastStamp: Long? = null
    private var lastNewAt = NEVER
    private var clock = NEVER
    private var stillSince = NEVER
    private var stillSum = Vec3.ZERO
    private var stillN = 0
    private var fastAt = NEVER

    /** The mallet is on its way down (the target bell is not switched under it). */
    val swinging: Boolean get() = status == Status.READY && theta < MalletGeometry.REST_DEG - SWING_DEG
    /** Drawn faint, with the 「举手」 icon: no hand, or a frozen one. */
    val dim: Boolean get() = status == Status.NO_HAND || status == Status.FROZEN

    /** The hand moved faster than [FIST_SPEED] within [window] seconds of [t] (a pinch then is a fist in a swing). */
    fun fastWithin(t: Double, window: Double = FIST_WINDOW_S) = status == Status.READY && fastAt != NEVER && t - fastAt <= window

    /** The latest time this hand has been fed (0 before any). */
    fun clockNow(): Double = if (clock == NEVER) 0.0 else clock

    /** Seconds since the last fresh reading. */
    fun staleFor(t: Double) = if (lastNewAt == NEVER) Double.MAX_VALUE else t - lastNewAt

    /**
     * A reading of the palm at time [t0] (null: the hand is not tracked; [stamp] the tracker's own time if known, a
     * repeated stamp is a repeated reading), the swing [axis] and the sideways axis [side] toward the target bell.
     */
    fun sample(t0: Double, palm: Vec3?, stamp: Long?, axis: Vec3, side: Vec3): Event? {
        val t = if (clock == NEVER) t0 else max(t0, clock)
        val dt = if (clock == NEVER) 0.0 else t - clock
        clock = t
        if (palm == null) {
            this.palm = null
            lastStamp = null
            ease(dt)
            if (status == Status.NO_HAND) return null
            status = Status.NO_HAND
            clearMotion()
            return Event.Changed(status, "hand not tracked")
        }
        val prev = this.palm
        val repeated = (stamp != null && stamp == lastStamp) || (prev != null && palm.distanceTo(prev) < SAME_M)
        lastStamp = stamp
        if (repeated) {
            if (t - lastNewAt > DIM_S) {
                ease(dt)
                if (status == Status.READY || status == Status.CALIBRATING) {
                    status = Status.FROZEN
                    clearMotion()
                    return Event.Changed(status, "same reading for ${ms(t - lastNewAt)} ms")
                }
            }
            return null
        }
        this.palm = palm
        val gap = t - lastNewAt
        lastNewAt = t
        if (status == Status.NO_HAND || status == Status.FROZEN || gap > NO_STRIKE_S) {
            // Back after a gap: no speed across it (the jump of a thawed tracker is not a swing).
            clearMotion()
            push(t, palm)
            val r = rest
            val why = when {
                r == null -> "hand appeared"
                gap > RECALIBRATE_S -> "back after ${ms(gap)} ms"
                palm.distanceTo(r) > RECALIBRATE_M -> "back ${(palm.distanceTo(r) * 100).toInt()} cm from rest"
                else -> null
            }
            val was = status
            if (why != null || was == Status.CALIBRATING) {
                status = Status.CALIBRATING
                rest = null
                startStill(t, palm)
                return if (was != Status.CALIBRATING) Event.Changed(status, why ?: "resumed") else null
            }
            status = Status.READY
            theta = angleOf(palm - r!!, axis)
            armed = theta > REARM_DEG
            return if (was != Status.READY) Event.Changed(status, "resumed at its rest") else null
        }
        val prevT = times.lastOrNull() ?: run { push(t, palm); return null }
        push(t, palm)
        // The hand's velocity over the last WINDOW_S (at least the reading before this one).
        var ref = times.size - 2
        while (ref > 0 && times[ref - 1] >= t - WINDOW_S - 1e-9) ref--
        val span = t - times[ref]
        val v = if (span > 1e-6) (palm - palms[ref]) * (1.0 / span) else Vec3.ZERO
        handSpeed = v.length()
        speedAlong = v.dot(axis)
        if (handSpeed > FIST_SPEED) fastAt = t
        when (status) {
            Status.CALIBRATING -> {
                ease(dt)
                if (handSpeed >= STILL_SPEED) {
                    startStill(t, palm)
                    return null
                }
                stillSum += palm
                stillN++
                if (t - stillSince >= STILL_S && stillN >= 2) {
                    rest = stillSum * (1.0 / stillN)
                    status = Status.READY
                    theta = MalletGeometry.REST_DEG
                    lateral = 0.0
                    armed = true
                    return Event.Changed(status, "held still ${ms(t - stillSince)} ms")
                }
                return null
            }
            Status.READY -> {
                val r = rest ?: return null
                val before = theta
                val now = angleOf(palm - r, axis)
                theta = now
                lateral = ((palm - r).dot(side) * LATERAL_GAIN).coerceIn(-LATERAL_MAX, LATERAL_MAX)
                var ev: Event? = null
                if (armed && before > STRIKE_DEG && now <= STRIKE_DEG) {
                    armed = false
                    ev = if (speedAlong >= MIN_SPEED) {
                        val k = (before - STRIKE_DEG) / (before - now)
                        Event.Strike(prevT + (t - prevT) * k, speedAlong, before, now)
                    } else Event.Touch(speedAlong, before, now)
                }
                if (now > REARM_DEG) armed = true
                // A hand resting drifts slowly: the rest follows it.
                if (handSpeed < REST_FOLLOW_SPEED) rest = r + (palm - r) * min(1.0, (t - prevT) / REST_TAU_S)
                return ev
            }
            else -> return null
        }
    }

    /**
     * The rest is taken again from the next readings (the hall was placed again under the hands, or a test moved the
     * hand): calibrating if the hand is there.
     */
    fun recalibrate(why: String): Event? {
        rest = null
        clearMotion()
        palm = null
        lastNewAt = NEVER
        if (status == Status.NO_HAND || status == Status.CALIBRATING) return null
        status = Status.CALIBRATING
        return Event.Changed(status, why)
    }

    private fun push(t: Double, p: Vec3) {
        times.addLast(t)
        palms.addLast(p)
        while (times.size > 2 && times.first() < t - KEEP_S) { times.removeFirst(); palms.removeFirst() }
    }

    private fun clearMotion() {
        times.clear()
        palms.clear()
        handSpeed = 0.0
        speedAlong = 0.0
    }

    private fun startStill(t: Double, p: Vec3) {
        stillSince = t
        stillSum = p
        stillN = 1
    }

    /** No live hand: the mallet settles back to its resting angle. */
    private fun ease(dt: Double) {
        val k = min(1.0, dt / EASE_TAU_S)
        theta += (MalletGeometry.REST_DEG - theta) * k
        lateral *= 1 - k
    }

    companion object {
        /** The hand's travel along the swing axis that brings the head from rest onto the face (metres). */
        const val REACH_M = 0.08
        const val MIN_DEG = -4.0
        const val MAX_DEG = 80.0
        /** The head meets the face here (on the way down)... */
        const val STRIKE_DEG = 3.0
        /** ...and the mallet must rise past this before it can strike again. */
        const val REARM_DEG = 18.0
        /** Swinging: this far below the rest angle (the target bell is held meanwhile). */
        const val SWING_DEG = 12.0
        /** A strike needs this hand speed along the swing (m/s); [STRONG_SPEED] and up is full-voiced. */
        const val MIN_SPEED = 0.35
        const val STRONG_SPEED = 1.0
        const val WINDOW_S = 0.05
        const val KEEP_S = 0.2
        /** Calibration: the hand slower than this for [STILL_S] gives the rest. */
        const val STILL_SPEED = 0.12
        const val STILL_S = 0.25
        /** A resting hand (slower than this) drags the rest along, time constant [REST_TAU_S]. */
        const val REST_FOLLOW_SPEED = 0.05
        const val REST_TAU_S = 2.0
        /** Readings that repeat: after [NO_STRIKE_S] no strike can come from the next one; after [DIM_S] the mallet rests
         * and dims; back after [RECALIBRATE_S] or [RECALIBRATE_M] away from the rest, the rest is taken again. */
        const val NO_STRIKE_S = 0.15
        const val DIM_S = 0.4
        const val RECALIBRATE_S = 1.5
        const val RECALIBRATE_M = 0.30
        const val EASE_TAU_S = 0.25
        const val LATERAL_GAIN = 0.8
        const val LATERAL_MAX = 0.04
        /** A pinch by a hand faster than this within [FIST_WINDOW_S] is the fist of a swing, not a pinch. */
        const val FIST_SPEED = 0.3
        const val FIST_WINDOW_S = 0.15
        /** Two readings closer than this are the same reading. */
        const val SAME_M = 1e-5
        const val NEVER = -1e18

        fun angleOf(fromRest: Vec3, axis: Vec3): Double =
            (MalletGeometry.REST_DEG - MalletGeometry.REST_DEG / REACH_M * fromRest.dot(axis)).coerceIn(MIN_DEG, MAX_DEG)

        /** The bell's loudness for a strike at [speed] m/s: half at the slowest strike, full at [STRONG_SPEED]. */
        fun volume(speed: Double): Float = (0.5 + 0.5 * ((speed - MIN_SPEED) / (STRONG_SPEED - MIN_SPEED)).coerceIn(0.0, 1.0)).toFloat()

        private fun ms(s: Double) = (s * 1000).toInt()
    }
}

/**
 * Which bell the mallets wait at: the one nearest the head's forward ray, the bell expected now counting [EXPECTED_BONUS]
 * degrees nearer. It changes only for a bell clearly nearer ([MARGIN_DEG]) for [DWELL_S], never for one more than
 * [KEEP_DEG] off the ray, and not while a mallet swings (up to [SWING_LOCK_S]). A pinch on a bell, or the score when the
 * mallets follow it, sets the target outright.
 */
class TargetPicker {
    data class Switch(val from: Int?, val to: Int, val why: String)

    var current: Int? = null; private set
    private var candidate: Int? = null
    private var candidateSince = 0.0
    private var holdUntil = RemoteMallet.NEVER
    private var swingSince = RemoteMallet.NEVER

    fun update(t: Double, eye: Vec3?, fwd: Vec3?, spots: List<BellSpot>, expected: Int?, follow: Int?, swinging: Boolean): Switch? {
        if (follow != null) {
            candidate = null
            return if (follow != current) switchTo(follow, "follows the score") else null
        }
        if (t < holdUntil) return null
        if (eye == null || fwd == null || fwd.length() < 1e-6 || spots.isEmpty()) {
            return if (current == null && expected != null) switchTo(expected, "expected (no head ray)") else null
        }
        val f = fwd.normalized()
        fun eff(s: BellSpot) = angleDeg(f, s.centre - eye) - if (s.bell == expected) EXPECTED_BONUS else 0.0
        val best = spots.minByOrNull { eff(it) } ?: return null
        val cur = current ?: return switchTo(best.bell, "first look (%.1f°)".format(eff(best)))
        if (swinging) {
            if (swingSince == RemoteMallet.NEVER) swingSince = t
            if (t - swingSince < SWING_LOCK_S) {
                candidate = null
                return null
            }
        } else swingSince = RemoteMallet.NEVER
        if (best.bell == cur) {
            candidate = null
            return null
        }
        val bestEff = eff(best)
        val curEff = spots.firstOrNull { it.bell == cur }?.let { eff(it) } ?: Double.MAX_VALUE
        if (bestEff > KEEP_DEG || curEff - bestEff < MARGIN_DEG) {
            candidate = null
            return null
        }
        if (candidate != best.bell) {
            candidate = best.bell
            candidateSince = t
        }
        if (t - candidateSince < DWELL_S - 1e-9) return null
        return switchTo(best.bell, "looked at (%.1f° vs %.1f° for bell %d)".format(bestEff, curEff, cur))
    }

    /** A pinch on [bell] (or a test): the mallets go there now and stay [hold] seconds. */
    fun force(t: Double, bell: Int, hold: Double, why: String = "pinched"): Switch? {
        holdUntil = t + hold
        candidate = null
        return if (current != bell) switchTo(bell, why) else null
    }

    private fun switchTo(bell: Int, why: String): Switch {
        val s = Switch(current, bell, why)
        current = bell
        candidate = null
        return s
    }

    companion object {
        const val EXPECTED_BONUS = 10.0
        const val KEEP_DEG = 30.0
        const val MARGIN_DEG = 4.0
        const val DWELL_S = 0.07
        const val SWING_LOCK_S = 0.4

        fun angleDeg(a: Vec3, b: Vec3): Double {
            val la = a.length(); val lb = b.length()
            if (la < 1e-9 || lb < 1e-9) return 180.0
            return Math.toDegrees(acos((a.dot(b) / (la * lb)).coerceIn(-1.0, 1.0)))
        }
    }
}

/**
 * One stroke per bell when a mallet and a pinch strike it together: the second within [WINDOW_MS] by the other way
 * (mallet after pinch, pinch after mallet) is dropped.
 */
class HitGate(private val windowMs: Long = WINDOW_MS) {
    enum class Source { MALLET, PINCH }

    private val last = HashMap<Int, Pair<Long, Source>>()

    /** True if this stroke sounds. */
    fun pass(bell: Int, at: Long, src: Source): Boolean {
        val prev = last[bell]
        if (prev != null && prev.second != src && abs(at - prev.first) < windowMs) return false
        last[bell] = at to src
        return true
    }

    companion object {
        const val WINDOW_MS = 150L
    }
}

/**
 * Both remote mallets: the shared target bell (the [TargetPicker]), each hand's [RemoteMallet], and the flight from one
 * bell to the next (an ease-out arc toward the player, [FLIGHT_MIN_S] for neighbours up to [FLIGHT_MAX_S]). A strike
 * during a flight counts on the new bell.
 */
class RemoteMallets {
    sealed interface Outcome {
        data class Hit(val hand: Int, val bell: Int, val part: Part, val speed: Double, val at: Double, val before: Double, val after: Double, val inFlight: Boolean) : Outcome
        data class Touch(val hand: Int, val bell: Int, val speed: Double, val before: Double, val after: Double) : Outcome
        data class State(val hand: Int, val status: RemoteMallet.Status, val why: String, val rest: Vec3?) : Outcome
        data class Target(val from: Int?, val to: Int, val why: String, val flight: Double) : Outcome
    }

    private class Flight {
        var from: MalletPose? = null
        var start = RemoteMallet.NEVER
        var dur = 0.0
        var lastBase: Vec3? = null
    }

    val hands = arrayOf(RemoteMallet(0), RemoteMallet(1))
    val picker = TargetPicker()
    /** Where every bell is struck now (the restore chapter moves some). */
    var spots: List<BellSpot> = RackLayout.HOME
    var eye: Vec3 = DEFAULT_EYE; private set
    private val flights = arrayOf(Flight(), Flight())

    val target: Int? get() = picker.current

    fun spot(id: Int?): BellSpot? = id?.let { i -> spots.getOrNull(i)?.takeIf { it.bell == i } ?: spots.firstOrNull { it.bell == i } }

    /** The swing axis (toward the target bell, tipped down) and the sideways axis, from the eyes. */
    fun axes(): Pair<Vec3, Vec3> {
        val s = spot(target)
        val h = s?.let { Vec3(it.centre.x - eye.x, 0.0, it.centre.z - eye.z).normalized() }?.takeIf { it.length() > 0.5 } ?: Vec3(0.0, 0.0, -1.0)
        return (h * 0.8 + Vec3(0.0, -0.6, 0.0)).normalized() to h.cross(Vec3.UP).normalized()
    }

    /** The head's ray this frame: may move the mallets to another bell. */
    fun look(t: Double, eye: Vec3?, fwd: Vec3?, expected: Int?, follow: Int?): Outcome.Target? {
        val old = target
        val from = Array(2) { pose(it, t) }
        if (eye != null) this.eye = eye
        val sw = picker.update(t, eye, fwd, spots, expected, follow, hands.any { it.swinging })
        if (sw != null) return fly(t, sw, from)
        // The same bell moved (the restore chapter's swaps): the mallets fly after it.
        for (k in 0..1) {
            val s = spot(old) ?: continue
            val base = MalletGeometry.pose(s, k, 0.0).pivot
            val f = flights[k]
            val lb = f.lastBase
            f.lastBase = base
            if (lb != null && lb.distanceTo(base) > 0.05 && from[k] != null) start(k, t, from[k]!!, flightTime(lb.distanceTo(base)))
        }
        return null
    }

    /** A pinch on [bell]: both mallets fly there and stay [hold] seconds. */
    fun force(t: Double, bell: Int, hold: Double, why: String = "pinched"): Outcome.Target? {
        val from = Array(2) { pose(it, t) }
        val sw = picker.force(t, bell, hold, why) ?: return null
        return fly(t, sw, from)
    }

    private fun fly(t: Double, sw: TargetPicker.Switch, from: Array<MalletPose?>): Outcome.Target {
        var dist = 0.0
        val to = Array(2) { k -> spot(sw.to)?.let { MalletGeometry.pose(it, k, hands[k].theta, hands[k].lateral) } }
        for (k in 0..1) {
            val a = from[k]; val b = to[k]
            if (a != null && b != null) dist = max(dist, a.pivot.distanceTo(b.pivot))
        }
        val dur = if (from.all { it == null }) 0.0 else flightTime(dist)
        for (k in 0..1) {
            from[k]?.let { start(k, t, it, dur) }
            spot(sw.to)?.let { flights[k].lastBase = MalletGeometry.pose(it, k, 0.0).pivot }
        }
        return Outcome.Target(sw.from, sw.to, sw.why, dur)
    }

    private fun start(k: Int, t: Double, from: MalletPose, dur: Double) {
        val f = flights[k]
        f.from = from
        f.start = t
        f.dur = dur
    }

    /** True while mallet [k] is on its way to the target. */
    fun flying(k: Int, t: Double): Boolean = flights[k].let { it.from != null && t < it.start + it.dur }

    /** A reading of hand [k] (null: not tracked) at [t]. */
    fun feed(k: Int, t: Double, palm: Vec3?, stamp: Long? = null): Outcome? {
        val (a, side) = axes()
        val ev = hands[k].sample(t, palm, stamp, a, side) ?: return null
        val bell = target
        return when (ev) {
            is RemoteMallet.Event.Strike -> bell?.let { Outcome.Hit(k, it, MalletGeometry.part(k), ev.speed, ev.at, ev.before, ev.after, ev.at < flights[k].start + flights[k].dur) }
            is RemoteMallet.Event.Touch -> bell?.let { Outcome.Touch(k, it, ev.speed, ev.before, ev.after) }
            is RemoteMallet.Event.Changed -> Outcome.State(k, ev.status, ev.why, hands[k].rest)
        }
    }

    /** Both rests are taken again (the hall was placed again: the hands' readings jump in its frame). */
    fun recalibrate(why: String): List<Outcome> = (0..1).mapNotNull { k ->
        (hands[k].recalibrate(why) as? RemoteMallet.Event.Changed)?.let { Outcome.State(k, it.status, it.why, null) }
    }

    /** The pinching hand [hand] was swinging its mallet just now: the pinch is the fist of that swing. */
    fun pinchDuringSwing(hand: Int, t: Double): Boolean = hand in 0..1 && hands[hand].fastWithin(t)

    /** Where mallet [k] is drawn at [t], on its way to bell [id] (the target) if it is flying. */
    fun pose(k: Int, t: Double, id: Int? = target): MalletPose? {
        val s = spot(id) ?: return null
        val h = hands[k]
        val to = MalletGeometry.pose(s, k, h.theta, h.lateral)
        val f = flights[k]
        val from = f.from
        if (from == null || f.dur <= 0 || t >= f.start + f.dur) return to
        val x = ((t - f.start) / f.dur).coerceIn(0.0, 1.0)
        val u = 1 - (1 - x).pow(3)
        val mid = (from.pivot + to.pivot) * 0.5
        val toward = (eye - mid).normalized()
        val pivot = from.pivot + (to.pivot - from.pivot) * u + toward * (ARC_M * sin(PI * x))
        val y0 = atan2(from.facing.x, from.facing.z)
        var dy = atan2(to.facing.x, to.facing.z) - y0
        while (dy > PI) dy -= 2 * PI
        while (dy < -PI) dy += 2 * PI
        val yaw = y0 + dy * u
        return MalletPose(
            pivot, Vec3(sin(yaw), 0.0, cos(yaw)), Vec3(cos(yaw), 0.0, -sin(yaw)),
            from.length + (to.length - from.length) * u, from.scale + (to.scale - from.scale) * u, to.theta,
        )
    }

    companion object {
        const val FLIGHT_MIN_S = 0.08
        const val FLIGHT_MAX_S = 0.15
        const val ARC_M = 0.12
        /** After a pinch the mallets stay at the pinched bell this long. */
        const val PINCH_HOLD_S = 0.8
        val DEFAULT_EYE = Vec3(0.0, 1.2, 0.0)

        /** Neighbours (up to 0.45 m apart) in [FLIGHT_MIN_S], across the whole rack in [FLIGHT_MAX_S]. */
        fun flightTime(dist: Double) = FLIGHT_MIN_S + (FLIGHT_MAX_S - FLIGHT_MIN_S) * ((dist - 0.45) / 1.5).coerceIn(0.0, 1.0)
    }
}
