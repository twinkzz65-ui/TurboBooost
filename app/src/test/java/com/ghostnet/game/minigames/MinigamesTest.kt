package com.ghostnet.game.minigames

import com.ghostnet.game.targets.WorldTargets
import org.junit.Assert.*
import org.junit.Test

class MinigamesTest {
    @Test fun codeBreakFeedbackAndWin() {
        val g = CodeBreak(1, secretOverride = listOf(0, 1, 2, 3))
        assertEquals(1 to 1, g.guess(listOf(0, 3, 4, 5)))
        g.guess(listOf(0, 1, 2, 3))
        assertTrue(g.won && g.finished)
        assertTrue(g.result().success)
    }

    @Test fun codeBreakFailsWhenOutOfAttempts() {
        val g = CodeBreak(1, maxAttempts = 2, secretOverride = listOf(0, 0, 0, 0))
        g.guess(listOf(1, 1, 1, 1)); g.guess(listOf(2, 2, 2, 2))
        assertTrue(g.finished)
        assertFalse(g.result().success)
    }

    @Test fun firewallReachesEndOrFails() {
        val g = FirewallGame(5, difficulty = 1)
        while (!g.finished) g.move(0)
        assertTrue(g.finished)
        assertEquals(g.hits < g.maxHits && g.col >= g.columns - 1, g.result().success)
    }

    @Test fun timingHitsInsideZone() {
        val g = TimingGame(7, difficulty = 2)
        assertTrue(g.press(g.center()))
        assertFalse(g.press(g.center() + 0.5))
        assertEquals(1, g.hits)
    }

    @Test fun traceRaceCanBeWonOnEasy() {
        val g = TraceRace(3, difficulty = 1)
        repeat(12) { if (!g.finished) g.act(TraceAction.SLOW) }
        assertTrue(g.won)
    }

    @Test fun ddosDealsDamageAndTargetAdapts() {
        val t = WorldTargets.all().first()
        val g = DdosGame(100, t, 9)
        val before = g.stability
        g.step(listOf(100, 0, 0))
        assertTrue(g.stability < before)
        assertTrue(g.defense.sum() <= 1)
    }

    @Test fun ddosCanBeWonOnWeakTarget() {
        val t = WorldTargets.all().first()
        val g = DdosGame(100, t, 11)
        repeat(6) { if (!g.finished) g.step(listOf(34, 33, 33)) }
        assertTrue(g.result().success)
    }
}
