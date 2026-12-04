package com.ghostnet.game.save

/** Экранирование полей: разделитель «|» и перевод строки не должны ломать запись. */
internal object Esc {
    fun enc(s: String): String = buildString {
        for (c in s) when (c) {
            '\\' -> append("\\\\")
            '|' -> append("\\p")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(c)
        }
    }

    fun dec(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'p' -> append('|')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    else -> append(s[i + 1])
                }
                i += 2
            } else { append(c); i++ }
        }
    }
}

/** Пишет запись «тег|поле|поле…» в строку. Свой простой формат: без зависимостей и без org.json. */
class SaveWriter {
    private val sb = StringBuilder()

    fun rec(tag: String, vararg fields: Any?) {
        sb.append(Esc.enc(tag))
        for (f in fields) sb.append('|').append(Esc.enc(f?.toString() ?: ""))
        sb.append('\n')
    }

    override fun toString(): String = sb.toString()
}

class Rec(val tag: String, private val f: List<String>) {
    val size: Int get() = f.size
    fun s(i: Int): String = f[i]
    fun i(i: Int): Int = f[i].toInt()
    fun l(i: Int): Long = f[i].toLong()
    fun d(i: Int): Double = f[i].toDouble()
    fun b(i: Int): Boolean = f[i].toBoolean()
}

class SaveReader(text: String) {
    private val recs: List<Rec> = text.split('\n').filter { it.isNotEmpty() }.map { line ->
        val parts = line.split('|').map { Esc.dec(it) }
        Rec(parts[0], parts.drop(1))
    }

    fun all(tag: String): List<Rec> = recs.filter { it.tag == tag }
    fun first(tag: String): Rec? = recs.firstOrNull { it.tag == tag }
}
