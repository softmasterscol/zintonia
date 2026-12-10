package com.softmasterscol.zintonia.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.softmasterscol.zintonia.data.Channel
import com.softmasterscol.zintonia.data.Epg
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.Text
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.delay

private class GroupItem(val key: String, val name: String, val count: Int)

/** TV en vivo: grupos | canales | vista previa (como OwnTV). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveScreen(player: ZPlayer) {
    if (Repo.channels.isEmpty()) {
        NoChannels()
        return
    }
    val all = Repo.channels
    val favs = Repo.favs
    val groups = remember(Repo.groups, favs) {
        buildList {
            add(GroupItem("all", "Todos los canales", all.size))
            add(GroupItem("favs", "Favoritos", favs.size))
            for (g in Repo.groups) add(GroupItem("g:" + g.name, g.name, g.count))
        }
    }

    // Grupo pedido desde otra pantalla, o el último que se abrió.
    var key by remember {
        val wanted = Nav.liveKey ?: Repo.liveGroup
        mutableStateOf(if (groups.any { it.key == wanted }) wanted else "all")
    }
    val startUrl = remember { Nav.liveUrl ?: player.channel?.url }
    LaunchedEffect(Unit) { Nav.liveKey = null; Nav.liveUrl = null }

    val channels = remember(key, all, favs) {
        when {
            key == "all" -> all
            key == "favs" -> Repo.favChannels()
            key.startsWith("g:") -> Repo.channelsOfGroup(key.substring(2))
            else -> all
        }
    }

    // Canal enfocado: la vista previa arranca tras 650 ms quieto.
    var focusedIdx by remember { mutableIntStateOf(-1) }
    val focusedCh = channels.getOrNull(focusedIdx)
    LaunchedEffect(focusedCh, channels) {
        val ch = focusedCh ?: return@LaunchedEffect
        delay(650)
        if (player.mode != ZPlayer.Mode.Full) player.preview(ch, channels, focusedIdx)
    }

    val groupState = rememberLazyListState()
    val chState = rememberLazyListState()
    val groupReq = remember { FocusRequester() }
    val chReq = remember { FocusRequester() }
    var target by remember { mutableIntStateOf(-1) }

    // Cambiar de grupo: la lista de canales empieza arriba y sin canal elegido (no arranca otra vista previa).
    var groupChanges by remember { mutableIntStateOf(0) }
    fun setGroup(g: String) {
        key = g
        Repo.liveGroup = g
        focusedIdx = -1
        target = 0
        groupChanges++
    }
    LaunchedEffect(groupChanges) { if (groupChanges > 0) chState.scrollToItem(0) }

    // Grupo enfocado: se abre después de una pausa corta (para no recargar al pasar rápido).
    var focusedGroup by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedGroup) {
        val g = focusedGroup ?: return@LaunchedEffect
        delay(350)
        if (g != key) setGroup(g)
    }


    // Foco inicial: el canal que se está viendo (o el pedido); si no, el primero.
    LaunchedEffect(Nav.visit) {
        val gi = groups.indexOfFirst { it.key == key }.coerceAtLeast(0)
        groupState.scrollToItem((gi - 3).coerceAtLeast(0))
        val ci = startUrl?.let { u -> channels.indexOfFirst { it.url == u } } ?: -1
        focusChannel(if (ci >= 0) ci else 0, chState) { target = it }
        delay(80)
        runCatching { chReq.requestFocus() }
    }

    // Al salir de pantalla completa, volver al canal que quedó (pudo cambiar con CH+/CH-).
    var wasFull by remember { mutableStateOf(false) }
    LaunchedEffect(player.mode) {
        if (player.mode == ZPlayer.Mode.Full) { wasFull = true; return@LaunchedEffect }
        if (!wasFull) return@LaunchedEffect
        wasFull = false
        val u = player.channel?.url ?: return@LaunchedEffect
        val ci = channels.indexOfFirst { it.url == u }
        if (ci >= 0) {
            focusChannel(ci, chState) { target = it }
            delay(80)
            runCatching { chReq.requestFocus() }
        }
    }

    DisposableEffect(Unit) { onDispose { Nav.previewRect = Rect.Zero } }

    val groupName = groups.firstOrNull { it.key == key }?.name ?: ""
    Row(Modifier.fillMaxSize().padding(top = 26.dp, end = 30.dp)) {
        // ---- grupos ----
        Column(Modifier.width(250.dp).fillMaxHeight()) {
            T("TV en vivo", 30, Modifier.padding(start = 20.dp, bottom = 4.dp), weight = FontWeight.Bold, spacing = -0.5f)
            T("${groups.size - 2} grupos", 15, Modifier.padding(start = 20.dp, bottom = 16.dp), color = Z.Muted2)
            LazyColumn(
                Modifier.fillMaxSize().focusRestorer(),
                state = groupState,
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(groups, key = { _, g -> g.key }) { _, g ->
                    val on = g.key == key
                    ZCard(
                        onClick = { if (g.key != key) setGroup(g.key); runCatching { chReq.requestFocus() } },
                        modifier = Modifier.fillMaxWidth().height(48.dp).then(if (on) Modifier.focusRequester(groupReq) else Modifier),
                        shape = RoundedCornerShape(12.dp),
                        bg = if (on) Color(0x407C3AED) else Color.Transparent,
                        bgFocused = Z.Surface3,
                        onFocus = { if (it) focusedGroup = g.key }
                    ) { focused ->
                        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (g.key == "favs") { Ico(Icons.StarFill, Z.Yellow, 16.dp); Spacer(Modifier.width(8.dp)) }
                            T(g.name, 17, Modifier.weight(1f), color = if (on || focused) Color.White else Z.Muted, weight = if (on) FontWeight.Bold else FontWeight.SemiBold)
                            T(g.count.toString(), 14, color = if (on) Z.Lime else Z.Muted3, weight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(top = 80.dp, bottom = 40.dp).width(1.dp).fillMaxHeight().background(Z.Line))

        // ---- canales ----
        Column(Modifier.width(420.dp).fillMaxHeight().padding(start = 12.dp)) {
            T(groupName, 22, Modifier.padding(start = 8.dp, top = 8.dp), weight = FontWeight.Bold)
            T("${channels.size} canales", 15, Modifier.padding(start = 8.dp, bottom = 14.dp), color = Z.Muted2)
            if (channels.isEmpty()) {
                T(if (key == "favs") "Aún no tienes favoritos. Pulsa el botón amarillo sobre un canal para agregarlo." else "Este grupo no tiene canales.",
                    17, Modifier.padding(8.dp), color = Z.Muted, maxLines = 3, lineHeight = 1.4f)
            }
            LazyColumn(
                Modifier.fillMaxSize().focusRestorer(chReq),
                state = chState,
                contentPadding = PaddingValues(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 60.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(channels, key = { i, c -> "$i|" + c.url }) { i, ch ->
                    ChannelRow(
                        ch, playing = player.channel?.url == ch.url,
                        modifier = if (i == target) Modifier.focusRequester(chReq) else Modifier,
                        onFocus = { focusedIdx = i; target = i; Nav.focused = ch },
                        onClick = { player.playFull(ch, channels, i) },
                        extra = Epg.nowTitle(ch)
                    )
                }
            }
        }

        // ---- vista previa e información ----
        Column(Modifier.fillMaxHeight().weight(1f).padding(start = 22.dp, top = 84.dp)) {
            Box(
                Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(16.dp)).background(Z.Deep)
                    .border(1.dp, Color(0x1FB9B2D9), RoundedCornerShape(16.dp))
                    .onGloballyPositioned { Nav.previewRect = it.boundsInRoot() },
                contentAlignment = Alignment.Center
            ) {
                if (player.mode == ZPlayer.Mode.Off) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Ico(Icons.Tv, Z.Muted3, 40.dp)
                        Spacer(Modifier.height(10.dp))
                        T("La vista previa aparece aquí", 15, color = Z.Muted2)
                    }
                }
            }
            val ch = focusedCh
            if (ch != null) {
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(ch, 56.dp, 12.dp, 18)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        T(ch.name, 22, weight = FontWeight.Bold, maxLines = 2, lineHeight = 1.2f)
                        T(ch.group, 15, color = Z.Muted2)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ch.num.isNotEmpty()) Chip("CANAL ${ch.num}")
                    val q = Text.qualityTag(ch.name)
                    if (q.isNotEmpty()) Chip(q, Color(0x337C3AED), Z.Soft)
                    if (Repo.isFav(ch.url)) Chip("FAVORITO", Color(0x33FACC15), Z.Yellow)
                }
                NowNext(ch)
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Hints("OK" to "Pantalla completa", "amarillo" to "Favorito")
                Hints("◀ ▶" to "Grupos / canales", "Atrás" to "Inicio")
            }
        }
    }
}

/** Guía: lo que están dando ahora (con barra de avance) y lo que sigue. */
@Composable
private fun NowNext(ch: Channel) {
    val (cur, next) = Epg.nowNext(ch)
    if (cur == null && next == null) return
    Spacer(Modifier.height(14.dp))
    if (cur != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("AHORA", 12, color = Z.Lime, weight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            T(Text.hm(cur.start) + " - " + Text.hm(cur.stop), 13, color = Z.Muted2)
        }
        T(cur.title, 18, weight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        val f = ((Epg.now - cur.start).toFloat() / (cur.stop - cur.start)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Z.Surface3)) {
            Box(Modifier.fillMaxWidth(f).height(4.dp).background(Z.Lime))
        }
    }
    if (next != null) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("DESPUÉS", 12, color = Z.Muted3, weight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            T(Text.hm(next.start) + "  " + next.title, 14, color = Z.Muted)
        }
    }
}

