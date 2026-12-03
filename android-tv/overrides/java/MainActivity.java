package com.softmasterscol.zintonia;

import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Reproductor nativo propio (ver ZPlayerPlugin.java)
        registerPlugin(ZPlayerPlugin.class);
        super.onCreate(savedInstanceState);

        // La app está diseñada a 1280x720 (<meta name="viewport" content="width=1280">).
        // Sin esto, en cajas con pantalla "pequeña" para el navegador (p. ej. 962 puntos) se ve solo
        // una parte y la imagen se corre hacia un lado al mover el control.
        WebView wv = getBridge().getWebView();
        WebSettings s = wv.getSettings();
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        wv.setInitialScale(0);
        wv.setHorizontalScrollBarEnabled(false);
        wv.setVerticalScrollBarEnabled(false);
    }
}
