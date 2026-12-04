package com.ghostnet.game.core

import kotlin.math.roundToInt
import kotlin.random.Random

enum class Difficulty(val title: String) {
    CASUAL("Казуал"), REALISM("Реализм"), HARDCORE("Хардкор")
}

enum class Ending(val title: String, val text: String, val good: Boolean = false) {
    ARREST(
        "КОНЕЦ: арест",
        "Хардкор: приговор окончателен. Ваша карьера в андеграунде закончилась в зале суда."
    ),
    RETIRED(
        "КОНЕЦ: уход на покой",
        "Вы стёрли последние следы, закрыли кошельки и растворились. Где-то в тихом городе " +
            "человек с обычным именем пьёт кофе и не вспоминает ник, который когда-то пугал банки.", true
    ),
    LEGEND(
        "КОНЕЦ: легенда",
        "Вы ушли на вершине. Форумы пересказывают ваши взломы как сказки, следователи так и не " +
            "собрали дело. Ник остался в истории, а вы — на свободе.", true
    ),
    RECRUITED(
        "КОНЕЦ: вербовка",
        "Вы приняли предложение вымышленного ведомства. Теперь вы работаете по ту сторону экрана: " +
            "тот же талант, новые хозяева и допуск, который нельзя бросить.", true
    ),
    ABROAD(
        "КОНЕЦ: побег за границу",
        "Поддельные документы, ночной рейс, страна без договора о выдаче. Вы свободны, но вернуться " +
            "уже нельзя, а старый ник навсегда в розыске.", true
    )
}

/** Всё, что система правосудия знает о деле на момент задержания. */
data class CaseFile(
    val targetId: String,
    val targetName: String,
    val severity: Int,
    val evidence: Double,
    val mistakes: Double,
    val deviceTraces: Boolean,
    val paymentTraces: Boolean,
    val money: Int,
    val difficulty: Difficulty,
    val priors: Int
)

enum class JusticePhase(val title: String) {
    INTERROGATION("Допрос"), SEARCH("Обыск"), LAWYER("Адвокат"),
    TRIAL("Суд"), VERDICT("Приговор"), PRISON("Тюрьма"), DONE("Итог")
}

enum class Answer(val title: String) {
    SILENCE("Молчать"), DENY("Всё отрицать"), COOPERATE("Сотрудничать"), LIE("Дать ложные показания")
}

enum class Lawyer(val title: String, val cost: Int, val skill: Double) {
    PUBLIC("Государственный адвокат", 0, 0.2),
    PRIVATE("Частный адвокат", 300, 0.5),
    TOP("Адвокат-звезда", 900, 0.8)
}

enum class Strategy(val title: String) {
    CHALLENGE("Оспорить улики"), ALIBI("Давить на алиби"), PLEA("Сделка со следствием")
}

enum class PrisonAction(val title: String) {
    SERVE("Отбывать (3 мес.)"), WORK("Работать (−1 мес.)"), PAROLE("Просить УДО"),
    BRIBE("Подкуп (400 ₲)"), PREP("Готовить побег (150 ₲)"), ESCAPE("Побег!")
}

enum class OutcomeKind { ACQUITTED, RELEASED, PAROLED, ESCAPED, GAME_OVER }

data class JusticeOutcome(
    val kind: OutcomeKind,
    val targetId: String,
    val years: Int,
    val moneySpent: Int,
    val seizedFraction: Double,
    val text: String
)

/**
 * Цепочка последствий: допрос → обыск → адвокат → суд → приговор → тюрьма → исход.
 * Чистая логика на seed, без UI. Всё в вымышленной юрисдикции.
 */
class JusticeCase(seed: Long, val file: CaseFile) {
    private val rnd = Random(seed)

    var phase = JusticePhase.INTERROGATION
        private set
    val log = mutableListOf<String>()
    var evidence: Double = file.evidence
        private set
    var confession = 0
        private set
    var cooperation = 0
        private set
    var moneyLeft: Int = file.money
        private set
    var moneySpent = 0
        private set
    var lawyer: Lawyer? = null
        private set
    var trialRound = 0
        private set
    var pleaDeal = false
        private set
    var years = 0
        private set
    var monthsLeft = 0
        private set
    var totalMonths = 0
        private set
    var behavior = 50
        private set
    var escapeProgress = 0
        private set
    var qIndex = 0
        private set
    var outcome: JusticeOutcome? = null
        private set