private suspend fun focusChannel(i: Int, state: androidx.compose.foundation.lazy.LazyListState, setTarget: (Int) -> Unit) {
    setTarget(i)
    state.scrollToItem((i - 3).coerceAtLeast(0))
}

@Composable
fun ChannelRow(ch: Channel, playing: Boolean, modifier: Modifier = Modifier, onFocus: () -> Unit, onClick: () -> Unit, extra: String = "") {
    val fav = Repo.isFav(ch.url)
    ZCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(64.dp),
        shape = RoundedCornerShape(12.dp),
        bg = if (playing) Color(0x297C3AED) else Color.Transparent,
        bgFocused = Z.Surface2,
        onFocus = { if (it) onFocus() }
    ) { focused ->
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            T(ch.num, 15, Modifier.width(44.dp), color = if (focused) Z.Lime else Z.Muted3, weight = FontWeight.Bold)
            Logo(ch, 44.dp, 9.dp, 14)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(ch.name, 17, color = if (focused || playing) Color.White else Z.Text, weight = FontWeight.SemiBold)
                if (extra.isNotEmpty()) T(extra, 13, color = Z.Muted2)
            }
            val bad = Repo.deadLabel(ch.url)
            if (bad.isNotEmpty()) { Spacer(Modifier.width(8.dp)); T(bad, 11, color = if (bad == "LENTO") Z.Yellow else Color(0xFFFF8FA3), weight = FontWeight.Bold) }
            if (fav) { Spacer(Modifier.width(8.dp)); Ico(Icons.StarFill, Z.Yellow, 16.dp) }
            if (playing) { Spacer(Modifier.width(10.dp)); EqBars() }
        }
    }
}

