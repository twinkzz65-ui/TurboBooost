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

private val Dim = Color(0xFFB8C4D6)

@Composable
private fun AppText(text: String, color: Color = Dim, size: Int = 13) {
    Text(text, color = color, fontFamily = FontFamily.Monospace, fontSize = size.sp)
}

@Composable
private fun AppBtn(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.border(BorderStroke(1.dp, color), RoundedCornerShape(16.dp))
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp)
    ) { AppText(text, color) }
}

@Composable
private fun AppFrame(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Column(
        Modifier.fillMaxSize().background(Neon.Bg).statusBarsPadding().navigationBarsPadding().padding(12.dp)
    ) {
        Row {
            Text(
                "‹ назад", color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.clickable { onBack() }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp)
            )
            AppText(title, Neon.Magenta, 14)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** Почта: письма заказчиков с форума. Принять заказ можно кнопкой. */
@Composable
fun MailScreen(vm: GameViewModel, onBack: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = vm.rev
    val offers = vm.board.offers
    val active = vm.board.active
    AppFrame("ПОЧТА · писем: ${offers.size + active.size}", onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            if (offers.isEmpty() && active.isEmpty()) {
                item { AppText("Новых писем нет. Заказчики напишут позже — время идёт (wait).", Dim) }
            }
            items(active) { c ->
                Column(
                    Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(12.dp))
                        .border(BorderStroke(1.dp, Neon.Warn), RoundedCornerShape(12.dp)).padding(12.dp)
                ) {
                    AppText("В РАБОТЕ · ${c.client}", Neon.Warn, 14)
                    AppText(c.describe())
                    AppText("Сначала scan цели, затем inject / ddos в терминале.", Color(0xFF55627A))
                }
            }
            items(offers) { c ->
                Column(
                    Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(12.dp))
                        .border(BorderStroke(1.dp, Neon.Cyan), RoundedCornerShape(12.dp)).padding(12.dp)
                ) {
                    AppText("От: ${c.client}", Neon.Cyan, 14)
                    AppText(c.describe())
                    Spacer(Modifier.height(8.dp))
                    AppBtn("принять заказ", Neon.Cyan) { vm.submit("contracts accept ${c.id}") }
                }
            }
        }
    }
}

/** Мессенджер: вести из андеграунда (конкуренты, события, главы) и быстрые действия с группировками. */
@Composable
fun MessengerScreen(vm: GameViewModel, onBack: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = vm.rev
    val map = vm.networkMap()
    val feed = vm.lines.filter {
        it.text.startsWith("☠") || it.text.startsWith("📖") || it.text.startsWith("✉") ||
            it.text.startsWith("⛨") || it.text.startsWith("Заказ")
    }.takeLast(30).reversed()
    AppFrame("МЕССЕНДЖЕР", onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            item { AppText("— группировки —", Neon.Warn) }
            items(map.rivals.size) { i ->
                val r = map.rivals[i]
                Column(
                    Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(12.dp))
                        .border(BorderStroke(1.dp, Neon.Magenta), RoundedCornerShape(12.dp)).padding(12.dp)
                ) {
                    AppText(r.name, Neon.Magenta, 14)
                    AppText("сила ${r.strength}/10 · обида ${r.grudge}/5 · ${r.status}")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppBtn("перемирие", Neon.Cyan) { vm.submit("rivals truce ${i + 1}") }
                        AppBtn("удар", Neon.Danger) { vm.submit("rivals strike ${i + 1}") }
                    }
                }
            }
            item { AppText("— лента —", Neon.Warn) }
            if (feed.isEmpty()) item { AppText("Тихо. Пока никто не пишет.", Dim) }
            items(feed) { l ->
                AppText(l.text, if (l.text.startsWith("☠")) Neon.Warn else Dim)
            }
        }
    }
}
