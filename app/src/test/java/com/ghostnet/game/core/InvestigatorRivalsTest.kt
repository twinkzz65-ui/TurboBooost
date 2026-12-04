package com.ghostnet.game.core

import com.ghostnet.game.minigames.MiniResult
import com.ghostnet.game.save.SaveCodec
import com.ghostnet.game.targets.WorldTargets
import org.junit.Assert.*
import org.junit.Test

class InvestigatorRivalsTest {
    private val me = Identity("id-1", "shadow", "dev-1")

    @Test fun tierZeroMatchesPlainEvidence() {
        val l = TraceLedger()
        l.add(TraceType.IP, "x", me.id, 60, 0)
        l.add(TraceType.LOG, "x", me.id, 30, 0)
        assertEquals(l.evidenceScore("x"), InvestigatorAI.evidence(l, "x", 0, null), 1e-9)
    }

    @Test fun smarterInvestigatorsWeighMore() {
        val l = TraceLedger()
        l.add(TraceType.IP, "x", me.id, 60, 0)
        l.add(TraceType.PAYMENT, "x", me.id, 50, 0)
        val t0 = InvestigatorAI.evidence(l, "x", 0, null)
        val focus = InvestigatorAI.chooseFocus(l, "x", 1)
        assertEquals(TraceType.IP, focus)
        val t1 = InvestigatorAI.evidence(l, "x", 1, focus)
        val t3 = InvestigatorAI.evidence(l, "x", 3, focus)
        assertTrue(t1 > t0)
        assertTrue(t3 > t1)
        assertNull(InvestigatorAI.chooseFocus(l, "x", 0))
    }

    @Test fun reusedIdentityLinksCases() {
        val l = TraceLedger()
        l.add(TraceType.IP, "a", me.id, 50, 0)
        l.add(TraceType.IP, "b", me.id, 50, 0)
        val linked = InvestigatorAI.evidence(l, "a", 2, null)
        val other = TraceLedger()
        other.add(TraceType.IP, "a", me.id, 50, 0)
        other.add(TraceType.IP, "b", "id-2", 50, 0)
        val separate = InvestigatorAI.evidence(other, "a", 2, null)
        assertTrue("новая личность разрывает связь дел", linked > separate)
        // на низком уровне розыска дела не сводят
        assertEquals(InvestigatorAI.evidence(l, "a", 1, null), InvestigatorAI.evidence(other, "a", 1, null), 1e-9)
    }

    @Test fun plantedTracesAreIgnored() {
        val l = TraceLedger()
        l.add(TraceType.LOG, "x", "id-scapegoat", 80, 0, planted = true)
        assertEquals(0.0, InvestigatorAI.evidence(l, "x", 4, null), 1e-9)
        assertNull(InvestigatorAI.chooseFocus(l, "x", 4))
    }

    @Test fun skepticismMakesDecoysRiskier() {
        assertTrue(InvestigatorAI.decoyDetect(2, 3, 0) > InvestigatorAI.decoyDetect(2, 0, 0))
        assertEquals(0.9, InvestigatorAI.decoyDetect(4, 5, 0), 1e-9)
        assertTrue(InvestigatorAI.destroyKeep(4) > InvestigatorAI.destroyKeep(1))
    }

    @Test fun coreSetsFocusAndRemembersInterference() {
        val g = GameCore(11)
        repeat(4) { g.executeAttack(AttackProfile("bank-y", Noise.LOUD, me)) }
        g.advance(3)
        val inv = g.investigations.firstOrNull()
        if (inv != null) {
            assertNotNull(inv.focus)
            g.interfere(inv.id, Interference.DestroyData, me)
            assertEquals(1, inv.skepticism)
        }
    }

    @Test fun monitoringAddsHeatAndSpeedsCase() {
        val a = GameCore(5); val b = GameCore(5)
        a.executeAttack(AttackProfile("t", Noise.LOW, me))
        b.executeAttack(AttackProfile("t", Noise.LOW, me, monitoring = 3))
        assertEquals(4.5, b.heat.value - a.heat.value, 1e-9)
        b.caseBoost = { 2.0 }
        assertEquals(2.0, b.caseBoost("t"), 0.0)
    }

    @Test fun rivalsMoveAndAffectDefenders() {
        val targets = WorldTargets.all()
        val d = Defenders(targets)
        val r = Rivals(42)
        val moves = mutableListOf<RivalMove>()
        repeat(3) { moves += r.step(200, targets, d) }   // за один вызов обрабатывается до 6 циклов
        assertTrue("за 200 тактов должны быть ходы", moves.isNotEmpty())
        val heist = moves.firstOrNull { it.kind == MoveKind.HEIST }
        if (heist != null) assertTrue(d.isLooted(heist.targetId!!, 1))
        assertTrue(r.nextStep > 200)
    }

