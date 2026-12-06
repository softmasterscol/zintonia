package com.softmasterscol.zintonia;

import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/*
 * Reproductor nativo de Zintonia para Android TV / Fire TV (ExoPlayer de Media3, el mismo motor de
 * TiviMate e IPTV Smarters). El video se dibuja DETRÁS del WebView, que queda transparente, así la
 * interfaz web (título, lista de canales, mensajes) y el control remoto siguen funcionando igual.
 *
 * Estabilidad:
 *  - Abre MPEG-TS (.ts / sin extensión) y HLS (.m3u8); si un formato no se reconoce prueba el otro.
 *  - Decodificador por hardware; si falla, pasa al siguiente y luego prefiere software.
 *  - Reconexión automática con espera creciente si el video se corta, se congela o se queda cargando.
 *  - Pantalla siempre encendida mientras se ve un canal; se detiene al salir de la app.
 */
@UnstableApi
@CapacitorPlugin(name = "ZPlayer")
public class ZPlayerPlugin extends Plugin {
    private static final String DEFAULT_UA = "Mozilla/5.0 (Linux; Android) Zintonia/0.3";
    private static final long[] DELAYS = {1000, 2000, 4000, 6000, 10000};
    private static final int MAX_FIRST = 4;      // intentos si el canal nunca arrancó
    private static final int MAX_AFTER = 30;     // intentos si ya se estaba viendo (unos 5 minutos)
    private static final long FIRST_LOAD_MS = 20000;
    private static final long STALL_MS = 15000;
    private static final long FREEZE_MS = 12000;
    private static final long STABLE_MS = 10000;
    private static final long WATCH_MS = 3000;
    private static final long BUFFER_NOTICE_MS = 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private PlayerView view;

    private String url = "";
    private String userAgent = "";
    private String referrer = "";
    private int resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT;
    private boolean active;
    private boolean userPaused;
    private boolean pausedByApp;
    private boolean hadPlayed;
    private boolean useHls;
    private boolean triedOtherType;
    private boolean preferSoftware;
    private int attempts;
    private long lastPos = -1;
    private long lastPosAt;
    private boolean stablePending;
    private boolean forceSoftware;
    private int bufferingCount;
    private String decoderName = "";
    private String lastEmitted = "";
    private boolean anamorphic;
    // Filtro anti-rayas: canales de baja calidad ya vistos en esta sesión (se aplica desde el inicio).
    private static final java.util.Set<String> SD_URLS = new java.util.HashSet<>();
    private boolean deinterlace;
    private boolean effectFailed;
    private boolean tunneling;

    private final Runnable stallCheck = new Runnable() {
        @Override
        public void run() {
            if (player != null && active && player.getPlaybackState() == Player.STATE_BUFFERING) {
                retry(hadPlayed ? "La señal se cortó." : "El canal tarda demasiado en responder.");
            }
        }
    };

    private final Runnable stableReset = new Runnable() {
        @Override
        public void run() {
            stablePending = false;
            if (player != null && player.isPlaying()) { attempts = 0; }
        }
    };

    private final Runnable freezeWatch = new Runnable() {
        @Override
        public void run() {
            if (player == null || !active) { return; }
            long now = System.currentTimeMillis();
            if (player.getPlaybackState() == Player.STATE_READY && player.getPlayWhenReady() && !userPaused) {
                long pos = player.getCurrentPosition();
                if (pos != lastPos) {
                    lastPos = pos;
                    lastPosAt = now;
                } else if (now - lastPosAt > FREEZE_MS) {
                    retry("La imagen se congeló.");
                    return;
                }
            } else {
                lastPosAt = now;
            }
            handler.postDelayed(this, WATCH_MS);
        }
    };

    private final Runnable bufferingNotice = new Runnable() {
        @Override
        public void run() {
            if (player != null && active && player.getPlaybackState() == Player.STATE_BUFFERING) { emit("buffering", null); }
        }
    };

    private final Runnable restart = new Runnable() {
        @Override
        public void run() { if (active) { start(); } }
    };

