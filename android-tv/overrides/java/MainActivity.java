package com.softmasterscol.zintonia;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(ZPlayerPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
