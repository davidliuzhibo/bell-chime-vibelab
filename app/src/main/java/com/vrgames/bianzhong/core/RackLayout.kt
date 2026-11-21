package com.vrgames.bianzhong.core

import kotlin.math.cos
import kotlin.math.sin

/**
 * Where a bell can be struck (hall frame: the player's feet at the origin, eyes about 1.2 m up, facing -z):
 * [centre] the middle of its face (正鼓), [facing] the way the face looks (out, toward the player), [right] the bell's own
 * right (the player's right for a bell straight ahead), [height] and [width] of the bell. The 侧鼓 can be struck on
 * either side of the face: [leftSide] (the left mallet's, v0.5.0) and [rightSide] (the side light's, as before).
 */
data class BellSpot(val bell: Int, val tier: Int, val centre: Vec3, val facing: Vec3, val right: Vec3, val height: Double, val width: Double) {
    val leftSide: Vec3 get() = centre - right * (width * SIDE_OFFSET)
    val rightSide: Vec3 get() = centre + right * (width * SIDE_OFFSET)

    /** Where mallet [hand] strikes: the left one the 侧鼓 (left side), the right one the 正鼓 (middle). */
    fun strikePoint(hand: Int): Vec3 = if (hand == 0) leftSide else centre

    companion object {
        /** The 侧鼓 lies this share of the bell's width off the middle of the face. */
        const val SIDE_OFFSET = 0.38
    }
}

/**
 * The rack's layout: three tiers in arcs in front of the seat (moved here from render/HallView in v0.5.0 so the remote
 * mallets can be tested on the server with the real distances).
 */
object RackLayout {
    /** Per tier: arc radius, half the spread (degrees), and the beam's height. */
    val TIERS = listOf(Triple(1.55, 45.0, 0.98), Triple(1.35, 56.0, 1.47), Triple(1.42, 45.0, 1.86))
    /** A bell's width over its height (the 合瓦 shape, seen from the front). */
    const val WIDTH = 0.72

    /** Where the bell of [slot]'s place hangs: its top's middle and the yaw (degrees) that turns its face to the player. */
    fun anchor(slot: Bell): Pair<Vec3, Double> {
        val n = Rack.tierOf(slot.tier).size
        val (r, spread, top) = TIERS[slot.tier]
        val az = if (n == 1) 0.0 else -spread + 2 * spread * slot.slot / (n - 1)
        val a = Math.toRadians(az)
        return Vec3(r * sin(a), top, -r * cos(a)) to -az
    }

    /** Bell [b] hanging at the place of [slot] with height [height]: where it can be struck. */
    fun spot(b: Bell, slot: Bell = b, height: Double = b.height): BellSpot {
        val (top, yaw) = anchor(slot)
        val w = height * WIDTH
        val y = Math.toRadians(yaw)
        val face = Vec3(sin(y), 0.0, cos(y))
        val right = Vec3(cos(y), 0.0, -sin(y))
        val c = top + Vec3(0.0, -height * 0.62, 0.0) + face * (w * 0.28)
        return BellSpot(b.id, slot.tier, c, face, right, height, w)
    }

    /** Every bell where it belongs. */
    val HOME: List<BellSpot> = Rack.BELLS.map { spot(it) }
}
