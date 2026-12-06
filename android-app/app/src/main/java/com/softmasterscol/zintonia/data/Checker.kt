package com.softmasterscol.zintonia.data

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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Revisa qué canales funcionan: pide cada enlace y confirma que llegue video de verdad
 * (en HLS baja la lista de segmentos y el primer pedazo de video), no solo que el servidor conteste.
 */
object Checker {
    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android) Zintonia/1.0"
    private const val PARALLEL = 8
    private const val WAIT_SECONDS = 8L

    // Estado para la pantalla
    var running by mutableStateOf(false); private set
    var total by mutableIntStateOf(0); private set
    var done by mutableIntStateOf(0); private set
    var alive by mutableIntStateOf(0); private set
    var failed by mutableIntStateOf(0); private set
    var current by mutableStateOf(""); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** Revisa todos los canales de todas las listas. Si ya está revisando, no hace nada. */
    fun start(onFinish: (alive: Int, failed: Int, stopped: Boolean) -> Unit) {
        if (running) return
        val chs = Repo.allChannels().distinctBy { it.url }
        if (chs.isEmpty()) return
        running = true
        total = chs.size; done = 0; alive = 0; failed = 0; current = ""
        val checked = java.util.Collections.synchronizedList(ArrayList<String>())
        val bad = java.util.Collections.synchronizedList(ArrayList<String>())
        val client = Repo.http.newBuilder()
            .connectTimeout(WAIT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(WAIT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(WAIT_SECONDS * 2, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        job = scope.launch {
            var stopped = false
            try {
                checkAll(client, chs) { ch, ok ->
                    checked.add(ch.url)
                    if (ok) alive++ else { failed++; bad.add(ch.url) }
                    done++
                    current = ch.name
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                stopped = true
            } finally {
                // Se guarda lo revisado aunque se haya detenido a medias.
                Repo.applyCheck(ArrayList(checked), ArrayList(bad))
                running = false
                current = ""
                onFinish(alive, failed, stopped)
            }
        }
    }

    fun stop() { job?.cancel() }

    private suspend fun checkAll(client: OkHttpClient, chs: List<Channel>, onResult: (Channel, Boolean) -> Unit) = coroutineScope {
        val gate = Semaphore(PARALLEL)
        for (ch in chs) {
            launch {
                gate.withPermit {
                    coroutineContext.ensureActive()
                    // Un fallo puede ser pasajero: se repite una vez antes de darlo por caído.
                    val ok = withContext(Dispatchers.IO) {
                        isAlive(client, ch.url, ch.ua, ch.ref) || isAlive(client, ch.url, ch.ua, ch.ref)
                    }
                    onResult(ch, ok)
                }
            }
        }
    }

    /* ---------- la prueba de un canal (sin Android: se puede probar en el PC) ---------- */

    fun isAlive(client: OkHttpClient, url: String, ua: String = "", ref: String = ""): Boolean =
        try { probe(client, url, ua, ref, 0) } catch (e: Exception) { false }

    private fun probe(client: OkHttpClient, url: String, ua: String, ref: String, depth: Int): Boolean {
        if (depth > 3 || url.toHttpUrlOrNull() == null) return false
        val b = Request.Builder().url(url).header("User-Agent", ua.ifEmpty { DEFAULT_UA })
        if (ref.isNotEmpty()) b.header("Referer", ref)
        client.newCall(b.build()).execute().use { res ->
            if (!res.isSuccessful) return false
            val body = res.body ?: return false
            val finalUrl = res.request.url
            val input = body.byteStream()
            val head = readUpTo(input, 7)
            if (String(head, Charsets.ISO_8859_1) != "#EXTM3U") {
                // Video directo (TS, etc.): basta con que lleguen datos.
                return head.size + readUpTo(input, 2048).size >= 188
            }
            // Lista HLS: leer el resto (las listas son pequeñas) y seguir al video.
            val text = String(head + readUpTo(input, 512 * 1024), Charsets.UTF_8)
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val uris = lines.filter { !it.startsWith("#") }
            if (uris.isEmpty()) return false
            val master = lines.any { it.startsWith("#EXT-X-STREAM-INF") }
            // Lista maestra: la primera calidad. Lista de segmentos: el último, y si aún
            // no está publicado en el servidor, el anterior.
            val next = if (master) uris.take(1) else uris.takeLast(2).reversed()
            return next.any { n ->
                val nextUrl = finalUrl.resolve(n)?.toString()
                nextUrl != null && probe(client, nextUrl, ua, ref, depth + 1)
            }
        }
    }

    private fun readUpTo(input: InputStream, max: Int): ByteArray {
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
