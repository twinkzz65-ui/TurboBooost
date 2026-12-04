package com.ghostnet.game.core

import com.ghostnet.game.economy.*
import com.ghostnet.game.minigames.GameKind
import com.ghostnet.game.minigames.GameRequest
import com.ghostnet.game.minigames.MiniResult
import com.ghostnet.game.save.SaveReader
import com.ghostnet.game.save.SaveWriter
import com.ghostnet.game.targets.Target
import com.ghostnet.game.targets.TargetCategory
import com.ghostnet.game.targets.WorldTargets
import kotlin.random.Random

enum class LineKind { CMD, INFO, OK, WARN, ERR }
data class TermLine(val text: String, val kind: LineKind = LineKind.INFO)

/**
 * Игровой терминал. Все команды работают только внутри вымышленного мира:
 * это абстрактные броски и шкалы, а не реальные инструменты.
 */
class TerminalSession(val seed: Long = System.nanoTime(), startMoney: Int = 300) {
    val core = GameCore(seed)
    val targets: List<Target> = WorldTargets.all()
    val eco = Economy()
    val board = ContractBoard(seed xor 0xC0FFEEL)
    var identity = Identity("id-1", "anon", "dev-1")
        private set
    var money: Int = startMoney
        private set

    private var rng = Random(seed xor 0x5DEECE66DL)
    private val scanned = mutableSetOf<String>()
    private val probed = mutableSetOf<String>()
    /** ИИ защитников и конкурентов (этап 9). */
    val defenders = Defenders(targets)
    val rivals = Rivals(seed)
    private var disposableNext = false
    private var identityNo = 1
    var bots: Int = 0
        private set
    private var pending: GameRequest? = null
    private var active: GameRequest? = null
    var difficulty: Difficulty = Difficulty.REALISM
        private set
    var gameOver: Ending? = null
        private set
    var mode: GameMode = GameMode.CAREER
        private set
    private var storyChapter = 0

    private val hopCatalog = linkedMapOf(
        "cable" to Hop("Кабельный прокси", 3, 0.35),
        "relay" to Hop("Ретранслятор", 5, 0.25),
        "onion" to Hop("Луковица", 8, 0.15),
        "offshore" to Hop("Офшор-VPN", 12, 0.08)
    )
    init {
        applyEco()
        board.refresh(0L, 0, targets)
        core.caseBoost = { id -> 1.0 + defenders.monitoring(id) * 0.12 }
        applyDifficulty()
    }

    private fun applyDifficulty() {
        core.heatMult = when (difficulty) { Difficulty.CASUAL -> 0.7; Difficulty.REALISM -> 1.0; Difficulty.HARDCORE -> 1.25 }
        core.caseRate = when (difficulty) { Difficulty.CASUAL -> 0.75; Difficulty.REALISM -> 1.0; Difficulty.HARDCORE -> 1.2 }
    }

    private fun finish(e: Ending, out: MutableList<TermLine>) {
        gameOver = e
        out += TermLine(e.title, if (e.good) LineKind.OK else LineKind.ERR)
        out += TermLine(e.text, LineKind.INFO)
    }

    /** Глава сюжета по репутации; новые главы объявляются один раз (только в карьере). */
    private fun checkChapter(out: MutableList<TermLine>) {
        if (mode != GameMode.CAREER) return
        val idx = Story.chapterIndex(eco.rep)
        while (storyChapter < idx) {
            storyChapter++
            val c = Story.chapters[storyChapter]
            out += TermLine("📖 Глава $storyChapter: ${c.title}. ${c.text}", LineKind.OK)
        }
    }

    private fun retireCmd(out: MutableList<TermLine>) {
        if (mode != GameMode.CAREER) { out += TermLine("В песочнице нет концовок.", LineKind.ERR); return }
        val active = core.investigations.any { it.status == InvStatus.ACTIVE || it.status == InvStatus.ARREST_READY }
        val (e, why) = Story.retire(eco.rep, money, core.heat.value, active)
        if (e == null) out += TermLine(why, LineKind.ERR) else finish(e, out)
    }

    private fun fleeCmd(out: MutableList<TermLine>) {
        if (mode != GameMode.CAREER) { out += TermLine("В песочнице нет концовок.", LineKind.ERR); return }
        if (core.heat.value < Story.FLEE_MIN_HEAT && core.arrestCountdown < 0) {
            out += TermLine("Бежать рано: нужен Heat ${Story.FLEE_MIN_HEAT.toInt()}%+ или ордер.", LineKind.ERR); return
        }
        if (money < Story.FLEE_COST) { out += TermLine("Побег стоит ${Story.FLEE_COST} ₲.", LineKind.ERR); return }
        money -= Story.FLEE_COST
        finish(Ending.ABROAD, out)
    }

    /** Случайное событие, ждущее решения игрока (UI забирает через свойство). */
    var pendingEvent: RandomEvent? = null
        private set
    private var lastEventTick = -100L

    private val traceKeys = mapOf(
        "ip" to TraceType.IP, "log" to TraceType.LOG, "device" to TraceType.DEVICE,
        "pay" to TraceType.PAYMENT, "style" to TraceType.BEHAVIOR
    )

    fun banner(): List<TermLine> = listOf(
        TermLine("GHOSTNET терминал v1.0 — вымышленная сеть", LineKind.OK),
        TermLine("Введите help для списка команд.", LineKind.INFO),
        TermLine("Карьера: от новичка до легенды. Концовки: retire, flee или вербовка. mode sandbox — без сюжета.", LineKind.INFO)
    )

