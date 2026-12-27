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
    // v11 single-flight clear: v10 scheduled 4 click attempts + a HOME after
    // every success, and the shade interceptor fired BACK+shutter during
    // recents — recents/home/shutter flickered in a loop (phone "shaking").
    boolean clearing = false;
    long clearingUntil = 0;
    long lastVolKeyAt = 0;
    static final Object CLEAR_TOKEN = new Object();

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
                    if (OverlayService.instance == null) {
                        // Fail-safe: if the overlay service is not actually
                        // running (background FGS start can be refused), do
                        // NOT consume the key — system volume must still work.
                        OverlayService.start(this);
                        return false;
                    }
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        long now = System.currentTimeMillis();
                        if (now - lastVolKeyAt < 110) return true; // debounce repeats
                        lastVolKeyAt = now;
                        int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? 1
                                : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
                        OverlayService.instance.adjustVolume(dir);
                    }
                    return true; // consume: system volume bar does not show
                } else if (OverlayService.instance != null) {
                    OverlayService.instance.hideVolume(); // toggle OFF removes stuck panel now
                }
            }
        } catch (Exception ignored) {}
        return super.onKeyEvent(event);
    }
    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(android.content.Intent intent) {
        handler.removeCallbacksAndMessages(CLEAR_TOKEN);
        clearing = false; hideOverlay(); instance = null; return super.onUnbind(intent);
    }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(CLEAR_TOKEN);
        clearing = false; hideOverlay(); instance = null; super.onDestroy();
    }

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
                        && !clearing && System.currentTimeMillis() > clearingUntil
                        && (OverlayService.instance == null || OverlayService.instance.shutterView == null)
                        && System.currentTimeMillis() - shadeAt > 3000) {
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
                    showOverlay(); // auto-hides in 6s (v11, was stuck 12s+)
                }
            }
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && !pkg.contains("systemui") && !pkg.contains("launcher")
                    && System.currentTimeMillis() - recentsAt > 700) {
                hideOverlay(); // left recents -> button must not stay stuck
            }
        } catch (Exception ignored) {}
    }
    void maybeHide() { if (System.currentTimeMillis() - recentsAt >= 5500) hideOverlay(); }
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
                runClearAttempts(0); // single-flight, max 3 attempts, one HOME
            });
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.y = 140;
            overlayBtn.setOnLongClickListener(v -> { hideOverlay(); return true; }); // long-press = remove
            wm.addView(overlayBtn, lp);
            overlayShown = true;
            handler.postDelayed(this::maybeHide, CLEAR_TOKEN, 6000);
        } catch (Exception ignored) { overlayShown = false; }
    }
    public void hideOverlay() {
        try {
            if (wm != null && overlayBtn != null) {
                overlayBtn.setVisibility(android.view.View.GONE);
                try { wm.removeViewImmediate(overlayBtn); } catch (Exception e) { wm.removeView(overlayBtn); }
            }
        } catch (Exception ignored) {}
        overlayShown = false; overlayBtn = null;
    }

    // Emergency: remove every stuck Mono overlay view right now.
    public void forceRemoveOverlays() {
        handler.removeCallbacksAndMessages(CLEAR_TOKEN);
        clearing = false; hideOverlay();
        if (OverlayService.instance != null) OverlayService.instance.hideAllViews();
    }
    public void clearAll() {
        if (clearing) return; // already running: ignore extra taps (loop guard)
        clearing = true;
        clearingUntil = System.currentTimeMillis() + 6000;
        hideOverlay();
        performGlobalAction(GLOBAL_ACTION_RECENTS);
        handler.postDelayed(() -> runClearAttempts(0), CLEAR_TOKEN, 950);
    }
    void runClearAttempts(int attempt) {
        if (!clearing) { clearing = true; clearingUntil = System.currentTimeMillis() + 6000; }
        boolean clicked = false;
        try { clicked = tryClickClear(); } catch (Exception ignored) {}
        if (clicked || attempt >= 2) {
            // Exactly one HOME, then stop. No further clicks, no retries.
            handler.removeCallbacksAndMessages(CLEAR_TOKEN);
            hideOverlay();
            handler.postDelayed(() -> {
                performGlobalAction(GLOBAL_ACTION_HOME);
                clearing = false;
                clearingUntil = System.currentTimeMillis() + 2500; // shade intercept stays quiet
            }, CLEAR_TOKEN, 650);
        } else {
            handler.postDelayed(() -> runClearAttempts(attempt + 1), CLEAR_TOKEN, 750);
        }
    }

    boolean tryClickClear() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        // Only inside Recents (systemui / launcher), never click a random
        // "Clear" inside another app (v10 matched generic "Clear" anywhere).
        CharSequence rootPkg = root.getPackageName();
        String rp = rootPkg == null ? "" : rootPkg.toString();
        if (!(rp.contains("systemui") || rp.contains("launcher") || rp.equals(getPackageName()))) return false;
        String[] texts = {"Clear all", "CLEAR ALL", "Clear All", "Close all", "সব মুছুন", "সব বন্ধ করুন"};
        for (String t : texts) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(t);
            if (nodes == null) continue;
            for (AccessibilityNodeInfo n : nodes) {
                CharSequence txt = n.getText();
                if (txt == null || !n.isVisibleToUser()) continue;
                String s = txt.toString().trim().toLowerCase(Locale.ENGLISH);
                if (!(s.equals("clear all") || s.equals("close all")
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
