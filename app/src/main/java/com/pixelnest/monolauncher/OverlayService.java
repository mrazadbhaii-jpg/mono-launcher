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
    View edgeHandle, shutterView, volumeView, lockView, pinView;
    String pinEntry = ""; TextView pinDots;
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
                maybeShowLock();
            } catch (Exception ignored) {}
            handler.postDelayed(this, 700);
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
        hideShutter(); hideVolume(); hideLock(); hidePin();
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
        maybeShowLock();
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
        maybeShowLock();
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, 700);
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
                    .setContentText("Control panel · Volume · Lock overlay ON")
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
                    maybeShowLock();
                    for (long d : new long[]{120, 350, 700, 1200, 2000}) handler.postDelayed(() -> maybeShowLock(), d);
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
        card.setPadding(dp(4), dp(6), dp(4), dp(6));
        card.setBackground(box(Color.rgb(5, 5, 5), Color.rgb(58, 58, 58), 20));

        TextView closeVol = tv(c, "✕", 9, Color.rgb(170, 170, 170), true);
        closeVol.setGravity(Gravity.CENTER); closeVol.setPadding(dp(7), dp(0), dp(7), dp(0));
        closeVol.setOnClickListener(v -> hideVolume()); // manual escape if it ever sticks
        card.addView(closeVol);
        TextView plus = tv(c, "+", 14, Color.WHITE, true);
        plus.setGravity(Gravity.CENTER); plus.setPadding(dp(7), dp(1), dp(7), dp(1));
        plus.setOnClickListener(v -> adjustVolume(1));
        card.addView(plus);

        volBar = new VolumeBar(c);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(16), dp(82));
        blp.topMargin = dp(3); blp.bottomMargin = dp(3);
        volBar.setLayoutParams(blp);
        card.addView(volBar);

        volPct = tv(c, "0%", 10, Color.WHITE, true);
        volPct.setGravity(Gravity.CENTER);
        card.addView(volPct);
        TextView streamName = tv(c, stream == AudioManager.STREAM_MUSIC ? "MEDIA" : "RING", 7, Color.rgb(150, 150, 150), true);
        streamName.setGravity(Gravity.CENTER); streamName.setLetterSpacing(0.2f);
        card.addView(streamName);

        TextView minus = tv(c, "−", 14, Color.WHITE, true);
        minus.setGravity(Gravity.CENTER); minus.setPadding(dp(7), dp(1), dp(7), dp(1));
        minus.setOnClickListener(v -> adjustVolume(-1));
        card.addView(minus);

        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        lp.x = dp(5);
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
            float trackW = dp(4), x = (w - trackW) / 2f;
            p.setColor(Color.rgb(48, 48, 48));
            canvas.drawRoundRect(x, 0, x + trackW, h, trackW / 2, trackW / 2, p);
            float fillH = h * Math.max(0f, Math.min(1f, fraction));
            p.setColor(Color.WHITE);
            canvas.drawRoundRect(x, h - fillH, x + trackW, h, trackW / 2, trackW / 2, p);
            p.setColor(accent());
            canvas.drawCircle(w / 2f, h - fillH, dp(4), p);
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
        try {
            if (!pref("overlayEnabled", false) || !pref("overlayLock", true)) { hideLock(); return; }
            if (!Settings.canDrawOverlays(this)) return;
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            boolean locked = km != null && (km.isKeyguardLocked() || km.isDeviceLocked());
            boolean interactive = pm == null || pm.isInteractive();
            if (locked && interactive && pinView == null) showLock();
            else if (!locked) { hideLock(); hidePin(); }
        } catch (Exception ignored) {}
    }
    public void showLock() {
        if (lockView != null || pinView != null || !Settings.canDrawOverlays(this)) return;
        Context c = themed();
        boolean nothingText = pref("lockNothingText", true);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(72), dp(24), dp(36));
        root.setBackgroundColor(Color.BLACK);

        TextView brand = tv(c, "M O N O", 12, Color.rgb(165, 165, 165), true);
        brand.setLetterSpacing(nothingText ? 0.4f : 0f); if (!nothingText) brand.setText("Mono"); brand.setGravity(Gravity.CENTER);
        root.addView(brand);
        View dot = new View(c);
        dot.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.topMargin = dp(12); dlp.gravity = Gravity.CENTER_HORIZONTAL;
        dot.setLayoutParams(dlp);
        root.addView(dot);

        lockClock = new DotClockView(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(44); clp.leftMargin = dp(6); clp.rightMargin = dp(6); lockClock.setLayoutParams(clp);
        root.addView(lockClock);
        lockAmpm = tv(c, "", 15, accent(), true);
        lockAmpm.setLetterSpacing(nothingText ? 0.35f : 0f); lockAmpm.setGravity(Gravity.CENTER);
        root.addView(lockAmpm);

        lockDate = tv(c, "", 13, Color.rgb(180, 180, 180), true);
        lockDate.setLetterSpacing(nothingText ? 0.25f : 0f); lockDate.setGravity(Gravity.CENTER);
        root.addView(lockDate);
        lockBattery = tv(c, batteryText(), 12, Color.rgb(140, 140, 140), false);
        lockBattery.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10); lockBattery.setLayoutParams(blp);
        root.addView(lockBattery);

        root.addView(new View(c), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView unlock = tv(c, nothingText ? "↑  S W I P E   U P" : "↑  Swipe up to unlock", 15, Color.WHITE, true);
        unlock.setGravity(Gravity.CENTER);
        unlock.setPadding(dp(24), dp(16), dp(24), dp(16));
        unlock.setBackground(box(Color.rgb(22, 22, 22), Color.rgb(52, 52, 52), 30));
        unlock.setOnClickListener(v -> showPinPad()); // Mono PIN first, then system PIN/fingerprint — never bypasses it
        root.addView(unlock);

        final float[] sy = {-1};
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) sy[0] = e.getRawY();
            else if (e.getAction() == MotionEvent.ACTION_MOVE && sy[0] >= 0 && sy[0] - e.getRawY() > dp(90)) {
                showPinPad(); return true;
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

    // ---------- Mono Nothing PIN pad (before system keyguard, no bypass) ----------
    void hidePin() { removeView(pinView); pinView = null; pinEntry = ""; pinDots = null; }
    String pinHash(String pin) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("mono-lock:" + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }
    void updatePinDots() {
        if (pinDots == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(i < pinEntry.length() ? "● " : "○ ");
        pinDots.setText(sb.toString().trim());
    }
    public void showPinPad() {
        String hash = prefs.getString("lockPinHash", "");
        hideLock();
        if (hash == null || hash.isEmpty()) return; // no Mono PIN: system PIN/fingerprint directly
        if (pinView != null || !Settings.canDrawOverlays(this)) return;
        pinEntry = "";
        Context c = themed();
        boolean nothingText = pref("lockNothingText", true);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(36), dp(80), dp(36), dp(36));
        root.setBackgroundColor(Color.BLACK);
        TextView brand = tv(c, nothingText ? "M O N O  ●" : "Mono", 13, Color.rgb(165,165,165), true);
        brand.setLetterSpacing(nothingText ? 0.35f : 0f); brand.setGravity(Gravity.CENTER);
        root.addView(brand);
        TextView title = tv(c, nothingText ? "E N T E R   P I N" : "Enter PIN", 20, Color.WHITE, true);
        title.setLetterSpacing(nothingText ? 0.2f : 0f); title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(36); title.setLayoutParams(tp); root.addView(title);
        pinDots = tv(c, "", 22, accent(), true);
        pinDots.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp2.topMargin = dp(22); dp2.bottomMargin = dp(30); pinDots.setLayoutParams(dp2);
        root.addView(pinDots); updatePinDots();
        String[][] rows = {{"1","2","3"},{"4","5","6"},{"7","8","9"},{"C","0","⌫"}};
        for (String[] row : rows) {
            LinearLayout r = new LinearLayout(c); r.setGravity(Gravity.CENTER);
            for (String k : row) {
                TextView b = tv(c, k, 24, Color.WHITE, true);
                b.setGravity(Gravity.CENTER);
                b.setBackground(box(Color.rgb(18,18,18), Color.rgb(52,52,52), 36));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(72), dp(72));
                bp.setMargins(dp(9), dp(9), dp(9), dp(9)); b.setLayoutParams(bp);
                b.setOnClickListener(v -> {
                    if (k.equals("C")) pinEntry = "";
                    else if (k.equals("⌫")) { if (!pinEntry.isEmpty()) pinEntry = pinEntry.substring(0, pinEntry.length() - 1); }
                    else if (pinEntry.length() < 8) pinEntry += k;
                    updatePinDots();
                    if (pinEntry.length() >= 4 && pinHash(pinEntry).equals(hash)) {
                        hidePin(); // correct Mono PIN -> reveal real system PIN/fingerprint
                    } else if (pinEntry.length() >= 8) {
                        pinEntry = ""; updatePinDots();
                        Toast.makeText(this, "Wrong PIN", Toast.LENGTH_SHORT).show();
                    }
                });
                r.addView(b);
            }
            root.addView(r);
        }
        TextView hint = tv(c, "Mono PIN-er por phone-er asol PIN / fingerprint ashbe", 11, Color.rgb(140,140,140), false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(26); hint.setLayoutParams(hp); root.addView(hint);
        WindowManager.LayoutParams lp = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.START);
        lp.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        try { wm.addView(root, lp); pinView = root; } catch (Exception ignored) { pinView = null; }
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
