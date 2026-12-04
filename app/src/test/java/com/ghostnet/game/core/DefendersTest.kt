package com.ghostnet.game.core

import com.ghostnet.game.targets.WorldTargets
import org.junit.Assert.*
import org.junit.Test

class DefendersTest {
    private fun fresh() = Defenders(WorldTargets.all())

    @Test fun richTargetReactsAfterFirstUse() {
        val d = fresh()
        val msgs = d.observe("nordcredit", AttackMethod.HACK, true, 1)
        assertEquals(1, d.level("nordcredit", Counter.WAF))
        assertTrue(msgs.any { it.contains("WAF") })
        assertEquals(1, d.difficultyBonus("nordcredit", AttackMethod.HACK, 1))
        // против других методов защита не поднялась
        assertEquals(0, d.difficultyBonus("nordcredit", AttackMethod.DDOS, 1))
    }

    @Test fun poorTargetReactsSlowly() {
        val d = fresh()
        d.observe("pixelforge", AttackMethod.HACK, false, 1)
        d.observe("pixelforge", AttackMethod.HACK, false, 2)
        assertEquals(0, d.level("pixelforge", Counter.WAF))
        d.observe("pixelforge", AttackMethod.HACK, false, 3)
        assertEquals(1, d.level("pixelforge", Counter.WAF))
    }

    @Test fun budgetLimitsCountermeasures() {
        val d = fresh()
        repeat(12) { d.observe("pixelforge", AttackMethod.HACK, false, it.toLong()) }
        // бюджет 40 ₲: ур.1 = 10, ур.2 = 20, ур.3 = 30 — на третий не хватает
        assertEquals(2, d.level("pixelforge", Counter.WAF))
        assertEquals(10, d.state("pixelforge")!!.budgetLeft)
    }

    @Test fun switchingMethodsMakesDefenseForgotten() {
        val d = fresh()
        d.observe("nordcredit", AttackMethod.HACK, false, 1)
        assertEquals(1, d.level("nordcredit", Counter.WAF))
        // метод сменили и не вернулись: через ~50 тактов память блёкнет, контрмера снимается
        val msgs = d.decay(60)
        assertEquals(0, d.level("nordcredit", Counter.WAF))
        assertTrue(msgs.any { it.contains("снимает") })
    }

    @Test fun budgetRefillsAndDeferredCounterGetsBuilt() {
        val d = fresh()
        repeat(9) { d.observe("pixelforge", AttackMethod.HACK, false, 1) }   // ур.3 не по карману
        assertEquals(2, d.level("pixelforge", Counter.WAF))
        d.decay(31)   // пополнение на полбюджета
        assertEquals(3, d.level("pixelforge", Counter.WAF))
    }

    @Test fun breachesRaiseMonitoring() {
        val d = fresh()
        d.observe("argentum", AttackMethod.SOCIAL, true, 1)
        assertEquals(1, d.monitoring("argentum"))
        d.observe("argentum", AttackMethod.HACK, true, 2)
        assertEquals(2, d.monitoring("argentum"))
    }

    @Test fun alertAndLootExpire() {
        val d = fresh()
        d.alert("vektra", 1, 30)
        d.loot("vektra", 30)
        assertEquals(1, d.difficultyBonus("vektra", AttackMethod.DDOS, 10))
        assertEquals(0.7, d.payoutMult("vektra", 10), 1e-9)
        assertEquals(0, d.difficultyBonus("vektra", AttackMethod.DDOS, 31))
        assertEquals(1.0, d.payoutMult("vektra", 31), 1e-9)
    }

    @Test fun roundTripThroughSave() {
        val d = fresh()
        d.observe("nordcredit", AttackMethod.HACK, true, 5)
        d.alert("pixelforge", 2, 99)
        val w = com.ghostnet.game.save.SaveWriter()
        d.dump(w)
        val e = fresh()
        e.load(com.ghostnet.game.save.SaveReader(w.toString()))
        assertEquals(1, e.level("nordcredit", Counter.WAF))
        assertEquals(1, e.monitoring("nordcredit"))
        assertEquals(2, e.alertBonus("pixelforge", 10))
        assertEquals(d.state("nordcredit")!!.budgetLeft, e.state("nordcredit")!!.budgetLeft)
    }
}
