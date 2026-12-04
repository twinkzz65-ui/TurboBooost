package com.ghostnet.game.core

import com.ghostnet.game.save.SaveReader
import com.ghostnet.game.save.SaveWriter
import kotlin.random.Random

data class GameEvent(val tick: Long, val severity: Int, val text: String)

/** Параметры атаки, которые игрок выбирает до запуска. */
data class AttackProfile(
    val targetId: String,
    val noise: Noise,
    val identity: Identity,
    val disposableDevice: Boolean = false,
    val traceablePayment: Boolean = false,
    /** Уровень мониторинга цели (ИИ защитников): громче Heat и выше шанс расследования. */
    val monitoring: Int = 0
)

data class AttackReport(
    val heatDelta: Double,
    val tracesLeft: List<Trace>,
    val investigation: Investigation?,
    val cost: Int
)

/**
 * Ядро риска: Heat + следы + сокрытие + ошибки + расследования.
 * Детерминировано от seed (удобно для тестов и перманентной смерти).
 */
class GameCore(private val seed: Long = System.nanoTime()) {
    private var rng = Random(seed)
    var tick: Long = 0
        private set

    val heat = HeatMeter()
    val ledger = TraceLedger()
    val mistakes = MistakeTracker()
    var chain = VpnChain()
    var stealthSkill = 0
    var cleanSkill = 0
    /** Множитель шанса утечки IP (навыки/софт). */
    var leakFactor = 1.0
    /** Ускорение следствия по цели (мониторинг защитников); задаётся сессией. */
    var caseBoost: (String) -> Double = { 1.0 }
    /** Сложность: множитель прироста Heat и скорости следствия. */
    var heatMult = 1.0
    var caseRate = 1.0
    val events = mutableListOf<GameEvent>()
    private val _investigations = mutableListOf<Investigation>()
    val investigations: List<Investigation> get() = _investigations.toList()
    private val usedNicks = mutableSetOf<String>()
    private val usedDevices = mutableSetOf<String>()
    private var nextInvId = 1

    /** Приоритет: сколько раз вас уже осуждали. Повышает подозрения и приговоры. */
    var priors = 0

    /** Такты до задержания после выписанного ордера; -1 — ордера нет. */
    var arrestCountdown = -1
        private set
    var arrestTriggered = false
        private set

    private fun syncArrest() {
        val ready = _investigations.any { it.status == InvStatus.ARREST_READY }
        if (ready && arrestCountdown < 0) arrestCountdown = 3
        if (!ready && !arrestTriggered) arrestCountdown = -1
    }

    private fun burnCountdown(n: Int) {
        if (arrestCountdown < 0 || arrestTriggered) return
        arrestCountdown -= n
        if (arrestCountdown <= 0) {
            arrestCountdown = 0
            arrestTriggered = true
            log(4, "За вами пришли! Вас задерживают.")
        }
    }

    /** Дело закрыто судом: сбрасываем следствие и старые следы по цели. */
    fun closeCase(targetId: String) {
        for (inv in _investigations) {
            if (inv.targetId == targetId && inv.status != InvStatus.COLD) inv.status = InvStatus.CLOSED
        }
        ledger.destroyAll(targetId)
        arrestTriggered = false
        arrestCountdown = -1
    }

    private fun log(severity: Int, text: String) { events += GameEvent(tick, severity, text) }

