package com.ghostnet.game.economy

import com.ghostnet.game.save.SaveReader
import com.ghostnet.game.save.SaveWriter
import com.ghostnet.game.targets.Target
import kotlin.math.roundToInt
import kotlin.random.Random

/** Ветки древа навыков. Все эффекты — игровые числа, без привязки к реальным методам. */
enum class Branch(val key: String, val title: String, val hint: String) {
    NETWORKS("net", "Сети", "−7% к шансу утечки IP за уровень"),
    CRYPTO("crypto", "Криптография", "взлом легче, +3% к награде за уровень"),
    SOCIAL("social", "Соцсети", "+8% к репутации за уровень (диалоги — позже)"),
    STEALTH("stealth", "Скрытность", "−8% к приросту Heat, лучше чистка следов"),
    DDOS("ddos", "DDoS", "дешевле боты, +5% к награде за уровень")
}

enum class RepTier(val title: String, val from: Int) {
    NOOB("Новичок", 0),
    KNOWN("Знакомый", 50),
    PRO("Профи", 150),
    LEGEND("Легенда", 400);

    companion object { fun of(rep: Int): RepTier = values().last { rep >= it.from } }
}

enum class ItemKind(val title: String) {
    HARDWARE("Железо"), SOFTWARE("Софт"), SERVER("Серверы"), DOCS("Документы")
}

/** Товар андеграунд-магазина. consumable — расходуется; pack — сколько штук в пачке. */
data class ShopItem(
    val id: String,
    val title: String,
    val kind: ItemKind,
    val price: Int,
    val minRep: Int,
    val desc: String,
    val consumable: Boolean = false,
    val pack: Int = 1
)

object Catalog {
    val items: List<ShopItem> = listOf(
        ShopItem("rig", "Игровая станция", ItemKind.HARDWARE, 450, 0, "+10% к награде за взлом"),
        ShopItem("burner", "Одноразовые телефоны ×3", ItemKind.HARDWARE, 90, 0,
            "spoof бесплатен, пока есть заряды", consumable = true, pack = 3),
        ShopItem("wiper", "Чистильщик логов", ItemKind.SOFTWARE, 300, 0, "wipe стоит 10 ₲, чистка лучше"),
        ShopItem("vpnpro", "Приватный VPN-клиент", ItemKind.SOFTWARE, 500, 50, "−20% к шансу утечки IP"),
        ShopItem("masker", "Маскировщик поведения", ItemKind.SOFTWARE, 700, 120, "Heat растёт медленнее"),
        ShopItem("vps", "Арендованный сервер", ItemKind.SERVER, 600, 40, "лимит ботнета 800"),
        ShopItem("dc", "Стойка в дата-центре", ItemKind.SERVER, 1500, 200, "лимит ботнета 1500"),
        ShopItem("docs", "Фальшивые документы", ItemKind.DOCS, 60, 0,
            "id new без платы 100 ₲", consumable = true, pack = 1)
    )

    fun find(key: String): ShopItem? = items.firstOrNull { it.id == key.lowercase() }
}

data class ActionResult(val ok: Boolean, val message: String)

/**
 * Состояние прогрессии: репутация, очки навыков, уровни, купленное.
 * Деньги здесь не хранятся — ими управляет сессия терминала.
 */
class Economy {
    var rep: Int = 0
        private set
    var skillPoints: Int = 0
        private set
    private val levels = mutableMapOf<Branch, Int>()
    private val owned = mutableSetOf<String>()
    private val stock = mutableMapOf<String, Int>()

    val tier: RepTier get() = RepTier.of(rep)

    fun level(b: Branch): Int = levels[b] ?: 0
    fun has(id: String): Boolean = id in owned
    fun count(id: String): Int = stock[id] ?: 0

    fun ownedItems(): List<ShopItem> =
        Catalog.items.filter { it.id in owned || count(it.id) > 0 }

    fun dump(w: SaveWriter) {
        w.rec("eco", rep, skillPoints)
        levels.forEach { (b, n) -> w.rec("lvl", b.name, n) }
        owned.forEach { w.rec("own", it) }
        stock.forEach { (k, v) -> w.rec("stock", k, v) }
    }

