package com.pixelnest.monolauncher;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

public class ClearService extends AccessibilityService {
    public static ClearService instance;
    Handler handler = new Handler(Looper.getMainLooper());
    TextView overlayBtn;
    WindowManager wm;
    boolean overlayShown = false;
    long recentsAt = 0;
    long shadeAt = 0;

    @Override protected void onServiceConnected() {
        instance = this;
        // Keep Mono overlay (shutter/volume/lock) alive when accessibility is on
        try {
            boolean enabled = getSharedPreferences("mono", MODE_PRIVATE).getBoolean("overlayEnabled", false);
            if (enabled && Settings.canDrawOverlays(this)) OverlayService.start(this);
        } catch (Exception ignored) {}
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        // Volume buttons -> Mono Nothing volume panel instead of system volume UI.
        // Same route Play Store volume-panel apps use (accessibility key filter).
        try {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                    || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
                boolean enabled = getSharedPreferences("mono", MODE_PRIVATE).getBoolean("overlayEnabled", false);
                boolean volPanel = getSharedPreferences("mono", MODE_PRIVATE).getBoolean("overlayVolume", true);
                if (enabled && volPanel && Settings.canDrawOverlays(this)) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (OverlayService.instance == null) OverlayService.start(this);
                        int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? 1
                                : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
                        handler.postDelayed(() -> {
                            if (OverlayService.instance != null) OverlayService.instance.adjustVolume(dir);
                        }, OverlayService.instance == null ? 350 : 0);
                    }
                    return true; // consume: system volume bar does not show
                }
            }
        } catch (Exception ignored) {}
        return super.onKeyEvent(event);
    }
    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(android.content.Intent intent) { hideOverlay(); instance = null; return super.onUnbind(intent); }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        // Detect system Recents screen -> show floating CLEAR ALL button inside it
        try {
            CharSequence pkgCs = event.getPackageName();
            String pkg = pkgCs == null ? "" : pkgCs.toString();
            CharSequence clsCs = event.getClassName();
            String cls = clsCs == null ? "" : clsCs.toString().toLowerCase(Locale.ENGLISH);
            // v10: if the system notification shade still wins the top swipe,
            // close it and open Mono shutter instead (user-toggleable).
            try {
                android.content.SharedPreferences pr = getSharedPreferences("mono", MODE_PRIVATE);
                boolean shade = pkg.contains("systemui")
                        && (cls.contains("notificationshade") || cls.contains("shade")
                            || cls.contains("statusbar") || cls.contains("quicksettings")
                            || cls.contains("notificationpanel"))
                        && !cls.contains("recents") && !cls.contains("overview");
                if (shade && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        && pr.getBoolean("overlayEnabled", false)
                        && pr.getBoolean("overlayShutter", true)
                        && pr.getBoolean("overlayInterceptShade", true)
                        && Settings.canDrawOverlays(this)
                        && System.currentTimeMillis() - shadeAt > 1800) {
                    shadeAt = System.currentTimeMillis();
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    if (OverlayService.instance == null) OverlayService.start(this);
                    handler.postDelayed(() -> {
                        if (OverlayService.instance != null) OverlayService.instance.showShutter();
                    }, 320);
                }
            } catch (Exception ignored) {}
            boolean recents = cls.contains("recents") || cls.contains("overview")
                    || (pkg.contains("systemui") && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            if (recents && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                // Only if a Clear-all-ish node exists OR class says recents (avoid showing on notification shade)
                if (cls.contains("recents") || cls.contains("overview") || hasClearNode()) {
                    recentsAt = System.currentTimeMillis();
                    showOverlay();
                    handler.postDelayed(this::maybeHide, 12000);
                }
            }
            if (pkg.equals(getPackageName()) && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && System.currentTimeMillis() - recentsAt > 600) {
                hideOverlay();
            }
        } catch (Exception ignored) {}
    }
    void maybeHide() { if (System.currentTimeMillis() - recentsAt >= 11500) hideOverlay(); }
    boolean hasClearNode() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            for (String t : new String[]{"Clear all", "Close all"}) {
                List<AccessibilityNodeInfo> n = root.findAccessibilityNodeInfosByText(t);
                if (n != null && !n.isEmpty()) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
    void showOverlay() {
        if (overlayShown || !Settings.canDrawOverlays(this)) return;
        try {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            overlayBtn = new TextView(this);
            overlayBtn.setText("✕  CLEAR ALL");
            overlayBtn.setTextColor(Color.WHITE);
            overlayBtn.setTextSize(16);
            overlayBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            overlayBtn.setGravity(Gravity.CENTER);
            overlayBtn.setPadding(60, 34, 60, 34);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.rgb(255, 45, 32));
            bg.setCornerRadius(60);
            overlayBtn.setBackground(bg);
            overlayBtn.setOnClickListener(v -> {
                hideOverlay();
                if (!tryClickClear()) {
                    // retry a few times, recents UI may still be settling
                    long[] d = {400, 900, 1600};
                    for (long x : d) handler.postDelayed(() -> {
                        if (tryClickClear()) handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_HOME), 600);
                    }, x);
                } else {
                    handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_HOME), 600);
                }
            });
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.y = 140;
            wm.addView(overlayBtn, lp);
            overlayShown = true;
        } catch (Exception ignored) { overlayShown = false; }
    }
    void hideOverlay() {
        try { if (overlayShown && wm != null && overlayBtn != null) wm.removeView(overlayBtn); } catch (Exception ignored) {}
        overlayShown = false; overlayBtn = null;
    }

    public void clearAll() {
        performGlobalAction(GLOBAL_ACTION_RECENTS);
        long[] delays = {800, 1400, 2200, 3200};
        for (long d : delays) {
            handler.postDelayed(() -> {
                if (tryClickClear()) {
                    hideOverlay();
                    handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_HOME), 700);
                }
            }, d);
        }
    }

    boolean tryClickClear() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        String[] texts = {"Clear all", "CLEAR ALL", "Clear All", "Close all", "সব মুছুন", "সব বন্ধ করুন", "Clear"};
        for (String t : texts) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(t);
            if (nodes == null) continue;
            for (AccessibilityNodeInfo n : nodes) {
                CharSequence txt = n.getText();
                if (txt == null) continue;
                String s = txt.toString().trim().toLowerCase(Locale.ENGLISH);
                if (!(s.equals("clear all") || s.equals("close all") || s.equals("clear")
                        || s.contains("সব মুছুন") || s.contains("সব বন্ধ"))) continue;
                AccessibilityNodeInfo cur = n;
                for (int i = 0; i < 4 && cur != null; i++) {
                    if (cur.isClickable()) return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    cur = cur.getParent();
                }
            }
        }
        return false;
    }
}
