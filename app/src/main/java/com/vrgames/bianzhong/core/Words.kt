package com.vrgames.bianzhong.core

/**
 * v0.6.0: what the lessons and cards say, for the rack played. The hall's rack is struck by hand (the left mallet / left
 * pinch the 侧鼓, the right the 正鼓); on the near rack both held mallets strike either part, and WHERE on the face says
 * which: the middle the 正鼓, the sides the 侧鼓. Every hall line that speaks of hands or pinches has a near one here
 * (WordsTest checks none is left).
 */
object Words {
    private val NEAR = mapOf(
        // core/Lessons.kt: the tutorial.
        "Look at the glowing bell. Swing or pinch with your right hand to play the center." to "Raise a mallet and strike the center of the glowing bell.",
        "Use your right hand on this center too." to "Hit the center of this one too.",
        "…now swing or pinch with the left hand for the blue edge. Same bell, a new note!" to
            "…now hit the blue edge. Same bell, a different note!",
        "Strike again while it rings to mute it, as if damping it with your palm." to "Strike again while it rings to mute it.",
        "Jue (left hand on the edge of G)…" to "Jue (edge of G)…",
        // The practice before the restore chapter.
        "Try two bells. Swing or pinch with your right hand to play the glowing bell on the left. A taller gold bar means a higher pitch." to
            "Try two bells. Hit the glowing left bell. A taller gold bar means a higher pitch.",
        // Level intros.
        "Follow the light. Play the center with your right hand, the edge with your left, then learn to mute." to "Follow the light and learn to strike the center and edge, then mute a ringing bell.",
        "Practice on two bells. Then sort five identical bells in the middle row by pitch, low to high from left to right. Swing or pinch to listen and swap." to
            "Practice with two bells. Then strike the five identical bells in the middle row and arrange them from low to high, left to right.",
        "Play as each light lands. Gold means right hand on the center, blue means left on the edge. Mute on a white ring." to
            "Strike as each light lands. Gold means center, blue means edge, white ring means mute. Use either hand.",
        "For note 3, play the edge of G. Alternate right and left on the same bell." to "For note 3, strike the edge of G. Alternate center and edge on the same bell.",
        // game/Game.kt.
        "Gold means right hand on the center, blue means left on the edge. Build a combo for more points." to
            "Hit the center for gold, the edge for blue. Use either hand. Build a combo for more points.",
        "Swing or pinch to hear a bell. Its gold bar shows pitch. Play another to swap them. Make the bars rise from left to right." to
            "Hit a bell to hear it. Its gold bar shows pitch. Hit another to swap them. Make the bars rise from left to right.",
        "Gold = right at center. Blue = left at edge. White ring = mute." to "Gold = center. Blue = edge. White ring = mute.",
        "Correct bell! Try the left hand on its edge." to "Correct bell! Try the edge.",
        "Correct bell! Try the right hand on its center." to "Correct bell! Try the center.",
    )

    /** [s] as said on the near rack ([near]) or the hall's (unchanged). Also inside a longer line (提示：…). */
    fun t(s: String, near: Boolean): String {
        if (!near) return s
        NEAR[s]?.let { return it }
        for ((k, v) in NEAR) if (s.contains(k)) return s.replace(k, v)
        return s
    }

    /** Words that only fit the hall's rack (hands, pinches). */
    val HALL_ONLY = listOf("left hand", "right hand", "pinch", "swing", "right at center", "left at edge")

    /** Every line the near words replace (for the test). */
    val hallLines: Set<String> get() = NEAR.keys
}