    fun execute(raw: String): List<TermLine> {
        val line = raw.trim()
        if (line.isEmpty()) return emptyList()
        val out = mutableListOf(TermLine("> $line", LineKind.CMD))
        val parts = line.split(Regex("\\s+"))
        val cmd = parts[0].lowercase()
        val args = parts.drop(1)
        when (cmd) {
            "help" -> help(out)
            "targets" -> targets.forEach {
                out += TermLine("${it.id} — ${it.name} [${it.category.title}]", LineKind.INFO)
            }
            "scan" -> {
                val t = target(args, out) ?: return out
                if (!attack(out, t, Noise.SILENT)) return out
                scanned += t.id
                out += TermLine("Скан ${t.name}: защита ${t.defense}/10, бюджет ${t.securityBudget} ₲/мес.", LineKind.OK)
                defenders.describe(t.id, core.tick).forEach { out += TermLine(it, LineKind.INFO) }
            }
            "probe" -> {
                val t = target(args, out) ?: return out
                if (!attack(out, t, Noise.LOW)) return out
                probed += t.id
                out += TermLine("Зондирование: слабое место — ${t.weakness}.", LineKind.OK)
                out += TermLine("Команда реагирования: ${t.responseTeam}.", LineKind.INFO)
            }
            "inject" -> inject(args, out)
            "phish" -> phish(args, out)
            "retire" -> retireCmd(out)
            "flee" -> fleeCmd(out)
            "mode" -> {
                val gm = GameMode.values().firstOrNull { it.key == args.firstOrNull()?.lowercase() }
                if (gm != null) {
                    if (core.tick > 0L) out += TermLine("Режим меняется только до первого действия.", LineKind.ERR)
                    else { mode = gm; out += TermLine("Режим: ${gm.title}" + if (gm == GameMode.SANDBOX) " — без сюжета и концовок." else ".", LineKind.OK) }
                    return out
                }
                val m = when (args.firstOrNull()?.lowercase()) {
                    "casual" -> Difficulty.CASUAL
                    "realism" -> Difficulty.REALISM
                    "hardcore" -> Difficulty.HARDCORE
                    else -> null
                }
                if (m == null) out += TermLine("Сложность: ${difficulty.title}, режим: ${mode.title}. mode casual|realism|hardcore|career|sandbox", LineKind.INFO)
                else if (core.tick > 0L) out += TermLine("Сложность меняется только до первого действия.", LineKind.ERR)
                else {
                    difficulty = m
                    applyDifficulty()
                    out += TermLine("Режим: ${m.title}" + if (m == Difficulty.HARDCORE) ". Арест = конец игры." else "", LineKind.OK)
                }
            }
            "botnet" -> botnet(args, out)
            "ddos" -> ddos(args, out)
            "spoof" -> {
                if (eco.count("burner") > 0) {
                    eco.use("burner")
                    out += TermLine("Использован одноразовый телефон (осталось ${eco.count("burner")}).", LineKind.INFO)
                } else {
                    if (money < 40) { out += TermLine("Нужно 40 ₲ на одноразовое устройство.", LineKind.ERR); return out }
                    money -= 40
                }
                disposableNext = true
                out += TermLine("Одноразовый отпечаток устройства готов (на следующее действие).", LineKind.OK)
            }
            "vpn" -> vpn(args, out)
            "wipe" -> wipe(args, out)
            "traces" -> {
                val t = target(args, out) ?: return out
                val list = core.ledger.forTarget(t.id)
                if (list.isEmpty()) out += TermLine("Следов на ${t.name} нет.", LineKind.OK)
                else {
                    TraceType.values().forEach { type ->
                        val n = list.count { it.type == type }
                        if (n > 0) out += TermLine("${type.title}: $n", LineKind.INFO)
                    }
                    out += TermLine("Вес улик: ${core.ledger.evidenceScore(t.id).toInt()}%", LineKind.WARN)
                }
            }
            "status" -> status(out)
            "wait" -> {
                val n = (args.firstOrNull()?.toIntOrNull() ?: 1).coerceIn(1, 30)
                val from = core.events.size
                core.advance(n)
                out += TermLine("Прошло тактов: $n.", LineKind.INFO)
                flush(out, from)
                econTick(out)
            }
            "decoy", "destroy" -> interfere(cmd, args, out)
            "id" -> newIdentity(args, out)
            "shop" -> shop(out)
            "buy" -> buy(args, out)
            "skills" -> skills(out)
            "learn" -> learn(args, out)
            "rep" -> rep(out)
            "contracts" -> contracts(args, out)
            "rivals" -> rivalsCmd(args, out)
            else -> out += TermLine("Неизвестная команда «$cmd». help — список.", LineKind.ERR)
        }
        return out
    }

    private fun help(out: MutableList<TermLine>) {
        listOf(
            "targets — список целей",
            "scan <цель> — тихая разведка",
            "probe <цель> — слабые места и защитники",
            "inject <цель> [code|fw|time|trace] — взлом мини-игрой (нужен scan)",
            "phish <цель> — социнженерия: тише взлома, меньше награда (нужен scan)",
            "botnet [buy N] — ботнет, ${eco.botPrice()} ₲ за бота",
            "ddos <цель> — DDoS (нужно 10+ ботов)",
            "spoof — одноразовое устройство",
            "vpn [add <cable|relay|onion|offshore>|clear]",
            "wipe <цель> <ip|log|device|pay|style> — чистка, ${eco.wipeCost()} ₲",
            "traces <цель> — что о вас известно",
            "decoy <№дела> — подставной след, 80 ₲",
            "destroy <№дела> — уничтожить данные, 60 ₲",
            "id new <ник> — новая личность, 100 ₲",
            "wait [N] — пропустить такты",
            "status — Heat, деньги, дела",
            "mode <casual|realism|hardcore|career|sandbox> — сложность и режим до первого действия",
            "retire — уйти на покой (карьера); flee — бежать за границу",
            "shop / buy <товар> — магазин андеграунда",
            "skills / learn <net|crypto|social|stealth|ddos> — древо навыков",
            "contracts [accept N] — заказы форума",
            "rep — репутация и очки навыков",
            "rivals [truce N|strike N] — конкурирующие группировки"
        ).forEach { out += TermLine(it, LineKind.INFO) }
    }

