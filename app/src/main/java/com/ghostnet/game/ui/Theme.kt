package com.ghostnet.game.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Neon {
    val Bg = Color(0xFF0A0E14)
    val Panel = Color(0xFF111826)
    val Cyan = Color(0xFF00FFC8)
    val Magenta = Color(0xFFFF2BD6)
    val Warn = Color(0xFFFFB000)
    val Danger = Color(0xFFFF3B3B)
}

@Composable
fun GhostNetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Neon.Bg, surface = Neon.Panel,
            primary = Neon.Cyan, secondary = Neon.Magenta, error = Neon.Danger
        ),
        content = content
    )
}
