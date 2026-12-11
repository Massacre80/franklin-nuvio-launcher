package com.nuvio.tv.ui.screens.settings

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.model.completePlaylistAddress
import com.nuvio.tv.livetv.model.playlistAddressPrefix
import com.nuvio.tv.ui.screens.collection.NuvioTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Paper "04 · TV Settings": a playlist's own page (its servers, then what you can do with it) and
 * Add a playlist, full pages inside Live TV settings. Popups stay for confirms and single values.
 */

/** A server's answer to a login check: null while checking. */
internal data class ServerCheck(val ok: Boolean, val ms: Long)

/** Asks [server] for this login's account (the Xtream API's first call). Nothing is shown or kept. */
internal suspend fun checkXtreamServer(server: String, user: String, pass: String, userAgent: String): ServerCheck =
    withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        val ok = runCatching {
            val q = "username=" + java.net.URLEncoder.encode(user, "UTF-8") + "&password=" + java.net.URLEncoder.encode(pass, "UTF-8")
            val c = java.net.URL(PlaylistSource.cleanXtreamServer(server) + "/player_api.php?" + q).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 6000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", userAgent.ifBlank { "Mozilla/5.0" })
            try {
                c.responseCode in 200..299 && c.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(8192)
                    val n = r.read(buf)
                    n > 0 && String(buf, 0, n).contains("user_info")
                }
            } finally {
                c.disconnect()
            }
        }.getOrDefault(false)
        ServerCheck(ok, SystemClock.elapsedRealtime() - start)
    }

private fun hostOf(server: String): String =
    server.substringAfter("://").trimEnd('/')

@Composable
private fun PageTitle(trail: String, title: String, subtitle: String?) {
    val colors = FranklinTheme.colors
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(trail, style = FranklinTheme.typography.body, color = colors.onSurfaceMuted)
        Text(title, style = FranklinTheme.typography.headline, color = colors.onSurface)
        if (subtitle != null) Text(subtitle, style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun FieldLabel(text: String, note: String? = null, noteColor: Color = Color.Unspecified) {
    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = FranklinTheme.typography.body, color = FranklinTheme.colors.onSurfaceVariant)
        if (note != null) Text(note, style = FranklinTheme.typography.monoTag, color = if (noteColor == Color.Unspecified) FranklinTheme.colors.onSurfaceMuted else noteColor)
    }
}

/**
 * A playlist's page: for an Xtream login its servers ("tried in this order", each checked now),
 * opened inline to use one now, move it or remove it, and adding one inline; then the
 * playlist's own actions ([actions], the same as its menu had).
 */
