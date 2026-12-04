package com.ghostnet.game.save

import com.ghostnet.game.core.*
import com.ghostnet.game.minigames.MiniResult
import org.junit.Assert.*
import org.junit.Test

class SaveCodecTest {
    private fun playedSession(): TerminalSession {
        val s = TerminalSession(77, startMoney = 5000)
        s.execute("vpn add relay")
        s.execute("vpn add onion")
        s.execute("scan pixelforge")
        s.execute("probe pixelforge")
        s.execute("inject pixelforge")
        s.takePendingGame()
        s.resolveGame(MiniResult(true, 0.8))
        s.execute("scan spherechat")
        s.execute("buy wiper")
        s.eco.addSkillPoints(3)
        s.execute("learn stealth")
        s.execute("id new Ghost|Rider")      // символ «|» в нике не должен ломать формат
        s.execute("contracts")
        s.execute("wait 4")
        return s
    }

    @Test fun roundTripKeepsEverything() {
        val s = playedSession()
        val lines = listOf(TermLine("> test | line", LineKind.CMD), TermLine("ok\\n", LineKind.OK))
        val text = SaveCodec.encode(s, lines)
        val loaded = SaveCodec.decode(text)
        assertNotNull(loaded)
        val t = loaded!!.session

        assertEquals(s.money, t.money)
        assertEquals(s.heat, t.heat, 1e-9)
        assertEquals(s.core.tick, t.core.tick)
        assertEquals(s.bots, t.bots)
        assertEquals(s.identity.nick, t.identity.nick)
        assertEquals("Ghost|Rider", t.identity.nick)
        assertEquals(s.core.chain.hops, t.core.chain.hops)
        assertEquals(s.core.ledger.all, t.core.ledger.all)
        assertEquals(s.eco.rep, t.eco.rep)
        assertEquals(s.eco.skillPoints, t.eco.skillPoints)
        assertTrue(t.eco.has("wiper"))
        assertEquals(1, t.eco.level(com.ghostnet.game.economy.Branch.STEALTH))
        assertEquals(s.board.all.map { it.describe() }, t.board.all.map { it.describe() })
        assertEquals(lines, loaded.lines)
        // эффекты навыков/софта пересчитаны
        assertEquals(s.core.cleanSkill, t.core.cleanSkill)
        assertEquals(s.core.stealthSkill, t.core.stealthSkill)
    }

    @Test fun encodeIsStableAfterReload() {
        val s = playedSession()
        val first = SaveCodec.encode(s, emptyList())
        val second = SaveCodec.encode(SaveCodec.decode(first)!!.session, emptyList())
        assertEquals(first, second)
    }

    @Test fun investigationAndPendingEventSurvive() {
        val s = TerminalSession(5, startMoney = 1000)
        s.execute("scan pixelforge")
        repeat(4) { s.execute("probe pixelforge") }
        val field = s.javaClass.getDeclaredField("pendingEvent").apply { isAccessible = true }
        field.set(s, RandomEvent(EventKind.TRAITOR, "Предатель", "текст|с чертой", listOf(EventChoice("a", 200), EventChoice("b")), "pixelforge"))
        val t = SaveCodec.decode(SaveCodec.encode(s, emptyList()))!!.session
        assertEquals(s.core.investigations.map { it.id to it.progress }, t.core.investigations.map { it.id to it.progress })
        val ev = t.pendingEvent
        assertNotNull(ev)
        assertEquals("текст|с чертой", ev!!.text)
        assertEquals(2, ev.choices.size)
        assertEquals(200, ev.choices[0].cost)
        assertEquals("pixelforge", ev.targetId)
    }

    @Test fun loadedGameKeepsPlaying() {
        val t = SaveCodec.decode(SaveCodec.encode(playedSession(), emptyList()))!!.session
        val before = t.core.tick
        t.execute("wait 3")
        assertTrue(t.core.tick >= before + 3)
        assertTrue(t.execute("status").isNotEmpty())
    }

    @Test fun corruptedSaveGivesNull() {
        assertNull(SaveCodec.decode(""))
        assertNull(SaveCodec.decode("мусор"))
        assertNull(SaveCodec.decode("GN|999\nmeta|1|2"))
        val good = SaveCodec.encode(TerminalSession(1), emptyList())
        assertNull(SaveCodec.decode(good.replace("GN|2", "GN|99")))
    }

    @Test fun stage8SaveStillLoads() {
        // сохранение этапа 8: версия 1, без записей ИИ — должно читаться с настройками по умолчанию
        val s = TerminalSession(9, startMoney = 500)
        s.execute("scan pixelforge")
        val v1 = SaveCodec.encode(s, emptyList()).lines()
            .filter { !it.startsWith("def|") && !it.startsWith("rival|") && !it.startsWith("rivmeta|") }
            .joinToString("\n").replace("GN|2", "GN|1")
        val t = SaveCodec.decode(v1)!!.session
        assertEquals(s.money, t.money)
        assertEquals(0, t.defenders.monitoring("pixelforge"))
        assertEquals(3, t.rivals.list.size)
    }

    @Test fun escapingRoundTrips() {
        val w = SaveWriter()
        w.rec("t", "a|b", "line\nbreak", "back\\slash", "")
        val r = SaveReader(w.toString()).first("t")!!
        assertEquals("a|b", r.s(0))
        assertEquals("line\nbreak", r.s(1))
        assertEquals("back\\slash", r.s(2))
        assertEquals("", r.s(3))
    }
}
