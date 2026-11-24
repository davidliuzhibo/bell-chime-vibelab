package com.vrgames.bianzhong.core

import kotlin.math.abs

/**
 * v0.6.0: strokes of the held mallets on the near rack (pure; the stage feeds each hand's mallet head every tracker
 * reading, hall frame, true positions).
 *
 * A stroke: the head's front ([HeldMallet.STRIKE_R] ahead of the crossbar's middle) goes through a bell's face from in
 * front, within the face ([SIDE_MARGIN] past its edges, the bell's height from its lip to its shoulder), moving into it at
 * [MIN_SPEED] or more (over the last [SPEED_WINDOW_S]). Slower is a touch: silent. Where it crosses says the part: the middle
 * [MIDDLE_SHARE] of the face's width is the 正鼓, further out the 侧鼓. Louder the faster ([volume]).
 * After a stroke that hand's mallet must come back out [REARM_M] in front of that bell before it can strike it again, and
 * strikes nothing for [DEBOUNCE_S]. A tracker gap or jump (no reading for [GAP_S], or the head leaping [JUMP_M]) is never a
 * swing.
 *
 * Tuned on the user's PICO (HandRecorder 0.2.0 bell_r / bell_l, 2026-11-24, after the render-offset correction): all 14
 * fist strikes went through the face, by 2–6 cm, at 0.44–1.27 m/s over 50 ms (NearStrikeReplayTest replays them).
 */
class NearStrike {
    sealed interface Event {
        val hand: Int
        val bell: Int
        data class Hit(override val hand: Int, override val bell: Int, val part: Part, val speed: Double, val at: Double, val lateral: Double) : Event
        data class Touch(override val hand: Int, override val bell: Int, val speed: Double) : Event
    }

    /** Where the bells hang now (the restore chapter swaps them). Replaced whole, never changed in place. */
    @Volatile var spots: List<BellSpot> = RackLayout.NEAR.home

    private class Hand {
        val ts = ArrayDeque<Double>()
        val ps = ArrayDeque<Vec3>()
        /** Bells this hand may strike again (its head has been back in front of them since). */
        val disarmed = HashSet<Int>()
        var lastHitAt = Double.NEGATIVE_INFINITY
        fun clear() { ts.clear(); ps.clear() }
    }

    private val hands = Array(2) { Hand() }

    /** Forget a hand's motion (it was lost, or the hall was placed again). */
    fun reset(hand: Int) { hands[hand].clear(); hands[hand].disarmed.clear() }

    /** Hand [hand]'s mallet head at [head] at time [t] (s), or null if the hand is not tracked. */
    fun feed(hand: Int, t: Double, head: Vec3?): Event? {
        val h = hands[hand]
        if (head == null) { h.clear(); return null }
        val prevT = h.ts.lastOrNull()
        val prev = h.ps.lastOrNull()
        if (prevT != null && t <= prevT) return null
        if (prev == null || prevT == null || t - prevT > GAP_S || head.distanceTo(prev) > JUMP_M) {
            h.clear()
            push(h, t, head)
            rearm(h, head)
            return null
        }
        push(h, t, head)
        var best: Pair<Double, Event>? = null
        for (s in spots) {
            val s0 = depth(s, prev)
            val s1 = depth(s, head)
            if (!(s0 > 0 && s1 <= 0)) continue
            val u = s0 / (s0 - s1)
            val at = prev + (head - prev) * u
            val rel = at - s.centre
            val lateral = rel.dot(s.right)
            val up = rel.y
            if (abs(lateral) > s.width / 2 + SIDE_MARGIN || up < -s.height * 0.40 - EDGE_MARGIN || up > s.height * 0.50 + EDGE_MARGIN) continue
            if (s.bell in h.disarmed || t - h.lastHitAt < DEBOUNCE_S) continue
            val speed = speedInto(h, s)
            val when_ = prevT + (t - prevT) * u
            val e: Event = if (speed >= MIN_SPEED) {
                val share = abs(lateral) / (s.width / 2)
                Event.Hit(hand, s.bell, if (share < MIDDLE_SHARE) Part.MIDDLE else Part.SIDE, speed, when_, lateral)
            } else Event.Touch(hand, s.bell, speed)
            if (best == null || u < best.first) best = u to e
        }
        rearm(h, head)
        val e = best?.second ?: return null
        h.disarmed += e.bell
        if (e is Event.Hit) h.lastHitAt = e.at
        return e
    }

    /** How far the head's front is in front of [s]'s face (m; negative: through it). */
    private fun depth(s: BellSpot, head: Vec3) = (head - s.centre).dot(s.facing) - HeldMallet.STRIKE_R

    private fun rearm(h: Hand, head: Vec3) {
        if (h.disarmed.isEmpty()) return
        h.disarmed.removeAll { id -> spots.firstOrNull { it.bell == id }?.let { depth(it, head) > REARM_M } ?: true }
    }

    private fun push(h: Hand, t: Double, p: Vec3) {
        h.ts.addLast(t); h.ps.addLast(p)
        while (h.ts.size > 2 && t - h.ts.first() > SPEED_WINDOW_S * 2) { h.ts.removeFirst(); h.ps.removeFirst() }
    }

    /** The head's speed into [s]'s face over the last [SPEED_WINDOW_S] (or the readings there are). */
    private fun speedInto(h: Hand, s: BellSpot): Double {
        val t1 = h.ts.last()
        var k = h.ts.size - 2
        while (k > 0 && t1 - h.ts[k] < SPEED_WINDOW_S) k--
        val dt = t1 - h.ts[k]
        if (dt <= 1e-6) return 0.0
        return (depth(s, h.ps[k]) - depth(s, h.ps.last())) / dt
    }

    companion object {
        const val MIN_SPEED = 0.20
        const val STRONG_SPEED = 1.2
        const val SPEED_WINDOW_S = 0.05
        const val MIDDLE_SHARE = 0.45
        const val SIDE_MARGIN = 0.015
        const val EDGE_MARGIN = 0.01
        const val REARM_M = 0.02
        const val DEBOUNCE_S = 0.06
        const val GAP_S = 0.12
        const val JUMP_M = 0.25

        /** A stroke's loudness from its speed: soft at [MIN_SPEED], full from [STRONG_SPEED]. */
        fun volume(speed: Double): Float = (0.35 + 0.65 * ((speed - MIN_SPEED) / (STRONG_SPEED - MIN_SPEED)).coerceIn(0.0, 1.0)).toFloat()
    }
}
