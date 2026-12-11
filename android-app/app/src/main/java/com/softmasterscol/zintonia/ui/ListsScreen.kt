package com.softmasterscol.zintonia.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softmasterscol.zintonia.data.Checker
import com.softmasterscol.zintonia.data.Epg
import com.softmasterscol.zintonia.data.ListError
import com.softmasterscol.zintonia.data.M3uList
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.Verdict
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LEGAL = "Zintonia es solo un reproductor: no incluye canales ni listas. Agrega únicamente listas que tengas derecho a usar."

private fun ago(ts: Long): String {
    if (ts <= 0) return "sin actualizar"
    val m = Math.round((System.currentTimeMillis() - ts) / 60000.0)
    return when {
        m < 1 -> "actualizada ahora"
        m < 60 -> "actualizada hace $m min"
        m < 1440 -> "actualizada hace ${Math.round(m / 60.0)} h"
        else -> "actualizada hace ${Math.round(m / 1440.0)} d"
    }
}

/* ---------- Mis listas ---------- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ListsScreen() {
    val lists = Repo.lists
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var busy by remember { mutableStateOf<String?>(null) }
    var armed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Nav.visit) { delay(60); runCatching { first.requestFocus() } }

    fun refresh(l: M3uList) {
        if (busy != null) return
        busy = l.id
        Nav.toast("Actualizando ${l.name}...")
        scope.launch {
            try {
                val n = Repo.download(l)
                Nav.toast("$n canales actualizados")
            } catch (e: ListError) {
                Nav.toast(e.message ?: "No se pudo actualizar la lista.")
            } catch (e: Exception) {
                Nav.toast("No se pudo actualizar la lista.")
            } finally { busy = null }
        }
    }

    Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 26.dp, end = 360.dp)) {
        T("Mis listas", 30, weight = FontWeight.Bold, spacing = -0.5f)
        T("${lists.size} ${if (lists.size == 1) "lista" else "listas"}  ·  ${Repo.channels.size} canales", 15, Modifier.padding(bottom = 18.dp), color = Z.Muted2)
        ZButton("Agregar lista", { Nav.go(Screen.Add) }, Modifier.focusRequester(first), primary = true, icon = Icons.Plus)
        Spacer(Modifier.height(18.dp))
        if (lists.isEmpty()) {
            T("Aún no tienes listas. Agrega la primera con el enlace de tu proveedor.", 18, color = Z.Muted, maxLines = 2)
            Spacer(Modifier.height(14.dp))
            GuideCard()
        } else {
            LazyColumn(
                Modifier.weight(1f, fill = false).focusRestorer(),
                contentPadding = PaddingValues(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "revisar") { CheckCard() }
                item(key = "guia") { GuideCard() }
                itemsIndexed(lists, key = { _, l -> l.id }) { _, l ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xE61B1638))
                            .border(1.dp, Z.Line, RoundedCornerShape(16.dp)).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x407C3AED)), contentAlignment = Alignment.Center) {
                            Ico(Icons.Layers, Z.Lime, 24.dp)
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            T(l.name, 20, weight = FontWeight.Bold)
                            Row {
                                T("${l.count} canales", 15, color = Z.Lime, weight = FontWeight.SemiBold)
                                T("  ·  " + ago(l.updated), 15, color = Z.Muted2)
                            }
                            T(l.url, 13, color = Z.Muted3)
                        }
                        Spacer(Modifier.width(12.dp))
                        ZButton(if (busy == l.id) "Actualizando..." else "Actualizar", { refresh(l) }, height = 46.dp)
                        Spacer(Modifier.width(10.dp))
                        ZButton(if (armed == l.id) "Confirmar" else "Quitar", {
                            if (armed != l.id) armed = l.id
                            else {
                                armed = null
                                Repo.removeList(l.id)
                                Nav.toast("Lista quitada")
                                runCatching { first.requestFocus() }
                            }
                        }, danger = true, height = 46.dp)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        T(LEGAL, 14, Modifier.width(700.dp), color = Z.Muted3, maxLines = 2, lineHeight = 1.4f)
    }
}

/* ---------- Revisar canales ---------- */

