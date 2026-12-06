package com.softmasterscol.zintonia.ui

import android.app.Activity
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.Text
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.delay

/** Pantalla principal: fondo, menú lateral, barra superior, la pantalla actual y el video. */
@Composable
fun ZintoniaApp(player: ZPlayer) {
    val screen = Nav.screen
    val full = player.mode == ZPlayer.Mode.Full

    // La vista previa solo vive en TV en vivo.
    LaunchedEffect(screen) {
        if (screen != Screen.Live && player.mode == ZPlayer.Mode.Preview) player.stop()
    }

    Box(Modifier.fillMaxSize().background(Z.Bg)) {
        // Brillo morado de la marca en las esquinas izquierdas
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(Color(0x4D7C3AED), Color(0x007C3AED)), center = androidx.compose.ui.geometry.Offset(0f, 0f), radius = 900f)
            )
        )
        Box(Modifier.fillMaxSize().padding(start = 100.dp)) {
            when (screen) {
                Screen.Home -> HomeScreen(player)
                Screen.Live -> LiveScreen(player)
                Screen.Search -> SearchScreen(player)
                Screen.Favs -> FavsScreen(player)
                Screen.Lists -> ListsScreen()
                Screen.Add -> AddScreen()
            }
        }
        TopBar()
        Sidebar()
        VideoLayer(player)
        if (full) FullOverlay(player)
        Toast()
    }
}

/* ---------- teclas que maneja la app antes que la pantalla ---------- */

fun handleKey(e: KeyEvent, player: ZPlayer, activity: Activity): Boolean {
    val code = e.keyCode
    if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE ||
        code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_POWER
    ) return false
    if (player.mode == ZPlayer.Mode.Full) {
        Nav.fullKeys?.let { return it(e) }
        return false
    }
    val down = e.action == KeyEvent.ACTION_DOWN
    when (code) {
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
            if (down && e.repeatCount == 0) {
                if (Nav.back?.invoke() == true) return true
                when (Nav.screen) {
                    Screen.Home -> activity.finish()
                    Screen.Add -> Nav.go(Screen.Lists)
                    else -> Nav.go(Screen.Home)
                }
            }
            return true
        }
        KeyEvent.KEYCODE_PROG_YELLOW -> {
            if (down && e.repeatCount == 0) Nav.focused?.let { Nav.toggleFav(it) }
            return true
        }
    }
    return false
}

/* ---------- menú lateral flotante ---------- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Sidebar() {
    val active = if (Nav.screen == Screen.Add) Screen.Lists else Nav.screen
    val reqs = remember { Screen.entries.associateWith { FocusRequester() } }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.offset(18.dp, 150.dp).width(68.dp)
                .clip(RoundedCornerShape(34.dp))
                .background(Color(0xD11B1638))
                .border(1.dp, Color(0x1AB9B2D9), RoundedCornerShape(34.dp))
                .padding(top = 14.dp, bottom = 10.dp)
                .focusRestorer(reqs.getValue(active)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(com.softmasterscol.zintonia.R.drawable.logo_zintonia), null,
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
            )
            Sep()
            NavItem(Screen.Search, Icons.Search, active, reqs.getValue(Screen.Search))
            NavItem(Screen.Home, Icons.Home, active, reqs.getValue(Screen.Home))
            NavItem(Screen.Live, Icons.Tv, active, reqs.getValue(Screen.Live))
            NavItem(Screen.Favs, Icons.Star, active, reqs.getValue(Screen.Favs))
            Sep()
            NavItem(Screen.Lists, Icons.List, active, reqs.getValue(Screen.Lists))
        }
        T("v" + com.softmasterscol.zintonia.BuildConfig.VERSION_NAME, 12, Modifier.align(Alignment.BottomStart).padding(start = 30.dp, bottom = 18.dp), color = Z.Muted3)
    }
}

@Composable
private fun Sep() {
    Box(Modifier.padding(vertical = 8.dp).width(30.dp).height(1.dp).background(Color(0x38B9B2D9)))
}

@Composable
private fun NavItem(s: Screen, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Screen, req: FocusRequester) {
    val on = s == active
    Box {
        ZCard(
            onClick = { Nav.go(s) },
            modifier = Modifier.padding(bottom = 6.dp).size(48.dp).focusRequester(req),
            shape = RoundedCornerShape(14.dp),
            bg = if (on) Z.Purple else Color.Transparent,
            bgFocused = if (on) Z.Purple else Z.Surface3
        ) { focused ->
            Ico(icon, if (on || focused) Color.White else Z.Muted, 24.dp, Modifier.align(Alignment.Center))
        }
        if (on) Box(Modifier.offset(58.dp, 21.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(Z.Lime))
    }
}

/* ---------- barra superior: listas, hora y fecha ---------- */