    val questions = listOf(
        "Где вы были в ночь атаки на ${file.targetName}?",
        "Этот ник встречается в логах цели. Он ваш?",
        "Кто ещё участвовал?"
    )

    fun answer(a: Answer) {
        if (phase != JusticePhase.INTERROGATION) return
        when (a) {
            Answer.SILENCE -> log += "Вы молчите. Следователь делает пометку."
            Answer.DENY ->
                if (evidence < 40.0) {
                    confession = (confession - 5).coerceAtLeast(0)
                    log += "Отрицание звучит убедительно."
                } else {
                    evidence = (evidence + 4.0).coerceAtMost(100.0)
                    log += "Отрицание рушится о ваши логи."
                }
            Answer.COOPERATE -> {
                confession += 25
                cooperation++
                log += "Вы даёте показания. Это зачтётся."
            }
            Answer.LIE ->
                if (rnd.nextDouble() < (0.6 - evidence / 200.0).coerceAtLeast(0.1)) {
                    evidence = (evidence - 8.0).coerceAtLeast(0.0)
                    log += "Ложь прошла: версия сходится."
                } else {
                    evidence = (evidence + 12.0).coerceAtMost(100.0)
                    log += "Вас поймали на лжи."
                }
        }
        qIndex++
        if (qIndex >= questions.size) {
            doSearch()
            phase = JusticePhase.SEARCH
        }
    }

    private fun doSearch() {
        var found = 0.0
        if (file.deviceTraces && rnd.nextDouble() < 0.7) { found += 8.0; log += "При обыске изъяты устройства." }
        if (file.paymentTraces && rnd.nextDouble() < 0.7) { found += 10.0; log += "Найдены платёжные записи." }
        val m = (file.mistakes * 1.5).coerceAtMost(15.0)
        if (m >= 3.0) { found += m; log += "В заметках нашли следы ваших ошибок." }
        if (found == 0.0) log += "Обыск ничего существенного не дал."
        evidence = (evidence + found).coerceAtMost(100.0)
    }

    fun toLawyer() { if (phase == JusticePhase.SEARCH) phase = JusticePhase.LAWYER }

    fun hireLawyer(l: Lawyer): Boolean {
        if (phase != JusticePhase.LAWYER || l.cost > moneyLeft) return false
        moneyLeft -= l.cost
        moneySpent += l.cost
        lawyer = l
        phase = JusticePhase.TRIAL
        log += "Вас представляет: ${l.title}."
        return true
    }

    fun strategy(s: Strategy) {
        if (phase != JusticePhase.TRIAL) return
        val skill = lawyer?.skill ?: 0.2
        when (s) {
            Strategy.CHALLENGE ->
                if (rnd.nextDouble() < skill * 0.8) {
                    evidence = (evidence - 14.0).coerceAtLeast(0.0)
                    log += "Часть улик признана недопустимой."
                } else log += "Судья отклонил ходатайство."
            Strategy.ALIBI ->
                if (rnd.nextDouble() < skill * 0.6 + if (confession == 0) 0.1 else 0.0) {
                    confession = (confession - 15).coerceAtLeast(0)
                    evidence = (evidence - 6.0).coerceAtLeast(0.0)
                    log += "Алиби вызвало сомнения."
                } else {
                    evidence = (evidence + 3.0).coerceAtMost(100.0)
                    log += "Алиби не выдержало перекрёстного допроса."
                }
            Strategy.PLEA -> {
                pleaDeal = true
                log += "Вы идёте на сделку со следствием."
            }
        }
        trialRound = if (s == Strategy.PLEA) TRIAL_ROUNDS else trialRound + 1
        if (trialRound >= TRIAL_ROUNDS) deliverVerdict()
    }

