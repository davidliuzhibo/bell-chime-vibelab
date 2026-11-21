package com.vrgames.bianzhong.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreTest {
    @Test fun perfectBeatsNearAndMissIsNothing() {
        assertEquals(100, Score.points(Judge.PERFECT, 1))
        assertEquals(60, Score.points(Judge.GOOD, 1))
        assertEquals(60, Score.points(Judge.LATE, 1))
        assertEquals(0, Score.points(Judge.MISS, 0))
    }

    @Test fun comboRaisesPointsUpToDouble() {
        assertEquals(125, Score.points(Judge.PERFECT, 10))
        assertEquals(150, Score.points(Judge.PERFECT, 25))
        assertEquals(200, Score.points(Judge.PERFECT, 40))
        assertEquals(200, Score.points(Judge.PERFECT, 99))
    }

    @Test fun gradesFollowAccuracy() {
        assertEquals("S", Score.grade(0.99)); assertEquals("A", Score.grade(0.92)); assertEquals("B", Score.grade(0.85))
        assertEquals("C", Score.grade(0.72)); assertEquals("D", Score.grade(0.4))
    }

    @Test fun milestones() {
        assertTrue(Score.milestone(10)); assertTrue(Score.milestone(20)); assertTrue(Score.milestone(50)); assertTrue(Score.milestone(75))
        assertFalse(Score.milestone(9)); assertFalse(Score.milestone(11)); assertFalse(Score.milestone(60))
    }
}
