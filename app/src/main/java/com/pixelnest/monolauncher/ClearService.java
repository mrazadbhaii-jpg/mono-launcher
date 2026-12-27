package com.pixelnest.monolauncher;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.util.Locale;

/** v15 accessibility: volume keys -> small Mono volume panel, and
 * keyguard window -> clock-only Mono lock. No shutter/shade intercept. */
public class ClearService extends AccessibilityService {
    public static ClearService instance;
    Handler handler = new Handler(Looper.getMainLooper());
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
                        // v14: queue the key into service start (was dropped ->
                        // volume bar disappeared); still consume the key
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            int dir0 = code == KeyEvent.KEYCODE_VOLUME_UP ? 1
                                    : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
                            try {
                                android.content.Intent vi = new android.content.Intent(this, OverlayService.class);
                                vi.setAction("ADJUST_VOLUME"); vi.putExtra("dir", dir0);
                                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(vi); else startService(vi);
                            } catch (Exception ignored) {}
                        }
                        return true;
                    }
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        long now = System.currentTimeMillis();
                        int rep = event.getRepeatCount();
                        // v20: light tap = 1%; holding repeats faster with bigger steps
                        if (rep == 0 && now - lastVolKeyAt < 90) return true;
                        if (rep > 0 && now - lastVolKeyAt < 55) return true;
                        lastVolKeyAt = now;
                        int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? 1
                                : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
                        int step = rep <= 2 ? 1 : rep <= 6 ? 2 : rep <= 12 ? 5 : 10;
                        OverlayService.instance.adjustVolume(dir, step);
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
    // Back-compat no-ops (Clear All permanently removed, never shows).
    public void lockNow(){ try{ performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); }catch(Exception ignored){} }
    public boolean takeScreenshot(){ try{ return performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); }catch(Exception e){ return false; } }
    public void hideOverlay() {}
    public void clearAll() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        try {
            android.content.SharedPreferences pr = getSharedPreferences("mono", MODE_PRIVATE);
            // v14 lock trigger: keyguard window appears -> Mono lock activity
            try {
                String p0 = event.getPackageName()==null?"":event.getPackageName().toString();
                String c0 = event.getClassName()==null?"":event.getClassName().toString().toLowerCase(Locale.ENGLISH);
                if (pr.getBoolean("overlayEnabled", false) && pr.getBoolean("overlayLock", true)
                        && p0.contains("systemui") && (c0.contains("keyguard") || c0.contains("lockscreen"))) {
                    if (OverlayService.instance != null) OverlayService.instance.maybeShowLock();
                    else OverlayService.start(this);
                }
            } catch (Exception ignored) {}
        } catch (Exception ignored) {}
    }
}
