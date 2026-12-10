package com.softmasterscol.zintonia.data

/** Un canal de una lista M3U. ua / ref: agente y referer que pide el servidor (estilo Kodi / VLC). */
class Channel(
    val listId: String,
    val num: String,
    val name: String,
    val group: String,
    val url: String,
    val logo: String,
    val ua: String = "",
    val ref: String = "",
    /** tvg-id de la lista (para emparejar con la guía de programación). */
    val tvgId: String = "",
    /** País en minúsculas ("co"), si la lista lo dice. */
    val country: String = ""
) {
    // Índice de búsqueda: se calcula solo la primera vez que se busca.
    val nn: String by lazy(LazyThreadSafetyMode.NONE) { Text.norm(name) }
    val words: List<Search.Word> by lazy(LazyThreadSafetyMode.NONE) { Search.words(nn) }
    val groupWords: List<Search.Word> by lazy(LazyThreadSafetyMode.NONE) { Search.words(Text.norm(group)) }

    val hasLogo: Boolean get() = logo.startsWith("http://", true) || logo.startsWith("https://", true)
}

/** Canal visto hace poco (se guarda aunque la lista ya no lo tenga). */
data class Recent(
    val name: String,
    val group: String,
    val url: String,
    val num: String,
    val logo: String,
    val ua: String,
    val ref: String,
    val at: Long
)

/** Una lista M3U agregada por el usuario. */
data class M3uList(
    val id: String,
    val name: String,
    val url: String,
    val count: Int,
    val updated: Long
)

data class Group(val name: String, val count: Int)
