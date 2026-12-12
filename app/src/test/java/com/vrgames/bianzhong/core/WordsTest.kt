package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.6.0: on the near rack (held mallets, the part by where the face is struck) nothing tells the player to use a hand or pinch. */
class WordsTest {
    private fun clean(s: String) = Words.HALL_ONLY.none { it in Words.t(s, true).lowercase() }

    @Test fun lessonsAndIntrosHaveNearWords() {
        val lines = Tutorial().steps.map { it.say } + Practice(1, 2).let { p ->
            val out = ArrayList<String>()
            while (!p.done) { out += p.say; p.pinch(p.wanted!!) }
            out
        } + Levels.ALL.map { it.intro }
        for (l in lines) assertTrue("near: ${Words.t(l, true)}", clean(l))
    }

    @Test fun everyHallLineSaysItDifferentlyNear() {
        for (l in Words.hallLines) {
            assertTrue(l, clean(l))
            assertEquals(l, Words.t(l, false))
        }
        // Inside a longer line too (the tutorial's 提示：…).
        val hint = "Hint · " + Tutorial().steps.first().say
        assertTrue(clean(hint))
    }
}
