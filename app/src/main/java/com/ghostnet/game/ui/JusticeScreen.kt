package com.ghostnet.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ghostnet.game.core.*

/** Экран последствий: допрос, обыск, адвокат, суд, приговор, тюрьма. Выйти нельзя. */
@Composable
fun JusticeHost(case: JusticeCase, onFinish: (JusticeOutcome) -> Unit) {
    BackHandler { /* от правосудия не уйти */ }
    var tick by remember(case) { mutableStateOf(0) }
    fun upd(block: () -> Unit) { block(); tick++ }

    Column(Modifier.fillMaxSize().background(Neon.Bg).padding(16.dp).verticalScroll(rememberScrollState())) {
        key(tick) {
            Mono("⚖ ${case.phase.title.uppercase()} // ${case.file.targetName}", Neon.Danger, 16)
            Mono("Режим: ${case.file.difficulty.title} · при вас ${case.moneyLeft} ₲", Color(0xFF7A869A), 12)
            Spacer(Modifier.height(10.dp))

            when (case.phase) {
                JusticePhase.INTERROGATION -> {
                    Mono("Вопрос ${case.qIndex + 1}/${case.questions.size}", Neon.Warn, 13)
                    Spacer(Modifier.height(6.dp))
                    Mono(case.questions[case.qIndex], Neon.Cyan, 16)
                    Spacer(Modifier.height(12.dp))
                    Answer.values().forEach { a ->
                        NeonButton(a.title, Modifier.fillMaxWidth().padding(vertical = 4.dp)) { upd { case.answer(a) } }
                    }
                }
                JusticePhase.SEARCH -> {
                    Mono("Следователи делают обыск.", Neon.Warn, 14)
                    Spacer(Modifier.height(10.dp))
                    NeonButton("Дальше: адвокат", Modifier.fillMaxWidth()) { upd { case.toLawyer() } }
                }
                JusticePhase.LAWYER -> {
                    Mono("Выберите защиту:", Neon.Cyan, 15)
                    Spacer(Modifier.height(8.dp))
                    Lawyer.values().forEach { l ->
                        NeonButton(
                            "${l.title} — ${l.cost} ₲",
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            enabled = l.cost <= case.moneyLeft
                        ) { upd { case.hireLawyer(l) } }
                    }
                }
                JusticePhase.TRIAL -> {
                    Mono("Заседание ${case.trialRound + 1}/${JusticeCase.TRIAL_ROUNDS}", Neon.Warn, 13)
                    Spacer(Modifier.height(8.dp))
                    Strategy.values().forEach { s ->
                        NeonButton(s.title, Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            if (s == Strategy.PLEA) Neon.Warn else Neon.Cyan) { upd { case.strategy(s) } }
                    }
                }
                JusticePhase.VERDICT -> {
                    Mono("Приговор: ${case.years} лет", Neon.Danger, 20)
                    if (case.file.difficulty == Difficulty.HARDCORE) {
                        Mono("Хардкор: приговор означает конец игры.", Neon.Danger, 13)
                    }
                    Spacer(Modifier.height(10.dp))
                    NeonButton("Принять", Modifier.fillMaxWidth(), Neon.Danger) { upd { case.acceptVerdict() } }
                }
                JusticePhase.PRISON -> {
                    Meter(1.0 - case.monthsLeft.toDouble() / case.totalMonths.coerceAtLeast(1), Neon.Cyan,
                        "Осталось ${case.monthsLeft} мес. из ${case.totalMonths}")
                    Meter(case.behavior / 100.0, Neon.Warn, "Поведение ${case.behavior}%")
                    Meter(case.escapeProgress / 100.0, Neon.Magenta, "План побега ${case.escapeProgress}%")
                    PrisonAction.values().toList().chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { a ->
                                NeonButton(a.title, Modifier.weight(1f),
                                    if (a == PrisonAction.ESCAPE) Neon.Magenta else Neon.Cyan) { upd { case.prison(a) } }
                            }
                        }
                    }
                }
                JusticePhase.DONE -> {
                    val o = case.outcome
                    if (o != null) {
                        Mono(o.text, if (o.kind == OutcomeKind.GAME_OVER) Neon.Danger else Neon.Cyan, 17)
                        Spacer(Modifier.height(12.dp))
                        NeonButton("Продолжить", Modifier.fillMaxWidth()) { onFinish(o) }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            case.log.takeLast(6).forEach { Mono("· $it", Color(0xFFB8C4D6), 12) }
        }
    }
}

@Composable
fun EndingScreen(ending: Ending, onNewGame: () -> Unit) {
    BackHandler { }
    Column(
        Modifier.fillMaxSize().background(Neon.Bg).padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Mono(ending.title, if (ending.good) Neon.Cyan else Neon.Danger, 24)
        Spacer(Modifier.height(12.dp))
        Mono(ending.text, Color(0xFFB8C4D6), 14)
        Spacer(Modifier.height(24.dp))
        NeonButton("Новая игра", Modifier.fillMaxWidth()) { onNewGame() }
    }
}
