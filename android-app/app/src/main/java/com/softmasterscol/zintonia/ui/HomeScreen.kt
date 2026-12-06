package com.softmasterscol.zintonia.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.softmasterscol.zintonia.R
import com.softmasterscol.zintonia.data.Channel
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.Text
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.delay

private const val LEGAL = "Zintonia es solo un reproductor: no incluye canales ni listas. Agrega únicamente listas que tengas derecho a usar."

@Composable
fun HomeScreen(player: ZPlayer) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Nav.visit, Repo.channels.isEmpty()) { delay(60); runCatching { first.requestFocus() } }

    if (Repo.channels.isEmpty()) {
        EmptyHome(first)
        return
    }
    val recents = Repo.recentChannels()
    val favs = Repo.favChannels()
    val groups = Repo.groups
    val (hero, kind) = when {
        recents.isNotEmpty() -> recents[0].first to 0
        favs.isNotEmpty() -> favs[0] to 1
        else -> Repo.channels[0] to 2
    }
    val heroAt = if (kind == 0) recents[0].second else 0L

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { Hero(hero, kind, heroAt, first, player) }
        if (recents.isNotEmpty()) {
            item { RowTitle("Continuar viendo", "") }
            item {
                val chs = recents.map { it.first }
                LazyRow(contentPadding = PaddingValues(start = 30.dp, end = 60.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    itemsIndexed(recents, key = { i, r -> "r$i" + r.first.url }) { i, (ch, at) ->
                        ContinueCard(ch, at, i == 0) { player.playFull(ch, chs, i) }
                    }
                }
            }
        }
        if (favs.isNotEmpty()) {
            item { RowTitle("Canales favoritos", favs.size.toString()) }
            item {
                LazyRow(contentPadding = PaddingValues(start = 30.dp, end = 60.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(favs, key = { i, c -> "f$i" + c.url }) { i, ch ->
                        FavCard(ch) { player.playFull(ch, favs, i) }
                    }
                }
            }
        }
        item { RowTitle("Grupos", groups.size.toString()) }
        item {
            LazyRow(contentPadding = PaddingValues(start = 30.dp, end = 60.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                item { GroupTile("Todos los canales", Repo.channels.size, true) { openLive("all", null) } }
                itemsIndexed(groups.take(30), key = { _, g -> "g" + g.name }) { _, g ->
                    GroupTile(g.name, g.count, false) { openLive("g:" + g.name, null) }
                }
            }
        }
    }
}

fun openLive(key: String, url: String?) {
    Nav.liveKey = key
    Nav.liveUrl = url
    Nav.go(Screen.Live)
}

@Composable
private fun Hero(ch: Channel, kind: Int, at: Long, first: FocusRequester, player: ZPlayer) {
    val fav = Repo.isFav(ch.url)
    Box(Modifier.fillMaxWidth().height(372.dp)) {
        // Arte a la derecha: logo grande difuminado + tarjeta con el logo
        Box(Modifier.align(Alignment.TopEnd).width(640.dp).height(372.dp)) {
            if (ch.hasLogo && Build.VERSION.SDK_INT >= 31) {
                AsyncImage(
                    ch.logo, null, Modifier.offset(60.dp, (-60).dp).size(560.dp, 420.dp).blur(60.dp).alpha(0.22f),
                    contentScale = ContentScale.Crop
                )
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 104.dp, end = 70.dp).size(330.dp, 186.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Z.Purple, Color(0xFF3B2E7A))))
                    .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                T(Text.initials(ch.name), 76, color = Z.Lime, weight = FontWeight.Bold, spacing = -2f)
                if (ch.hasLogo) {
                    var ok by remember(ch.logo) { mutableStateOf(false) }
                    AsyncImage(
                        ch.logo, null,
                        Modifier.fillMaxSize().background(if (ok) Color.White else Color.Transparent).padding(horizontal = 28.dp, vertical = 18.dp),
                        contentScale = ContentScale.Fit,
                        onState = { ok = it is coil3.compose.AsyncImagePainter.State.Success }
                    )
                }
                Box(Modifier.align(Alignment.TopStart).padding(14.dp)) { Chip("EN VIVO", Z.Red, Color.White) }
            }
        }
        Column(Modifier.padding(start = 30.dp, top = 96.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(Z.Red))
                Spacer(Modifier.width(10.dp))
                T(when (kind) { 0 -> "Último canal que viste"; 1 -> "De tus favoritos"; else -> "En tu lista" }, 16, color = Z.Lime, weight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            T(ch.name, 52, Modifier.width(620.dp), weight = FontWeight.Bold, spacing = -1.5f)
            Spacer(Modifier.height(12.dp))
            val meta = buildList {
                if (ch.num.isNotEmpty()) add("Canal ${ch.num}")
                if (ch.group.isNotEmpty()) add(ch.group)
                if (kind == 0 && at > 0) add("Visto " + Text.since(at))
            }
            T(meta.joinToString("   •   "), 18, color = Color(0xFFC9C2EA))
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ZButton(if (kind == 0) "Seguir viendo" else "Ver ahora", { player.playFull(ch, listOf(ch), 0) }, Modifier.focusRequester(first), primary = true, icon = Icons.Play)
                ZButton(if (fav) "En favoritos" else "Favorito", { Nav.toggleFav(ch) }, icon = Icons.Star)
                if (ch.group.isNotEmpty()) ZButton("Ver grupo", { openLive("g:" + ch.group, ch.url) }, icon = Icons.Grid)
            }
        }
    }
}

