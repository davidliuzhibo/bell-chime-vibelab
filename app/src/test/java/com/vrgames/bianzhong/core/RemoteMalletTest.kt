package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * v0.5.0: the remote mallets on the real rack (bells 1.3-1.55 m from the eyes, not the 0.6 m of the 0.3 tests): a short
 * push of a hand swings its mallet into the bell the head looks at; the left one strikes the 侧鼓, the right one the 正鼓.
 */
class RemoteMalletTest {
    private val eye = Vec3(0.0, 1.2, 0.0)
    private fun bell(tier: Int, slot: Int) = Rack.tierOf(tier).first { it.slot == slot }.id
    private val midL = bell(1, 3)
    private val midR = bell(1, 4)
    private fun rest(k: Int) = Vec3(if (k == 0) -0.16 else 0.16, 0.88, -0.30)
    private fun jig(i: Int) = Vec3(if (i % 2 == 0) 0.0002 else -0.0002, 0.0, 0.0)
    private fun spot(id: Int) = RackLayout.HOME[id]

    /** Mallets sent to [bellId], both hands held still at their rests for 0.4 s (they calibrate). Returns the clock. */
    private fun ready(m: RemoteMallets, bellId: Int, t0: Double = 0.0): Double {
        m.force(t0, bellId, 0.0, "test")
        var t = t0
        repeat(40) { i ->
            t += 0.01
            for (k in 0..1) m.feed(k, t, rest(k) + jig(i))
        }
        for (k in 0..1) assertEquals(RemoteMallet.Status.READY, m.hands[k].status)
        return t
    }

    /**
     * Hand [k] pushed [dist] metres along the swing axis in [secs] (steps of [step]), held 40 ms, back to the rest in
     * 0.2 s and still 40 ms. Returns what happened and the clock.
     */
    private fun swing(m: RemoteMallets, k: Int, t0: Double, dist: Double, secs: Double, step: Double = 0.005, back: Boolean = true): Pair<List<RemoteMallets.Outcome>, Double> {
        val out = ArrayList<RemoteMallets.Outcome>()
        val r = m.hands[k].rest!!
        val a = m.axes().first
        var t = t0
        fun at(p: Vec3) { t += step; m.feed(k, t, p)?.let { out += it } }
        val n = (secs / step).toInt().coerceAtLeast(1)
        for (i in 1..n) at(r + a * (dist * i / n))
        repeat(8) { at(r + a * dist + jig(it)) }
        if (back) {
            for (i in 1..40) at(r + a * (dist * (1 - i / 40.0)))
            repeat(8) { at(r + jig(it)) }
        }
        return out to t
    }

    private fun hits(o: List<RemoteMallets.Outcome>) = o.filterIsInstance<RemoteMallets.Outcome.Hit>()

    @Test
    fun aPushOfSevenAndAHalfCentimetresStrikesLeftTheSideDrumRightTheMiddle() {
        val m = RemoteMallets()
        val t = ready(m, midL)
        val (outL, t1) = swing(m, 0, t, 0.075, 0.075 / 0.6)
        val l = hits(outL).single()
        assertEquals(midL, l.bell)
        assertEquals(Part.SIDE, l.part)
        assertEquals(0.6, l.speed, 0.03)
        val (outR, _) = swing(m, 1, t1 + 0.05, 0.075, 0.075 / 0.6)
        val r = hits(outR).single()
        assertEquals(midL, r.bell)
        assertEquals(Part.MIDDLE, r.part)
        // At the strike the mallet's face is on the bell's face: the left one on its 侧鼓, the right one in the middle.
        val s = spot(midL)
        assertTrue(MalletGeometry.pose(s, 0, 0.0).face.distanceTo(s.leftSide) < 1e-9)
        assertTrue(MalletGeometry.pose(s, 1, 0.0).face.distanceTo(s.centre) < 1e-9)
        // A 0.6 m/s strike is not full-voiced; 1 m/s and up is.
        assertTrue(RemoteMallet.volume(l.speed) < 0.8f)
        assertEquals(1f, RemoteMallet.volume(1.2), 1e-6f)
    }

    @Test
    fun aSlowPushOnlyTouches() {
        val m = RemoteMallets()
        val t = ready(m, midL)
        val (out, _) = swing(m, 1, t, 0.09, 0.6)
        assertTrue(hits(out).isEmpty())
        val touch = out.filterIsInstance<RemoteMallets.Outcome.Touch>().single()
        assertTrue("slow: ${touch.speed}", touch.speed < RemoteMallet.MIN_SPEED)
    }