    private fun deliverVerdict() {
        val guilt = (evidence + confession * 0.5 + file.priors * 5.0 - (lawyer?.skill ?: 0.2) * 20.0)
            .coerceIn(0.0, 100.0)
        if (guilt < 25.0 && !pleaDeal) {
            finish(OutcomeKind.ACQUITTED, 0, "Оправдан: улик недостаточно.")
            return
        }
        var y = (file.severity * guilt / 100.0 * 3.0).roundToInt().coerceAtLeast(1)
        y = (y * (1.0 - 0.15 * cooperation.coerceAtMost(3))).roundToInt().coerceAtLeast(1)
        if (pleaDeal) y = (y * 0.6).roundToInt().coerceAtLeast(1)
        if (file.difficulty == Difficulty.CASUAL) y = (y * 0.5).roundToInt().coerceAtLeast(1)
        years = y
        log += "Приговор: $y лет лишения свободы."
        phase = JusticePhase.VERDICT
    }

    fun acceptVerdict() {
        if (phase != JusticePhase.VERDICT) return
        if (file.difficulty == Difficulty.HARDCORE) {
            finish(OutcomeKind.GAME_OVER, years, "Хардкор: срок — это конец игры.")
            return
        }
        totalMonths = years * 12
        monthsLeft = totalMonths
        phase = JusticePhase.PRISON
        log += "Этап в колонию. Срок: ${totalMonths} мес."
    }

    fun prison(a: PrisonAction) {
        if (phase != JusticePhase.PRISON) return
        when (a) {
            PrisonAction.SERVE -> {
                monthsLeft -= 3
                behavior = (behavior + 3).coerceAtMost(100)
                log += "Три месяца за решёткой."
            }
            PrisonAction.WORK -> {
                monthsLeft -= 1
                behavior = (behavior + 5).coerceAtMost(100)
                log += "Работа в мастерской: срок сокращён на месяц."
            }
            PrisonAction.PAROLE -> {
                val served = totalMonths - monthsLeft
                if (served * 2 >= totalMonths && rnd.nextDouble() < behavior / 100.0 * 0.8) {
                    finish(OutcomeKind.PAROLED, years, "УДО одобрено. Вы выходите досрочно.")
                    return
                }
                behavior = (behavior - 5).coerceAtLeast(0)
                log += "УДО отклонено (нужна половина срока и хорошее поведение)."
            }
            PrisonAction.BRIBE -> {
                if (moneyLeft < 400) { log += "Не хватает ₲ на подкуп."; return }
                moneyLeft -= 400
                moneySpent += 400
                if (rnd.nextDouble() < 0.5) {
                    monthsLeft -= 6
                    log += "Подкуп сработал: −6 мес."
                } else {
                    monthsLeft += 6
                    behavior = (behavior - 20).coerceAtLeast(0)
                    log += "Подкуп раскрыт: +6 мес."
                }
            }
            PrisonAction.PREP -> {
                if (moneyLeft < 150) { log += "Не хватает ₲ на подготовку."; return }
                moneyLeft -= 150
                moneySpent += 150
                if (rnd.nextDouble() < 0.2) {
                    monthsLeft += 3
                    behavior = (behavior - 15).coerceAtLeast(0)
                    escapeProgress = (escapeProgress - 10).coerceAtLeast(0)
                    log += "Подготовку засекли: карцер, +3 мес."
                } else {
                    escapeProgress = (escapeProgress + 25).coerceAtMost(100)
                    log += "План побега готов на $escapeProgress%."
                }
            }
            PrisonAction.ESCAPE -> {
                if (escapeProgress < 50) { log += "План не готов (нужно 50%)."; return }
                val chance = (0.15 + escapeProgress / 200.0).coerceAtMost(0.6)
                if (rnd.nextDouble() < chance) {
                    finish(OutcomeKind.ESCAPED, years, "Побег удался. Теперь вы в розыске.")
                    return
                }
                monthsLeft += 24
                behavior = (behavior - 30).coerceAtLeast(0)
                escapeProgress = 0
                log += "Побег сорван: +24 мес."
            }
        }
        if (monthsLeft <= 0) finish(OutcomeKind.RELEASED, years, "Срок отбыт. Вы на свободе.")
    }

    private fun finish(kind: OutcomeKind, y: Int, text: String) {
        val seized = if (kind == OutcomeKind.ACQUITTED) 0.0
        else if (file.difficulty == Difficulty.CASUAL) 0.3 else 0.5
        outcome = JusticeOutcome(kind, file.targetId, y, moneySpent, seized, text)
        phase = JusticePhase.DONE
    }

    companion object { const val TRIAL_ROUNDS = 3 }
}
