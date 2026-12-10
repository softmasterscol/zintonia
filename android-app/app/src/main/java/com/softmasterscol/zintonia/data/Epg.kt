package com.softmasterscol.zintonia.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

/** Un programa de la guía. Horas en milisegundos (UTC). */
class Prog(val start: Long, val stop: Long, val title: String)

/**
 * Guía de programación (XMLTV, .xml o .xml.gz): qué están dando ahora en cada canal y qué sigue.
 * Los canales se emparejan por tvg-id y, si no, por nombre ("Caracol TV" = "Caracol", "Canal RCN" = "RCN").
 * Las guías se guardan en el equipo y se vuelven a descargar cada 12 horas.
 */
object Epg {
    /** Guías de Colombia que vienen de fábrica: iptv-epg.org (usa los mismos tvg-id de iptv-org) y epgshare01. */
    val CO_URLS = listOf(
        "https://iptv-epg.org/files/epg-co.xml.gz",
        "https://epgshare01.online/epgshare01/epg_ripper_CO1.xml.gz"
    )
    private const val MAX_AGE = 12 * 3600_000L
    private const val KEEP_AHEAD = 36 * 3600_000L
    private const val MAX_BYTES = 150L * 1024 * 1024

    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File

    /** Enlaces de las guías agregadas. */
    var sources by mutableStateOf<List<String>>(emptyList()); private set
    var updated by mutableLongStateOf(0L); private set
    var busy by mutableStateOf(false); private set
    /** Canales que trae la guía cargada. */
    var channelCount by mutableIntStateOf(0); private set
    /** Hora para la interfaz: se actualiza cada 30 s (con tick) para que "Ahora" cambie solo. */
    var now by mutableLongStateOf(System.currentTimeMillis()); private set
    private var version by mutableIntStateOf(0)

    @Volatile private var data = Data(emptyMap(), emptyMap(), emptyMap())
    private val match = ConcurrentHashMap<String, String>() // enlace del canal -> id en la guía ("" = sin guía)

    class Data(
        val progs: Map<String, List<Prog>>,
        val byId: Map<String, String>,          // id en minúsculas -> id
        val byKey: Map<String, List<String>>    // nombre simplificado -> ids
    )

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("zintonia", Context.MODE_PRIVATE)
        dir = File(ctx.filesDir, "guia").apply { mkdirs() }
        val a = try { JSONArray(prefs.getString("epg", "[]")) } catch (e: Exception) { JSONArray() }
        sources = (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        updated = prefs.getLong("epgUpdated", 0L)
    }

    private fun saveSources() { prefs.edit().putString("epg", JSONArray(sources).toString()).apply() }
    private fun file(url: String) = File(dir, "g" + Integer.toHexString(url.hashCode()) + ".xml")

    fun isGuideUrl(url: String): Boolean =
        Regex("\\.xml(\\.gz)?([?#].*)?$", RegexOption.IGNORE_CASE).containsMatchIn(url.trim()) ||
            url.contains("epg", ignoreCase = true) && !url.contains(".m3u", ignoreCase = true)

    /* ---------- consultas (para la interfaz) ---------- */

