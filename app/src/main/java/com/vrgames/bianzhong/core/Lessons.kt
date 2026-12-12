package com.vrgames.bianzhong.core

/**
 * The first chapter: one stroke at a time, no clock. Each step names a bell and a part (or a damp);
 * a wrong pinch is a mistake. 0 or 1 mistakes earn three stars, up to 4 two, more one.
 */
class Tutorial {
    data class Step(val bell: Bell, val part: Part, val damp: Boolean, val say: String)

    val steps: List<Step> = run {
        fun b(n: String) = Rack.BELLS.first { it.main == Rack.midi(n) }
        listOf(
            Step(b("C5"), Part.MIDDLE, false, "Look at the glowing bell. Swing or pinch with your right hand to play the center."),
            Step(b("A4"), Part.MIDDLE, false, "Use your right hand on this center too."),
            Step(b("G4"), Part.MIDDLE, false, "Play the center…"),
            Step(b("G4"), Part.SIDE, false, "…now swing or pinch with the left hand for the blue edge. Same bell, a new note!"),
            Step(b("E5"), Part.MIDDLE, false, "Strike this bell."),
            Step(b("E5"), Part.MIDDLE, true, "Strike again while it rings to mute it, as if damping it with your palm."),
            Step(b("G4"), Part.MIDDLE, false, "Play five notes in order. Gong…"),
            Step(b("A4"), Part.MIDDLE, false, "Shang…"),
            Step(b("G4"), Part.SIDE, false, "Jue (left hand on the edge of G)…"),
            Step(b("D5"), Part.MIDDLE, false, "Zhi…"),
            Step(b("E5"), Part.MIDDLE, false, "Yu."),
            Step(b("G5"), Part.MIDDLE, false, "Finish with Gong an octave higher!"),
        )
    }
    var at = 0; private set
    var mistakes = 0; private set
    val done get() = at >= steps.size
    val current get() = steps.getOrNull(at)

    /** A pinch on [bell] at [part]; [ringing] whether that bell is still sounding. True if it was the step. */
    fun pinch(bell: Bell, part: Part, ringing: Boolean): Boolean {
        val s = current ?: return false
        val ok = s.bell.id == bell.id && (if (s.damp) ringing else s.part == part)
        if (ok) at++ else mistakes++
        return ok
    }

    fun stars() = when {
        !done -> 0
        mistakes <= 1 -> 3
        mistakes <= 4 -> 2
        else -> 1
    }
}

/**
 * The second chapter: five bells of the middle row were hung in the wrong places and look alike; by
 * ear, swap them back into rising order. [order] holds the bell ids at the scrambled slots (left to
 * right). Three stars for at most one swap more than the fewest possible and no hint.
 */
class Restore {
    /** The middle row's slots that were scrambled, and the bells that belong there in order. */
    val slots = listOf(2, 3, 4, 5, 6)
    val goal: List<Int> = slots.map { s -> Rack.tierOf(1).first { it.slot == s }.id }
    val order: MutableList<Int> = listOf(goal[3], goal[2], goal[4], goal[0], goal[1]).toMutableList()
    var swaps = 0; private set
    var hints = 0; private set
    val fewest = fewestSwaps(order, goal)
    val solved get() = order == goal

    /** Swaps the bells hanging at scrambled positions [a] and [b] (indices into [order]). */
    fun swap(a: Int, b: Int) {
        if (a == b || solved) return
        val t = order[a]; order[a] = order[b]; order[b] = t
        swaps++
    }

    /** A hint: the first position holding the wrong bell, and where that bell belongs. */
    fun hint(): Pair<Int, Int>? {
        val i = order.indices.firstOrNull { order[it] != goal[it] } ?: return null
        hints++
        return i to goal.indexOf(order[i])
    }

    fun stars() = when {
        !solved -> 0
        swaps <= fewest + 1 && hints == 0 -> 3
        swaps <= fewest + 4 && hints <= 1 -> 2
        else -> 1
    }

    companion object {
        fun fewestSwaps(from: List<Int>, to: List<Int>): Int {
            val a = from.toMutableList()
            var n = 0
            for (i in a.indices) {
                while (a[i] != to[i]) {
                    val j = to.indexOf(a[i])
                    val t = a[i]; a[i] = a[j]; a[j] = t
                    n++
                }
            }
            return n
        }
    }
}

/**
 * The warm-up before the restore chapter: only two bells, and every step spelled out. Listen to the
 * left one, listen to the right one, notice the right is lower, then swap them. Exists because the
 * full puzzle gives no way in for a player who has never compared two pitches by ear.
 */
class Practice(private val lowBell: Int, private val highBell: Int) {
    enum class Step { LISTEN_LEFT, LISTEN_RIGHT, PICK_LOW, PICK_HIGH, DONE }

