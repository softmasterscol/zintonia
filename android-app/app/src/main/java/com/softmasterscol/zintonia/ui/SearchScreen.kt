package com.softmasterscol.zintonia.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.Search
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val KEYS = ("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789").map { it.toString() }

/** Buscar: teclado en pantalla a la izquierda y resultados a la derecha. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(player: ZPlayer) {
    if (Repo.channels.isEmpty()) { NoChannels(); return }
    val q = Nav.searchQuery
    val group = Nav.searchGroup
    var result by remember { mutableStateOf<Search.Result?>(null) }
    LaunchedEffect(q, group, Repo.channels) {
        if (q.isBlank()) { result = null; return@LaunchedEffect }
        delay(140)
        val all = Repo.channels
        result = withContext(Dispatchers.Default) { Search.search(all, q, group) }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Nav.visit) { delay(60); runCatching { first.requestFocus() } }

    fun type(s: String) { if (q.length < 40) Nav.searchQuery = q + s }

    Row(
        Modifier.fillMaxSize().padding(top = 26.dp, end = 30.dp).onPreviewKeyEvent { e ->
            // Teclado físico o del celular: letras, números y borrar.
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val c = e.utf16CodePoint
            when {
                e.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DEL -> { Nav.searchQuery = q.dropLast(1); true }
                c > 0 && (Character.isLetterOrDigit(c) || c == ' '.code) -> { type(String(Character.toChars(c)).uppercase()); true }
                else -> false
            }
        }
    ) {
        // ---- teclado ----
        Column(Modifier.width(380.dp).fillMaxHeight().padding(start = 20.dp)) {
            T("Buscar", 30, weight = FontWeight.Bold, spacing = -0.5f)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(14.dp)).background(Z.Deep)
                    .border(2.dp, if (q.isEmpty()) Z.Line else Z.Purple, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ico(Icons.Search, Z.Muted2, 22.dp)
                    Spacer(Modifier.width(12.dp))
                    if (q.isEmpty()) T("Nombre del canal o grupo", 18, color = Z.Muted3)
                    else T(q + "▏", 22, weight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.focusRestorer(first), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in 0 until 6) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in 0 until 6) {
                            val k = KEYS[r * 6 + c]
                            Key(k, Modifier.size(56.dp, 46.dp).then(if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier)) { type(k) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key("Espacio", Modifier.size(118.dp, 46.dp)) { if (q.isNotEmpty() && !q.endsWith(" ")) type(" ") }
                    Key("Borrar", Modifier.size(118.dp, 46.dp)) { Nav.searchQuery = q.dropLast(1) }
                    Key("Limpiar", Modifier.size(118.dp, 46.dp)) { Nav.searchQuery = "" }
                }
            }
            if (group.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Solo en: ", 15, color = Z.Muted2)
                    T(group, 15, Modifier.weight(1f, fill = false), color = Z.Lime, weight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                ZButton("Buscar en todos", { Nav.searchGroup = "" }, height = 44.dp)
            }
        }

        // ---- resultados ----
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 30.dp, top = 84.dp)) {
            val r = result
            when {
                q.isBlank() -> Hint("Escribe con el teclado de la izquierda.", "Puedes buscar por nombre, grupo o número de canal. No importan las tildes ni los errores pequeños.")
                r == null -> Spinner(36.dp, 4.dp)
                r.items.isEmpty() -> Hint("No encontramos \"${q.trim()}\"", "Revisa lo que escribiste o prueba con menos letras.")
                else -> {
                    T(if (r.total > r.items.size) "${r.total} resultados (mostrando ${r.items.size})" else "${r.total} resultados", 15, Modifier.padding(start = 8.dp, bottom = 10.dp), color = Z.Muted2)
                    val chs = remember(r) { r.items.map { it.ch } }
                    LazyColumn(
                        Modifier.fillMaxSize().focusRestorer(),
                        contentPadding = PaddingValues(start = 6.dp, end = 10.dp, bottom = 60.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(r.items, key = { i, h -> "$i|" + h.ch.url }) { i, h ->
                            SearchRow(h, player.channel?.url == h.ch.url) { player.playFull(h.ch, chs, i) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Key(label: String, modifier: Modifier, onClick: () -> Unit) {
    ZCard(onClick, modifier, RoundedCornerShape(10.dp), bg = Color(0xE61B1638), bgFocused = Z.Purple, ring = false, scale = 1.08f) { focused ->
        T(label, if (label.length > 1) 15 else 19, Modifier.align(Alignment.Center), color = if (focused) Color.White else Z.Text,
            weight = FontWeight.SemiBold, align = TextAlign.Center)
    }
}

@Composable
private fun Hint(title: String, text: String) {
    Column(Modifier.padding(start = 8.dp, top = 30.dp)) {
        T(title, 24, weight = FontWeight.Bold, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        T(text, 17, Modifier.width(520.dp), color = Z.Muted, maxLines = 3, lineHeight = 1.45f)
    }
}

@Composable
private fun SearchRow(h: Search.Hit, playing: Boolean, onClick: () -> Unit) {
    val ch = h.ch
    val name: AnnotatedString = remember(h) {
        buildAnnotatedString {
            append(ch.name)
            for (r in h.ranges) {
                val s = r.first.coerceIn(0, ch.name.length)
                val e = (r.last + 1).coerceIn(s, ch.name.length)
                if (e > s) addStyle(SpanStyle(color = Z.Lime, fontWeight = FontWeight.Bold), s, e)
            }
        }
    }
    ZCard(
        onClick, Modifier.fillMaxWidth().height(64.dp), RoundedCornerShape(12.dp),
        bg = if (playing) Color(0x297C3AED) else Color.Transparent, bgFocused = Z.Surface2,
        onFocus = { if (it) Nav.focused = ch }
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(ch, 44.dp, 9.dp, 14)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(name, 17, weight = FontWeight.SemiBold)
                T(listOf(ch.num, ch.group).filter { it.isNotEmpty() }.joinToString("  ·  "), 13, color = Z.Muted2)
            }
            if (Repo.isFav(ch.url)) Ico(Icons.StarFill, Z.Yellow, 16.dp)
        }
    }
}