    private fun target(args: List<String>, out: MutableList<TermLine>): Target? {
        val key = args.firstOrNull()?.lowercase()
        if (key == null) { out += TermLine("Укажите цель. targets — список.", LineKind.ERR); return null }
        val t = targets.firstOrNull { it.id == key || it.name.lowercase().contains(key) }
        if (t == null) out += TermLine("Цель «$key» не найдена.", LineKind.ERR)
        return t
    }

    /** Общий путь любого действия на цели: оплата цепочки, следы, Heat, события. */
    private fun attack(out: MutableList<TermLine>, t: Target, noise: Noise): Boolean {
        val cost = core.chain.cost()
        if (money < cost) {
            out += TermLine("Не хватает ₲ на цепочку (нужно $cost).", LineKind.ERR)
            return false
        }
        money -= cost
        val from = core.events.size
        val dev = disposableNext
        disposableNext = false
        core.executeAttack(AttackProfile(t.id, noise, identity, disposableDevice = dev, monitoring = defenders.monitoring(t.id)))
        flush(out, from)
        econTick(out)
        return true
    }

    private fun kindFor(t: Target, forced: String?, used: Int): GameKind {
        when (forced?.lowercase()) {
            "code" -> return GameKind.CODE
            "fw" -> return GameKind.FIREWALL
            "time" -> return GameKind.TIMING
            "trace" -> return GameKind.TRACE
        }
        return when (t.category) {
            TargetCategory.GAME -> GameKind.CODE
            TargetCategory.SOCIAL -> GameKind.TIMING
            TargetCategory.BANK -> GameKind.FIREWALL
            TargetCategory.EXCHANGE -> GameKind.TRACE
            TargetCategory.CORP -> listOf(GameKind.FIREWALL, GameKind.TRACE, GameKind.CODE, GameKind.TIMING)[used % 4]
        }
    }

    private fun inject(args: List<String>, out: MutableList<TermLine>) {
        val t = target(args, out) ?: return
        if (t.id !in scanned) { out += TermLine("Сначала scan ${t.id}.", LineKind.ERR); return }
        val used = defenders.difficultyBonus(t.id, AttackMethod.HACK, core.tick)
        val kind = kindFor(t, args.getOrNull(1), defenders.state(t.id)?.count?.get(AttackMethod.HACK.ordinal) ?: 0)
        val noise = if (t.defense >= 6) Noise.LOUD else Noise.MEDIUM
        if (!attack(out, t, noise)) return
        val diff = (t.defense + used + (if (t.id in probed) -1 else 0) - eco.diffReduction()).coerceIn(1, 10)
        pending = GameRequest(kind, t, diff, rng.nextLong())
        out += TermLine("Запущен взлом: ${kind.title}. Открывается мини-игра…", LineKind.OK)
    }

    private fun phish(args: List<String>, out: MutableList<TermLine>) {
        val t = target(args, out) ?: return
        if (t.id !in scanned) { out += TermLine("Сначала scan ${t.id}.", LineKind.ERR); return }
        if (!attack(out, t, Noise.LOW)) return
        val used = defenders.difficultyBonus(t.id, AttackMethod.SOCIAL, core.tick)
        val diff = (t.defense + used + (if (t.id in probed) -1 else 0)).coerceIn(1, 10)
        pending = GameRequest(GameKind.SOCIAL, t, diff, rng.nextLong(), 0, eco.level(Branch.SOCIAL))
        out += TermLine("Выбран сотрудник ${t.name}. Начинается разговор…", LineKind.OK)
    }

    private fun botnet(args: List<String>, out: MutableList<TermLine>) {
        if (args.firstOrNull()?.lowercase() == "buy") {
            val n = args.getOrNull(1)?.toIntOrNull()
            if (n == null || n <= 0) { out += TermLine("Использование: botnet buy N", LineKind.ERR); return }
            val cap = eco.botCap()
            val price = eco.botPrice()
            val k = minOf(n, cap - bots)
            if (k <= 0) { out += TermLine("Ботнет полон ($cap). Нужен сервер в магазине.", LineKind.ERR); return }
            if (money < k * price) { out += TermLine("Нужно ${k * price} ₲.", LineKind.ERR); return }
            money -= k * price
            bots += k
            out += TermLine("Арендовано ботов: $k (−${k * price} ₲).", LineKind.OK)
        }
        out += TermLine("Ботнет: $bots ботов.", LineKind.INFO)
    }

    private fun ddos(args: List<String>, out: MutableList<TermLine>) {
        val t = target(args, out) ?: return
        if (bots < 10) { out += TermLine("Нужно минимум 10 ботов. botnet buy N", LineKind.ERR); return }
        if (!attack(out, t, if (t.defense >= 7) Noise.DEAFENING else Noise.LOUD)) return
        val used = defenders.difficultyBonus(t.id, AttackMethod.DDOS, core.tick)
        val diff = (t.defense + used).coerceIn(1, 10)
        pending = GameRequest(GameKind.DDOS, t, diff, rng.nextLong(), bots)
        out += TermLine("Ботнет в бою: $bots ботов. Открывается панель атаки…", LineKind.WARN)
    }

