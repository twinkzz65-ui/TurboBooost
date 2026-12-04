package com.ghostnet.game.core

import org.junit.Assert.*
import org.junit.Test

class JusticeTest {
    private fun file(ev: Double, sev: Int, d: Difficulty, money: Int = 1000) =
        CaseFile("t", "Цель", sev, ev, 0.0, false, false, money, d, 0)

    private fun interrogate(c: JusticeCase) { repeat(3) { c.answer(Answer.SILENCE) } }

    @Test fun interrogationLeadsToSearchThenLawyer() {
        val c = JusticeCase(1, file(50.0, 2, Difficulty.REALISM))
        interrogate(c)
        assertEquals(JusticePhase.SEARCH, c.phase)
        c.toLawyer()
        assertEquals(JusticePhase.LAWYER, c.phase)
        assertTrue(c.hireLawyer(Lawyer.PRIVATE))
        assertEquals(700, c.moneyLeft)
    }

    @Test fun cannotAffordTopLawyer() {
        val c = JusticeCase(1, file(50.0, 2, Difficulty.REALISM, money = 100))
        interrogate(c); c.toLawyer()
        assertFalse(c.hireLawyer(Lawyer.TOP))
        assertEquals(JusticePhase.LAWYER, c.phase)
    }

    @Test fun noEvidenceMeansAcquittal() {
        val c = JusticeCase(2, file(0.0, 1, Difficulty.REALISM))
        interrogate(c); c.toLawyer(); c.hireLawyer(Lawyer.TOP)
        repeat(3) { c.strategy(Strategy.CHALLENGE) }
        assertEquals(OutcomeKind.ACQUITTED, c.outcome?.kind)
    }

    @Test fun hardcoreVerdictIsGameOver() {
        val c = JusticeCase(3, file(100.0, 4, Difficulty.HARDCORE))
        interrogate(c); c.toLawyer(); c.hireLawyer(Lawyer.PUBLIC)
        c.strategy(Strategy.PLEA)
        assertEquals(JusticePhase.VERDICT, c.phase)
        c.acceptVerdict()
        assertEquals(OutcomeKind.GAME_OVER, c.outcome?.kind)
    }

    @Test fun casualPrisonIsServedAndReleased() {
        val c = JusticeCase(4, file(100.0, 1, Difficulty.CASUAL))
        interrogate(c); c.toLawyer(); c.hireLawyer(Lawyer.PUBLIC)
        c.strategy(Strategy.PLEA)
        c.acceptVerdict()
        assertEquals(JusticePhase.PRISON, c.phase)
        repeat(c.totalMonths / 3 + 1) { c.prison(PrisonAction.SERVE) }
        assertEquals(OutcomeKind.RELEASED, c.outcome?.kind)
    }

    @Test fun escapeNeedsPreparation() {
        val c = JusticeCase(5, file(100.0, 4, Difficulty.REALISM))
        interrogate(c); c.toLawyer(); c.hireLawyer(Lawyer.PUBLIC)
        c.strategy(Strategy.PLEA); c.acceptVerdict()
        val before = c.monthsLeft
        c.prison(PrisonAction.ESCAPE)
        assertEquals(before, c.monthsLeft)
        assertEquals(JusticePhase.PRISON, c.phase)
    }

    @Test fun arrestCountdownTriggersAndSessionBuildsCase() {
        val s = TerminalSession(3)
        repeat(6) { s.core.executeAttack(AttackProfile("bank-y", Noise.DEAFENING, s.identity, traceablePayment = true)) }
        s.core.advance(200)
        assertTrue(s.core.arrestTriggered)
    }
}