@Composable
private fun CheckCard() {
    val shape = RoundedCornerShape(16.dp)
    val scope = rememberCoroutineScope()
    var armPurge by remember { mutableStateOf(false) }
    var purging by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Color(0xE61B1638)).border(1.dp, Z.Line, shape).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Revisar canales", 20, weight = FontWeight.Bold)
                val dead = Repo.dead
                val info = when {
                    Checker.running -> "Probando ${Checker.done} de ${Checker.total}...  Funcionan: ${Checker.alive}  ·  Con fallas: ${Checker.failed}" +
                        Checker.summary().let { if (it.isEmpty()) "" else " ($it)" }
                    Repo.lastCheck > 0 -> "Última revisión ${ago(Repo.lastCheck).removePrefix("actualizada ")}  ·  " +
                        (if (dead.isEmpty()) "todos funcionaban" else Checker.summary(dead.values.groupingBy { l -> Verdict.entries.firstOrNull { it.label == l } ?: Verdict.DEAD }.eachCount()) +
                            if (Repo.hideDead) " (ocultos)" else "")
                    else -> "Prueba cada canal: que llegue video de verdad, a tiempo y sin congelarse. Tarda unos minutos."
                }
                T(info, 15, color = if (Checker.running) Z.Lime else Z.Muted2, maxLines = 2)
            }
            Spacer(Modifier.width(12.dp))
            if (Checker.running) {
                ZButton("Detener", { Checker.stop() }, danger = true, height = 46.dp)
            } else {
                ZButton("Revisar ahora", {
                    Nav.toast("Revisando canales...")
                    Checker.start { ok, bad, stopped ->
                        Nav.toast((if (stopped) "Revisión detenida: " else "Listo: ") + "$ok funcionan, $bad con fallas")
                    }
                }, primary = true, height = 46.dp)
            }
            Spacer(Modifier.width(10.dp))
            ZButton(if (Repo.hideDead) "Mostrar todos" else "Ocultar los que fallan", { Repo.toggleHideDead(!Repo.hideDead) }, height = 46.dp)
        }
        // Eliminar de raíz: lo que falla sale de las listas y no vuelve al actualizarlas.
        val purgeable = Repo.dead.count { it.value != Verdict.SLOW.label }
        if (!Checker.running && (purgeable > 0 || Repo.removed.isNotEmpty())) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (purgeable > 0) {
                    ZButton(if (purging) "Eliminando..." else if (armPurge) "Confirmar: eliminar $purgeable" else "Eliminar los que fallan ($purgeable)", {
                        if (purging) return@ZButton
                        if (!armPurge) { armPurge = true; return@ZButton }
                        armPurge = false; purging = true
                        scope.launch {
                            val n = Repo.purgeDead()
                            purging = false
                            Nav.toast("$n canales eliminados de tus listas")
                        }
                    }, danger = true, height = 44.dp)
                    Spacer(Modifier.width(10.dp))
                }
                if (Repo.removed.isNotEmpty()) {
                    ZButton(if (purging) "Recuperando..." else "Recuperar eliminados (${Repo.removed.size})", {
                        if (purging) return@ZButton
                        purging = true
                        scope.launch {
                            Repo.restoreRemoved()
                            purging = false
                            Nav.toast("Listas descargadas otra vez con todos sus canales")
                        }
                    }, height = 44.dp)
                }
            }
            T("Los lentos no se eliminan: dependen de tu internet. Los eliminados no vuelven al actualizar las listas.", 13, Modifier.padding(top = 8.dp), color = Z.Muted3, maxLines = 2)
        }
        if (Checker.running && Checker.total > 0) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Z.Surface3)) {
                Box(Modifier.fillMaxWidth(Checker.done.toFloat() / Checker.total).height(6.dp).background(Z.Lime))
            }
            Spacer(Modifier.height(6.dp))
            T(Checker.current, 13, color = Z.Muted3)
        }
    }
}

