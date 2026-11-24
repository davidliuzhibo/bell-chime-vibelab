package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** v0.6.0: the near rack is within a seated player's mallet reach, and its bells are far enough apart to aim at. */
class NearRackTest {
    private val g = RackLayout.NEAR
    private val eye = Vec3(0.0, RackLayout.EYE, 0.0)
    private val shoulderR = eye + Vec3(0.18, -0.22, -0.02)
    private val shoulderL = eye + Vec3(-0.18, -0.22, -0.02)

    @Test fun eighteenBellsAboutHalfSize() {
        assertEquals(18, g.home.size)
        for (b in Rack.BELLS) {
            val k = g.height(b) / b.height
            assertTrue("bell ${b.id} ×$k", k in 0.4..0.72)
        }
        // The top row's faces are wide enough to aim at the middle or a side (a fist lands 1–3 cm off).
        for (s in g.home.filter { it.tier == 2 }) assertTrue("bell ${s.bell} ${s.width}", s.width >= 0.075)
    }

    @Test fun everyFaceIsWithinAMalletsReachAndNotInTheFace() {
        for (s in g.home) {
            val flat = hypot(s.centre.x - eye.x, s.centre.z - eye.z)
            assertTrue("bell ${s.bell} ${"%.2f".format(flat)} m ahead", flat in 0.48..0.56)
            // The fist holds the mallet ~0.15 m back from its head: from the nearer shoulder that is an easy reach.
            val fist = s.centre + s.facing * 0.15
            val d = minOf(fist.distanceTo(shoulderR), fist.distanceTo(shoulderL))
            assertTrue("bell ${s.bell}: the fist ${"%.2f".format(d)} m from a shoulder", d <= 0.50)
            val below = eye.y - s.centre.y
            assertTrue("bell ${s.bell} ${"%.2f".format(below)} m under the eyes", below in 0.03..0.56)
        }
    }

    @Test fun neighboursDoNotTouch() {
        for (t in 0..2) {
            val row = g.home.filter { it.tier == t }.sortedBy { Rack.BELLS[it.bell].slot }
            for ((a, b) in row.zipWithNext()) {
                val gap = hypot(a.centre.x - b.centre.x, a.centre.z - b.centre.z) - (a.width + b.width) / 2
                assertTrue("tier $t bells ${a.bell}/${b.bell}: gap ${"%.3f".format(gap)}", gap >= 0.02)
            }
        }
        // Each row's lips stay above the beam of the row under it (the beam is at a bell's top).
        for (t in 1..2) {
            val lowest = Rack.tierOf(t).minOf { val (top, _) = g.anchor(it); top.y - g.height(it) }
            val beamUnder = g.tiers[t - 1].third
            assertTrue("tier $t lips ${"%.3f".format(lowest)} over the beam ${"%.3f".format(beamUnder)}", lowest > beamUnder + 0.01)
        }
    }

    @Test fun theRenderOffsetPointsBackAlongTheRoom() {
        // Measured: drawn things appear ~0.265 m toward the room's +z (the player's back after a recenter).
        assertEquals(0.265, RenderOffset.ROOM.z, 0.02)
        assertTrue(abs(RenderOffset.ROOM.x) < 0.02 && RenderOffset.ROOM.y == 0.0)
    }

    @Test fun aRightHandPalmDownHoldsTheMalletForwardAndToTheThumb() {
        val palm = Vec3(0.15, 0.8, -0.30)
        val m = HeldMallet.hold(
            palm = palm, wrist = palm + Vec3(0.0, 0.0, 0.07), index = palm + Vec3(-0.035, 0.0, -0.035),
            middle = palm + Vec3(0.0, 0.0, -0.04), little = palm + Vec3(0.04, 0.0, -0.03), left = false,
        )
        assertNotNull(m)
        m!!
        assertTrue("forward ${m.handle}", m.handle.z < -0.8)
        assertTrue("toward the thumb (left) ${m.handle}", m.handle.x < -0.2)
        assertEquals(HeldMallet.LENGTH, m.head.distanceTo(m.grip), 1e-9)
        // The grip is inside the fist: under the palm (it faces down).
        assertTrue(m.grip.y < palm.y)
        assertEquals(0.0, m.bar.dot(m.handle), 1e-9)
    }

    @Test fun theLeftHandMirrorsTheRight() {
        val palm = Vec3(-0.15, 0.8, -0.30)
        val m = HeldMallet.hold(
            palm = palm, wrist = palm + Vec3(0.0, 0.0, 0.07), index = palm + Vec3(0.035, 0.0, -0.035),
            middle = palm + Vec3(0.0, 0.0, -0.04), little = palm + Vec3(-0.04, 0.0, -0.03), left = true,
        )!!
        assertTrue(m.handle.z < -0.8 && m.handle.x > 0.2)
        assertTrue(m.grip.y < palm.y)
    }

    private fun dir(deg: Double) = Vec3(kotlin.math.sin(Math.toRadians(deg)), 0.0, -kotlin.math.cos(Math.toRadians(deg)))
    private fun angle(a: Vec3, b: Vec3) = Math.toDegrees(kotlin.math.acos(a.dot(b).coerceIn(-1.0, 1.0)))

    @Test fun theHandleFilterTakesTheEdgeOffWanderAtRest() {
        val f = HandleFilter()
        val r = java.util.Random(7)
        var worst = 0.0
        // ±1.5° of random wander at 90 Hz on a still hand: the output wanders less.
        for (i in 0 until 180) {
            val out = f.filter(i / 90.0, dir(r.nextGaussian() * 0.75))
            if (i > 20) worst = maxOf(worst, angle(out, dir(0.0)))
        }
        assertTrue("wander $worst°", worst < 1.6)
    }

    @Test fun theMalletKeepsUpWithTheHand() {
        // v0.6.1 (device: 「手移动之后，有一段延迟之后，木槌才跟上」): a slow turn (20°/s) and a swing (60° in 0.1 s) are followed
        // within a degree or two at once; 0.6.0's filter trailed the slow turn by ~0.1 s.
        val f = HandleFilter()
        var out = dir(0.0)
        for (i in 0..90) out = f.filter(i / 90.0, dir(20.0 * i / 90.0))
        assertTrue("slow turn lag ${angle(out, dir(20.0))}°", angle(out, dir(20.0)) < 1.5)
        val t0 = 2.0
        for (i in 1..9) out = f.filter(t0 + i / 90.0, dir(20.0 + 60.0 * i / 9.0))
        assertTrue("swing lag ${angle(out, dir(80.0))}°", angle(out, dir(80.0)) < 3.0)
    }
}
