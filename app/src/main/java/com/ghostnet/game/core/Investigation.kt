package com.ghostnet.game.core

import kotlin.random.Random

enum class InvStage(val title: String, val from: Double) {
    COLLECTING("Сбор улик", 0.0),
    IDENTIFYING("Установление личности", 30.0),
    WARRANT("Подготовка ордера", 60.0),
    DETENTION("Задержание", 85.0);

    companion object { fun of(p: Double): InvStage = values().last { p >= it.from } }
}

enum class InvStatus { ACTIVE, COLD, ARREST_READY, CLOSED }

/** Расследование одной атаки. Прогресс 0..100; 100 = ордер выписан, идёт задержание. */
class Investigation(
    val id: Int,
    val targetId: String,
    val startedTick: Long,
    val deadlineTicks: Int
) {
    var progress: Double = 0.0
        internal set
    var status: InvStatus = InvStatus.ACTIVE
        internal set
    var age: Int = 0
        internal set

    /** Лид следователей: тип следа, за который они зацепились (ИИ, tier ≥ 1). */
    var focus: TraceType? = null
        internal set

    /** Недоверие: растёт с каждой вашей попыткой вмешаться, повышает шанс разоблачить подставу. */
    var skepticism: Int = 0
        internal set

    val stage: InvStage get() = InvStage.of(progress)

    /** Если игрок сбил прогресс до задержания — дело снова в работе. */
    internal fun recheck() {
        if (status == InvStatus.ARREST_READY && progress < 100.0) status = InvStatus.ACTIVE
    }

    /**
     * Один тик следствия.
     * Скорость = базовая(tier) × вес улик × (1 + штраф ошибок).
     * Нет улик — расследование холодеет и закрывается по сроку.
     */
    fun tick(evidence: Double, tier: Int, mistakePenalty: Double, boost: Double = 1.0) {
        if (status != InvStatus.ACTIVE) return
        age++
        val base = 0.4 + tier * 0.55
        val rate = base * (evidence / 100.0) * (1.0 + mistakePenalty * 0.08) * boost
        progress = (progress + rate * 3.0).coerceIn(0.0, 100.0)
        if (evidence < 5.0) progress = (progress - 0.3).coerceAtLeast(0.0)
        status = when {
            progress >= 100.0 -> InvStatus.ARREST_READY
            age >= deadlineTicks && progress < InvStage.IDENTIFYING.from -> InvStatus.COLD
            else -> InvStatus.ACTIVE
        }
    }
}

/** Действия игрока против следствия. Любое из них само оставляет следы. */
sealed class Interference {
    /** Подставной след на другую личность. Может быть разоблачён и ударить в ответ. */
    data class PlantDecoy(val onIdentity: Identity) : Interference()
    /** Уничтожить данные цели: резко режет улики, но шумит и оставляет след уничтожения. */
    object DestroyData : Interference()
}

data class InterferenceResult(val success: Boolean, val message: String, val heatDelta: Double)

object InvestigationRules {
    fun detectDecoyChance(tier: Int): Double = (0.15 + tier * 0.15).coerceAtMost(0.8)

    fun applyDecoy(
        inv: Investigation, decoy: Interference.PlantDecoy,
        ledger: TraceLedger, heat: HeatMeter, tick: Long, rng: Random, skill: Int
    ): InterferenceResult {
        ledger.add(TraceType.LOG, inv.targetId, decoy.onIdentity.id, 35, tick, planted = true)
        val detect = InvestigatorAI.decoyDetect(heat.level.tier, inv.skepticism, skill)
        return if (rng.nextDouble() < detect) {
            inv.progress = (inv.progress + 12.0).coerceAtMost(100.0)
            ledger.removePlanted(inv.targetId)
            heat.addRaw(6.0)
            InterferenceResult(false, "Подделку разоблачили: следователи ускорились.", 6.0)
        } else {
            inv.progress = (inv.progress - 15.0).coerceAtLeast(0.0)
            heat.addRaw(2.0)
            InterferenceResult(true, "Следователи пошли по ложному следу.", 2.0)
        }
    }

    fun applyDestroy(
        inv: Investigation, ledger: TraceLedger, heat: HeatMeter, tick: Long, identityId: String
    ): InterferenceResult {
        val removed = ledger.destroyAll(inv.targetId)
        ledger.add(TraceType.LOG, inv.targetId, identityId, 45, tick)  // сама чистка — улика
        inv.progress = (inv.progress * InvestigatorAI.destroyKeep(heat.level.tier)).coerceAtLeast(0.0)
        heat.addRaw(10.0)
        return InterferenceResult(true, "Уничтожено следов: $removed. Но сама зачистка заметна.", 10.0)
    }
}
