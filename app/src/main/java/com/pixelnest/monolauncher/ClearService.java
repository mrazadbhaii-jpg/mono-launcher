package com.pixelnest.monolauncher;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.util.Locale;

/**
 * v12: Clear All is REMOVED permanently — no recents button, no clear
 * attempts, no floating overlay from this service (that button kept
 * reappearing and caused flicker/crash loops). This service now only:
 *  1) volume keys -> Mono volume panel,  2) system shade detection ->
 *     close shade, open Mono shutter. Nothing else.
 */
public class ClearService extends AccessibilityService {
    public static ClearService instance;
    Handler handler = new Handler(Looper.getMainLooper());
    long shadeAt = 0;
    long lastVolKeyAt = 0;

    @Override protected void onServiceConnected() {
        instance = this;
        try {
            boolean enabled = getSharedPreferences("mono", MODE_PRIVATE).getBoolean("overlayEnabled", false);
            if (enabled && Settings.canDrawOverlays(this)) OverlayService.start(this);
        } catch (Exception ignored) {}
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        try {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                    || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
                android.content.SharedPreferences pr = getSharedPreferences("mono", MODE_PRIVATE);
                boolean enabled = pr.getBoolean("overlayEnabled", false);
                boolean volPanel = pr.getBoolean("overlayVolume", true);
                if (enabled && volPanel && Settings.canDrawOverlays(this)) {
                    if (OverlayService.instance == null) {
                        OverlayService.start(this);
                        return false; // fail-safe: system volume still works
                    }
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        long now = System.currentTimeMillis();
                        if (now - lastVolKeyAt < 110) return true;
                        lastVolKeyAt = now;
                        int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? 1
                                : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
                        OverlayService.instance.adjustVolume(dir);
                    }
                    return true;
                } else if (OverlayService.instance != null) {
                    OverlayService.instance.hideVolume();
                }
            }
        } catch (Exception ignored) {}
        return super.onKeyEvent(event);
    }

    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(android.content.Intent intent) {
        handler.removeCallbacksAndMessages(null);
        instance = null;
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        instance = null;
        super.onDestroy();
    }

    // Emergency: remove every stuck Mono overlay view right now.
    public void forceRemoveOverlays() {
        try { if (OverlayService.instance != null) OverlayService.instance.hideAllViews(); }
        catch (Exception ignored) {}
    }
    // Back-compat no-ops (v12: Clear All permanently removed, never shows).
    public void hideOverlay() {}
    public void clearAll() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        try {
            CharSequence pkgCs = event.getPackageName();
            String pkg = pkgCs == null ? "" : pkgCs.toString();
            CharSequence clsCs = event.getClassName();
            String cls = clsCs == null ? "" : clsCs.toString().toLowerCase(Locale.ENGLISH);
            android.content.SharedPreferences pr = getSharedPreferences("mono", MODE_PRIVATE);
            boolean shade = pkg.contains("systemui")
                    && (cls.contains("notificationshade") || cls.contains("shade")
                        || cls.contains("statusbar") || cls.contains("quicksettings")
                        || cls.contains("notificationpanel") || cls.contains("controlcenter"))
                    && !cls.contains("recents") && !cls.contains("overview");
            int type = event.getEventType();
            if (shade
                    && (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                    && pr.getBoolean("overlayEnabled", false)
                    && pr.getBoolean("overlayShutter", true)
                    && pr.getBoolean("overlayInterceptShade", true)
                    && Settings.canDrawOverlays(this)
                    && (OverlayService.instance == null || OverlayService.instance.shutterView == null)
                    && System.currentTimeMillis() - shadeAt > 2500) {
                shadeAt = System.currentTimeMillis();
                performGlobalAction(GLOBAL_ACTION_BACK);
                if (OverlayService.instance == null) OverlayService.start(this);
                // Retry a few times: service may need a moment to start.
                for (long delay : new long[]{300, 700, 1200}) {
                    handler.postDelayed(() -> {
                        try {
                            if (OverlayService.instance != null
                                    && OverlayService.instance.shutterView == null)
                                OverlayService.instance.showShutter();
                        } catch (Exception ignored) {}
                    }, delay);
                }
            }
        } catch (Exception ignored) {}
    }
}