@Composable
private fun TopBar() {
    var clock by remember { mutableStateOf(Text.clock()) }
    LaunchedEffect(Unit) {
        while (true) { clock = Text.clock(); delay(20_000) }
    }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 36.dp)) {
            val lists = Repo.lists
            if (lists.isNotEmpty()) {
                Row(
                    Modifier.padding(top = 4.dp, end = 22.dp).height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(Color(0xD11B1638)).border(1.dp, Color(0x1FB9B2D9), RoundedCornerShape(12.dp))
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Ico(Icons.Layers, Z.Lime, 18.dp)
                    Spacer(Modifier.width(10.dp))
                    T(if (lists.size == 1) lists[0].name else "${lists.size} listas", 16, weight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    T("${Repo.channels.size} canales", 16, color = Z.Muted2)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    T(clock.time, 38, color = Z.Lime, weight = FontWeight.Bold, spacing = -1f)
                    Spacer(Modifier.width(4.dp))
                    T(clock.ampm, 16, color = Z.Lime, weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                }
                T(clock.date, 15, color = Z.Muted)
            }
        }
    }
}

/* ---------- video: recuadro de la vista previa o pantalla completa ---------- */

@Composable
private fun VideoLayer(player: ZPlayer) {
    if (player.mode == ZPlayer.Mode.Off) return
    val full = player.mode == ZPlayer.Mode.Full
    val rect = Nav.previewRect
    if (!full && rect.width <= 0f) return
    val d = LocalDensity.current
    val mod = if (full) Modifier.fillMaxSize() else with(d) {
        Modifier.offset { IntOffset(rect.left.toInt(), rect.top.toInt()) }
            .size(rect.width.toDp(), rect.height.toDp())
    }
    Box(mod.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setKeepContentOnPlayerReset(true)
                    isFocusable = false
                    isFocusableInTouchMode = false
                }
            },
            update = { v ->
                if (v.player !== player.exo) v.player = player.exo
                v.resizeMode = player.resizeMode
                v.keepScreenOn = player.mode != ZPlayer.Mode.Off
            },
            modifier = Modifier.fillMaxSize()
        )
        StatusOverlay(player, small = !full)
    }
}

/** Mensajes sobre el video: cargando, reconectando, error. */
@Composable
fun StatusOverlay(player: ZPlayer, small: Boolean) {
    val st = player.status
    val text = when (st) {
        is ZPlayer.Status.Loading -> "Cargando ${player.channel?.name ?: ""}..."
        is ZPlayer.Status.Buffering -> "Cargando..."
        is ZPlayer.Status.Retrying -> "${st.message} Reconectando (intento ${st.attempt} de ${st.max})..."
        is ZPlayer.Status.Failed -> st.message
        else -> return
    }
    val busy = st !is ZPlayer.Status.Failed
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.then(if (small) Modifier.padding(16.dp) else Modifier.width(620.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xC70C0A1A)).padding(horizontal = 26.dp, vertical = 20.dp)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (busy) { Spinner(if (small) 30.dp else 44.dp, if (small) 4.dp else 5.dp); Spacer(Modifier.height(12.dp)) }
            T(text, if (small) 16 else 22, weight = FontWeight.SemiBold, maxLines = 4, align = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 1.35f)
        }
    }
}

/* ---------- avisos cortos ---------- */

@Composable
private fun Toast() {
    val msg = Nav.toast ?: return
    val id = Nav.toastId
    LaunchedEffect(id) { delay(2600); if (Nav.toastId == id) Nav.toast = null }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.padding(bottom = 30.dp).width(460.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF3B2E7A))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) { T(msg, 18, color = Color.White, weight = FontWeight.SemiBold, maxLines = 2, align = androidx.compose.ui.text.style.TextAlign.Center) }
    }
}
