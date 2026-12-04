package com.ghostnet.game.core

import kotlin.random.Random

enum class EventKind { TRAITOR, RIVAL, JOURNALIST, LEAK, WINDFALL, RAID, AGENCY }

/** Вариант ответа на событие. cost — плата в ₲ (0 — бесплатно). */
data class EventChoice(val label: String, val cost: Int = 0)

/** Случайное событие с выбором. targetId — цель, к которой оно относится (если есть). */
class RandomEvent(
    val kind: EventKind,
    val title: String,
    val text: String,
    val choices: List<EventChoice>,
    val targetId: String? = null,
    val contractId: Int? = null
)

/** Контекст, по которому выбираются уместные события. */
data class EventContext(
    val tracedTargets: List<Pair<String, String>>,   // id → название цели, где остались следы
    val activeContract: Pair<Int, String>?,          // № и название цели активного заказа
    val heat: Double,
    val agencyOffer: Boolean = false
)

object EventDirector {
    /** Выбирает событие, которое имеет смысл в текущем состоянии игры. */
    fun roll(rng: Random, ctx: EventContext): RandomEvent? {
        val pool = mutableListOf(EventKind.JOURNALIST, EventKind.WINDFALL, EventKind.RAID)
        if (ctx.tracedTargets.isNotEmpty()) { pool += EventKind.TRAITOR; pool += EventKind.LEAK }
        if (ctx.activeContract != null) pool += EventKind.RIVAL
        if (ctx.agencyOffer) { pool += EventKind.AGENCY; pool += EventKind.AGENCY }
        val kind = pool[rng.nextInt(pool.size)]
        val traced = if (ctx.tracedTargets.isEmpty()) null else ctx.tracedTargets[rng.nextInt(ctx.tracedTargets.size)]
        return when (kind) {
            EventKind.TRAITOR -> RandomEvent(
                kind, "Предатель",
                "Сообщник по делу «${traced!!.second}» нервничает и намекает, что может поговорить со следователями.",
                listOf(EventChoice("Заплатить за молчание", 200), EventChoice("Проигнорировать")),
                traced.first
            )
            EventKind.LEAK -> RandomEvent(
                kind, "Утечка от сообщника",
                "Кто-то из своих выложил фрагмент ваших платёжных данных по цели «${traced!!.second}».",
                listOf(EventChoice("Выкупить и удалить данные", 120), EventChoice("Не реагировать")),
                traced.first
            )
            EventKind.RIVAL -> RandomEvent(
                kind, "Конкуренты",
                "Конкурирующая группировка «Серые Лисы» метит на ваш заказ по «${ctx.activeContract!!.second}».",
                listOf(EventChoice("Перебить ставку", 150), EventChoice("Уступить заказ")),
                null, ctx.activeContract.first
            )
            EventKind.JOURNALIST -> RandomEvent(
                kind, "Сделка с журналистом",
                "Журналист из «Вечернего Вестника» предлагает деньги за эксклюзив о вашей группе.",
                listOf(EventChoice("Дать интервью"), EventChoice("Отказать"))
            )
            EventKind.WINDFALL -> RandomEvent(
                kind, "Щедрый заказчик",
                "Анонимный заказчик переплатил за старую работу и просит не возвращать.",
                listOf(EventChoice("Забрать 120 ₲"))
            )
            EventKind.AGENCY -> RandomEvent(
                kind, "Предложение от ведомства",
                "Человек из вымышленного Управления «Т» ждёт вас в тихом кафе. Ваше досье у них толстое, " +
                    "но вместо наручников — контракт: легальная работа, допуск и полный иммунитет.",
                listOf(EventChoice("Принять вербовку"), EventChoice("Отказаться и уйти"))
            )
            EventKind.RAID -> RandomEvent(
                kind, "Облава на форуме",
                "Правоохранители вымышленного «Бюро К» накрыли соседний форум. Админы заметают следы.",
                listOf(EventChoice("Залечь на дно"), EventChoice("Рискнуть и работать"))
            )
        }
    }
}