/* ---------- Guía de programación ---------- */

@Composable
private fun GuideCard() {
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xE61B1638)).border(1.dp, Z.Line, shape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Guía de programación", 20, weight = FontWeight.Bold)
                val info = when {
                    Epg.busy -> "Descargando la guía..."
                    Epg.sources.isEmpty() -> "Sin guía. Agrégala con \"Agregar lista\" y el enlace .xml o .xml.gz."
                    Epg.channelCount == 0 -> "La guía aún no se ha descargado."
                    else -> "${Epg.channelCount} canales con programación  ·  " + ago(Epg.updated)
                }
                T(info, 15, color = if (Epg.busy) Z.Lime else Z.Muted2, maxLines = 2)
            }
            if (Epg.sources.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                ZButton(if (Epg.busy) "Actualizando..." else "Actualizar guía", {
                    scope.launch { Epg.refresh(force = true); Nav.toast("Guía actualizada") }
                }, height = 46.dp)
            }
        }
        for (u in Epg.sources) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(u, 13, Modifier.weight(1f), color = Z.Muted3)
                Spacer(Modifier.width(10.dp))
                var confirm by remember(u) { mutableStateOf(false) }
                ZButton(if (confirm) "Confirmar" else "Quitar", {
                    if (!confirm) confirm = true else scope.launch { Epg.removeSource(u); Nav.toast("Guía quitada") }
                }, danger = true, height = 40.dp)
            }
        }
    }
}

/* ---------- Agregar lista ---------- */

@Composable
fun AddScreen() {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("Mi lista") }
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var statusKind by remember { mutableStateOf(0) } // 0 normal, 1 error, 2 bien
    var saving by remember { mutableStateOf(false) }
    val nameReq = remember { FocusRequester() }
    val urlReq = remember { FocusRequester() }
    val saveReq = remember { FocusRequester() }
    LaunchedEffect(Nav.visit) { delay(60); runCatching { nameReq.requestFocus() } }

    fun save() {
        if (saving) return
        val u = url.trim()
        if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(u)) {
            status = "El enlace debe empezar por http:// o https://"; statusKind = 1
            return
        }
        saving = true
        status = "Descargando la lista, puede tardar unos segundos..."; statusKind = 0
        scope.launch {
            // Una guía de programación (EPG) se guarda como guía, no como lista.
            suspend fun saveGuide() {
                status = "Es una guía de programación. Descargándola..."; statusKind = 0
                val n = Epg.addSource(u)
                status = "Guía guardada: programación de $n canales."; statusKind = 2
                Nav.toast("Guía de programación agregada")
                delay(1200)
                Nav.go(Screen.Lists)
            }
            try {
                if (Epg.isGuideUrl(u)) saveGuide()
                else try {
                    val n = Repo.addList(name.trim(), u)
                    status = "Listo: $n canales cargados."; statusKind = 2
                    Nav.toast("$n canales cargados")
                    delay(900)
                    Nav.go(Screen.Home)
                } catch (e: ListError) {
                    if (e.guide) saveGuide() else throw e
                }
            } catch (e: ListError) {
                status = e.message ?: "No se pudo cargar la lista."; statusKind = 1
            } catch (e: Exception) {
                status = "No se pudo cargar la lista."; statusKind = 1
            } finally { saving = false }
        }
    }

    Row(Modifier.fillMaxSize().padding(start = 20.dp, top = 26.dp, end = 300.dp)) {
        Column(Modifier.width(560.dp)) {
            T("Agregar una lista", 30, weight = FontWeight.Bold, spacing = -0.5f)
            T("Lista M3U o guía de programación (EPG)", 15, Modifier.padding(bottom = 18.dp), color = Z.Muted2)
            T("Escribe un nombre y el enlace (URL) de tu lista. Pulsa OK sobre un campo para abrir el teclado.", 17, color = Z.Muted, maxLines = 2, lineHeight = 1.4f)
            Spacer(Modifier.height(18.dp))
            T("Nombre de la lista", 15, Modifier.padding(bottom = 6.dp), color = Z.Muted, weight = FontWeight.SemiBold)
            Field(name, { name = it }, "Mi lista", KeyboardType.Text, nameReq) { runCatching { urlReq.requestFocus() } }
            Spacer(Modifier.height(14.dp))
            T("Enlace de la lista M3U o de la guía", 15, Modifier.padding(bottom = 6.dp), color = Z.Muted, weight = FontWeight.SemiBold)
            Field(url, { url = it }, "http://...", KeyboardType.Uri, urlReq, down = saveReq) { runCatching { saveReq.requestFocus() } }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ZButton(if (saving) "Guardando..." else "Guardar lista", { save() }, Modifier.focusRequester(saveReq), primary = true)
                ZButton("Cancelar", { Nav.go(Screen.Lists) })
            }
            if (status.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (saving) { Spinner(22.dp, 3.dp); Spacer(Modifier.width(10.dp)) }
                    T(status, 17, color = when (statusKind) { 1 -> Color(0xFFFF8FA3); 2 -> Z.Lime; else -> Z.Text }, weight = FontWeight.SemiBold, maxLines = 3)
                }
            }
            Spacer(Modifier.height(20.dp))
            T(LEGAL, 14, color = Z.Muted3, maxLines = 2, lineHeight = 1.4f)
        }
        Column(Modifier.padding(start = 40.dp, top = 100.dp).width(300.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Aside("¿Dónde está el enlace?", "Te lo da tu proveedor. Suele terminar en .m3u o .m3u8.")
            Aside("Varias listas", "Puedes agregar más de una: sus canales se juntan en TV en vivo.")
            Aside("Guía de programación", "Si el enlace es una guía (.xml o .xml.gz), se guarda como guía y verás qué están dando en cada canal.")
        }
    }
}

