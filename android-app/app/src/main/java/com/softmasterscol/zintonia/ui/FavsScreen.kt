package com.softmasterscol.zintonia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.delay

/** Favoritos: lista de canales marcados con el botón amarillo. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FavsScreen(player: ZPlayer) {
    val favs = remember(Repo.favs, Repo.channels) { Repo.favChannels() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Nav.visit, favs.isEmpty()) { delay(60); runCatching { first.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 26.dp, end = 360.dp)) {
        T("Favoritos", 30, weight = FontWeight.Bold, spacing = -0.5f)
        T(if (favs.isEmpty()) "" else "${favs.size} canales", 15, Modifier.padding(bottom = 18.dp), color = Z.Muted2)
        if (favs.isEmpty()) {
            Spacer(Modifier.height(30.dp))
            T("Aún no tienes favoritos", 26, weight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            T("En cualquier canal pulsa el botón amarillo del control para guardarlo aquí. También puedes usar el botón Favorito en Inicio.",
                18, Modifier.width(620.dp), color = Z.Muted, maxLines = 3, lineHeight = 1.45f)
            Spacer(Modifier.height(24.dp))
            ZButton("Ir a TV en vivo", { Nav.go(Screen.Live) }, Modifier.focusRequester(first), primary = true, icon = Icons.Tv)
            return@Column
        }
        Hints("OK" to "Ver", "amarillo" to "Quitar de favoritos")
        Spacer(Modifier.height(14.dp))
        LazyColumn(
            Modifier.fillMaxSize().focusRestorer(first),
            contentPadding = PaddingValues(bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(favs, key = { i, c -> "$i|" + c.url }) { i, ch ->
                ChannelRow(
                    ch, playing = false,
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                    onFocus = { Nav.focused = ch },
                    onClick = { player.playFull(ch, favs, i) },
                    extra = ch.group
                )
            }
        }
    }
}
