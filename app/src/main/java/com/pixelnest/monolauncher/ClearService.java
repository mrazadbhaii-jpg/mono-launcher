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
    long lastLockCheckAt = 0;
    Runnable volHold; int volHoldDir = 0; int volHoldTick = 0;
    void stopVolHold(){ if(volHold!=null) handler.removeCallbacks(volHold); volHold=null; volHoldDir=0; volHoldTick=0; }
    void startVolHold(int dir){
        stopVolHold(); volHoldDir=dir; volHoldTick=0;
        volHold=new Runnable(){ public void run(){
            if(OverlayService.instance==null || volHoldDir==0) return;
            volHoldTick++;
            // hold: starts gentle then clearly fast (user-friendly ramp)
            int step = volHoldTick==1?2 : volHoldTick==2?3 : volHoldTick<=4?5 : volHoldTick<=7?8 : 12;
            OverlayService.instance.adjustVolume(volHoldDir, step);
            long delay = volHoldTick<=2?110 : volHoldTick<=4?85 : 65;
            handler.postDelayed(this, delay);
        }};
        handler.postDelayed(volHold, 260); // light click (<260ms) = exactly 1%; hold then rises clearly fast
    }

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
                    int dir = code == KeyEvent.KEYCODE_VOLUME_UP ? 1
                            : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        // light click = exactly 1%; own timer handles hold
                        // (system repeat timing varied by phone -> felt broken)
                        lastVolKeyAt = System.currentTimeMillis();
                        OverlayService.instance.adjustVolume(dir, 1);
                        if (dir != 0) startVolHold(dir);
                    } else if (event.getAction() == KeyEvent.ACTION_UP) {
                        stopVolHold();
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
        stopVolHold(); handler.removeCallbacksAndMessages(null);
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
                long nowL = System.currentTimeMillis();
                boolean keyguardEvt = p0.contains("systemui") && (c0.contains("keyguard") || c0.contains("lockscreen") || c0.contains("notification shade") || c0.contains("statusbar"));
                if (pr.getBoolean("overlayEnabled", false) && pr.getBoolean("overlayLock", true)
                        && keyguardEvt && nowL - lastLockCheckAt > 700) {
                    lastLockCheckAt = nowL;
                    if (OverlayService.instance != null) OverlayService.instance.maybeShowLock();
                    else OverlayService.start(this);
                }
            } catch (Exception ignored) {}
        } catch (Exception ignored) {}
    }
}
