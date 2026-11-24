package com.vrgames.bianzhong.core

import kotlin.math.exp
import kotlin.math.PI

/**
 * v0.6.0: a T-shaped mallet (丁字槌, as found with the Marquis Yi of Zeng's bells) held in a tracked hand. Pure: the stage
 * feeds the hand's joints (hall frame, true positions) and draws what comes out.
 *
 * The handle leaves the fist on the thumb's side and leans forward along the fingers, like a drumstick held loosely:
 * along 0.45 × (little knuckle → index knuckle) + 0.9 × (wrist → middle knuckle). So it points where the forearm and hand
 * point, which is what a seated player aims with. The crossbar (the head) lies across the handle, flat to the back of the
 * hand, and strikes with its side.
 */
data class MalletHold(val grip: Vec3, val handle: Vec3, val bar: Vec3, val head: Vec3)

object HeldMallet {
    /** Grip to the crossbar's middle (m). */
    const val LENGTH = 0.19
    /** The crossbar: half its length and its radius (m). */
    const val BAR_HALF = 0.04
    const val BAR_R = 0.013
    /** How far in front of the crossbar's middle a face is touched (m): the bar's radius and a little more. */
    const val STRIKE_R = 0.02
    /** How far the grip sits inside the fist, toward the palm, from the palm joint (m). */
    const val INTO_FIST = 0.02

    /**
     * The mallet in a hand from its joints: [palm], [wrist], the [index], [middle] and [little] knuckles (proximal
     * joints). [left] for the left hand. Null when the joints say nothing usable.
     */
    fun hold(palm: Vec3, wrist: Vec3, index: Vec3, middle: Vec3, little: Vec3, left: Boolean): MalletHold? {
        val across = (index - little).normalized()
        val fingers = (middle - wrist).normalized()
        if (across.length() < 0.5 || fingers.length() < 0.5) return null
        // The palm's normal (the way the palm faces): the right hand's is across × fingers, the left hand's the opposite.
        val n0 = if (left) fingers.cross(across) else across.cross(fingers)
        val n = n0.normalized()
        if (n.length() < 0.5) return null
        val handle = (across * 0.45 + fingers * 0.9).normalized()
        val grip = palm + n * INTO_FIST
        val bar0 = handle.cross(n).normalized()
        val bar = if (bar0.length() < 0.5) across else bar0
        return MalletHold(grip, handle, bar, grip + handle * LENGTH)
    }
}

/**
 * Smooths a mallet's pointing without lagging a swing (the 1€ filter on the handle's direction).
 * v0.6.1 (device 2026-11-24: 「木槌不是很跟手，手移动之后有一段延迟木槌才跟上」): 0.6.0's filter (1.6 Hz at rest) held a slowly
 * moving hand's mallet ~0.1 s behind, and strokes were judged on that late head, so in songs every stroke counted late.
 * Now only a hand at rest is smoothed, lightly (8 Hz, ~20 ms), which still takes the edge off the tracker's ~1–2° of
 * wander; any motion opens it at once.
 */
class HandleFilter(private val minCutoff: Double = 8.0, private val beta: Double = 12.0, private val dCutoff: Double = 4.0) {
    private var x: Vec3? = null
    private var dx = Vec3.ZERO
    private var lastT = 0.0

    fun reset() { x = null; dx = Vec3.ZERO }

    fun filter(t: Double, v: Vec3): Vec3 {
        val prev = x
        if (prev == null || t <= lastT) { x = v; lastT = t; return v }
        val dt = (t - lastT).coerceIn(1e-3, 0.1)
        lastT = t
        val rawD = (v - prev) * (1.0 / dt)
        dx = lerp(dx, rawD, alpha(dCutoff, dt))
        val cutoff = minCutoff + beta * dx.length()
        val out = lerp(prev, v, alpha(cutoff, dt)).normalized()
        x = out
        return out
    }

    private fun alpha(cutoff: Double, dt: Double): Double = 1.0 - exp(-2 * PI * cutoff * dt)
    private fun lerp(a: Vec3, b: Vec3, k: Double) = a + (b - a) * k
}