    /** Мини-игра, ожидающая запуска в UI (забирается один раз). */
    fun takePendingGame(): GameRequest? {
        val g = pending
        pending = null
        if (g != null) active = g
        return g
    }

    /** Итог мини-игры: деньги, Heat, адаптация защитников. */
    fun resolveGame(res: MiniResult): List<TermLine> {
        val g = active ?: return emptyList()
        active = null
        val out = mutableListOf<TermLine>()
        val t = g.target
        val q = res.quality.coerceIn(0.0, 1.0)
        val method = when (g.kind) {
            GameKind.DDOS -> AttackMethod.DDOS
            GameKind.SOCIAL -> AttackMethod.SOCIAL
            else -> AttackMethod.HACK
        }
        val lootMult = defenders.payoutMult(t.id, core.tick)
        if (g.kind == GameKind.DDOS) {
            bots = res.botsLeft
            if (res.success) {
                val pay = (t.payout * 0.8 * (0.7 + 0.5 * q) * eco.payoutMult(true) * lootMult).toInt()
                money += pay
                out += TermLine("DDoS удался: ${t.name} лежит. +$pay ₲", LineKind.OK)
                reward(out, t, ContractKind.DDOS)
            } else {
                core.heat.addRaw(3.0)
                out += TermLine("Цель устояла. Ботнет понёс потери.", LineKind.WARN)
            }
            out += TermLine("Ботов осталось: $bots", LineKind.INFO)
        } else {
            val social = g.kind == GameKind.SOCIAL
            if (res.success) {
                val pay = (t.payout * (0.7 + 0.5 * q) * eco.payoutMult(false) * (if (social) 0.7 else 1.0) * lootMult).toInt()
                money += pay
                core.heat.addRaw(-q * 3.0)
                out += TermLine(
                    (if (social) "Собеседник сдался" else "Взлом удался") + " (${g.kind.title}): +$pay ₲", LineKind.OK
                )
                reward(out, t, ContractKind.HACK)
            } else {
                val h = if (social) 2.0 else 5.0
                core.heat.addRaw(h)
                out += TermLine(
                    (if (social) "Вас раскусили. Сотрудник сообщил в безопасность" else "Взлом провален. Тревога") +
                        " (+${h.toInt()} Heat).", LineKind.WARN
                )
            }
        }
        if (lootMult < 1.0 && res.success) out += TermLine("Конкуренты уже обчистили цель: выплата ниже обычной.", LineKind.INFO)
        // защитники делают выводы и перестраиваются
        defenders.observe(t.id, method, res.success, core.tick).forEach { out += TermLine("⛨ $it", LineKind.WARN) }
        if (res.success) {
            if (probed.remove(t.id)) {
                out += TermLine("${t.name} закрывает найденную брешь: слабые места надо искать заново (probe).", LineKind.INFO)
            }
            rivals.provoke(t.id, core.tick).forEach {
                out += TermLine("«${it.name}» метили на ${t.name} и злы на вас (обида ${it.grudge}).", LineKind.WARN)
            }
        }
        return out
    }

    private fun vpn(args: List<String>, out: MutableList<TermLine>) {
        when (args.firstOrNull()?.lowercase()) {
            "add" -> {
                val hop = hopCatalog[args.getOrNull(1)?.lowercase()]
                if (hop == null) { out += TermLine("Звенья: ${hopCatalog.keys.joinToString()}", LineKind.ERR); return }
                if (core.chain.hops.size >= 5) { out += TermLine("Максимум 5 звеньев.", LineKind.ERR); return }
                core.chain = VpnChain(core.chain.hops + hop)
                out += TermLine("Добавлено: ${hop.name}.", LineKind.OK)
            }
            "clear" -> { core.chain = VpnChain(); out += TermLine("Цепочка сброшена.", LineKind.INFO) }
            else -> {
                hopCatalog.forEach { (k, h) ->
                    out += TermLine("$k — ${h.name}: ${h.costPerUse} ₲, утечка ${(h.leakRisk * 100).toInt()}%", LineKind.INFO)
                }
            }
        }
        val c = core.chain
        out += TermLine(
            "Цепочка: ${c.hops.size} зв., ${c.cost()} ₲/действие, шанс утечки IP ${(c.leakProbability() * 100).toInt()}%",
            if (c.hops.isEmpty()) LineKind.WARN else LineKind.OK
        )
    }

    private fun wipe(args: List<String>, out: MutableList<TermLine>) {
        val t = target(args, out) ?: return
        val type = traceKeys[args.getOrNull(1)?.lowercase()]
        if (type == null) { out += TermLine("Тип следа: ${traceKeys.keys.joinToString()}", LineKind.ERR); return }
        val price = eco.wipeCost()
        if (money < price) { out += TermLine("Нужно $price ₲.", LineKind.ERR); return }
        money -= price
        val from = core.events.size
        val n = core.wipeTraces(t.id, type)
        out += TermLine("Стёрто следов (${type.title}): $n.", if (n > 0) LineKind.OK else LineKind.WARN)
        flush(out, from)
    }

    private fun interfere(cmd: String, args: List<String>, out: MutableList<TermLine>) {
        val id = args.firstOrNull()?.toIntOrNull()
        if (id == null) { out += TermLine("Укажите № дела (status).", LineKind.ERR); return }
        val cost = if (cmd == "decoy") 80 else 60
        if (money < cost) { out += TermLine("Нужно $cost ₲.", LineKind.ERR); return }
        val action = if (cmd == "decoy")
            Interference.PlantDecoy(Identity("id-scapegoat", "scapegoat", "dev-x"))
        else Interference.DestroyData
        val from = core.events.size
        val res = core.interfere(id, action, identity)
        if (res == null) { out += TermLine("Дело №$id не найдено или уже закрыто.", LineKind.ERR); return }
        money -= cost
        flush(out, from)
    }

