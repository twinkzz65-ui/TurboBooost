package com.ghostnet.game.targets

enum class TargetCategory(val title: String) {
    GAME("Игровая платформа"),
    SOCIAL("Соцсеть"),
    BANK("Банк"),
    EXCHANGE("Биржа"),
    CORP("Корпорация")
}

/** Вымышленная цель. defense 1..10, securityBudget — условные ₲ в месяц. */
data class Target(
    val id: String,
    val name: String,
    val category: TargetCategory,
    val defense: Int,
    val securityBudget: Int,
    val responseTeam: String,
    val weakness: String,
    val payout: Int
)

object WorldTargets {
    fun all(): List<Target> = listOf(
        Target("pixelforge", "Пиксельная Кузница", TargetCategory.GAME, 2, 40,
            "1 админ на подработке", "устаревший модуль подсчёта статистики", 180),
        Target("spherechat", "СферЧат", TargetCategory.SOCIAL, 3, 120,
            "небольшая команда модерации", "слабая проверка восстановления аккаунтов", 260),
        Target("nordcredit", "Банк «Северный Кредит»", TargetCategory.BANK, 6, 900,
            "круглосуточный центр реагирования", "старый шлюз межбанковских переводов", 900),
        Target("argentum", "Биржа «Аргентум»", TargetCategory.EXCHANGE, 7, 1500,
            "отряд киберзащиты + аудит", "задержка синхронизации торгового ядра", 1400),
        Target("vektra", "Корпорация «Вектра»", TargetCategory.CORP, 8, 2500,
            "собственный отдел контрразведки", "доверенный подрядчик с общим доступом", 2200)
    )
}