    fun load(r: SaveReader) {
        val e = r.first("eco") ?: return
        rep = e.i(0)
        skillPoints = e.i(1)
        levels.clear(); r.all("lvl").forEach { levels[Branch.valueOf(it.s(0))] = it.i(1) }
        owned.clear(); r.all("own").forEach { owned += it.s(0) }
        stock.clear(); r.all("stock").forEach { stock[it.s(0)] = it.i(1) }
    }

    // ---------- репутация и очки ----------

    /** base>0 усиливается навыком «Соцсети»; base<0 просто снижает. Возвращает фактическое изменение. */
    fun addRep(base: Int): Int {
        val change = if (base > 0) (base * (1.0 + 0.08 * level(Branch.SOCIAL))).roundToInt().coerceAtLeast(1) else base
        val old = rep
        rep = (rep + change).coerceAtLeast(0)
        return rep - old
    }

    fun addSkillPoints(n: Int) { skillPoints += n.coerceAtLeast(0) }

    // ---------- навыки ----------

    fun learnCost(b: Branch): Int = level(b) + 1

    private fun repGate(nextLevel: Int): Int = when (nextLevel) { 4 -> 150; 5 -> 400; else -> 0 }

    fun learn(b: Branch): ActionResult {
        val lvl = level(b)
        if (lvl >= MAX_LEVEL) return ActionResult(false, "${b.title}: максимальный уровень.")
        val gate = repGate(lvl + 1)
        if (rep < gate) return ActionResult(false, "Для уровня ${lvl + 1} нужна репутация $gate (у вас $rep).")
        val cost = learnCost(b)
        if (skillPoints < cost) return ActionResult(false, "Нужно $cost оч. навыков (у вас $skillPoints).")
        skillPoints -= cost
        levels[b] = lvl + 1
        return ActionResult(true, "${b.title}: уровень ${lvl + 1}. ${b.hint}")
    }

    // ---------- магазин ----------

    /** Проверка покупки (без денег). null — можно. */
    fun buyError(item: ShopItem): String? = when {
        rep < item.minRep -> "«${item.title}» продают при репутации ${item.minRep}+ (у вас $rep)."
        !item.consumable && has(item.id) -> "«${item.title}» уже куплено."
        else -> null
    }

    fun grant(item: ShopItem) {
        if (item.consumable) stock[item.id] = count(item.id) + item.pack else owned += item.id
    }

    /** Списывает один заряд расходника. */
    fun use(id: String): Boolean {
        val n = count(id)
        if (n <= 0) return false
        stock[id] = n - 1
        return true
    }

    // ---------- эффекты, которые читают остальные модули ----------

    fun stealthSkill(): Int = (level(Branch.STEALTH) * 2 + if (has("masker")) 2 else 0).coerceAtMost(10)

    fun cleanSkill(): Int = (level(Branch.STEALTH) + if (has("wiper")) 1 else 0).coerceAtMost(10)

    fun leakFactor(): Double = (1.0 - 0.07 * level(Branch.NETWORKS)) * if (has("vpnpro")) 0.8 else 1.0

    /** Насколько снижается сложность взлома (мини-игры). */
    fun diffReduction(): Int = level(Branch.CRYPTO) / 2

    fun payoutMult(ddos: Boolean): Double =
        if (ddos) 1.0 + 0.05 * level(Branch.DDOS)
        else (1.0 + if (has("rig")) 0.10 else 0.0) * (1.0 + 0.03 * level(Branch.CRYPTO))

    fun wipeCost(): Int = if (has("wiper")) 10 else 25

    fun botCap(): Int = 500 + (if (has("vps")) 300 else 0) + (if (has("dc")) 700 else 0)

    fun botPrice(): Int = (6 * (1.0 - 0.08 * level(Branch.DDOS))).roundToInt().coerceAtLeast(2)

    companion object { const val MAX_LEVEL = 5 }
}

// ===================== заказы на форуме =====================

enum class ContractKind(val title: String) { HACK("Взлом"), DDOS("DDoS") }
enum class ContractStatus { OFFER, ACTIVE, DONE, FAILED }

