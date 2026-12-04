package com.ghostnet.game.core

import com.ghostnet.game.save.SaveCodec
import org.junit.Assert.*
import org.junit.Test

class CareerTest {
    private fun errs(l: List<TermLine>) = l.any { it.kind == LineKind.ERR }

    @Test fun chaptersFollowReputation() {
        assertEquals(0, Story.chapterIndex(0))
        assertEquals(2, Story.chapterIndex(80))
        assertEquals(5, Story.chapterIndex(9999))
    }

    @Test fun retireNeedsMoneyAndCalm() {
        val s = TerminalSession(1, startMoney = 100)
        s.execute("retire")
        assertNull(s.gameOver)
        assertTrue(errs(s.execute("retire")))
        assertEquals(Ending.RETIRED, Story.retire(10, 5000, 5.0, false).first)
        assertEquals(Ending.LEGEND, Story.retire(500, 5000, 5.0, false).first)
        assertNull(Story.retire(500, 5000, 50.0, false).first)
        assertNull(Story.retire(500, 5000, 5.0, true).first)
    }

    @Test fun retireEndsGame() {
        val s = TerminalSession(2, startMoney = 5000)
        s.execute("retire")
        assertEquals(Ending.RETIRED, s.gameOver)
        val t = SaveCodec.decode(SaveCodec.encode(s, emptyList()))!!.session
        assertEquals(Ending.RETIRED, t.gameOver)
    }

    @Test fun fleeNeedsHeatAndMoney() {
        val s = TerminalSession(3, startMoney = 5000)
        assertTrue(errs(s.execute("flee")))
        s.core.heat.set(70.0)
        s.execute("flee")
        assertEquals(Ending.ABROAD, s.gameOver)
        assertEquals(3500, s.money)
    }

    @Test fun sandboxHasNoEndings() {
        val s = TerminalSession(4, startMoney = 5000)
        s.execute("mode sandbox")
        assertEquals(GameMode.SANDBOX, s.mode)
        assertTrue(errs(s.execute("retire")))
        assertTrue(errs(s.execute("flee")))
        assertNull(s.gameOver)
        s.eco.addRep(200)
        assertTrue(s.execute("wait 3").none { it.text.contains("Глава") })
    }

    @Test fun modeLockedAfterFirstAction() {
        val s = TerminalSession(5)
        s.execute("scan pixelforge")
        assertTrue(errs(s.execute("mode sandbox")))
        assertEquals(GameMode.CAREER, s.mode)
    }

    @Test fun newChapterAnnounced() {
        val s = TerminalSession(6)
        s.eco.addRep(40)
        assertTrue(s.execute("wait 1").any { it.text.contains("Глава 1") })
        assertFalse(s.execute("wait 1").any { it.text.contains("Глава 1") })
    }

    @Test fun agencyRecruitmentEnding() {
        val s = TerminalSession(7, startMoney = 5000)
        val ev = EventDirector.roll(kotlin.random.Random(1), EventContext(emptyList(), null, 50.0, agencyOffer = true))
        assertNotNull(ev)
        var found: RandomEvent? = null
        for (seed in 0..60) {
            val e = EventDirector.roll(kotlin.random.Random(seed), EventContext(emptyList(), null, 50.0, agencyOffer = true))
            if (e?.kind == EventKind.AGENCY) { found = e; break }
        }
        assertNotNull(found)
        val f = s.javaClass.getDeclaredField("pendingEvent").apply { isAccessible = true }
        f.set(s, found)
        s.resolveEvent(0)
        assertEquals(Ending.RECRUITED, s.gameOver)
    }

    @Test fun refusingAgencyCostsHeat() {
        val s = TerminalSession(8)
        val e = RandomEvent(EventKind.AGENCY, "t", "x", listOf(EventChoice("a"), EventChoice("b")))
        s.javaClass.getDeclaredField("pendingEvent").apply { isAccessible = true }.set(s, e)
        val h = s.heat
        s.resolveEvent(1)
        assertNull(s.gameOver)
        assertEquals(h + 8.0, s.heat, 1e-9)
    }

    @Test fun difficultyChangesHeatAndSurvivesSave() {
        val easy = TerminalSession(9); easy.execute("mode casual"); easy.execute("scan pixelforge")
        val hard = TerminalSession(9); hard.execute("mode hardcore"); hard.execute("scan pixelforge")
        assertTrue(easy.heat < hard.heat)
        val t = SaveCodec.decode(SaveCodec.encode(hard, emptyList()))!!.session
        assertEquals(1.25, t.core.heatMult, 1e-9)
        assertEquals(GameMode.CAREER, t.mode)
    }

    @Test fun sandboxModeSurvivesSave() {
        val s = TerminalSession(10); s.execute("mode sandbox")
        assertEquals(GameMode.SANDBOX, SaveCodec.decode(SaveCodec.encode(s, emptyList()))!!.session.mode)
    }
}
