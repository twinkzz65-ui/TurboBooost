package com.ghostnet.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostnet.game.core.MapNode
import com.ghostnet.game.core.RivalView

private val Dim = Color(0xFFB8C4D6)

@Composable
private fun MapText(text: String, color: Color = Dim, size: Int = 13) {
    Text(text, color = color, fontFamily = FontFamily.Monospace, fontSize = size.sp)
}

/** Полоска 0..1: защита, бюджет, улики. */
@Composable
private fun Meter(fraction: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFF1B2433), RoundedCornerShape(3.dp))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(color, RoundedCornerShape(3.dp)))
    }
}

@Composable
private fun NodeCard(n: MapNode) {
    val frame = when {
        n.caseText != null -> Neon.Danger
        n.alert -> Neon.Warn
        else -> Neon.Cyan
    }
    Column(
        Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(12.dp))
            .border(BorderStroke(1.dp, frame), RoundedCornerShape(12.dp)).padding(12.dp)
    ) {
        MapText(n.name, Neon.Cyan, 15)
        MapText("${n.category} · защита ${n.effectiveDefense}/10" + if (n.alert) " (тревога!)" else "")
        Spacer(Modifier.height(4.dp))
        Meter(n.effectiveDefense / 10f, if (n.alert) Neon.Warn else Neon.Magenta)
        Spacer(Modifier.height(6.dp))
        if (!n.scanned) {
            MapText("контрмеры неизвестны — сделайте scan", Color(0xFF55627A))
        } else if (n.counters.isEmpty()) {
            MapText("контрмер нет", Neon.Cyan)
        } else {
            MapText("⛨ " + n.counters.joinToString(", "), Neon.Warn)
        }
        MapText("бюджет защиты: ${n.budgetLeft}/${n.budget} ₲")
        if (n.looted) MapText("☠ ограблена конкурентами: платит меньше", Neon.Warn)
        if (n.evidencePercent > 0) {
            Spacer(Modifier.height(4.dp))
            MapText("улики против вас: ${n.evidencePercent}%", Neon.Danger)
            Meter(n.evidencePercent / 100f, Neon.Danger)
        }
        n.caseText?.let { MapText("⚠ $it", Neon.Danger) }
    }
}

@Composable
private fun RivalCard(r: RivalView) {
    Column(
        Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(12.dp))
            .border(BorderStroke(1.dp, Neon.Magenta), RoundedCornerShape(12.dp)).padding(12.dp)
    ) {
        MapText(r.name, Neon.Magenta, 15)
        MapText("сила ${r.strength}/10 · обида ${r.grudge}/5 · ${r.status}")
        MapText("цель: ${r.goal}")
    }
}

/** Карта сети: цели, их контрмеры, тревога, расследования и конкуренты. Только чтение. */
@Composable
fun NetworkMapScreen(vm: GameViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    @Suppress("UNUSED_VARIABLE") val tick = vm.rev   // подписка на обновления
    val map = vm.networkMap()
    Column(
        Modifier.fillMaxSize().background(Neon.Bg).statusBarsPadding().navigationBarsPadding().padding(12.dp)
    ) {
        Row {
            Text(
                "‹ назад", color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.clickable { onBack() }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp)
            )
            MapText("КАРТА СЕТИ · такт ${map.tick}", Neon.Magenta, 14)
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            items(map.nodes) { NodeCard(it) }
            item { MapText("— конкурирующие группировки —", Neon.Warn) }
            items(map.rivals) { RivalCard(it) }
        }
    }
}
