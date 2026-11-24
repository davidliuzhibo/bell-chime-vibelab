package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.6.0: strokes of the held mallets on the near rack, on its real layout. */
class NearStrikeTest {
    private val spots = RackLayout.NEAR.home

    /** A swing of the head into [s]'s face at [lateral] (share of half the width) at [speed] m/s, in 11 ms readings. */
    private fun swing(d: NearStrike, hand: Int, s: BellSpot, lateral: Double, speed: Double, t0: Double = 0.0, from: Double = 0.12, to: Double = -0.03): List<NearStrike.Event> {
        val out = ArrayList<NearStrike.Event>()
        val base = s.centre + s.right * (lateral * s.width / 2)
        var t = t0
        var dd = from
        while (dd > to) {
            d.feed(hand, t, base + s.facing * (dd + HeldMallet.STRIKE_R))?.let { out += it }
            t += 0.011
            dd -= speed * 0.011
        }
        return out
    }

    @Test fun aSwingIntoTheMiddleRingsTheMiddleTone() {
        for (s in spots) {
            val d = NearStrike()
            val e = swing(d, 1, s, 0.0, 0.8).single() as NearStrike.Event.Hit
            assertEquals(s.bell, e.bell)
            assertEquals(Part.MIDDLE, e.part)
            assertEquals(0.8, e.speed, 0.05)
        }
    }

    @Test fun aSwingNearTheEdgeRingsTheSideTone() {
        for (s in spots) for (side in listOf(-0.75, 0.75)) {
            val e = swing(NearStrike(), 0, s, side, 0.8).single() as NearStrike.Event.Hit
            assertEquals("bell ${s.bell} at $side", s.bell, e.bell)
            assertEquals(Part.SIDE, e.part)
        }
    }

    @Test fun aSlowPushIsASilentTouch() {
        val e = swing(NearStrike(), 1, spots[5], 0.0, 0.1).single()
        assertTrue(e is NearStrike.Event.Touch)
    }

    @Test fun oneSwingOneStrokeUntilTheMalletComesBack() {
        val d = NearStrike()
        val s = spots[8]
        assertEquals(1, swing(d, 1, s, 0.0, 0.8).size)
        // Wiggling inside the bell does not strike again.
        assertTrue(swing(d, 1, s, 0.0, 0.8, t0 = 1.0, from = 0.01, to = -0.05).isEmpty())
        // Back out in front (more than 2 cm) and in again: a second stroke.
        assertEquals(1, swing(d, 1, s, 0.0, 0.8, t0 = 2.0).filterIsInstance<NearStrike.Event.Hit>().size)
    }

    @Test fun theTwoHandsStrikeOnTheirOwn() {
        val d = NearStrike()
        val s = spots[9]
        assertEquals(1, swing(d, 0, s, -0.7, 0.9).size)
        assertEquals(1, swing(d, 1, s, 0.0, 0.9, t0 = 0.05).size)
    }

    @Test fun beside_or_below_a_bell_nothing_rings() {
        val d = NearStrike()
        val s = spots.first { it.tier == 1 && it.bell == Rack.tierOf(1)[3].id }
        // Between two bells of the row: half a width past this one's edge.
        assertTrue(swing(d, 1, s, 1.8, 0.8).none { it is NearStrike.Event.Hit && it.bell == s.bell })
    }

    @Test fun aTrackingJumpOrGapIsNoSwing() {
        val d = NearStrike()
        val s = spots[3]
        val front = s.centre + s.facing * 0.3
        val behind = s.centre - s.facing * 0.05
        d.feed(1, 0.0, front)
        assertNull(d.feed(1, 0.011, behind))
        // A gap: in front, then 0.2 s later through it.
        val d2 = NearStrike()
        d2.feed(1, 0.0, s.centre + s.facing * 0.05)
        assertNull(d2.feed(1, 0.2, behind))
        // Lost hand: forgotten.
        d2.feed(1, 0.3, null)
        assertNull(d2.feed(1, 0.311, behind))
    }

    @Test fun theFirstFaceOnTheWayIsStruck() {
        // A head driven down through a top bell's front toward the middle row: the top bell, once.
        val d = NearStrike()
        val s = spots.first { it.tier == 2 }
        val out = swing(d, 1, s, 0.0, 1.0, from = 0.08, to = -0.08)
        assertEquals(listOf(s.bell), out.map { it.bell })
    }

    @Test fun louderTheFaster() {
        assertTrue(NearStrike.volume(0.25) < NearStrike.volume(0.8))
        assertEquals(1f, NearStrike.volume(2.0), 1e-6f)
        assertTrue(NearStrike.volume(0.2) >= 0.3f)
    }

    @Test fun swappedBellsStrikeWhereTheyHang() {
        val d = NearStrike()
        val a = Rack.tierOf(1)[2]; val b = Rack.tierOf(1)[5]
        d.spots = Rack.BELLS.map { x -> RackLayout.NEAR.spot(x, if (x == a) b else if (x == b) a else x) }
        val atB = RackLayout.NEAR.spot(b)
        val e = swing(d, 1, atB, 0.0, 0.8).single() as NearStrike.Event.Hit
        assertNotNull(e)
        assertEquals(a.id, e.bell)
    }
}
