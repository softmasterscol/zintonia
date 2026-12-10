package com.softmasterscol.zintonia.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import com.softmasterscol.zintonia.data.Channel
import com.softmasterscol.zintonia.data.Repo
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Reproductor de Zintonia: ExoPlayer (Media3) "limpio", como Jellyfin o TiviMate.
 * Un solo reproductor para la vista previa y la pantalla completa: al pasar de una a otra no se recarga.
 *
 * Estabilidad:
 *  - Sin filtros de video por GPU (en cajas baratas trababan la imagen) y decodificador por hardware.
 *  - Abre MPEG-TS y HLS; si el enlace no dice cuál es, prueba el otro.
 *  - Reconexión automática si se corta, se queda cargando o la imagen se congela (aunque siga el audio).
 */
@OptIn(UnstableApi::class)
class ZPlayer(private val ctx: Context) {

    enum class Mode { Off, Preview, Full }

    sealed class Status {
        data object Idle : Status()
        data object Loading : Status()
        data object Buffering : Status()
        data object Playing : Status()
        data class Retrying(val message: String, val attempt: Int, val max: Int) : Status()
        data class Failed(val message: String) : Status()
    }

    var mode by mutableStateOf(Mode.Off); private set
    var status by mutableStateOf<Status>(Status.Idle); private set
    var channel by mutableStateOf<Channel?>(null); private set
    var list by mutableStateOf<List<Channel>>(emptyList()); private set
    var index by mutableIntStateOf(0); private set
    var videoHeight by mutableIntStateOf(0); private set
    var exo by mutableStateOf<ExoPlayer?>(null); private set
    var resizeMode by mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT); private set
    var userPaused by mutableStateOf(false); private set

    private val handler = Handler(Looper.getMainLooper())
    private var url = ""
    private var ua = ""
    private var ref = ""
    private var active = false
    private var pausedByApp = false
    private var hadPlayed = false
    private var useHls = false
    private var triedOtherType = false
    private var preferSoftware = false
    private var softwareInPlayer = false
    private var attempts = 0
    private var anamorphic = false
    private var lastPos = -1L
    private var lastPosAt = 0L
    private var lastFrames = -1L
    private var lastFramesAt = 0L

    private val streamHttp: OkHttpClient by lazy {
        Repo.http.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /* ---------- lo que usa la interfaz ---------- */

    val failed: Boolean get() = status is Status.Failed

    /** Vista previa en TV en vivo. Si ya se ve ese canal, no hace nada. */
    fun preview(ch: Channel, inList: List<Channel>, idx: Int) {
        if (mode == Mode.Full) return
        list = inList
        index = idx
        if (mode == Mode.Preview && url == ch.url && active) return
        mode = Mode.Preview
        load(ch)
    }

    /** Pantalla completa. Si el canal ya está en la vista previa, solo se agranda (sin recargar). */
    fun playFull(ch: Channel, inList: List<Channel>, idx: Int) {
        list = inList.ifEmpty { listOf(ch) }
        index = idx
        val same = active && url == ch.url && mode == Mode.Preview && !failed
        mode = Mode.Full
        Repo.pushRecent(ch)
        if (!same) load(ch)
    }

    /** Volver de pantalla completa a la vista previa sin cortar el canal. */
    fun toPreview() { if (mode == Mode.Full) mode = Mode.Preview }

    fun stop() {
        active = false
        mode = Mode.Off
        cancelTimers()
        exo?.stop()
        status = Status.Idle
        url = ""
        channel = null
    }

    fun zap(delta: Int) {
        val n = list.size
        if (n < 2) return
        switchTo((index + delta + n) % n)
    }

    fun switchTo(i: Int) {
        val ch = list.getOrNull(i) ?: return
        index = i
        if (mode == Mode.Full) Repo.pushRecent(ch)
        load(ch)
    }

    fun retryNow() { channel?.let { load(it) } }

    fun setPaused(on: Boolean) {
        userPaused = on
        val p = exo ?: return
        if (on) p.pause() else { p.seekToDefaultPosition(); p.play() }
    }

    /** Formatos: 0 original, 1 llenar (recorta), 2 estirar. Devuelve el nombre para mostrarlo. */
    fun cycleAspect(): String {
        val a = (Repo.aspect + 1) % 3
        Repo.aspect = a
        applyResize()
        return when (a) { 1 -> "Formato: Llenar pantalla"; 2 -> "Formato: Estirar"; else -> "Formato: Original" }
    }

    /** La app se fue a segundo plano: se suelta el canal. Al volver, reconecta. */
    fun onAppStop() {
        if (!active) return
        pausedByApp = true
        cancelTimers()
        exo?.stop()
    }

    fun onAppStart() {
        if (active && pausedByApp) {
            pausedByApp = false
            attempts = 0
            start()
        }
    }

    fun release() {
        stop()
        exo?.release()
        exo = null
    }

    /* ---------- reproducción ---------- */

    private fun load(ch: Channel) {
        channel = ch
        url = ch.url
        ua = ch.ua
        ref = ch.ref
        active = true
        userPaused = false
        pausedByApp = false
        hadPlayed = false
        triedOtherType = false
        preferSoftware = false
        attempts = 0
        lastError = 0
        anamorphic = false
        videoHeight = 0
        useHls = looksHls(ch.url)
        status = Status.Loading
        start()
    }

    private fun ensurePlayer(): ExoPlayer {
        val cur = exo
        if (cur != null && softwareInPlayer == preferSoftware) return cur
        cur?.release()
        // Decodificadores: primero los del equipo (por hardware) y, si el equipo no sabe abrir el formato
        // (MPEG-2 y audio MP2 de los canales nacionales, AC-3...), los de FFmpeg incluidos en la app.
        // Si el del equipo falla, se pasa a FFmpeg primero.
        val renderers = NextRenderersFactory(ctx)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                if (preferSoftware) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            )
        // Arranca con 2,5 s guardados y junta hasta 50 s: aguanta cortes cortos de la red.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 2_500, 5_000)
            .build()
        val p = ExoPlayer.Builder(ctx, renderers)
            .setLoadControl(load)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        p.addListener(listener)
        softwareInPlayer = preferSoftware
        exo = p
        return p
    }

    private fun start() {
        cancelTimers()
        if (!active) return
        val p = ensurePlayer()
        p.stop()
        p.setMediaSource(buildSource())
        p.playWhenReady = !userPaused
        p.prepare()
        applyResize()
        lastPos = -1
        lastPosAt = System.currentTimeMillis()
        lastFrames = -1
        lastFramesAt = lastPosAt
        handler.postDelayed(stallCheck, if (hadPlayed) STALL_MS else FIRST_LOAD_MS)
        handler.postDelayed(freezeWatch, WATCH_MS)
    }

    private fun buildSource(): MediaSource {
        val headers = HashMap<String, String>()
        if (ref.isNotEmpty()) headers["Referer"] = ref
        val http = OkHttpDataSource.Factory(streamHttp)
            .setUserAgent(ua.ifEmpty { DEFAULT_UA })
            .setDefaultRequestProperties(headers)
        val item = MediaItem.fromUri(Uri.parse(url))
        return if (useHls) {
            HlsMediaSource.Factory(http)
                .setExtractorFactory(DefaultHlsExtractorFactory(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES, true))
                .setAllowChunklessPreparation(true)
                .createMediaSource(item)
        } else {
            val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
            ProgressiveMediaSource.Factory(http, extractors).createMediaSource(item)
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (!active) return
            when (state) {
                Player.STATE_BUFFERING -> {
                    handler.removeCallbacks(stallCheck)
                    handler.postDelayed(stallCheck, if (hadPlayed) STALL_MS else FIRST_LOAD_MS)
                    // Algunas cajas entran y salen de "cargando" muchas veces por segundo:
                    // solo se muestra si de verdad dura más de un segundo.
                    handler.removeCallbacks(bufferingNotice)
                    if (hadPlayed) handler.postDelayed(bufferingNotice, 1000)
                }
                Player.STATE_READY -> {
                    handler.removeCallbacks(stallCheck)
                    handler.removeCallbacks(bufferingNotice)
                    if (hadPlayed && status == Status.Buffering) status = Status.Playing
                }
                // Un canal en vivo no "termina": si termina es porque se cayó la conexión.
                Player.STATE_ENDED -> handler.post { if (active) retry("La transmisión se detuvo.") }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!active || !isPlaying) return
            hadPlayed = true
            handler.removeCallbacks(stallCheck)
            handler.removeCallbacks(bufferingNotice)
            handler.removeCallbacks(stableReset)
            handler.postDelayed(stableReset, STABLE_MS)
            status = Status.Playing
            // Si estaba marcado como caído y sí se pudo ver, vuelve a la lista.
            channel?.let { Repo.markAlive(it.url) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height <= 0) return
            videoHeight = videoSize.height
            // Video 16:9 metido en un cuadro 4:3 sin avisarlo (común en canales 1080i): se muestra a pantalla completa.
            val square = Math.abs(videoSize.pixelWidthHeightRatio - 1f) < 0.01f
            anamorphic = square && ((videoSize.width == 1440 && videoSize.height == 1080) ||
                (videoSize.width == 960 && videoSize.height == 720) || (videoSize.width == 1280 && videoSize.height == 1080))
            applyResize()
        }

        override fun onPlayerError(error: PlaybackException) {
            handler.post { if (active) handleError(error) }
        }
    }

    /** Último error del reproductor (para saber si el canal está dañado o fue la red). */
    private var lastError = 0

    private fun handleError(e: PlaybackException) {
        val code = e.errorCode
        lastError = code
        val p = exo
        if (code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && p != null) {
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        val formatError = e.cause is UnrecognizedInputFormatException ||
            code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
            code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
        if (!hadPlayed && formatError && !triedOtherType) {
            // El enlace no dice si es HLS o TS: probamos el otro tipo de inmediato.
            triedOtherType = true
            useHls = !useHls
            start()
            return
        }
        val decoderError = code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            code == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
            code == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
            code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        if (decoderError && !preferSoftware) {
            preferSoftware = true
            start()
            return
        }
        retry(messageFor(e, formatError, decoderError))
    }

    private fun retry(why: String) {
        cancelTimers()
        exo?.stop()
        if (!active) return
        attempts++
        val max = if (hadPlayed) MAX_AFTER else MAX_FIRST
        if (attempts > max) {
            // Nunca arrancó y el error es del canal (no de la red de la casa): queda marcado como caído
            // para el revisor y para "Ocultar los que fallan". Si después sí se ve, se desmarca solo.
            if (!hadPlayed && lastError in CHANNEL_ERRORS) channel?.let { Repo.markDead(it.url) }
            status = Status.Failed(
                why + if (hadPlayed) " No se pudo recuperar la señal. Pulsa OK para reintentar o cambia de canal."
                else " Prueba otro canal o revisa tu lista."
            )
            return
        }
        status = Status.Retrying(why, attempts, max)
        handler.postDelayed(restart, DELAYS[minOf(attempts - 1, DELAYS.size - 1)])
    }

    private fun messageFor(e: PlaybackException, formatError: Boolean, decoderError: Boolean): String {
        val c = e.cause
        if (c is HttpDataSource.InvalidResponseCodeException) {
            val rc = c.responseCode
            return when (rc) {
                401, 403 -> "El servidor no dio permiso (código $rc)."
                404 -> "El canal no está disponible en el servidor (código 404)."
                else -> "El servidor respondió con el código $rc."
            }
        }
        if (formatError) return "El formato de este canal no es compatible."
        if (decoderError) return "Este equipo no pudo decodificar el video."
        if (e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        ) return "Se perdió la conexión con el servidor."
        return "Error al reproducir el canal."
    }

    private fun applyResize() {
        var m = when (Repo.aspect) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        if (anamorphic && m == AspectRatioFrameLayout.RESIZE_MODE_FIT) m = AspectRatioFrameLayout.RESIZE_MODE_FILL
        resizeMode = m
    }

    /* ---------- vigilancia ---------- */

    private val stallCheck = Runnable {
        val p = exo
        if (p != null && active && p.playbackState == Player.STATE_BUFFERING) {
            retry(if (hadPlayed) "La señal se cortó." else "El canal tarda demasiado en responder.")
        }
    }

    private val stableReset = Runnable { if (exo?.isPlaying == true) attempts = 0 }

    private val bufferingNotice = Runnable {
        if (active && exo?.playbackState == Player.STATE_BUFFERING) status = Status.Buffering
    }

    private val restart = Runnable { if (active) start() }

    // Imagen congelada: el tiempo no avanza, o el video deja de pintar cuadros aunque siga el audio.
    private val freezeWatch = object : Runnable {
        override fun run() {
            val p = exo ?: return
            if (!active) return
            val now = System.currentTimeMillis()
            if (p.playbackState == Player.STATE_READY && p.playWhenReady && !userPaused) {
                val pos = p.currentPosition
                if (pos != lastPos) { lastPos = pos; lastPosAt = now }
                else if (now - lastPosAt > FREEZE_MS) { retry("La imagen se congeló."); return }

                val counters = p.videoDecoderCounters
                if (counters != null && p.videoFormat != null) {
                    counters.ensureUpdated()
                    val frames = (counters.renderedOutputBufferCount + counters.skippedOutputBufferCount +
                        counters.droppedBufferCount).toLong()
                    if (frames != lastFrames) { lastFrames = frames; lastFramesAt = now }
                    else if (now - lastFramesAt > FREEZE_MS) { retry("La imagen se congeló."); return }
                }
            } else {
                lastPosAt = now
                lastFramesAt = now
            }
            handler.postDelayed(this, WATCH_MS)
        }
    }

    private fun cancelTimers() {
        handler.removeCallbacks(stallCheck)
        handler.removeCallbacks(stableReset)
        handler.removeCallbacks(freezeWatch)
        handler.removeCallbacks(restart)
        handler.removeCallbacks(bufferingNotice)
    }

    companion object {
        /** Errores que dicen que el canal está mal (respuesta del servidor, formato o decodificación). */
        private val CHANNEL_ERRORS = setOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DRM_UNSPECIFIED,
            PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED
        )

        private const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android) Zintonia/1.0"
        private val DELAYS = longArrayOf(1000, 2000, 4000, 6000, 10000)
        private const val MAX_FIRST = 4      // intentos si el canal nunca arrancó
        private const val MAX_AFTER = 30     // intentos si ya se estaba viendo (unos 5 minutos)
        private const val FIRST_LOAD_MS = 20_000L
        private const val STALL_MS = 15_000L
        private const val FREEZE_MS = 12_000L
        private const val STABLE_MS = 10_000L
        private const val WATCH_MS = 3_000L

        fun looksHls(u: String): Boolean {
            val s = u.lowercase()
            return s.contains(".m3u8") || s.contains("type=m3u8") || s.contains("output=hls") || s.contains("/hls/")
        }

    }
}
