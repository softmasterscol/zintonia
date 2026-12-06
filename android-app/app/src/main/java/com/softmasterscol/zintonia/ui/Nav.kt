package com.softmasterscol.zintonia.ui

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.softmasterscol.zintonia.data.Channel
import com.softmasterscol.zintonia.data.Repo

enum class Screen(val label: String) {
    Search("Buscar"), Home("Inicio"), Live("TV en vivo"), Favs("Favoritos"), Lists("Mis listas"), Add("Agregar lista")
}

/** Estado de navegación de la app (pantalla actual, mensajes, vista previa...). */
object Nav {
    var screen by mutableStateOf(Screen.Home)
    /** Sube cada vez que se abre una pantalla (aunque sea la misma), para poner el foco inicial. */
    var visit by mutableIntStateOf(0)

    // Pedidos para TV en vivo: abrir un grupo y quedarse en un canal.
    var liveKey: String? = null
    var liveUrl: String? = null

    // Buscar: filtrar por grupo.
    var searchGroup by mutableStateOf("")
    var searchQuery by mutableStateOf("")

    /** Recuadro de la vista previa en TV en vivo (en píxeles de la pantalla). */
    var previewRect by mutableStateOf(Rect.Zero)

    var toast by mutableStateOf<String?>(null)
    var toastId by mutableIntStateOf(0)

    /** Canal enfocado ahora (para el botón amarillo = favorito). */
    var focused: Channel? = null

    /** Teclas en pantalla completa (las pone el reproductor mientras está abierto). */
    var fullKeys: ((KeyEvent) -> Boolean)? = null

    /** Si una pantalla necesita el botón Atrás (por ejemplo, para cerrar un campo de texto). Devuelve true si lo usó. */
    var back: (() -> Boolean)? = null

    fun go(s: Screen) {
        screen = s
        visit++
    }

    fun toast(msg: String) {
        toast = msg
        toastId++
    }

    fun toggleFav(ch: Channel) {
        val added = Repo.toggleFav(ch.url)
        toast(if (added) "Agregado a favoritos" else "Quitado de favoritos")
    }
}
