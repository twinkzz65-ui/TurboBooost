package com.ghostnet.game.minigames

import kotlin.random.Random

/** Подходы к собеседнику. Все персонажи вымышленные, реплики — игровые. */
enum class Approach(val title: String) {
    FRIENDLY("Дружеский тон"),
    AUTHORITY("Сослаться на руководство"),
    URGENCY("Надавить срочностью"),
    TECHNICAL("Говорить по-техническому")
}

/** Сотрудник цели: что ему нравится, что раздражает, и как он отвечает. */
enum class Persona(
    val title: String, val likes: Approach, val dislikes: Approach,
    val opening: String, val hint: String, val warm: String, val cold: String
) {
    KIND(
        "Добродушный саппорт", Approach.FRIENDLY, Approach.URGENCY,
        "«Служба поддержки, слушаю вас. Чем могу помочь?»",
        "любит, когда с ним говорят по-человечески",
        "«Ох, да без проблем, давайте разберёмся вместе!»",
        "«Эм… вы так торопите, что мне неуютно.»"
    ),
    CLIMBER(
        "Карьерист из отдела продаж", Approach.AUTHORITY, Approach.TECHNICAL,
        "«Слушаю. Только быстро, у меня совещание.»",
        "уважает начальство и субординацию",
        "«Раз от руководства — значит, надо сделать.»",
        "«Не грузите меня терминами, я в этом не разбираюсь.»"
    ),
    NERD(
        "Системный администратор", Approach.TECHNICAL, Approach.FRIENDLY,
        "«Админ на связи. Что сломалось?»",
        "ценит точность и профессиональный язык",
        "«О, вы понимаете, о чём говорите. Давайте детали.»",
        "«Давайте без болтовни, по делу.»"
    ),
    PARANOID(
        "Осторожный безопасник", Approach.TECHNICAL, Approach.URGENCY,
        "«Отдел безопасности. Представьтесь и назовите причину.»",
        "терпеть не может спешку и давление",
        "«Формулировки грамотные. Продолжайте.»",
        "«Срочность — классический признак обмана. Я насторожен.»"
    ),
    ANXIOUS(
        "Тревожный стажёр", Approach.URGENCY, Approach.AUTHORITY,
        "«Алло? Я тут первую неделю… что-то случилось?»",
        "легко пугается и спешит исправить проблему",
        "«Ой, правда срочно? Сейчас всё сделаю!»",
        "«Вы мне звоните от начальства? Я ничего не нарушал!»"
    )
}

/**
 * Диалог с шкалой доверия. 6 реплик, цель — довести доверие до 100,
 * не набрав 3 подозрения. Навык «Соцсети» даёт стартовое доверие.
 */
class SocialGame(seed: Long, val difficulty: Int, socialLevel: Int = 0, val maxRounds: Int = 6) {
    private val rng = Random(seed)
    val persona: Persona = Persona.values()[rng.nextInt(Persona.values().size)]

    var trust: Int = (25 + socialLevel * 3).coerceAtMost(60)
        private set
    var suspicion: Int = 0
        private set
    var round: Int = 0
        private set
    var lastReply: String = persona.opening
        private set
    var options: List<Approach> = rollOptions()
        private set

    val won: Boolean get() = trust >= GOAL
    val finished: Boolean get() = won || suspicion >= MAX_SUSPICION || round >= maxRounds

    private fun rollOptions(): List<Approach> = Approach.values().toList().shuffled(rng).take(3)

    /** Ход игрока. Возвращает ответ собеседника (пусто, если игра уже окончена). */
    fun choose(a: Approach): String {
        if (finished || a !in options) return ""
        val base = when (a) {
            persona.likes -> 24
            persona.dislikes -> -22
            else -> 9
        }
        val delta = base + rng.nextInt(-4, 5) - difficulty / 2
        if (a == persona.dislikes || delta <= 0) suspicion++
        trust = (trust + delta).coerceIn(0, GOAL)
        round++
        lastReply = when {
            won -> "«Хорошо, вот что нужно. Только никому не говорите…»"
            suspicion >= MAX_SUSPICION -> "«Знаете, я это проверю. Разговор окончен.»"
            a == persona.likes -> persona.warm
            a == persona.dislikes -> persona.cold
            delta > 0 -> "«Ну… допустим. Продолжайте.»"
            else -> "«Не уверен, что вам стоит это знать.»"
        }
        if (!finished) options = rollOptions()
        return lastReply
    }

    fun result(): MiniResult {
        val q = if (won) (trust / 100.0 * (1.0 - suspicion * 0.15)).coerceIn(0.2, 1.0) else 0.0
        return MiniResult(won, q)
    }

    companion object {
        const val GOAL = 100
        const val MAX_SUSPICION = 3
    }
}