class Contract(
    val id: Int,
    val client: String,
    val kind: ContractKind,
    val targetId: String,
    val targetName: String,
    val reward: Int,
    val repReward: Int,
    var deadline: Long,
    var status: ContractStatus = ContractStatus.OFFER
) {
    fun describe(): String =
        "№$id ${kind.title} → $targetName · +$reward ₲, +$repReward реп. · до т$deadline · $client"
}

/** Доска заказов вымышленного форума. Открытых предложений всегда до 3, в работе — до 2. */
class ContractBoard(private val seed: Long) {
    private var rng = Random(seed)
    private var nextId = 1
    private val list = mutableListOf<Contract>()
    private val clients = listOf("Лис", "Тень-9", "Мэри Нойз", "Старик Бит", "Анонимный фонд", "Кот в Сапогах")

    val all: List<Contract> get() = list.toList()
    val offers: List<Contract> get() = list.filter { it.status == ContractStatus.OFFER }
    val active: List<Contract> get() = list.filter { it.status == ContractStatus.ACTIVE }

    fun dump(w: SaveWriter) {
        w.rec("cboard", nextId)
        list.forEach {
            w.rec("contract", it.id, it.client, it.kind.name, it.targetId, it.targetName,
                it.reward, it.repReward, it.deadline, it.status.name)
        }
    }

    fun load(r: SaveReader) {
        val b = r.first("cboard") ?: return
        nextId = b.i(0)
        list.clear()
        r.all("contract").forEach {
            list += Contract(
                it.i(0), it.s(1), ContractKind.valueOf(it.s(2)), it.s(3), it.s(4),
                it.i(5), it.i(6), it.l(7), ContractStatus.valueOf(it.s(8))
            )
        }
        rng = Random(seed xor nextId.toLong())
    }

    /** Убирает просроченные предложения и добирает новые под текущую репутацию. */
    fun refresh(tick: Long, rep: Int, targets: List<Target>) {
        list.removeAll { it.status == ContractStatus.OFFER && it.deadline < tick }
        val maxDef = when { rep >= 150 -> 10; rep >= 50 -> 6; else -> 3 }
        val pool = targets.filter { it.defense <= maxDef }
        var attempts = 0
        while (offers.size < 3 && pool.isNotEmpty() && attempts < 60) {
            attempts++
            val t = pool[rng.nextInt(pool.size)]
            val kind = if (rng.nextBoolean()) ContractKind.HACK else ContractKind.DDOS
            val dup = list.any {
                (it.status == ContractStatus.OFFER || it.status == ContractStatus.ACTIVE) &&
                    it.targetId == t.id && it.kind == kind
            }
            if (dup) continue
            val reward = (t.payout * if (kind == ContractKind.HACK) 0.6 else 0.5).toInt()
            list += Contract(
                nextId++, clients[rng.nextInt(clients.size)], kind, t.id, t.name,
                reward, t.defense * 2 + 3, tick + 60
            )
        }
    }

    fun accept(id: Int, tick: Long): ActionResult {
        val c = list.firstOrNull { it.id == id && it.status == ContractStatus.OFFER }
            ?: return ActionResult(false, "Предложение №$id не найдено.")
        if (active.size >= 2) return ActionResult(false, "Одновременно можно вести не больше 2 заказов.")
        c.status = ContractStatus.ACTIVE
        c.deadline = tick + 50
        return ActionResult(true, "Заказ принят: ${c.describe()}")
    }

    /** Успешная атака закрывает подходящий активный заказ. */
    fun complete(kind: ContractKind, targetId: String): Contract? {
        val c = active.firstOrNull { it.kind == kind && it.targetId == targetId } ?: return null
        c.status = ContractStatus.DONE
        return c
    }

    /** Конкуренты перехватили предложения по цели. Возвращает перехваченные заказы. */
    fun poach(targetId: String): List<Contract> {
        val taken = offers.filter { it.targetId == targetId }
        taken.forEach { it.status = ContractStatus.FAILED }
        return taken
    }

    /** Помечает просроченные активные заказы проваленными. */
    fun expire(tick: Long): List<Contract> {
        val late = active.filter { it.deadline < tick }
        late.forEach { it.status = ContractStatus.FAILED }
        return late
    }
}
