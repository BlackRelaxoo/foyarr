package io.github.blackrelaxoo.foyarr.profiles

import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.ProfileOrder

/** One tile on "Who's watching?"; [group] is the server's name above the first tile of each server. */
data class PickerEntry(val profile: Profile, val group: String?)

/**
 * The picker's order: profiles grouped by server in the servers' order, but only when there is
 * more than one server; inside a server as [order] says.
 */
fun pickerEntries(
    profiles: List<Profile>,
    servers: List<ServerConfig>,
    order: ProfileOrder,
    serverOf: (Profile) -> ServerConfig?,
): List<PickerEntry> {
    val sorted = when (order) {
        ProfileOrder.ADDED -> profiles
        ProfileOrder.LAST_USED -> profiles.sortedByDescending { it.lastUsedAt }
        ProfileOrder.NAME -> profiles.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    if (servers.size <= 1) return sorted.map { PickerEntry(it, null) }
    val byServer = sorted.groupBy { serverOf(it)?.key }
    val known = servers.flatMap { server ->
        byServer[server.key].orEmpty().mapIndexed { index, profile -> PickerEntry(profile, if (index == 0) server.displayName else null) }
    }
    val lost = sorted.filter { serverOf(it) == null }.map { PickerEntry(it, null) }
    return known + lost
}
