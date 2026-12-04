package com.ghostnet.game.minigames

import com.ghostnet.game.targets.Target
import kotlin.math.abs
import kotlin.random.Random

enum class GameKind(val title: String) {
    CODE("Подбор кода"),
    FIREWALL("Обход фаервола"),
    TIMING("Взлом по таймеру"),
    TRACE("Обратная трассировка"),
    DDOS("DDoS"),
    SOCIAL("Социальная инженерия")
}

/** quality 0..1 — насколько чисто сыграно; влияет на награду и остаточный Heat. */
data class MiniResult(val success: Boolean, val quality: Double, val botsLeft: Int = 0)

data class GameRequest(
    val kind: GameKind, val target: Target, val difficulty: Int, val seed: Long, val bots: Int = 0,
    val skill: Int = 0
)

/** Подбор последовательности: код из символов, подсказки «точно / смещено». */
class CodeBreak(
    seed: Long, val length: Int = 4, val symbols: Int = 6, val maxAttempts: Int = 8,
    secretOverride: List<Int>? = null
) {
    private val secret: List<Int> = secretOverride ?: Random(seed).let { r -> List(length) { r.nextInt(symbols) } }
    val history = mutableListOf<Pair<List<Int>, Pair<Int, Int>>>()
    var won = false
        private set
    val attemptsLeft: Int get() = maxAttempts - history.size
    val finished: Boolean get() = won || attemptsLeft <= 0

    fun guess(g: List<Int>): Pair<Int, Int>? {
        if (finished || g.size != length) return null
        val exact = g.indices.count { g[it] == secret[it] }
        var common = 0
        for (s in 0 until symbols) common += minOf(g.count { it == s }, secret.count { it == s })
        val fb = exact to (common - exact)
        history += g to fb
        if (exact == length) won = true
        return fb
    }

    fun result() = MiniResult(won, if (won) (attemptsLeft.toDouble() / maxAttempts + 0.2).coerceIn(0.2, 1.0) else 0.0)
}

/** Обход фаервола: идём по колонкам, видим заблокированные ряды только следующей колонки. */
class FirewallGame(seed: Long, val columns: Int = 6, val rows: Int = 3, difficulty: Int = 3) {
    private val blocked: List<Set<Int>>
    var col = -1
        private set
    var row = 1
        private set
    var hits = 0
        private set
    val maxHits: Int = if (difficulty <= 3) 3 else 2

    init {
        val rnd = Random(seed)
        val n = if (difficulty >= 6) 2 else 1
        blocked = List(columns) { (0 until rows).shuffled(rnd).take(n).toSet() }
    }

    val finished: Boolean get() = hits >= maxHits || col >= columns - 1
    fun nextBlocked(): Set<Int> = if (col + 1 < columns) blocked[col + 1] else emptySet()

    /** Возвращает true, если задели. */
    fun move(delta: Int): Boolean? {
        if (finished) return null
        row = (row + delta).coerceIn(0, rows - 1)
        col++
        val hit = row in blocked[col]
        if (hit) hits++
        return hit
    }

    fun result() = MiniResult(hits < maxHits && col >= columns - 1, 1.0 - hits.toDouble() / maxHits)
}

/** Взлом по таймеру: маркер ходит туда-сюда, нужно нажать в зоне. */
class TimingGame(seed: Long, val difficulty: Int, val rounds: Int = 5) {
    val zoneWidth: Double = (0.30 - difficulty * 0.02).coerceAtLeast(0.10)
    val speed: Double = 0.5 + difficulty * 0.08           // циклов в секунду
    private val centers: List<Double>
    var round = 0
        private set
    var hits = 0
        private set

    init {
        val rnd = Random(seed)
        centers = List(rounds) { 0.2 + rnd.nextDouble() * 0.6 }
    }

    val finished: Boolean get() = round >= rounds
    fun center(): Double = centers[round.coerceAtMost(rounds - 1)]