    fun executeAttack(p: AttackProfile): AttackReport {
        val before = ledger.all.size
        val cost = chain.cost()

        // --- ошибки игрока ---
        if (chain.hops.isEmpty()) { mistakes.record(MistakeType.NO_CHAIN); log(2, "Атака без цепочки VPN!") }
        if (!usedNicks.add(p.identity.nick + "@" + p.targetId)) {
            mistakes.record(MistakeType.REUSED_NICK); log(2, "Ник «${p.identity.nick}» уже светился на этой цели.")
        }
        if (!p.disposableDevice && !usedDevices.add(p.identity.deviceId)) {
            mistakes.record(MistakeType.REUSED_DEVICE)
        }

        // --- цифровые следы ---
        val leakP = if (chain.hops.isEmpty()) 1.0 else (chain.leakProbability() * leakFactor).coerceIn(0.0, 1.0)
        val leaked = rng.nextDouble() < leakP
        ledger.add(TraceType.IP, p.targetId, p.identity.id, if (leaked) 80 else 6, tick)
        ledger.add(TraceType.LOG, p.targetId, p.identity.id, 25 + p.noise.heat, tick)
        if (!p.disposableDevice) ledger.add(TraceType.DEVICE, p.targetId, p.identity.id, 40, tick)
        if (p.traceablePayment) ledger.add(TraceType.PAYMENT, p.targetId, p.identity.id, 70, tick)
        val styleBase = 8 + mistakes.count(MistakeType.REUSED_NICK) * 6
        ledger.add(TraceType.BEHAVIOR, p.targetId, p.identity.id, styleBase, tick)

        // --- Heat ---
        val delta = heat.add(p.noise, stealthSkill, heatMult)
        var extra = 0.0
        if (p.monitoring > 0) {
            extra = p.monitoring * 1.5
            heat.addRaw(extra)
            log(2, "Мониторинг цели засёк активность (+${"%.1f".format(extra)} Heat).")
        }
        log(1, "Heat +${"%.1f".format(delta)} (${p.noise.title})")

        // --- старт расследования: чем громче атака, тем вероятнее ---
        var inv: Investigation? = _investigations.firstOrNull { it.targetId == p.targetId && it.status == InvStatus.ACTIVE }
        if (inv == null && rng.nextDouble() < (p.noise.heat / 30.0 + p.monitoring * 0.08).coerceAtMost(1.0)) {
            inv = Investigation(nextInvId++, p.targetId, tick, deadlineTicks = 40)
            _investigations += inv
            log(3, "Цель ${p.targetId} открыла расследование!")
        }
        val lat = chain.latencyTicks().coerceAtLeast(1)
        tick += lat.toLong()
        burnCountdown(lat)
        return AttackReport(delta + extra, ledger.all.drop(before), inv, cost)
    }

    /** Чистка следов определённого типа на цели. */
    fun wipeTraces(targetId: String, type: TraceType): Int {
        val removed = ledger.wipe(targetId, type, cleanSkill, rng)
        // сам инструмент чистки может оставить след; забытый лог — ошибка
        val stillThere = ledger.forTarget(targetId).any { it.type == TraceType.LOG && !it.planted }
        if (type != TraceType.LOG && stillThere && rng.nextDouble() < 0.25) {
            mistakes.record(MistakeType.FORGOTTEN_LOG)
            log(2, "Вы забыли подчистить лог на $targetId.")
        }
        heat.addRaw(1.0)
        return removed
    }

    fun interfere(invId: Int, action: Interference, identity: Identity): InterferenceResult? {
        val inv = _investigations.firstOrNull { it.id == invId && (it.status == InvStatus.ACTIVE || it.status == InvStatus.ARREST_READY) } ?: return null
        val res = when (action) {
            is Interference.PlantDecoy -> InvestigationRules.applyDecoy(inv, action, ledger, heat, tick, rng, stealthSkill)
            Interference.DestroyData -> InvestigationRules.applyDestroy(inv, ledger, heat, tick, identity.id)
        }
        inv.skepticism = (inv.skepticism + 1).coerceAtMost(5)
        inv.recheck()
        syncArrest()
        log(if (res.success) 1 else 3, res.message)
        return res
    }

    /** Смена личности: старая «сгорает», новая не связана с прошлыми следами. */
    fun burnIdentity(old: Identity, newNick: String, newDevice: String): Identity {
        log(1, "Личность «${old.nick}» сожжена.")
        return Identity(id = "id-" + rng.nextInt(1000, 9999), nick = newNick, deviceId = newDevice)
    }

