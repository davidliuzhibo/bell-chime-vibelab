package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

/**
 * Placement is locked (2026-11-23: tables and scenes moved in new versions without being asked). Where the hall sits
 * relative to the player's eyes must stay as in 0.5.0, the last version passed on the device (2026-11-21; source copy
 * Pico_Vibe_Lab/提交包_20261121/BellChime). The numbers are read from the current code and held to 0.5.0's, and
 * nothing solid in front comes within 0.30 m of the eyes (horizontally).
 *
 * Hall frame: the player's feet at the origin, the eyes [SEAT_EYE] above it, facing -z; the frame's root is put at the
 * eyes' x/z, [SEAT_EYE] under the measured eye height, turned once to the settled heading.
 */
class PlacementLockTest {
    private val src = File("src/main/java/com/vrgames/bianzhong")
    private val stage = File(src, "content/HallStage.kt").readText()
    private val view = File(src, "render/HallView.kt").readText()

    private fun const(text: String, name: String): Double =
        Regex("const val $name = (-?[0-9.]+)f?").find(text)?.groupValues?.get(1)?.toDouble() ?: error("$name not found")

    /** The stage's put(PANEL_X, Vector3(x, y, z), pitch[, yaw]) in the hall frame (SEAT_EYE replaced by its value). */
    private fun panels(): Map<String, DoubleArray> {
        val seat = const(stage, "SEAT_EYE")
        return Regex("""put\((PANEL_\w+), Vector3\((-?[0-9.]+)f, (SEAT_EYE - [0-9.]+f|-?[0-9.]+f), (-?[0-9.]+)f\), (-?[0-9.]+)f(?:, (-?[0-9.]+)f)?\)""")
            .findAll(stage).associate { m ->
                val g = m.groupValues
                val y = if (g[3].startsWith("SEAT_EYE")) seat - g[3].removePrefix("SEAT_EYE - ").removeSuffix("f").toDouble() else g[3].removeSuffix("f").toDouble()
                g[1] to doubleArrayOf(g[2].toDouble(), y, g[4].toDouble(), g[5].toDouble(), g[6].ifEmpty { "0" }.toDouble())
            }
    }

    private fun measured(eye: Float): Float {
        val e = EyeHeight()
        repeat(EyeHeight.NEED + 2) { e.feed(0.1f, eye, -0.2f, 0.05) }
        return e.value!!
    }

    companion object {
        /** 0.5.0 (device-approved 2026-11-21). The eyes over the hall's floor (m). */
        const val SEAT_EYE = 1.2
        /** Per tier: arc radius, half spread (degrees), beam height over the hall floor. */
        val TIERS = listOf(Triple(1.55, 45.0, 0.98), Triple(1.35, 56.0, 1.47), Triple(1.42, 45.0, 1.86))
        /** The exhibit stands: x of each, their z, their height; the red trim's radius is the widest part. */
        val EXHIBIT_X = listOf(-0.42, 0.0, 0.42)
        const val EXHIBIT_Z = -0.78
        const val EXHIBIT_FOOT = 0.62
        const val EXHIBIT_R = 0.13
        /** The musicians' radius and bearing (degrees off straight ahead). */
        const val MUSICIAN_R = 1.75
        const val MUSICIAN_AZ = 98.0
        /** The panels: x, y (hall frame), z, pitch, yaw. */
        val PANELS = mapOf(
            "PANEL_CARD" to doubleArrayOf(0.0, 1.18, -0.85, 0.0, 0.0),
            "PANEL_INTRO" to doubleArrayOf(0.0, 1.18, -0.85, 0.0, 0.0),
            "PANEL_RESULT" to doubleArrayOf(0.0, 1.18, -0.85, 0.0, 0.0),
            "PANEL_HUD" to doubleArrayOf(0.0, 0.72, -0.62, -38.0, 0.0),
            "PANEL_FREE" to doubleArrayOf(0.0, 0.72, -0.62, -38.0, 0.0),
            "PANEL_NOTE" to doubleArrayOf(0.0, 1.66, -1.05, 8.0, 0.0),
            "PANEL_HANDS" to doubleArrayOf(0.0, 1.12, -0.75, 0.0, 0.0),
            "PANEL_EXHIBIT" to doubleArrayOf(0.0, 1.28, -0.92, 0.0, 0.0),
            "PANEL_MENU" to doubleArrayOf(-0.42, 0.7, -0.5, -40.0, 30.0),
        )
        const val BODY_CLEAR = 0.30
    }

