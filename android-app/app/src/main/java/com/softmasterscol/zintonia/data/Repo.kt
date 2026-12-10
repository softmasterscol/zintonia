package com.softmasterscol.zintonia.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Datos de la app: listas, canales, grupos, favoritos y vistos hace poco.
 * Las listas y preferencias van en SharedPreferences; los canales de cada lista en un archivo propio.
 * El estado es observable desde la interfaz (Compose).
 */
object Repo {
    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    var lists by mutableStateOf<List<M3uList>>(emptyList()); private set
    var channels by mutableStateOf<List<Channel>>(emptyList()); private set
    var groups by mutableStateOf<List<Group>>(emptyList()); private set
    var favs by mutableStateOf<List<String>>(emptyList()); private set
    var recents by mutableStateOf<List<Recent>>(emptyList()); private set
    /** true mientras se leen las listas guardadas o se descargan al abrir la app. */
    var loading by mutableStateOf(true)
    var updating by mutableStateOf(false)

    /** Canales que fallaron en la última revisión: enlace -> motivo ("CAÍDO", "LENTO"...). */
    var dead by mutableStateOf<Map<String, String>>(emptyMap()); private set
    /** Ocultar los canales caídos en TV en vivo, Buscar e Inicio. */
    var hideDead by mutableStateOf(false); private set
    var lastCheck by mutableStateOf(0L); private set
    /** Canales eliminados de raíz (por enlace): no vuelven al actualizar las listas. */
    var removed by mutableStateOf<Set<String>>(emptySet()); private set

    private var favSet: Set<String> = emptySet()
    private var byUrl: Map<String, Channel> = emptyMap()
    private val perList = HashMap<String, List<Channel>>()

    var aspect: Int
        get() = prefs.getInt("aspect", 0)
        set(v) { prefs.edit().putInt("aspect", v).apply() }

