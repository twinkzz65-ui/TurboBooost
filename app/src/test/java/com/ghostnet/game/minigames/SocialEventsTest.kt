package com.ghostnet.game.minigames

import com.ghostnet.game.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SocialEventsTest {
    private fun playBest(g: SocialGame) {
        while (!g.finished) {
            val pick = g.options.firstOrNull { it == g.persona.likes }
                ?: g.options.first { it != g.persona.dislikes }
            g.choose(pick)
        }
    }

    @Test fun likedApproachWinsDialogue() {
        var wins = 0
        for (seed in 1L..20L) {
            val g = SocialGame(seed, difficulty = 2)
            playBest(g)
            if (g.won) wins++
        }
        assertTrue("ожидали много побед, получили $wins", wins >= 14)
    }

    @Test fun hatedApproachCausesSuspicionAndLoss() {
        for (seed in 1L..10L) {
            val g = SocialGame(seed, difficulty = 3)
            var chosen = 0
            var guard = 0
            while (!g.finished && guard++ < 20) {
                val bad = g.options.firstOrNull { it == g.persona.dislikes }
                if (bad != null) chosen++
                g.choose(bad ?: g.options.first())
            }
            assertTrue(g.suspicion >= minOf(chosen, SocialGame.MAX_SUSPICION))
            if (!g.won) assertEquals(0.0, g.result().quality, 0.0001)
        }
    }

    @Test fun socialSkillRaisesStartingTrust() {
        assertTrue(SocialGame(1, 3, socialLevel = 4).trust > SocialGame(1, 3, socialLevel = 0).trust)
    }

    @Test fun phishOpensSocialGameAndPays() {
        val s = TerminalSession(21)
        s.execute("scan pixelforge")
        s.execute("phish pixelforge")
        val g = s.takePendingGame()
        assertEquals(GameKind.SOCIAL, g?.kind)
        val before = s.money
        s.resolveGame(MiniResult(true, 1.0))
        assertTrue(s.money > before)
    }

    @Test fun phishRequiresScan() {
        assertTrue(TerminalSession(22).execute("phish pixelforge").any { it.kind == LineKind.ERR })
    }

    @Test fun directorOnlyOffersRivalWithActiveContract() {
        repeat(200) {
            val ev = EventDirector.roll(Random(it), EventContext(emptyList(), null, 0.0))
            assertNotNull(ev)
            assertTrue(ev!!.kind != EventKind.RIVAL && ev.kind != EventKind.TRAITOR && ev.kind != EventKind.LEAK)
        }
    }

    @Test fun journalistEventPaysAndHeatsUp() {
        val s = TerminalSession(30)
        val field = s.javaClass.getDeclaredField("pendingEvent").apply { isAccessible = true }
        field.set(s, RandomEvent(EventKind.JOURNALIST, "t", "x", listOf(EventChoice("a"), EventChoice("b"))))
        val before = s.money
        s.resolveEvent(0)
        assertEquals(before + 300, s.money)
        assertTrue(s.heat >= 15.0)
        assertNull(s.pendingEvent)
    }

    @Test fun eventChoiceNeedsMoney() {
        val s = TerminalSession(31, startMoney = 10)
        val field = s.javaClass.getDeclaredField("pendingEvent").apply { isAccessible = true }
        field.set(s, RandomEvent(EventKind.TRAITOR, "t", "x", listOf(EventChoice("pay", 200), EventChoice("no")), "pixelforge"))
        val r = s.resolveEvent(0)
        assertTrue(r.any { it.kind == LineKind.ERR })
        assertNotNull(s.pendingEvent)
    }
}
