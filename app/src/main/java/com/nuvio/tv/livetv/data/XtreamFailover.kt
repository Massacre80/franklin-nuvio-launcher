package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.model.PlaylistServerChanges
import com.nuvio.tv.livetv.model.PlaylistSource
import java.util.concurrent.ConcurrentHashMap

/**
 * Backup servers for Xtream logins (one login, several DNS of the same provider).
 *
 * - Every stream link goes through [rewrite]: a link on any of a login's servers is sent to the
 *   server in use now. Saved channel lists keep the address they were downloaded from, so after a
 *   switch the old links still play, on the new server.
 * - When a stream or a download on that server fails with a network or server error, [failed]
 *   moves the login to the next server (saved through [onSwitch], so the guide, On Demand and the
 *   next download use it too) and says whether there is one to try. After every server failed in
 *   a row it gives up (false) until something plays again ([worked]).
 */
object XtreamFailover {
    private data class Group(val playlistId: String, val name: String, val servers: List<String>)

    @Volatile private var groups: List<Group> = emptyList()
    /** Servers that failed in a row, per login (reset when one works). */
    private val failures = ConcurrentHashMap<String, Int>()

    /** A login switched server: save it (playlist id, the new server). Set by LiveTvRepository. */
    @Volatile var onSwitch: ((playlistId: String, server: String) -> Unit)? = null

    /** The logins and their servers, from the saved playlists. Only logins with backups. */
    fun update(playlists: List<PlaylistSource>) {
        groups = playlists.filter { it.isXtream && it.xtreamBackupServers.isNotEmpty() }
            .map { Group(it.id, it.name, it.xtreamServers()) }
            .filter { it.servers.size > 1 }
    }

    private fun addressOf(url: String) = PlaylistServerChanges.addressOf(url)

    private fun groupOf(address: String): Group? =
        if (address.isBlank()) null else groups.firstOrNull { g -> g.servers.any { addressOf(it) == address } }

    /** The part of [url] after scheme://host:port ("/live/u/p/1.ts?x"). */
    private fun pathOf(url: String): String {
        val rest = url.substringAfter("://", url)
        val i = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        return if (i < 0) "" else rest.substring(i)
    }

    /** [url] on the server its login uses now (unchanged when it isn't on a login with backups). */
    fun rewrite(url: String): String {
        if (groups.isEmpty()) return url
        val address = addressOf(url)
        val g = groupOf(address) ?: return url
        val active = addressOf(g.servers[0])
        return if (active == address) url else active + pathOf(url)
    }

    /** The server [url] plays from now, for reports ("http://host:port"), or null when it has no backups. */
    fun serverOf(url: String): String? = groupOf(addressOf(url))?.let { addressOf(it.servers[0]) }

    /**
     * A stream or request on [url] failed with a network or server error: move its login to the
     * next server. True when there is another server to try now (play [rewrite] of the same link).
     */
    fun failed(url: String): Boolean {
        val g = groupOf(addressOf(url)) ?: return false
        val inRow = failures.merge(g.playlistId, 1, Int::plus) ?: 1
        if (inRow >= g.servers.size) {
            // Every server failed in a row: let the usual reconnect take over (it keeps trying
            // the server in use), and start over the next time.
            failures.remove(g.playlistId)
            return false
        }
        switchTo(g, g.servers[1])
        return true
    }

    /** [url] played (or downloaded): its login's servers count as fine again. */
    fun worked(url: String) {
        groupOf(addressOf(url))?.let { failures.remove(it.playlistId) }
    }

    /** Use [server] for [playlistId] now (a download found it works). */
    fun use(playlistId: String, server: String) {
        val g = groups.firstOrNull { it.playlistId == playlistId } ?: return
        if (addressOf(g.servers[0]) == addressOf(server)) return
        switchTo(g, server)
    }

    private fun switchTo(g: Group, server: String) {
        val i = g.servers.indexOfFirst { addressOf(it) == addressOf(server) }
        if (i <= 0) return
        val rotated = g.servers.drop(i) + g.servers.take(i)
        groups = groups.map { if (it.playlistId == g.playlistId) it.copy(servers = rotated) else it }
        com.nuvio.tv.livetv.model.LiveTvLoadReport.add(
            "Playlist \"${g.name}\": server ${addressOf(g.servers[0])} failed; switched to backup ${addressOf(rotated[0])}"
        )
        onSwitch?.invoke(g.playlistId, rotated[0])
    }
}
