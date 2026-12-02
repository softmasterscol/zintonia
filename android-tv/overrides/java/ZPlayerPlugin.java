package com.softmasterscol.zintonia;

import android.graphics.Color;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.common.MimeTypes;
import java.util.HashMap;
import java.util.Map;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/* Reproductor nativo (ExoPlayer) que se dibuja detras del WebView transparente. */
@OptIn(markerClass = UnstableApi.class)
@CapacitorPlugin(name = "ZPlayer")
public class ZPlayerPlugin extends Plugin {
    private ExoPlayer player;
    private PlayerView view;
    private DefaultHttpDataSource.Factory http;
    private MediaItem current;
    private int reconnects = 0;
    private long lastReconnect = 0;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    /* Reconecta el directo sin molestar al usuario (el servidor cerro la conexion o hubo un corte). */
    private boolean reconnect() {
        long now = System.currentTimeMillis();
        if (now - lastReconnect > 60000) { reconnects = 0; }
        if (current == null || reconnects >= 8) { return false; }
        reconnects++;
        lastReconnect = now;
        final MediaItem item = current;
        handler.postDelayed(new Runnable() {
            public void run() {
                if (player == null || current != item) { return; }
                player.setMediaItem(item);
                player.prepare();
                player.setPlayWhenReady(true);
            }
        }, 800);
        return true;
    }

    private void ensure() {
        if (player != null) { return; }
        http = new DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 11) Zintonia/1.0");
        DefaultLoadControl load = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 60000, 2000, 5000).setTargetBufferBytes(24 * 1024 * 1024).build();
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(getContext())
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        DefaultMediaSourceFactory msf = new DefaultMediaSourceFactory(http)
            .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(8));
        player = new ExoPlayer.Builder(getContext(), renderers)
            .setMediaSourceFactory(msf)
            .setLoadControl(load)
            .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED && reconnect()) { return; }
                JSObject o = new JSObject();
                o.put("state", state == Player.STATE_READY ? "ready"
                    : state == Player.STATE_BUFFERING ? "buffering"
                    : state == Player.STATE_ENDED ? "ended" : "idle");
                notifyListeners("state", o);
            }
            @Override
            public void onPlayerError(PlaybackException error) {
                int c = error.errorCode;
                boolean io = c == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                    || (c >= 2000 && c < 3000 && c != PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                        && c != PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                        && c != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
                    || c == PlaybackException.ERROR_CODE_TIMEOUT;
                if (io && reconnect()) { return; }
                JSObject o = new JSObject();
                o.put("code", error.errorCode);
                o.put("message", String.valueOf(error.getErrorCodeName()));
                notifyListeners("error", o);
            }
        });
        view = new PlayerView(getContext());
        view.setUseController(false);
        view.setShutterBackgroundColor(Color.BLACK);
        view.setPlayer(player);
        view.setFocusable(false);
        ViewGroup parent = (ViewGroup) getBridge().getWebView().getParent();
        parent.addView(view, 0, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        getBridge().getWebView().setBackgroundColor(Color.TRANSPARENT);
    }

    @PluginMethod
    public void play(final PluginCall call) {
        final String url = call.getString("url");
        getActivity().runOnUiThread(new Runnable() {
            public void run() {
                ensure();
                view.setVisibility(android.view.View.VISIBLE);
                String ua = call.getString("ua", "");
                String ref = call.getString("ref", "");
                boolean alt = Boolean.TRUE.equals(call.getBoolean("alt", false));
                // Segundo intento: se presenta como VLC, que muchos servidores aceptan
                if (ua == null || ua.length() == 0) {
                    ua = alt ? "VLC/3.0.18 LibVLC/3.0.18" : "Mozilla/5.0 (Linux; Android 11) Zintonia/1.0";
                }
                http.setUserAgent(ua);
                Map<String, String> h = new HashMap<String, String>();
                if (ref != null && ref.length() > 0) { h.put("Referer", ref); }
                http.setDefaultRequestProperties(h);
                MediaItem.Builder mb = new MediaItem.Builder().setUri(url);
                String low = url.toLowerCase();
                if (low.contains(".m3u8")) { mb.setMimeType(MimeTypes.APPLICATION_M3U8); }
                current = mb.build();
                reconnects = 0;
                player.setMediaItem(current);
                player.prepare();
                player.setPlayWhenReady(true);
                call.resolve();
            }
        });
    }

    @PluginMethod
    public void stop(final PluginCall call) {
        getActivity().runOnUiThread(new Runnable() {
            public void run() {
                current = null;
                if (player != null) { player.stop(); player.clearMediaItems(); }
                if (view != null) { view.setVisibility(android.view.View.GONE); }
                call.resolve();
            }
        });
    }

    @PluginMethod
    public void pause(final PluginCall call) {
        getActivity().runOnUiThread(new Runnable() {
            public void run() {
                if (player != null) { player.setPlayWhenReady(!call.getBoolean("pause", true)); }
                call.resolve();
            }
        });
    }

    @PluginMethod
    public void setAspect(final PluginCall call) {
        final String fit = call.getString("fit", "contain");
        getActivity().runOnUiThread(new Runnable() {
            public void run() {
                if (view != null) {
                    view.setResizeMode("cover".equals(fit) ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        : "fill".equals(fit) ? AspectRatioFrameLayout.RESIZE_MODE_FILL
                        : AspectRatioFrameLayout.RESIZE_MODE_FIT);
                }
                call.resolve();
            }
        });
    }
}
