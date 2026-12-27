package com.pixelnest.monolauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.media.AudioManager;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class MainActivity extends Activity {
    static final String[] THEME_NAMES = {"NOTHING", "HACKER", "GLASS", "PAPER"};
    static final int[] ACCENTS = {0, Color.rgb(255,45,32), Color.WHITE, Color.rgb(0,230,90),
            Color.rgb(40,140,255), Color.rgb(255,140,0), Color.rgb(170,90,255),
            Color.rgb(255,80,160), Color.rgb(255,210,0), Color.rgb(0,220,220)};
    static final String[] ACCENT_NAMES = {"Auto","Red","White","Green","Blue","Orange","Purple","Pink","Yellow","Cyan"};
    static final String[] BUILTIN_WALLS = {"Black","Nothing Dots","Hacker Code","Glass Glow","Paper Dots"};

    int theme, accentPref, iconMode, iconShape, cols, wallMode, wallBuiltin, wallDim;
    int widgetStyle, iconSizePref, clockSizePref, wallTarget, panelStyle;
    boolean showLabels, showClock, showWidget, showControl, autoFolders, showSearch, showPinned;
    boolean hackerRain, hackerScan, hackerTerm, hackerSeconds;
    int clockStyle; boolean clockSeconds;
    boolean overlayEnabled, overlayShutter, overlayVolume, overlayLock;
    int mode; boolean editMode=false;
    boolean redTouch; int redIntensity;
    DotClockView dotClock; TextView ampmTv;
    int folderSizePref;
    int hackerColor, hackerDensity;
    boolean searchOpen = false;
    String appsSignature = "";
    LinearLayout searchBox;
    String wallUri = "";
    SharedPreferences prefs;
    LinearLayout root, pinnedBox, folderBox, autoBox;
    GridLayout grid, folderGrid, autoGrid, pinnedRow;
    TextView clock, dateTv, batteryTv;
    View countTv; DotTextView countDot;
    EditText search;
    List<App> apps = new ArrayList<>();
    Map<String, App> byPkg = new HashMap<>();
    Map<String, Bitmap> iconCache = new HashMap<>();
    String query = "";
    Handler handler = new Handler(Looper.getMainLooper());
    boolean loadingApps = false;
    Bitmap wallBitmap;
    boolean torchOn = false;

    static class App { String label, pkg, cls; Drawable icon; }
    static class Folder { String name; List<String> pkgs = new ArrayList<>(); }

    int bg() { return theme == 3 ? Color.rgb(250,250,250) : Color.BLACK; }
    int hackerFg() { return hackerColor==1?Color.rgb(0,230,255):hackerColor==2?Color.rgb(255,190,0):hackerColor==3?Color.rgb(255,60,60):Color.rgb(0,255,90); }
    int fg() { return theme == 1 ? hackerFg() : (theme == 3 ? Color.BLACK : Color.WHITE); }
    int dim() { return theme == 1 ? Color.argb(190, Color.red(hackerFg()), Color.green(hackerFg()), Color.blue(hackerFg())) : (theme == 3 ? Color.rgb(110,110,110) : Color.rgb(165,165,165)); }
    int accent() {
        if (accentPref != 0) return accentPref;
        return theme == 0 ? Color.rgb(255,45,32) : fg();
    }
    Typeface font(boolean bold) {
        if (theme == 1) return Typeface.create(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        return Typeface.create(bold ? "sans-serif-condensed" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL);
    }
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }
    int cardFill() {
        if (theme == 2) return Color.argb(42, 255, 255, 255);
        if (theme == 3) return Color.rgb(242,242,242);
        if (theme == 1) return Color.argb(28, 0, 255, 90);
        return Color.rgb(17,17,17); // Nothing OS flat panel
    }
    int cardStroke() {
        if (theme == 2) return Color.argb(80, 255, 255, 255);
        if (theme == 1) return Color.argb(100, 0, 255, 90);
        if (theme == 3) return Color.rgb(222,222,222);
        return Color.rgb(38,38,38); // Nothing OS thin border
    }
    RippleDrawable ripple(Drawable bgd) {
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(60, Color.red(accent()), Color.green(accent()), Color.blue(accent()))), bgd, null);
    }

    void loadPrefs() {
        theme = prefs.getInt("theme", 0);
        accentPref = prefs.getInt("accent", 0);
        iconMode = prefs.getInt("iconMode", 0);      // 0 gray 1 color 2 tint
        iconShape = prefs.getInt("iconShape", 0);    // 0 circle 1 squircle 2 square
        cols = prefs.getInt("cols", 4);
        showLabels = prefs.getBoolean("labels", true);
        showClock = prefs.getBoolean("clock", true);
        wallMode = prefs.getInt("wallMode", 0);      // 0 none 1 custom 2 builtin
        wallBuiltin = prefs.getInt("wallBuiltin", 0);
        wallDim = prefs.getInt("wallDim", 45);
        wallUri = prefs.getString("wallUri", "");
        widgetStyle = prefs.getInt("widgetStyle", 0); // 0 glass 1 nothing 2 hacker 3 minimal
        iconSizePref = prefs.getInt("iconSize", 54);
        clockSizePref = prefs.getInt("clockSize", 68);
        wallTarget = prefs.getInt("wallTarget", 0); // 0 both 1 home 2 lock
        panelStyle = prefs.getInt("panelStyle", 0);
        showWidget = prefs.getBoolean("showWidget", true);
        showControl = prefs.getBoolean("showControl", true);
        autoFolders = prefs.getBoolean("autoFolders", true);
        showSearch = prefs.getBoolean("showSearch", true);
        showPinned = prefs.getBoolean("showPinned", true);
        hackerRain = prefs.getBoolean("hackerRain", true);
        hackerScan = prefs.getBoolean("hackerScan", true);
        hackerTerm = prefs.getBoolean("hackerTerm", true);
        hackerSeconds = prefs.getBoolean("hackerSeconds", true);
        hackerColor = prefs.getInt("hackerColor", 0);
        hackerDensity = prefs.getInt("hackerDensity", 1); //0 low 1 mid 2 high
        clockStyle = prefs.getInt("clockStyle", 0); //0 Nothing dot 1 minimal 2 hacker
        clockSeconds = prefs.getBoolean("clockSeconds", false);
        overlayEnabled = prefs.getBoolean("overlayEnabled", false);
        overlayShutter = prefs.getBoolean("overlayShutter", true);
        overlayVolume = prefs.getBoolean("overlayVolume", true);
        overlayLock = prefs.getBoolean("overlayLock", true);
        folderSizePref = prefs.getInt("folderSize", 46);
        mode = prefs.getInt("mode", 0);
        redTouch = prefs.getBoolean("redTouch", true);
        redIntensity = prefs.getInt("redIntensity", 35); // 0 normal Nothing, 1 command terminal
    }
    void save(String k, int v) { prefs.edit().putInt(k, v).apply(); }
    void saveB(String k, boolean v) { prefs.edit().putBoolean(k, v).apply(); }

    // v10 migration: v9 section transforms clipped titles (":OLDERS") and small
    // accidental rotations left pinned apps tilted in normal mode. Clear section
    // transforms once and snap near-zero rotation/bend to exactly 0.
    void migrateV10() {
        if (prefs.getInt("layoutV10", 0) == 1) return;
        try {
            JSONObject o = transforms();
            java.util.List<String> keys = new ArrayList<>();
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) keys.add(it.next());
            for (String k : keys) {
                if (k.startsWith("section:")) { o.remove(k); continue; }
                JSONArray a = o.optJSONArray(k);
                if (a != null && a.length() >= 6) {
                    if (Math.abs(a.optDouble(4)) < 4) a.put(4, 0);
                    if (Math.abs(a.optDouble(5)) < 4) a.put(5, 0);
                }
            }
            prefs.edit().putString("transforms", o.toString()).putInt("layoutV10", 1).apply();
        } catch (Exception e) {
            prefs.edit().putInt("layoutV10", 1).apply();
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("mono", MODE_PRIVATE);
        loadPrefs();
        migrateV10();
        buildUi();
        loadApps();
        tick();
    }
    @Override protected void onResume() {
        super.onResume();
        loadPrefs();
        if (overlayEnabled && Settings.canDrawOverlays(this)) OverlayService.start(this);
        if (prefs.getBoolean("pendingOverlaySetup", false)) {
            prefs.edit().putBoolean("pendingOverlaySetup", false).apply();
            handler.postDelayed(() -> overlaySetup(), 500);
        }
        closeSearch(); // v4: keyboard/search never reopens by itself on return
        tick();
        loadApps();
    }
    @Override protected void onPause() { super.onPause(); hideKeyboard(); if (search != null) search.clearFocus(); }
    @Override public void onBackPressed() {
        if (editMode) { editMode=false; rebuild(); return; }
        if (mode == 1) { mode=0; save("mode",0); rebuild(); return; }
        if (searchOpen || !query.isEmpty() || (search != null && search.hasFocus())) { closeSearch(); render(); }
        // launcher: back does nothing else (never reopen keyboard)
    }
    void closeSearch() {
        // v6: search bar stays visible like before; only query/focus/keyboard clear
        searchOpen = false; query = "";
        if (search != null) { if (search.getText().length() > 0) search.setText(""); search.clearFocus(); }
        if (root != null) { root.setFocusable(true); root.setFocusableInTouchMode(true); root.requestFocus(); }
        hideKeyboard();
    }
    void openSearch() {
        searchOpen = true;
        if (search != null) search.requestFocus();
    }
    float touchStartY = -1; boolean shutterFired = false;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        // Custom shutter: swipe down from very top of home -> Mono control panel
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { touchStartY = e.getRawY(); shutterFired = false; }
        else if (e.getAction() == android.view.MotionEvent.ACTION_MOVE && !shutterFired && touchStartY >= 0
                && touchStartY < dp(110) && e.getRawY() - touchStartY > dp(85) && !(search != null && search.hasFocus())) {
            shutterFired = true; controlPanel();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }
    void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            imm.hideSoftInputFromWindow((f != null ? f : getWindow().getDecorView()).getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    Runnable tickRunnable;
    void tick() {
        if (tickRunnable != null) handler.removeCallbacks(tickRunnable);
        Runnable r = new Runnable() { public void run() {
            boolean secs = clockSeconds || (theme == 1 && hackerSeconds);
            String time12 = new SimpleDateFormat(secs ? "h:mm:ss" : "h:mm", Locale.ENGLISH).format(new Date());
            if (clock != null) clock.setText(time12);
            if (dotClock != null) dotClock.setTime(time12);
            if (ampmTv != null) ampmTv.setText(new SimpleDateFormat("a", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH) + "  ●");
            if (dateTv != null) dateTv.setText(new SimpleDateFormat("EEE  dd MMM yyyy", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH));
            if (batteryTv != null) batteryTv.setText(batteryText());
            handler.postDelayed(this, (clockSeconds || (theme == 1 && hackerSeconds)) ? 1000 : 30000);
        }};
        tickRunnable = r;
        handler.post(r);
    }
    int batteryPercent() {
        // v9 fix: BatteryManager capacity is the real system percent.
        // (Sticky-intent level/scale was wrong on AZAD's phone: 90% showed 12%.)
        try {
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            if (bm != null) {
                int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (cap >= 0 && cap <= 100) return cap;
            }
        } catch (Exception ignored) {}
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) return Math.max(0, Math.min(100, Math.round(level * 100f / scale)));
            }
        } catch (Exception ignored) {}
        return -1;
    }
    boolean batteryCharging() {
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i == null) return false;
            int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        } catch (Exception e) { return false; }
    }
    String batteryText() {
        int pct = batteryPercent();
        if (pct < 0) return "";
        return (batteryCharging() ? "⚡ " : "") + pct + "%";
    }

    TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setTypeface(font(bold));
        return t;
    }
    TextView chip(String s, View.OnClickListener l) {
        TextView t = tv(s, 11, fg(), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(ripple(box(cardFill(), cardStroke(), theme == 1 ? 6 : 22)));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, dp(8), 0); t.setLayoutParams(p);
        return t;
    }
    // v10: section titles in real dot-matrix (Ndot-like), full width, never clipped
    View sectionTitle(String s) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false); row.setClipToPadding(false);
        row.setPadding(dp(2), 0, dp(2), 0);
        DotTextView t = new DotTextView(this, theme == 1 ? "// " + s : s, dim(), dp(13), false);
        row.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View dot = new View(this);
        dot.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.setMargins(dp(8), 0, 0, 0); dot.setLayoutParams(dlp);
        row.addView(dot);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(28); p.bottomMargin = dp(12); row.setLayoutParams(p);
        return row;
    }

    Bitmap currentWallpaper() {
        if (wallBitmap != null) return wallBitmap;
        try {
            if (wallMode == 1 && !wallUri.isEmpty()) {
                InputStream in = getContentResolver().openInputStream(Uri.parse(wallUri));
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 2;
                wallBitmap = BitmapFactory.decodeStream(in, null, o);
                if (in != null) in.close();
            } else if (wallMode == 2) {
                wallBitmap = builtinWallpaper(wallBuiltin);
            }
        } catch (Exception ignored) { wallBitmap = null; }
        return wallBitmap;
    }
    Bitmap builtinWallpaper(int idx) {
        int W = 720, H = 1280;
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Random rnd = new Random(42);
        if (idx == 4) { // paper dots
            c.drawColor(Color.rgb(250,250,250));
            p.setColor(Color.rgb(215,215,215));
            for (int x = 30; x < W; x += 46) for (int y = 30; y < H; y += 46) c.drawCircle(x, y, 3, p);
            p.setColor(Color.rgb(255,45,32)); c.drawCircle(W - 120, 180, 10, p);
        } else if (idx == 1) { // nothing dots
            c.drawColor(Color.BLACK);
            p.setColor(Color.rgb(55,55,55));
            for (int x = 30; x < W; x += 46) for (int y = 30; y < H; y += 46) c.drawCircle(x, y, 3, p);
            p.setColor(accent()); c.drawCircle(W - 120, 180, 12, p);
            p.setColor(Color.WHITE); p.setTextSize(30); p.setTypeface(Typeface.MONOSPACE);
            c.drawText("MONO", 48, H - 90, p);
        } else if (idx == 2) { // hacker code
            c.drawColor(Color.BLACK);
            p.setTypeface(Typeface.MONOSPACE); p.setTextSize(24);
            String chars = "01<>/\\{}[]#$%&*+=;:MONO";
            for (int col = 0; col < 26; col++) {
                int x = 16 + col * 28;
                int len = 8 + rnd.nextInt(30);
                int y0 = rnd.nextInt(H / 2);
                for (int i = 0; i < len; i++) {
                    p.setColor(Color.argb(60 + rnd.nextInt(180), 0, 255, 90));
                    c.drawText(String.valueOf(chars.charAt(rnd.nextInt(chars.length()))), x, y0 + i * 30, p);
                }
            }
        } else if (idx == 3) { // glass glow
            c.drawColor(Color.rgb(8,10,18));
            int[][] glows = {{180,300,340,70,120,255},{560,620,380,170,90,255},{300,1050,360,255,80,160}};
            for (int[] g : glows) {
                RadialGradient rg = new RadialGradient(g[0], g[1], g[2],
                        Color.argb(150, g[3], g[4], g[5]), Color.TRANSPARENT, Shader.TileMode.CLAMP);
                p.setShader(rg); c.drawCircle(g[0], g[1], g[2], p); p.setShader(null);
            }
        } else {
            c.drawColor(Color.BLACK);
        }
        return bmp;
    }

    void buildUi() {
        if (mode == 1) { buildCommandUi(); return; }
        getWindow().setStatusBarColor(bg());
        getWindow().setNavigationBarColor(bg());
        try {
            WindowInsetsController wic = getWindow().getInsetsController();
            if (wic != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                wic.setSystemBarsAppearance(theme == 3 && wallMode == 0 ? mask : 0, mask);
            }
        } catch (Exception ignored) {}

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(bg());
        Bitmap wall = currentWallpaper();
        if (wall != null) {
            ImageView bgImg = new ImageView(this);
            bgImg.setImageBitmap(wall);
            bgImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(bgImg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View dimView = new View(this);
            dimView.setBackgroundColor(Color.argb(wallDim * 255 / 100, 0, 0, 0));
            frame.addView(dimView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        if (theme == 1 && hackerRain) {
            RainView rain = new RainView(this);
            frame.addView(rain, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (theme == 1 && hackerScan) {
            View scan = new View(this) {
                Paint sp2 = new Paint();
                protected void onDraw(Canvas c) {
                    sp2.setColor(Color.argb(26, 0, 0, 0));
                    for (int y = 0; y < getHeight(); y += dp(4)) c.drawRect(0, y, getWidth(), y + dp(2), sp2);
                }
            };
            frame.addView(scan, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipChildren(false); scroll.setClipToPadding(false);
        root = new LinearLayout(this);
        root.setClipChildren(false); root.setClipToPadding(false);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(30), dp(20), dp(30));
        scroll.addView(root);
        frame.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        DotTextView brand = new DotTextView(this, theme == 1 ? "> MONO" : "MONO", fg(), dp(17), false);
        top.addView(brand);
        View dot = new View(this);
        dot.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dpp = new LinearLayout.LayoutParams(dp(9), dp(9));
        dpp.setMargins(dp(6), 0, 0, 0); dot.setLayoutParams(dpp);
        top.addView(dot);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        batteryTv = tv(batteryText(), 12, dim(), true);
        top.addView(batteryTv);
        TextView themeBtn = chip(THEME_NAMES[theme] + "  ◐", v -> {
            theme = (theme + 1) % 4; save("theme", theme);
            rebuild();
            Toast.makeText(this, THEME_NAMES[theme] + " theme", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.setMargins(dp(10), 0, 0, 0); themeBtn.setLayoutParams(tbp);
        top.addView(themeBtn);
        root.addView(top);

        // ---- Premium top widget (customizable) ----
        LinearLayout widget = new LinearLayout(this);
        widget.setOrientation(LinearLayout.VERTICAL);
        widget.setPadding(dp(20), dp(18), dp(20), dp(18));
        int wFill = widgetStyle == 3 ? 0 : (theme == 0 ? Color.rgb(13,13,13) : (widgetStyle == 1 ? Color.argb(18,255,255,255) : cardFill()));
        int wStroke = widgetStyle == 3 ? 0 : cardStroke();
        widget.setBackground(box(wFill, wStroke, theme == 1 ? 8 : 28));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(22); widget.setLayoutParams(wp);
        TextView greet = tv(greeting(), 11, accent(), true); greet.setLetterSpacing(0.25f);
        widget.addView(greet);
        clock = tv("00:00", theme == 1 ? Math.min(clockSizePref, 56) : clockSizePref, fg(), clockStyle == 1);
        if (clockStyle == 0) { // Nothing OS dot-matrix style clock
            clock.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            clock.setLetterSpacing(0.12f);
        } else if (clockStyle == 2 || theme == 1) {
            clock.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
            clock.setLetterSpacing(0.02f);
        } else clock.setLetterSpacing(-0.02f);
        clock.setVisibility(showClock && clockStyle != 0 ? View.VISIBLE : View.GONE);
        // v9: REAL dot-matrix clock — every digit drawn as dots, Nothing OS style
        dotClock = new DotClockView(this);
        dotClock.setColors(fg(), theme == 3 ? Color.rgb(232,232,232) : Color.rgb(34,34,34), accent());
        dotClock.setVisibility(showClock && clockStyle == 0 ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams dcp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dcp.topMargin = dp(8); dcp.bottomMargin = dp(6); dotClock.setLayoutParams(dcp);
        widget.addView(dotClock);
        widget.addView(clock);
        ampmTv = tv("", 12, accent(), true); ampmTv.setLetterSpacing(0.3f);
        widget.addView(ampmTv);
        LinearLayout dateRow = new LinearLayout(this); dateRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot2 = new View(this);
        dot2.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(dp(8), dp(8));
        dp2.setMargins(0, 0, dp(8), 0); dot2.setLayoutParams(dp2);
        dateRow.addView(dot2);
        dateTv = tv("", 12, dim(), true); dateTv.setLetterSpacing(0.2f);
        dateRow.addView(dateTv);
        widget.addView(dateRow);
        TextView stats = tv(storageText(), 11, dim(), false);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = dp(10); stats.setLayoutParams(stp);
        widget.addView(stats);
        if (theme == 1 && hackerTerm) {
            TextView term = tv("> whoami\n  azad@mono:~$ ./launcher --premium\n> apps_sorted ✓  shutter_ready ✓  island ✓", 11, dim(), false);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = dp(12); term.setLayoutParams(tp); term.setLineSpacing(dp(3), 1f);
            widget.addView(term);
        }
        widget.setOnClickListener(v -> controlPanel());
        widget.setVisibility(showWidget ? View.VISIBLE : View.GONE);
        root.addView(widget);

        searchBox = new LinearLayout(this); searchBox.setOrientation(LinearLayout.VERTICAL);
        searchBox.setVisibility(showSearch ? View.VISIBLE : View.GONE);
        search = new EditText(this);
        search.setFocusable(true); search.setFocusableInTouchMode(true);
        search.setHint(theme == 1 ? "> search_apps_" : "⌕  Search apps");
        search.setOnFocusChangeListener((v, has) -> searchOpen = has);
        search.setHintTextColor(dim()); search.setTextColor(fg()); search.setTextSize(15);
        search.setTypeface(font(false)); search.setSingleLine(true);
        search.setPadding(dp(18), dp(15), dp(18), dp(15));
        search.setBackground(box(cardFill(), cardStroke(), theme == 1 ? 6 : 26));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(16); search.setLayoutParams(sp);
        // v4: never restore query/focus on rebuild - that reopened keyboard
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){
                query = s.toString().trim().toLowerCase(Locale.ENGLISH);
                handler.removeCallbacks(renderLater);
                handler.postDelayed(renderLater, 120);
            }
            public void afterTextChanged(Editable s){}
        });
        searchBox.addView(search);
        root.addView(searchBox);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(this);
        actions.addView(chip("✦ CUSTOMIZE", v -> customize()));
        actions.addView(chip("> COMMAND", v -> { mode=1; save("mode",1); rebuild(); }));
        actions.addView(chip(editMode ? "✓ DONE EDIT" : "✥ EDIT LAYOUT", v -> { editMode=!editMode; rebuild(); if(editMode) Toast.makeText(this,"Drag anywhere · pinch = size+rotate · tap = sliders",Toast.LENGTH_LONG).show(); }));
        if (showControl) actions.addView(chip("◉ CONTROL", v -> controlPanel()));
        actions.addView(chip("SET DEFAULT", v -> setDefault()));
        actions.addView(chip("SETTINGS", v -> startActivity(new Intent(Settings.ACTION_SETTINGS))));
        hsv.addView(actions);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(14); hsv.setLayoutParams(ap);
        root.addView(hsv);
        if (editMode) {
            TextView eb = tv("EDIT ● DRAG ANYWHERE · PINCH SIZE+ROTATE · TAP SLIDERS · STACK OK", 10, accent(), true);
            eb.setLetterSpacing(0.15f);
            LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ebp.topMargin = dp(16); eb.setLayoutParams(ebp); root.addView(eb);
            HorizontalScrollView eh = new HorizontalScrollView(this); eh.setHorizontalScrollBarEnabled(false);
            LinearLayout ea = new LinearLayout(this);
            ea.addView(chip("EDIT PINNED SECTION", v -> transformDialog(pinnedBox, "section:pinned", "Pinned section")));
            ea.addView(chip("EDIT FOLDERS SECTION", v -> transformDialog(folderBox, "section:folders", "Folders section")));
            ea.addView(chip("EDIT ALL APPS SECTION", v -> transformDialog(grid, "section:allapps", "All apps section")));
            ea.addView(chip("RESET LAYOUT", v -> resetLayout()));
            ea.addView(chip("DONE", v -> { editMode=false; rebuild(); }));
            eh.addView(ea);
            LinearLayout.LayoutParams ehp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ehp.topMargin = dp(10); eh.setLayoutParams(ehp); root.addView(eh);
        }

        // v7: ONLY pinned apps on top; folders below pinned
        pinnedBox = new LinearLayout(this); pinnedBox.setOrientation(LinearLayout.VERTICAL);
        pinnedBox.setClipChildren(false); pinnedBox.setClipToPadding(false);
        pinnedBox.addView(sectionTitle("PINNED"));
        pinnedRow = new GridLayout(this); pinnedRow.setColumnCount(cols);
        pinnedRow.setClipChildren(false); pinnedRow.setClipToPadding(false);
        pinnedBox.addView(pinnedRow);
        root.addView(pinnedBox);

        folderBox = new LinearLayout(this); folderBox.setOrientation(LinearLayout.VERTICAL);
        folderBox.setClipChildren(false); folderBox.setClipToPadding(false);
        folderBox.addView(sectionTitle("FOLDERS"));
        folderGrid = new GridLayout(this); folderGrid.setColumnCount(4); // v8: Social Chat Media Games in one row (Study removed)
        folderGrid.setClipChildren(false); folderGrid.setClipToPadding(false);
        folderBox.addView(folderGrid);
        root.addView(folderBox);

        // v6: auto folders live inside the same FOLDERS section (no separate AUTO FOLDERS)
        autoBox = folderBox; autoGrid = folderGrid;

        countTv = sectionTitle("ALL APPS");
        countDot = (DotTextView) ((LinearLayout) countTv).getChildAt(0);
        root.addView(countTv);
        grid = new GridLayout(this); grid.setColumnCount(cols);
        grid.setClipChildren(false); grid.setClipToPadding(false);
        root.addView(grid);

        applyTransform(pinnedBox, "section:pinned");
        applyTransform(folderBox, "section:folders");
        applyTransform(grid, "section:allapps");
        TextView foot = tv("Mono Launcher v10 · No Ads · by Ain Uddin Al Azad", 10, dim(), false);
        foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = dp(32); foot.setLayoutParams(fp);
        root.addView(foot);

        setContentView(frame);
        root.setFocusable(true); root.setFocusableInTouchMode(true); root.requestFocus();
        if (search != null) search.clearFocus();
        tick();
    }
    Runnable renderLater = this::render;
    void rebuild() { buildUi(); render(); }

    void loadApps() {
        if (loadingApps) return;
        loadingApps = true;
        new Thread(() -> { try {
            PackageManager pm = getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            List<App> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null || ri.activityInfo.packageName == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                if (!seen.add(pkg)) continue; // one entry per app
                App a = new App();
                try { CharSequence lb = ri.loadLabel(pm); a.label = lb == null ? pkg : lb.toString(); } catch (Exception e) { a.label = pkg; }
                a.pkg = pkg; a.cls = ri.activityInfo.name;
                try { a.icon = ri.loadIcon(pm); } catch (Exception e) { a.icon = null; }
                out.add(a);
            }
            Collections.sort(out, (x, y) -> x.label.compareToIgnoreCase(y.label));
            StringBuilder sig = new StringBuilder();
            for (App a : out) sig.append(a.pkg).append('|').append(a.label).append(';');
            final String newSig = sig.toString();
            runOnUiThread(() -> {
                loadingApps = false;
                if (isFinishing() || isDestroyed()) return;
                if (newSig.equals(appsSignature) && !apps.isEmpty()) return; // v4 anti-lag: unchanged, no re-render
                appsSignature = newSig;
                iconCache.clear();
                apps = out;
                byPkg.clear();
                for (App a : apps) if (!byPkg.containsKey(a.pkg)) byPkg.put(a.pkg, a);
                try { render(); } catch (Exception ignored) {}
            });
            } catch (Exception e) { loadingApps = false; }
        }).start();
    }

    Set<String> pinned() { return new HashSet<>(prefs.getStringSet("pinned", new HashSet<>())); }

    Bitmap iconBitmap(App a) { try {
        if (iconCache.size() > 300) iconCache.clear();
        String key = a.pkg + "|" + iconMode + "|" + accent() + "|" + (redTouch?redIntensity:0);
        Bitmap cached = iconCache.get(key);
        if (cached != null) return cached;
        int size = dp(72);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        if (a.icon != null) {
            Drawable d = a.icon.mutate();
            if (iconMode == 0) {
                ColorMatrix m = new ColorMatrix(); m.setSaturation(0f);
                d.setColorFilter(new ColorMatrixColorFilter(m));
            } else if (iconMode == 2) {
                d.setColorFilter(new PorterDuffColorFilter(accent(), PorterDuff.Mode.SRC_IN));
            } else d.setColorFilter(null);
            d.setBounds(0, 0, size, size);
            d.draw(c);
            if (redTouch && iconMode == 0) {
                // v9 red touch on black-white icons (hacker vibe), intensity 0-100
                Paint rp = new Paint();
                rp.setColor(Color.argb(Math.round(redIntensity * 1.6f), 255, 32, 22));
                rp.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
                c.drawRect(0, 0, size, size, rp);
            }
        }
        iconCache.put(key, bmp);
        return bmp;
        } catch (Exception e) {
            try { return Bitmap.createBitmap(dp(72), dp(72), Bitmap.Config.ARGB_8888); }
            catch (Exception e2) { return null; }
        }
    }
    int shapeRadius() { return iconShape == 0 ? 30 : iconShape == 1 ? 18 : 7; }

    View appCell(App a, boolean inGrid, int fixedWidthDp) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(4), dp(12), dp(4), dp(12));
        cell.setBackground(ripple(null)); // v4 anti-lag: no per-cell card drawable
        FrameLayout iconBox = new FrameLayout(this);
        int iconSize = dp(iconSizePref);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        iconBox.setBackground(box(theme == 3 ? Color.rgb(238,238,238) : (theme == 0 ? Color.rgb(24,24,24) : Color.argb(90, 30, 30, 30)), redTouch ? Color.argb(90 + redIntensity, 255, 45, 32) : cardStroke(), shapeRadius()));
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(iconBitmap(a));
        int pad = dp(9);
        iv.setPadding(pad, pad, pad, pad);
        iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cell.addView(iconBox);
        if (showLabels) {
            // v10: every app name in Nothing dot-matrix font, centered, fits cell
            DotTextView label = new DotTextView(this, a.label.toUpperCase(Locale.ENGLISH), fg(), dp(12), true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(8); label.setLayoutParams(lp);
            cell.addView(label);
        }
        cell.setOnClickListener(v -> launch(a));
        cell.setOnLongClickListener(v -> { menu(a); return true; });
        applyTransform(cell, "app:" + a.pkg);
        if (editMode) makeEditable(cell, "app:" + a.pkg, a.label);
        if (inGrid) {
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0; gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            gp.setMargins(dp(4), dp(4), dp(4), dp(4));
            cell.setLayoutParams(gp);
        } else {
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(fixedWidthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            pp.setMargins(0, 0, dp(6), 0); cell.setLayoutParams(pp);
        }
        return cell;
    }

    // ---------- Folders ----------
    List<Folder> folders() {
        List<Folder> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("folders", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Folder f = new Folder(); f.name = o.optString("name", "Folder");
                JSONArray ps = o.optJSONArray("pkgs");
                if (ps != null) for (int j = 0; j < ps.length(); j++) f.pkgs.add(ps.getString(j));
                out.add(f);
            }
        } catch (Exception ignored) {}
        return out;
    }
    void saveFolders(List<Folder> fs) {
        try {
            JSONArray arr = new JSONArray();
            for (Folder f : fs) {
                JSONObject o = new JSONObject();
                o.put("name", f.name);
                o.put("pkgs", new JSONArray(f.pkgs));
                arr.put(o);
            }
            prefs.edit().putString("folders", arr.toString()).apply();
        } catch (Exception ignored) {}
    }
    View folderCell(Folder f) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(7), dp(2), dp(7)); // v6 small folder cell
        cell.setBackground(ripple(null));
        FrameLayout boxF = new FrameLayout(this);
        int s = dp(folderSizePref); // folder size customizable in Customize
        boxF.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        boxF.setBackground(box(cardFill(), cardStroke(), shapeRadius()));
        GridLayout mini = new GridLayout(this);
        mini.setColumnCount(2);
        mini.setPadding(dp(5), dp(5), dp(5), dp(5));
        int shown = 0;
        for (String pkg : f.pkgs) {
            App a = byPkg.get(pkg);
            if (a == null || shown >= 4) continue;
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(iconBitmap(a));
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = dp(15); gp.height = dp(15);
            gp.setMargins(dp(1), dp(1), dp(1), dp(1));
            iv.setLayoutParams(gp);
            mini.addView(iv); shown++;
        }
        if (shown == 0) {
            TextView plus = tv("+", 22, dim(), true);
            plus.setGravity(Gravity.CENTER);
            boxF.addView(plus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            boxF.addView(mini, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        cell.addView(boxF);
        if (showLabels) {
            DotTextView label = new DotTextView(this, f.name.toUpperCase(Locale.ENGLISH), fg(), dp(12), true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6); label.setLayoutParams(lp);
            cell.addView(label);
        }
        cell.setOnClickListener(v -> openFolder(f));
        cell.setOnLongClickListener(v -> { folderMenu(f); return true; });
        applyTransform(cell, "folder:" + f.name);
        if (editMode) makeEditable(cell, "folder:" + f.name, f.name + " folder");
        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = 0; gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        gp.setMargins(dp(4), dp(4), dp(4), dp(4));
        cell.setLayoutParams(gp);
        return cell;
    }
    void openFolder(Folder f) {
        List<App> inside = new ArrayList<>();
        for (String pkg : f.pkgs) { App a = byPkg.get(pkg); if (a != null) inside.add(a); }
        if (inside.isEmpty()) {
            Toast.makeText(this, "Folder empty — long-press an app → Add to folder", Toast.LENGTH_LONG).show();
            return;
        }
        ScrollView sv = new ScrollView(this);
        GridLayout g = new GridLayout(this); g.setColumnCount(4);
        g.setPadding(dp(12), dp(12), dp(12), dp(12));
        AlertDialog[] holder = new AlertDialog[1];
        for (App a : inside) {
            View cell = appCell(a, false, 78);
            cell.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); launch(a); });
            cell.setOnLongClickListener(v -> {
                List<Folder> fs = folders();
                for (Folder ff : fs) if (ff.name.equals(f.name)) ff.pkgs.remove(a.pkg);
                saveFolders(fs);
                if (holder[0] != null) holder[0].dismiss();
                render();
                Toast.makeText(this, "Removed from " + f.name, Toast.LENGTH_SHORT).show();
                return true;
            });
            g.addView(cell);
        }
        sv.addView(g);
        holder[0] = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(f.name).setView(sv).setNegativeButton("Close", null).show();
    }
    void folderMenu(Folder f) {
        String[] items = {"✥ Edit this folder (move/rotate/size)", "Rename folder", "Delete folder"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(f.name).setItems(items, (d, w) -> {
                    if (w == 0) { editMode = true; rebuild();
                        Toast.makeText(this, "Drag " + f.name + " folder anywhere · pinch = size/rotate · tap = sliders", Toast.LENGTH_LONG).show();
                    } else if (w == 1) {
                        EditText et = new EditText(this); et.setText(f.name); et.setSelection(f.name.length());
                        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle("Rename folder").setView(et)
                                .setPositiveButton("Save", (d2, w2) -> {
                                    String name = et.getText().toString().trim();
                                    if (name.isEmpty()) return;
                                    List<Folder> fs = folders();
                                    for (Folder ff : fs) if (ff.name.equals(f.name)) ff.name = name;
                                    saveFolders(fs); render();
                                }).setNegativeButton("Cancel", null).show();
                    } else {
                        List<Folder> fs = folders();
                        fs.removeIf(ff -> ff.name.equals(f.name));
                        saveFolders(fs); render();
                        Toast.makeText(this, "Folder deleted", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }
    void newFolder(String addPkg) {
        EditText et = new EditText(this); et.setHint("Folder name, e.g. Social");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("New folder").setView(et)
                .setPositiveButton("Create", (d, w) -> {
                    String name = et.getText().toString().trim();
                    if (name.isEmpty()) name = "Folder";
                    List<Folder> fs = folders();
                    Folder f = new Folder(); f.name = name;
                    if (addPkg != null) f.pkgs.add(addPkg);
                    fs.add(f); saveFolders(fs); render();
                    Toast.makeText(this, "Folder created: " + name, Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Cancel", null).show();
    }
    void addToFolder(App a) {
        List<Folder> fs = folders();
        List<String> names = new ArrayList<>();
        for (Folder f : fs) names.add(f.name + "  (" + f.pkgs.size() + ")");
        names.add("+ New folder");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Add " + a.label + " to folder")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == fs.size()) { newFolder(a.pkg); return; }
                    Folder f = fs.get(w);
                    if (!f.pkgs.contains(a.pkg)) f.pkgs.add(a.pkg);
                    saveFolders(fs); render();
                    Toast.makeText(this, a.label + " → " + f.name, Toast.LENGTH_SHORT).show();
                }).show();
    }

    void render() {
        if (grid == null) return;
        grid.removeAllViews(); pinnedRow.removeAllViews(); folderGrid.removeAllViews();
        if (query.isEmpty()) folderBox.setVisibility(View.VISIBLE);
        else folderBox.setVisibility(View.GONE);
        Set<String> pins = pinned();
        int shown = 0, pinShown = 0;
        for (App a : apps) {
            if (pins.contains(a.pkg) && query.isEmpty()) { pinnedRow.addView(appCell(a, true, 0)); pinShown++; }
            if (!query.isEmpty() && !a.label.toLowerCase(Locale.ENGLISH).contains(query)) continue;
            grid.addView(appCell(a, true, 0)); shown++;
        }
        pinnedBox.setVisibility(showPinned && pinShown > 0 ? View.VISIBLE : View.GONE);
        renderAutoFolders();
        if (countDot != null) countDot.setText((theme == 1 ? "// ALL APPS " : "ALL APPS ") + shown);
    }


    String greeting() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (theme == 1) return "// SYSTEM ONLINE";
        return h < 12 ? "GOOD MORNING" : h < 17 ? "GOOD AFTERNOON" : h < 21 ? "GOOD EVENING" : "GOOD NIGHT";
    }
    String storageText() {
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getPath());
            long free = st.getAvailableBytes() / (1024L*1024*1024);
            long total = st.getTotalBytes() / (1024L*1024*1024);
            return "Battery " + batteryText() + "   ·   Storage " + free + " GB free / " + total + " GB";
        } catch (Exception e) { return "Battery " + batteryText(); }
    }
    // ---------- Auto folders: every app sorted below automatically ----------
    String categoryOf(App a) {
        // v8: ONLY these 4 auto folders - Social, Chat, Media, Games (Study removed)
        String x = (a.pkg + " " + a.label).toLowerCase(Locale.ENGLISH);
        if (has(x,"whatsapp","messenger","telegram","imo","viber","signal","discord","chat","messages","sms")) return "Chat";
        if (has(x,"facebook","instagram","tiktok","twitter","snapchat","threads","linkedin","reddit","pinterest")) return "Social";
        if (has(x,"game","freefire","pubg","ludo","candy","clash","racing","football","chess","carrom")) return "Games";
        if (has(x,"youtube","netflix","video","movie","player","mxplayer","vlc","spotify","music","audio","song","camera","photo","gallery","picsart","canva","capcut","editor","snapseed","lightroom","hotstar")) return "Media";
        return ""; // Study + other apps stay in All Apps rows below
    }
    boolean has(String x, String... keys) { for (String k : keys) if (x.contains(k)) return true; return false; }
    void renderAutoFolders() {
        if (autoBox == null || autoGrid == null) return;
        if (!query.isEmpty()) return;
        if (!autoFolders || apps.isEmpty()) {
            for (Folder f : folders()) folderGrid.addView(folderCell(f));
            if (folderGrid.getChildCount() == 0) folderBox.setVisibility(View.GONE);
            return;
        }
        Map<String, Folder> cats = new java.util.LinkedHashMap<>();
        String[] order = {"Social","Chat","Media","Games"};
        for (String o : order) { Folder f = new Folder(); f.name = o; cats.put(o, f); }
        for (App a : apps) { Folder cf = cats.get(categoryOf(a)); if (cf != null) cf.pkgs.add(a.pkg); }
        int shownCats = 0;
        for (Folder f : cats.values()) {
            if (!prefs.getBoolean("showFolder_" + f.name, true)) continue; // folder customization ON/OFF
            // v8: the 4 folders always stay visible, even if empty
            Folder cellF = new Folder(); cellF.name = f.name; cellF.pkgs = f.pkgs;
            View cell = folderCell(cellF);
            cell.setOnClickListener(v -> openFolder(cellF));
            cell.setOnLongClickListener(v -> {
                if (editMode) return false;
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(f.name + " · " + f.pkgs.size() + " apps")
                    .setItems(new String[]{"✥ Edit this folder (move/rotate/size)", "Open folder"}, (d, w) -> {
                        if (w == 0) { editMode = true; rebuild();
                            Toast.makeText(this, "Drag " + f.name + " folder anywhere · pinch = size/rotate · tap = sliders", Toast.LENGTH_LONG).show(); }
                        else openFolder(cellF);
                    }).show();
                return true;
            });
            folderGrid.addView(cell); shownCats++;
        }
        for (Folder f : folders()) folderGrid.addView(folderCell(f)); // own new folders same place, after the 4
        folderBox.setVisibility(View.VISIBLE);
    }
    // ---------- Control panel (Mono's own, customizable) ----------
    View controlBtn(String label, View.OnClickListener l) {
        TextView t = tv(label, 12, fg(), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(18), dp(8), dp(18));
        t.setBackground(ripple(box(panelStyle == 2 ? Color.rgb(17,17,17) : panelStyle == 1 ? Color.argb(18,255,255,255) : cardFill(), panelStyle == 2 ? Color.rgb(45,45,45) : cardStroke(), theme == 1 ? 8 : panelStyle == 2 ? 18 : 24)));
        t.setOnClickListener(l);
        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = 0; gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        gp.setMargins(dp(5), dp(5), dp(5), dp(5));
        t.setLayoutParams(gp);
        return t;
    }
    void openSettings(String action) {
        try { startActivity(new Intent(action)); }
        catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
    }
    void toggleTorch() {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            String id = cm.getCameraIdList()[0];
            torchOn = !torchOn;
            cm.setTorchMode(id, torchOn);
            Toast.makeText(this, "Torch " + (torchOn ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
        } catch (Exception e) { Toast.makeText(this, "Torch not available", Toast.LENGTH_SHORT).show(); }
    }
    void controlPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(10), dp(16), dp(16));
        sv.addView(body);
        TextView head = tv(storageText(), 12, dim(), true);
        body.addView(head);
        GridLayout g = new GridLayout(this); g.setColumnCount(3);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = dp(12); g.setLayoutParams(gp);
        g.addView(controlBtn("Wi-Fi", v -> openSettings(Settings.Panel.ACTION_WIFI)));
        g.addView(controlBtn("Mobile Data", v -> openSettings(Settings.ACTION_DATA_ROAMING_SETTINGS)));
        g.addView(controlBtn("Bluetooth", v -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)));
        g.addView(controlBtn("Torch", v -> toggleTorch()));
        g.addView(controlBtn("Airplane", v -> openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS)));
        g.addView(controlBtn("Location", v -> openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        g.addView(controlBtn("Do Not Disturb", v -> openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)));
        g.addView(controlBtn("Display", v -> openSettings(Settings.ACTION_DISPLAY_SETTINGS)));
        g.addView(controlBtn("Lock Screen", v -> openSettings(Settings.ACTION_SECURITY_SETTINGS)));
        g.addView(controlBtn("Sound", v -> openSettings(Settings.ACTION_SOUND_SETTINGS)));
        g.addView(controlBtn("Battery", v -> openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS)));
        g.addView(controlBtn("Hotspot", v -> openSettings("android.settings.TETHER_SETTINGS")));
        body.addView(g);
        // Brightness
        TextView bt = tv("BRIGHTNESS", 11, dim(), true);
        LinearLayout.LayoutParams btp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btp.topMargin = dp(18); bt.setLayoutParams(btp); body.addView(bt);
        SeekBar bright = new SeekBar(this); bright.setMax(255);
        try { bright.setProgress(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128)); } catch (Exception ignored) {}
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean user) {
                if (!user) return;
                if (Settings.System.canWrite(MainActivity.this)) {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(10, prog));
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                if (!Settings.System.canWrite(MainActivity.this)) {
                    Toast.makeText(MainActivity.this, "Allow Mono to change brightness (one time)", Toast.LENGTH_LONG).show();
                    try { startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
                }
            }
            public void onStopTrackingTouch(SeekBar s) {}
        });
        body.addView(bright);
        // Volume
        TextView vt = tv("MEDIA VOLUME", 11, dim(), true);
        LinearLayout.LayoutParams vtp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vtp.topMargin = dp(14); vt.setLayoutParams(vtp); body.addView(vt);
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        SeekBar vol = new SeekBar(this);
        if (am != null) { vol.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); vol.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC)); }
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean user) { if (user && am != null) am.setStreamVolume(AudioManager.STREAM_MUSIC, prog, 0); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        body.addView(vol);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(panelStyle == 2 ? "CONTROL  ●" : "◉ Control Panel").setView(sv).setPositiveButton("Done", null).show();
    }
    // ---------- Lock screen wallpaper ----------
    void applyLockWallpaper() {
        Bitmap bmp = currentWallpaper();
        if (bmp == null) bmp = builtinWallpaper(wallBuiltin);
        final Bitmap b = bmp;
        new Thread(() -> {
            try {
                WallpaperManager wm = WallpaperManager.getInstance(this);
                if (wallTarget == 1) wm.setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM);
                else if (wallTarget == 2) wm.setBitmap(b, null, true, WallpaperManager.FLAG_LOCK);
                else { wm.setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM); wm.setBitmap(b, null, true, WallpaperManager.FLAG_LOCK); }
                runOnUiThread(() -> Toast.makeText(this, "Wallpaper applied: " + (wallTarget==1?"Home":wallTarget==2?"Lock screen":"Home + Lock"), Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Wallpaper apply failed", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    void launch(App a) {
        hideKeyboard();
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            i.setComponent(new ComponentName(a.pkg, a.cls));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
        } catch (Exception e) {
            Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
            if (i != null) startActivity(i); else Toast.makeText(this, "Open failed", Toast.LENGTH_SHORT).show();
        }
    }

    void menu(App a) {
        boolean isPinned = pinned().contains(a.pkg);
        String[] items = {isPinned ? "Unpin" : "Pin to top", "Add to folder", "✥ Edit this app (move/rotate/size)", "App info", "Uninstall"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(a.label).setItems(items, (d, w) -> {
                    if (w == 0) {
                        Set<String> p = pinned();
                        if (isPinned) p.remove(a.pkg); else p.add(a.pkg);
                        prefs.edit().putStringSet("pinned", p).apply(); render();
                    } else if (w == 1) addToFolder(a);
                    else if (w == 2) { editMode = true; rebuild();
                        Toast.makeText(this, "Drag " + a.label + " anywhere · pinch = size/rotate · tap = sliders", Toast.LENGTH_LONG).show(); }
                    else if (w == 3) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
                    else startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)));
                }).show();
    }

    // ---------- Customize ----------
    LinearLayout optRow(LinearLayout parent, String title) {
        TextView t = tv(title, 11, dim(), true);
        t.setLetterSpacing(0.2f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(20); p.bottomMargin = dp(8); t.setLayoutParams(p);
        parent.addView(t);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        hsv.addView(row);
        parent.addView(hsv);
        return row;
    }
    TextView optChip(String s, boolean selected, View.OnClickListener l) {
        TextView t = tv((selected ? "● " : "") + s, 12, selected ? accent() : fg(), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(ripple(box(selected ? Color.argb(40, Color.red(accent()), Color.green(accent()), Color.blue(accent())) : cardFill(),
                selected ? accent() : cardStroke(), 22)));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, dp(8), 0); t.setLayoutParams(p);
        return t;
    }
    void customize() {
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(6), dp(20), dp(20));
        sv.addView(body);
        AlertDialog[] holder = new AlertDialog[1];
        Runnable refresh = () -> { rebuild(); if (holder[0] != null) holder[0].dismiss(); customize(); };
        LinearLayout rMode = optRow(body, "MODE (INSIDE LAUNCHER · NOVA STYLE SETTINGS)");
        rMode.addView(optChip("Normal · Nothing OS", mode==0, v -> { mode=0; save("mode",0); if(holder[0]!=null)holder[0].dismiss(); rebuild(); }));
        rMode.addView(optChip("> Command terminal", mode==1, v -> { mode=1; save("mode",1); if(holder[0]!=null)holder[0].dismiss(); rebuild(); }));
        rMode.addView(optChip("✥ Edit layout", editMode, v -> { mode=0; save("mode",0); editMode=true; if(holder[0]!=null)holder[0].dismiss(); rebuild(); }));
        rMode.addView(optChip("Reset layout", false, v -> { if(holder[0]!=null)holder[0].dismiss(); resetLayout(); }));
        rMode.addView(optChip("Overlay setup checklist", Settings.canDrawOverlays(this) && ClearService.instance!=null, v -> { if(holder[0]!=null)holder[0].dismiss(); overlaySetup(); }));

        LinearLayout r1 = optRow(body, "THEME");
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            r1.addView(optChip(THEME_NAMES[i], theme == i, v -> { theme = idx; save("theme", theme); refresh.run(); }));
        }
        LinearLayout r2 = optRow(body, "ACCENT COLOR");
        for (int i = 0; i < ACCENTS.length; i++) {
            final int idx = i;
            View sw = new View(this);
            int c = ACCENTS[i] == 0 ? accent() : ACCENTS[i];
            sw.setBackground(ripple(box(c, accentPref == ACCENTS[i] ? fg() : cardStroke(), 24)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(42), dp(42));
            p.setMargins(0, 0, dp(10), 0); sw.setLayoutParams(p);
            sw.setOnClickListener(v -> {
                accentPref = ACCENTS[idx]; save("accent", accentPref);
                iconCache.clear(); refresh.run();
                Toast.makeText(this, ACCENT_NAMES[idx] + " accent", Toast.LENGTH_SHORT).show();
            });
            r2.addView(sw);
        }
        LinearLayout r3 = optRow(body, "WALLPAPER");
        r3.addView(optChip("🖼 Gallery photo", wallMode == 1, v -> pickWallpaper(holder)));
        for (int i = 0; i < BUILTIN_WALLS.length; i++) {
            final int idx = i;
            r3.addView(optChip(BUILTIN_WALLS[i], wallMode == 2 && wallBuiltin == i, v -> {
                wallMode = 2; wallBuiltin = idx; wallBitmap = null;
                save("wallMode", 2); save("wallBuiltin", idx);
                applySystemWallpaper(builtinWallpaper(idx));
                refresh.run();
            }));
        }
        r3.addView(optChip("Remove", wallMode == 0, v -> {
            wallMode = 0; wallBitmap = null; save("wallMode", 0); refresh.run();
        }));
        TextView dimTitle = tv("WALLPAPER DARKNESS  " + wallDim + "%", 11, dim(), true);
        LinearLayout.LayoutParams dtp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtp.topMargin = dp(16); dimTitle.setLayoutParams(dtp);
        body.addView(dimTitle);
        SeekBar seek = new SeekBar(this);
        seek.setMax(85); seek.setProgress(wallDim);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int prog, boolean user) {
                wallDim = prog; dimTitle.setText("WALLPAPER DARKNESS  " + prog + "%");
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { save("wallDim", wallDim); rebuild(); }
        });
        body.addView(seek);

        LinearLayout r4 = optRow(body, "ICON STYLE");
        String[] iconModes = {"Black & White", "Original color", "Accent tint"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            r4.addView(optChip(iconModes[i], iconMode == i, v -> { iconMode = idx; save("iconMode", idx); iconCache.clear(); refresh.run(); }));
        }
        LinearLayout r5 = optRow(body, "ICON SHAPE");
        String[] shapes = {"Circle", "Squircle", "Square"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            r5.addView(optChip(shapes[i], iconShape == i, v -> { iconShape = idx; save("iconShape", idx); refresh.run(); }));
        }
        LinearLayout rRed = optRow(body, "RED TOUCH ON B&W APPS · HACKER VIBE");
        rRed.addView(optChip("Red touch " + (redTouch ? "ON" : "OFF"), redTouch, v -> { redTouch=!redTouch; saveB("redTouch",redTouch); iconCache.clear(); refresh.run(); }));
        int[] redLevels={15,35,60,90}; String[] redNames={"Intensity Low","Intensity Mid","Intensity High","Intensity Max"};
        for(int i=0;i<4;i++){final int lv=redLevels[i];
            rRed.addView(optChip(redNames[i], redTouch && redIntensity==lv, v->{redTouch=true;redIntensity=lv;saveB("redTouch",true);save("redIntensity",lv);iconCache.clear();refresh.run();}));}
        TextView redTitle=tv("RED INTENSITY  "+redIntensity+"%",11,dim(),true);
        LinearLayout.LayoutParams rtp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        rtp.topMargin=dp(14); redTitle.setLayoutParams(rtp); body.addView(redTitle);
        SeekBar redSeek=new SeekBar(this); redSeek.setMax(100); redSeek.setProgress(redIntensity);
        redSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar sb,int prog,boolean user){redIntensity=prog;redTitle.setText("RED INTENSITY  "+prog+"%");}
            public void onStartTrackingTouch(SeekBar sb){}
            public void onStopTrackingTouch(SeekBar sb){redTouch=redIntensity>0;saveB("redTouch",redTouch);save("redIntensity",redIntensity);iconCache.clear();rebuild();}
        });
        body.addView(redSeek);
        LinearLayout r6 = optRow(body, "COLUMNS");
        for (int c = 3; c <= 5; c++) {
            final int cc = c;
            r6.addView(optChip(c + " apps", cols == c, v -> { cols = cc; save("cols", cc); refresh.run(); }));
        }
        LinearLayout r7 = optRow(body, "SHOW / HIDE");
        r7.addView(optChip("App names " + (showLabels ? "ON" : "OFF"), showLabels, v -> { showLabels = !showLabels; saveB("labels", showLabels); refresh.run(); }));
        r7.addView(optChip("Clock " + (showClock ? "ON" : "OFF"), showClock, v -> { showClock = !showClock; saveB("clock", showClock); refresh.run(); }));
        LinearLayout r8 = optRow(body, "FOLDERS & SYSTEM");
        r8.addView(optChip("+ New folder", false, v -> { if (holder[0] != null) holder[0].dismiss(); newFolder(null); }));
        r8.addView(optChip("Set default launcher", false, v -> setDefault()));

        LinearLayout r9 = optRow(body, "TOP WIDGET");
        String[] widgetStyles = {"Glass", "Nothing", "Hacker", "Minimal"};
        for (int i = 0; i < 4; i++) { final int idx = i;
            r9.addView(optChip(widgetStyles[i], widgetStyle == i, v -> { widgetStyle = idx; save("widgetStyle", idx); refresh.run(); })); }
        r9.addView(optChip("Widget " + (showWidget ? "ON" : "OFF"), showWidget, v -> { showWidget = !showWidget; saveB("showWidget", showWidget); refresh.run(); }));
        LinearLayout r10 = optRow(body, "CONTROL BAR / SHUTTER");
        r10.addView(optChip("Panel button " + (showControl ? "ON" : "OFF"), showControl, v -> { showControl = !showControl; saveB("showControl", showControl); refresh.run(); }));
        r10.addView(optChip("Glass panel", panelStyle == 0, v -> { panelStyle = 0; save("panelStyle", 0); refresh.run(); }));
        r10.addView(optChip("Flat panel", panelStyle == 1, v -> { panelStyle = 1; save("panelStyle", 1); refresh.run(); }));
        r10.addView(optChip("Nothing panel", panelStyle == 2, v -> { panelStyle = 2; save("panelStyle", 2); refresh.run(); }));
        r10.addView(optChip("Open panel", false, v -> { if (holder[0] != null) holder[0].dismiss(); controlPanel(); }));
        LinearLayout r11 = optRow(body, "LOCK SCREEN + HOME WALLPAPER");
        String[] targets = {"Home + Lock", "Home only", "Lock only"};
        for (int i = 0; i < 3; i++) { final int idx = i;
            r11.addView(optChip(targets[i], wallTarget == i, v -> { wallTarget = idx; save("wallTarget", idx); refresh.run(); })); }
        r11.addView(optChip("Apply wallpaper now", false, v -> applyLockWallpaper()));
        r11.addView(optChip("Lock settings", false, v -> openSettings(Settings.ACTION_SECURITY_SETTINGS)));
        LinearLayout r12 = optRow(body, "HOME: FOLDERS & SIZE");
        r12.addView(optChip("4 folders " + (autoFolders ? "ON" : "OFF"), autoFolders, v -> { autoFolders = !autoFolders; saveB("autoFolders", autoFolders); refresh.run(); }));
        r12.addView(optChip("Search " + (showSearch ? "ON" : "OFF"), showSearch, v -> { showSearch = !showSearch; saveB("showSearch", showSearch); refresh.run(); }));
        r12.addView(optChip("Pinned " + (showPinned ? "ON" : "OFF"), showPinned, v -> { showPinned = !showPinned; saveB("showPinned", showPinned); refresh.run(); }));
        int[] iconSizes = {46, 54, 62};
        String[] iconSizeNames = {"Icon S", "Icon M", "Icon L"};
        for (int i = 0; i < 3; i++) { final int sz = iconSizes[i];
            r12.addView(optChip(iconSizeNames[i], iconSizePref == sz, v -> { iconSizePref = sz; save("iconSize", sz); refresh.run(); })); }
        int[] clockSizes = {48, 68, 84};
        String[] clockSizeNames = {"Clock S", "Clock M", "Clock L"};
        for (int i = 0; i < 3; i++) { final int sz = clockSizes[i];
            r12.addView(optChip(clockSizeNames[i], clockSizePref == sz, v -> { clockSizePref = sz; save("clockSize", sz); refresh.run(); })); }

        LinearLayout rc = optRow(body, "CLOCK (HOME + LOCK WALLPAPER)");
        String[] clockStyles = {"Nothing dot clock", "Minimal clock", "Hacker clock"};
        for (int i = 0; i < 3; i++) { final int idx = i;
            rc.addView(optChip(clockStyles[i], clockStyle == idx, v -> { clockStyle = idx; save("clockStyle", idx); refresh.run(); })); }
        rc.addView(optChip("Seconds " + (clockSeconds ? "ON" : "OFF"), clockSeconds, v -> { clockSeconds = !clockSeconds; saveB("clockSeconds", clockSeconds); refresh.run(); }));
        rc.addView(optChip("Clock " + (showClock ? "ON" : "OFF"), showClock, v -> { showClock = !showClock; saveB("clock", showClock); refresh.run(); }));
        TextView note = tv("v12: Clear All removed permanently. Dynamic Island top-e shudhu important activity (hotspot/torch/charging/music/call/notification/wifi/data/bluetooth/dnd/airplane) thakle ashbe, na hole lukano. Island position/size niche adjust kora jabe.  Play Store launcher-gulo overlay + accessibility permission niye upor theke nama shutter, volume bar ar lock screen bodlay — Mono-o ekhon shei route-ei kore. Niche OVERLAY SHUTTER / VOLUME / LOCK section theke ON korun, 2ta permission ekbar din. System PIN/fingerprint bypass hobe na, swipe up korle asol lock khulbe.", 11, dim(), false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(16); note.setLayoutParams(np); body.addView(note);

        LinearLayout rf = optRow(body, "FOLDER CUSTOMIZATION");
        String[] folderNames = {"Social","Chat","Media","Games"};
        for (String fn : folderNames) {
            boolean on = prefs.getBoolean("showFolder_" + fn, true);
            rf.addView(optChip(fn + " " + (on ? "ON" : "OFF"), on, v -> {
                prefs.edit().putBoolean("showFolder_" + fn, !on).apply(); refresh.run();
            }));
        }
        rf.addView(optChip("+ New folder", false, v -> { if (holder[0] != null) holder[0].dismiss(); newFolder(null); }));
        LinearLayout rf2 = optRow(body, "FOLDER SIZE");
        int[] folderSizes = {40, 46, 54};
        String[] folderSizeNames = {"Folder S", "Folder M", "Folder L"};
        for (int i = 0; i < 3; i++) { final int sz = folderSizes[i];
            rf2.addView(optChip(folderSizeNames[i], folderSizePref == sz, v -> { folderSizePref = sz; save("folderSize", sz); refresh.run(); })); }

        LinearLayout ro = optRow(body, "OVERLAY: SHUTTER / VOLUME / LOCK / ISLAND (v12)");
        ro.addView(optChip("Overlay " + (overlayEnabled ? "ON" : "OFF"), overlayEnabled, v -> {
            if (!overlayEnabled && !Settings.canDrawOverlays(this)) {
                if (holder[0] != null) holder[0].dismiss();
                overlaySetup();
                return;
            }
            overlayEnabled = !overlayEnabled; saveB("overlayEnabled", overlayEnabled);
            if (overlayEnabled) OverlayService.start(this); else OverlayService.stop(this);
            refresh.run();
        }));
        ro.addView(optChip("Top shutter " + (overlayShutter ? "ON" : "OFF"), overlayShutter, v -> {
            overlayShutter = !overlayShutter; saveB("overlayShutter", overlayShutter);
            refreshOverlayService(); refresh.run();
        }));
        ro.addView(optChip("Volume panel " + (overlayVolume ? "ON" : "OFF"), overlayVolume, v -> {
            overlayVolume = !overlayVolume; saveB("overlayVolume", overlayVolume);
            refreshOverlayService(); refresh.run(); // OFF removes the panel immediately (v11)
        }));
        ro.addView(optChip("Lock screen " + (overlayLock ? "ON" : "OFF"), overlayLock, v -> {
            overlayLock = !overlayLock; saveB("overlayLock", overlayLock);
            refreshOverlayService(); refresh.run();
        }));
        boolean islandOn = prefs.getBoolean("overlayIsland", true);
        ro.addView(optChip("Dynamic Island " + (islandOn ? "ON" : "OFF"), islandOn, v -> {
            prefs.edit().putBoolean("overlayIsland", !islandOn).apply();
            refreshOverlayService(); refresh.run();
        }));
        ro.addView(optChip("Island notifications", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }));
        ro.addView(optChip("Remove stuck overlays", false, v -> {
            if (ClearService.instance != null) ClearService.instance.forceRemoveOverlays();
            overlayEnabled = false; saveB("overlayEnabled", false);
            OverlayService.stop(this);
            Toast.makeText(this, "Stuck overlay removed. Overlay abar ON korun Customize theke", Toast.LENGTH_LONG).show();
            if (holder[0] != null) holder[0].dismiss();
        }));
        boolean interceptShade = prefs.getBoolean("overlayInterceptShade", true);
        ro.addView(optChip("Block system shade " + (interceptShade ? "ON" : "OFF"), interceptShade, v -> {
            prefs.edit().putBoolean("overlayInterceptShade", !interceptShade).apply(); refresh.run();
        }));
        LinearLayout ro2 = optRow(body, "OVERLAY SETUP & PREVIEW");
        ro2.addView(optChip("Setup permissions", Settings.canDrawOverlays(this) && ClearService.instance != null,
                v -> { if (holder[0] != null) holder[0].dismiss(); overlaySetup(); }));
        ro2.addView(optChip("Preview shutter", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (Settings.canDrawOverlays(this)) { saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
                handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showShutter(); }, 400);
            } else overlaySetup();
        }));
        ro2.addView(optChip("Preview volume", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (Settings.canDrawOverlays(this)) { saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
                handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showVolumePanel(android.media.AudioManager.STREAM_MUSIC); }, 400);
            } else overlaySetup();
        }));
        ro2.addView(optChip("Preview lock screen", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (Settings.canDrawOverlays(this)) { saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
                handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showLock(); }, 400);
            } else overlaySetup();
        }));


        LinearLayout ri = optRow(body, "DYNAMIC ISLAND ADJUST (TOP · ACTIVITY ONLY)");
        int islandSize = prefs.getInt("islandSize", 1);
        String[] islandSizes = {"Island S", "Island M", "Island L"};
        for (int i = 0; i < 3; i++) { final int idx = i;
            ri.addView(optChip(islandSizes[i], islandSize == idx, v -> {
                prefs.edit().putInt("islandSize", idx).apply();
                if (OverlayService.instance != null) OverlayService.instance.refreshIsland();
                refresh.run();
            })); }
        ri.addView(optChip("Island top reset", false, v -> {
            prefs.edit().putInt("islandY", 2).putInt("islandX", 0).apply();
            if (OverlayService.instance != null) OverlayService.instance.refreshIsland();
            refresh.run();
        }));
        TextView iyTitle = tv("ISLAND TOP DISTANCE  " + prefs.getInt("islandY", 2) + " dp", 11, dim(), true);
        LinearLayout.LayoutParams iyp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        iyp.topMargin = dp(14); iyTitle.setLayoutParams(iyp); body.addView(iyTitle);
        SeekBar iySeek = new SeekBar(this); iySeek.setMax(90); iySeek.setProgress(Math.max(0, Math.min(90, prefs.getInt("islandY", 2))));
        iySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int prog, boolean user) { iyTitle.setText("ISLAND TOP DISTANCE  " + prog + " dp"); }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                prefs.edit().putInt("islandY", sb.getProgress()).apply();
                if (OverlayService.instance != null) OverlayService.instance.refreshIsland();
            }
        });
        body.addView(iySeek);
        TextView ixTitle = tv("ISLAND LEFT / RIGHT  " + prefs.getInt("islandX", 0) + " dp", 11, dim(), true);
        LinearLayout.LayoutParams ixp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ixp.topMargin = dp(10); ixTitle.setLayoutParams(ixp); body.addView(ixTitle);
        SeekBar ixSeek = new SeekBar(this); ixSeek.setMax(240); ixSeek.setProgress(Math.max(0, Math.min(240, prefs.getInt("islandX", 0) + 120)));
        ixSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int prog, boolean user) { ixTitle.setText("ISLAND LEFT / RIGHT  " + (prog - 120) + " dp"); }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                prefs.edit().putInt("islandX", sb.getProgress() - 120).apply();
                if (OverlayService.instance != null) OverlayService.instance.refreshIsland();
            }
        });
        body.addView(ixSeek);

        LinearLayout rh = optRow(body, "HACKER CUSTOMIZATION");
        rh.addView(optChip("Matrix rain " + (hackerRain ? "ON" : "OFF"), hackerRain, v -> { hackerRain = !hackerRain; saveB("hackerRain", hackerRain); refresh.run(); }));
        rh.addView(optChip("Scanlines " + (hackerScan ? "ON" : "OFF"), hackerScan, v -> { hackerScan = !hackerScan; saveB("hackerScan", hackerScan); refresh.run(); }));
        rh.addView(optChip("Terminal text " + (hackerTerm ? "ON" : "OFF"), hackerTerm, v -> { hackerTerm = !hackerTerm; saveB("hackerTerm", hackerTerm); refresh.run(); }));
        rh.addView(optChip("Seconds clock " + (hackerSeconds ? "ON" : "OFF"), hackerSeconds, v -> { hackerSeconds = !hackerSeconds; saveB("hackerSeconds", hackerSeconds); refresh.run(); }));
        LinearLayout rh2 = optRow(body, "HACKER COLOR & RAIN DENSITY");
        String[] hcols = {"Green", "Cyan", "Amber", "Red"};
        for (int i = 0; i < 4; i++) { final int idx = i;
            rh2.addView(optChip(hcols[i], hackerColor == i, v -> { hackerColor = idx; save("hackerColor", idx); iconCache.clear(); refresh.run(); })); }
        String[] dens = {"Rain Low", "Rain Mid", "Rain High"};
        for (int i = 0; i < 3; i++) { final int idx = i;
            rh2.addView(optChip(dens[i], hackerDensity == i, v -> { hackerDensity = idx; save("hackerDensity", idx); refresh.run(); })); }
        LinearLayout rh3 = optRow(body, "SHUTTER");
        rh3.addView(optChip("Open shutter panel", false, v -> { if (holder[0] != null) holder[0].dismiss(); controlPanel(); }));

        holder[0] = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("✦ Customize Mono").setView(sv)
                .setPositiveButton("Done", null).show();
    }
    void refreshOverlayService() {
        // Direct call when the service is alive: an intent via startService
        // from background can be refused and toggles then never applied.
        if (OverlayService.instance != null) { OverlayService.instance.applyPrefs(); return; }
        if (overlayEnabled && Settings.canDrawOverlays(this)) OverlayService.start(this);
    }
    void overlaySetup() {
        boolean overlay = Settings.canDrawOverlays(this);
        boolean access = ClearService.instance != null;
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(8), dp(20), dp(16));
        sv.addView(body);
        AlertDialog[] holder = new AlertDialog[1];
        TextView intro = tv("System panel/lock Android replace korte dey na — Mono overlay upor theke / lock-e Nothing style-e ashbe. Niche 2ta permission ON kore test korun:", 12, dim(), false);
        body.addView(intro);
        LinearLayout r1 = optRow(body, "1 · DISPLAY OVER OTHER APPS  " + (overlay ? "ON ✓" : "OFF ✕"));
        r1.addView(optChip(overlay ? "✓ Allowed" : "Allow now", overlay, v -> {
            prefs.edit().putBoolean("pendingOverlaySetup", true).apply();
            if (holder[0] != null) holder[0].dismiss();
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }));
        LinearLayout r2 = optRow(body, "2 · ACCESSIBILITY · MONO LAUNCHER  " + (access ? "ON ✓" : "OFF ✕"));
        r2.addView(optChip(access ? "✓ ON" : "Open Accessibility", access, v -> {
            prefs.edit().putBoolean("pendingOverlaySetup", true).apply();
            if (holder[0] != null) holder[0].dismiss();
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }));
        boolean brightPerm = Settings.System.canWrite(this);
        LinearLayout rb = optRow(body, "BRIGHTNESS PERMISSION  " + (brightPerm ? "ON ✓" : "OFF ✕"));
        rb.addView(optChip(brightPerm ? "✓ Brightness allowed" : "Allow brightness control", brightPerm, v -> {
            prefs.edit().putBoolean("pendingOverlaySetup", true).apply();
            if (holder[0] != null) holder[0].dismiss();
            try { startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }));
        LinearLayout r3 = optRow(body, "3 · TURN ON + TEST");
        r3.addView(optChip("Overlay " + (overlayEnabled ? "ON" : "OFF"), overlayEnabled, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "Age step 1 Allow korun", Toast.LENGTH_LONG).show(); return; }
            overlayEnabled = !overlayEnabled; saveB("overlayEnabled", overlayEnabled);
            if (overlayEnabled) OverlayService.start(this); else OverlayService.stop(this);
            if (holder[0] != null) holder[0].dismiss(); overlaySetup();
        }));
        r3.addView(optChip("Test shutter", false, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this,"Step 1 age",Toast.LENGTH_SHORT).show(); return; }
            saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
            if (holder[0] != null) holder[0].dismiss();
            handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showShutter(); }, 450);
        }));
        r3.addView(optChip("Test lock", false, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this,"Step 1 age",Toast.LENGTH_SHORT).show(); return; }
            saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
            if (holder[0] != null) holder[0].dismiss();
            handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showLock(); }, 450);
        }));
        r3.addView(optChip("Test volume", false, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this,"Step 1 age",Toast.LENGTH_SHORT).show(); return; }
            saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
            if (holder[0] != null) holder[0].dismiss();
            handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showVolumePanel(AudioManager.STREAM_MUSIC); }, 450);
        }));
        TextView note2 = tv("Setup shesh hole: jekono app theke ekdom upor theke swipe down = Mono shutter · volume button = Mono volume · screen lock/on = Mono lock (swipe up = asol PIN/fingerprint).", 11, dim(), false);
        LinearLayout.LayoutParams n2p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        n2p.topMargin = dp(16); note2.setLayoutParams(n2p); body.addView(note2);
        holder[0] = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Overlay setup checklist").setView(sv)
                .setPositiveButton("Done", null).show();
    }
    void pickWallpaper(AlertDialog[] holder) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            if (holder != null && holder[0] != null) holder[0].dismiss();
            startActivityForResult(i, 11);
        } catch (Exception e) {
            Toast.makeText(this, "Gallery open failed", Toast.LENGTH_SHORT).show();
        }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 11 && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            wallUri = uri.toString(); wallMode = 1; wallBitmap = null;
            prefs.edit().putString("wallUri", wallUri).putInt("wallMode", 1).apply();
            Bitmap bmp = currentWallpaper();
            if (bmp != null) applySystemWallpaper(bmp);
            rebuild();
            Toast.makeText(this, "Custom wallpaper set", Toast.LENGTH_SHORT).show();
        }
    }
    void applySystemWallpaper(Bitmap bmp) {
        new Thread(() -> {
            try {
                WallpaperManager wm = WallpaperManager.getInstance(this);
                if (wallTarget == 1) wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM);
                else if (wallTarget == 2) wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK);
                else { wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM); wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK); }
            } catch (Exception ignored) {}
        }).start();
    }

    // ---------- v9 free-form layout editor ----------
    JSONObject transforms() {
        try { return new JSONObject(prefs.getString("transforms", "{}")); } catch (Exception e) { return new JSONObject(); }
    }
    float[] transformOf(String key) {
        float[] d = {0,0,1,1,0,0,0}; // x,y,scale,height,rotate,bend,z(stack order)
        try {
            JSONArray a = transforms().optJSONArray(key);
            if (a != null) for (int i=0;i<Math.min(7,a.length());i++) d[i]=(float)a.optDouble(i,d[i]);
        } catch (Exception ignored) {}
        return d;
    }
    void saveTransform(String key, float[] t) {
        try {
            JSONObject o = transforms(); JSONArray a = new JSONArray();
            for (float v : t) a.put((double)v);
            o.put(key, a);
            prefs.edit().putString("transforms", o.toString()).apply();
        } catch (Exception ignored) {}
    }
    void applyTransform(View v, String key) {
        if (v == null) return;
        float[] t = transformOf(key);
        float tx = Math.max(-600f, Math.min(600f, t[0])), ty = Math.max(-900f, Math.min(900f, t[1]));
        float sc = Math.max(0.3f, Math.min(3f, t[2])), ht = Math.max(0.3f, Math.min(3f, t[3]));
        float rot = Math.max(-180f, Math.min(180f, t[4])), bend = Math.max(-60f, Math.min(60f, t[5]));
        v.setTranslationX(dp(Math.round(tx))); v.setTranslationY(dp(Math.round(ty)));
        v.setScaleX(sc); v.setScaleY(sc*ht);
        v.setRotation(rot); v.setRotationY(bend); v.setCameraDistance(dp(900));
        v.setElevation(dp(Math.round(Math.max(0, Math.min(40, t[6])))));
        v.setTranslationZ(dp(Math.round(Math.max(0, Math.min(40, t[6])))));
    }
    void resetLayout() {
        prefs.edit().remove("transforms").apply();
        Toast.makeText(this, "Layout reset", Toast.LENGTH_SHORT).show();
        rebuild();
    }
    void makeEditable(View v, String key, String label) {
        v.setBackground(box(Color.argb(34,255,45,32), accent(), 16));
        final float[] st = new float[10]; // downX,downY,startTx,startTy,pinchDist,startScale,pinchAngle,startRot,lastX,lastY
        final boolean[] moved = {false};
        final boolean[] pinching = {false};
        v.setOnTouchListener((view, e) -> {
            int action = e.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                st[0]=e.getRawX(); st[1]=e.getRawY(); st[8]=e.getRawX(); st[9]=e.getRawY();
                float[] t=transformOf(key); st[2]=t[0]; st[3]=t[1]; moved[0]=false; pinching[0]=false;
                view.bringToFront();
                if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            } else if (action == android.view.MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() >= 2) {
                pinching[0]=true; moved[0]=true;
                float dx=e.getX(1)-e.getX(0), dy=e.getY(1)-e.getY(0);
                st[4]=(float)Math.hypot(dx,dy);
                st[6]=(float)Math.toDegrees(Math.atan2(dy,dx));
                float[] t=transformOf(key); st[5]=t[2]; st[7]=t[4];
                view.bringToFront();
                return true;
            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                float density=getResources().getDisplayMetrics().density;
                if (pinching[0] && e.getPointerCount() >= 2) {
                    float dx=e.getX(1)-e.getX(0), dy=e.getY(1)-e.getY(0);
                    float dist=(float)Math.hypot(dx,dy);
                    float ang=(float)Math.toDegrees(Math.atan2(dy,dx));
                    float[] t=transformOf(key);
                    if (st[4] > 10) t[2]=Math.max(0.4f, Math.min(2.4f, st[5]*dist/st[4]));
                    float da=ang-st[6];
                    while (da > 180) da -= 360; while (da < -180) da += 360;
                    t[4]=st[7]+da;
                    saveTransform(key,t); applyTransform(view,key);
                    return true;
                }
                float dx=(e.getRawX()-st[0])/density;
                float dy=(e.getRawY()-st[1])/density;
                if (Math.abs(dx)+Math.abs(dy) > 5) moved[0]=true;
                if (moved[0]) {
                    float[] t=transformOf(key); t[0]=st[2]+dx; t[1]=st[3]+dy;
                    // stacking: dragged item comes above neighbours and stays there
                    int z=prefs.getInt("layoutZ",0)+1; prefs.edit().putInt("layoutZ",z).apply();
                    t[6]=Math.min(40, 4 + (z % 30));
                    saveTransform(key,t); applyTransform(view,key); view.bringToFront();
                }
                return true;
            } else if (action == android.view.MotionEvent.ACTION_POINTER_UP) {
                // after pinch, re-anchor drag so item does not jump
                st[0]=e.getRawX(); st[1]=e.getRawY();
                float[] t=transformOf(key); st[2]=t[0]; st[3]=t[1];
                pinching[0]=false;
                return true;
            } else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(false);
                if (!moved[0] && action == android.view.MotionEvent.ACTION_UP) transformDialog(view, key, label);
                pinching[0]=false;
                return true;
            }
            return true;
        });
    }
    void transformDialog(View target, String key, String label) {
        if (target == null) { Toast.makeText(this,"Item not on screen",Toast.LENGTH_SHORT).show(); return; }
        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(20),dp(8),dp(20),dp(16));
        sv.addView(body);
        HorizontalScrollView qh=new HorizontalScrollView(this); qh.setHorizontalScrollBarEnabled(false);
        LinearLayout qa=new LinearLayout(this);
        qa.addView(chip("⟲ -15°", v->{ float[] t=transformOf(key); t[4]-=15; saveTransform(key,t); applyTransform(target,key); }));
        qa.addView(chip("⟳ +15°", v->{ float[] t=transformOf(key); t[4]+=15; saveTransform(key,t); applyTransform(target,key); }));
        qa.addView(chip("Straight 0°", v->{ float[] t=transformOf(key); t[4]=0; t[5]=0; saveTransform(key,t); applyTransform(target,key); }));
        qa.addView(chip("Bigger +", v->{ float[] t=transformOf(key); t[2]=Math.min(2.4f,t[2]+0.15f); saveTransform(key,t); applyTransform(target,key); }));
        qa.addView(chip("Smaller −", v->{ float[] t=transformOf(key); t[2]=Math.max(0.4f,t[2]-0.15f); saveTransform(key,t); applyTransform(target,key); }));
        qa.addView(chip("⬆ Bring front", v->{ float[] t=transformOf(key); t[6]=40; saveTransform(key,t); applyTransform(target,key); target.bringToFront(); }));
        qa.addView(chip("⬇ Send back", v->{ float[] t=transformOf(key); t[6]=0; saveTransform(key,t); applyTransform(target,key); }));
        qh.addView(qa); body.addView(qh);
        String[] names = {"SIZE (choto/boro)", "HEIGHT (lomba)", "ROTATE (ghorao)", "BEND (baka)", "MOVE X (left/right)", "MOVE Y (up/down)"};
        int[] mins = {50,50,-180,-60,-320,-700};
        int[] maxs = {220,240,180,60,320,700};
        for (int i=0;i<names.length;i++) {
            final int idx=i;
            float[] t0=transformOf(key);
            int cur = idx==0?Math.round(t0[2]*100):idx==1?Math.round(t0[3]*100):Math.round(t0[idx==2?4:idx==3?5:idx==4?0:1]);
            TextView title = tv(names[i]+"  "+cur, 11, dim(), true); title.setLetterSpacing(0.15f);
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin=dp(14); title.setLayoutParams(tp); body.addView(title);
            SeekBar sb=new SeekBar(this); sb.setMax(maxs[i]-mins[i]); sb.setProgress(cur-mins[i]);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int prog,boolean user){
                    int val=prog+mins[idx]; title.setText(names[idx]+"  "+val);
                    float[] t=transformOf(key);
                    if(idx==0)t[2]=val/100f; else if(idx==1)t[3]=val/100f; else if(idx==2)t[4]=val;
                    else if(idx==3)t[5]=val; else if(idx==4)t[0]=val; else t[1]=val;
                    saveTransform(key,t); applyTransform(target,key);
                }
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
            });
            body.addView(sb);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Edit · " + label).setView(sv)
            .setPositiveButton("Save", null)
            .setNeutralButton("Reset item", (d,w)->{ saveTransform(key,new float[]{0,0,1,1,0,0,0}); applyTransform(target,key); })
            .show();
    }

    // ---------- v9 Command Mode (terminal) ----------
    TextView cmdOut; EditText cmdIn; ScrollView cmdScroll; int cmdHistPos=-1;
    void buildCommandUi() {
        getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK);
        LinearLayout frame=new LinearLayout(this); frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackgroundColor(Color.BLACK); frame.setPadding(dp(18),dp(28),dp(18),dp(16));
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand=tv("> MONO COMMAND",15,Color.rgb(0,255,90),true); brand.setTypeface(Typeface.MONOSPACE); brand.setLetterSpacing(0.15f);
        top.addView(brand); top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        TextView batt=tv(batteryText(),12,Color.rgb(160,160,160),true); batt.setTypeface(Typeface.MONOSPACE); top.addView(batt);
        TextView normal=tv("NORMAL ●",11,Color.WHITE,true); normal.setPadding(dp(14),dp(9),dp(14),dp(9));
        normal.setBackground(box(Color.rgb(20,20,20),Color.rgb(50,50,50),20));
        LinearLayout.LayoutParams nlp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin=dp(10); normal.setLayoutParams(nlp);
        normal.setOnClickListener(v->{mode=0;save("mode",0);rebuild();});
        top.addView(normal); frame.addView(top);
        TextView time=tv(new SimpleDateFormat("h:mm a",Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH)+"  ·  TYPE /help",11,Color.rgb(140,140,140),true);
        time.setTypeface(Typeface.MONOSPACE); time.setLetterSpacing(0.2f);
        LinearLayout.LayoutParams tip=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        tip.topMargin=dp(8); time.setLayoutParams(tip); frame.addView(time);
        cmdScroll=new ScrollView(this);
        cmdOut=tv("",13,Color.rgb(220,220,220),false); cmdOut.setTypeface(Typeface.MONOSPACE); cmdOut.setLineSpacing(dp(4),1f);
        cmdOut.setPadding(dp(14),dp(14),dp(14),dp(14));
        cmdOut.setBackground(box(Color.rgb(10,10,10),Color.rgb(38,38,38),18));
        cmdScroll.addView(cmdOut);
        LinearLayout.LayoutParams csp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1);
        csp.topMargin=dp(16); cmdScroll.setLayoutParams(csp); frame.addView(cmdScroll);
        HorizontalScrollView hsv=new HorizontalScrollView(this); hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout quick=new LinearLayout(this);
        String[] qs={"/help","/apps","/folder social","/theme hacker","/edit","/customize","/clear"};
        for(String q:qs){ TextView c=chip(q,v->runCommand(q)); quick.addView(c); }
        hsv.addView(quick);
        LinearLayout.LayoutParams qlp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.topMargin=dp(12); hsv.setLayoutParams(qlp); frame.addView(hsv);
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin=dp(10); row.setLayoutParams(rlp);
        cmdIn=new EditText(this); cmdIn.setHint("/open whatsapp"); cmdIn.setHintTextColor(Color.rgb(110,110,110));
        cmdIn.setTextColor(Color.rgb(0,255,90)); cmdIn.setTypeface(Typeface.MONOSPACE); cmdIn.setSingleLine(true);
        cmdIn.setPadding(dp(16),dp(14),dp(16),dp(14)); cmdIn.setBackground(box(Color.rgb(14,14,14),Color.rgb(45,45,45),22));
        cmdIn.setOnEditorActionListener((v,a,e)->{runCommand(cmdIn.getText().toString());return true;});
        row.addView(cmdIn,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
        TextView up=tv("↑",16,Color.WHITE,true); up.setGravity(Gravity.CENTER); up.setPadding(dp(14),dp(12),dp(14),dp(12));
        up.setBackground(box(Color.rgb(20,20,20),Color.rgb(50,50,50),20));
        LinearLayout.LayoutParams upl=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        upl.leftMargin=dp(8); up.setLayoutParams(upl);
        up.setOnClickListener(v->{
            String[] h=prefs.getString("cmdHistory","").split("\n");
            if(h.length==0||h[0].isEmpty())return;
            cmdHistPos=cmdHistPos<0?h.length-1:Math.max(0,cmdHistPos-1);
            cmdIn.setText(h[cmdHistPos]); cmdIn.setSelection(cmdIn.getText().length());
        });
        row.addView(up);
        TextView run=tv("RUN",12,Color.BLACK,true); run.setGravity(Gravity.CENTER); run.setPadding(dp(18),dp(14),dp(18),dp(14));
        run.setBackground(box(Color.rgb(0,255,90),0,20));
        LinearLayout.LayoutParams runp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        runp.leftMargin=dp(8); run.setLayoutParams(runp);
        run.setOnClickListener(v->runCommand(cmdIn.getText().toString()));
        row.addView(run); frame.addView(row);
        setContentView(frame);
        cmdPrint("MONO COMMAND v10\nType /help — e.g. /open whatsapp · /apps · /folder games\n");
        tick();
    }
    void cmdPrint(String s){
        if(cmdOut==null)return;
        cmdOut.setText(cmdOut.getText()+s+"\n");
        if(cmdScroll!=null)cmdScroll.post(()->cmdScroll.fullScroll(View.FOCUS_DOWN));
    }
    App findApp(String q){
        q=q.trim().toLowerCase(Locale.ENGLISH); if(q.isEmpty())return null;
        for(App a:apps)if(a.label.toLowerCase(Locale.ENGLISH).equals(q))return a;
        for(App a:apps)if(a.label.toLowerCase(Locale.ENGLISH).contains(q)||a.pkg.toLowerCase(Locale.ENGLISH).contains(q))return a;
        return null;
    }
    void runCommand(String raw){
        String cmd=raw==null?"":raw.trim(); if(cmd.isEmpty())return;
        String hist=prefs.getString("cmdHistory","");
        prefs.edit().putString("cmdHistory",(hist.isEmpty()?cmd:hist+"\n"+cmd)).apply();
        cmdHistPos=-1;
        if(cmdIn!=null)cmdIn.setText("");
        cmdPrint("azad@mono:~$ "+cmd);
        String c=cmd.startsWith("/")?cmd.substring(1):cmd;
        String[] parts=c.split("\\s+",2);
        String op=parts[0].toLowerCase(Locale.ENGLISH);
        String arg=parts.length>1?parts[1].trim():"";
        switch(op){
            case "help":
                cmdPrint("/apps  /open <app>  /search <text>\n/folder social|chat|media|games\n/pin <app>  /unpin <app>\n/theme nothing|hacker|glass|paper\n/mode normal  /edit  /customize\n/shutter  /lock  /volume\n/red on|off|0-100  /time  /battery  /clear");
                break;
            case "apps": {
                StringBuilder sb=new StringBuilder();
                for(App a:apps)sb.append("• ").append(a.label).append("\n");
                cmdPrint(apps.size()+" apps:\n"+sb.toString().trim());
                break; }
            case "open": { App a=findApp(arg); if(a==null)cmdPrint("not found: "+arg); else {cmdPrint("opening "+a.label+"…"); launch(a);} break; }
            case "search": { mode=0;save("mode",0);rebuild(); handler.postDelayed(()->{ if(search!=null){search.setText(arg);search.requestFocus();} },250); break; }
            case "folder": {
                String name=arg.isEmpty()?"Social":arg.substring(0,1).toUpperCase(Locale.ENGLISH)+arg.substring(1).toLowerCase(Locale.ENGLISH);
                Folder f=new Folder(); f.name=name;
                for(App a:apps)if(categoryOf(a).equals(name))f.pkgs.add(a.pkg);
                if(f.pkgs.isEmpty())cmdPrint("folder empty/not found: "+name+" (social/chat/media/games)");
                else openFolder(f);
                break; }
            case "pin": case "unpin": {
                App a=findApp(arg); if(a==null){cmdPrint("not found: "+arg);break;}
                Set<String> p=pinned();
                if(op.equals("pin"))p.add(a.pkg); else p.remove(a.pkg);
                prefs.edit().putStringSet("pinned",p).apply();
                cmdPrint((op.equals("pin")?"pinned ":"unpinned ")+a.label);
                break; }
            case "theme": {
                String[] tn={"nothing","hacker","glass","paper"}; int idx=-1;
                for(int i=0;i<4;i++)if(tn[i].equals(arg.toLowerCase(Locale.ENGLISH)))idx=i;
                if(idx<0)cmdPrint("theme: nothing|hacker|glass|paper");
                else{theme=idx;save("theme",theme);cmdPrint("theme = "+THEME_NAMES[idx]);rebuild();}
                break; }
            case "mode": mode=0;save("mode",0);rebuild(); break;
            case "normal": mode=0;save("mode",0);rebuild(); break;
            case "edit": mode=0;save("mode",0);editMode=true;rebuild(); break;
            case "customize": customize(); break;
            case "clear": if(cmdOut!=null)cmdOut.setText(""); break;
            case "clearall": cmdPrint("Clear All removed in v12"); break;
            case "red": {
                if(arg.equalsIgnoreCase("off")){redTouch=false;saveB("redTouch",false);}
                else if(arg.equalsIgnoreCase("on")||arg.isEmpty()){redTouch=true;saveB("redTouch",true);}
                else{try{redIntensity=Math.max(0,Math.min(100,Integer.parseInt(arg)));redTouch=redIntensity>0;save("redIntensity",redIntensity);saveB("redTouch",redTouch);}catch(Exception e){cmdPrint("/red on|off|0-100");break;}}
                iconCache.clear(); cmdPrint("red touch "+(redTouch?"ON":"OFF")+" · intensity "+redIntensity+"%");
                break; }
            case "time": cmdPrint(new SimpleDateFormat("h:mm a · EEE dd MMM yyyy",Locale.ENGLISH).format(new Date())); break;
            case "battery": cmdPrint("Battery "+batteryText()); break;
            case "shutter": case "lock": case "volume": {
                if(!Settings.canDrawOverlays(this)){cmdPrint("overlay permission OFF — /customize → Overlay setup checklist");break;}
                saveB("overlayEnabled",true);overlayEnabled=true;OverlayService.start(this);
                handler.postDelayed(()->{ if(OverlayService.instance!=null){
                    if(op.equals("shutter"))OverlayService.instance.showShutter();
                    else if(op.equals("lock"))OverlayService.instance.showLock();
                    else OverlayService.instance.showVolumePanel(AudioManager.STREAM_MUSIC);
                }},450);
                break; }
            default: cmdPrint("unknown command — /help");
        }
    }


    // ---------- v10 Nothing dot-matrix text (Ndot-like, drawn, no font file) ----------
    class DotTextView extends View {
        String text; int color; int heightPx; boolean center;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        DotTextView(Context c, String text, int color, int heightPx, boolean center) {
            super(c); this.text = text == null ? "" : text.toUpperCase(Locale.ENGLISH);
            this.color = color; this.heightPx = heightPx; this.center = center;
        }
        void setText(String t) { text = t == null ? "" : t.toUpperCase(Locale.ENGLISH); requestLayout(); invalidate(); }
        String shown() {
            String t = text.replaceAll("[^A-Z0-9 \\./>\\-\\+:_]", " ").trim();
            if (center && t.length() > 13) t = t.substring(0, 12).trim() + ".";
            return t.isEmpty() ? " " : t;
        }
        protected void onMeasure(int wSpec, int hSpec) {
            String t = shown();
            int cols = t.length() * 6 - 1;
            float spacing = heightPx / 7f;
            int wantW = Math.round(cols * spacing);
            int avail = MeasureSpec.getSize(wSpec);
            int modeW = MeasureSpec.getMode(wSpec);
            int w = (modeW == MeasureSpec.UNSPECIFIED || avail <= 0) ? wantW : Math.min(avail, Math.max(wantW, avail));
            if (center && modeW != MeasureSpec.UNSPECIFIED && avail > 0) w = avail;
            setMeasuredDimension(Math.max(1, w), heightPx);
        }
        protected void onDraw(Canvas c) {
            String t = shown();
            int cols = t.length() * 6 - 1;
            float spacing = Math.min(heightPx / 7f, getWidth() / Math.max(1f, cols));
            float totalW = cols * spacing;
            float x0 = center ? (getWidth() - totalW) / 2f : 0;
            float y0 = (getHeight() - spacing * 7) / 2f;
            for (int i = 0; i < t.length(); i++) {
                String[] pat = dotPattern(t.charAt(i));
                for (int row = 0; row < 7; row++) for (int col = 0; col < 5; col++) {
                    boolean lit = pat[row].charAt(col) == '1';
                    if (!lit) continue;
                    p.setColor(color);
                    c.drawCircle(x0 + (i * 6 + col) * spacing + spacing / 2f,
                            y0 + row * spacing + spacing / 2f, spacing * 0.36f, p);
                }
            }
        }
    }
    static String[] dotPattern(char ch) {
        switch (ch) {
            case 'A': return new String[]{"01110","10001","10001","11111","10001","10001","10001"};
            case 'B': return new String[]{"11110","10001","10001","11110","10001","10001","11110"};
            case 'C': return new String[]{"01110","10001","10000","10000","10000","10001","01110"};
            case 'D': return new String[]{"11100","10010","10001","10001","10001","10010","11100"};
            case 'E': return new String[]{"11111","10000","10000","11110","10000","10000","11111"};
            case 'F': return new String[]{"11111","10000","10000","11110","10000","10000","10000"};
            case 'G': return new String[]{"01110","10001","10000","10111","10001","10001","01111"};
            case 'H': return new String[]{"10001","10001","10001","11111","10001","10001","10001"};
            case 'I': return new String[]{"01110","00100","00100","00100","00100","00100","01110"};
            case 'J': return new String[]{"00111","00010","00010","00010","00010","10010","01100"};
            case 'K': return new String[]{"10001","10010","10100","11000","10100","10010","10001"};
            case 'L': return new String[]{"10000","10000","10000","10000","10000","10000","11111"};
            case 'M': return new String[]{"10001","11011","10101","10101","10001","10001","10001"};
            case 'N': return new String[]{"10001","11001","10101","10011","10001","10001","10001"};
            case 'O': return new String[]{"01110","10001","10001","10001","10001","10001","01110"};
            case 'P': return new String[]{"11110","10001","10001","11110","10000","10000","10000"};
            case 'Q': return new String[]{"01110","10001","10001","10001","10101","10010","01101"};
            case 'R': return new String[]{"11110","10001","10001","11110","10100","10010","10001"};
            case 'S': return new String[]{"01111","10000","10000","01110","00001","00001","11110"};
            case 'T': return new String[]{"11111","00100","00100","00100","00100","00100","00100"};
            case 'U': return new String[]{"10001","10001","10001","10001","10001","10001","01110"};
            case 'V': return new String[]{"10001","10001","10001","10001","10001","01010","00100"};
            case 'W': return new String[]{"10001","10001","10001","10101","10101","11011","10001"};
            case 'X': return new String[]{"10001","01010","00100","00100","00100","01010","10001"};
            case 'Y': return new String[]{"10001","10001","01010","00100","00100","00100","00100"};
            case 'Z': return new String[]{"11111","00001","00010","00100","01000","10000","11111"};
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
            case '.': return new String[]{"00000","00000","00000","00000","00000","01100","01100"};
            case '-': return new String[]{"00000","00000","00000","01110","00000","00000","00000"};
            case '/': return new String[]{"00001","00010","00010","00100","01000","01000","10000"};
            case '>': return new String[]{"10000","01000","00100","00010","00100","01000","10000"};
            case '+': return new String[]{"00000","00100","00100","01110","00100","00100","00000"};
            case ':': return new String[]{"00000","01100","01100","00000","01100","01100","00000"};
            case '_': return new String[]{"00000","00000","00000","00000","00000","00000","11111"};
            default: return new String[]{"00000","00000","00000","00000","00000","00000","00000"};
        }
    }

    // ---------- v9 real dot-matrix clock ----------
    class DotClockView extends View {
        String text="12:00"; int on=Color.WHITE, off=Color.rgb(42,42,42), acc=Color.rgb(255,45,32);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        DotClockView(Context c){super(c);}
        void setColors(int on,int off,int acc){this.on=on;this.off=off;this.acc=acc;invalidate();}
        void setTime(String t){ if(!t.equals(text)){text=t;requestLayout();invalidate();} }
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
            int w=MeasureSpec.getSize(wSpec);
            int cols=text.length()*6-1;
            float spacing=w/Math.max(1,cols);
            int h=Math.round(spacing*7);
            setMeasuredDimension(w,h);
        }
        protected void onDraw(Canvas c){
            int cols=text.length()*6-1;
            float spacing=getWidth()/Math.max(1f,cols);
            float rOn=spacing*0.38f, rOff=spacing*0.13f;
            for(int i=0;i<text.length();i++){
                String[] pat=pattern(text.charAt(i));
                for(int row=0;row<7;row++)for(int col=0;col<5;col++){
                    float x=(i*6+col)*spacing+spacing/2f, y=row*spacing+spacing/2f;
                    boolean lit=pat[row].charAt(col)=='1';
                    p.setColor(lit?(text.charAt(i)==':'?acc:on):off);
                    c.drawCircle(x,y,lit?rOn:rOff,p);
                }
            }
        }
    }

    class RainView extends View {
        Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
        java.util.Random rnd = new java.util.Random(7);
        int[] drops; String chars = "01<>/{}[]#$%&*+=;:MONOAZAD";
        RainView(Context c) { super(c); rp.setTypeface(Typeface.MONOSPACE); rp.setTextSize(dp(15)); setClickable(false); }
        protected void onDraw(Canvas c) {
            int colW = dp(hackerDensity == 0 ? 34 : hackerDensity == 2 ? 18 : 25);
            int colsN = Math.max(1, getWidth() / colW);
            if (drops == null || drops.length != colsN) { drops = new int[colsN]; for (int i = 0; i < colsN; i++) drops[i] = rnd.nextInt(Math.max(1, getHeight())); }
            int base = hackerFg();
            for (int i = 0; i < colsN; i++) {
                for (int j = 0; j < 7; j++) {
                    int y = drops[i] - j * dp(19);
                    if (y < 0 || y > getHeight()) continue;
                    rp.setColor(Color.argb(Math.max(12, 120 - j * 17), Color.red(base), Color.green(base), Color.blue(base)));
                    c.drawText(String.valueOf(chars.charAt(rnd.nextInt(chars.length()))), i * colW + dp(4), y, rp);
                }
                drops[i] += dp(19);
                if (drops[i] - 7 * dp(19) > getHeight()) drops[i] = rnd.nextInt(dp(120));
            }
            postInvalidateDelayed(140);
        }
    }
    void setDefault() {
        try {
            RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 7);
                return;
            }
            if (rm != null && rm.isRoleHeld(RoleManager.ROLE_HOME)) { Toast.makeText(this, "Already default launcher", Toast.LENGTH_SHORT).show(); return; }
        } catch (Exception ignored) {}
        try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
        catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }
}