@Composable
private fun Aside(title: String, text: String) {
    Column {
        T(title, 17, weight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        T(text, 15, color = Z.Muted, maxLines = 3, lineHeight = 1.4f)
    }
}

/**
 * Campo de texto para TV: con el control se enfoca como un botón; al pulsar OK
 * se abre el teclado. Así las flechas no se quedan atrapadas dentro del campo.
 */
@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String, type: KeyboardType, req: FocusRequester, down: FocusRequester? = null, onDone: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val edit = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.dp)

    fun finish() {
        editing = false
        kb?.hide()
    }

    if (editing) {
        DisposableEffect(Unit) {
            Nav.back = { finish(); runCatching { req.requestFocus() }; true }
            onDispose { Nav.back = null }
        }
        LaunchedEffect(Unit) { delay(30); runCatching { edit.requestFocus() }; kb?.show() }
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth().height(56.dp).focusRequester(edit)
                // Si el teclado se cerró con Atrás, las flechas arriba/abajo salen del campo
                // en vez de quedarse atrapadas en él.
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) false
                    else when (e.key) {
                        Key.DirectionDown -> { finish(); onDone(); true }
                        Key.DirectionUp -> { finish(); runCatching { req.requestFocus() }; true }
                        else -> false
                    }
                }
                .clip(shape).background(Z.Deep, shape)
                .border(3.dp, Z.Lime, shape).padding(horizontal = 16.dp, vertical = 15.dp),
            textStyle = TextStyle(color = Z.Text, fontSize = 19.sp, fontFamily = Inter),
            singleLine = true,
            cursorBrush = SolidColor(Z.Lime),
            keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onAny = { finish(); onDone() })
        )
    } else {
        ZCard({ editing = true }, Modifier.fillMaxWidth().height(56.dp).focusRequester(req)
            .focusProperties { if (down != null) this.down = down }, shape, bg = Z.Deep, bgFocused = Z.Surface2) {
            Box(Modifier.fillMaxSize().border(1.dp, Z.Line, shape).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) T(placeholder, 19, color = Z.Muted3) else T(value, 19)
            }
        }
    }
}