    @Override
    public void load() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                WebView wv = getBridge().getWebView();
                if (wv != null) { wv.setBackgroundColor(Color.TRANSPARENT); }
            }
        });
    }

    /* ---------- métodos que llama la app web ---------- */

    @PluginMethod
    public void play(final PluginCall call) {
        final String u = call.getString("url", "");
        if (u == null || u.length() == 0) { call.reject("Falta el enlace del canal"); return; }
        final String ua = call.getString("userAgent", "");
        final String ref = call.getString("referrer", "");
        final String fit = call.getString("fit", "contain");
        final boolean software = Boolean.TRUE.equals(call.getBoolean("software", false));
        final boolean tunnel = Boolean.TRUE.equals(call.getBoolean("tunneling", false));
        final JSObject rect = call.getObject("rect", null);
        handler.post(new Runnable() {
            @Override
            public void run() {
                ensureView();
                applyRect(rect);
                forceSoftware = software;
                tunneling = tunnel;
                anamorphic = false;
                bufferingCount = 0;
                decoderName = "";
                cancelTimers();
                url = u;
                userAgent = ua == null ? "" : ua;
                referrer = ref == null ? "" : ref;
                resizeMode = fitToMode(fit);
                applyResize();
                active = true;
                userPaused = false;
                pausedByApp = false;
                hadPlayed = false;
                triedOtherType = false;
                preferSoftware = false;
                attempts = 0;
                useHls = looksHls(u);
                start();
                call.resolve();
            }
        });
    }

    // Datos para revisar la calidad de reproducción (decodificador, cortes, cuadros perdidos).
    @PluginMethod
    public void getStats(final PluginCall call) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                JSObject d = new JSObject();
                d.put("decoder", decoderName);
                d.put("bufferingCount", bufferingCount);
                d.put("attempts", attempts);
                d.put("software", preferSoftware || forceSoftware);
                d.put("tunneling", tunneling);
                d.put("anamorphic", anamorphic);
                d.put("deinterlace", deinterlace);
                if (player != null && player.getVideoFormat() != null) {
                    d.put("width", player.getVideoFormat().width);
                    d.put("height", player.getVideoFormat().height);
                    d.put("par", player.getVideoFormat().pixelWidthHeightRatio);
                    d.put("codec", player.getVideoFormat().sampleMimeType);
                }
                if (player != null) {
                    d.put("state", player.getPlaybackState());
                    d.put("bufferedMs", player.getTotalBufferedDuration());
                    DecoderCounters c = player.getVideoDecoderCounters();
                    if (c != null) {
                        d.put("rendered", c.renderedOutputBufferCount);
                        d.put("dropped", c.droppedBufferCount);
                    }
                }
                call.resolve(d);
            }
        });
    }

    @PluginMethod
    public void stop(final PluginCall call) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                active = false;
                pausedByApp = false;
                cancelTimers();
                releasePlayer();
                if (view != null) {
                    view.setVisibility(View.GONE);
                    view.setKeepScreenOn(false);
                }
                call.resolve();
            }
        });
    }

    @PluginMethod
    public void setFit(final PluginCall call) {
        final String fit = call.getString("fit", "contain");
        handler.post(new Runnable() {
            @Override
            public void run() {
                resizeMode = fitToMode(fit);
                applyResize();
                call.resolve();
            }
        });
    }

    // Vista previa: el video se dibuja solo en un recuadro de la página (x, y, w, h en puntos de la
    // página de 1280x720). Sin recuadro vuelve a pantalla completa, sin recargar el canal.
    @PluginMethod
    public void setRect(final PluginCall call) {
        final JSObject rect = call.getObject("rect", null);
        handler.post(new Runnable() {
            @Override
            public void run() {
                ensureView();
                applyRect(rect);
                call.resolve();
            }
        });
    }

    private void applyRect(JSObject rect) {
        if (view == null) { return; }
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams)) { return; }
        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp;
        WebView wv = getBridge().getWebView();
        if (rect == null || wv == null || wv.getWidth() == 0) {
            m.width = ViewGroup.LayoutParams.MATCH_PARENT;
            m.height = ViewGroup.LayoutParams.MATCH_PARENT;
            m.leftMargin = 0;
            m.topMargin = 0;
        } else {
            float scale = wv.getWidth() / 1280f;
            m.width = Math.max(1, (int) Math.round(rect.optDouble("w", 0) * scale));
            m.height = Math.max(1, (int) Math.round(rect.optDouble("h", 0) * scale));
            m.leftMargin = wv.getLeft() + (int) Math.round(rect.optDouble("x", 0) * scale);
            m.topMargin = wv.getTop() + (int) Math.round(rect.optDouble("y", 0) * scale);
        }
        view.setLayoutParams(m);
        view.requestLayout();
    }

    @PluginMethod
    public void pause(final PluginCall call) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                userPaused = true;
                if (player != null) { player.pause(); }
                call.resolve();
            }
        });
    }

    @PluginMethod
    public void resume(final PluginCall call) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                userPaused = false;
                // En vivo: al reanudar se vuelve al punto en vivo.
                if (player != null) { player.seekToDefaultPosition(); player.play(); }
                else if (active) { start(); }
                call.resolve();
            }
        });
    }

    /* ---------- ciclo de vida: salir con Home detiene la descarga; al volver, reconecta ---------- */

    @Override
    protected void handleOnPause() {
        super.handleOnPause();
        if (active) {
            pausedByApp = true;
            cancelTimers();
            releasePlayer();
        }
    }

    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        if (active && pausedByApp) {
            pausedByApp = false;
            attempts = 0;
            start();
        }
    }

    @Override
    protected void handleOnDestroy() {
        active = false;
        cancelTimers();
        releasePlayer();
        super.handleOnDestroy();
    }

    /* ---------- reproducción ---------- */

    private void ensureView() {
        if (view != null) { return; }
        view = new PlayerView(getActivity());
        view.setUseController(false);
        view.setFocusable(false);
        view.setFocusableInTouchMode(false);
        view.setShutterBackgroundColor(Color.BLACK);
        view.setBackgroundColor(Color.BLACK);
        view.setKeepContentOnPlayerReset(true);
        view.setVisibility(View.GONE);
        WebView wv = getBridge().getWebView();
        ViewGroup parent = (ViewGroup) wv.getParent();
        parent.addView(view, 0, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Con la vista previa la página queda transparente: fuera del recuadro se ve este color de fondo.
        parent.setBackgroundColor(Color.parseColor("#0C0A1A"));
        wv.setBackgroundColor(Color.TRANSPARENT);
        wv.requestFocus();
    }

    private void start() {
        cancelTimers();
        releasePlayer();
        if (!active) { return; }

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(getContext())
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF);
        if (preferSoftware || forceSoftware) { renderers.setMediaCodecSelector(SOFTWARE_FIRST); }

        // Buffer pensado para cajas con poca memoria: arranca con 2,5 s y guarda hasta 40 s.
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 40000, 2500, 5000)
            .build();

        DefaultTrackSelector selector = new DefaultTrackSelector(getContext());
        if (tunneling) {
            // Video directo por el chip de la caja: en muchas cajas así se quita el entrelazado (rayas).
            selector.setParameters(selector.buildUponParameters().setTunnelingEnabled(true));
        }
        player = new ExoPlayer.Builder(getContext(), renderers)
            .setLoadControl(loadControl)
            .setTrackSelector(selector)
            .build();
        player.setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build(), true);
        player.addListener(listener);
        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onVideoDecoderInitialized(@NonNull EventTime t, @NonNull String name, long initTs, long initMs) {
                decoderName = name;
            }
        });
        lastEmitted = "";
        view.setPlayer(player);
        applyResize();
        view.setVisibility(View.VISIBLE);
        view.setKeepScreenOn(true);

        player.setMediaSource(buildSource());
        deinterlace = !effectFailed && SD_URLS.contains(url);
        if (deinterlace) {
            player.setVideoEffects(java.util.Collections.<androidx.media3.common.Effect>singletonList(new DeinterlaceEffect()));
        }
        player.setPlayWhenReady(!userPaused);
        player.prepare();

        lastPos = -1;
        lastPosAt = System.currentTimeMillis();
        handler.postDelayed(stallCheck, hadPlayed ? STALL_MS : FIRST_LOAD_MS);
        handler.postDelayed(freezeWatch, WATCH_MS);
        emit(attempts == 0 ? "loading" : "buffering", null);
    }

    private MediaSource buildSource() {
        Map<String, String> headers = new HashMap<>();
        if (referrer.length() > 0) { headers.put("Referer", referrer); }
        HttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent.length() > 0 ? userAgent : DEFAULT_UA)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(15000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers);
        MediaItem item = MediaItem.fromUri(Uri.parse(url));
        int tsFlags = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
            | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS;
        if (useHls) {
            return new HlsMediaSource.Factory(http)
                .setExtractorFactory(new DefaultHlsExtractorFactory(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES, true))
                .setAllowChunklessPreparation(true)
                .createMediaSource(item);
        }
        DefaultExtractorsFactory extractors = new DefaultExtractorsFactory().setTsExtractorFlags(tsFlags);
        return new ProgressiveMediaSource.Factory(http, extractors).createMediaSource(item);
    }

    private final Player.Listener listener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            if (!active) { return; }
            if (state == Player.STATE_BUFFERING) {
                bufferingCount++;
                handler.removeCallbacks(stallCheck);
                handler.postDelayed(stallCheck, hadPlayed ? STALL_MS : FIRST_LOAD_MS);
                // Algunas cajas (chip Allwinner) entran y salen de "cargando" cientos de veces por segundo:
                // solo se avisa a la pantalla si de verdad dura más de un segundo.
                handler.removeCallbacks(bufferingNotice);
                if (hadPlayed) { handler.postDelayed(bufferingNotice, BUFFER_NOTICE_MS); }
            } else if (state == Player.STATE_READY) {
                handler.removeCallbacks(stallCheck);
                handler.removeCallbacks(bufferingNotice);
            } else if (state == Player.STATE_ENDED) {
                // Un canal en vivo no "termina": si termina es porque se cayó la conexión.
                handler.post(new Runnable() {
                    @Override
                    public void run() { if (active) { retry("La transmisión se detuvo."); } }
                });
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (!active || !isPlaying) { return; }
            hadPlayed = true;
            handler.removeCallbacks(stallCheck);
            handler.removeCallbacks(bufferingNotice);
            if (!stablePending) {
                stablePending = true;
                handler.postDelayed(stableReset, STABLE_MS);
            }
            emit("playing", null);
        }

        @Override
        public void onVideoSizeChanged(@NonNull VideoSize size) {
            if (size.height > 0) {
                // Video 16:9 metido en un cuadro 4:3 sin avisarlo (común en canales de TV 1080i):
                // en "Original" se mostraría con franjas negras y angosto; se muestra a pantalla completa.
                boolean squarePixels = Math.abs(size.pixelWidthHeightRatio - 1f) < 0.01f;
                anamorphic = squarePixels && ((size.width == 1440 && size.height == 1080)
                    || (size.width == 960 && size.height == 720) || (size.width == 1280 && size.height == 1080));
                applyResize();
                // Canal de baja calidad (480 / 576 líneas): casi siempre viene entrelazado (rayas).
                // La primera vez se reinicia una sola vez con el filtro anti-rayas puesto.
                if (size.height <= 576 && !deinterlace && !effectFailed && !SD_URLS.contains(url)) {
                    SD_URLS.add(url);
                    handler.post(new Runnable() {
                        @Override
                        public void run() { if (active) { start(); } }
                    });
                }
                JSObject d = new JSObject();
                d.put("width", size.width);
                d.put("height", size.height);
                emit("video", d);
            }
        }

        @Override
        public void onPlayerError(@NonNull final PlaybackException e) {
            // Se maneja fuera del aviso para poder liberar el reproductor con seguridad.
            handler.post(new Runnable() {
                @Override
                public void run() { if (active) { handleError(e); } }
            });
        }
    };

    private void handleError(PlaybackException e) {
        int code = e.errorCode;
        if (code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && player != null) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        if (deinterlace && (code == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED
            || code == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED)) {
            // El equipo no soporta el filtro anti-rayas: se apaga y el canal sigue como antes.
            effectFailed = true;
            start();
            return;
        }
        boolean formatError = e.getCause() instanceof UnrecognizedInputFormatException
            || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
            || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
            || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
            || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED;
        if (!hadPlayed && formatError && !triedOtherType) {
            // El enlace no dice si es HLS o TS: probamos el otro tipo de inmediato.
            triedOtherType = true;
            useHls = !useHls;
            start();
            return;
        }
        boolean decoderError = code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
            || code == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED
            || code == PlaybackException.ERROR_CODE_DECODING_FAILED
            || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
            || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED;
        if (decoderError && !preferSoftware) {
            preferSoftware = true;
            start();
            return;
        }
        retry(messageFor(e, formatError, decoderError));
    }

    private void retry(String why) {
        cancelTimers();
        releasePlayer();
        if (!active) { return; }
        attempts++;
        int max = hadPlayed ? MAX_AFTER : MAX_FIRST;
        if (attempts > max) {
            JSObject d = new JSObject();
            d.put("message", why + (hadPlayed
                ? " No se pudo recuperar la señal. Pulsa OK para reintentar o cambia de canal."
                : " Prueba otro canal o revisa tu lista."));
            emit("error", d);
            if (view != null) { view.setKeepScreenOn(false); }
            return;
        }
        long delay = DELAYS[Math.min(attempts - 1, DELAYS.length - 1)];
        JSObject d = new JSObject();
        d.put("attempt", attempts);
        d.put("max", max);
        d.put("message", why);
        emit("retry", d);
        handler.postDelayed(restart, delay);
    }

    private String messageFor(PlaybackException e, boolean formatError, boolean decoderError) {
        if (e instanceof androidx.media3.exoplayer.ExoPlaybackException) {
            Throwable c = e.getCause();
            if (c instanceof HttpDataSource.InvalidResponseCodeException) {
                int rc = ((HttpDataSource.InvalidResponseCodeException) c).responseCode;
                if (rc == 401 || rc == 403) { return "El servidor no dio permiso (código " + rc + ")."; }
                if (rc == 404) { return "El canal no está disponible en el servidor (código 404)."; }
                return "El servidor respondió con el código " + rc + ".";
            }
        }
        if (formatError) { return "El formato de este canal no es compatible."; }
        if (decoderError) { return "Este equipo no pudo decodificar el video."; }
        if (e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
            || e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            return "Se perdió la conexión con el servidor.";
        }
        return "Error al reproducir el canal.";
    }

    private void releasePlayer() {
        if (player != null) {
            player.removeListener(listener);
            try { player.stop(); } catch (Exception ignored) { /* nada */ }
            player.release();
            player = null;
        }
    }

    private void cancelTimers() {
        handler.removeCallbacks(stallCheck);
        handler.removeCallbacks(stableReset);
        handler.removeCallbacks(freezeWatch);
        handler.removeCallbacks(restart);
    }

    private void emit(String state, JSObject extra) {
        if (extra == null && state.equals(lastEmitted)) { return; }
        lastEmitted = state;
        JSObject d = extra != null ? extra : new JSObject();
        d.put("state", state);
        notifyListeners("state", d);
    }

    private void applyResize() {
        if (view == null) { return; }
        int mode = resizeMode;
        if (anamorphic && mode == AspectRatioFrameLayout.RESIZE_MODE_FIT) { mode = AspectRatioFrameLayout.RESIZE_MODE_FILL; }
        view.setResizeMode(mode);
    }

    private static boolean looksHls(String u) {
        String s = u.toLowerCase();
        return s.contains(".m3u8") || s.contains("type=m3u8") || s.contains("output=hls") || s.contains("/hls/");
    }

    private static int fitToMode(String fit) {
        if ("cover".equals(fit)) { return AspectRatioFrameLayout.RESIZE_MODE_ZOOM; }
        if ("fill".equals(fit)) { return AspectRatioFrameLayout.RESIZE_MODE_FILL; }
        return AspectRatioFrameLayout.RESIZE_MODE_FIT;
    }

    // Igual que el selector normal, pero pone primero los decodificadores por software.
    private static final MediaCodecSelector SOFTWARE_FIRST = new MediaCodecSelector() {
        @Override
        public List<MediaCodecInfo> getDecoderInfos(String mimeType, boolean secure, boolean tunneling)
            throws androidx.media3.exoplayer.mediacodec.MediaCodecUtil.DecoderQueryException {
            List<MediaCodecInfo> all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling);
            List<MediaCodecInfo> soft = new ArrayList<>();
            List<MediaCodecInfo> hard = new ArrayList<>();
            for (MediaCodecInfo i : all) {
                if (i.softwareOnly) { soft.add(i); } else { hard.add(i); }
            }
            soft.addAll(hard);
            return soft;
        }
    };
}
