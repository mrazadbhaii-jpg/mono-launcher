package com.pixelnest.monolauncher;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;
import java.util.Locale;

public class ClearService extends AccessibilityService {
    public static ClearService instance;
    Handler handler = new Handler(Looper.getMainLooper());

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(android.content.Intent intent) { instance = null; return super.onUnbind(intent); }

    public void clearAll() {
        performGlobalAction(GLOBAL_ACTION_RECENTS);
        long[] delays = {800, 1400, 2200, 3200};
        for (long d : delays) {
            handler.postDelayed(() -> {
                if (tryClickClear()) {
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
                // exact-ish match so we don't tap random "clear" labels inside an app card
                if (!(s.equals("clear all") || s.equals("close all") || s.equals("clear")
                        || s.contains("সব মুছুন") || s.contains("সব বন্ধ"))) continue;
                AccessibilityNodeInfo cur = n;
                for (int i = 0; i < 4 && cur != null; i++) {
                    if (cur.isClickable()) {
                        return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    }
                    cur = cur.getParent();
                }
            }
        }
        return false;
    }
}
