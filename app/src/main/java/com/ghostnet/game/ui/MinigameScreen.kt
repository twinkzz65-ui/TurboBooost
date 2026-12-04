package com.ghostnet.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostnet.game.minigames.*

private val glyphs = listOf("◆", "●", "▲", "■", "★", "✚")

@Composable
fun MinigameHost(req: GameRequest, onDone: (MiniResult) -> Unit) {
    // выход из мини-игры = провал, ботнет не теряет бойцов
    BackHandler { onDone(MiniResult(false, 0.0, req.bots)) }
    Column(Modifier.fillMaxSize().background(Neon.Bg).padding(16.dp)) {
        Mono("${req.kind.title} // ${req.target.name}", Neon.Magenta, 16)
        Mono("Сложность ${req.difficulty}/10 · «назад» = провал", Color(0xFF7A869A), 12)
        Spacer(Modifier.height(12.dp))
        when (req.kind) {
            GameKind.CODE -> CodeBreakUI(req, onDone)
            GameKind.FIREWALL -> FirewallUI(req, onDone)
            GameKind.TIMING -> TimingUI(req, onDone)
            GameKind.TRACE -> TraceUI(req, onDone)
            GameKind.DDOS -> DdosUI(req, onDone)
            GameKind.SOCIAL -> SocialUI(req, onDone)
        }
    }
}

@Composable
internal fun Mono(text: String, color: Color = Neon.Cyan, size: Int = 14) {
    Text(text, color = color, fontFamily = FontFamily.Monospace, fontSize = size.sp)
}

@Composable
internal fun NeonButton(
    text: String, modifier: Modifier = Modifier, color: Color = Neon.Cyan,
    enabled: Boolean = true, onClick: () -> Unit
) {
    val c = if (enabled) color else Color(0xFF3A4458)
    Box(
        modifier.border(BorderStroke(1.dp, c), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onClick() }.padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Mono(text, c, 15) }
}