    private fun newIdentity(args: List<String>, out: MutableList<TermLine>) {
        if (args.firstOrNull() != "new") { out += TermLine("Использование: id new <ник>", LineKind.ERR); return }
        val nick = args.getOrNull(1)
        if (nick == null) { out += TermLine("Укажите новый ник.", LineKind.ERR); return }
        if (eco.count("docs") > 0) {
            eco.use("docs")
            out += TermLine("Фальшивые документы использованы (осталось ${eco.count("docs")}).", LineKind.INFO)
        } else {
            if (money < 100) { out += TermLine("Нужно 100 ₲ или фальшивые документы.", LineKind.ERR); return }
            money -= 100
        }
        identityNo++
        identity = core.burnIdentity(identity, nick, "dev-$identityNo")
        out += TermLine("Новая личность: $nick. Старые следы не связаны с ней.", LineKind.OK)
    }

    // ===================== экономика (этап 6) =====================

    /** Переносит эффекты навыков и покупок в ядро риска. */
    private fun applyEco() {
        core.stealthSkill = eco.stealthSkill()
        core.cleanSkill = eco.cleanSkill()
        core.leakFactor = eco.leakFactor()
    }

    /** Очки навыков и репутация за успешную атаку + закрытие заказа форума. */
    private fun reward(out: MutableList<TermLine>, t: Target, kind: ContractKind) {
        val sp = 1 + if (t.defense >= 6) 1 else 0
        eco.addSkillPoints(sp)
        val gained = eco.addRep(t.defense * 3)
        out += TermLine("+$gained реп., +$sp оч. навыков.", LineKind.INFO)
        val c = board.complete(kind, t.id)
        if (c != null) {
            money += c.reward
            val bonus = eco.addRep(c.repReward)
            eco.addSkillPoints(1)
            out += TermLine("Заказ №${c.id} выполнен (${c.client}): +${c.reward} ₲, +$bonus реп.", LineKind.OK)
        }
        board.refresh(core.tick, eco.rep, targets)
    }

    /** Время идёт: просрочка заказов, новые предложения. */
    private fun econTick(out: MutableList<TermLine>) {
        board.expire(core.tick).forEach {
            val lost = -eco.addRep(-8)
            out += TermLine("Заказ №${it.id} провален: срок вышел. −$lost реп.", LineKind.WARN)
        }
        board.refresh(core.tick, eco.rep, targets)
        defenders.decay(core.tick).forEach { out += TermLine("⛨ $it", LineKind.INFO) }
        checkChapter(out)
        runRivals(out)
        maybeEvent(out)
    }

    /** Ход конкурентов: налёты на цели, перехват заказов, доносы. */
    private fun runRivals(out: MutableList<TermLine>) {
        for (m in rivals.step(core.tick, targets, defenders)) {
            when (m.kind) {
                MoveKind.HEIST -> {
                    out += TermLine("☠ ${m.text}", LineKind.WARN)
                    val tid = m.targetId ?: continue
                    board.poach(tid).forEach {
                        out += TermLine("Заказ №${it.id} (${it.targetName}) перехвачен конкурентами.", LineKind.WARN)
                    }
                    if (core.distract(tid, 3.0)) out += TermLine("Следователи отвлеклись на налёт конкурентов.", LineKind.OK)
                }
                MoveKind.FAILED_HEIST -> out += TermLine("☠ ${m.text}", LineKind.INFO)
                MoveKind.TIP_OFF -> {
                    core.pressure(5.0, 6.0)
                    out += TermLine("☠ ${m.text} (+5 Heat)", LineKind.ERR)
                }
            }
        }
    }

    private fun rivalsCmd(args: List<String>, out: MutableList<TermLine>) {
        val sub = args.firstOrNull()?.lowercase()
        if (sub == "truce" || sub == "strike") {
            val r = args.getOrNull(1)?.let { rivals.find(it) }
            if (r == null) { out += TermLine("Укажите группировку: rivals $sub <1-${rivals.list.size}>", LineKind.ERR); return }
            val price = if (sub == "truce") 150 + 30 * r.strength else 200
            if (money < price) { out += TermLine("Нужно $price ₲.", LineKind.ERR); return }
            money -= price
            if (sub == "truce") {
                r.grudge = 0
                r.truceUntil = core.tick + 60
                out += TermLine("Перемирие с «${r.name}» на 60 тактов (−$price ₲).", LineKind.OK)
            } else {
                r.strength = (r.strength - 1).coerceAtLeast(1)
                r.bustedUntil = core.tick + 20
                r.grudge = (r.grudge + 2).coerceAtMost(5)
                core.heat.addRaw(4.0)
                out += TermLine("Удар по «${r.name}»: сила ${r.strength}, группа залегла (−$price ₲, +4 Heat). Они это запомнят.", LineKind.WARN)
            }
            return
        }
        out += TermLine("— Конкуренты —", LineKind.OK)
        rivals.list.forEachIndexed { i, r ->
            val goal = targets.firstOrNull { it.id == r.goal }?.name ?: "—"
            out += TermLine("${i + 1}. ${r.name}: сила ${r.strength}/10, обида ${r.grudge}/5, ${rivals.status(r, core.tick)}", LineKind.INFO)
            out += TermLine("   интересы: ${r.focus.joinToString { it.title }}; цель: $goal", LineKind.INFO)
        }
        out += TermLine("rivals truce N — перемирие; rivals strike N — ослабить (+Heat).", LineKind.INFO)
    }