    /** Bell ids at the two positions, left to right. Starts wrong: the high bell on the left. */
    val order: MutableList<Int> = mutableListOf(highBell, lowBell)
    var step = Step.LISTEN_LEFT; private set
    val done get() = step == Step.DONE

    /** The bell this step wants. */
    val wanted: Int? get() = when (step) {
        Step.LISTEN_LEFT -> highBell
        Step.LISTEN_RIGHT -> lowBell
        Step.PICK_LOW -> lowBell
        Step.PICK_HIGH -> highBell
        Step.DONE -> null
    }

    val say: String get() = when (step) {
        Step.LISTEN_LEFT -> "Try two bells. Swing or pinch with your right hand to play the glowing bell on the left. A taller gold bar means a higher pitch."
        Step.LISTEN_RIGHT -> "Play the right bell. Its pitch and gold bar are both lower."
        Step.PICK_LOW -> "Arrange low to high, left to right. Play the bell with the shorter bar to select it."
        Step.PICK_HIGH -> "Now play the other bell to swap them."
        Step.DONE -> "Good! The bars now rise in order. Listen, compare and swap pairs in the next challenge."
    }

    /** A pinch on bell [id]; true if it was the one the step wants. */
    fun pinch(id: Int): Boolean {
        if (id != wanted) return false
        step = when (step) {
            Step.LISTEN_LEFT -> Step.LISTEN_RIGHT
            Step.LISTEN_RIGHT -> Step.PICK_LOW
            Step.PICK_LOW -> Step.PICK_HIGH
            Step.PICK_HIGH -> { order.reverse(); Step.DONE }
            Step.DONE -> Step.DONE
        }
        return true
    }
}

/** The chapters in order, and what the player has earned (best stars per level, trophies). */
object Levels {
    enum class Kind { TUTORIAL, RESTORE, SONG }

    data class Level(val id: String, val chapter: Int, val title: String, val kind: Kind, val song: Song? = null, val musicians: Boolean = false, val intro: String)

    val CHAPTERS = listOf("1 · Meet the bells", "2 · Restore the rack", "3 · Follow the score", "4 · Ensemble", "5 · Grand ceremony")

    val ALL = listOf(
        Level("tutorial", 0, "Meet the bells", Kind.TUTORIAL, intro = "Follow the light. Play the center with your right hand, the edge with your left, then learn to mute."),
        Level("restore", 1, "Restore the rack", Kind.RESTORE, intro = "Practice on two bells. Then sort five identical bells in the middle row by pitch, low to high from left to right. Swing or pinch to listen and swap."),
        Level("twinkle", 2, "Twinkle, Twinkle, Little Star", Kind.SONG, Songs.TWINKLE, intro = "Play as each light lands. Gold means right hand on the center, blue means left on the edge. Mute on a white ring."),
        Level("jasmine", 2, "Jasmine Flower", Kind.SONG, Songs.JASMINE, intro = "For note 3, play the edge of G. Alternate right and left on the same bell."),
        Level("farewell", 3, "Farewell", Kind.SONG, Songs.FAREWELL, musicians = true, intro = "Drums and stone chimes join in. Use the large lower bells and mute at the end of long notes."),
        Level("joy", 4, "Ceremony · Ode to Joy", Kind.SONG, Songs.JOY, musicians = true, intro = "The ceremony begins! Stay on beat and mute at the end of long notes."),
    )

    fun byId(id: String) = ALL.first { it.id == id }
}

class Progress {
    val best = LinkedHashMap<String, Int>()

    fun record(id: String, stars: Int) {
        if (stars > (best[id] ?: 0)) best[id] = stars
    }

    fun cleared(id: String) = (best[id] ?: 0) > 0
    val stars get() = Levels.ALL.sumOf { best[it.id] ?: 0 }
    val maxStars get() = Levels.ALL.size * 3
    val bronze get() = Levels.ALL.all { cleared(it.id) }
    val silver get() = bronze && stars * 2 >= maxStars
    val gold get() = bronze && stars == maxStars

    /** Levels open in order; free play from the start. */
    fun open(l: Levels.Level) = Levels.ALL.indexOf(l) <= Levels.ALL.indexOfFirst { !cleared(it.id) }.let { if (it < 0) Levels.ALL.size else it }
    val freePlay get() = true
    fun next() = Levels.ALL.firstOrNull { !cleared(it.id) }

    fun save(): String = best.entries.joinToString(",") { "${it.key}:${it.value}" }

    companion object {
        fun load(s: String?) = Progress().apply {
            s?.split(",")?.forEach { e ->
                val p = e.split(":")
                if (p.size == 2 && Levels.ALL.any { it.id == p[0] || p[0] == "jingle" }) p[1].toIntOrNull()?.let { best[p[0]] = it.coerceIn(0, 3) }
            }
        }
    }
}
