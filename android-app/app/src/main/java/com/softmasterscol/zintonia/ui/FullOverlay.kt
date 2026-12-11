package com.softmasterscol.zintonia.ui

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.softmasterscol.zintonia.data.Epg
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.Text
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.delay

/** Capa sobre el video en pantalla completa: información del canal, panel de canales y teclas del control. */
@Composable
fun FullOverlay(player: ZPlayer) {
    var hudAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var hud by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf(false) }
    var sel by remember { mutableIntStateOf(player.index) }
    var num by remember { mutableStateOf("") }
    val openedAt = remember { System.currentTimeMillis() }
    val panelState = rememberLazyListState()

    fun showHud() { hud = true; hudAt = System.currentTimeMillis() }

    // La información se oculta sola a los 5 segundos.
    LaunchedEffect(hudAt) { delay(5000); hud = false }
    // Al cambiar de canal se muestra la información.
    LaunchedEffect(player.channel?.url) { showHud() }
    // Número escrito con el control: se cambia solo tras 1,8 s.
    LaunchedEffect(num) {
        if (num.isEmpty()) return@LaunchedEffect
        delay(1800)
        goNumber(player, num); num = ""
    }

    fun openPanel() {
        sel = player.index.coerceIn(0, (player.list.size - 1).coerceAtLeast(0))
        panel = true
        hud = false
    }

    DisposableEffect(Unit) {
        Nav.fullKeys = keys@{ e ->
            if (e.action != KeyEvent.ACTION_DOWN) return@keys true
            val code = e.keyCode
            val isOk = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isOk && (e.repeatCount > 0 || System.currentTimeMillis() - openedAt < 600)) return@keys true

            if (panel) {
                val n = player.list.size
                when (code) {
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_LEFT -> panel = false
                    KeyEvent.KEYCODE_DPAD_UP -> if (n > 0) sel = (sel - 1 + n) % n
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (n > 0) sel = (sel + 1) % n
                    KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_CHANNEL_UP -> if (n > 0) sel = (sel - 8).coerceAtLeast(0)
                    KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> if (n > 0) sel = (sel + 8).coerceAtMost(n - 1)
                    KeyEvent.KEYCODE_PROG_YELLOW -> player.list.getOrNull(sel)?.let { Nav.toggleFav(it) }
                    else -> if (isOk) {
                        if (sel != player.index || player.failed) player.switchTo(sel)
                        panel = false
                    }
                }
                return@keys true
            }

            val digit = when (code) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
                else -> -1
            }
            if (digit >= 0) { if (num.length < 5) num += digit; return@keys true }
            if (num.isNotEmpty() && isOk) { goNumber(player, num); num = ""; return@keys true }
            if (num.isNotEmpty() && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DEL)) { num = ""; return@keys true }

            when (code) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_PROG_RED -> {
                    if (e.repeatCount == 0) {
                        if (Nav.screen == Screen.Live && !player.failed) player.toPreview() else player.stop()
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> player.zap(1)
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> player.zap(-1)
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PROG_GREEN -> { if (e.repeatCount == 0) Nav.toast(player.cycleAspect()) }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PROG_BLUE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE -> openPanel()
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { player.setPaused(!player.userPaused); showHud() }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { player.setPaused(true); showHud() }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { player.setPaused(false); showHud() }
                KeyEvent.KEYCODE_PROG_YELLOW -> { if (e.repeatCount == 0) player.channel?.let { Nav.toggleFav(it) } }
                KeyEvent.KEYCODE_INFO -> if (hud) hud = false else showHud()
                else -> if (isOk) {
                    if (player.failed) player.retryNow() else if (!hud) showHud() else openPanel()
                }
            }
            true
        }
        onDispose { Nav.fullKeys = null }
    }

    // Mantener visible el canal elegido del panel.
    LaunchedEffect(panel, sel) {
        if (!panel) return@LaunchedEffect
        val info = panelState.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty() || sel <= visible.first().index || sel >= visible.last().index) {
            panelState.scrollToItem((sel - 4).coerceAtLeast(0))
        }
    }

    // Pantalla táctil (radios de carro, celulares): tocar = lo mismo que OK;
    // deslizar hacia arriba o abajo = cambiar de canal. Atrás sale como siempre.
    var dragY by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    when {
                        panel -> panel = false
                        player.failed -> player.retryNow()
                        !hud -> showHud()
                        else -> openPanel()
                    }
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragY = 0f },
                    onDragEnd = {
                        if (!panel && kotlin.math.abs(dragY) > 120f) player.zap(if (dragY < 0) 1 else -1)
                        dragY = 0f
                    },
                    onVerticalDrag = { _, dy -> dragY += dy }
                )
            }
    ) {
        // ---- información inferior ----
        AnimatedVisibility(hud && !panel, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Hud(player)
        }
        // ---- número escrito ----
        if (num.isNotEmpty()) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 50.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xD90C0A1A)).padding(horizontal = 26.dp, vertical = 12.dp)
            ) { T(num, 56, color = Z.Lime, weight = FontWeight.Bold) }
        }
        // ---- pausa ----
        if (player.userPaused && !panel) {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp)).background(Color(0xC70C0A1A)).padding(horizontal = 28.dp, vertical = 16.dp)) {
                T("En pausa", 26, weight = FontWeight.Bold)
            }
        }
        // ---- panel de canales ----
        AnimatedVisibility(
            panel, Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()
        ) {
            Column(
                Modifier.width(440.dp).fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(Color(0xCC0C0A1A), Color(0xF20C0A1A))))
                    .padding(top = 30.dp, start = 22.dp, end = 22.dp)
            ) {
                T("Canales", 24, weight = FontWeight.Bold)
                T("${player.list.size} en esta lista", 14, Modifier.padding(bottom = 12.dp), color = Z.Muted2)
                LazyColumn(Modifier.weight(1f), state = panelState, contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(player.list, key = { i, c -> "$i|" + c.url }) { i, ch ->
                        val on = i == sel
                        val playing = i == player.index && ch.url == player.channel?.url
                        Row(
                            Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(12.dp))
                                // Toque puro (no "clickable"): así la fila no se vuelve enfocable con el control del TV.
                                .pointerInput(i) {
                                    detectTapGestures {
                                        sel = i
                                        if (i != player.index || player.failed) player.switchTo(i)
                                        panel = false
                                    }
                                }
                                .background(if (on) Z.Surface3 else if (playing) Color(0x337C3AED) else Color.Transparent)
                                .then(if (on) Modifier.border(2.dp, Z.Lime, RoundedCornerShape(12.dp)) else Modifier)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            T(ch.num, 14, Modifier.width(40.dp), color = if (on) Z.Lime else Z.Muted3, weight = FontWeight.Bold)
                            Logo(ch, 40.dp, 8.dp, 13)
                            Spacer(Modifier.width(12.dp))
                            T(ch.name, 17, Modifier.weight(1f), color = if (on) Color.White else Z.Text, weight = FontWeight.SemiBold)
                            if (Repo.isFav(ch.url)) Ico(Icons.StarFill, Z.Yellow, 15.dp)
                            if (playing) { Spacer(Modifier.width(8.dp)); T("AHORA", 12, color = Z.Lime, weight = FontWeight.Bold) }
                        }
                    }
                }
                Box(Modifier.padding(vertical = 14.dp)) { Hints("OK" to "Ver", "◀" to "Cerrar", "amarillo" to "Favorito") }
            }
        }
    }
}