    @Test fun rivalsAreDeterministic() {
        val t = WorldTargets.all()
        val a = Rivals(7).step(150, t, Defenders(t)).map { it.text }
        val b = Rivals(7).step(150, t, Defenders(t)).map { it.text }
        assertEquals(a, b)
    }

    @Test fun heistChanceDependsOnStrengthAndDefense() {
        val t = WorldTargets.all()
        val d = Defenders(t)
        val r = Rivals(1)
        val weak = t.first { it.id == "pixelforge" }
        val strong = t.first { it.id == "vektra" }
        val fox = r.list[0]
        assertTrue(r.heistChance(fox, weak, d, 0) > r.heistChance(fox, strong, d, 0))
        fox.strength = 9
        assertTrue(r.heistChance(fox, strong, d, 0) > 0.08)
    }

    @Test fun provokedRivalTipsOffThePolice() {
        val t = WorldTargets.all()
        val r = Rivals(3)
        val fox = r.list[0]
        fox.goal = "pixelforge"
        assertEquals(1, r.provoke("pixelforge", 5).size)
        fox.grudge = 5
        var tip = false
        var now = 20L
        repeat(60) { now += 20; if (r.step(now, t, Defenders(t)).any { it.kind == MoveKind.TIP_OFF }) tip = true }
        assertTrue(tip)
    }

    @Test fun rivalsCommandsWork() {
        val s = TerminalSession(8, startMoney = 2000)
        assertTrue(s.execute("rivals").any { it.text.contains("Серые Лисы") })
        s.rivals.list[0].grudge = 4
        val m = s.money
        s.execute("rivals truce 1")
        assertEquals(0, s.rivals.list[0].grudge)
        assertTrue(s.money < m)
        s.execute("rivals strike 2")
        assertEquals(4, s.rivals.list[1].strength)
        assertTrue(s.execute("rivals strike 9").any { it.kind == LineKind.ERR })
    }

    @Test fun successfulBreachMakesTargetPatchAndAdapt() {
        val s = TerminalSession(21, startMoney = 5000)
        s.execute("vpn add offshore")
        s.execute("scan pixelforge"); s.execute("probe pixelforge")
        s.execute("inject pixelforge"); s.takePendingGame()
        val out = s.resolveGame(MiniResult(true, 1.0))
        assertTrue(out.any { it.text.contains("закрывает найденную брешь") })
        assertTrue(s.execute("scan pixelforge").any { it.text.startsWith("Контрмеры") })
    }

    @Test fun aiStateSurvivesSave() {
        val s = TerminalSession(31, startMoney = 5000)
        s.execute("scan nordcredit"); s.execute("probe nordcredit")
        s.execute("inject nordcredit"); s.takePendingGame()
        s.resolveGame(MiniResult(true, 0.5))
        s.rivals.list[1].grudge = 3
        s.defenders.alert("vektra", 1, 500)
        s.execute("wait 25")
        val t = SaveCodec.decode(SaveCodec.encode(s, emptyList()))!!.session
        assertEquals(s.defenders.level("nordcredit", Counter.WAF), t.defenders.level("nordcredit", Counter.WAF))
        assertEquals(s.rivals.list.map { it.strength to it.grudge }, t.rivals.list.map { it.strength to it.grudge })
        assertEquals(s.rivals.nextStep, t.rivals.nextStep)
        assertEquals(s.defenders.alertBonus("vektra", s.core.tick), t.defenders.alertBonus("vektra", t.core.tick))
        assertEquals(s.core.investigations.map { it.focus to it.skepticism }, t.core.investigations.map { it.focus to it.skepticism })
        assertEquals(SaveCodec.encode(t, emptyList()), SaveCodec.encode(SaveCodec.decode(SaveCodec.encode(t, emptyList()))!!.session, emptyList()))
    }

    @Test fun networkMapShowsWhatPlayerKnows() {
        val s = TerminalSession(41, startMoney = 5000)
        var m = s.networkMap()
        assertEquals(5, m.nodes.size)
        assertEquals(3, m.rivals.size)
        assertTrue(m.nodes.none { it.scanned })
        s.defenders.observe("nordcredit", AttackMethod.HACK, false, 0)
        assertTrue("контрмеры скрыты без scan", s.networkMap().nodes.first { it.id == "nordcredit" }.counters.isEmpty())
        s.execute("scan nordcredit")
        m = s.networkMap()
        assertTrue(m.nodes.first { it.id == "nordcredit" }.counters.isNotEmpty())
    }
}
