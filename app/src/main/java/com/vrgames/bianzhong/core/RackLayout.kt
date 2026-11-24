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
 * A rack's shape: per tier the arc radius, half the spread (degrees) and the beam's height (hall frame), and how much
 * smaller than [Bell.height] its bells are (per tier). v0.6.0: the hall's big rack ([RackLayout.HALL]) and the small one
 * within reach of the seat ([RackLayout.NEAR]) are two of these.
 */
data class RackGeometry(val tiers: List<Triple<Double, Double, Double>>, val sizes: List<Double>) {
    fun height(b: Bell) = b.height * sizes[b.tier]

    /** Where the bell of [slot]'s place hangs: its top's middle and the yaw (degrees) that turns its face to the player. */
    fun anchor(slot: Bell): Pair<Vec3, Double> {
        val n = Rack.tierOf(slot.tier).size
        val (r, spread, top) = tiers[slot.tier]
        val az = if (n == 1) 0.0 else -spread + 2 * spread * slot.slot / (n - 1)
        val a = Math.toRadians(az)
        return Vec3(r * sin(a), top, -r * cos(a)) to -az
    }

    /** Bell [b] hanging at the place of [slot] with height [height]: where it can be struck. */
    fun spot(b: Bell, slot: Bell = b, height: Double = height(b)): BellSpot {
        val (top, yaw) = anchor(slot)
        val w = height * RackLayout.WIDTH
        val y = Math.toRadians(yaw)
        val face = Vec3(sin(y), 0.0, cos(y))
        val right = Vec3(cos(y), 0.0, -sin(y))
        val c = top + Vec3(0.0, -height * 0.62, 0.0) + face * (w * 0.28)
        return BellSpot(b.id, slot.tier, c, face, right, height, w)
    }

    val home: List<BellSpot> by lazy { Rack.BELLS.map { spot(it) } }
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
    /** The hall frame puts the seated eyes this high (content/HallStage SEAT_EYE). */
    const val EYE = 1.2

    val HALL = RackGeometry(TIERS, listOf(1.0, 1.0, 1.0))

    /**
     * v0.6.0 (PICO 1124: 「眼手交互对仿乐器演奏类应用来说不太方便」): a small rack in front of the seat, struck with mallets
     * held in the hands. 18 bells, about half size (the top row less shrunk, 0.7: its faces stay 7.7–10 cm wide, wide enough to aim
     * at the middle or a side with a fist's 1–3 cm scatter), three tiers in arcs. Measured on the user's PICO (HandRecorder 0.2.0, 2026-11-24): a seated
     * fist strikes ~0.25–0.35 m ahead of the eyes; a held mallet's head reaches ~0.15 m beyond the fist, so the faces are
     * 0.51–0.54 m away (TRUE distance: the stage draws this rack shifted by the measured render offset, see
     * [RenderOffset]). The faces: big bells 0.50 m under the eyes, the middle row 0.28 m, the small bells 0.07 m.
     * Beam heights follow from the faces: top = face + 0.62 × the tier's typical height.
     */
    val NEAR = RackGeometry(
        listOf(
            Triple(0.575, 34.0, EYE - 0.50 + 0.62 * 0.200),
            Triple(0.555, 50.0, EYE - 0.28 + 0.62 * 0.137),
            Triple(0.530, 38.0, EYE - 0.07 + 0.62 * 0.123),
        ),
        listOf(0.43, 0.44, 0.70),
    )

    /** Where the bell of [slot]'s place hangs on the hall's rack. */
    fun anchor(slot: Bell): Pair<Vec3, Double> = HALL.anchor(slot)

    /** Bell [b] hanging at the place of [slot] with height [height] on the hall's rack: where it can be struck. */
    fun spot(b: Bell, slot: Bell = b, height: Double = b.height): BellSpot = HALL.spot(b, slot, height)

    /** Every bell where it belongs (the hall's rack). */
    val HOME: List<BellSpot> = Rack.BELLS.map { spot(it) }
}

/**
 * The headset's render offset, measured on the user's PICO (HandRecorder 0.2.0, 2026-11-24, four sessions, mm spread):
 * what the stage draws at a tracking-space point appears [ROOM] metres off it, along the room's +z as set by the last
 * long press of Home (the recentered back). Hands and head are read in tracking space, so something meant to be touched
 * where it is seen is drawn at (true place − offset). The hall's earlier placements were tuned by feel on the device with
 * the offset in them and stay as they are; only the near rack and the held mallets use this.
 */
object RenderOffset {
    val ROOM = Vec3(0.01, 0.0, 0.265)
}