    @Test
    fun oneSwingIsOneStrokeUntilTheMalletRisesAgain() {
        val m = RemoteMallets()
        var t = ready(m, midL)
        val (first, t1) = swing(m, 1, t, 0.09, 0.11, back = false)
        assertEquals(1, hits(first).size)
        // Jiggling fast near the face (the angle stays under the re-arm angle): nothing more.
        t = t1
        val r = m.hands[1].rest!!
        val a = m.axes().first
        val more = ArrayList<RemoteMallets.Outcome>()
        for (i in 0 until 60) { t += 0.005; m.feed(1, t, r + a * (if ((i / 5) % 2 == 0) 0.09 else 0.06))?.let { more += it } }
        assertTrue(hits(more).isEmpty())
        // Back up, and down again: a second stroke.
        for (i in 1..40) { t += 0.005; m.feed(1, t, r + a * (0.06 * (1 - i / 40.0))) }
        val (second, _) = swing(m, 1, t, 0.09, 0.11)
        assertEquals(1, hits(second).size)
    }

    @Test
    fun leftAndRightAlternating22msApartBothCount() {
        val m = RemoteMallets()
        val t = ready(m, midL)
        val a = m.axes().first
        val rl = m.hands[0].rest!!
        val rr = m.hands[1].rest!!
        val out = ArrayList<RemoteMallets.Outcome>()
        // Left starts at t, right 0.22 s later, each pushing 9 cm in 0.1 s and coming back.
        fun palm(r: Vec3, s: Double): Vec3 = when {
            s < 0 -> r
            s < 0.1 -> r + a * (0.09 * s / 0.1)
            s < 0.15 -> r + a * 0.09
            s < 0.35 -> r + a * (0.09 * (1 - (s - 0.15) / 0.2))
            else -> r
        }
        var x = 0.0
        while (x < 0.7) {
            x += 0.005
            m.feed(0, t + x, palm(rl, x) + jig((x * 200).toInt()))?.let { out += it }
            m.feed(1, t + x, palm(rr, x - 0.22) + jig((x * 200).toInt()))?.let { out += it }
        }
        val h = hits(out)
        assertEquals(2, h.size)
        assertEquals(listOf(Part.SIDE, Part.MIDDLE), h.map { it.part })
        assertEquals(0.22, h[1].at - h[0].at, 0.01)
        // Both through the gate: two mallets are not a mallet and a pinch.
        val gate = HitGate()
        assertTrue(h.all { gate.pass(it.bell, (it.at * 1000).toLong(), HitGate.Source.MALLET) })
    }

    @Test
    fun aFrozenHandNeverStrikesAndItsMalletRests() {
        val m = RemoteMallets()
        var t = ready(m, midL)
        val r = m.hands[1].rest!!
        val a = m.axes().first
        // Halfway forward, then the tracker freezes there.
        for (i in 1..20) { t += 0.01; m.feed(1, t, r + a * (0.04 * i / 20)) }
        assertEquals(22.5, m.hands[1].theta, 1.0)
        val frozen = r + a * 0.04
        val out = ArrayList<RemoteMallets.Outcome>()
        repeat(100) { t += 0.01; m.feed(1, t, frozen)?.let { out += it } }
        assertEquals(RemoteMallet.Status.FROZEN, m.hands[1].status)
        assertTrue("rests: ${m.hands[1].theta}", m.hands[1].theta > 40)
        assertTrue(m.hands[1].dim)
        // It thaws with a jump forward (the hand had moved meanwhile): that is no swing.
        t += 0.01
        val o = m.feed(1, t, r + a * 0.095)
        out += listOfNotNull(o)
        assertTrue(hits(out).isEmpty())
        assertEquals(RemoteMallet.Status.READY, m.hands[1].status)
        // Gone for 2 s, then back: the rest is taken again.
        repeat(200) { t += 0.01; m.feed(1, t, r + a * 0.095) }
        t += 0.01
        val back = m.feed(1, t, r + Vec3(0.01, 0.0, 0.0)) as RemoteMallets.Outcome.State
        assertEquals(RemoteMallet.Status.CALIBRATING, back.status)
    }

    @Test
    fun aHandHeldStillCalibratesItsRest() {
        val m = RemoteMallets()
        m.force(0.0, midL, 0.0)
        var t = 0.0
        // Moving at 0.3 m/s: still calibrating.
        repeat(30) { t += 0.01; m.feed(0, t, rest(0) + Vec3(0.003 * it, 0.0, 0.0)) }
        assertEquals(RemoteMallet.Status.CALIBRATING, m.hands[0].status)
        val still = rest(0) + Vec3(0.09, 0.0, 0.0)
        repeat(20) { t += 0.01; m.feed(0, t, still + jig(it)) }
        assertEquals(RemoteMallet.Status.CALIBRATING, m.hands[0].status)
        repeat(10) { t += 0.01; m.feed(0, t, still + jig(it)) }
        assertEquals(RemoteMallet.Status.READY, m.hands[0].status)
        assertTrue(m.hands[0].rest!!.distanceTo(still) < 0.002)
    }

