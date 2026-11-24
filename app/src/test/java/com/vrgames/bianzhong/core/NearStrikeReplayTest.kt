package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * v0.6.0: the stroke detector on real motion. HandRecorder 0.2.0 on the user's PICO (2026-11-24): a seated player struck
 * lit gold dots on a near rack of 18 bells with the fist, 7 per hand (test resources replay/bell_r.csv, bell_l.csv: the
 * fist's front knuckle, render offset already taken off). The detector, with the knuckle as the mallet head and the
 * recorder's bell faces, must find every one of those strokes on the lit bell, and next to nothing else.
 */
class NearStrikeReplayTest {
    private class Take(val spots: List<BellSpot>, val ids: Map<String, Int>, val cues: List<Triple<Double, Double, String>>, val rows: List<Pair<Double, Vec3>>)

    private fun load(name: String): Take {
        val lines = File("src/test/resources/replay/$name.csv").readLines()
        val targets = lines.first { it.startsWith("# targets:") }.removePrefix("# targets:").trim().split(" ")
        val tierN = intArrayOf(4, 8, 6)
        val heights = doubleArrayOf(0.22, 0.15, 0.11)
        val ids = HashMap<String, Int>()
        val spots = targets.mapIndexed { i, tok ->
            val (id, at) = tok.split("@")
            val p = at.split(";").map { it.toDouble() }
            val f = id.split(":")
            val tier = f[1].toInt(); val k = f[2].toInt()
            // The recorder's layout: bells in a ±42° arc, faces turned to the eyes; the dot is the face's middle.
            val a = Math.toRadians(-42.0 + 84.0 * (k + 0.5) / tierN[tier])
            val facing = Vec3(-sin(a), 0.0, cos(a))
            val right = Vec3(cos(a), 0.0, sin(a))
            ids[id] = i
            BellSpot(i, tier, Vec3(p[0], p[1], p[2]), facing, right, heights[tier], heights[tier] * RackLayout.WIDTH)
        }
        val cues = lines.first { it.startsWith("# cues:") }.removePrefix("# cues:").trim().split(" ").map { c ->
            val (span, id) = c.split(":", limit = 2)
            val (a, b) = span.split("-").map { it.toDouble() }
            Triple(a, b, id)
        }
        val rows = lines.filter { !it.startsWith("#") && it.isNotBlank() }.map { l ->
            val v = l.split(",").map { it.toDouble() }
            v[0] to Vec3(v[1], v[2], v[3])
        }
        return Take(spots, ids, cues, rows)
    }

    private fun replay(name: String, hand: Int): Pair<Take, List<NearStrike.Event>> {
        val take = load(name)
        val d = NearStrike()
        d.spots = take.spots
        val out = ArrayList<NearStrike.Event>()
        for ((t, p) in take.rows) d.feed(hand, t, p)?.let { out += it }
        return take to out
    }

    @Test fun everyRecordedStrokeRingsTheLitBellAndLittleElse() {
        for ((name, hand) in listOf("bell_r" to 1, "bell_l" to 0)) {
            val (take, events) = replay(name, hand)
            val hits = events.filterIsInstance<NearStrike.Event.Hit>()
            println("$name: ${hits.size} strokes, ${events.size - hits.size} touches: " + hits.joinToString { "bell ${it.bell} ${it.part} %.2f m/s at %.2f".format(it.speed, it.at) })
            for ((a, b, id) in take.cues) {
                val want = take.ids.getValue(id)
                val got = hits.filter { it.at >= a && it.at < b + 0.4 }
                assertEquals("$name cue $id ($a–$b): strokes ${got.map { it.bell }}", listOf(want), got.map { it.bell })
            }
            val stray = hits.filter { h -> take.cues.none { (a, b, id) -> h.at >= a && h.at < b + 0.4 && take.ids[id] == h.bell } }
            assertTrue("$name stray strokes: $stray", stray.size <= 1)
        }
    }

    @Test fun theFistsAimAtTheMiddleMostlyRingTheMiddleTone() {
        // The dots were the faces' middles: most strokes there must sound the 正鼓 (the top row is the narrowest).
        var middle = 0; var all = 0
        for ((name, hand) in listOf("bell_r" to 1, "bell_l" to 0)) {
            val (_, events) = replay(name, hand)
            for (h in events.filterIsInstance<NearStrike.Event.Hit>()) { all++; if (h.part == Part.MIDDLE) middle++ }
        }
        assertTrue("$middle of $all", middle >= all * 0.75)
    }
}
