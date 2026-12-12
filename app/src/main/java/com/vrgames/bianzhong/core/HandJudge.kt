package com.vrgames.bianzhong.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * v0.4.1 (2026-11-20, the same code as 霹雳弹珠机 0.3.2): which hand made a system pinch, so that
 * the left hand strikes the 侧鼓 and the right hand the 正鼓. Pure Kotlin: times in milliseconds, positions in metres in
 * one frame (here the hall's), so nothing depends on the frame rate.
 *
 * Proven on the headset: the hand tracker's latest data can freeze on its last frame and still say isReady, and its
 * pinch strength is often not ready, or low, while the player pinches; the system's pinch event is reliable and carries
 * the pinching hand's position. So the event's own hand position decides, checked only against palms the tracker is
 * really following: a palm counts only if it moved within [FRESH_MS] (a frozen reading is no hand at all).
 *
 * Rules, in order:
 *  a. the event's hand position is clearly nearer (by [NEAR_MARGIN]) one fresh palm than the other;
 *  b. else the side of the body's middle it is on (within [MIDLINE] of the middle it is too close to call, unless the
 *     same hand pinched at nearly the same place just before);
 *  c. else the hand whose pinch strength rose most (by [RISE_MIN] at least) in the last [RISE_MS], fresh readings only;
 *  d. else nobody: the caller falls back on the part of the bell looked at.
 */
class HandJudge {
    /** One tracker reading of a hand: the palm in scene coordinates (null: not tracked), pinch strength and isReady. */
    data class HandSample(val palm: Vec3?, val pinch: Double?, val ready: Boolean)

    enum class Rule(val code: String, val zh: String) {
        NEAREST("nearest", "Hand position"),
        SIDE("side", "Left or right"),
        RISE("rise", "Finger motion"),
        NONE("none", ""),
    }

    /** [hand] 0 left, 1 right, -1 not known; [detail] for the log. */
    data class Verdict(val hand: Int, val rule: Rule, val detail: String)

    private class Track {
        var palm: Vec3? = null
        var movedAt = NEVER
        var pinch: Double? = null
        var ready = false
        /** The last pinch strength that counts: fresh palm and isReady. */
        var value: Double? = null
        val history = ArrayDeque<Pair<Long, Double>>()
    }

    private val tracks = arrayOf(Track(), Track())
    private var eye: Vec3? = null
    private var yaw = 0.0
    private var clock = NEVER
    private var lastSide: Triple<Long, Vec3, Int>? = null

    /** The eyes and the way the seat faces (degrees about y; 0 faces -z). */
    fun body(eye: Vec3?, yawDeg: Double) {
        this.eye = eye
        this.yaw = yawDeg
    }

    val eyes: Vec3? get() = eye

    /** Frame and event times can reach here a millisecond out of order: time never goes back. */
    fun time(now: Long): Long {
        if (now > clock) clock = now
        return clock
    }

    /** A tracker reading of both hands: every frame, and once more just before a pinch is decided. */
    fun sample(now0: Long, left: HandSample?, right: HandSample?) {
        val now = time(now0)
        for (k in 0..1) {
            val s = if (k == 0) left else right
            val t = tracks[k]
            val p = s?.palm
            val before = t.palm
            if (p != null && (before == null || p.distanceTo(before) > MOVE_EPS)) t.movedAt = now
            t.palm = p
            t.pinch = s?.pinch
            t.ready = s?.ready == true
            t.value = s?.pinch?.takeIf { t.ready && fresh(k, now) }
            while (t.history.isNotEmpty() && t.history.first().first < now - HISTORY_MS) t.history.removeFirst()
            t.value?.let { t.history.addLast(now to it) }
        }
    }

    /** Hand [k] (0 left, 1 right) is really being followed: its palm moved within [FRESH_MS]. */
    fun fresh(k: Int, now: Long): Boolean {
        val t = tracks[k]
        return t.palm != null && now - t.movedAt <= FRESH_MS
    }

    /** Hand [k]'s pinch strength if it counts (fresh and ready), else null. */
    fun value(k: Int): Double? = tracks[k].value

    /** How far [p] is across the seat's facing: negative on the player's left. Null without the eyes. */
    fun across(p: Vec3): Double? {
        val e = eye ?: return null
        val a = Math.toRadians(yaw)
        return (p.x - e.x) * cos(a) - (p.z - e.z) * sin(a)
    }

    /** As far from the eyes as an arm reaches; anything else is a conversion gone wrong. */
    fun reachable(p: Vec3): Boolean {
        val e = eye ?: return true
        return p.distanceTo(e) <= REACH
    }

    /** How much hand [k]'s pinch strength rose within the last [RISE_MS] (fresh, ready readings only). */
    fun rise(k: Int, now: Long): Double {
        var lo = Double.MAX_VALUE
        var best = 0.0
        for ((t, v) in tracks[k].history) {
            if (t < now - RISE_MS) continue
            lo = min(lo, v)
            best = max(best, v - lo)
        }
        return best
    }