    private fun maybeEvent(out: MutableList<TermLine>) {
        if (pendingEvent != null || core.arrestTriggered || gameOver != null) return
        if (core.tick - lastEventTick < 10) return
        if (rng.nextDouble() >= 0.18) return
        val traced = core.ledger.all.map { it.targetId }.distinct()
            .mapNotNull { id -> targets.firstOrNull { it.id == id }?.let { id to it.name } }
        val active = board.active.firstOrNull()?.let { it.id to it.targetName }
        val ev = EventDirector.roll(rng, EventContext(
            traced, active, core.heat.value,
            agencyOffer = mode == GameMode.CAREER && eco.rep >= Story.AGENCY_REP && core.heat.value >= Story.AGENCY_HEAT
        )) ?: return
        pendingEvent = ev
        lastEventTick = core.tick
        out += TermLine("✉ Событие: ${ev.title}. Требуется решение.", LineKind.WARN)
    }

    /** Применяет выбор игрока к ожидающему событию. */
    fun resolveEvent(choice: Int): List<TermLine> {
        val ev = pendingEvent ?: return emptyList()
        val c = ev.choices.getOrNull(choice) ?: return emptyList()
        val out = mutableListOf<TermLine>()
        if (c.cost > 0 && money < c.cost) {
            out += TermLine("Не хватает ${c.cost} ₲ на «${c.label}».", LineKind.ERR)
            return out
        }
        money -= c.cost
        pendingEvent = null
        val tid = ev.targetId
        when (ev.kind) {
            EventKind.TRAITOR -> if (choice == 0) {
                out += TermLine("Сообщник получил деньги и замолчал.", LineKind.OK)
            } else if (tid != null) {
                core.ledger.add(TraceType.DEVICE, tid, identity.id, 55, core.tick)
                core.ledger.add(TraceType.IP, tid, identity.id, 45, core.tick)
                core.heat.addRaw(8.0)
                out += TermLine("Сообщник заговорил: новые улики и +8 Heat.", LineKind.ERR)
            }
            EventKind.LEAK -> if (choice == 0) {
                out += TermLine("Данные выкуплены и удалены.", LineKind.OK)
            } else if (tid != null) {
                core.ledger.add(TraceType.PAYMENT, tid, identity.id, 60, core.tick)
                core.heat.addRaw(4.0)
                out += TermLine("Платёжный след всплыл в сети. +4 Heat.", LineKind.WARN)
            }
            EventKind.RIVAL -> if (choice == 0) {
                val r = eco.addRep(2)
                out += TermLine("Ставка перебита, заказ за вами. +$r реп.", LineKind.OK)
            } else {
                board.all.firstOrNull { it.id == ev.contractId && it.status == ContractStatus.ACTIVE }
                    ?.status = ContractStatus.FAILED
                val lost = -eco.addRep(-3)
                out += TermLine("Заказ уведён конкурентами. −$lost реп.", LineKind.WARN)
            }
            EventKind.JOURNALIST -> if (choice == 0) {
                money += 300
                core.heat.addRaw(15.0)
                val r = eco.addRep(10)
                out += TermLine("Интервью вышло: +300 ₲, +$r реп., но +15 Heat.", LineKind.WARN)
            } else {
                val r = eco.addRep(3)
                out += TermLine("Вы отказались. В андеграунде уважают осторожность: +$r реп.", LineKind.OK)
            }
            EventKind.WINDFALL -> {
                money += 120
                out += TermLine("+120 ₲ от щедрого заказчика.", LineKind.OK)
            }
            EventKind.AGENCY -> if (choice == 0) {
                finish(Ending.RECRUITED, out)
            } else {
                val r = eco.addRep(5)
                core.heat.addRaw(8.0)
                out += TermLine("Вы отказались. Ведомство не забывает: +8 Heat, +$r реп.", LineKind.WARN)
            }
            EventKind.RAID -> if (choice == 0) {
                core.advance(3)
                core.heat.addRaw(-6.0)
                out += TermLine("Вы залегли на дно: −6 Heat, прошло 3 такта.", LineKind.OK)
            } else {
                val r = eco.addRep(5)
                core.heat.addRaw(6.0)
                out += TermLine("Вы продолжили работать: +$r реп., +6 Heat.", LineKind.WARN)
            }
        }
        return out
    }

    private fun shop(out: MutableList<TermLine>) {
        out += TermLine("— Магазин андеграунда (репутация ${eco.rep}) —", LineKind.OK)
        Catalog.items.forEach {
            val lock = if (eco.rep < it.minRep) " [реп ${it.minRep}+]" else ""
            val own = when {
                !it.consumable && eco.has(it.id) -> " ✓"
                it.consumable && eco.count(it.id) > 0 -> " (есть ${eco.count(it.id)})"
                else -> ""
            }
            out += TermLine("${it.id} — ${it.title}: ${it.price} ₲$lock$own", LineKind.INFO)
            out += TermLine("   ${it.desc}", LineKind.INFO)
        }
        out += TermLine("Купить: buy <id>", LineKind.INFO)
    }

    private fun buy(args: List<String>, out: MutableList<TermLine>) {
        val key = args.firstOrNull()
        if (key == null) { out += TermLine("Использование: buy <id>. shop — список.", LineKind.ERR); return }
        val item = Catalog.find(key)
        if (item == null) { out += TermLine("Товар «$key» не найден.", LineKind.ERR); return }
        val err = eco.buyError(item)
        if (err != null) { out += TermLine(err, LineKind.ERR); return }
        if (money < item.price) { out += TermLine("Не хватает ₲: нужно ${item.price}.", LineKind.ERR); return }
        money -= item.price
        eco.grant(item)
        applyEco()
        out += TermLine("Куплено: ${item.title} (−${item.price} ₲).", LineKind.OK)
    }