@Composable
internal fun LivePlaylistPage(
    source: PlaylistSource,
    accountLine: String?,
    actions: List<Pair<String, () -> Unit>>,
    onSave: (PlaylistSource) -> Unit,
) {
    val colors = FranklinTheme.colors
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    val servers = if (source.isXtream) source.xtreamServers() else emptyList()
    val backups = servers.drop(1)
    val checks = remember(source.id) { mutableStateMapOf<String, ServerCheck>() }
    LaunchedEffect(servers, source.xtreamUsername, source.xtreamPassword) {
        servers.filter { it !in checks }.map { s ->
            launch { checks[s] = checkXtreamServer(s, source.xtreamUsername.trim(), source.xtreamPassword.trim(), source.userAgent) }
        }
    }
    var openServer by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var noAnswer by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    fun saveBackups(list: List<String>) =
        onSave(source.copy(xtreamBackupServers = PlaylistSource.cleanBackupServers(list, source.xtreamServer)))

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        PageTitle("Live TV  ›  Setup  ›  ${source.name}", source.name, accountLine)
        if (source.isXtream) {
            SettingsGroupCard(title = "Servers", subtitle = "Tried in this order: when one stops answering, the next takes over") {
                servers.forEachIndexed { i, server ->
                    val check = checks[server]
                    val main = i == 0
                    SettingsActionRow(
                        title = hostOf(server),
                        subtitle = if (main) "Main server" else "Backup $i",
                        value = when {
                            check == null -> "Checking…"
                            !check.ok -> "● No answer"
                            main -> "● In use · ${check.ms} ms"
                            else -> "OK · ${check.ms} ms"
                        },
                        valueColor = when {
                            check != null && !check.ok -> colors.error
                            main && check?.ok == true -> colors.success
                            else -> Color.Unspecified
                        },
                        trailingIcon = null,
                        onClick = { if (!main) openServer = if (openServer == server) null else server },
                        modifier = if (main) Modifier.focusRequester(first) else Modifier
                    )
                    if (!main && openServer == server) {
                        SettingsActionRow(
                            title = "Use this server now",
                            subtitle = "It becomes the main server; the others follow",
                            trailingIcon = null,
                            onClick = { openServer = null; onSave(source.withXtreamServer(server)) }
                        )
                        val bi = i - 1
                        if (bi > 0) SettingsActionRow(title = "Earlier", trailingIcon = null, onClick = {
                            saveBackups(backups.toMutableList().apply { add(bi - 1, removeAt(bi)) })
                        })
                        if (bi < backups.lastIndex) SettingsActionRow(title = "Later", trailingIcon = null, onClick = {
                            saveBackups(backups.toMutableList().apply { add(bi + 1, removeAt(bi)) })
                        })
                        SettingsActionRow(
                            title = "Remove this server", value = "Remove", valueColor = colors.error, trailingIcon = null,
                            onClick = { openServer = null; checks.remove(server); saveBackups(backups - server) }
                        )
                    }
                }
                if (!adding) {
                    SettingsActionRow(
                        title = "Add a backup server",
                        subtitle = "Another address for this same login",
                        leadingIcon = Icons.Default.Add,
                        trailingIcon = null,
                        onClick = { adding = true; typed = ""; noAnswer = emptyList() },
                        modifier = if (servers.isEmpty()) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
            if (adding) {
                SettingsGroupCard(title = "Add a backup server") {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FieldLabel("Server", "Paste several: one per line or comma")
                        NuvioTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = "host:port",
                            prefixText = playlistAddressPrefix(typed)
                        )
                        if (noAnswer.isNotEmpty()) {
                            Text(
                                "No answer from " + noAnswer.joinToString(", ") { hostOf(it) },
                                style = FranklinTheme.typography.body, color = colors.error
                            )
                        }
                        SettingsDialogActionRow(horizontalAlignment = Alignment.Start) {
                            SettingsDialogActionButton(
                                text = if (testing) "Testing…" else "Test and add",
                                primary = true,
                                enabled = !testing && typed.isNotBlank(),
                                position = FranklinShapes.GroupPosition.First,
                                onClick = {
                                    val entries = PlaylistSource.cleanBackupServers(listOf(typed), source.xtreamServer)
                                        .filter { e -> servers.none { it.equals(e, ignoreCase = true) } }
                                    if (entries.isEmpty()) { adding = false; return@SettingsDialogActionButton }
                                    testing = true
                                    scope.launch {
                                        val results = entries.map { e ->
                                            async { e to checkXtreamServer(e, source.xtreamUsername.trim(), source.xtreamPassword.trim(), source.userAgent) }
                                        }.awaitAll()
                                        results.forEach { (e, r) -> checks[e] = r }
                                        val good = results.filter { it.second.ok }.map { it.first }
                                        noAnswer = results.filter { !it.second.ok }.map { it.first }
                                        if (good.isNotEmpty()) saveBackups(backups + good)
                                        testing = false
                                        if (noAnswer.isEmpty()) adding = false
                                        else typed = noAnswer.joinToString("\n")
                                    }
                                }
                            )
                            if (noAnswer.isNotEmpty()) SettingsDialogActionButton(
                                text = "Add anyway",
                                enabled = !testing,
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { saveBackups(backups + noAnswer); noAnswer = emptyList(); adding = false }
                            )
                            SettingsDialogActionButton(
                                text = "Cancel",
                                position = FranklinShapes.GroupPosition.Last,
                                onClick = { adding = false; noAnswer = emptyList() }
                            )
                        }
                    }
                }
            }
        }
        SettingsGroupCard(title = "Playlist") {
            actions.forEachIndexed { i, (title, run) ->
                SettingsActionRow(
                    title = title,
                    trailingIcon = null,
                    onClick = run,
                    modifier = if (i == 0 && !source.isXtream) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
}

/** Kinds of playlist the Add page signs in to itself; the others open their own forms. */
private enum class AddKind { XTREAM, M3U }

/**
 * Add a playlist (Paper "Live TV · Add a playlist (Xtream login)"): the kind first, then the login
 * with a live check of the server, the options (backup servers, what to bring in), and Sign in.
 */
@Composable
internal fun LiveAddPlaylistPage(
    onAddXtream: (name: String, server: String, user: String, pass: String, vod: Boolean, backups: List<String>) -> Unit,
    onAddM3u: (name: String, url: String, epgUrl: String, vod: Boolean) -> Unit,
    onStalker: () -> Unit,
    onAddon: () -> Unit,
    onPhone: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = FranklinTheme.colors
    var kind by remember { mutableStateOf(AddKind.XTREAM) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var epg by remember { mutableStateOf("") }
    var vod by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val backups = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    // The server, checked with the login as it's typed (a moment after the last key).
    var check by remember { mutableStateOf<ServerCheck?>(null) }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(server, user, pass, kind) {
        check = null
        if (kind != AddKind.XTREAM || server.isBlank() || user.isBlank() || pass.isBlank()) { checking = false; return@LaunchedEffect }
        delay(900)
        checking = true
        check = checkXtreamServer(completePlaylistAddress(server), user.trim(), pass.trim(), "")
        checking = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        PageTitle("Live TV  ›  Setup  ›  Add a playlist", "Add a playlist", "What your provider gave you")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val kinds = listOf("Xtream login", "M3U link", "Stalker portal", "From an add-on")
            FranklinButtonGroup {
                kinds.forEachIndexed { i, label ->
                    FranklinConnectedButton(
                        text = label,
                        position = FranklinShapes.groupPosition(i, kinds.size),
                        selected = (i == 0 && kind == AddKind.XTREAM) || (i == 1 && kind == AddKind.M3U),
                        size = FranklinButtonSize.Compact,
                        onClick = {
                            when (i) {
                                0 -> kind = AddKind.XTREAM
                                1 -> kind = AddKind.M3U
                                2 -> onStalker()
                                else -> onAddon()
                            }
                            error = null
                        },
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
            SettingsGroupCard {
                SettingsActionRow(
                    title = "Type it on your phone instead",
                    subtitle = "Scan a code, then paste the details there",
                    leadingIcon = Icons.Default.PhoneAndroid,
                    onClick = onPhone
                )
            }
        }
        SettingsGroupCard(title = if (kind == AddKind.XTREAM) "Login" else "Playlist") {
            Column(Modifier.padding(12.dp).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Name", "Optional")
                NuvioTextField(value = name, onValueChange = { name = it }, modifier = Modifier.fillMaxWidth(), placeholder = "My provider")
                if (kind == AddKind.XTREAM) {
                    FieldLabel(
                        "Server",
                        when {
                            checking -> "Checking…"
                            check?.ok == true -> "● Answers · ${check!!.ms} ms"
                            check != null -> "● No answer with this login"
                            else -> null
                        },
                        when {
                            check?.ok == true -> colors.success
                            check != null -> colors.error
                            else -> Color.Unspecified
                        }
                    )
                    NuvioTextField(value = server, onValueChange = { server = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = "host:port", prefixText = playlistAddressPrefix(server))
                    FieldLabel("Username")
                    NuvioTextField(value = user, onValueChange = { user = it }, modifier = Modifier.fillMaxWidth())
                    FieldLabel("Password")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NuvioTextField(value = pass, onValueChange = { pass = it }, modifier = Modifier.weight(1f), secret = !showPass)
                        SettingsDialogActionButton(text = if (showPass) "Hide" else "Show", onClick = { showPass = !showPass })
                    }
                } else {
                    FieldLabel("Playlist link")
                    NuvioTextField(value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = "…/playlist.m3u", prefixText = playlistAddressPrefix(url))
                    FieldLabel("Guide link", "Optional")
                    NuvioTextField(value = epg, onValueChange = { epg = it }, modifier = Modifier.fillMaxWidth(), placeholder = "http://…/epg.xml.gz")
                }
            }
        }
        SettingsGroupCard(title = "Options") {
            if (kind == AddKind.XTREAM) {
                Column(Modifier.padding(12.dp)) { BackupServersEditor(backups) }
            }
            SettingsActionRow(
                title = "What to bring in",
                subtitle = "Movies & series show up under On Demand",
                value = if (vod) "TV + movies & series" else "TV only",
                trailingIcon = null,
                onClick = { vod = !vod }
            )
        }
        error?.let { Text(it, style = FranklinTheme.typography.body, color = colors.error, modifier = Modifier.padding(horizontal = 4.dp)) }
        SettingsDialogActionRow(horizontalAlignment = Alignment.Start) {
            SettingsDialogActionButton(
                text = if (kind == AddKind.XTREAM) "Sign in and add" else "Add",
                primary = true,
                position = FranklinShapes.GroupPosition.First,
                onClick = {
                    if (kind == AddKind.XTREAM) {
                        val s = completePlaylistAddress(server)
                        when {
                            server.isBlank() -> error = "Type the server address"
                            user.isBlank() || pass.isBlank() -> error = "Type the username and password"
                            else -> onAddXtream(name.trim().ifEmpty { hostOf(s) }, s, user.trim(), pass.trim(), vod, backups.toList())
                        }
                    } else {
                        val u = completePlaylistAddress(url)
                        if (url.isBlank()) error = "Type the playlist link"
                        else onAddM3u(name.trim().ifEmpty { hostOf(u).substringBefore('/') }, u, epg.trim(), vod)
                    }
                }
            )
            SettingsDialogActionButton(text = "Cancel", position = FranklinShapes.GroupPosition.Last, onClick = onCancel)
        }
    }
}
