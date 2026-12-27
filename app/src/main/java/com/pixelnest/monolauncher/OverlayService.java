package com.pixelnest.monolauncher;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Mono overlay surfaces — the same route Play Store control-center / lock-screen
 * apps use: SYSTEM_ALERT_WINDOW overlay + accessibility. Android never lets a
 * launcher replace the system shade, lock screen or volume UI itself, so Mono
 * draws its own Nothing-style shutter, volume panel and lock screen on top.
 */
public class OverlayService extends Service {
    public static OverlayService instance;
    WindowManager wm;
    SharedPreferences prefs;
    Handler handler = new Handler(Looper.getMainLooper());
    View edgeHandle, shutterView, volumeView, lockView, islandView;
    boolean islandExpanded = false;
    TextView islandMain, islandSub;
    TextView lockDate, lockBattery, volPct, lockAmpm;
    DotClockView lockClock;
    VolumeBar volBar;
    int volStream = AudioManager.STREAM_MUSIC;
    boolean torchOn = false;
    BroadcastReceiver screenReceiver;
    Runnable lockTick;
    long volumeShownAt = 0;
    // Single reusable hide runnable: identity never changes, so
    // removeCallbacks always cancels the pending hide (v10 created a new
    // method-reference runnable each time and the volume-change broadcast
    // could re-show the panel after it hid -> panel looked stuck).
    final Runnable hideVolumeLater = this::hideVolume;
    final Runnable watchdog = new Runnable() {
        public void run() {
            try {
                if (!pref("overlayEnabled", false)) { hideAllViews(); stopSelf(); return; }
                if (!pref("overlayVolume", true)) hideVolume();
                else if (volumeView != null && System.currentTimeMillis() - volumeShownAt > 4000) hideVolume();
                if (!pref("overlayShutter", true)) { removeView(edgeHandle); edgeHandle = null; hideShutter(); }
                else if (edgeHandle == null && shutterView == null) refreshEdgeHandle();
                if (!pref("overlayLock", true)) hideLock();
                if (!pref("overlayIsland", true)) hideIsland();
                else if (islandActivities().isEmpty()) { if (!islandExpanded) hideIsland(); }
                else if (islandView == null) showIsland();
                else if (!islandExpanded) updateIslandText();
            } catch (Exception ignored) {}
            handler.postDelayed(this, 2000);
        }
    };

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    boolean pref(String k, boolean def) { return prefs.getBoolean(k, def); }
    int accent() {
        int a = prefs.getInt("accent", 0);
        return a != 0 ? a : Color.rgb(255, 45, 32);
    }
    Context themed() { return new ContextThemeWrapper(this, android.R.style.Theme_Material_NoActionBar); }
    GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }
    TextView tv(Context c, String s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return t;
    }
    WindowManager.LayoutParams overlayParams(int w, int h, int gravity) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = gravity;
        return lp;
    }

    public static void start(Context c) {
        if (!Settings.canDrawOverlays(c)) return;
        try {
            Intent i = new Intent(c, OverlayService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) {}
    }
    public static void stop(Context c) {
        // Remove every overlay view immediately first, then stop the service.
        // stopService alone can lag if the service is mid-restart, which left
        // the old volume panel floating after toggle OFF (v10 bug).
        try { if (instance != null) instance.hideAllViews(); } catch (Exception ignored) {}
        try { c.stopService(new Intent(c, OverlayService.class)); } catch (Exception ignored) {}
    }
    void hideAllViews() {
        handler.removeCallbacks(hideVolumeLater);
        removeView(edgeHandle); edgeHandle = null;
        hideShutter(); hideVolume(); hideLock(); hideIsland();
    }
    // Enforce current toggle prefs right now (called directly, no intent,
    // so background startService restrictions cannot swallow it).
    public void applyPrefs() {
        prefs = getSharedPreferences("mono", MODE_PRIVATE);
        if (!pref("overlayEnabled", false)) { hideAllViews(); stopSelf(); return; }
        if (!pref("overlayVolume", true)) hideVolume();
        if (!pref("overlayLock", true)) hideLock();
        if (!pref("overlayShutter", true)) { removeView(edgeHandle); edgeHandle = null; hideShutter(); }
        else refreshEdgeHandle();
        if (!pref("overlayIsland", true) || islandActivities().isEmpty()) hideIsland(); else showIsland();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences("mono", MODE_PRIVATE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForegroundNotification();
        try { registerReceivers(); } catch (Exception ignored) {}
        try { refreshEdgeHandle(); } catch (Exception ignored) {}
        if (pref("overlayEnabled", false) && pref("overlayIsland", true) && !islandActivities().isEmpty()) showIsland();
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, 2000);
    }

    void startForegroundNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm != null) {
                NotificationChannel ch = new NotificationChannel("mono_overlay", "Mono Overlay", NotificationManager.IMPORTANCE_MIN);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, "mono_overlay") : new Notification.Builder(this);
            Notification n = b.setContentTitle("Mono Launcher")
                    .setContentText("Shutter · Volume · Lock screen overlay ON")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setOngoing(true).build();
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(42, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                } else {
                    startForeground(42, n);
                }
            } catch (Exception e) {
                try { startForeground(42, n); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    void registerReceivers() {
        screenReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_ON.equals(a) || Intent.ACTION_SCREEN_OFF.equals(a)) {
                    handler.postDelayed(() -> maybeShowLock(), 250);
                    handler.postDelayed(() -> maybeShowLock(), 900);
                    handler.postDelayed(() -> maybeShowLock(), 1800);
                } else if (Intent.ACTION_USER_PRESENT.equals(a)) {
                    hideLock();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(screenReceiver, f);

        // v11: NO volume-change broadcast receiver. It re-showed the panel
        // after the hide timer fired (delayed broadcasts), so the old panel
        // appeared stuck on top forever. Only the accessibility volume-key
        // intercept and explicit Preview show the Mono volume panel now.
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        prefs = getSharedPreferences("mono", MODE_PRIVATE);
        String action = intent == null ? null : intent.getAction();
        if (!pref("overlayEnabled", false) && !"SHOW_SHUTTER".equals(action)) {
            hideAllViews(); stopSelf(); return START_NOT_STICKY;
        }
        if ("SHOW_SHUTTER".equals(action)) showShutter();
        else if ("SHOW_VOLUME".equals(action)) showVolumePanel(currentStream());
        else if ("REFRESH".equals(action)) applyPrefs();
        else applyPrefs();
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(watchdog);
        handler.removeCallbacks(hideVolumeLater);
        if (lockTick != null) handler.removeCallbacks(lockTick);
        hideAllViews();
        try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
        instance = null;
        super.onDestroy();
    }

    void removeView(View v) {
        if (v == null) return;
        try { v.setVisibility(View.GONE); } catch (Exception ignored) {}
        try { wm.removeViewImmediate(v); return; } catch (Exception ignored) {}
        try { wm.removeView(v); } catch (Exception ignored) {}
    }

    // ---------- Top edge handle: swipe down anywhere -> Mono shutter ----------
    void refreshEdgeHandle() {
        removeView(edgeHandle); edgeHandle = null;
        if (!pref("overlayEnabled", false) || !pref("overlayShutter", true)) return;
        if (!Settings.canDrawOverlays(this)) return;
        TextView handle = tv(themed(), "━ ● ━", 9, Color.argb(200,255,45,32), true);
        handle.setGravity(Gravity.CENTER);
        handle.setBackgroundColor(Color.TRANSPARENT);
        final float[] startY = {-1};
        final boolean[] fired = {false};
        handle.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { startY[0] = e.getRawY(); fired[0] = false; return true; }
            if (e.getAction() == MotionEvent.ACTION_MOVE && !fired[0] && startY[0] >= 0
                    && e.getRawY() - startY[0] > dp(6)) {
                fired[0] = true; showShutter(); return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP && !fired[0]) {
                // Tap fallback: if the system shade captured the swipe start,
                // tapping the red dot strip still opens the Mono shutter.
                showShutter(); return true;
            }
            return true; // consume
        });
        // v11 root cause of "shutter does not come down": an overlay window
        // at y=0 sits UNDER the status bar — Android gives status-bar
        // touches to the system shade, never to the overlay, so the swipe
        // never reached Mono. Place the strip just BELOW the status bar
        // (statusBarHeight offset) where overlay touches actually land;
        // swipe down from there, or tap the red dot, opens the shutter.
        int statusBarH = dp(24);
        try {
            int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) statusBarH = getResources().getDimensionPixelSize(resId);
        } catch (Exception ignored) {}
        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT, dp(46), Gravity.TOP | Gravity.START);
        lp.x = 0; lp.y = statusBarH;
        try { wm.addView(handle, lp); edgeHandle = handle; } catch (Exception ignored) {}
    }

    // ---------- Shutter / control panel overlay ----------
    public void showShutter() {
        if (shutterView != null || !Settings.canDrawOverlays(this)) return;
        if (!pref("overlayEnabled", false)) return;
        Context c = themed();
        LinearLayout dim = new LinearLayout(c);
        dim.setOrientation(LinearLayout.VERTICAL);
        dim.setBackgroundColor(Color.argb(150, 0, 0, 0));
        dim.setOnClickListener(v -> hideShutter());

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(34), dp(20), dp(22));
        panel.setBackground(box(Color.rgb(10, 10, 10), Color.rgb(42, 42, 42), 30));
        panel.setOnClickListener(v -> {}); // taps inside panel do not close
        final float[] py = {-1};
        panel.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) py[0] = e.getRawY();
            else if (e.getAction() == MotionEvent.ACTION_MOVE && py[0] >= 0 && py[0] - e.getRawY() > dp(90)) {
                hideShutter(); return true;
            }
            return false;
        });

        LinearLayout head = new LinearLayout(c); head.setGravity(Gravity.CENTER_VERTICAL);
        DotClockView clock = new DotClockView(c);
        clock.setTime(new SimpleDateFormat("h:mm", Locale.ENGLISH).format(new Date()));
        head.addView(clock, new LinearLayout.LayoutParams(dp(190), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView ampm = tv(c, new SimpleDateFormat("a", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH), 13, accent(), true);
        ampm.setLetterSpacing(0.3f);
        LinearLayout.LayoutParams aplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aplp.setMargins(dp(10), 0, 0, 0); ampm.setLayoutParams(aplp);
        head.addView(ampm);
        View dot = new View(c);
        dot.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(9), dp(9));
        dlp.setMargins(dp(8), 0, 0, 0); dot.setLayoutParams(dlp);
        head.addView(dot);
        head.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        TextView close = tv(c, "✕", 20, Color.rgb(180, 180, 180), true);
        close.setPadding(dp(14), dp(8), dp(6), dp(8));
        close.setOnClickListener(v -> hideShutter());
        head.addView(close);
        panel.addView(head);
        TextView date = tv(c, new SimpleDateFormat("EEE  dd MMM yyyy", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH)
                + "   ·   " + batteryText(), 11, Color.rgb(165, 165, 165), true);
        date.setLetterSpacing(0.2f);
        panel.addView(date);

        ScrollView sv = new ScrollView(c);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        panel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        GridLayout g = new GridLayout(c); g.setColumnCount(3);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = dp(16); g.setLayoutParams(gp);
        g.addView(tile(c, "Wi-Fi", wifiOn(), v -> openSettings(Settings.Panel.ACTION_WIFI)));
        g.addView(tile(c, "Mobile Data", false, v -> openSettings(Settings.ACTION_DATA_ROAMING_SETTINGS)));
        g.addView(tile(c, "Bluetooth", bluetoothOn(), v -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)));
        g.addView(tile(c, "Torch", torchOn, v -> { toggleTorch(); hideShutter(); showShutter(); }));
        g.addView(tile(c, "Airplane", airplaneOn(), v -> openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS)));
        g.addView(tile(c, "Location", locationOn(), v -> openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        g.addView(tile(c, "Do Not Disturb", dndOn(), v -> openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)));
        g.addView(tile(c, "Lock Screen", false, v -> openSettings(Settings.ACTION_SECURITY_SETTINGS)));
        g.addView(tile(c, "Hotspot", hotspotOn(), v -> openSettings("android.settings.TETHER_SETTINGS")));
        body.addView(g);

        final TextView brightTitle = sliderTitle(c, "BRIGHTNESS");
        body.addView(brightTitle);
        SeekBar bright = new SeekBar(c); bright.setMax(255);
        try { bright.setProgress(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128)); } catch (Exception ignored) {}
        brightTitle.setText("BRIGHTNESS  " + Math.round(bright.getProgress() * 100f / 255f) + "%"
                + (Settings.System.canWrite(this) ? "" : "  ·  tap slider = allow"));
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean user) {
                brightTitle.setText("BRIGHTNESS  " + Math.round(prog * 100f / 255f) + "%");
                if (!user) return;
                if (Settings.System.canWrite(OverlayService.this)) {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(10, prog));
                } else if (shutterView != null) {
                    // No write permission yet: still change this window's brightness
                    // live so the slider visibly works, permission makes it system-wide.
                    try {
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) shutterView.getLayoutParams();
                        lp.screenBrightness = Math.max(0.05f, prog / 255f);
                        wm.updateViewLayout(shutterView, lp);
                    } catch (Exception ignored) {}
                }
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {
                if (!Settings.System.canWrite(OverlayService.this)) {
                    Toast.makeText(OverlayService.this, "System brightness-এর জন্য একবার Allow করুন: Customize → Overlay setup → Brightness", Toast.LENGTH_LONG).show();
                }
            }
        });
        body.addView(bright);

        body.addView(sliderTitle(c, "MEDIA VOLUME"));
        body.addView(volumeSeek(c, AudioManager.STREAM_MUSIC));
        body.addView(sliderTitle(c, "RING VOLUME"));
        body.addView(volumeSeek(c, AudioManager.STREAM_RING));

        TextView hint = tv(c, "Swipe up to close  ·  MONO ●", 10, Color.rgb(120, 120, 120), false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(14); hint.setLayoutParams(hp);
        body.addView(hint);

        dim.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dim.addView(new View(c), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.START);
        try { wm.addView(dim, lp); shutterView = dim; } catch (Exception ignored) {}
    }
    TextView sliderTitle(Context c, String s) {
        TextView t = tv(c, s, 11, Color.rgb(165, 165, 165), true);
        t.setLetterSpacing(0.2f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(16); p.bottomMargin = dp(4); t.setLayoutParams(p);
        return t;
    }
    SeekBar volumeSeek(Context c, int stream) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        SeekBar sb = new SeekBar(c);
        if (am != null) { sb.setMax(am.getStreamMaxVolume(stream)); sb.setProgress(am.getStreamVolume(stream)); }
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean user) {
                if (user && am != null) am.setStreamVolume(stream, prog, 0);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        return sb;
    }
    View tile(Context c, String label, boolean on, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(6), dp(16), dp(6), dp(16));
        t.setBackground(box(on ? Color.WHITE : Color.rgb(24, 24, 24), on ? Color.WHITE : Color.rgb(48, 48, 48), 22));
        View dot = new View(c);
        dot.setBackground(box(on ? accent() : Color.rgb(90, 90, 90), 0, 6));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dlp.bottomMargin = dp(8); dot.setLayoutParams(dlp);
        t.addView(dot);
        TextView labelTv = tv(c, label, 12, on ? Color.BLACK : Color.WHITE, true);
        labelTv.setGravity(Gravity.CENTER);
        t.addView(labelTv);
        t.setOnClickListener(l);
        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = 0; gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        gp.setMargins(dp(5), dp(5), dp(5), dp(5));
        t.setLayoutParams(gp);
        return t;
    }
    void hideShutter() { removeView(shutterView); shutterView = null; }

    boolean wifiOn() {
        try {
            android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            return w != null && w.isWifiEnabled();
        } catch (Exception e) { return false; }
    }
    boolean bluetoothOn() {
        try {
            android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            return a != null && a.isEnabled();
        } catch (Exception e) { return false; }
    }
    boolean airplaneOn() {
        try { return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1; }
        catch (Exception e) { return false; }
    }
    boolean locationOn() {
        try { return Settings.Secure.getInt(getContentResolver(), Settings.Secure.LOCATION_MODE, 0) != 0; }
        catch (Exception e) { return false; }
    }
    boolean dndOn() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            return nm != null && nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
        } catch (Exception e) { return false; }
    }
    void toggleTorch() {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            String[] ids = cm.getCameraIdList(); if (ids == null || ids.length == 0) return; String id = ids[0];
            torchOn = !torchOn;
            cm.setTorchMode(id, torchOn);
        } catch (Exception ignored) {}
    }
    void openSettings(String action) { openSettings(action, false); }
    void openSettings(String action, boolean withPackage) {
        hideShutter();
        try {
            Intent i = withPackage ? new Intent(action, Uri.parse("package:" + getPackageName())) : new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) {}
        }
    }
    String batteryText() {
        int pct = -1;
        try {
            android.os.BatteryManager bm = (android.os.BatteryManager) getSystemService(BATTERY_SERVICE);
            if (bm != null) { int cap = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY); if (cap>=0&&cap<=100) pct=cap; }
        } catch (Exception ignored) {}
        boolean charging=false;
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                if (pct<0) { int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1); int scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
                    if(level>=0&&scale>0)pct=Math.max(0,Math.min(100,Math.round(level*100f/scale))); }
                int status=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
                charging=status==BatteryManager.BATTERY_STATUS_CHARGING||status==BatteryManager.BATTERY_STATUS_FULL;
            }
        } catch (Exception ignored) {}
        return pct<0?"":(charging?"⚡ ":"")+pct+"%";
    }

    // ---------- Volume panel overlay ----------
    int currentStream() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        return (am != null && am.isMusicActive()) ? AudioManager.STREAM_MUSIC : AudioManager.STREAM_RING;
    }
    public void adjustVolume(int direction) {
        // direction: +1 up, -1 down, 0 mute toggle. Called from accessibility key filter,
        // so the system volume UI never appears — only Mono's panel.
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        volStream = currentStream();
        if (direction == 0) {
            am.adjustStreamVolume(volStream, AudioManager.ADJUST_TOGGLE_MUTE, 0);
        } else {
            am.adjustStreamVolume(volStream,
                    direction > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        }
        showVolumePanel(volStream);
    }
    public void showVolumePanel(int stream) {
        if (!Settings.canDrawOverlays(this)) return;
        if (!pref("overlayEnabled", false) || !pref("overlayVolume", true)) { hideVolume(); return; }
        volStream = stream;
        volumeShownAt = System.currentTimeMillis();
        if (volumeView != null) { updateVolumePanel(); scheduleHideVolume(); return; }
        Context c = themed();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL); card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(6), dp(9), dp(6), dp(9));
        card.setBackground(box(Color.rgb(8, 8, 8), Color.rgb(64, 64, 64), 26));

        TextView closeVol = tv(c, "✕", 11, Color.rgb(170, 170, 170), true);
        closeVol.setGravity(Gravity.CENTER); closeVol.setPadding(dp(10), dp(1), dp(10), dp(1));
        closeVol.setOnClickListener(v -> hideVolume()); // manual escape if it ever sticks
        card.addView(closeVol);
        TextView plus = tv(c, "+", 17, Color.WHITE, true);
        plus.setGravity(Gravity.CENTER); plus.setPadding(dp(10), dp(2), dp(10), dp(2));
        plus.setOnClickListener(v -> adjustVolume(1));
        card.addView(plus);

        volBar = new VolumeBar(c);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(24), dp(118));
        blp.topMargin = dp(5); blp.bottomMargin = dp(5);
        volBar.setLayoutParams(blp);
        card.addView(volBar);

        volPct = tv(c, "0%", 11, Color.WHITE, true);
        volPct.setGravity(Gravity.CENTER);
        card.addView(volPct);
        TextView streamName = tv(c, stream == AudioManager.STREAM_MUSIC ? "MEDIA" : "RING", 9, Color.rgb(150, 150, 150), true);
        streamName.setGravity(Gravity.CENTER); streamName.setLetterSpacing(0.2f);
        card.addView(streamName);

        TextView minus = tv(c, "−", 17, Color.WHITE, true);
        minus.setGravity(Gravity.CENTER); minus.setPadding(dp(10), dp(2), dp(10), dp(2));
        minus.setOnClickListener(v -> adjustVolume(-1));
        card.addView(minus);

        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        lp.x = dp(8);
        try { wm.addView(card, lp); volumeView = card; } catch (Exception ignored) { return; }
        updateVolumePanel();
        scheduleHideVolume();
    }
    void updateVolumePanel() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        int max = Math.max(1, am.getStreamMaxVolume(volStream));
        int cur = am.getStreamVolume(volStream);
        if (volPct != null) volPct.setText(Math.round(cur * 100f / max) + "%");
        if (volBar != null) { volBar.fraction = cur / (float) max; volBar.invalidate(); }
    }
    void scheduleHideVolume() {
        volumeShownAt = System.currentTimeMillis();
        handler.removeCallbacks(hideVolumeLater);
        handler.postDelayed(hideVolumeLater, 2200);
    }
    void hideVolume() {
        handler.removeCallbacks(hideVolumeLater);
        removeView(volumeView); volumeView = null; volBar = null; volPct = null; volumeShownAt = 0;
    }

    class VolumeBar extends View {
        float fraction = 0f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        VolumeBar(Context c) { super(c); }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float trackW = dp(7), x = (w - trackW) / 2f;
            p.setColor(Color.rgb(48, 48, 48));
            canvas.drawRoundRect(x, 0, x + trackW, h, trackW / 2, trackW / 2, p);
            float fillH = h * Math.max(0f, Math.min(1f, fraction));
            p.setColor(Color.WHITE);
            canvas.drawRoundRect(x, h - fillH, x + trackW, h, trackW / 2, trackW / 2, p);
            p.setColor(accent());
            canvas.drawCircle(w / 2f, h - fillH, dp(6), p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                float frac = 1f - Math.max(0f, Math.min(1f, e.getY() / Math.max(1, getHeight())));
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    int max = am.getStreamMaxVolume(volStream);
                    am.setStreamVolume(volStream, Math.round(frac * max), 0);
                }
                updateVolumePanel(); scheduleHideVolume();
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    // ---------- Lock screen overlay ----------
    void maybeShowLock() {
        if (!pref("overlayEnabled", false) || !pref("overlayLock", true)) return;
        if (!Settings.canDrawOverlays(this)) return;
        try {
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) showLock();
        } catch (Exception ignored) {}
    }
    public void showLock() {
        if (lockView != null || !Settings.canDrawOverlays(this)) return;
        Context c = themed();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(28), dp(90), dp(28), dp(40));
        root.setBackgroundColor(Color.BLACK);

        TextView brand = tv(c, "MONO", 13, Color.rgb(165, 165, 165), true);
        brand.setLetterSpacing(0.4f); brand.setGravity(Gravity.CENTER);
        root.addView(brand);
        View dot = new View(c);
        dot.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.topMargin = dp(12); dlp.gravity = Gravity.CENTER_HORIZONTAL;
        dot.setLayoutParams(dlp);
        root.addView(dot);

        lockClock = new DotClockView(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(36); lockClock.setLayoutParams(clp);
        root.addView(lockClock);
        lockAmpm = tv(c, "", 14, accent(), true);
        lockAmpm.setLetterSpacing(0.35f); lockAmpm.setGravity(Gravity.CENTER);
        root.addView(lockAmpm);

        lockDate = tv(c, "", 13, Color.rgb(180, 180, 180), true);
        lockDate.setLetterSpacing(0.25f); lockDate.setGravity(Gravity.CENTER);
        root.addView(lockDate);
        lockBattery = tv(c, batteryText(), 12, Color.rgb(140, 140, 140), false);
        lockBattery.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10); lockBattery.setLayoutParams(blp);
        root.addView(lockBattery);

        root.addView(new View(c), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView unlock = tv(c, "↑  Swipe up to unlock", 15, Color.WHITE, true);
        unlock.setGravity(Gravity.CENTER);
        unlock.setPadding(dp(24), dp(16), dp(24), dp(16));
        unlock.setBackground(box(Color.rgb(22, 22, 22), Color.rgb(52, 52, 52), 30));
        unlock.setOnClickListener(v -> hideLock()); // reveals system PIN/fingerprint — never bypasses it
        root.addView(unlock);

        final float[] sy = {-1};
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) sy[0] = e.getRawY();
            else if (e.getAction() == MotionEvent.ACTION_MOVE && sy[0] >= 0 && sy[0] - e.getRawY() > dp(90)) {
                hideLock(); return true;
            }
            return false;
        });

        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.START);
        lp.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        try { wm.addView(root, lp); lockView = root; } catch (Exception ignored) { return; }
        updateLockClock();
        if (lockTick != null) handler.removeCallbacks(lockTick);
        lockTick = new Runnable() {
            public void run() {
                if (lockView == null) return;
                updateLockClock();
                handler.postDelayed(this, 1000);
            }
        };
        handler.postDelayed(lockTick, 1000);
    }
    void updateLockClock() {
        if (lockClock != null) lockClock.setTime(new SimpleDateFormat("h:mm", Locale.ENGLISH).format(new Date()));
        if (lockAmpm != null) lockAmpm.setText(new SimpleDateFormat("a", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH) + "  ●");
        if (lockDate != null) lockDate.setText(new SimpleDateFormat("EEE  dd MMM yyyy", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH));
        if (lockBattery != null) lockBattery.setText(batteryText());
    }
    void hideLock() {
        if (lockTick != null) handler.removeCallbacks(lockTick);
        removeView(lockView); lockView = null; lockClock = null; lockAmpm = null; lockDate = null; lockBattery = null;
    }

    // ---------- Dynamic Island pill (v12: top edge, activity only, no date) ----------
    long lastIslandRefresh = 0;
    public void refreshIsland() {
        if (Looper.myLooper() != Looper.getMainLooper()) { handler.post(this::refreshIsland); return; }
        long now = System.currentTimeMillis();
        if (now - lastIslandRefresh < 250 && islandView != null) return;
        lastIslandRefresh = now;
        try {
            boolean wasExpanded = islandExpanded;
            hideIsland();
            islandExpanded = wasExpanded;
            if (!islandActivities().isEmpty() || wasExpanded) showIsland();
        } catch (Exception ignored) { hideIsland(); }
    }
    void hideIsland() { removeView(islandView); islandView = null; islandExpanded = false; islandMain = null; islandSub = null; }

    boolean hotspotOn() {
        try {
            android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (w == null) return false;
            java.lang.reflect.Method mm = w.getClass().getDeclaredMethod("isWifiApEnabled");
            mm.setAccessible(true);
            Object r = mm.invoke(w);
            return r instanceof Boolean && (Boolean) r;
        } catch (Exception e) { return false; }
    }
    boolean chargingOn() {
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i == null) return false;
            int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            return st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        } catch (Exception e) { return false; }
    }
    boolean mobileDataOn() {
        try { return Settings.Global.getInt(getContentResolver(), "mobile_data", 0) == 1; }
        catch (Exception e) { return false; }
    }
    // Only important live activities. Empty list = island stays hidden/closed.
    java.util.List<String> islandActivities() {
        java.util.List<String> a = new java.util.ArrayList<>();
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && (am.getMode() == AudioManager.MODE_IN_CALL
                    || am.getMode() == AudioManager.MODE_IN_COMMUNICATION)) a.add("CALL");
            if (hotspotOn()) a.add("HOTSPOT");
            if (torchOn) a.add("TORCH");
            if (chargingOn()) a.add("CHARGING " + batteryText());
            if (am != null && am.isMusicActive()) a.add("MUSIC");
            String nt = prefs.getString("islandNotifTitle", "");
            long nat = prefs.getLong("islandNotifAt", 0);
            if (nt != null && !nt.isEmpty() && System.currentTimeMillis() - nat < 5 * 60 * 1000) a.add("NOTIFICATION");
            if (airplaneOn()) a.add("AIRPLANE");
            if (dndOn()) a.add("DND");
            if (wifiOn()) a.add("WI-FI");
            if (mobileDataOn()) a.add("DATA");
            if (bluetoothOn()) a.add("BLUETOOTH");
        } catch (Exception ignored) {}
        return a;
    }
    String islandSummary() {
        java.util.List<String> a = islandActivities();
        if (a.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("● ");
        for (int i = 0; i < Math.min(3, a.size()); i++) {
            if (i > 0) sb.append("  ·  ");
            sb.append(a.get(i));
        }
        if (a.size() > 3) sb.append("  +").append(a.size() - 3);
        return sb.toString();
    }
    void updateIslandText() {
        try {
            if (islandMain != null && !islandExpanded) {
                String s = islandSummary();
                if (s.isEmpty()) { hideIsland(); return; }
                islandMain.setText(s);
            }
        } catch (Exception ignored) {}
    }
    void mediaKey(int code) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
            }
        } catch (Exception ignored) {}
    }
    public void showIsland() {
        try {
        if (islandView != null || !Settings.canDrawOverlays(this)) return;
        if (!pref("overlayEnabled", false) || !pref("overlayIsland", true)) return;
        if (islandActivities().isEmpty() && !islandExpanded) return; // closed when nothing important
        Context c = themed();
        int size = Math.max(0, Math.min(2, prefs.getInt("islandSize", 1)));
        float textSize = size == 0 ? 11f : size == 2 ? 15f : 13f;
        int padX = size == 0 ? 13 : size == 2 ? 24 : 18;
        int padY = size == 0 ? 6 : size == 2 ? 12 : 8;
        LinearLayout pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setBackground(box(Color.BLACK, Color.rgb(70,70,70), 30));
        if (!islandExpanded) {
            pill.setPadding(dp(padX), dp(padY), dp(padX), dp(padY));
            islandMain = tv(c, islandSummary(), textSize, Color.WHITE, true);
            islandMain.setGravity(Gravity.CENTER); islandMain.setLetterSpacing(0.1f);
            islandMain.setSingleLine(true);
            islandMain.setEllipsize(android.text.TextUtils.TruncateAt.END);
            islandMain.setMaxWidth(dp(320));
            pill.addView(islandMain);
        } else {
            pill.setPadding(dp(20), dp(14), dp(20), dp(14));
            TextView t = tv(c, islandSummary().isEmpty() ? "● MONO" : islandSummary(), 17, Color.WHITE, true);
            t.setGravity(Gravity.CENTER); t.setLetterSpacing(0.12f); pill.addView(t);
            java.util.List<String> acts = islandActivities();
            if (!acts.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (String x : acts) { if (sb.length() > 0) sb.append("  ·  "); sb.append(x); }
                TextView d = tv(c, sb.toString(), 11, Color.rgb(180,180,180), true);
                d.setGravity(Gravity.CENTER); d.setLetterSpacing(0.1f);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
                dl.topMargin = dp(6); d.setLayoutParams(dl); pill.addView(d);
            }
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && am.isMusicActive()) {
                LinearLayout music = new LinearLayout(c); music.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mp.topMargin = dp(10); music.setLayoutParams(mp);
                String[][] btns = {{"⏮", String.valueOf(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)},
                                   {"▶⏸", String.valueOf(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)},
                                   {"⏭", String.valueOf(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)}};
                for (String[] b : btns) {
                    TextView bt = tv(c, b[0], 18, Color.WHITE, true);
                    bt.setGravity(Gravity.CENTER); bt.setPadding(dp(18), dp(8), dp(18), dp(8));
                    bt.setBackground(box(Color.rgb(24,24,24), Color.rgb(52,52,52), 20));
                    final int code = Integer.parseInt(b[1]);
                    bt.setOnClickListener(v -> mediaKey(code));
                    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bp.setMargins(dp(5), 0, dp(5), 0); bt.setLayoutParams(bp);
                    music.addView(bt);
                }
                pill.addView(music);
            }
            String nt = prefs.getString("islandNotifTitle", "");
            String nx = prefs.getString("islandNotifText", "");
            long nat = prefs.getLong("islandNotifAt", 0);
            if (nt != null && !nt.isEmpty() && System.currentTimeMillis() - nat < 5 * 60 * 1000) {
                TextView notif = tv(c, "🔔 " + nt + (nx == null || nx.isEmpty() ? "" : " — " + nx), 12, Color.WHITE, false);
                notif.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams np2 = new LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
                np2.topMargin = dp(10); notif.setLayoutParams(np2);
                pill.addView(notif);
            }
            TextView close = tv(c, "✕ close", 12, Color.rgb(170,170,170), true);
            close.setGravity(Gravity.CENTER); close.setPadding(dp(16), dp(8), dp(16), dp(2));
            close.setOnClickListener(v -> { islandExpanded = false; refreshIsland(); });
            pill.addView(close);
            handler.postDelayed(() -> { if (islandExpanded) { islandExpanded = false; refreshIsland(); } }, 7000);
        }
        final float[] sy = {-1};
        pill.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { sy[0] = e.getRawY(); return true; }
            if (e.getAction() == MotionEvent.ACTION_MOVE && sy[0] >= 0 && e.getRawY() - sy[0] > dp(24)) {
                sy[0] = -1; showShutter(); return true; // swipe down on island = shutter
            }
            if (e.getAction() == MotionEvent.ACTION_UP && sy[0] >= 0) {
                islandExpanded = !islandExpanded; refreshIsland(); return true;
            }
            if (e.getAction() == MotionEvent.ACTION_CANCEL) sy[0] = -1;
            return true;
        });
        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        // v12: very top of display by default (y=2dp), user-adjustable in Customize
        lp.y = dp(Math.max(0, Math.min(90, prefs.getInt("islandY", 2))));
        lp.x = dp(Math.max(-120, Math.min(120, prefs.getInt("islandX", 0))));
        try { wm.addView(pill, lp); islandView = pill; } catch (Exception ignored) { islandView = null; }
        } catch (Exception ignored) { islandView = null; }
    }

    class DotClockView extends View {
        String text="12:00"; Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        DotClockView(Context c){super(c);}
        void setTime(String t){if(!t.equals(text)){text=t;requestLayout();invalidate();}}
        String[] pattern(char ch){
            switch(ch){
                case '0': return new String[]{"01110","10001","10011","10101","11001","10001","01110"};
                case '1': return new String[]{"00100","01100","00100","00100","00100","00100","01110"};
                case '2': return new String[]{"01110","10001","00001","00010","00100","01000","11111"};
                case '3': return new String[]{"01110","10001","00001","00110","00001","10001","01110"};
                case '4': return new String[]{"00010","00110","01010","10010","11111","00010","00010"};
                case '5': return new String[]{"11111","10000","11110","00001","00001","10001","01110"};
                case '6': return new String[]{"00110","01000","10000","11110","10001","10001","01110"};
                case '7': return new String[]{"11111","00001","00010","00100","01000","01000","01000"};
                case '8': return new String[]{"01110","10001","10001","01110","10001","10001","01110"};
                case '9': return new String[]{"01110","10001","10001","01111","00001","00010","01100"};
                case ':': return new String[]{"00000","00100","00100","00000","00100","00100","00000"};
                default: return new String[]{"00000","00000","00000","00000","00000","00000","00000"};
            }
        }
        protected void onMeasure(int wSpec,int hSpec){
            int w=MeasureSpec.getSize(wSpec); int cols=text.length()*6-1;
            setMeasuredDimension(w,Math.round(w/Math.max(1,cols)*7));
        }
        protected void onDraw(Canvas c){
            int cols=text.length()*6-1; float spacing=getWidth()/Math.max(1f,cols);
            for(int i=0;i<text.length();i++){String[] pat=pattern(text.charAt(i));
                for(int row=0;row<7;row++)for(int col=0;col<5;col++){
                    boolean lit=pat[row].charAt(col)=='1';
                    p.setColor(lit?(text.charAt(i)==':'?accent():Color.WHITE):Color.rgb(34,34,34));
                    c.drawCircle((i*6+col)*spacing+spacing/2f,row*spacing+spacing/2f,lit?spacing*0.38f:spacing*0.13f,p);
                }}
        }
    }
}
