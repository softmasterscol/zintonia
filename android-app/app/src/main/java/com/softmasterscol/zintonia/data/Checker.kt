package com.softmasterscol.zintonia.data

import android.media.MediaCodecList
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Resultado de revisar un canal. label: lo que se muestra en la lista de canales. */
enum class Verdict(val label: String) {
    OK(""),
    DEAD("CAÍDO"),               // no responde, error, o lo que llega no es video
    SLOW("LENTO"),               // llega video, pero más despacio de lo que dura: se queda cargando
    FROZEN("CONGELADO"),         // el servidor repite una lista vieja: la imagen no avanza
    LOCKED("PROTEGIDO"),         // video cifrado con DRM: ninguna app sin licencia lo puede ver
    UNSUPPORTED("NO COMPATIBLE") // HEVC/AV1 y el equipo no tiene decodificador para eso
}

/**
 * Revisa qué canales funcionan, de la forma más parecida a como los abre el reproductor:
 * baja la lista HLS, elige una calidad, baja un segmento y comprueba que de verdad sea video
 * (TS, MP4, AAC...) y que llegue a tiempo. Detecta también canales congelados y con DRM.
 */
object Checker {
    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android) Zintonia/1.0"
    private const val PARALLEL = 8
    private const val PARALLEL_SLOW = 2
    private const val WAIT_SECONDS = 8L
    /** Bytes que se bajan de un segmento para medir la velocidad. */
    private const val SPEED_BYTES = 512 * 1024
    /** Un segmento debe bajar en menos de este múltiplo de lo que dura (1 = justo a tiempo). */
    private const val SPEED_RATIO = 1.1
    /** Una lista en vivo cuyo último segmento es más viejo que esto está congelada. */
    private const val FROZEN_MS = 15 * 60_000L

    // Estado para la pantalla
    var running by mutableStateOf(false); private set
    var total by mutableIntStateOf(0); private set
    var done by mutableIntStateOf(0); private set
    var alive by mutableIntStateOf(0); private set
    var failed by mutableIntStateOf(0); private set
    var current by mutableStateOf(""); private set
    /** Fallas por tipo en la revisión actual o la última. */
    var byKind by mutableStateOf<Map<Verdict, Int>>(emptyMap()); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** Texto corto de las fallas: "40 caídos, 12 lentos, 3 congelados". */
    fun summary(m: Map<Verdict, Int> = byKind): String {
        val names = listOf(
            Verdict.DEAD to ("caído" to "caídos"), Verdict.SLOW to ("lento" to "lentos"),
            Verdict.FROZEN to ("congelado" to "congelados"), Verdict.LOCKED to ("protegido" to "protegidos"),
            Verdict.UNSUPPORTED to ("no compatible" to "no compatibles")
        )
        return names.mapNotNull { (v, n) -> m[v]?.takeIf { it > 0 }?.let { "$it " + if (it == 1) n.first else n.second } }
            .joinToString(", ")
    }

    /** Revisa todos los canales de todas las listas. Si ya está revisando, no hace nada. */
    fun start(onFinish: (alive: Int, failed: Int, stopped: Boolean) -> Unit) {
        if (running) return
        val chs = Repo.allChannels().distinctBy { it.url }
        if (chs.isEmpty()) return
        running = true
        total = chs.size; done = 0; alive = 0; failed = 0; current = ""; byKind = emptyMap()
        val checked = java.util.Collections.synchronizedList(ArrayList<String>())
        val bad = java.util.concurrent.ConcurrentHashMap<String, String>()
        val hevc = hasHardwareDecoder("video/hevc")
        val av1 = hasHardwareDecoder("video/av01")
        val client = Repo.http.newBuilder()
            .connectTimeout(WAIT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(WAIT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(WAIT_SECONDS * 2, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        fun record(ch: Channel, v: Verdict) {
            checked.add(ch.url)
            if (v == Verdict.OK) alive++ else {
                failed++
                byKind = byKind + (v to (byKind[v] ?: 0) + 1)
                bad[ch.url] = v.label
            }
            done++
            current = ch.name
        }
        job = scope.launch {
            var stopped = false
            try {
                // 1) Todos, 8 a la vez. Los lentos se apartan: con 8 descargas juntas cualquiera parece lento.
                val slow = ArrayList<Channel>()
                checkAll(client, chs, PARALLEL, hevc, av1) { ch, v -> if (v == Verdict.SLOW) slow.add(ch) else record(ch, v) }
                // 2) Los lentos otra vez, de a 2, para medir su velocidad real.
                checkAll(client, slow, PARALLEL_SLOW, hevc, av1) { ch, v -> record(ch, v) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                stopped = true
            } finally {
                // Se guarda lo revisado aunque se haya detenido a medias.
                Repo.applyCheck(ArrayList(checked), HashMap(bad))
                running = false
                current = ""
                onFinish(alive, failed, stopped)
            }
        }
    }

    fun stop() { job?.cancel() }

    private suspend fun checkAll(
        client: OkHttpClient, chs: List<Channel>, parallel: Int, hevc: Boolean, av1: Boolean,
        onResult: (Channel, Verdict) -> Unit
    ) = coroutineScope {
        val gate = Semaphore(parallel)
        for (ch in chs) {
            launch {
                gate.withPermit {
                    coroutineContext.ensureActive()
                    val v = withContext(Dispatchers.IO) {
                        // Un fallo de red puede ser pasajero: se repite una vez antes de darlo por caído.
                        val a = check(client, ch.url, ch.ua, ch.ref, hevc, av1)
                        if (a == Verdict.DEAD) check(client, ch.url, ch.ua, ch.ref, hevc, av1) else a
                    }
                    onResult(ch, v)
                }
            }
        }
    }

    private fun hasHardwareDecoder(mime: String): Boolean = try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, true) } &&
                (Build.VERSION.SDK_INT < 29 || info.isHardwareAccelerated) &&
                !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
        }
    } catch (e: Throwable) { true }

    /* ---------- la prueba de un canal (sin Android: se puede probar en el PC) ---------- */

    fun isAlive(client: OkHttpClient, url: String, ua: String = "", ref: String = ""): Boolean =
        check(client, url, ua, ref) == Verdict.OK

    fun check(client: OkHttpClient, url: String, ua: String = "", ref: String = "", hevc: Boolean = true, av1: Boolean = true): Verdict =
        try { probe(Ctx(client, ua, ref, hevc, av1), url, 0) } catch (e: Exception) { Verdict.DEAD }

    private class Ctx(val client: OkHttpClient, val ua: String, val ref: String, val hevc: Boolean, val av1: Boolean)

    private fun request(c: Ctx, url: String): Request? {
        val u = url.toHttpUrlOrNull() ?: return null
        val b = Request.Builder().url(u).header("User-Agent", c.ua.ifEmpty { DEFAULT_UA })
        if (c.ref.isNotEmpty()) b.header("Referer", c.ref)
        return b.build()
    }

    private fun probe(c: Ctx, url: String, depth: Int): Verdict {
        if (depth > 3) return Verdict.DEAD
        val req = request(c, url) ?: return Verdict.DEAD
        c.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Verdict.DEAD
            val input = res.body?.byteStream() ?: return Verdict.DEAD
            val head = readUpTo(input, 4096)
            if (!isPlaylist(head)) {
                // Video directo (TS, etc.): debe ser video de verdad y seguir llegando.
                if (!isMedia(head)) return Verdict.DEAD
                return if (head.size + readUpTo(input, 64 * 1024).size >= 32 * 1024) Verdict.OK else Verdict.DEAD
            }
            val text = String(head + readUpTo(input, 1024 * 1024), Charsets.UTF_8)
            return playlist(c, text, res.request.url, depth)
        }
    }

    private fun playlist(c: Ctx, text: String, base: HttpUrl, depth: Int): Verdict {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { isDrm(it) }) return Verdict.LOCKED

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            // Lista maestra: se prueba la calidad más liviana (con la que arranca un equipo con internet justo).
            class Variant(val bw: Long, val codecs: String, val uri: String)
            val vs = ArrayList<Variant>()
            for (i in lines.indices) {
                val l = lines[i]
                if (!l.startsWith("#EXT-X-STREAM-INF")) continue
                val uri = lines.getOrNull(i + 1)?.takeIf { !it.startsWith("#") } ?: continue
                vs.add(Variant(attr(l, "BANDWIDTH")?.toLongOrNull() ?: Long.MAX_VALUE, attr(l, "CODECS") ?: "", uri))
            }
            if (vs.isEmpty()) return Verdict.DEAD
            val playable = vs.filter { canDecode(c, it.codecs) }
            if (playable.isEmpty()) return Verdict.UNSUPPORTED
            var r = Verdict.DEAD
            for (v in playable.sortedBy { it.bw }.take(2)) {
                val u = base.resolve(v.uri)?.toString() ?: continue
                r = probe(c, u, depth + 1)
                if (r != Verdict.DEAD) return r
            }
            return r
        }

        // Lista de segmentos.
        class Seg(val uri: String, val dur: Double)
        val segs = ArrayList<Seg>()
        var dur = 0.0
        var lastPdt = 0L
        var afterPdt = 0.0
        var key: String? = null
        for (l in lines) {
            when {
                l.startsWith("#EXTINF:") -> dur = l.substring(8).substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                l.startsWith("#EXT-X-PROGRAM-DATE-TIME:") -> { lastPdt = pdt(l.substring(25)); afterPdt = 0.0 }
                l.startsWith("#EXT-X-KEY:") -> key = l
                !l.startsWith("#") -> { segs.add(Seg(l, dur)); if (lastPdt > 0) afterPdt += dur; dur = 0.0 }
            }
        }
        if (segs.isEmpty()) return Verdict.DEAD
        val live = lines.none { it.startsWith("#EXT-X-ENDLIST") }
        if (live && lastPdt > 0) {
            val end = lastPdt + (afterPdt * 1000).toLong()
            // La hora que pone el servidor puede estar mal: si parece vieja, se pide la lista otra vez
            // unos segundos después. Congelado solo si no apareció ningún segmento nuevo.
            if (System.currentTimeMillis() - end > FROZEN_MS && !advances(c, base, segs.last().uri, lines)) return Verdict.FROZEN
        }
        // AES-128 sí se puede ver, pero solo si la llave se puede bajar.
        val k = key
        val encrypted = k != null && attr(k, "METHOD") == "AES-128"
        if (k != null && encrypted) {
            val ku = attr(k, "URI")?.let { base.resolve(it)?.toString() } ?: return Verdict.DEAD
            val ok = request(c, ku)?.let { r ->
                c.client.newCall(r).execute().use { it.isSuccessful && (it.body?.bytes()?.size ?: 0) == 16 }
            } ?: false
            if (!ok) return Verdict.DEAD
        }
        // El último segmento y, si aún no está publicado, el anterior.
        var result = Verdict.DEAD
        for (s in segs.takeLast(2).reversed()) {
            val u = base.resolve(s.uri)?.toString() ?: continue
            val path = s.uri.substringBefore('?')
            result = if (path.endsWith(".m3u8", true) || path.endsWith(".m3u", true)) probe(c, u, depth + 1)
            else segment(c, u, s.dur, encrypted)
            if (result != Verdict.DEAD) return result
        }
        return result
    }

    /** ¿La lista en vivo avanza? Se pide otra vez tras la duración de un segmento y se compara. */
    private fun advances(c: Ctx, url: HttpUrl, lastUri: String, lines: List<String>): Boolean {
        val target = lines.firstOrNull { it.startsWith("#EXT-X-TARGETDURATION:") }?.substring(22)?.trim()?.toDoubleOrNull() ?: 6.0
        Thread.sleep((target.coerceIn(2.0, 10.0) * 1000 + 500).toLong())
        val req = request(c, url.toString()) ?: return false
        return try {
            c.client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return false
                val text = res.body?.string() ?: return false
                val last = text.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() && !it.startsWith("#") }
                last != null && last != lastUri
            }
        } catch (e: Exception) { false }
    }

    /** Baja el comienzo de un segmento: debe ser video y llegar a tiempo. */
    private fun segment(c: Ctx, url: String, dur: Double, encrypted: Boolean): Verdict {
        val req = request(c, url) ?: return Verdict.DEAD
        val t0 = System.nanoTime()
        c.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return Verdict.DEAD
            val body = res.body ?: return Verdict.DEAD
            val input = body.byteStream()
            val head = readUpTo(input, 4096)
            // Cifrado con AES-128 no se puede mirar por dentro: solo que no sea una página de error.
            val looksOk = if (encrypted) !looksLikeText(head) && head.size >= 188 else isMedia(head)
            if (!looksOk) return Verdict.DEAD
            val got = head.size + readUpTo(input, SPEED_BYTES - head.size).size
            val secs = (System.nanoTime() - t0) / 1e9
            if (dur <= 0) return Verdict.OK
            // Tiempo que tardaría el segmento completo.
            val len = body.contentLength()
            val full = if (len > got && got > 0) secs * len / got else secs
            return if (full > dur * SPEED_RATIO && secs > 1.0) Verdict.SLOW else Verdict.OK
        }
    }

    private fun canDecode(c: Ctx, codecs: String): Boolean {
        val l = codecs.lowercase()
        if (!c.hevc && (l.contains("hvc1") || l.contains("hev1"))) return false
        if (!c.av1 && l.contains("av01")) return false
        return true
    }

    private fun isDrm(l: String): Boolean {
        if (!l.startsWith("#EXT-X-KEY") && !l.startsWith("#EXT-X-SESSION-KEY")) return false
        val m = attr(l, "METHOD") ?: return false
        return m != "NONE" && m != "AES-128" // SAMPLE-AES, SAMPLE-AES-CTR (Widevine, PlayReady, FairPlay)
    }

    private fun attr(line: String, name: String): String? {
        val m = Regex("(?:^|[:,])$name=(\"[^\"]*\"|[^,]*)").find(line) ?: return null
        return m.groupValues[1].trim('"')
    }

    private val pdtFormats = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSZ", "yyyy-MM-dd'T'HH:mm:ssZ")

    internal fun pdt(s: String): Long {
        for (f in pdtFormats) {
            try { SimpleDateFormat(f, Locale.US).parse(s.trim())?.let { return it.time } } catch (_: Exception) { }
        }
        return 0L
    }

    /* ---------- ¿qué llegó? ---------- */

    internal fun isPlaylist(b: ByteArray): Boolean {
        var i = 0
        if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) i = 3 // BOM
        while (i < b.size && b[i].toInt().toChar().isWhitespace()) i++
        return b.size - i >= 7 && String(b, i, 7, Charsets.ISO_8859_1) == "#EXTM3U"
    }

    private fun looksLikeText(b: ByteArray): Boolean {
        val s = String(b, 0, minOf(b.size, 64), Charsets.ISO_8859_1).trimStart().lowercase()
        return s.startsWith("<") || s.startsWith("{") || s.startsWith("[") || s.startsWith("error") || s.startsWith("not found")
    }

    /**
     * ¿Es video o audio que el reproductor sabe abrir? Igual que el reproductor: el TS debe tener
     * su byte de sincronía (0x47) en los primeros 188 bytes y repetirse cada 188.
     * Páginas de error, JSON e imágenes (PNG/JPG con el video escondido detrás) no cuentan.
     */
    internal fun isMedia(b: ByteArray): Boolean {
        if (b.size < 16) return false
        fun at(i: Int) = b[i].toInt() and 0xFF
        fun str(i: Int, n: Int) = if (b.size >= i + n) String(b, i, n, Charsets.ISO_8859_1) else ""
        // MPEG-TS
        for (i in 0 until minOf(188, b.size)) {
            if (at(i) != 0x47) continue
            var ok = true
            var n = 0
            var j = i + 188
            while (j < b.size && n < 4) { if (at(j) != 0x47) { ok = false; break }; j += 188; n++ }
            if (ok && n >= 1) return true
        }
        // ID3 (al comienzo de segmentos de audio HLS), MP4/fMP4, FLV, Matroska/WebM
        if (str(0, 3) == "ID3") return true
        if (str(4, 4) in setOf("ftyp", "styp", "moof", "sidx", "moov", "free", "mdat")) return true
        if (str(0, 3) == "FLV") return true
        if (at(0) == 0x1A && at(1) == 0x45 && at(2) == 0xDF && at(3) == 0xA3) return true
        // AAC (ADTS) o MP3
        if (at(0) == 0xFF && (at(1) and 0xE0) == 0xE0) return true
        return false
    }

    private fun readUpTo(input: InputStream, max: Int): ByteArray {
        if (max <= 0) return ByteArray(0)
        val buf = ByteArray(max)
        var n = 0
        while (n < max) {
            val r = input.read(buf, n, max - n)
            if (r < 0) break
            n += r
        }
        return if (n == max) buf else buf.copyOf(n)
    }
}
