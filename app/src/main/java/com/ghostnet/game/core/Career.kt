package com.ghostnet.game.core

/** Режим игры: карьера с сюжетом и концовками или свободная песочница. */
enum class GameMode(val title: String, val key: String) {
    CAREER("Карьера", "career"), SANDBOX("Песочница", "sandbox")
}

data class Chapter(val minRep: Int, val title: String, val text: String)

/** Сюжет карьеры: главы открываются по репутации; концовки — по состоянию игрока. */
object Story {
    val chapters = listOf(
        Chapter(0, "Первый вход", "Ночь, старый ноутбук и пара форумов. Никто не знает вашего ника."),
        Chapter(30, "Свой на форуме", "Заказчики начинают отвечать. Первые деньги и первые ошибки."),
        Chapter(80, "Имя в андеграунде", "О вас говорят. Конкуренты присматриваются, следователи заводят папку."),
        Chapter(150, "Профессионал", "Крупные цели и крупные ставки. Каждый след теперь стоит дорого."),
        Chapter(300, "Серый кардинал", "Вы решаете, кто в сети выживет. И кто-то уже решает, что делать с вами."),
        Chapter(600, "Легенда", "Ваш ник — городская легенда. Пора решить, чем всё закончится.")
    )

    fun chapterIndex(rep: Int): Int = chapters.indexOfLast { rep >= it.minRep }.coerceAtLeast(0)

    const val RETIRE_MONEY = 3000
    const val RETIRE_MAX_HEAT = 30.0
    const val FLEE_COST = 1500
    const val FLEE_MIN_HEAT = 60.0
    const val LEGEND_REP = 400
    const val AGENCY_REP = 150
    const val AGENCY_HEAT = 30.0

    /** Какая концовка «уход на покой» доступна; null — условия не выполнены (причина в reason). */
    fun retire(rep: Int, money: Int, heat: Double, activeCase: Boolean): Pair<Ending?, String> = when {
        activeCase -> null to "Пока открыто расследование, уйти нельзя."
        heat >= RETIRE_MAX_HEAT -> null to "Слишком горячо: Heat должен быть ниже ${RETIRE_MAX_HEAT.toInt()}%."
        money < RETIRE_MONEY -> null to "Для тихой жизни нужно минимум $RETIRE_MONEY ₲."
        rep >= LEGEND_REP -> Ending.LEGEND to ""
        else -> Ending.RETIRED to ""
    }
}