    @Test
    fun theStrikeTimeIsTheCrossingNotTheFrame() {
        val m = RemoteMallets()
        val t = ready(m, midL)
        // Coarse 20 ms readings at 0.5625 m/s (9 cm in 8 steps): the crossing (θ = 3°) is at 7.47 cm, 132.8 ms into the
        // push, between the 6th and 7th readings.
        val (out, _) = swing(m, 1, t, 0.09, 0.16, step = 0.02)
        val h = hits(out).single()
        val s = (MalletGeometry.REST_DEG - RemoteMallet.STRIKE_DEG) / MalletGeometry.REST_DEG * RemoteMallet.REACH_M
        assertEquals(t + s / (0.09 / 0.16), h.at, 0.002)
        assertEquals(0.5625, h.speed, 1e-6)
    }

    private fun towards(id: Int) = (spot(id).centre - eye).normalized()
    private fun mix(a: Vec3, b: Vec3, w: Double) = (a * (1 - w) + b * w).normalized()

    @Test
    fun theTargetChangesOnlyForABellClearlyNearerForAWhile() {
        val p = TargetPicker()
        val spots = RackLayout.HOME
        assertNotNull(p.update(0.0, eye, towards(midL), spots, null, null, false))
        assertEquals(midL, p.current)
        // Between the two, a little nearer the right one: under 4° better, it stays.
        val between = mix(towards(midL), towards(midR), 0.56)
        val dl = TargetPicker.angleDeg(between, spot(midL).centre - eye)
        val dr = TargetPicker.angleDeg(between, spot(midR).centre - eye)
        assertTrue("$dl $dr", dr < dl && dl - dr < TargetPicker.MARGIN_DEG)
        var t = 0.0
        repeat(30) { t += 0.01; assertNull(p.update(t, eye, between, spots, null, null, false)) }
        // Looking at the right one: not before 70 ms, then it switches.
        val look = towards(midR)
        val start = t
        var switched = -1.0
        while (t < start + 0.2) {
            t += 0.01
            if (p.update(t, eye, look, spots, null, null, false) != null) { switched = t; break }
        }
        assertEquals(midR, p.current)
        assertTrue("after ${switched - start}", switched - start >= TargetPicker.DWELL_S - 1e-9 && switched - start < 0.1)
        // Looking far off the rack (the menu): the target stays.
        repeat(20) { t += 0.01; p.update(t, eye, Vec3(-1.0, -0.6, 0.3).normalized(), spots, null, null, false) }
        assertEquals(midR, p.current)
    }

    @Test
    fun theBellExpectedNowWinsANearTie() {
        val p = TargetPicker()
        val spots = RackLayout.HOME
        p.force(0.0, midR, 0.0)
        // A little nearer the right one, but the left one is expected (the lesson's step, the next note).
        val d = mix(towards(midL), towards(midR), 0.62)
        var t = 0.0
        repeat(20) { t += 0.01; p.update(t, eye, d, spots, midL, null, false) }
        assertEquals(midL, p.current)
        // The score-following switch puts the mallets on the next note's bell whatever the head does.
        val far = bell(0, 0)
        p.update(t + 0.01, eye, d, spots, midL, far, false)
        assertEquals(far, p.current)
    }

    @Test
    fun aSwingingMalletKeepsItsBellUpTo04s() {
        val p = TargetPicker()
        val spots = RackLayout.HOME
        p.update(0.0, eye, towards(midL), spots, null, null, false)
        var t = 0.0
        var switched = -1.0
        while (t < 1.0 && switched < 0) {
            t += 0.01
            if (p.update(t, eye, towards(midR), spots, null, null, swinging = true) != null) switched = t
        }
        assertTrue("switched at $switched", switched >= TargetPicker.SWING_LOCK_S + TargetPicker.DWELL_S - 0.011)
        assertEquals(midR, p.current)
    }

