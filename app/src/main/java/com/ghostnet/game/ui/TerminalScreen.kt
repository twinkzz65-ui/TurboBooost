package com.ghostnet.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostnet.game.core.LineKind

private data class Quick(val label: String, val cmd: String, val instant: Boolean)

private val quick = listOf(
    Quick("scan", "scan", false), Quick("probe", "probe", false), Quick("inject", "inject", false),
    Quick("spoof", "spoof", true), Quick("vpn", "vpn", true), Quick("wipe", "wipe", false),
    Quick("traces", "traces", false), Quick("status", "status", true), Quick("wait", "wait 3", true),
    Quick("shop", "shop", true), Quick("skills", "skills", true), Quick("заказы", "contracts", true), Quick("враги", "rivals", true), Quick("retire", "retire", true), Quick("flee", "flee", true),
    Quick("help", "help", true)
)

@Composable
fun TerminalScreen(vm: GameViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.lines.size) {
        if (vm.lines.isNotEmpty()) listState.animateScrollToItem(vm.lines.size - 1)
    }
    fun send() {
        if (input.isNotBlank()) { vm.submit(input); input = "" }
    }

    Column(Modifier.fillMaxSize().background(Neon.Bg).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹ назад", color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.clickable { onBack() }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp))
            Text("ТЕРМИНАЛ", color = Neon.Magenta, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        }
        Spacer(Modifier.height(6.dp))
        HeatBar(vm.heat, vm.heatTitle, vm.money)
        if (vm.arrest) {
            Spacer(Modifier.height(6.dp))
            Text("⚠ ОРДЕР ВЫПИСАН — следователи близко", color = Neon.Danger,
                fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()
            .background(Neon.Panel, RoundedCornerShape(8.dp)).padding(10.dp)) {
            items(vm.lines.size) { i ->
                val l = vm.lines[i]
                val c: Color = when (l.kind) {
                    LineKind.CMD -> Neon.Magenta
                    LineKind.OK -> Neon.Cyan
                    LineKind.WARN -> Neon.Warn
                    LineKind.ERR -> Neon.Danger
                    LineKind.INFO -> Color(0xFFB8C4D6)
                }
                Text(l.text, color = c, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(quick) { q ->
                Chip(q.label, Neon.Cyan) { if (q.instant) vm.submit(q.cmd) else input = q.cmd + " " }
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.targetIds) { id ->
                Chip(id, Neon.Magenta) { input = (input.trimEnd() + " " + id).trim() }
            }
        }
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).border(BorderStroke(1.dp, Neon.Cyan), RoundedCornerShape(8.dp)).padding(12.dp)) {
                if (input.isEmpty()) Text("введите команду", color = Color(0xFF55627A),
                    fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                BasicTextField(
                    value = input, onValueChange = { input = it }, singleLine = true,
                    textStyle = TextStyle(color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 15.sp),
                    cursorBrush = SolidColor(Neon.Cyan),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.background(Neon.Cyan, RoundedCornerShape(8.dp)).clickable { send() }
                .padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("▶", color = Neon.Bg, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun Chip(text: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.border(BorderStroke(1.dp, color), RoundedCornerShape(16.dp))
        .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(text, color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    }
}