    /** Programa de ahora y el siguiente; null si el canal no está en la guía. */
    fun nowNext(ch: Channel): Pair<Prog?, Prog?> {
        if (version == 0) return null to null
        val t = now
        val id = find(ch) ?: return null to null
        val list = data.progs[id] ?: return null to null
        // Búsqueda binaria del primer programa que todavía no termina.
        var lo = 0
        var hi = list.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (list[mid].stop <= t) lo = mid + 1 else hi = mid }
        val a = list.getOrNull(lo) ?: return null to null
        return if (a.start <= t) a to list.getOrNull(lo + 1) else null to a
    }

    fun nowTitle(ch: Channel): String = nowNext(ch).first?.title ?: ""

    private fun find(ch: Channel): String? {
        match[ch.url]?.let { return it.ifEmpty { null } }
        val d = data
        var id: String? = null
        val tid = ch.tvgId.substringBefore('@').lowercase()
        if (tid.isNotEmpty()) id = d.byId[tid]
        if (id == null) {
            val k = key(ch.name)
            if (k.isNotEmpty()) id = d.byKey[k]?.firstOrNull { sameCountry(ch.country, it) }
        }
        match[ch.url] = id ?: ""
        return id
    }

    private fun countryOf(epgId: String): String {
        val dot = epgId.lastIndexOf('.')
        return if (dot > 0 && epgId.length - dot == 3) epgId.substring(dot + 1).lowercase() else ""
    }

    private fun sameCountry(c: String, epgId: String): Boolean {
        val e = countryOf(epgId)
        return c.isEmpty() || e.isEmpty() || c == e
    }

    private val stop = hashSetOf("hd", "fhd", "uhd", "sd", "4k", "tv", "canal", "channel", "colombia", "television", "bogota", "co", "en", "vivo", "live")
    private val res = Regex("\\d{3,4}p")
    private val paren = Regex("\\([^)]*\\)|\\[[^]]*]")
    private val nonAlnum = Regex("[^a-z0-9]+")

    /** Nombre simplificado para emparejar: "Caracol TV (1080p)" -> "caracol", "Canal RCN" -> "rcn". */
    internal fun key(name: String): String {
        // "Canal TRO +" no es "Canal TRO": el + cuenta como "plus".
        val t = Text.norm(name).replace(paren, " ").replace("+", " plus ")
        val words = t.split(nonAlnum).filter { it.isNotEmpty() && it !in stop && !res.matches(it) }
        var k = words.joinToString("")
        if (k.length > 4 && k.endsWith("tv")) k = k.dropLast(2)
        return k
    }

    /* ---------- carga ---------- */

    fun tick() { now = System.currentTimeMillis() }

    /** Lee las guías guardadas en el equipo. */
    suspend fun load() {
        val d = withContext(Dispatchers.IO) {
            val b = Builder(System.currentTimeMillis())
            for (u in sources) {
                val f = file(u)
                if (f.exists()) try { f.inputStream().use { parse(it, b) } } catch (_: Exception) { }
            }
            b.build()
        }
        apply(d)
    }

    internal fun apply(d: Data) {
        data = d
        match.clear()
        channelCount = d.progs.size
        now = System.currentTimeMillis()
        version++
    }

    /** Descarga de nuevo las guías si pasaron más de 12 horas (o si force). */
    suspend fun refresh(force: Boolean = false) {
        if (sources.isEmpty() || busy) return
        if (!force && System.currentTimeMillis() - updated < MAX_AGE && sources.all { file(it).exists() }) return
        busy = true
        try {
            var ok = false
            for (u in sources) ok = (runCatching { download(u) }.isSuccess) || ok
            if (ok) {
                updated = System.currentTimeMillis()
                prefs.edit().putLong("epgUpdated", updated).apply()
            }
            load()
        } finally { busy = false }
    }

    /** Agrega una guía: la descarga y revisa que sí sea XMLTV. Devuelve cuántos canales trae. */
    suspend fun addSource(url: String): Int {
        val u = url.trim()
        busy = true
        try {
            download(u)
            val n = withContext(Dispatchers.IO) {
                val b = Builder(System.currentTimeMillis())
                file(u).inputStream().use { parse(it, b) }
                b.build().progs.size
            }
            if (n == 0) {
                file(u).delete()
                throw ListError("La guía no trae programación para los próximos días.")
            }
            if (u !in sources) { sources = sources + u; saveSources() }
            updated = System.currentTimeMillis()
            prefs.edit().putLong("epgUpdated", updated).apply()
            load()
            return n
        } finally { busy = false }
    }

    suspend fun removeSource(url: String) {
        sources = sources - url
        saveSources()
        file(url).delete()
        load()
    }

    /** Agrega una guía sin descargarla todavía (la descarga refresh). */
    fun seed(url: String) {
        if (url !in sources) { sources = sources + url; saveSources() }
    }

    private suspend fun download(url: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", "Zintonia/1.0 (Android TV)").build()
        val res = try { Repo.http.newCall(req).execute() } catch (e: IllegalArgumentException) {
            throw ListError("El enlace no es válido.")
        } catch (e: Exception) {
            throw ListError("No se pudo descargar la guía. Revisa el enlace o la red.")
        }
        res.use { r ->
            if (!r.isSuccessful) throw ListError("El servidor respondió con el código ${r.code}.")
            val body = r.body ?: throw ListError("El servidor no envió la guía.")
            if (body.contentLength() > MAX_BYTES) throw ListError("La guía es demasiado grande para el equipo.")
            val f = file(url)
            val tmp = File(f.path + ".tmp")
            try {
                body.byteStream().use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) throw ListError("La guía es demasiado grande para el equipo.")
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (!looksLikeXmltv(tmp)) throw ListError("El enlace no parece una guía de programación (XMLTV).")
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            } catch (e: ListError) {
                tmp.delete(); throw e
            } catch (e: Exception) {
                tmp.delete(); throw ListError("Se cortó la descarga de la guía. Intenta de nuevo.")
            }
        }
    }

    private fun looksLikeXmltv(f: File): Boolean = try {
        f.inputStream().use { raw ->
            val head = ByteArray(4096)
            val n = open(raw).read(head)
            n > 0 && String(head, 0, n, Charsets.UTF_8).contains("<tv")
        }
    } catch (e: Exception) { false }

    /* ---------- lector XMLTV ---------- */

    /** Abre .xml o .xml.gz (lo reconoce por los primeros bytes, no por el nombre). */
    private fun open(raw: InputStream): InputStream {
        val b = BufferedInputStream(raw, 64 * 1024)
        b.mark(2)
        val gz = b.read() == 0x1f && b.read() == 0x8b
        b.reset()
        return if (gz) BufferedInputStream(GZIPInputStream(b, 64 * 1024), 64 * 1024) else b
    }

    internal class Builder(private val from: Long) {
        val progs = HashMap<String, ArrayList<Prog>>()
        val byId = HashMap<String, String>()
        val byKey = HashMap<String, MutableList<String>>()

        fun channel(id: String, names: List<String>) {
            byId[id.lowercase()] = id
            byId[id.substringBefore('@').lowercase()] = id
            // El id también sirve de nombre: "Canal.1.co" -> "Canal 1".
            val country = Regex("\\.[a-z]{2}$", RegexOption.IGNORE_CASE)
            val all = names + id.replace(country, "").replace('.', ' ')
            for (n in all) {
                for (k in listOf(key(n)) + Regex("\\(([^)]*)\\)").findAll(n).map { key(it.groupValues[1]) }) {
                    if (k.isEmpty()) continue
                    val l = byKey.getOrPut(k) { ArrayList(1) }
                    if (id !in l) l.add(id)
                }
            }
        }

        fun prog(channel: String, start: Long, stop: Long, title: String) {
            if (stop <= from || start >= from + KEEP_AHEAD || stop <= start) return
            progs.getOrPut(channel) { ArrayList() }.add(Prog(start, stop, title))
        }

        fun build(): Data {
            val p = HashMap<String, List<Prog>>(progs.size)
            for ((k, v) in progs) {
                v.sortBy { it.start }
                // Sin programas repetidos ni encimados (si dos guías traen el mismo canal).
                val clean = ArrayList<Prog>(v.size)
                for (x in v) if (clean.isEmpty() || x.start >= clean.last().stop) clean.add(x)
                p[k] = clean
            }
            return Data(p, HashMap(byId), byKey.mapValues { it.value.toList() })
        }
    }

    internal fun parse(raw: InputStream, b: Builder) {
        val xp = XmlPullParserFactory.newInstance().newPullParser()
        xp.setInput(open(raw), null)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        var chId: String? = null
        val names = ArrayList<String>()
        var pCh: String? = null
        var pStart = 0L
        var pStop = 0L
        var title: String? = null
        var ev = xp.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (xp.name) {
                    "channel" -> { chId = xp.getAttributeValue(null, "id"); names.clear() }
                    "display-name" -> if (chId != null) xp.nextText()?.trim()?.let { if (it.isNotEmpty()) names.add(it) }
                    "programme" -> {
                        pCh = xp.getAttributeValue(null, "channel")
                        pStart = time(xp.getAttributeValue(null, "start"), cal)
                        pStop = time(xp.getAttributeValue(null, "stop"), cal)
                        title = null
                    }
                    "title" -> if (pCh != null && title == null) title = xp.nextText()?.trim()
                }
            } else if (ev == XmlPullParser.END_TAG) {
                when (xp.name) {
                    "channel" -> { chId?.let { if (it.isNotEmpty()) b.channel(it, names.toList()) }; chId = null }
                    "programme" -> {
                        val c = pCh
                        if (c != null && pStart > 0 && pStop > 0) b.prog(c, pStart, pStop, title?.ifEmpty { null } ?: "Sin título")
                        pCh = null
                    }
                }
            }
            ev = xp.next()
        }
    }

    /** "20261209175600 +0000" -> milisegundos UTC. -1 si no se entiende. */
    internal fun time(s: String?, cal: Calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))): Long {
        if (s == null || s.length < 12) return -1
        return try {
            cal.clear()
            cal.set(
                s.substring(0, 4).toInt(), s.substring(4, 6).toInt() - 1, s.substring(6, 8).toInt(),
                s.substring(8, 10).toInt(), s.substring(10, 12).toInt(), if (s.length >= 14 && s[12].isDigit()) s.substring(12, 14).toInt() else 0
            )
            var t = cal.timeInMillis
            val tz = s.substring(minOf(14, s.length)).trim()
            if (tz.length >= 5 && (tz[0] == '+' || tz[0] == '-')) {
                val off = (tz.substring(1, 3).toInt() * 60 + tz.substring(3, 5).toInt()) * 60_000L
                t = if (tz[0] == '+') t - off else t + off
            }
            t
        } catch (e: Exception) { -1 }
    }
}
