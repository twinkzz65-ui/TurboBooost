package com.ghostnet.game.core

/** Шумность действия: чем громче, тем сильнее растёт Heat. */
enum class Noise(val title: String, val heat: Int) {
    SILENT("Тихо", 2),
    LOW("Низкая", 6),
    MEDIUM("Средняя", 12),
    LOUD("Громкая", 22),
    DEAFENING("Оглушительная", 35)
}

/** Уровень розыска; tier определяет «ум» следователей. */
enum class HeatLevel(val title: String, val tier: Int, val from: Int) {
    CALM("Спокойно", 0, 0),
    NOTICED("Замечен", 1, 20),
    WANTED("В разработке", 2, 40),
    HUNTED("Охота", 3, 60),
    MANHUNT("Облава", 4, 80);

    companion object {
        fun of(value: Double): HeatLevel = values().last { value >= it.from }
    }
}

/** Шкала Heat 0..100. Растёт от действий, медленно остывает со временем. */
class HeatMeter(initial: Double = 0.0) {
    var value: Double = initial.coerceIn(0.0, MAX)
        private set

    val level: HeatLevel get() = HeatLevel.of(value)

    /** stealthSkill 0..10: каждый пункт гасит 4% прироста (максимум -40%). */
    fun add(noise: Noise, stealthSkill: Int = 0, multiplier: Double = 1.0): Double {
        val reduction = 1.0 - stealthSkill.coerceIn(0, 10) * 0.04
        val delta = noise.heat * reduction * multiplier
        value = (value + delta).coerceAtMost(MAX)
        return delta
    }

    fun set(v: Double) { value = v.coerceIn(0.0, MAX) }

    fun addRaw(delta: Double) {
        value = (value + delta).coerceIn(0.0, MAX)
    }

    /** Остывание: быстрее на низких уровнях, почти стоит на «Облаве». */
    fun cool(ticks: Int = 1) {
        repeat(ticks) {
            val rate = when (level) {
                HeatLevel.CALM -> 0.6
                HeatLevel.NOTICED -> 0.4
                HeatLevel.WANTED -> 0.25
                HeatLevel.HUNTED -> 0.12
                HeatLevel.MANHUNT -> 0.05
            }
            value = (value - rate).coerceAtLeast(0.0)
        }
    }

    companion object { const val MAX = 100.0 }
}
