package com.ghostnet.game.core

import com.ghostnet.game.save.SaveReader
import com.ghostnet.game.save.SaveWriter
import com.ghostnet.game.targets.Target
import com.ghostnet.game.targets.TargetCategory
import kotlin.random.Random

/** Конкурирующая группировка вымышленного андерграунда. Атакует цели по своим интересам. */
class Rival(
    val id: String,
    val name: String,
    val focus: Set<TargetCategory>,
    var strength: Int
) {
    var grudge = 0
    var bustedUntil = 0L
    var truceUntil = 0L
    var goal = ""
    var wins = 0
    var lastGrudgeDecay = 0L
}

enum class MoveKind { HEIST, FAILED_HEIST, TIP_OFF }

data class RivalMove(val rivalId: String, val kind: MoveKind, val targetId: String?, val text: String)

/**
 * ИИ конкурентов. Раз в 14–20 тактов каждая группа решает, что делать:
 *  — ограбить цель из своего профиля (удачно: цель «обворована», платит хуже, заказы уходят;
 *    неудачно: цель поднимает защиту на время и группа залегает);
 *  — сдать вас полиции, если вы им насолили (grudge ≥ 3 и нет перемирия).
 * Эффекты на деньги, Heat и следствие применяет TerminalSession.
 */
class Rivals(private val seed: Long) {
    private var rng = Random(seed xor 0x7157L)
    var nextStep = 14L
        private set

    val list: List<Rival> = listOf(
        Rival("lisy", "Серые Лисы", setOf(TargetCategory.GAME, TargetCategory.SOCIAL), 3),
        Rival("kobalt", "Кобальт", setOf(TargetCategory.BANK, TargetCategory.EXCHANGE), 5),
        Rival("nol", "Нулевой Час", setOf(TargetCategory.CORP, TargetCategory.EXCHANGE), 6)
    )

    fun find(key: String): Rival? {
        val n = key.toIntOrNull()
        if (n != null) return list.getOrNull(n - 1)
        return list.firstOrNull { it.id == key.lowercase() || it.name.lowercase().contains(key.lowercase()) }
    }

    fun heistChance(r: Rival, t: Target, defenders: Defenders, now: Long): Double =
        (0.25 + r.strength * 0.07 - (t.defense + defenders.totalLevel(t.id, now)) * 0.05).coerceIn(0.08, 0.85)

    fun step(now: Long, targets: List<Target>, defenders: Defenders): List<RivalMove> {
        val moves = mutableListOf<RivalMove>()
        var guard = 0
        while (nextStep <= now && guard++ < 6) {
            val at = nextStep
            nextStep += 14 + rng.nextInt(7)
            for (r in list) {
                if (r.grudge > 0 && at - r.lastGrudgeDecay >= 40) { r.grudge--; r.lastGrudgeDecay = at }
                if (at < r.bustedUntil) continue
                if (rng.nextDouble() > 0.55) continue
                if (r.grudge >= 3 && at >= r.truceUntil && rng.nextDouble() < 0.4) {
                    moves += RivalMove(r.id, MoveKind.TIP_OFF, null,
                        "«${r.name}» сдали ваш след правоохранителям: Heat растёт, следствие ускоряется.")
                    r.grudge = 1
                    continue
                }
                val pool = targets.filter { it.category in r.focus }.ifEmpty { targets }
                if (pool.isEmpty()) continue
                val t = pool[rng.nextInt(pool.size)]
                r.goal = t.id
                if (rng.nextDouble() < heistChance(r, t, defenders, at)) {
                    defenders.loot(t.id, at + 30)
                    r.wins++
                    if (r.wins % 2 == 0) r.strength = minOf(10, r.strength + 1)
                    r.bustedUntil = at + 8
                    moves += RivalMove(r.id, MoveKind.HEIST, t.id,
                        "«${r.name}» ограбили ${t.name}: выплаты по цели упали, заказы перехвачены.")
                } else {
                    defenders.alert(t.id, 1, at + 25)
                    r.bustedUntil = at + 25
                    moves += RivalMove(r.id, MoveKind.FAILED_HEIST, t.id,
                        "Налёт «${r.name}» на ${t.name} сорван: цель подняла защиту (+1).")
                }
            }
        }
        return moves
    }

    /** Игрок перешёл дорогу: взломал цель, на которую метила группа. */
    fun provoke(targetId: String, now: Long): List<Rival> {
        val hit = list.filter { it.goal == targetId }
        hit.forEach { it.grudge = minOf(5, it.grudge + 1); it.lastGrudgeDecay = now }
        return hit
    }

    fun status(r: Rival, now: Long): String = when {
        now < r.bustedUntil -> "залегла (${r.bustedUntil - now} т.)"
        r.truceUntil > now -> "перемирие (${r.truceUntil - now} т.)"
        else -> "в деле"
    }

    fun dump(w: SaveWriter) {
        w.rec("rivmeta", nextStep)
        list.forEach {
            w.rec("rival", it.id, it.strength, it.grudge, it.bustedUntil, it.truceUntil, it.goal, it.wins, it.lastGrudgeDecay)
        }
    }

    fun load(r: SaveReader, tick: Long) {
        nextStep = r.first("rivmeta")?.l(0) ?: 14L
        r.all("rival").forEach { v ->
            val x = list.firstOrNull { it.id == v.s(0) } ?: return@forEach
            x.strength = v.i(1); x.grudge = v.i(2); x.bustedUntil = v.l(3); x.truceUntil = v.l(4)
            x.goal = v.s(5); x.wins = v.i(6); x.lastGrudgeDecay = v.l(7)
        }
        rng = Random(seed xor 0x7157L xor tick)
    }
}
