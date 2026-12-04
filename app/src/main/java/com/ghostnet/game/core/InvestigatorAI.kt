package com.ghostnet.game.core

import kotlin.math.exp

/**
 * ИИ следователей. Чем выше уровень розыска (tier), тем больше они умеют:
 *  tier 1 — выбирают «лид»: тип следа, за который цепляются (его вес ×1.5);
 *  tier 2 — сводят дела: следы вашей личности на других целях усиливают это дело;
 *  tier 3 — отслеживают платежи (платёжные следы ×1.5) и держат резервные копии логов;
 *  tier 4 — облава: лид весит ×2.
 * На tier 0 результат совпадает с обычным весом улик.
 */
object InvestigatorAI {
    fun focusWeight(tier: Int): Double = if (tier >= 4) 2.0 else if (tier >= 1) 1.5 else 1.0

    /** Тип следа, за который следователи цепляются: самый «тяжёлый» на цели. */
    fun chooseFocus(ledger: TraceLedger, targetId: String, tier: Int): TraceType? {
        if (tier < 1) return null
        val real = ledger.forTarget(targetId).filter { !it.planted }
        if (real.isEmpty()) return null
        return TraceType.values()
            .map { type -> type to real.filter { it.type == type }.sumOf { it.strength } }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
    }

    /** Вес улик 0..100 с учётом «ума» следователей. */
    fun evidence(ledger: TraceLedger, targetId: String, tier: Int, focus: TraceType?): Double {
        val own = ledger.forTarget(targetId).filter { !it.planted }
        var sum = 0.0
        for (t in own) {
            var w = 1.0
            if (tier >= 3 && t.type == TraceType.PAYMENT) w *= 1.5
            if (focus != null && t.type == focus) w *= focusWeight(tier)
            sum += t.strength * w
        }
        if (tier >= 2) sum += crossCaseBonus(ledger, targetId, own)
        return (100.0 * (1.0 - exp(-sum / 100.0))).coerceIn(0.0, 100.0)
    }

    /** Свод дел: те же личности на других целях дают 30% своего веса. */
    private fun crossCaseBonus(ledger: TraceLedger, targetId: String, own: List<Trace>): Double {
        val ids = own.map { it.identityId }.toSet()
        if (ids.isEmpty()) return 0.0
        return ledger.all
            .filter { !it.planted && it.targetId != targetId && it.identityId in ids }
            .sumOf { it.strength } * 0.3
    }

    /** Насколько подозрителен следователь к подставам: растёт с уровнем и с числом ваших попыток. */
    fun decoyDetect(tier: Int, skepticism: Int, skill: Int): Double =
        (InvestigationRules.detectDecoyChance(tier) + skepticism.coerceIn(0, 5) * 0.06 - skill.coerceIn(0, 10) * 0.03)
            .coerceIn(0.05, 0.9)

    /** Доля прогресса, которая остаётся после уничтожения данных: на высоких уровнях есть бэкапы. */
    fun destroyKeep(tier: Int): Double = if (tier >= 3) 0.75 else 0.6
}
