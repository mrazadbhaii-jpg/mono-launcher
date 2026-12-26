package com.pixelnest.monolauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            boolean enabled = c.getSharedPreferences("mono", Context.MODE_PRIVATE)
                    .getBoolean("overlayEnabled", false);
            if (enabled && Settings.canDrawOverlays(c)) OverlayService.start(c);
        } catch (Exception ignored) {}
    }
}
