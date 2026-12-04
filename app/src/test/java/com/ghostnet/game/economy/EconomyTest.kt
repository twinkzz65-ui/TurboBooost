package com.ghostnet.game.economy

import com.ghostnet.game.core.LineKind
import com.ghostnet.game.core.TerminalSession
import com.ghostnet.game.minigames.MiniResult
import com.ghostnet.game.targets.WorldTargets
import org.junit.Assert.*
import org.junit.Test

class EconomyTest {
    @Test fun learnSpendsPointsAndRaisesLevel() {
        val e = Economy()
        e.addSkillPoints(3)
        assertTrue(e.learn(Branch.STEALTH).ok)       // стоит 1
        assertTrue(e.learn(Branch.STEALTH).ok)       // стоит 2
        assertEquals(2, e.level(Branch.STEALTH))
        assertEquals(0, e.skillPoints)
        assertFalse(e.learn(Branch.STEALTH).ok)      // нет очков
        assertEquals(4, e.stealthSkill())
    }

    @Test fun highLevelsNeedReputation() {
        val e = Economy()
        e.addSkillPoints(50)
        repeat(3) { e.learn(Branch.NETWORKS) }
        assertFalse(e.learn(Branch.NETWORKS).ok)     // уровень 4 требует реп 150
        e.addRep(200)
        assertTrue(e.learn(Branch.NETWORKS).ok)
    }

    @Test fun socialSkillBoostsReputation() {
        val e = Economy()
        e.addSkillPoints(10)
        e.learn(Branch.SOCIAL)
        assertEquals(11, e.addRep(10))               // 10 * 1.08 = 10.8 -> 11
    }

    @Test fun buyChecksRepAndDuplicates() {
        val e = Economy()
        val vpn = Catalog.find("vpnpro")!!
        assertNotNull(e.buyError(vpn))               // нужна репутация 50
        e.addRep(60)
        assertNull(e.buyError(vpn))
        e.grant(vpn)
        assertNotNull(e.buyError(vpn))               // повторно нельзя
        assertEquals(0.8, e.leakFactor(), 0.001)
    }

    @Test fun consumablesStackAndRunOut() {
        val e = Economy()
        e.grant(Catalog.find("burner")!!)
        assertEquals(3, e.count("burner"))
        assertTrue(e.use("burner"))
        assertEquals(2, e.count("burner"))
        e.use("burner"); e.use("burner")
        assertFalse(e.use("burner"))
    }

    @Test fun shopCommandSpendsMoneyAndAppliesEffect() {
        val s = TerminalSession(10, startMoney = 1000)
        val r = s.execute("buy wiper")
        assertTrue(r.any { it.kind == LineKind.OK })
        assertEquals(700, s.money)
        assertEquals(10, s.eco.wipeCost())
        assertTrue(s.core.cleanSkill >= 1)
        assertTrue(s.execute("buy wiper").any { it.kind == LineKind.ERR })
    }

    @Test fun cannotBuyWithoutMoney() {
        val s = TerminalSession(11, startMoney = 10)
        assertTrue(s.execute("buy rig").any { it.kind == LineKind.ERR })
        assertEquals(10, s.money)
    }

    @Test fun successfulHackGivesRepAndSkillPoints() {
        val s = TerminalSession(12)
        s.execute("scan pixelforge")
        s.execute("inject pixelforge")
        s.takePendingGame()
        s.resolveGame(MiniResult(true, 1.0))
        assertTrue(s.eco.rep > 0)
        assertTrue(s.eco.skillPoints >= 1)
    }

    @Test fun contractPaysBonusOnCompletion() {
        val s = TerminalSession(13, startMoney = 1000)
        val offer = s.board.offers.first()
        s.execute("contracts accept ${offer.id}")
        s.execute("scan ${offer.targetId}")
        if (offer.kind == ContractKind.HACK) {
            s.execute("inject ${offer.targetId}")
            s.takePendingGame()
            s.resolveGame(MiniResult(true, 1.0))
        } else {
            s.execute("botnet buy 20")
            s.execute("ddos ${offer.targetId}")
            s.takePendingGame()
            s.resolveGame(MiniResult(true, 1.0, 20))
        }
        assertEquals(ContractStatus.DONE, s.board.all.first { it.id == offer.id }.status)
    }

    @Test fun boardKeepsThreeOffersAndLimitsActive() {
        val b = ContractBoard(5)
        b.refresh(0, 0, WorldTargets.all())
        assertEquals(3, b.offers.size)
        assertTrue(b.offers.all { WorldTargets.all().first { t -> t.id == it.targetId }.defense <= 3 })
        b.accept(b.offers[0].id, 0); b.accept(b.offers[0].id, 0)
        assertEquals(2, b.active.size)
        assertFalse(b.accept(b.offers[0].id, 0).ok)
    }

    @Test fun overdueContractFailsAndCostsRep() {
        val b = ContractBoard(6)
        b.refresh(0, 0, WorldTargets.all())
        b.accept(b.offers[0].id, 0)
        assertEquals(1, b.expire(100).size)
        assertTrue(b.active.isEmpty())
    }

    @Test fun botnetCapGrowsWithServers() {
        val s = TerminalSession(14, startMoney = 5000)
        s.eco.addRep(60)
        s.execute("buy vps")
        assertEquals(800, s.eco.botCap())
    }
}