    var liveGroup: String
        get() = prefs.getString("liveGroup", "all") ?: "all"
        set(v) { prefs.edit().putString("liveGroup", v).apply() }

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("zintonia", Context.MODE_PRIVATE)
        dir = File(ctx.filesDir, "listas").apply { mkdirs() }
        lists = readLists()
        favs = readStrings("fav")
        favSet = favs.toHashSet()
        recents = readRecents()
        hideDead = prefs.getBoolean("hideDead", false)
        lastCheck = prefs.getLong("lastCheck", 0L)
        removed = try { removedFile().readLines().filter { it.isNotBlank() }.toHashSet() } catch (e: Exception) { emptySet() }
        // Una línea por canal: "enlace<TAB>motivo" (antes de 1.4.0 solo el enlace).
        dead = try {
            deadFile().readLines().filter { it.isNotBlank() }.associate { l ->
                val t = l.indexOf('\t')
                if (t < 0) l to Verdict.DEAD.label else l.substring(0, t) to l.substring(t + 1)
            }
        } catch (e: Exception) { emptyMap() }
    }

    fun flag(name: String): Boolean = prefs.getBoolean(name, false)
    fun setFlag(name: String) { prefs.edit().putBoolean(name, true).apply() }

    /** Lee de disco los canales de cada lista. Devuelve las listas que no tienen copia guardada. */
    suspend fun loadSaved(): List<M3uList> = withContext(Dispatchers.IO) {
        val missing = ArrayList<M3uList>()
        for (l in lists) {
            val f = file(l.id)
            if (f.exists()) perList[l.id] = readChannels(f, l.id) else missing.add(l)
        }
        withContext(Dispatchers.Main) { rebuild() }
        missing
    }

    /* ---------- consultas ---------- */

    // Lee 'favs' para que la interfaz se actualice al cambiar los favoritos.
    fun isFav(url: String): Boolean = favs.isNotEmpty() && favSet.contains(url)
    fun channelByUrl(url: String): Channel? = byUrl[url]

    fun favChannels(): List<Channel> = favs.mapNotNull { byUrl[it] }

    /** Vistos hace poco como canales (si la lista ya no lo tiene, con los datos guardados). */
    fun recentChannels(): List<Pair<Channel, Long>> = recents.map { r ->
        (byUrl[r.url] ?: Channel("", r.num, r.name, r.group, r.url, r.logo, r.ua, r.ref)) to r.at
    }

    fun isDead(url: String): Boolean = dead.isNotEmpty() && dead.containsKey(url)
    /** Motivo de la falla ("CAÍDO", "LENTO"...) o "" si funciona. */
    fun deadLabel(url: String): String = if (dead.isEmpty()) "" else dead[url] ?: ""

    /** Todos los canales de todas las listas, aunque estén ocultos por caídos. */
    fun allChannels(): List<Channel> {
        val all = ArrayList<Channel>()
        for (l in lists) perList[l.id]?.let { all.addAll(it) }
        return all
    }

    fun channelsOfGroup(name: String): List<Channel> = channels.filter { it.group == name }

    /* ---------- cambios ---------- */

    fun toggleFav(url: String): Boolean {
        val added = !favSet.contains(url)
        favs = if (added) favs + url else favs - url
        favSet = favs.toHashSet()
        writeStrings("fav", favs)
        return added
    }

    fun pushRecent(ch: Channel) {
        val r = Recent(ch.name, ch.group, ch.url, ch.num, ch.logo, ch.ua, ch.ref, System.currentTimeMillis())
        recents = (listOf(r) + recents.filter { it.url != ch.url }).take(12)
        writeRecents()
    }

    /** Resultado de una revisión: los revisados que fallaron quedan caídos; los que respondieron, no. */
    fun applyCheck(checked: Collection<String>, failed: Map<String, String>) {
        val d = HashMap(dead)
        for (u in checked) d.remove(u)
        d.putAll(failed)
        dead = d
        lastCheck = System.currentTimeMillis()
        prefs.edit().putLong("lastCheck", lastCheck).apply()
        writeDead()
        rebuild()
    }

    /** Un canal marcado como caído se pudo ver: vuelve a la lista. */
    fun markAlive(url: String) {
        if (!dead.containsKey(url)) return
        dead = dead - url
        writeDead()
        if (hideDead) rebuild()
    }

    /** El reproductor no pudo abrir el canal (error del canal, no de la red): queda como caído. */
    fun markDead(url: String) {
        if (dead.containsKey(url)) return
        dead = dead + (url to Verdict.DEAD.label)
        writeDead()
        if (hideDead) rebuild()
    }

    /**
     * Elimina de raíz los canales que fallaron (menos los lentos, que dependen del internet de la casa):
     * salen de las listas guardadas y quedan anotados para que no vuelvan al actualizar.
     * Devuelve cuántos se eliminaron.
     */
    suspend fun purgeDead(): Int {
        val urls = dead.filterValues { it != Verdict.SLOW.label }.keys.toHashSet()
        if (urls.isEmpty()) return 0
        val newRemoved = HashSet(removed).apply { addAll(urls) }
        var n = 0
        withContext(Dispatchers.IO) {
            for (l in lists) {
                val chs = perList[l.id] ?: continue
                val keep = chs.filter { !urls.contains(it.url) }
                if (keep.size == chs.size) continue
                n += chs.size - keep.size
                writeChannels(file(l.id), keep)
                perList[l.id] = keep
            }
            removedFile().writeText(newRemoved.joinToString("\n"))
        }
        removed = newRemoved
        lists = lists.map { l -> perList[l.id]?.let { l.copy(count = it.size) } ?: l }
        writeLists()
        dead = dead.filterKeys { !urls.contains(it) }
        writeDead()
        rebuild()
        return n
    }

    /** Olvida los eliminados y descarga otra vez las listas para recuperarlos. */
    suspend fun restoreRemoved() {
        removed = emptySet()
        withContext(Dispatchers.IO) { removedFile().delete() }
        for (l in lists) try { download(l) } catch (_: Exception) { }
    }

    private fun removedFile() = File(dir, "eliminados.dat")

    fun toggleHideDead(on: Boolean) {
        hideDead = on
        prefs.edit().putBoolean("hideDead", on).apply()
        rebuild()
    }

    private fun deadFile() = File(dir, "caidos.dat")

    private fun writeDead() {
        try { deadFile().writeText(dead.entries.joinToString("\n") { it.key + "\t" + it.value }) } catch (_: Exception) { }
    }

    fun removeList(id: String) {
        lists = lists.filter { it.id != id }
        writeLists()
        file(id).delete()
        perList.remove(id)
        rebuild()
    }

    /** Descarga, lee y guarda una lista. Devuelve la cantidad de canales o lanza ListError con el mensaje. */
    suspend fun download(list: M3uList): Int {
        val chs = withContext(Dispatchers.IO) {
            val req = Request.Builder().url(list.url).header("User-Agent", "Zintonia/1.0 (Android TV)").build()
            val res = try {
                http.newCall(req).execute()
            } catch (e: IllegalArgumentException) {
                throw ListError("El enlace no es válido.")
            } catch (e: UnknownHostException) {
                throw ListError("No se encontró el servidor. Revisa el enlace o la conexión a internet.")
            } catch (e: SocketTimeoutException) {
                throw ListError("El servidor tardó demasiado en responder.")
            } catch (e: IOException) {
                throw ListError("No se pudo conectar. Revisa el enlace o la red.")
            }
            res.use { r ->
                if (!r.isSuccessful) throw ListError("El servidor respondió con el código ${r.code}.")
                val body = r.body ?: throw ListError("El servidor no envió la lista.")
                // Una guía de programación (XMLTV) en vez de una lista: lo decimos para guardarla como guía.
                val head = r.peekBody(2048).bytes()
                val gz = head.size >= 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()
                if (gz || String(head, Charsets.UTF_8).contains("<tv")) throw ListError("Es una guía de programación, no una lista.", guide = true)
                val result = try {
                    M3u.parse(body.charStream().buffered(), list.id)
                } catch (e: IOException) {
                    throw ListError("Se cortó la descarga de la lista. Intenta de nuevo.")
                }
                if (!result.looksLikeM3u) throw ListError("El enlace no parece una lista M3U.")
                if (result.channels.isEmpty()) throw ListError("La lista no tiene canales.")
                // Los que el usuario eliminó por fallar no vuelven aunque la lista los traiga.
                val gone = removed
                val keep = if (gone.isEmpty()) result.channels else result.channels.filter { !gone.contains(it.url) }
                writeChannels(file(list.id), keep)
                keep
            }
        }
        perList[list.id] = chs
        val saved = list.copy(count = chs.size, updated = System.currentTimeMillis())
        lists = if (lists.any { it.id == list.id }) lists.map { if (it.id == list.id) saved else it } else lists + saved
        writeLists()
        rebuild()
        return chs.size
    }

    suspend fun addList(name: String, url: String): Int =
        download(M3uList("l" + System.currentTimeMillis(), name.ifBlank { "Mi lista" }, url, 0, 0))

    /** Datos que guardaba la versión web (se pasan una sola vez al actualizar). */
    fun importLegacy(lists: List<M3uList>, favs: List<String>, recents: List<Recent>, aspect: Int, liveGroup: String) {
        this.lists = lists
        writeLists()
        this.favs = favs.distinct()
        favSet = this.favs.toHashSet()
        writeStrings("fav", this.favs)
        this.recents = recents.take(12)
        writeRecents()
        this.aspect = aspect
        this.liveGroup = liveGroup
    }

    /** Canales que la versión web tenía guardados para una lista. */
    suspend fun importLegacyChannels(listId: String, chs: List<Channel>) {
        withContext(Dispatchers.IO) { writeChannels(file(listId), chs) }
        perList[listId] = chs
        lists = lists.map { if (it.id == listId && it.count == 0) it.copy(count = chs.size) else it }
        writeLists()
    }

    fun rebuild() {
        val full = allChannels()
        val all = if (hideDead && dead.isNotEmpty()) full.filter { !dead.containsKey(it.url) } else full
        val map = HashMap<String, Channel>(full.size * 2)
        for (c in full) if (!map.containsKey(c.url)) map[c.url] = c
        val counts = LinkedHashMap<String, Int>()
        for (c in all) counts[c.group] = (counts[c.group] ?: 0) + 1
        byUrl = map
        channels = all
        groups = counts.entries.map { Group(it.key, it.value) }.sortedByDescending { it.count }
    }

    /* ---------- disco ---------- */

    private fun file(id: String) = File(dir, "$id.txt")

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun writeChannels(f: File, chs: List<Channel>) {
        val tmp = File(f.path + ".tmp")
        tmp.bufferedWriter().use { w ->
            for (c in chs) {
                w.write(clean(c.num)); w.write("\t")
                w.write(clean(c.name)); w.write("\t")
                w.write(clean(c.group)); w.write("\t")
                w.write(clean(c.url)); w.write("\t")
                w.write(clean(c.logo)); w.write("\t")
                w.write(clean(c.ua)); w.write("\t")
                w.write(clean(c.ref)); w.write("\t")
                w.write(clean(c.tvgId)); w.write("\t")
                w.write(clean(c.country)); w.write("\n")
            }
        }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    private fun readChannels(f: File, id: String): List<Channel> {
        val out = ArrayList<Channel>()
        f.bufferedReader().useLines { lines ->
            for (line in lines) {
                val p = line.split('\t')
                if (p.size < 7) continue
                // Las copias guardadas antes de 1.3.0 no tienen tvg-id ni país.
                out.add(Channel(id, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p.getOrElse(7) { "" }, p.getOrElse(8) { "" }))
            }
        }
        return out
    }

    private fun readLists(): List<M3uList> {
        val a = try { JSONArray(prefs.getString("lists", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            M3uList(o.optString("id"), o.optString("name"), o.optString("url"), o.optInt("count"), o.optLong("updated"))
        }
    }

    private fun writeLists() {
        val a = JSONArray()
        for (l in lists) a.put(JSONObject().put("id", l.id).put("name", l.name).put("url", l.url).put("count", l.count).put("updated", l.updated))
        prefs.edit().putString("lists", a.toString()).apply()
    }

    private fun readStrings(key: String): List<String> {
        val a = try { JSONArray(prefs.getString(key, "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).map { a.optString(it) }
    }

    private fun writeStrings(key: String, v: List<String>) {
        prefs.edit().putString(key, JSONArray(v).toString()).apply()
    }

    private fun readRecents(): List<Recent> {
        val a = try { JSONArray(prefs.getString("recent", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Recent(o.optString("name"), o.optString("group"), o.optString("url"), o.optString("num"), o.optString("logo"),
                o.optString("ua"), o.optString("ref"), o.optLong("at"))
        }
    }

    private fun writeRecents() {
        val a = JSONArray()
        for (r in recents) {
            a.put(JSONObject().put("name", r.name).put("group", r.group).put("url", r.url).put("num", r.num)
                .put("logo", r.logo).put("ua", r.ua).put("ref", r.ref).put("at", r.at))
        }
        prefs.edit().putString("recent", a.toString()).apply()
    }
}

class ListError(message: String, val guide: Boolean = false) : Exception(message)