    private fun skills(out: MutableList<TermLine>) {
        out += TermLine("— Древо навыков (очков: ${eco.skillPoints}) —", LineKind.OK)
        Branch.values().forEach {
            val l = eco.level(it)
            val cost = if (l >= Economy.MAX_LEVEL) "макс." else "след. уровень: ${eco.learnCost(it)} оч."
            out += TermLine("${it.key} — ${it.title} $l/${Economy.MAX_LEVEL} ($cost)", LineKind.INFO)
            out += TermLine("   ${it.hint}", LineKind.INFO)
        }
        out += TermLine("Изучить: learn <ветка>. Уровни 4 и 5 требуют репутации 150 и 400.", LineKind.INFO)
    }

    private fun learn(args: List<String>, out: MutableList<TermLine>) {
        val key = args.firstOrNull()?.lowercase()
        val b = Branch.values().firstOrNull { it.key == key }
        if (b == null) { out += TermLine("Ветки: ${Branch.values().joinToString { it.key }}", LineKind.ERR); return }
        val r = eco.learn(b)
        if (r.ok) applyEco()
        out += TermLine(r.message, if (r.ok) LineKind.OK else LineKind.ERR)
    }

    private fun rep(out: MutableList<TermLine>) {
        out += TermLine("Репутация: ${eco.rep} — ${eco.tier.title}", LineKind.OK)
        if (mode == GameMode.CAREER) out += TermLine("Глава $storyChapter: ${Story.chapters[storyChapter].title}", LineKind.INFO)
        out += TermLine("Очки навыков: ${eco.skillPoints}", LineKind.INFO)
    }

    private fun contracts(args: List<String>, out: MutableList<TermLine>) {
        if (args.firstOrNull()?.lowercase() == "accept") {
            val id = args.getOrNull(1)?.toIntOrNull()
            if (id == null) { out += TermLine("Использование: contracts accept N", LineKind.ERR); return }
            val r = board.accept(id, core.tick)
            out += TermLine(r.message, if (r.ok) LineKind.OK else LineKind.ERR)
            return
        }
        board.refresh(core.tick, eco.rep, targets)
        out += TermLine("— Форум: заказы —", LineKind.OK)
        val act = board.active
        if (act.isEmpty()) out += TermLine("В работе: ничего.", LineKind.INFO)
        act.forEach { out += TermLine("В РАБОТЕ ${it.describe()}", LineKind.WARN) }
        val off = board.offers
        if (off.isEmpty()) out += TermLine("Новых предложений нет.", LineKind.INFO)
        off.forEach { out += TermLine(it.describe(), LineKind.INFO) }
        out += TermLine("Принять: contracts accept N. Нужен scan цели, затем inject/ddos.", LineKind.INFO)
    }

    private fun status(out: MutableList<TermLine>) {
        out += TermLine("Heat: ${core.heat.value.toInt()}% (${core.heat.level.title})", LineKind.WARN)
        out += TermLine("Деньги: $money ₲   Личность: ${identity.nick}   Сложность: ${difficulty.title} · ${mode.title}", LineKind.INFO)
        out += TermLine("Репутация: ${eco.rep} (${eco.tier.title})   Очки навыков: ${eco.skillPoints}", LineKind.INFO)
        if (pendingEvent != null) out += TermLine("✉ Событие ждёт решения: ${pendingEvent?.title}", LineKind.WARN)
        if (core.priors > 0) out += TermLine("Судимостей: ${core.priors}", LineKind.WARN)
        if (core.arrestCountdown >= 0) out += TermLine("⚠ До задержания тактов: ${core.arrestCountdown}", LineKind.ERR)
        val m = core.mistakes.summary()
        if (m.isNotEmpty()) out += TermLine("Ошибки: " + m.joinToString { "${it.first.title} ×${it.second}" }, LineKind.WARN)
        val active = core.investigations.filter { it.status == InvStatus.ACTIVE || it.status == InvStatus.ARREST_READY }
        if (active.isEmpty()) out += TermLine("Активных расследований нет.", LineKind.OK)
        active.forEach {
            out += TermLine(
                "Дело №${it.id} (${it.targetId}): ${it.stage.title}, ${it.progress.toInt()}%" +
                    (it.focus?.let { f -> ", следят за: ${f.title}" } ?: ""),
                if (it.status == InvStatus.ARREST_READY) LineKind.ERR else LineKind.WARN
            )
        }
    }

    private fun flush(out: MutableList<TermLine>, from: Int) {
        core.events.drop(from).forEach {
            val kind = when (it.severity) { 4 -> LineKind.ERR; 2, 3 -> LineKind.WARN; else -> LineKind.INFO }
            out += TermLine("[т${it.tick}] ${it.text}", kind)
        }
    }

    private fun severityOf(t: Target): Int = when (t.category) {
        TargetCategory.GAME -> 1
        TargetCategory.SOCIAL -> 2
        TargetCategory.BANK -> 4
        TargetCategory.EXCHANGE -> 5
        TargetCategory.CORP -> 6
    }

    /** Задержание: строит дело из текущих следов и ошибок. */
    fun beginJustice(): JusticeCase? {
        if (!core.arrestTriggered || gameOver != null) return null
        val inv = core.investigations.firstOrNull { it.status == InvStatus.ARREST_READY } ?: return null
        val t = targets.firstOrNull { it.id == inv.targetId } ?: return null
        val traces = core.ledger.forTarget(t.id).filter { !it.planted }
        val file = CaseFile(
            t.id, t.name, severityOf(t), core.ledger.evidenceScore(t.id), core.mistakes.totalPenalty(),
            traces.any { it.type == TraceType.DEVICE }, traces.any { it.type == TraceType.PAYMENT },
            money, difficulty, core.priors
        )
        return JusticeCase(rng.nextLong(), file)
    }

