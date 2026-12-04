package com.ghostnet.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HeatBar(heat: Double, title: String, money: Int, modifier: Modifier = Modifier) {
    val color: Color = when {
        heat < 20 -> Neon.Cyan
        heat < 60 -> Neon.Warn
        else -> Neon.Danger
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Heat ${heat.toInt()}% · $title", color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            Text("$money ₲", color = Neon.Magenta, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).background(Neon.Panel)) {
            Box(Modifier.fillMaxWidth((heat / 100.0).toFloat().coerceIn(0f, 1f)).height(8.dp).background(color))
        }
    }
}
