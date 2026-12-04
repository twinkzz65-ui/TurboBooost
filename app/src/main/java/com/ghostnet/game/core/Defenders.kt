package com.ghostnet.game.core

import com.ghostnet.game.save.SaveReader
import com.ghostnet.game.save.SaveWriter
import com.ghostnet.game.targets.Target

/** Как именно игрок атакует цель. Защитники запоминают, чем вы пользуетесь чаще всего. */
enum class AttackMethod(val title: String) {
    HACK("взлом"), SOCIAL("социнженерия"), DDOS("DDoS")
}

/** Контрмеры. Уровень 1..3. Каждая стоит денег из бюджета безопасности цели. */
enum class Counter(val title: String, val method: AttackMethod?, val hint: String) {
    WAF("правила WAF", AttackMethod.HACK, "взломы сложнее"),
    TRAINING("обучение персонала", AttackMethod.SOCIAL, "социнженерия сложнее"),
    CDN("CDN и фильтрация", AttackMethod.DDOS, "DDoS сложнее"),
    MONITORING("усиленный мониторинг", null, "громче Heat, быстрее следствие")
}

/** Состояние защиты одной цели: память о ваших методах, контрмеры, бюджет, тревога. */
class DefenseState(val targetId: String, val budget: Int) {
    var budgetLeft: Int = budget
    var lastRefill: Long = 0L
    val count = IntArray(AttackMethod.values().size)
    val last = LongArray(AttackMethod.values().size)
    val level = IntArray(Counter.values().size)
    var breaches = 0
    var lastBreach = 0L
    var alertBonus = 0
    var alertUntil = 0L
    var lootedUntil = 0L
}

/**
 * ИИ защитников. Если вы бьёте одним методом, цель тратит бюджет на контрмеру именно против него.
 * Богатые цели реагируют после первой же атаки, бедные — только после нескольких.
 * Если вы сменили метод, старая контрмера со временем снимается — бюджет уходит на другое.
 * Чистая логика: детерминирована, без UI.
 */
class Defenders(targets: List<Target>) {
    private val byId = targets.associateBy { it.id }
    private val states = targets.associate { it.id to DefenseState(it.id, it.securityBudget) }

    companion object {
        const val MAX_LEVEL = 3
        const val REFILL_EVERY = 30L
        const val FORGET_EVERY = 50L

        /** Сколько однотипных атак нужно, чтобы цель отреагировала на один уровень. */
        fun need(budget: Int): Int = when {
            budget >= 900 -> 1
            budget >= 100 -> 2
            else -> 3
        }

        /** Цена установки контрмеры нужного уровня (от бюджета цели). */
        fun cost(budget: Int, level: Int): Int = maxOf(10, budget / 6) * level
    }

    fun state(targetId: String): DefenseState? = states[targetId]

    fun level(targetId: String, c: Counter): Int = states[targetId]?.level?.get(c.ordinal) ?: 0

    fun monitoring(targetId: String): Int = level(targetId, Counter.MONITORING)

    /** Прибавка к сложности взлома: контрмера против метода + временная тревога. */
    fun difficultyBonus(targetId: String, method: AttackMethod, now: Long): Int {
        val st = states[targetId] ?: return 0
        val counter = Counter.values().first { it.method == method }
        return st.level[counter.ordinal] + alertBonus(targetId, now)
    }

    fun alertBonus(targetId: String, now: Long): Int {
        val st = states[targetId] ?: return 0
        return if (now < st.alertUntil) st.alertBonus else 0
    }

    fun isLooted(targetId: String, now: Long): Boolean = (states[targetId]?.lootedUntil ?: 0L) > now

    /** Если конкуренты уже ограбили цель, платят хуже. */
    fun payoutMult(targetId: String, now: Long): Double = if (isLooted(targetId, now)) 0.7 else 1.0

    /** Суммарная «закалка» цели — используют конкуренты, чтобы оценить шансы. */
    fun totalLevel(targetId: String, now: Long): Int {
        val st = states[targetId] ?: return 0
        return st.level.sum() + alertBonus(targetId, now)
    }

    fun alert(targetId: String, bonus: Int, until: Long) {
        val st = states[targetId] ?: return
        st.alertBonus = maxOf(st.alertBonus, bonus).coerceAtMost(2)
        st.alertUntil = maxOf(st.alertUntil, until)
    }

    fun loot(targetId: String, until: Long) {
        val st = states[targetId] ?: return
        st.lootedUntil = maxOf(st.lootedUntil, until)
    }

    private fun nameOf(id: String) = byId[id]?.name ?: id

    /** Защитники делают выводы после вашей атаки. Возвращает сообщения для терминала. */
    fun observe(targetId: String, method: AttackMethod, success: Boolean, now: Long): List<String> {
        val st = states[targetId] ?: return emptyList()
        st.count[method.ordinal]++
        st.last[method.ordinal] = now
        if (success) { st.breaches++; st.lastBreach = now }
        return react(st)
    }