    fun press(pos: Double): Boolean {
        if (finished) return false
        val hit = abs(pos - center()) <= zoneWidth / 2
        if (hit) hits++
        round++
        return hit
    }

    fun result() = MiniResult(hits >= 3, hits.toDouble() / rounds)
}

enum class TraceAction(val title: String) {
    HACK("Рывок"), SLOW("Тихо"), REROUTE("Перенаправить")
}

/** Обратная трассировка: цель ищет вас; успей взломать, пока трасса не дошла до 100%. */
class TraceRace(seed: Long, val difficulty: Int) {
    private val rnd = Random(seed)
    var progress = 0.0
        private set
    var trace = 0.0
        private set
    var rerouteLeft = 2
        private set
    val won: Boolean get() = progress >= 100.0 && trace < 100.0
    val lost: Boolean get() = trace >= 100.0
    val finished: Boolean get() = won || lost

    fun act(a: TraceAction): String {
        if (finished) return ""
        val base = 2.0 + difficulty * 0.5
        when (a) {
            TraceAction.HACK -> { progress += 20.0 + rnd.nextInt(-4, 5); trace += 12.0 + base }
            TraceAction.SLOW -> { progress += 11.0; trace += 3.0 + base }
            TraceAction.REROUTE -> {
                if (rerouteLeft <= 0) return "Перенаправлять больше нечем."
                rerouteLeft--; trace = (trace - 20.0).coerceAtLeast(0.0); trace += base
            }
        }
        progress = progress.coerceAtMost(100.0)
        return "${a.title}: взлом ${progress.toInt()}%, трасса ${trace.toInt()}%"
    }

    fun result() = MiniResult(won, (1.0 - trace / 100.0).coerceIn(0.0, 1.0))
}

/**
 * DDoS: ресурсная игра. Делите ботов по трём векторам, цель отвечает защитой:
 * CDN против «Потока», фильтрация против «Пакетов», лимиты против «Запросов».
 * Блокировка IP каждый раунд сжигает часть задействованных ботов.
 */
class DdosGame(val bots: Int, val target: Target, seed: Long, val hardening: Int = 0) {
    private val rnd = Random(seed)
    val vectors = listOf("Поток", "Пакеты", "Запросы")
    val counters = listOf("CDN", "Фильтрация", "Лимиты")
    val defense = IntArray(3)
    val maxRounds = 6
    var stability = 100.0
        private set
    var round = 0
        private set
    var botsAlive = bots
        private set
    var ipBlock = 0
        private set

    private val capacity: Double get() = 60.0 + (target.defense + hardening) * 45.0
    fun eff(v: Int): Double = 1.0 - 0.25 * defense[v]
    val finished: Boolean get() = stability <= 0.0 || round >= maxRounds || botsAlive <= 0

    fun step(alloc: List<Int>): String {
        if (finished) return ""
        var budget = botsAlive
        val a = IntArray(3)
        for (i in 0..2) {
            val x = (alloc.getOrElse(i) { 0 }).coerceIn(0, budget)
            a[i] = x
            budget -= x
        }
        val used = a.sum()
        var raw = 0.0
        for (i in 0..2) raw += a[i] * eff(i)
        val dmg = raw / capacity * 100.0
        stability = (stability - dmg + 4.0).coerceIn(0.0, 100.0)
        val lost = (used * ipBlock * 0.06).toInt()
        botsAlive = (botsAlive - lost).coerceAtLeast(0)
        round++
        val top = (0..2).maxByOrNull { a[it] } ?: 0
        if (used > 0 && rnd.nextDouble() < 0.85) defense[top] = minOf(3, defense[top] + 1)
        ipBlock = minOf(3, round / 2)
        return "Раунд $round: урон ${dmg.toInt()}%, потеряно ботов $lost. Цель усилила: ${counters[top]}."
    }

    fun result() = MiniResult(stability <= 0.0, botsAlive.toDouble() / bots.coerceAtLeast(1), botsAlive)
}
