package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v0.4.1: which hand pinched a bell (left 侧鼓, right 正鼓). The hall's frame: the seat faces -z, the eyes at
 * (0, 1.2, 0); hands about 35 cm below and ahead of them.
 */
class HandJudgeTest {
    private val eye = Vec3(0.0, 1.2, 0.0)

    private class Rig(eye: Vec3) {
        val j = HandJudge().also { it.body(eye, 0.0) }
        var now = 0L
        var left: (Long) -> HandJudge.HandSample? = { null }
        var right: (Long) -> HandJudge.HandSample? = { null }

        fun run(ms: Long) {
            val end = now + ms
            while (now < end) {
                now = minOf(end, now + 11)
                j.sample(now, left(now), right(now))
            }
        }

        fun which(pos: Vec3?) = j.which(now, pos)
    }

    private fun live(x: Double, pinch: (Long) -> Double?): (Long) -> HandJudge.HandSample? = { t ->
        HandJudge.HandSample(Vec3(x + (t % 7) * 0.0004, 0.85, -0.35), pinch(t), true)
    }

    private fun frozen(x: Double, pinch: Double): (Long) -> HandJudge.HandSample? = { HandJudge.HandSample(Vec3(x, 0.85, -0.35), pinch, true) }

    private fun at(x: Double) = Vec3(x, 0.85, -0.35)

    @Test
    fun aStaleRightReadingDoesNotMakeALeftPinchTheMiddle() {
        val r = Rig(eye)
        // The right hand's data froze, still "ready" and closed: 0.4.0 took it for the pinching hand (正鼓).
        r.right = frozen(0.2, 0.75)
        r.run(1000)
        val v = r.which(at(-0.2))
        assertEquals(0, v.hand)
        assertEquals(HandJudge.Rule.SIDE, v.rule)
    }

    @Test
    fun aRightPinchOnTheRightIsTheRightHand() {
        val r = Rig(eye)
        r.run(100)
        assertEquals(1, r.which(at(0.15)).hand)
    }

    @Test
    fun nearTheMiddleTheNearerFreshPalmDecides() {
        val r = Rig(eye)
        r.left = { t -> HandJudge.HandSample(Vec3(0.012 + (t % 5) * 0.0003, 0.85, -0.33), 0.3, true) }
        r.right = live(0.16) { 0.1 }
        r.run(500)
        val v = r.which(at(0.02))
        assertEquals(HandJudge.Rule.NEAREST, v.rule)
        assertEquals(0, v.hand)
    }

    @Test
    fun withoutAPositionTheRisingPinchDecides() {
        val r = Rig(eye)
        val start = 600L
        r.left = live(-0.2) { 0.1 }
        r.right = live(0.2) { t -> if (t < start) 0.2 else (0.2 + (t - start) * 0.004).coerceAtMost(0.8) }
        r.run(start + 150)
        val v = r.which(null)
        assertEquals(HandJudge.Rule.RISE, v.rule)
        assertEquals(1, v.hand)
    }

    @Test
    fun aFrozenRiseDoesNotCount() {
        val r = Rig(eye)
        r.right = frozen(0.2, 0.2)
        r.run(500)
        r.right = frozen(0.2, 0.9)
        r.run(150)
        assertEquals(-1, r.which(null).hand)
    }

    @Test
    fun withNothingKnownNobodyIsNamedSoTheGazeDecides() {
        val r = Rig(eye)
        r.run(100)
        assertEquals(-1, r.which(null).hand)
        // Out of reach (a conversion gone wrong) is no position at all.
        assertEquals(-1, r.which(Vec3(-3.0, 1.0, -0.5)).hand)
        // Too close to the middle to call, and no pinch just before there.
        assertEquals(-1, r.which(at(0.01)).hand)
    }

    @Test
    fun theSameHandNearTheMiddleKeepsItsSide() {
        val r = Rig(eye)
        r.run(100)
        assertEquals(1, r.which(at(0.042)).hand)
        r.run(400)
        assertEquals(1, r.which(at(-0.004)).hand)
        r.run(3500)
        assertEquals(-1, r.which(at(-0.004)).hand)
    }
}
