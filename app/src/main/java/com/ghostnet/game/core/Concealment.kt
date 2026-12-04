package com.ghostnet.game.core

/** Звено цепочки: VPN, прокси, ретранслятор. У каждого цена и риск утечки (0..1). */
data class Hop(val name: String, val costPerUse: Int, val leakRisk: Double)

class VpnChain(val hops: List<Hop> = emptyList()) {
    /** Шанс, что реальный IP всё же всплывёт: 1 - ∏(1 - риск звена). Пустая цепочка = 1.0. */
    fun leakProbability(): Double =
        if (hops.isEmpty()) 1.0 else 1.0 - hops.fold(1.0) { acc, h -> acc * (1.0 - h.leakRisk) }

    fun cost(): Int = hops.sumOf { it.costPerUse }

    /** Каждое лишнее звено добавляет задержку (тики) — компромисс скрытность/скорость. */
    fun latencyTicks(): Int = hops.size
}

enum class MistakeType(val title: String, val penalty: Double) {
    REUSED_NICK("Повторно использован ник", 1.0),
    FORGOTTEN_LOG("Забыт лог", 0.8),
    NO_CHAIN("Атака без цепочки", 1.5),
    SAME_HOURS("Одно и то же время работы", 0.5),
    REUSED_DEVICE("Одно устройство для разных дел", 1.0)
}

/** Ошибки накапливаются и ускоряют следствие. */
class MistakeTracker {
    private val counts = mutableMapOf<MistakeType, Int>()

    fun record(type: MistakeType) { counts[type] = (counts[type] ?: 0) + 1 }

    fun count(type: MistakeType): Int = counts[type] ?: 0

    fun load(list: List<Pair<MistakeType, Int>>) {
        counts.clear()
        list.forEach { counts[it.first] = it.second }
    }

    /** Суммарный штраф; рост замедляется после 10 пунктов. */
    fun totalPenalty(): Double {
        val raw = counts.entries.sumOf { it.key.penalty * it.value }
        return if (raw <= 10.0) raw else 10.0 + (raw - 10.0) * 0.5
    }

    fun summary(): List<Pair<MistakeType, Int>> = counts.entries.map { it.key to it.value }
}