    /** Один ход времени: остывание Heat и шаг всех расследований. */
    fun advance(ticks: Int = 1) {
        repeat(ticks) {
            tick++
            heat.cool()
            val tier = heat.level.tier
            val pen = mistakes.totalPenalty()
            for (inv in _investigations) {
                val was = inv.status
                if (was == InvStatus.ACTIVE) {
                    val f = InvestigatorAI.chooseFocus(ledger, inv.targetId, tier)
                    if (f != inv.focus) {
                        inv.focus = f
                        if (f != null) log(2, "Следователи по ${inv.targetId} зацепились за: ${f.title}.")
                    }
                }
                val ev = InvestigatorAI.evidence(ledger, inv.targetId, tier, inv.focus)
                inv.tick(ev, tier, pen, caseBoost(inv.targetId) * caseRate)
                if (was == InvStatus.ACTIVE && inv.status == InvStatus.COLD) log(1, "Дело по ${inv.targetId} закрыто: улик мало.")
                if (was == InvStatus.ACTIVE && inv.status == InvStatus.ARREST_READY) log(4, "Ордер выписан! Следователи идут за вами.")
            }
            val had = arrestCountdown >= 0
            syncArrest()
            if (had) burnCountdown(1)
        }
    }

    fun dump(w: SaveWriter) {
        w.rec("core", tick, heat.value, priors, arrestCountdown, arrestTriggered, nextInvId)
        chain.hops.forEach { w.rec("hop", it.name, it.costPerUse, it.leakRisk) }
        ledger.all.forEach {
            w.rec("trace", it.id, it.type.name, it.targetId, it.identityId, it.strength, it.createdTick, it.planted)
        }
        mistakes.summary().forEach { w.rec("mistake", it.first.name, it.second) }
        _investigations.forEach {
            w.rec("inv", it.id, it.targetId, it.startedTick, it.deadlineTicks, it.progress, it.status.name, it.age,
                it.focus?.name ?: "", it.skepticism)
        }
        usedNicks.forEach { w.rec("nick", it) }
        usedDevices.forEach { w.rec("dev", it) }
    }

    fun load(r: SaveReader) {
        val c = r.first("core") ?: return
        tick = c.l(0)
        heat.set(c.d(1))
        priors = c.i(2)
        arrestCountdown = c.i(3)
        arrestTriggered = c.b(4)
        nextInvId = c.i(5)
        chain = VpnChain(r.all("hop").map { Hop(it.s(0), it.i(1), it.d(2)) })
        ledger.load(r.all("trace").map {
            Trace(it.i(0), TraceType.valueOf(it.s(1)), it.s(2), it.s(3), it.i(4), it.l(5), it.b(6))
        })
        mistakes.load(r.all("mistake").map { MistakeType.valueOf(it.s(0)) to it.i(1) })
        _investigations.clear()
        r.all("inv").forEach { v ->
            val inv = Investigation(v.i(0), v.s(1), v.l(2), v.i(3))
            inv.progress = v.d(4)
            inv.status = InvStatus.valueOf(v.s(5))
            inv.age = v.i(6)
            if (v.size > 8) {
                inv.focus = v.s(7).takeIf { it.isNotEmpty() }?.let { TraceType.valueOf(it) }
                inv.skepticism = v.i(8)
            }
            _investigations += inv
        }
        usedNicks.clear(); usedNicks += r.all("nick").map { it.s(0) }
        usedDevices.clear(); usedDevices += r.all("dev").map { it.s(0) }
        rng = Random(seed xor tick xor 0x2545F491L)
    }

    /** Конкуренты отвлекли следствие по цели (ограбили её раньше вас). */
    fun distract(targetId: String, amount: Double): Boolean {
        val inv = _investigations.firstOrNull { it.targetId == targetId && it.status == InvStatus.ACTIVE } ?: return false
        inv.progress = (inv.progress - amount).coerceAtLeast(0.0)
        return true
    }

    /** Донос или давление извне: следствие по самому свежему активному делу ускоряется, Heat растёт. */
    fun pressure(heatDelta: Double, progress: Double) {
        heat.addRaw(heatDelta)
        val inv = _investigations.lastOrNull { it.status == InvStatus.ACTIVE } ?: return
        inv.progress = (inv.progress + progress).coerceAtMost(99.0)
    }

    val arrestImminent: Boolean get() = _investigations.any { it.status == InvStatus.ARREST_READY }
}
