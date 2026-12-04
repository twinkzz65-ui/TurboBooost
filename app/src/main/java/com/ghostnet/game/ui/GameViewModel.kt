package com.ghostnet.game.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ghostnet.game.save.GameStore
import com.ghostnet.game.save.SaveCodec
import kotlinx.coroutines.launch
import com.ghostnet.game.core.Ending
import com.ghostnet.game.economy.ContractBoard
import com.ghostnet.game.economy.Economy
import com.ghostnet.game.core.JusticeCase
import com.ghostnet.game.core.RandomEvent
import com.ghostnet.game.core.JusticeOutcome
import com.ghostnet.game.core.TermLine
import com.ghostnet.game.minigames.GameRequest
import com.ghostnet.game.minigames.MiniResult
import com.ghostnet.game.core.TerminalSession

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val store = GameStore(app)
    private var session = TerminalSession()

    /** true, пока читается сохранение: UI показывает заставку. */
    var loading by mutableStateOf(true)
        private set

    val lines = mutableStateListOf<TermLine>()
    val targetIds: List<String> = session.targets.map { it.id }

    var heat by mutableStateOf(0.0)
        private set
    var heatTitle by mutableStateOf("Спокойно")
        private set
    var money by mutableStateOf(0)
        private set
    var arrest by mutableStateOf(false)
        private set
    var game by mutableStateOf<GameRequest?>(null)
        private set
    var justice by mutableStateOf<JusticeCase?>(null)
        private set
    var ending by mutableStateOf<Ending?>(null)
        private set

    var event by mutableStateOf<RandomEvent?>(null)
        private set

    /** Счётчик изменений: экраны читают его, чтобы перерисоваться после команд. */
    var rev by mutableStateOf(0)
        private set

    val eco: Economy get() = session.eco
    val board: ContractBoard get() = session.board
    val botCount: Int get() = session.bots
    fun networkMap() = session.networkMap()
    val identityNick: String get() = session.identity.nick
    val lastLine: String get() = lines.lastOrNull { it.kind != com.ghostnet.game.core.LineKind.CMD }?.text ?: ""

    init {
        viewModelScope.launch {
            val loaded = try { store.load()?.let { SaveCodec.decode(it) } } catch (e: Exception) { null }
            if (loaded != null) {
                session = loaded.session
                lines.clear()
                lines += loaded.lines
                lines += TermLine("— игра загружена —", com.ghostnet.game.core.LineKind.OK)
                ending = session.gameOver
                startJusticeIfNeeded()
            } else {
                lines += session.banner()
            }
            loading = false
            sync()
        }
    }

    private fun persist() {
        if (loading || game != null) return   // во время мини-игры слот не трогаем
        val text = SaveCodec.encode(session, lines.toList())
        viewModelScope.launch {
            try { store.save(text) } catch (e: Exception) { /* офлайн-сохранение: повторится на следующем шаге */ }
        }
    }

    /** Звук по новым строкам: тревога на ошибки/предупреждения, клик на остальное. */
    private fun sound(from: Int) {
        val fresh = lines.drop(from)
        when {
            fresh.any { it.kind == com.ghostnet.game.core.LineKind.ERR && !it.text.startsWith("Нужно") && !it.text.startsWith("Укажите") && !it.text.startsWith("Неизвестная") } -> Sfx.alarm()
            fresh.any { it.kind == com.ghostnet.game.core.LineKind.OK } -> Sfx.ok()
            else -> Sfx.key()
        }
    }

    fun submit(command: String) {
        val from = lines.size
        lines += session.execute(command)
        sound(from)
        ending = session.gameOver
        game = session.takePendingGame()
        if (game == null) startJusticeIfNeeded()
        sync()
    }

    private fun startJusticeIfNeeded() {
        if (justice == null && ending == null) justice = session.beginJustice()
    }

    fun chooseEvent(index: Int) {
        lines += session.resolveEvent(index)
        ending = session.gameOver
        startJusticeIfNeeded()
        sync()
    }

    fun finishJustice(outcome: JusticeOutcome) {
        justice = null
        lines += session.applyJustice(outcome)
        ending = session.gameOver
        sync()
    }

    fun newGame() {
        session = TerminalSession()
        lines.clear()
        lines += session.banner()
        ending = null
        justice = null
        game = null
        event = null
        sync()
    }

    fun finishGame(result: MiniResult) {
        game = null
        val from = lines.size
        lines += session.resolveGame(result)
        sound(from)
        startJusticeIfNeeded()
        sync()
    }

    private fun sync() {
        heat = session.heat
        heatTitle = session.heatTitle
        money = session.money
        arrest = session.arrestImminent
        event = session.pendingEvent
        rev++
        persist()
    }
}
