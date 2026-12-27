package io.github.blackrelaxoo.foyarr.livetv

import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel

/** Which channel comes with Up, Down, the number keys and the start of the player. */
object LiveZapper {
    /** The next ([by] 1) or previous (-1) channel; after the last comes the first. TV stays with TV and radio with radio. */
    fun next(channels: List<Channel>, current: String, by: Int): Channel? {
        val radio = channels.firstOrNull { it.id == current }?.radio ?: false
        val list = channels.filter { it.radio == radio }
        if (list.isEmpty()) return null
        val index = list.indexOfFirst { it.id == current }
        return if (index < 0) list.first() else list[Math.floorMod(index + by, list.size)]
    }

    /** The channel with exactly the [typed] number; "2" also finds "2.1", as antenna channels are numbered. */
    fun numbered(channels: List<Channel>, typed: String): Channel? {
        val number = typed.trimStart('0').ifEmpty { "0" }
        return channels.firstOrNull { it.number == number } ?: channels.firstOrNull { it.number?.substringBefore('.') == number }
    }
}