@Composable
internal fun Meter(fraction: Double, color: Color, label: String) {
    Mono(label, color, 13)
    Spacer(Modifier.height(3.dp))
    Box(Modifier.fillMaxWidth().height(10.dp).background(Neon.Panel)) {
        Box(Modifier.fillMaxWidth(fraction.toFloat().coerceIn(0f, 1f)).height(10.dp).background(color))
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun FinishBar(res: MiniResult, onDone: (MiniResult) -> Unit) {
    Spacer(Modifier.height(12.dp))
    Mono(if (res.success) "▌УСПЕХ▐" else "▌ПРОВАЛ▐", if (res.success) Neon.Cyan else Neon.Danger, 18)
    Spacer(Modifier.height(8.dp))
    NeonButton("Продолжить", Modifier.fillMaxWidth()) { onDone(res) }
}

// ---------- Социальная инженерия ----------
@Composable
private fun ColumnScope.SocialUI(req: GameRequest, onDone: (MiniResult) -> Unit) {
    val game = remember(req.seed) { SocialGame(req.seed, req.difficulty, req.skill) }
    var tick by remember(req.seed) { mutableStateOf(0) }
    val log = remember(req.seed) { mutableStateListOf<String>() }

    key(tick) {
        Mono("Собеседник: ${game.persona.title}", Neon.Magenta, 15)
        Mono("Наблюдение: ${game.persona.hint}", Neon.Warn, 12)
        Spacer(Modifier.height(8.dp))
        Meter(game.trust / 100.0, Neon.Cyan, "Доверие ${game.trust}%")
        Mono("Подозрения: " + "●".repeat(game.suspicion) + "○".repeat(SocialGame.MAX_SUSPICION - game.suspicion) +
            "   Реплика ${game.round}/${game.maxRounds}", Neon.Danger, 13)
        Spacer(Modifier.height(10.dp))
        log.takeLast(4).forEach { Mono(it, Color(0xFF7A869A), 12) }
        Mono(game.lastReply, Color(0xFFB8C4D6), 14)
    }
    Spacer(Modifier.weight(1f))
    if (game.finished) {
        FinishBar(game.result(), onDone)
    } else {
        Mono("Ваш ответ:", Neon.Cyan, 13)
        Spacer(Modifier.height(6.dp))
        game.options.forEach { a ->
            NeonButton(a.title, Modifier.fillMaxWidth()) {
                log += game.lastReply
                game.choose(a)
                tick++
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

// ---------- Подбор кода ----------
@Composable
private fun ColumnScope.CodeBreakUI(req: GameRequest, onDone: (MiniResult) -> Unit) {
    val game = remember(req.seed) { CodeBreak(req.seed, maxAttempts = (11 - req.difficulty).coerceIn(6, 9)) }
    val cur = remember(req.seed) { mutableStateListOf<Int>() }
    var tick by remember(req.seed) { mutableStateOf(0) }

    key(tick) {
        Mono("Попыток: ${game.attemptsLeft} · угадайте код из ${game.length} символов")
        Spacer(Modifier.height(8.dp))
        game.history.forEach { (g, fb) ->
            Mono(g.joinToString(" ") { glyphs[it] } + "   точно ${fb.first} · смещ. ${fb.second}", Color(0xFFB8C4D6))
        }
    }
    Spacer(Modifier.height(10.dp))
    Mono("> " + cur.joinToString(" ") { glyphs[it] } + " _", Neon.Magenta, 20)
    Spacer(Modifier.weight(1f))
    if (game.finished) {
        FinishBar(game.result(), onDone)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            glyphs.indices.forEach { i ->
                NeonButton(glyphs[i], Modifier.weight(1f)) { if (cur.size < game.length) cur.add(i) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeonButton("⌫", Modifier.weight(1f), Neon.Warn) { if (cur.isNotEmpty()) cur.removeAt(cur.size - 1) }
            NeonButton("ОК", Modifier.weight(2f), enabled = cur.size == game.length) {
                game.guess(cur.toList()); cur.clear(); tick++
            }
        }
    }
}

// ---------- Фаервол ----------
@Composable
private fun ColumnScope.FirewallUI(req: GameRequest, onDone: (MiniResult) -> Unit) {
    val game = remember(req.seed) { FirewallGame(req.seed, difficulty = req.difficulty) }
    var tick by remember(req.seed) { mutableStateOf(0) }
    var msg by remember(req.seed) { mutableStateOf("Выберите ряд следующего шага.") }

    key(tick) {
        Mono("Прорыв: колонка ${game.col + 1}/${game.columns} · задеть можно ${game.maxHits - 1} раз", Neon.Cyan, 13)
        Spacer(Modifier.height(10.dp))
        for (r in 0 until game.rows) {
            val prefix = if (game.col < 0 && r == game.row) "◉ " else "  "
            val cells = (0 until game.columns).joinToString(" ") { c ->
                when {
                    c == game.col && r == game.row -> "◉"
                    c == game.col + 1 && r in game.nextBlocked() -> "▒"
                    else -> "·"
                }
            }
            Mono(prefix + cells, Neon.Cyan, 22)
        }
        Spacer(Modifier.height(8.dp))
        Mono("Повреждения: ${game.hits}/${game.maxHits}", Neon.Warn, 13)
        Mono(msg, Color(0xFFB8C4D6), 13)
    }
    Spacer(Modifier.weight(1f))
    if (game.finished) {
        FinishBar(game.result(), onDone)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("▲ выше" to -1, "▶ прямо" to 0, "▼ ниже" to 1).forEach { (label, d) ->
                NeonButton(label, Modifier.weight(1f)) {
                    val hit = game.move(d)
                    msg = if (hit == true) "Фаервол задел!" else "Прошли чисто."
                    tick++
                }
            }
        }
    }
}

// ---------- Таймер ----------
@Composable
private fun ColumnScope.TimingUI(req: GameRequest, onDone: (MiniResult) -> Unit) {
    val game = remember(req.seed) { TimingGame(req.seed, req.difficulty) }
    var pos by remember(req.seed) { mutableStateOf(0.0) }
    var tick by remember(req.seed) { mutableStateOf(0) }
    var msg by remember(req.seed) { mutableStateOf("Жмите, когда маркер в зоне.") }

    LaunchedEffect(tick) {
        val start = withFrameNanos { it }
        while (!game.finished) {
            val t = withFrameNanos { it }
            val phase = ((t - start) / 1_000_000_000.0 * game.speed) % 1.0
            pos = if (phase < 0.5) phase * 2 else 2 - phase * 2
        }
    }
    key(tick) {
        Mono("Раунд ${minOf(game.round + 1, game.rounds)}/${game.rounds} · попаданий ${game.hits} (нужно 3)")
        Mono(msg, Color(0xFFB8C4D6), 13)
    }
    Spacer(Modifier.height(16.dp))
    val zone = game.center()
    val zw = game.zoneWidth
    Canvas(Modifier.fillMaxWidth().height(56.dp).background(Neon.Panel)) {
        drawRect(Neon.Magenta.copy(alpha = 0.55f), Offset(((zone - zw / 2) * size.width).toFloat(), 0f),
            Size((zw * size.width).toFloat(), size.height))
        drawRect(Neon.Cyan, Offset((pos * size.width).toFloat() - 4f, 0f), Size(8f, size.height))
    }
    Spacer(Modifier.weight(1f))
    if (game.finished) {
        FinishBar(game.result(), onDone)
    } else {
        NeonButton("СЕЙЧАС!", Modifier.fillMaxWidth().height(72.dp), Neon.Magenta) {
            val hit = game.press(pos)
            msg = if (hit) "В цель!" else "Мимо."
            tick++
        }
    }
}

// ---------- Обратная трассировка ----------
@Composable
private fun ColumnScope.TraceUI(req: GameRequest, onDone: (MiniResult) -> Unit) {
    val game = remember(req.seed) { TraceRace(req.seed, req.difficulty) }
    var tick by remember(req.seed) { mutableStateOf(0) }
    val log = remember(req.seed) { mutableStateListOf<String>() }

    key(tick) {
        Meter(game.progress / 100.0, Neon.Cyan, "Взлом ${game.progress.toInt()}%")
        Meter(game.trace / 100.0, Neon.Danger, "Трасса до вас ${game.trace.toInt()}%")
        Mono("Перенаправлений: ${game.rerouteLeft}", Neon.Warn, 13)
        Spacer(Modifier.height(8.dp))
        log.takeLast(6).forEach { Mono(it, Color(0xFFB8C4D6), 13) }
    }
    Spacer(Modifier.weight(1f))
    if (game.finished) {
        FinishBar(game.result(), onDone)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TraceAction.values().forEach { a ->
                NeonButton(a.title, Modifier.weight(1f), if (a == TraceAction.REROUTE) Neon.Warn else Neon.Cyan) {
                    val m = game.act(a)
                    if (m.isNotEmpty()) log += m
                    tick++
                }
            }
        }
    }
}

// ---------- DDoS ----------
@Composable
private fun ColumnScope.DdosUI(req: GameRequest, onDone: (MiniResult) -> Unit) {
    val game = remember(req.seed) {
        DdosGame(req.bots, req.target, req.seed, hardening = req.difficulty - req.target.defense)
    }
    val alloc = remember(req.seed) { mutableStateListOf(0, 0, 0) }
    var tick by remember(req.seed) { mutableStateOf(0) }
    val log = remember(req.seed) { mutableStateListOf<String>() }

    key(tick) {
        Meter(game.stability / 100.0, Neon.Danger, "Стабильность цели ${game.stability.toInt()}%")
        Mono("Раунд ${game.round}/${game.maxRounds} · ботов ${game.botsAlive} · блок IP ур.${game.ipBlock}", Neon.Cyan, 13)
        Spacer(Modifier.height(8.dp))
        for (v in 0..2) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Mono("${game.vectors[v]}: ${alloc[v]}", Neon.Cyan, 15)
                    Mono("${game.counters[v]} ур.${game.defense[v]}", Color(0xFF7A869A), 11)
                }
                NeonButton("−10", color = Neon.Warn) { alloc[v] = maxOf(0, alloc[v] - 10) }
                Spacer(Modifier.width(6.dp))
                NeonButton("+10") {
                    val room = game.botsAlive - alloc.sum()
                    alloc[v] = alloc[v] + minOf(10, maxOf(0, room))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        log.takeLast(4).forEach { Mono(it, Color(0xFFB8C4D6), 12) }
    }
    Spacer(Modifier.weight(1f))
    if (game.finished) {
        FinishBar(game.result(), onDone)
    } else {
        NeonButton("АТАКОВАТЬ (${alloc.sum()} ботов)", Modifier.fillMaxWidth(), Neon.Magenta, enabled = alloc.sum() > 0) {
            log += game.step(alloc.toList())
            tick++
        }
    }
}
