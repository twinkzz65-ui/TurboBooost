package com.ghostnet.game.core

import org.junit.Assert.*
import org.junit.Test

class TerminalSessionTest {
    private fun texts(l: List<TermLine>) = l.joinToString("\n") { it.text }

    @Test fun unknownCommandIsError() {
        val r = TerminalSession(1).execute("hackplanet")
        assertTrue(r.any { it.kind == LineKind.ERR })
    }

    @Test fun injectRequiresScan() {
        val r = TerminalSession(1).execute("inject pixelforge")
        assertTrue(texts(r).contains("Сначала scan"))
    }

    @Test fun vpnAddReducesLeakAndCostsMoney() {
        val s = TerminalSession(2)
        s.execute("vpn add offshore")
        assertEquals(0.08, s.core.chain.leakProbability(), 0.001)
        val before = s.money
        s.execute("scan pixelforge")
        assertEquals(before - 12, s.money)
    }

    @Test fun scanRaisesHeatSlightly() {
        val s = TerminalSession(3)
        s.execute("scan pixelforge")
        assertTrue(s.heat > 0.0 && s.heat < 10.0)
    }

    @Test fun waitAdvancesTime() {
        val s = TerminalSession(4)
        val t0 = s.core.tick
        s.execute("wait 5")
        assertTrue(s.core.tick >= t0 + 5)
    }

    @Test fun injectOpensMinigameAndResolvePays() {
        val s = TerminalSession(5)
        s.execute("scan pixelforge")
        s.execute("inject pixelforge")
        val g = s.takePendingGame()
        assertNotNull(g)
        val before = s.money
        s.resolveGame(com.ghostnet.game.minigames.MiniResult(true, 1.0))
        assertTrue(s.money > before)
    }

    @Test fun ddosNeedsBots() {
        val s = TerminalSession(6)
        assertTrue(s.execute("ddos pixelforge").any { it.kind == LineKind.ERR })
        s.execute("botnet buy 20")
        assertEquals(20, s.bots)
    }
}