@Composable
private fun RowTitle(title: String, count: String) {
    Row(Modifier.padding(start = 30.dp, top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
        T(title, 22, weight = FontWeight.Bold)
        if (count.isNotEmpty()) { Spacer(Modifier.width(10.dp)); T(count, 15, color = Z.Muted2, modifier = Modifier.padding(bottom = 2.dp)) }
    }
}

@Composable
private fun ContinueCard(ch: Channel, at: Long, current: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(232.dp).padding(bottom = 22.dp)) {
        ZCard(
            onClick, Modifier.size(232.dp, 130.dp), RoundedCornerShape(14.dp),
            bg = Color(0xFF1E1840), scale = 1.04f, onFocus = { if (it) Nav.focused = ch }
        ) {
            Box(Modifier.align(Alignment.Center)) { Logo(ch, 74.dp, 10.dp, 22) }
            if (current) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Z.Purple))
        }
        Spacer(Modifier.height(10.dp))
        T(ch.name, 18, Modifier.padding(horizontal = 4.dp), weight = FontWeight.SemiBold)
        T(if (at > 0) "Visto " + Text.since(at) else ch.group, 15, Modifier.padding(horizontal = 4.dp), color = Z.Muted2)
    }
}

@Composable
private fun FavCard(ch: Channel, onClick: () -> Unit) {
    ZCard(
        onClick, Modifier.padding(bottom = 22.dp).size(270.dp, 72.dp), RoundedCornerShape(14.dp),
        bg = Color(0xE61B1638), bgFocused = Z.Surface2, scale = 1.04f, onFocus = { if (it) Nav.focused = ch }
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(ch, 48.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                T(ch.name, 18, weight = FontWeight.SemiBold)
                T("${ch.num} · ${ch.group}", 15, color = Z.Muted2)
            }
        }
    }
}

@Composable
private fun GroupTile(name: String, count: Int, all: Boolean, onClick: () -> Unit) {
    val bg = if (all) Brush.linearGradient(listOf(Z.Purple, Z.PurpleDark)) else Brush.linearGradient(listOf(Color(0xFF2A2160), Color(0xFF16122E)))
    ZCard(onClick, Modifier.padding(bottom = 22.dp).size(196.dp, 100.dp), RoundedCornerShape(16.dp), scale = 1.04f) {
        Box(Modifier.fillMaxSize().background(bg).padding(horizontal = 18.dp, vertical = 14.dp)) {
            T(name, 19, weight = FontWeight.Bold, maxLines = 2, lineHeight = 1.2f)
            T("$count canales", 14, Modifier.align(Alignment.BottomStart), color = if (all) Color.White else Z.Lime, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyHome(first: FocusRequester) {
    Column(Modifier.fillMaxSize().padding(top = 110.dp, end = 100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            Repo.loading || Repo.updating -> {
                Spinner()
                Spacer(Modifier.height(18.dp))
                T(if (Repo.updating) "Actualizando tus listas..." else "Abriendo tus listas...", 34, weight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                T("Estamos cargando tus canales. Esto puede tardar unos segundos.", 20, color = Z.Muted)
                Spacer(Modifier.height(26.dp))
                ZButton("Ver mis listas", { Nav.go(Screen.Lists) }, Modifier.focusRequester(first))
            }
            Repo.lists.isNotEmpty() -> {
                T("Tus listas necesitan actualizarse", 34, weight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                T("No encontramos canales guardados. Entra a tus listas y pulsa Actualizar.", 20, color = Z.Muted)
                Spacer(Modifier.height(26.dp))
                ZButton("Ir a mis listas", { Nav.go(Screen.Lists) }, Modifier.focusRequester(first), primary = true)
            }
            else -> {
                Image(painterResource(R.drawable.logo_zintonia), null, Modifier.size(132.dp).clip(RoundedCornerShape(28.dp)))
                Spacer(Modifier.height(18.dp))
                T("Bienvenido a Zintonia", 34, weight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                T("Para empezar, agrega tu primera lista M3U con el enlace que te dio tu proveedor.", 20, Modifier.width(560.dp), color = Z.Muted, maxLines = 2, align = TextAlign.Center, lineHeight = 1.45f)
                Spacer(Modifier.height(26.dp))
                ZButton("Agregar mi primera lista", { Nav.go(Screen.Add) }, Modifier.focusRequester(first), primary = true)
                Spacer(Modifier.height(26.dp))
                T(LEGAL, 15, Modifier.width(640.dp), color = Z.Muted2, maxLines = 2, align = TextAlign.Center, lineHeight = 1.4f)
            }
        }
    }
}