    /** Применяет исход суда к миру игры. */
    fun applyJustice(o: JusticeOutcome): List<TermLine> {
        val out = mutableListOf<TermLine>()
        money = (money - o.moneySpent).coerceAtLeast(0)
        core.closeCase(o.targetId)
        if (o.kind != OutcomeKind.ACQUITTED) {
            val seized = (money * o.seizedFraction).toInt()
            money -= seized
            bots = 0
            out += TermLine("Изъято: $seized ₲ и весь ботнет.", LineKind.WARN)
        }
        when (o.kind) {
            OutcomeKind.ACQUITTED -> { core.heat.set(15.0); out += TermLine(o.text, LineKind.OK) }
            OutcomeKind.RELEASED, OutcomeKind.PAROLED -> {
                core.priors++
                core.heat.set(5.0 + core.priors * 5.0)
                out += TermLine(o.text, LineKind.OK)
                out += TermLine("Судимостей: ${core.priors}. За вами присматривают.", LineKind.WARN)
            }
            OutcomeKind.ESCAPED -> {
                core.priors++
                core.heat.set(90.0)
                identityNo++
                identity = core.burnIdentity(identity, "беглец$identityNo", "dev-$identityNo")
                out += TermLine(o.text, LineKind.WARN)
                out += TermLine("Старая личность сожжена. Heat 90% — вы в розыске.", LineKind.ERR)
            }
            OutcomeKind.GAME_OVER -> {
                gameOver = Ending.ARREST
                out += TermLine(o.text, LineKind.ERR)
            }
        }
        return out
    }

    val arrestTriggered: Boolean get() = core.arrestTriggered

    /** Снимок для экрана «Карта сети» (этап 9). */
    fun networkMap(): NetworkMap {
        val now = core.tick
        val nodes = targets.map { t ->
            val inv = core.investigations.firstOrNull {
                it.targetId == t.id && (it.status == InvStatus.ACTIVE || it.status == InvStatus.ARREST_READY)
            }
            val known = t.id in scanned
            MapNode(
                t.id, t.name, t.category.title, t.defense,
                (t.defense + defenders.alertBonus(t.id, now)).coerceAtMost(10),
                defenders.state(t.id)?.budgetLeft ?: 0, t.securityBudget,
                if (known) Counter.values().filter { defenders.level(t.id, it) > 0 }
                    .map { "${it.title} ${defenders.level(t.id, it)}" } else emptyList(),
                defenders.alertBonus(t.id, now) > 0,
                defenders.isLooted(t.id, now),
                core.ledger.evidenceScore(t.id).toInt(),
                inv?.let { "дело №${it.id}: ${it.stage.title}, ${it.progress.toInt()}%" +
                    (it.focus?.let { f -> " · цепляются за: ${f.title}" } ?: "") },
                known
            )
        }
        val views = rivals.list.map { r ->
            RivalView(r.name, r.strength, r.grudge, rivals.status(r, now),
                targets.firstOrNull { it.id == r.goal }?.name ?: "—")
        }
        return NetworkMap(nodes, views, now)
    }

    // ===================== сохранение (этап 8) =====================

    fun dump(w: SaveWriter) {
        w.rec("meta", 1, seed, money, identity.id, identity.nick, identity.deviceId, identityNo, bots,
            difficulty.name, disposableNext, lastEventTick, gameOver?.name ?: "")
        scanned.forEach { w.rec("scanned", it) }
        probed.forEach { w.rec("probed", it) }
        w.rec("story", mode.name, storyChapter)
        core.dump(w)
        defenders.dump(w)
        rivals.dump(w)
        eco.dump(w)
        board.dump(w)
        pendingEvent?.let { ev ->
            w.rec("event", ev.kind.name, ev.title, ev.text, ev.targetId ?: "", ev.contractId ?: "")
            ev.choices.forEach { w.rec("echoice", it.label, it.cost) }
        }
    }

    /** Восстанавливает состояние из сохранения. false — запись неполная. */
    fun load(r: SaveReader): Boolean {
        val m = r.first("meta") ?: return false
        money = m.i(2)
        identity = Identity(m.s(3), m.s(4), m.s(5))
        identityNo = m.i(6)
        bots = m.i(7)
        difficulty = Difficulty.valueOf(m.s(8))
        disposableNext = m.b(9)
        lastEventTick = m.l(10)
        gameOver = m.s(11).takeIf { it.isNotEmpty() }?.let { Ending.valueOf(it) }
        scanned.clear(); r.all("scanned").forEach { scanned += it.s(0) }
        probed.clear(); r.all("probed").forEach { probed += it.s(0) }
        mode = r.first("story")?.let { GameMode.valueOf(it.s(0)) } ?: GameMode.CAREER
        applyDifficulty()
        core.load(r)
        defenders.load(r)
        rivals.load(r, core.tick)
        eco.load(r)
        board.load(r)
        applyEco()
        storyChapter = r.first("story")?.i(1) ?: Story.chapterIndex(eco.rep)
        rng = Random(seed xor core.tick xor 0x9E3779B9L)
        pending = null
        active = null
        pendingEvent = r.first("event")?.let { e ->
            RandomEvent(
                EventKind.valueOf(e.s(0)), e.s(1), e.s(2),
                r.all("echoice").map { EventChoice(it.s(0), it.i(1)) },
                e.s(3).takeIf { it.isNotEmpty() },
                e.s(4).toIntOrNull()
            )
        }
        return true
    }

    val heat: Double get() = core.heat.value
    val heatTitle: String get() = core.heat.level.title
    val arrestImminent: Boolean get() = core.arrestImminent
}
