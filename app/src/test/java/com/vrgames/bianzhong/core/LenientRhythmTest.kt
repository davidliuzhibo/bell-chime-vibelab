package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.6.1 (device 2026-11-24, 小星星 on the near rack with held mallets: 正好 0 / 稍早稍晚 11 / 漏掉 33, accuracy 0%:
 * 「得分不可能只是 0……尽量放行，别把用户卡在第一关」). A player who strikes every note on the right bell but late, as the
 * headset's tracking and 0.6.0's mallet filter made every stroke, must pass; stray strokes cannot take a run to zero.
 */
class LenientRhythmTest {
    private fun play(lateBy: Double, jitter: Double, strayEvery: Int, mallet: Boolean): Performance {
        val p = Performance(Songs.TWINKLE)
        val r = java.util.Random(11)
        p.notes.forEachIndexed { i, n ->
            val t = n.time + lateBy + r.nextGaussian() * jitter
            p.advance(t)
            p.hit(t, n.bell, n.part, partAssist = true, mallet = mallet)
            // Now and then the mallet brushes a neighbour on the way.
            if (strayEvery > 0 && i % strayEvery == 0) p.hit(t + 0.05, Rack.BELLS[(n.bell.id + 1) % 18], Part.MIDDLE, true, mallet)
        }
        p.advance(p.length + 5)
        return p
    }

    @Test fun aSteadyButLatePlayerWithMalletsPasses() {
        // Every stroke 0.2 s late (0.6.0: all outside the 0.09 s 「正好」, many past 0.2 s and missed), 40 ms of spread.
        val p = play(0.2, 0.04, 0, mallet = true)
        println("late 0.2 s: acc ${p.accuracy()} perfect ${p.count(Judge.PERFECT)} miss ${p.count(Judge.MISS)} lag ${p.lag}")
        assertEquals(0, p.count(Judge.MISS))
        assertTrue(p.stars() >= 2)
        // The learned lag found the 0.2 s (within its 0.18 s bound).
        assertTrue(p.lag > 0.15)
    }

    @Test fun strayStrokesCostAtMostALittle() {
        val p = play(0.05, 0.03, 2, mallet = true)
        println("strays ${p.strays}: acc ${p.accuracy()}")
        assertTrue(p.strays >= 20)
        assertTrue(p.accuracy() >= 0.85)
    }

    @Test fun halfTheNotesInTimeIsNotZero() {
        // Every other note played, the rest missed: about half, never 0.
        val p = Performance(Songs.TWINKLE)
        p.notes.forEachIndexed { i, n -> p.advance(n.time); if (i % 2 == 0) p.hit(n.time + 0.1, n.bell, n.part, true, true) }
        p.advance(p.length + 5)
        assertTrue("acc ${p.accuracy()}", p.accuracy() in 0.4..0.6)
    }

    @Test fun pinchesAreNotLagCorrected() {
        val p = Performance(Songs.TWINKLE)
        val n = p.notes.first()
        val h = p.hit(n.time + 0.25, n.bell, n.part, true, mallet = false) as Performance.Hit.Struck
        assertEquals(Judge.LATE, h.judge)
        assertEquals(Performance.MALLET_LAG_S, p.lag, 1e-12)
    }
}
