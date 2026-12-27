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

/** v18 overlay: small slightly-curved dot volume (modes, expandable streams) + clock-only lock.
 * Top shutter/control bar permanently removed. */
public class OverlayService extends Service {
    public static OverlayService instance;
    WindowManager wm;
    SharedPreferences prefs;
    Handler handler = new Handler(Looper.getMainLooper());
    View volumeView, lockView;
    TextView volPct, lockAmpm;
    DotClockView lockClock;
    VolumeBar volBar;
    int volStream = AudioManager.STREAM_MUSIC;
    BroadcastReceiver screenReceiver;
    Runnable lockTick;
    long volumeShownAt = 0;
    // Single reusable hide runnable: identity never changes, so
    // removeCallbacks always cancels the pending hide (v10 created a new
    // method-reference runnable each time and the volume-change broadcast
    // could re-show the panel after it hid -> panel looked stuck).
    final Runnable hideVolumeLater = this::hideVolume;
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    float dp(float v) { return v * getResources().getDisplayMetrics().density; }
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
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL)); t.setLetterSpacing(0.12f);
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
        hideVolume(); hideLock();
    }
    // Enforce current toggle prefs right now (called directly, no intent,
    // so background startService restrictions cannot swallow it).
    public void applyPrefs() {
        prefs = getSharedPreferences("mono", MODE_PRIVATE);
        if (!pref("overlayEnabled", false)) { hideAllViews(); stopSelf(); return; }
        if (!pref("overlayVolume", true)) hideVolume();
        if (!pref("overlayLock", true)) hideLock();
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
        maybeShowLock();
        // v14 battery: no 700ms watchdog polling; event-driven only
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
                    .setContentText("Volume · Lock overlay ON")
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
                if (Intent.ACTION_SCREEN_ON.equals(a)) {
                    maybeShowLock();
                    handler.postDelayed(() -> maybeShowLock(), 250);
                } else if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    hideLock(); hideVolume();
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
        if (!pref("overlayEnabled", false)) {
            hideAllViews(); stopSelf(); return START_NOT_STICKY;
        }
        if ("ADJUST_VOLUME".equals(action)) adjustVolume(intent.getIntExtra("dir", 1));
        else if ("SHOW_VOLUME".equals(action)) showVolumePanel(currentStream());
        else if ("SHOW_LOCK".equals(action)) maybeShowLock();
        else if ("REFRESH".equals(action)) applyPrefs();
        else applyPrefs();
        return START_STICKY;
    }

    @Override public void onDestroy() {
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

    // ---------- Volume panel overlay (v17 curved dot-dot) ----------
    static final int[] VOL_STREAMS = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING,
            AudioManager.STREAM_ALARM, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_VOICE_CALL};
    static final String[] VOL_NAMES = {"MEDIA", "RING", "ALARM", "NOTIFY", "CALL"};
    boolean volExpanded = false; TextView[] modeBtns = new TextView[3];
    DotTrack[] rowTracks = new DotTrack[5];
    TextView[] rowPcts = new TextView[5];

    int currentStream() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        return (am != null && am.isMusicActive()) ? AudioManager.STREAM_MUSIC : AudioManager.STREAM_RING;
    }
    int actualPct(int stream) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return 0;
        int max = Math.max(1, am.getStreamMaxVolume(stream));
        return Math.round(am.getStreamVolume(stream) * 100f / max);
    }
    int targetPct(int stream) {
        int actual = actualPct(stream);
        int saved = prefs.getInt("volPct_" + stream, -1);
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (saved < 0 || am == null) return actual;
        int max = Math.max(1, am.getStreamMaxVolume(stream));
        // if saved target maps to current index, keep precise % (12/13/14...)
        if (Math.round(saved * max / 100f) == am.getStreamVolume(stream)) return saved;
        return actual; // changed elsewhere -> resync
    }
    void setPercent(int stream, int pct) {
        pct = Math.max(0, Math.min(100, pct));
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        int max = Math.max(1, am.getStreamMaxVolume(stream));
        try { am.setStreamVolume(stream, Math.round(pct * max / 100f), 0); } catch (Exception ignored) {}
        prefs.edit().putInt("volPct_" + stream, pct).apply();
    }
    public void adjustVolume(int direction) {
        // v17: hardware +/- = exactly 1% step (12 -> 13 -> 14), smooth slight change
        volStream = currentStream();
        if (direction == 0) setPercent(volStream, targetPct(volStream) == 0 ? 50 : 0);
        else setPercent(volStream, targetPct(volStream) + direction);
        showVolumePanel(volStream);
    }
    void setRingerMode(int mode) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        try { am.setRingerMode(mode); }
        catch (Exception e) { Toast.makeText(this, "Mode change holo na — DND permission lagte pare", Toast.LENGTH_SHORT).show(); }
        updateVolumePanel(); scheduleHideVolume();
    }
    public void showVolumePanel(int stream) {
        if (!Settings.canDrawOverlays(this)) return;
        if (!pref("overlayEnabled", false) || !pref("overlayVolume", true)) { hideVolume(); return; }
        volStream = stream;
        volExpanded = pref("volExpanded18", false);
        volumeShownAt = System.currentTimeMillis();
        if (volumeView != null) { updateVolumePanel(); scheduleHideVolume(); return; }
        Context c = themed();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL); card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(box(Color.rgb(5, 5, 5), Color.rgb(58, 58, 58), 26));

        // modes on top: Normal / Silent / Vibrate
        LinearLayout modeRow = new LinearLayout(c);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] modeNames = {"NORMAL", "SILENT", "VIBRATE"};
        int[] modeVals = {AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_SILENT, AudioManager.RINGER_MODE_VIBRATE};
        for (int i = 0; i < 3; i++) {
            final int mv = modeVals[i];
            TextView mb = tv(c, modeNames[i], 9, Color.WHITE, true);
            mb.setGravity(Gravity.CENTER); mb.setPadding(dp(4), dp(8), dp(4), dp(8));
            mb.setBackground(box(Color.rgb(22,22,22), Color.rgb(52,52,52), 16));
            mb.setOnClickListener(v -> setRingerMode(mv));
            modeBtns[i] = mb;
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) mp.leftMargin = dp(6);
            modeRow.addView(mb, mp);
        }
        card.addView(modeRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // curved dot arc + percent
        LinearLayout arcRow = new LinearLayout(c);
        arcRow.setOrientation(LinearLayout.HORIZONTAL); arcRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL); left.setGravity(Gravity.CENTER);
        TextView plus = tv(c, "+", 20, Color.WHITE, true);
        plus.setGravity(Gravity.CENTER); plus.setPadding(dp(10), dp(2), dp(10), dp(2));
        plus.setOnClickListener(v -> { setPercent(volStream, targetPct(volStream) + 1); updateVolumePanel(); scheduleHideVolume(); });
        left.addView(plus);
        volPct = tv(c, "0%", 20, Color.WHITE, true);
        volPct.setGravity(Gravity.CENTER);
        left.addView(volPct);
        TextView streamName = tv(c, streamLabel(stream), 8, Color.rgb(160, 160, 160), true);
        streamName.setGravity(Gravity.CENTER); streamName.setLetterSpacing(0.25f);
        left.addView(streamName);
        TextView minus = tv(c, "−", 20, Color.WHITE, true);
        minus.setGravity(Gravity.CENTER); minus.setPadding(dp(10), dp(2), dp(10), dp(2));
        minus.setOnClickListener(v -> { setPercent(volStream, targetPct(volStream) - 1); updateVolumePanel(); scheduleHideVolume(); });
        left.addView(minus);
        arcRow.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        volBar = new VolumeBar(c);
        int volH = prefs.getInt("volumeSize",1)==0?104:prefs.getInt("volumeSize",1)==2?146:124;
        arcRow.addView(volBar, new LinearLayout.LayoutParams(dp(56), dp(volH)));
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arp.topMargin = dp(8); arcRow.setLayoutParams(arp);
        card.addView(arcRow);

        TextView expand = tv(c, volExpanded ? "ALL VOLUMES  ▴" : "ALL VOLUMES  ▾", 10, accent(), true);
        expand.setGravity(Gravity.CENTER); expand.setLetterSpacing(0.18f);
        expand.setPadding(dp(10), dp(8), dp(10), dp(4));
        expand.setOnClickListener(v -> {
            prefs.edit().putBoolean("volExpanded18", !volExpanded).apply();
            hideVolume(); showVolumePanel(volStream);
        });
        card.addView(expand);

        if (volExpanded) {
            for (int i = 0; i < VOL_STREAMS.length; i++) {
                final int st = VOL_STREAMS[i];
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(5), 0, dp(5));
                TextView lab = tv(c, VOL_NAMES[i], 9, Color.rgb(190, 190, 190), true);
                lab.setLetterSpacing(0.14f);
                row.addView(lab, new LinearLayout.LayoutParams(dp(58), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView rm = tv(c, "−", 15, Color.WHITE, true);
                rm.setGravity(Gravity.CENTER); rm.setPadding(dp(6), 0, dp(6), 0);
                rm.setOnClickListener(v -> { setPercent(st, targetPct(st) - 1); updateVolumePanel(); scheduleHideVolume(); });
                row.addView(rm);
                DotTrack track = new DotTrack(c, st);
                rowTracks[i] = track;
                row.addView(track, new LinearLayout.LayoutParams(0, dp(26), 1));
                TextView rp = tv(c, "+", 15, Color.WHITE, true);
                rp.setGravity(Gravity.CENTER); rp.setPadding(dp(6), 0, dp(6), 0);
                rp.setOnClickListener(v -> { setPercent(st, targetPct(st) + 1); updateVolumePanel(); scheduleHideVolume(); });
                row.addView(rp);
                TextView pct = tv(c, "0%", 11, Color.WHITE, true);
                pct.setGravity(Gravity.END);
                rowPcts[i] = pct;
                row.addView(pct, new LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.WRAP_CONTENT));
                card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
        TextView closeVol = tv(c, "✕ CLOSE", 9, Color.rgb(150, 150, 150), true);
        closeVol.setGravity(Gravity.CENTER); closeVol.setLetterSpacing(0.2f);
        closeVol.setPadding(dp(10), dp(8), dp(10), dp(2));
        closeVol.setOnClickListener(v -> hideVolume());
        card.addView(closeVol);

        WindowManager.LayoutParams lp = overlayParams(dp(volExpanded ? 252 : 156),
                WindowManager.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
        lp.x = dp(6);
        try { wm.addView(card, lp); volumeView = card; } catch (Exception ignored) { return; }
        updateVolumePanel();
        scheduleHideVolume();
    }
    String streamLabel(int stream) {
        for (int i = 0; i < VOL_STREAMS.length; i++) if (VOL_STREAMS[i] == stream) return VOL_NAMES[i];
        return "VOLUME";
    }
    void updateVolumePanel() {
        int pct = targetPct(volStream);
        if (volPct != null) volPct.setText(pct + "%");
        if (volBar != null) { volBar.fraction = pct / 100f; volBar.invalidate(); }
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) {
            int rm = am.getRingerMode();
            int[] mv = {AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_SILENT, AudioManager.RINGER_MODE_VIBRATE};
            for (int i = 0; i < 3; i++) if (modeBtns[i] != null) {
                boolean on = rm == mv[i];
                modeBtns[i].setTextColor(on ? accent() : Color.WHITE);
                modeBtns[i].setBackground(box(on ? Color.rgb(38,18,18) : Color.rgb(22,22,22), on ? accent() : Color.rgb(52,52,52), 16));
            }
        }
        for (int i = 0; i < VOL_STREAMS.length; i++) {
            int p = targetPct(VOL_STREAMS[i]);
            if (rowTracks[i] != null) { rowTracks[i].fraction = p / 100f; rowTracks[i].invalidate(); }
            if (rowPcts[i] != null) rowPcts[i].setText(p + "%");
        }
    }
    void scheduleHideVolume() {
        volumeShownAt = System.currentTimeMillis();
        handler.removeCallbacks(hideVolumeLater);
        handler.postDelayed(hideVolumeLater, volExpanded ? 3500 : 1800);
    }
    void hideVolume() {
        handler.removeCallbacks(hideVolumeLater);
        removeView(volumeView); volumeView = null; volBar = null; volPct = null; modeBtns = new TextView[3];
        rowTracks = new DotTrack[5]; rowPcts = new TextView[5]; volumeShownAt = 0;
    }

    // Curved arc of dots (Nothing dot-dot), drag along curve = precise %
    class VolumeBar extends View {
        float fraction = 0f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        VolumeBar(Context c) { super(c); }
        float[] pointAt(float t) { // t 0 bottom -> 1 top, arc bulging right
            float w = getWidth(), h = getHeight(), pad = dp(12);
            float x0 = w * 0.38f, y0 = h - pad, x1 = w * 0.82f, y1 = h / 2f, x2 = w * 0.38f, y2 = pad;
            float u = 1 - t;
            return new float[]{u*u*x0 + 2*u*t*x1 + t*t*x2, u*u*y0 + 2*u*t*y1 + t*t*y2};
        }
        @Override protected void onDraw(Canvas canvas) {
            int dots = 41;
            for (int i = 0; i < dots; i++) {
                float t = i / (float) (dots - 1);
                float[] pt = pointAt(t);
                boolean lit = t <= fraction + 0.001f;
                boolean head = Math.abs(t - fraction) < 1f / (dots - 1);
                p.setColor(head ? accent() : lit ? Color.WHITE : Color.rgb(52, 52, 52));
                canvas.drawCircle(pt[0], pt[1], head ? dp(6) : lit ? dp(3.4f) : dp(2.2f), p);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                float pad = dp(12);
                float t = 1f - Math.max(0f, Math.min(1f, (e.getY() - pad) / Math.max(1, getHeight() - 2 * pad)));
                setPercent(volStream, Math.round(t * 100));
                updateVolumePanel(); scheduleHideVolume();
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(hideVolumeLater); handler.postDelayed(hideVolumeLater, 1200); return true;
            }
            return super.onTouchEvent(e);
        }
    }
    // Horizontal dot-dot track for each stream row
    class DotTrack extends View {
        float fraction = 0f; final int stream;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        DotTrack(Context c, int stream) { super(c); this.stream = stream; }
        @Override protected void onDraw(Canvas canvas) {
            int dots = 21; float w = getWidth(), h = getHeight();
            for (int i = 0; i < dots; i++) {
                float t = i / (float) (dots - 1);
                boolean lit = t <= fraction + 0.001f;
                p.setColor(lit ? (stream == volStream ? accent() : Color.WHITE) : Color.rgb(52, 52, 52));
                canvas.drawCircle(dp(4) + t * (w - dp(8)), h / 2f, lit ? dp(3) : dp(2), p);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                float t = Math.max(0f, Math.min(1f, e.getX() / Math.max(1, getWidth())));
                setPercent(stream, Math.round(t * 100));
                updateVolumePanel(); scheduleHideVolume();
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(hideVolumeLater); handler.postDelayed(hideVolumeLater, 1200); return true;
            }
            return super.onTouchEvent(e);
        }
    }

    // ---------- Lock screen overlay ----------
    void maybeShowLock() {
        try {
            if (!pref("overlayEnabled", false) || !pref("overlayLock", true)) { hideLock(); return; }
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            boolean locked = km != null && (km.isKeyguardLocked() || km.isDeviceLocked());
            boolean interactive = pm == null || pm.isInteractive();
            if (locked && interactive && !LockActivity.showing) {
                // v14: real showWhenLocked Activity (overlay windows can sit
                // UNDER the keyguard on many phones -> lock never appeared)
                Intent i = new Intent(this, LockActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            } else if (!locked) { hideLock(); }
        } catch (Exception ignored) {}
    }
    public void showLock() {
        if (lockView != null || !Settings.canDrawOverlays(this)) return;
        Context c = themed();
        boolean nothingText = pref("lockNothingText", true);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(72), dp(24), dp(36));
        root.setBackgroundColor(Color.BLACK);


        lockClock = new DotClockView(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(44); clp.leftMargin = dp(6); clp.rightMargin = dp(6); lockClock.setLayoutParams(clp);
        root.addView(lockClock);
        lockAmpm = tv(c, "", 15, accent(), true);
        lockAmpm.setLetterSpacing(nothingText ? 0.35f : 0f); lockAmpm.setGravity(Gravity.CENTER);
        root.addView(lockAmpm);


        root.addView(new View(c), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView unlock = tv(c, nothingText ? "↑  S W I P E   U P" : "↑  Swipe up to unlock", 15, Color.WHITE, true);
        unlock.setGravity(Gravity.CENTER);
        unlock.setPadding(dp(24), dp(16), dp(24), dp(16));
        unlock.setBackground(box(Color.rgb(22, 22, 22), Color.rgb(52, 52, 52), 30));
        unlock.setOnClickListener(v -> hideLock()); // v15: original system password directly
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
                handler.postDelayed(this, 20000);
            }
        };
        handler.postDelayed(lockTick, 20000);
    }

    void updateLockClock() {
        if (lockClock != null) lockClock.setTime(new SimpleDateFormat("h:mm", Locale.ENGLISH).format(new Date()));
        if (lockAmpm != null) lockAmpm.setText(new SimpleDateFormat("a", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH) + "  ●");
    }
    void hideLock() {
        if (lockTick != null) handler.removeCallbacks(lockTick);
        removeView(lockView); lockView = null; lockClock = null; lockAmpm = null;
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