    private fun react(st: DefenseState): List<String> {
        val out = mutableListOf<String>()
        val need = need(st.budget)
        for (c in Counter.values()) {
            val desired = if (c.method != null) {
                minOf(MAX_LEVEL, st.count[c.method.ordinal] / need)
            } else {
                minOf(MAX_LEVEL, if (st.budget >= 100) st.breaches else minOf(1, st.breaches))
            }
            while (st.level[c.ordinal] < desired) {
                val price = cost(st.budget, st.level[c.ordinal] + 1)
                if (st.budgetLeft < price) break
                st.budgetLeft -= price
                st.level[c.ordinal]++
                out += "${nameOf(st.targetId)}: ${c.title} (ур.${st.level[c.ordinal]}) — ${c.hint}."
            }
        }
        return out
    }

    /** Течение времени: бюджет пополняется, память о методах блёкнет, лишние контрмеры снимаются. */
    fun decay(now: Long): List<String> {
        val out = mutableListOf<String>()
        for (st in states.values) {
            while (now - st.lastRefill >= REFILL_EVERY) {
                st.lastRefill += REFILL_EVERY
                st.budgetLeft = minOf(st.budget, st.budgetLeft + st.budget / 2)
            }
            for (m in AttackMethod.values()) {
                while (st.count[m.ordinal] > 0 && now - st.last[m.ordinal] >= FORGET_EVERY) {
                    st.count[m.ordinal]--
                    st.last[m.ordinal] += FORGET_EVERY
                }
            }
            while (st.breaches > 0 && now - st.lastBreach >= FORGET_EVERY * 2) {
                st.breaches--
                st.lastBreach += FORGET_EVERY * 2
            }
            val need = need(st.budget)
            for (c in Counter.values()) {
                val lvl = st.level[c.ordinal]
                if (lvl == 0) continue
                val history = if (c.method != null) st.count[c.method.ordinal] / need
                else if (st.budget >= 100) st.breaches else minOf(1, st.breaches)
                if (history < lvl) {
                    st.level[c.ordinal]--
                    out += "${nameOf(st.targetId)} снимает ${c.title}: угроза забыта (ур.${st.level[c.ordinal]})."
                }
            }
            out += react(st)   // накопленный бюджет мог позволить отложенную контрмеру
        }
        return out
    }

    /** Строки для scan: что игрок видит о защите. */
    fun describe(targetId: String, now: Long): List<String> {
        val st = states[targetId] ?: return emptyList()
        val out = mutableListOf<String>()
        val active = Counter.values().filter { st.level[it.ordinal] > 0 }
        out += if (active.isEmpty()) "Контрмеры: нет."
        else "Контрмеры: " + active.joinToString { "${it.title} ур.${st.level[it.ordinal]}" }
        val a = alertBonus(targetId, now)
        if (a > 0) out += "Тревога: защита +$a ещё ${st.alertUntil - now} тактов."
        if (isLooted(targetId, now)) out += "Цель недавно ограблена: выплаты снижены."
        out += "Бюджет защиты: ${st.budgetLeft}/${st.budget} ₲."
        return out
    }

    fun dump(w: SaveWriter) {
        for (st in states.values) {
            w.rec("def", st.targetId, st.budgetLeft, st.lastRefill, st.breaches, st.lastBreach,
                st.alertBonus, st.alertUntil, st.lootedUntil,
                st.count.joinToString(","), st.last.joinToString(","), st.level.joinToString(","))
        }
    }

    fun load(r: SaveReader) {
        for (st in states.values) {
            st.budgetLeft = st.budget; st.lastRefill = 0L; st.breaches = 0; st.lastBreach = 0L
            st.alertBonus = 0; st.alertUntil = 0L; st.lootedUntil = 0L
            st.count.fill(0); st.last.fill(0L); st.level.fill(0)
        }
        for (v in r.all("def")) {
            val st = states[v.s(0)] ?: continue
            st.budgetLeft = v.i(1); st.lastRefill = v.l(2); st.breaches = v.i(3); st.lastBreach = v.l(4)
            st.alertBonus = v.i(5); st.alertUntil = v.l(6); st.lootedUntil = v.l(7)
            fillInts(v.s(8), st.count); fillLongs(v.s(9), st.last); fillInts(v.s(10), st.level)
        }
    }

    private fun fillInts(s: String, into: IntArray) {
        val p = s.split(',')
        for (i in into.indices) into[i] = p.getOrNull(i)?.toIntOrNull() ?: 0
    }

    private fun fillLongs(s: String, into: LongArray) {
        val p = s.split(',')
        for (i in into.indices) into[i] = p.getOrNull(i)?.toLongOrNull() ?: 0L
    }
}
