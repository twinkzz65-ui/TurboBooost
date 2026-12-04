package com.ghostnet.game.save

import com.ghostnet.game.core.LineKind
import com.ghostnet.game.core.TermLine
import com.ghostnet.game.core.TerminalSession

class LoadedGame(val session: TerminalSession, val lines: List<TermLine>)

/** Кодирует всю игру (сессию + хвост терминала) в текст и обратно. */
object SaveCodec {
    const val VERSION = 2

    fun encode(session: TerminalSession, lines: List<TermLine>): String {
        val w = SaveWriter()
        w.rec("GN", VERSION)
        session.dump(w)
        lines.takeLast(80).forEach { w.rec("line", it.kind.name, it.text) }
        return w.toString()
    }

    /** null — файл повреждён или от другой версии; игра начнётся заново. */
    fun decode(text: String): LoadedGame? {
        try {
            val r = SaveReader(text)
            val head = r.first("GN") ?: return null
            if (head.i(0) !in 1..VERSION) return null   // v1 (этап 8) читается: новые записи необязательны
            val meta = r.first("meta") ?: return null
            val s = TerminalSession(meta.l(1), 0)
            if (!s.load(r)) return null
            val lines = r.all("line").map { TermLine(it.s(1), LineKind.valueOf(it.s(0))) }
            return LoadedGame(s, lines)
        } catch (e: Exception) {
            return null
        }
    }
}