/** Barritas verdes de "sonando ahora". */
@Composable
private fun EqBars() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
    val a by t.animateFloat(0.3f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(420), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0.35f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(520), androidx.compose.animation.core.RepeatMode.Reverse), label = "b")
    Row(Modifier.height(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (h in listOf(a, b, (a + b) / 2)) Box(Modifier.width(3.dp).fillMaxHeight(h).background(Z.Lime))
    }
}

@Composable
fun NoChannels() {
    val req = remember { FocusRequester() }
    LaunchedEffect(Nav.visit) { delay(60); runCatching { req.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(top = 160.dp, end = 100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (Repo.loading || Repo.updating) {
            Spinner(); Spacer(Modifier.height(18.dp))
            T("Cargando tus canales...", 30, weight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
            ZButton("Ver mis listas", { Nav.go(Screen.Lists) }, Modifier.focusRequester(req))
        } else {
            T("Todavía no hay canales", 30, weight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            T("Agrega una lista M3U para ver tus canales aquí.", 19, color = Z.Muted)
            Spacer(Modifier.height(24.dp))
            ZButton(if (Repo.lists.isEmpty()) "Agregar lista" else "Ir a mis listas",
                { Nav.go(if (Repo.lists.isEmpty()) Screen.Add else Screen.Lists) }, Modifier.focusRequester(req), primary = true)
        }
    }
}