    /** Which hand made a pinch whose hand was at [pos0] (scene coordinates, null if the event had none). */
    fun which(now0: Long, pos0: Vec3?): Verdict {
        val now = time(now0)
        val pos = pos0?.takeIf { reachable(it) }
        val info = describe(now, pos) + if (pos0 != null && pos == null) " pos=out-of-reach${fmt(pos0)}" else ""
        fun verdict(k: Int, rule: Rule, note: String = ""): Verdict {
            if (pos != null) lastSide = Triple(now, pos, k)
            return Verdict(k, rule, (if (note.isEmpty()) "" else "$note ") + info)
        }
        // a. Nearest fresh palm.
        if (pos != null) {
            val dl = if (fresh(0, now)) tracks[0].palm?.distanceTo(pos) else null
            val dr = if (fresh(1, now)) tracks[1].palm?.distanceTo(pos) else null
            val k = when {
                dl != null && dr != null -> if (min(dl, dr) <= NEAR_MAX && abs(dl - dr) >= NEAR_MARGIN) (if (dl < dr) 0 else 1) else -1
                dl != null -> if (dl <= NEAR_ONE) 0 else -1
                dr != null -> if (dr <= NEAR_ONE) 1 else -1
                else -> -1
            }
            if (k >= 0) return verdict(k, Rule.NEAREST)
        }
        // b. Side of the body's middle.
        val a = pos?.let { across(it) }
        if (pos != null && a != null) {
            if (abs(a) >= MIDLINE) return verdict(if (a < 0) 0 else 1, Rule.SIDE)
            val ls = lastSide
            if (ls != null && now - ls.first <= STICK_MS && ls.second.distanceTo(pos) <= STICK_DIST) return verdict(ls.third, Rule.SIDE, "near-middle-same-as-last")
        }
        // c. The pinch strength that rose.
        val rl = rise(0, now)
        val rr = rise(1, now)
        if (max(rl, rr) >= RISE_MIN && abs(rl - rr) >= RISE_MARGIN) return verdict(if (rl > rr) 0 else 1, Rule.RISE)
        return Verdict(-1, Rule.NONE, info)
    }

    /** Everything the decision looked at, for the log. */
    fun describe(now: Long, pos: Vec3?): String {
        val sb = StringBuilder()
        sb.append("pos=").append(pos?.let { fmt(it) } ?: "none")
        sb.append(" across=").append(pos?.let { across(it) }?.let { "%.3f".format(it) } ?: "-")
        for (k in 0..1) {
            val t = tracks[k]
            sb.append(if (k == 0) " L[" else " R[")
            if (t.palm == null) sb.append("no-palm") else {
                sb.append(if (fresh(k, now)) "fresh" else "STALE").append(" age=").append(now - t.movedAt).append("ms")
                sb.append(" palm=").append(fmt(t.palm!!))
                if (pos != null) sb.append(" d=").append("%.3f".format(t.palm!!.distanceTo(pos)))
            }
            sb.append(" ready=").append(t.ready).append(" v=").append(t.pinch?.let { "%.2f".format(it) } ?: "-")
            sb.append(" rise=").append("%.2f".format(rise(k, now))).append("]")
        }
        return sb.toString()
    }

    companion object {
        const val NEVER = Long.MIN_VALUE / 4
        /** A palm that has not moved for this long is a frozen reading. */
        const val FRESH_MS = 150L
        /** Smaller moves than this (metres) are the same reading again. */
        const val MOVE_EPS = 1e-5
        const val HISTORY_MS = 400L
        /** One palm must be this much nearer the pinch than the other (metres)... */
        const val NEAR_MARGIN = 0.06
        /** ...and itself at most this far from it (else the two frames do not agree). */
        const val NEAR_MAX = 0.25
        /** With only one fresh palm, it made the pinch if it is this close. */
        const val NEAR_ONE = 0.08
        /** Within this of the body's middle the side is too close to call (metres). */
        const val MIDLINE = 0.04
        /** ...unless the last pinch was this close by, this recently: then it was the same hand again. */
        const val STICK_DIST = 0.05
        const val STICK_MS = 3000L
        const val RISE_MS = 200L
        const val RISE_MIN = 0.25
        const val RISE_MARGIN = 0.10
        /** Farther from the eyes than an arm reaches (metres). */
        const val REACH = 1.2

        /**
         * A point given in the seat's frame relative to the eyes (x right, y up, z back: -z is ahead) in scene
         * coordinates; the seat faces [yawDeg] (0 faces -z, 90 faces -x).
         */
        fun fromSeat(eye: Vec3, yawDeg: Double, rel: Vec3): Vec3 {
            val a = Math.toRadians(yawDeg)
            return Vec3(eye.x + rel.x * cos(a) + rel.z * sin(a), eye.y + rel.y, eye.z - rel.x * sin(a) + rel.z * cos(a))
        }

        fun fmt(p: Vec3) = "(%.3f,%.3f,%.3f)".format(p.x, p.y, p.z)
    }
}
