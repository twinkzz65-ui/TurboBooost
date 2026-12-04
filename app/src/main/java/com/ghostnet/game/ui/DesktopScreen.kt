package com.ghostnet.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val apps = listOf("Терминал", "Браузер", "Почта", "Мессенджер", "Кошелёк", "Карта сети")

@Composable
fun DesktopScreen(vm: GameViewModel) {
    var opened by remember { mutableStateOf<String?>(null) }
    var confirmNew by remember { mutableStateOf(false) }
    if (vm.loading) {
        Box(Modifier.fillMaxSize().background(Neon.Bg), contentAlignment = Alignment.Center) {
            Text("загрузка сохранения…", color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
        }
        return
    }
    val e = vm.ending
    if (e != null) {
        EndingScreen(e) { vm.newGame() }
        return
    }
    val j = vm.justice
    if (j != null) {
        JusticeHost(j) { vm.finishJustice(it) }
        return
    }
    val g = vm.game
    if (g != null) {
        MinigameHost(g) { vm.finishGame(it) }
        return
    }
    val ev = vm.event
    if (ev != null) {
        EventScreen(ev, vm.money) { vm.chooseEvent(it) }
        return
    }
    if (opened == "Терминал") {
        TerminalScreen(vm) { opened = null }
        return
    }
    if (opened == "Браузер") {
        BrowserScreen(vm) { opened = null }
        return
    }
    if (opened == "Почта") {
        MailScreen(vm) { opened = null }
        return
    }
    if (opened == "Мессенджер") {
        MessengerScreen(vm) { opened = null }
        return
    }
    if (opened == "Карта сети") {
        NetworkMapScreen(vm) { opened = null }
        return
    }
    if (opened == "Кошелёк") {
        WalletScreen(vm) { opened = null }
        return
    }
    Column(
        Modifier.fillMaxSize().background(Neon.Bg).statusBarsPadding().navigationBarsPadding().padding(16.dp)
    ) {
        Text("GHOSTNET // рабочий стол", color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
        Spacer(Modifier.height(4.dp))
        HeatBar(vm.heat, vm.heatTitle, vm.money)
        if (vm.arrest) {
            Spacer(Modifier.height(6.dp))
            Text("⚠ ОРДЕР ВЫПИСАН — следователи близко", color = Neon.Danger,
                fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(apps) { name ->
                Box(
                    Modifier.fillMaxWidth().height(110.dp)
                        .background(Neon.Panel, RoundedCornerShape(12.dp))
                        .border(BorderStroke(1.dp, Neon.Cyan), RoundedCornerShape(12.dp))
                        .clickable { opened = name },
                    contentAlignment = Alignment.Center
                ) { Text(name, color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 16.sp) }
            }
        }
        Text(
            "> выберите приложение",
            color = Neon.Warn, fontFamily = FontFamily.Monospace, fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (confirmNew) "⟲ точно начать заново? нажмите ещё раз" else "⟲ новая игра",
            color = if (confirmNew) Neon.Danger else Color(0xFF55627A),
            fontFamily = FontFamily.Monospace, fontSize = 13.sp,
            modifier = Modifier.clickable {
                if (confirmNew) { confirmNew = false; opened = null; vm.newGame() } else confirmNew = true
            }.padding(vertical = 8.dp)
        )
    }
}
