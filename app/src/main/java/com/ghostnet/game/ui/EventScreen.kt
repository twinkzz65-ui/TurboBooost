package com.ghostnet.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ghostnet.game.core.RandomEvent

/** Полноэкранное событие с выбором: появляется поверх рабочего стола. */
@Composable
fun EventScreen(event: RandomEvent, money: Int, onChoose: (Int) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Neon.Bg).statusBarsPadding().navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Mono("✉ СОБЫТИЕ", Neon.Warn, 13)
        Spacer(Modifier.height(6.dp))
        Mono(event.title, Neon.Magenta, 22)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(10.dp)).padding(14.dp)) {
            Mono(event.text, Color(0xFFB8C4D6), 15)
        }
        Spacer(Modifier.height(16.dp))
        Mono("Баланс: $money ₲", Neon.Magenta, 13)
        Spacer(Modifier.height(8.dp))
        event.choices.forEachIndexed { i, c ->
            val label = if (c.cost > 0) "${c.label} (${c.cost} ₲)" else c.label
            NeonButton(label, Modifier.fillMaxWidth(), enabled = money >= c.cost) { onChoose(i) }
            Spacer(Modifier.height(8.dp))
        }
    }
}