@Composable
private fun Hud(player: ZPlayer) {
    val ch = player.channel ?: return
    var clock by remember { mutableStateOf(Text.clock()) }
    LaunchedEffect(Unit) { while (true) { clock = Text.clock(); delay(20_000) } }
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0x000C0A1A), Color(0xE60C0A1A))))
            .padding(start = 50.dp, end = 50.dp, top = 70.dp, bottom = 32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(ch, 84.dp, 14.dp, 24)
            Spacer(Modifier.width(22.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("EN VIVO", Z.Red, Color.White)
                    if (ch.num.isNotEmpty()) Chip("CANAL ${ch.num}")
                    val h = player.videoHeight
                    val q = when {
                        h >= 2000 -> "4K"; h >= 1000 -> "FHD"; h >= 700 -> "HD"; h > 0 -> "SD"
                        else -> Text.qualityTag(ch.name)
                    }
                    if (q.isNotEmpty()) Chip(q, Color(0x337C3AED), Z.Soft)
                    if (Repo.isFav(ch.url)) Chip("FAVORITO", Color(0x33FACC15), Z.Yellow)
                }
                Spacer(Modifier.height(8.dp))
                T(ch.name, 34, weight = FontWeight.Bold, spacing = -0.5f)
                T(ch.group, 17, color = Z.Muted)
                val (cur, next) = Epg.nowNext(ch)
                if (cur != null) {
                    Spacer(Modifier.height(6.dp))
                    T("Ahora: " + cur.title + "  (" + Text.hm(cur.start) + " - " + Text.hm(cur.stop) + ")", 18, color = Z.Lime, weight = FontWeight.SemiBold)
                }
                if (next != null) T("Después: " + Text.hm(next.start) + "  " + next.title, 16, color = Z.Muted2)
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    T(clock.time, 34, color = Z.Lime, weight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    T(clock.ampm, 15, Modifier.padding(bottom = 5.dp), color = Z.Lime, weight = FontWeight.SemiBold)
                }
                T("${player.index + 1} de ${player.list.size}", 15, color = Z.Muted2)
            }
        }
        Spacer(Modifier.height(18.dp))
        Hints("▲ ▼" to "Cambiar canal", "OK" to "Canales", "◀" to "Formato", "0-9" to "Número", "amarillo" to "Favorito", "Atrás" to "Salir")
    }
}

/** Ir al canal por número: primero en la lista actual y si no, en todos los canales. */
private fun goNumber(player: ZPlayer, num: String) {
    val n = num.trimStart('0').ifEmpty { "0" }
    fun match(c: com.softmasterscol.zintonia.data.Channel) = c.num.trimStart('0').ifEmpty { "0" } == n
    val i = player.list.indexOfFirst(::match)
    if (i >= 0) { player.switchTo(i); return }
    val all = Repo.channels
    val j = all.indexOfFirst(::match)
    if (j >= 0) { player.playFull(all[j], all, j); return }
    Nav.toast("No hay canal $num")
}