    @Test
    fun hallSitsUnderTheEyesAs050() {
        assertEquals(SEAT_EYE, const(stage, "SEAT_EYE"), 1e-3)
        assertTrue("root = measured eyes − SEAT_EYE", stage.contains("private fun floorY() = (eyeY ?: EyeHeight.FALLBACK) - SEAT_EYE"))
        assertTrue("root at the eyes' x/z", stage.contains("placedAt = Vector3(eye.x, floorY(), eye.z)"))
        assertTrue("turned once to the settled heading, yaw only", stage.contains("it.transform().eulerAngles = EulerAngles(0f, facing, 0f)"))
        // Standing 1.65 m and seated 1.25 m: the floor of the hall lands 1.2 m under the eyes either way.
        for (eye in listOf(1.65f, 1.25f)) {
            val floor = measured(eye) - SEAT_EYE
            assertEquals(eye - 1.2, floor, 1e-3)
        }
    }

    @Test
    fun rackExhibitAndPanelsStayWhere050PutThem() {
        assertEquals(TIERS.size, RackLayout.TIERS.size)
        for (i in TIERS.indices) {
            assertEquals(TIERS[i].first, RackLayout.TIERS[i].first, 1e-3)
            assertEquals(TIERS[i].second, RackLayout.TIERS[i].second, 0.1)
            assertEquals(TIERS[i].third, RackLayout.TIERS[i].third, 1e-3)
        }
        assertEquals(EXHIBIT_Z, const(view, "EXHIBIT_Z"), 1e-3)
        assertEquals(EXHIBIT_FOOT, const(view, "EXHIBIT_FOOT"), 1e-3)
        assertTrue("exhibit stands from x −0.42 every 0.42 m", view.contains("var x = -0.42f") && view.contains("x += 0.42f"))
        assertTrue("exhibit trim radius $EXHIBIT_R", view.contains("createCylinder(0.012f, ${EXHIBIT_R}f)"))
        assertTrue("musicians at ${MUSICIAN_R} m, ±${MUSICIAN_AZ}°", view.contains("val r = $MUSICIAN_R") && view.contains("Math.toRadians(side * $MUSICIAN_AZ)"))
        val now = panels()
        for ((id, v) in PANELS) {
            val p = now[id] ?: error("$id not placed")
            for (i in v.indices) assertEquals("$id[$i]", v[i], p[i], if (i >= 3) 0.1 else 1e-3)
        }
    }

    @Test
    fun nothingSolidWithin30cmOfTheEyes() {
        val exhibitEdge = EXHIBIT_X.minOf { hypot(it, EXHIBIT_Z) } - EXHIBIT_R
        // A bell's face reaches its spot's centre; the bell body is no wider than the bell (half of it off the centre).
        val bellEdge = RackLayout.HOME.minOf { hypot(it.centre.x, it.centre.z) - it.width / 2 }
        assertTrue("exhibit stand near edge $exhibitEdge m", exhibitEdge >= BODY_CLEAR)
        assertTrue("nearest bell $bellEdge m", bellEdge >= BODY_CLEAR)
        assertTrue("musicians ${MUSICIAN_R - 0.45} m", MUSICIAN_R - 0.45 >= BODY_CLEAR)
        for ((id, v) in PANELS) assertTrue("$id ${hypot(v[0], v[2])} m", hypot(v[0], v[2]) >= BODY_CLEAR)
        println("placement: hall floor ${SEAT_EYE} m under the eyes; exhibit stand near edge ${"%.3f".format(exhibitEdge)} m ahead; nearest bell ${"%.3f".format(bellEdge)} m; rack radii ${TIERS.map { it.first }}; nearest panel ${"%.2f".format(PANELS.values.minOf { hypot(it[0], it[2]) })} m")
    }
}
