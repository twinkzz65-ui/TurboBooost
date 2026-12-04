package com.ghostnet.game.core

import kotlin.random.Random

enum class TraceType(val title: String) {
    IP("IP-адрес"),
    LOG("Лог на цели"),
    DEVICE("Отпечаток устройства"),
    PAYMENT("Платёжный след"),
    BEHAVIOR("Стиль поведения")
}

/** Личность хакера: ник + устройство. Смена личности режет связь между следами. */
data class Identity(val id: String, val nick: String, val deviceId: String, val burned: Boolean = false)

/**
 * Один цифровой след. strength 1..100 — насколько он указывает на реального игрока.
 * planted = подставной след (ведёт на чужую личность), его могут разоблачить.
 */
data class Trace(
    val id: Int,
    val type: TraceType,
    val targetId: String,
    val identityId: String,
    val strength: Int,
    val createdTick: Long,
    val planted: Boolean = false
)

/** Хранилище следов: каждый след лежит, пока его не найдут или не зачистят. */
class TraceLedger {
    private val items = mutableListOf<Trace>()
    private var nextId = 1

    val all: List<Trace> get() = items.toList()

    /** Восстановление из сохранения. */
    fun load(list: List<Trace>) {
        items.clear()
        items += list
        nextId = (list.maxOfOrNull { it.id } ?: 0) + 1
    }

    fun add(
        type: TraceType, targetId: String, identityId: String,
        strength: Int, tick: Long, planted: Boolean = false
    ): Trace {
        val t = Trace(nextId++, type, targetId, identityId, strength.coerceIn(1, 100), tick, planted)
        items += t
        return t
    }

    fun forTarget(targetId: String): List<Trace> = items.filter { it.targetId == targetId }

    /** Суммарная «весомость» улик по цели 0..100 (убывающая отдача). */
    fun evidenceScore(targetId: String, realIdentityOnly: Boolean = true): Double {
        val sum = forTarget(targetId)
            .filter { !realIdentityOnly || !it.planted }
            .sumOf { it.strength.toDouble() }
        return (100.0 * (1.0 - Math.exp(-sum / 100.0))).coerceIn(0.0, 100.0)
    }

    /** Зачистка: каждый след удаляется с шансом (навык). Возвращает число удалённых. */
    fun wipe(targetId: String, type: TraceType, skill: Int, rng: Random): Int {
        val chance = (0.55 + skill.coerceIn(0, 10) * 0.04).coerceAtMost(0.95)
        val victims = items.filter { it.targetId == targetId && it.type == type && !it.planted }
        var removed = 0
        for (v in victims) if (rng.nextDouble() < chance) { items.remove(v); removed++ }
        return removed
    }

    /** Полное уничтожение данных цели (грубо, оставляет большой след). */
    fun destroyAll(targetId: String): Int {
        val before = items.size
        items.removeAll { it.targetId == targetId }
        return before - items.size
    }

    fun removePlanted(targetId: String): Int {
        val before = items.size
        items.removeAll { it.targetId == targetId && it.planted }
        return before - items.size
    }
}