    @Test
    fun theMalletsFlyQuicklyAndAStrikeOnTheWayCountsOnTheNewBell() {
        val m = RemoteMallets()
        var t = ready(m, midL)
        val near = m.force(t, midR, 0.0)!!
        assertEquals(RemoteMallets.FLIGHT_MIN_S, near.flight, 1e-9)
        t += 0.3
        // Across the rack: the bottom row's left bell to the top row's right bell.
        m.force(t, bell(0, 0), 0.0)
        t += 0.3
        val far = m.force(t, bell(2, 5), 0.0)!!
        assertTrue("far ${far.flight}", far.flight > RemoteMallets.FLIGHT_MIN_S && far.flight <= RemoteMallets.FLIGHT_MAX_S + 1e-9)
        // Halfway in time (ease-out: 87.5 % of the way), the mallet is between the two bells, bowed toward the player.
        val mid = m.pose(1, t + far.flight / 2)!!
        val from = MalletGeometry.pose(spot(bell(0, 0)), 1, m.hands[1].theta).pivot
        val to = MalletGeometry.pose(spot(bell(2, 5)), 1, m.hands[1].theta).pivot
        assertTrue(mid.pivot.distanceTo(from) > 0.1 && mid.pivot.distanceTo(to) > 0.1)
        val straight = from + (to - from) * 0.875
        val bow = straight.distanceTo(eye) - mid.pivot.distanceTo(eye)
        assertTrue("bowed $bow m toward the eyes", bow > 0.07 && bow <= RemoteMallets.ARC_M + 1e-9)
        // Arrived (up to the hand's small sideways shift).
        assertEquals(0.0, to.distanceTo(m.pose(1, t + far.flight + 0.01)!!.pivot), 0.002)
        // A fast swing right away lands during the flight, on the new bell.
        val (out, _) = swing(m, 1, t, 0.09, 0.07)
        val h = hits(out).single()
        assertEquals(bell(2, 5), h.bell)
        assertTrue(h.inFlight)
    }

    @Test
    fun theHeadsFlatFaceMeetsTheBell() {
        // The head's drum lies along the mallet's +z (MalletView turns the cylinder's y onto z, quat (0.7071068,0,0,0.7071068)).
        val q = doubleArrayOf(0.7071068, 0.0, 0.0, 0.7071068)
        val y = rotate(q, Vec3(0.0, 1.0, 0.0))
        assertTrue(y.distanceTo(Vec3(0.0, 0.0, 1.0)) < 1e-6)
        for (s in RackLayout.HOME) for (k in 0..1) {
            val p = MalletGeometry.pose(s, k, 0.0)
            val (x, yy, z) = p.axes
            assertTrue("bell ${s.bell}: ${z.dot(-s.facing)}", z.dot(-s.facing) > 0.999)
            assertTrue(x.cross(yy).distanceTo(z) < 1e-9)
            assertTrue(abs(x.dot(yy)) < 1e-9)
            // At rest the head hangs out toward the player, above the face.
            val rest = MalletGeometry.pose(s, k, MalletGeometry.REST_DEG)
            assertTrue((rest.head - s.strikePoint(k)).dot(s.facing) > 0.15 * p.scale)
        }
    }

    @Test
    fun aPinchAndAMalletTogetherAreOneStrokeAndAFistInASwingIsNoPinch() {
        val g = HitGate()
        assertTrue(g.pass(5, 1000, HitGate.Source.MALLET))
        assertFalse(g.pass(5, 1100, HitGate.Source.PINCH))
        assertTrue(g.pass(6, 1100, HitGate.Source.PINCH))
        assertTrue(g.pass(5, 1300, HitGate.Source.PINCH))
        assertFalse(g.pass(5, 1420, HitGate.Source.MALLET))
        assertTrue(g.pass(5, 1600, HitGate.Source.MALLET))
        val m = RemoteMallets()
        val t = ready(m, midL)
        val (_, t1) = swing(m, 0, t, 0.09, 0.1, back = false)
        assertTrue(m.pinchDuringSwing(0, t1 - 0.03))
        assertFalse(m.pinchDuringSwing(1, t1 - 0.03))
        assertFalse(m.pinchDuringSwing(-1, t1))
        var tt = t1
        repeat(30) { tt += 0.01; m.feed(0, tt, m.hands[0].palm!! + jig(it)) }
        assertFalse(m.pinchDuringSwing(0, tt))
    }

    @Test
    fun theBellsAreOutOfReachAndTheTwoMalletsDoNotOverlap() {
        for (s in RackLayout.HOME) {
            for (k in 0..1) {
                val d = s.strikePoint(k).distanceTo(eye)
                assertTrue("bell ${s.bell} at $d m", d in 1.25..1.6)
            }
            // The 侧鼓 of the left mallet is on the player's left of the middle.
            assertTrue((s.leftSide - s.centre).dot(s.right) < 0)
            // Both heads fit side by side on the face.
            val gap = s.leftSide.distanceTo(s.centre)
            assertTrue("bell ${s.bell}: $gap", gap >= 2 * MalletGeometry.HEAD_RADIUS * MalletGeometry.scale(s.tier) * 0.99)
        }
        // A hand moves 8 cm for a full stroke, wherever the bell hangs.
        assertEquals(0.0, RemoteMallet.angleOf(Vec3(0.0, -0.6, -0.8) * RemoteMallet.REACH_M, Vec3(0.0, -0.6, -0.8)), 1e-9)
    }

    private fun rotate(q: DoubleArray, v: Vec3): Vec3 {
        val (x, y, z, w) = q.toList()
        val u = Vec3(x, y, z)
        val t = u.cross(v) * 2.0
        return v + t * w + u.cross(t)
    }
}
