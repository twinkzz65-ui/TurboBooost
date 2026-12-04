package com.ghostnet.game.core

import org.junit.Assert.*
import org.junit.Test

class GameCoreTest {
    private val me = Identity("id-1", "shadow", "dev-1")

    @Test fun heatGrowsAndCools() {
        val h = HeatMeter()
        h.add(Noise.LOUD)
        assertEquals(22.0, h.value, 0.001)
        h.cool(10)
        assertTrue(h.value < 22.0)
    }

    @Test fun emptyChainAlwaysLeaks() {
        assertEquals(1.0, VpnChain().leakProbability(), 0.0)
        val c = VpnChain(listOf(Hop("a", 5, 0.2), Hop("b", 5, 0.2)))
        assertEquals(0.36, c.leakProbability(), 0.001)
    }

    @Test fun noChainAttackRecordsMistake() {
        val g = GameCore(1)
        g.executeAttack(AttackProfile("studio-x", Noise.MEDIUM, me))
        assertEquals(1, g.mistakes.count(MistakeType.NO_CHAIN))
    }

    @Test fun wipeReducesEvidence() {
        val g = GameCore(2)
        g.executeAttack(AttackProfile("studio-x", Noise.LOW, me))
        val before = g.ledger.evidenceScore("studio-x")
        g.wipeTraces("studio-x", TraceType.IP)
        g.wipeTraces("studio-x", TraceType.DEVICE)
        assertTrue(g.ledger.evidenceScore("studio-x") <= before)
    }

    @Test fun loudSloppyPlayerGetsArrested() {
        val g = GameCore(3)
        repeat(6) { g.executeAttack(AttackProfile("bank-y", Noise.DEAFENING, me, traceablePayment = true)) }
        g.advance(120)
        assertTrue(g.arrestImminent)
    }
}
