package com.pixelnest.monolauncher;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.util.Locale;

/**
 * v13: no Clear All, no Dynamic Island. This service only:
 *  1) volume keys -> small Mono volume panel,
 *  2) Play Store control-center route: accessibility detects the system
 *     Quick Settings shade window, closes it (BACK), opens Mono panel.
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
    // Back-compat no-ops (Clear All permanently removed, never shows).
    public void hideOverlay() {}
    public void clearAll() {}

    boolean isShadeText(String x) {
        if (x == null) return false;
        String t = x.toLowerCase(Locale.ENGLISH);
        if (t.contains("recents") || t.contains("overview") || t.contains("keyguard")
                || t.contains("lockscreen") || t.contains("lock_screen")) return false;
        return t.contains("notificationshade") || t.contains("notification_shade")
                || t.contains("quicksettings") || t.contains("quick_settings")
                || t.contains("controlcenter") || t.contains("control_center")
                || t.contains("notificationpanel") || t.contains("statusbarwindow")
                || t.contains("shadewindow") || t.contains("qs_panel") || t.contains("qspanel");
    }
    boolean shadeWindowOpen() {
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> wins = getWindows();
            if (wins == null) return false;
            for (android.view.accessibility.AccessibilityWindowInfo w : wins) {
                if (w == null) continue;
                CharSequence title = null;
                try { title = w.getTitle(); } catch (Exception ignored) {}
                android.view.accessibility.AccessibilityNodeInfo root = null;
                try { root = w.getRoot(); } catch (Exception ignored) {}
                String pkg = root != null && root.getPackageName() != null ? root.getPackageName().toString() : "";
                String cls = root != null && root.getClassName() != null ? root.getClassName().toString() : "";
                if (root != null) root.recycle();
                boolean sysUi = pkg.contains("systemui");
                if ((sysUi && (isShadeText(cls) || isShadeText(title == null ? "" : title.toString())))
                        || isShadeText(title == null ? "" : title.toString())) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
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
            if (!pr.getBoolean("overlayEnabled", false)
                    || !pr.getBoolean("overlayShutter", true)
                    || !pr.getBoolean("overlayInterceptShade", true)
                    || !Settings.canDrawOverlays(this)) return;
            if (OverlayService.instance != null && OverlayService.instance.shutterView != null) return;
            if (System.currentTimeMillis() - shadeAt < 2500) return;
            CharSequence pkgCs = event.getPackageName();
            String pkg = pkgCs == null ? "" : pkgCs.toString();
            CharSequence clsCs = event.getClassName();
            String cls = clsCs == null ? "" : clsCs.toString();
            int type = event.getEventType();
            boolean eventShade = pkg.contains("systemui") && isShadeText(cls)
                    && (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                        || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED);
            if (!eventShade && !shadeWindowOpen()) return;
            shadeAt = System.currentTimeMillis();
            performGlobalAction(GLOBAL_ACTION_BACK); // close system shade
            if (OverlayService.instance == null) OverlayService.start(this);
            for (long delay : new long[]{180, 450, 900}) {
                handler.postDelayed(() -> {
                    try {
                        if (OverlayService.instance != null
                                && OverlayService.instance.shutterView == null)
                            OverlayService.instance.showShutter();
                    } catch (Exception ignored) {}
                }, delay);
            }
        } catch (Exception ignored) {}
    }
}
