package com.ghostnet.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostnet.game.economy.Branch
import com.ghostnet.game.economy.Catalog
import com.ghostnet.game.economy.Economy
import com.ghostnet.game.economy.ItemKind

private val Dim = Color(0xFFB8C4D6)

@Composable
private fun EMono(text: String, color: Color = Dim, size: Int = 13, modifier: Modifier = Modifier) {
    Text(text, color = color, fontFamily = FontFamily.Monospace, fontSize = size.sp, modifier = modifier)
}

@Composable
private fun EcoButton(text: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    val c = if (enabled) color else Color(0xFF55627A)
    Box(
        Modifier.border(BorderStroke(1.dp, c), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { EMono(text, c) }
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "‹ назад", color = Neon.Cyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
            modifier = Modifier.clickable { onBack() }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp)
        )
        EMono(title, Neon.Magenta, 14)
    }
}

/** Браузер: магазин, заказы форума и древо навыков. Все покупки идут через команды терминала. */
@Composable
fun BrowserScreen(vm: GameViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tab by remember { mutableStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val tick = vm.rev // подписка на обновления
    val eco = vm.eco

    Column(Modifier.fillMaxSize().background(Neon.Bg).statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
        TopBar("БРАУЗЕР · ghost://underground", onBack)
        Spacer(Modifier.height(6.dp))
        HeatBar(vm.heat, vm.heatTitle, vm.money)
        Spacer(Modifier.height(4.dp))
        EMono("Репутация ${eco.rep} (${eco.tier.title}) · очки навыков ${eco.skillPoints}", Neon.Warn)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Магазин", "Заказы", "Навыки").forEachIndexed { i, t ->
                EcoButton(t, if (tab == i) Neon.Cyan else Dim) { tab = i }
            }
        }
        Spacer(Modifier.height(8.dp))
        val msg = vm.lastLine
        if (msg.isNotEmpty()) {
            EMono(msg, Neon.Warn, 12)
            Spacer(Modifier.height(6.dp))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (tab) {
                0 -> shopItems(vm, eco)
                1 -> contractItems(vm)
                else -> skillItems(vm, eco)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.shopItems(vm: GameViewModel, eco: Economy) {
    ItemKind.values().forEach { kind ->
        item { EMono(kind.title.uppercase(), Neon.Magenta, 12) }
        val list = Catalog.items.filter { it.kind == kind }
        items(list.size) { i ->
            val it = list[i]
            val owned = !it.consumable && eco.has(it.id)
            val locked = eco.rep < it.minRep
            Column(Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(10.dp)).padding(12.dp)) {
                EMono(it.title, Neon.Cyan, 14)
                EMono(it.desc)
                if (it.consumable && eco.count(it.id) > 0) EMono("В наличии: ${eco.count(it.id)}", Neon.Warn, 12)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    EMono("${it.price} ₲" + if (locked) " · реп ${it.minRep}+" else "", Neon.Magenta)
                    EcoButton(if (owned) "куплено" else "купить", Neon.Cyan, enabled = !owned && !locked && vm.money >= it.price) {
                        vm.submit("buy ${it.id}")
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.contractItems(vm: GameViewModel) {
    val active = vm.board.active
    val offers = vm.board.offers
    item { EMono("В РАБОТЕ", Neon.Magenta, 12) }
    if (active.isEmpty()) item { EMono("Активных заказов нет.") }
    items(active.size) { i ->
        val c = active[i]
        Column(Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(10.dp)).padding(12.dp)) {
            EMono(c.describe(), Neon.Warn)
            EMono("Терминал: scan ${c.targetId}, затем ${if (c.kind.name == "DDOS") "ddos" else "inject"} ${c.targetId}")
        }
    }
    item { EMono("ПРЕДЛОЖЕНИЯ", Neon.Magenta, 12) }
    if (offers.isEmpty()) item { EMono("Пока пусто — загляните позже.") }
    items(offers.size) { i ->
        val c = offers[i]
        Column(Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(10.dp)).padding(12.dp)) {
            EMono(c.describe(), Neon.Cyan)
            Spacer(Modifier.height(6.dp))
            EcoButton("принять", Neon.Cyan, enabled = vm.board.active.size < 2) { vm.submit("contracts accept ${c.id}") }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.skillItems(vm: GameViewModel, eco: Economy) {
    items(Branch.values().size) { i ->
        val b = Branch.values()[i]
        val lvl = eco.level(b)
        val maxed = lvl >= Economy.MAX_LEVEL
        Column(Modifier.fillMaxWidth().background(Neon.Panel, RoundedCornerShape(10.dp)).padding(12.dp)) {
            EMono("${b.title}  ${"●".repeat(lvl)}${"○".repeat(Economy.MAX_LEVEL - lvl)}", Neon.Cyan, 14)
            EMono(b.hint)
            Spacer(Modifier.height(6.dp))
            EcoButton(
                if (maxed) "максимум" else "изучить (${eco.learnCost(b)} оч.)", Neon.Cyan,
                enabled = !maxed && eco.skillPoints >= eco.learnCost(b)
            ) { vm.submit("learn ${b.key}") }
        }
    }
    item { EMono("Уровни 4 и 5 требуют репутации 150 и 400. Очки дают успешные атаки и заказы.", Neon.Warn, 12) }
}

/** Кошелёк: деньги, репутация, купленное и состояние ботнета. */
@Composable
fun WalletScreen(vm: GameViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    @Suppress("UNUSED_VARIABLE") val tick = vm.rev
    val eco = vm.eco
    Column(Modifier.fillMaxSize().background(Neon.Bg).statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
        TopBar("КОШЕЛЁК", onBack)
        Spacer(Modifier.height(12.dp))
        EMono("${vm.money} ₲", Neon.Magenta, 32)
        Spacer(Modifier.height(4.dp))
        EMono("Личность: ${vm.identityNick}")
        EMono("Репутация: ${eco.rep} — ${eco.tier.title}", Neon.Cyan)
        EMono("Очки навыков: ${eco.skillPoints}")
        EMono("Ботнет: ${vm.botCount} / ${eco.botCap()} (цена бота ${eco.botPrice()} ₲)")
        Spacer(Modifier.height(12.dp))
        EMono("ИМУЩЕСТВО", Neon.Magenta, 12)
        val owned = eco.ownedItems()
        if (owned.isEmpty()) EMono("Пока ничего не куплено. Загляните в Браузер.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(owned.size) { i ->
                val it = owned[i]
                EMono("• ${it.title}" + if (it.consumable) " ×${eco.count(it.id)}" else "", Neon.Cyan)
            }
        }
    }
}
