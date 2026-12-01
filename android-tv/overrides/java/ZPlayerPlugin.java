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

    private void ensure() {
        if (player != null) { return; }
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 11) Zintonia/1.0");
        DefaultLoadControl load = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(5000, 30000, 1500, 3000).build();
        player = new ExoPlayer.Builder(getContext())
            .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
            .setLoadControl(load)
            .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                JSObject o = new JSObject();
                o.put("state", state == Player.STATE_READY ? "ready"
                    : state == Player.STATE_BUFFERING ? "buffering"
                    : state == Player.STATE_ENDED ? "ended" : "idle");
                notifyListeners("state", o);
            }
            @Override
            public void onPlayerError(PlaybackException error) {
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
                player.setMediaItem(MediaItem.fromUri(url));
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
