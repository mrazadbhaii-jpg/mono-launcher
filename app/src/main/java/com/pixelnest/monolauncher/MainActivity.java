package com.pixelnest.monolauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.view.HapticFeedbackConstants;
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
    boolean showLabels, showClock, showWidget, autoFolders, showSearch, showPinned;
    boolean hackerRain, hackerScan, hackerTerm, hackerSeconds;
    int clockStyle; boolean clockSeconds;
    boolean overlayEnabled, overlayShutter, overlayVolume, overlayLock;
    int mode; boolean editMode=false;
    boolean redTouch; int redIntensity;
    boolean nothingLanguage, azSections, batterySaver; int azStyle, labelSizePref, volumeSizePref; String azFilter="";
    boolean showRecent, showDock, haptics, launchAnim; int sortMode; long lastWidgetTap=0; App firstSearchApp;
    LinearLayout recentBox; GridLayout recentRow;
    LinearLayout allAppsBox;
    DotClockView dotClock; DotTextView ampmTv;
    int folderSizePref;
    int hackerColor, hackerDensity;
    boolean searchOpen = false;
    String appsSignature = ""; String lastRenderKey = ""; long lastLoadAt = 0;
    LinearLayout searchBox;
    LinearLayout homeNotifBox; String lastHomeNotifJson="";
    SharedPreferences.OnSharedPreferenceChangeListener notifPrefListener;
    String wallUri = "";
    SharedPreferences prefs;
    LinearLayout root, pinnedBox, folderBox, autoBox;
    GridLayout grid, folderGrid, autoGrid, pinnedRow;
    TextView clock; DotTextView dateTv, batteryTv;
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
        // v18: all launcher text in Nothing dot/mono style
        return Typeface.create(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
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

    boolean notificationAccessEnabled() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            if (flat == null) return false;
            String me = new ComponentName(this, LockNotificationListener.class).flattenToString();
            String shortMe = getPackageName() + "/.LockNotificationListener";
            return flat.contains(me) || flat.contains(shortMe) || flat.contains(getPackageName());
        } catch (Exception e) { return false; }
    }
    void requestNotificationRebind() {
        if (!notificationAccessEnabled()) return;
        try { android.service.notification.NotificationListenerService.requestRebind(
                new ComponentName(this, LockNotificationListener.class)); } catch (Exception ignored) {}
    }
    void openNotificationAccess() {
        try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
        catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
    }
    void renderHomeNotifications() {
        // Notifications feature removed/off at user request.
        if (homeNotifBox != null) { homeNotifBox.removeAllViews(); homeNotifBox.setVisibility(View.GONE); }
        if (prefs != null && prefs.getBoolean("lockNotifsOn", true)) prefs.edit().putBoolean("lockNotifsOn", false).remove("lockNotifs").apply();
        return;
        /* disabled notification rendering
        if (homeNotifBox == null || prefs == null) return;
        String json = prefs.getString("lockNotifs", "[]");
        boolean access = notificationAccessEnabled();
        String key = access + "|" + prefs.getBoolean("lockNotifsOn", true) + "|" + json;
        if (key.equals(lastHomeNotifJson)) return;
        lastHomeNotifJson = key;
        homeNotifBox.removeAllViews();
        if (!prefs.getBoolean("lockNotifsOn", true)) { homeNotifBox.setVisibility(View.GONE); return; }
        homeNotifBox.setVisibility(View.VISIBLE);
        TextView title = tv("● NOTIFICATIONS", 10, accent(), true);
        title.setLetterSpacing(0.22f);
        homeNotifBox.addView(title);
        if (!access) {
            TextView off = tv("Notification Access OFF — tap করে Mono ON করুন", 12, fg(), true);
            off.setPadding(dp(14), dp(12), dp(14), dp(12));
            off.setBackground(box(cardFill(), Color.argb(190,255,45,32), 18));
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            op.topMargin = dp(8); off.setLayoutParams(op);
            off.setOnClickListener(v -> openNotificationAccess());
            homeNotifBox.addView(off);
            return;
        }
        boolean any = false;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < Math.min(3, arr.length()); i++) {
                JSONObject o = arr.getJSONObject(i); any = true;
                LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(14), dp(10), dp(14), dp(10));
                card.setBackground(box(cardFill(), Color.argb(150,255,45,32), 18));
                TextView app = tv("● " + o.optString("app"), 10, accent(), true); card.addView(app);
                String t = o.optString("title"), tx = o.optString("text");
                if (!t.isEmpty()) { TextView tt = tv(t, 13, fg(), true); tt.setMaxLines(1); tt.setEllipsize(android.text.TextUtils.TruncateAt.END); card.addView(tt); }
                if (!tx.isEmpty()) { TextView tvx = tv(tx, 12, dim(), false); tvx.setMaxLines(2); tvx.setEllipsize(android.text.TextUtils.TruncateAt.END); card.addView(tvx); }
                String pkg = o.optString("pkg");
                card.setOnClickListener(v -> {
                    try { Intent li = getPackageManager().getLaunchIntentForPackage(pkg); if (li != null) startActivity(li); } catch (Exception ignored) {}
                });
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cp.topMargin = dp(8); card.setLayoutParams(cp); homeNotifBox.addView(card);
            }
        } catch (Exception ignored) {}
        if (!any) {
            TextView none = tv("NO NOTIFICATIONS", 11, dim(), true);
            none.setPadding(dp(14), dp(10), dp(14), dp(10));
            none.setBackground(box(cardFill(), cardStroke(), 18));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.topMargin = dp(8); none.setLayoutParams(np); homeNotifBox.addView(none);
        }
    }
    */

    void loadPrefs() {
        theme = prefs.getInt("theme", 0);
        accentPref = prefs.getInt("accent", 0);
        iconMode = prefs.getInt("iconMode", 0);      // 0 Nothing dot mono 1 original 2 tint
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
        // v14 migration once: volume/lock disappeared for AZAD because overlay
        // master toggle was OFF; turn the three surfaces back ON once.
        if (prefs.getInt("v14migrated",0)!=1) {
            prefs.edit().putBoolean("overlayEnabled",true).putBoolean("overlayVolume",true)
                .putBoolean("overlayLock",true)
                .putBoolean("nothingLanguage",true).putInt("v14migrated",1).apply();
        }
        // v15 revert of bad v14 + shutter removed permanently: no A-Z
        // sections, pinned/folders back in old places, no Mono PIN/login,
        // no top control bar/shutter. Once only; user toggles work after.
        if (prefs.getInt("v15migrated",0)!=1) {
            prefs.edit().putBoolean("azSections",false).putBoolean("showPinned",true)
                .putBoolean("autoFolders",true).putBoolean("overlayShutter",false)
                .putBoolean("overlayInterceptShade",false).remove("lockPinHash")
                .putInt("v15migrated",1).apply();
            try { JSONObject o=transforms(); o.remove("section:pinned");
                  o.remove("section:folders"); o.remove("section:allapps");
                  prefs.edit().putString("transforms",o.toString()).apply(); } catch(Exception ignored){}
        }
        nothingLanguage = prefs.getBoolean("nothingLanguage", true);
        azSections = false; azFilter = ""; // v15: ABCD sections removed for good
        labelSizePref = prefs.getInt("labelSize", 12);
        volumeSizePref = prefs.getInt("volumeSize", 1); //0 S 1 M 2 L
        batterySaver = prefs.getBoolean("batterySaver", true);
        overlayEnabled = prefs.getBoolean("overlayEnabled", false);
        // v15: top shutter/control bar permanently removed
        overlayShutter = false;
        prefs.edit().putBoolean("overlayIsland", false).putBoolean("overlayShutter", false).putBoolean("overlayInterceptShade", false).apply();
        overlayVolume = prefs.getBoolean("overlayVolume", true);
        overlayLock = prefs.getBoolean("overlayLock", true);
        folderSizePref = prefs.getInt("folderSize", 46);
        mode = prefs.getInt("mode", 0);
        redTouch = prefs.getBoolean("redTouch", true);
        redIntensity = prefs.getInt("redIntensity", 35); // 0 normal Nothing, 1 command terminal
        showRecent=false; prefs.edit().putBoolean("showRecent",false).apply(); showDock=false; // v22u: Recent removed prefs.edit().putBoolean("showDock",false).apply(); // v17 dock removed
        haptics=prefs.getBoolean("haptics",true); launchAnim=prefs.getBoolean("launchAnim",true);
        sortMode=prefs.getInt("sortMode",0); if(sortMode>1)sortMode=0; //0 A-Z 1 most used (recent sort removed)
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
        // v22u: opening Mono from the app drawer goes straight to All
        // Customization; Home-button launch stays the launcher.
        try {
            java.util.Set<String> cats = getIntent()==null?null:getIntent().getCategories();
            if (cats!=null && cats.contains(Intent.CATEGORY_LAUNCHER) && !cats.contains(Intent.CATEGORY_HOME)) {
                handler.postDelayed(this::customize, 350);
            }
        } catch (Exception ignored) {}
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        try {
            java.util.Set<String> cats = intent==null?null:intent.getCategories();
            if (cats!=null && cats.contains(Intent.CATEGORY_LAUNCHER) && !cats.contains(Intent.CATEGORY_HOME)) {
                handler.postDelayed(this::customize, 250);
            }
        } catch (Exception ignored) {}
    }
    @Override protected void onResume() {
        super.onResume();
        loadPrefs();
        requestNotificationRebind();
        if (notifPrefListener == null) notifPrefListener = (sp, k) -> {
            if ("lockNotifs".equals(k) || "lockNotifsOn".equals(k)) handler.post(() -> { lastHomeNotifJson=""; renderHomeNotifications(); });
        };
        try { prefs.registerOnSharedPreferenceChangeListener(notifPrefListener); } catch (Exception ignored) {}
        handler.postDelayed(() -> { lastHomeNotifJson=""; renderHomeNotifications(); }, 600);
        if (overlayEnabled && Settings.canDrawOverlays(this)) OverlayService.start(this);
        if (prefs.getBoolean("pendingOverlaySetup", false)) {
            prefs.edit().putBoolean("pendingOverlaySetup", false).apply();
            handler.postDelayed(() -> overlaySetup(), 500);
        }
        closeSearch(); // v4: keyboard/search never reopens by itself on return
        tick();
        loadApps();
    }
    @Override protected void onPause() { super.onPause(); hideKeyboard(); if (search != null) search.clearFocus();
        try { if (notifPrefListener != null) prefs.unregisterOnSharedPreferenceChangeListener(notifPrefListener); } catch (Exception ignored) {} }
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
            if (dateTv != null) dateTv.setText(new SimpleDateFormat("EEE dd MMM", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH));
            if (batteryTv != null) batteryTv.setText(batteryText());
            handler.postDelayed(this, (clockSeconds || (theme == 1 && hackerSeconds)) ? 1000 : (batterySaver ? 60000 : 30000));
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
        // v14 Nothing OS system language: uppercase + letter-spacing everywhere
        if (nothingLanguage && s != null && s.length() > 1 && !s.contains("\n")) {
            t.setText(s.toUpperCase(Locale.ENGLISH)); t.setLetterSpacing(0.14f);
        } else t.setText(s);
        t.setTextSize(size); t.setTextColor(color); t.setTypeface(font(bold));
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

        if (theme == 1 && hackerRain && !batterySaver) {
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
        batteryTv = new DotTextView(this, batteryText(), dim(), dp(11), false);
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
        String ft = floatText();
        TextView floatTv = tv(ft.isEmpty() ? "✎ TAP TO ADD FLOATING TEXT" : ft, ft.isEmpty() ? 9 : 12, ft.isEmpty() ? dim() : accent(), true);
        floatTv.setLetterSpacing(0.22f);
        floatTv.setPadding(dp(10), dp(6), dp(10), dp(6));
        floatTv.setBackground(box(Color.argb(28,255,255,255), cardStroke(), 18));
        LinearLayout.LayoutParams ftp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ftp.topMargin = dp(10); floatTv.setLayoutParams(ftp);
        floatTv.setOnClickListener(v -> editFloatText());
        floatTv.setOnLongClickListener(v -> { editFloatText(); return true; });
        root.addView(floatTv);

        // ---- Premium top widget (customizable) ----
        LinearLayout widget = new LinearLayout(this);
        widget.setOrientation(LinearLayout.VERTICAL);
        widget.setPadding(dp(20), dp(18), dp(20), dp(18));
        int wFill = widgetStyle == 3 ? 0 : (theme == 0 ? Color.rgb(13,13,13) : (widgetStyle == 1 ? Color.argb(18,255,255,255) : cardFill()));
        int wStroke = widgetStyle == 3 ? 0 : cardStroke();
        widget.setBackground(box(wFill, wStroke, theme == 1 ? 8 : 28));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(22); widget.setLayoutParams(wp);
        DotTextView greet = new DotTextView(this, greeting(), accent(), dp(10), false);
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
        ampmTv = new DotTextView(this, "", accent(), dp(10), false);
        widget.addView(ampmTv);
        LinearLayout dateRow = new LinearLayout(this); dateRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot2 = new View(this);
        dot2.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(dp(8), dp(8));
        dp2.setMargins(0, 0, dp(8), 0); dot2.setLayoutParams(dp2);
        dateRow.addView(dot2);
        dateTv = new DotTextView(this, "", dim(), dp(10), false);
        dateRow.addView(dateTv);
        widget.addView(dateRow);
        DotTextView stats = new DotTextView(this, storageText(), dim(), dp(9), false);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = dp(6); stats.setLayoutParams(stp);
        widget.addView(stats);
        if (theme == 1 && hackerTerm) {
            TextView term = tv("> whoami\n  azad@mono:~$ ./launcher --premium\n> apps_sorted ✓  stable ✓", 11, dim(), false);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = dp(12); term.setLayoutParams(tp); term.setLineSpacing(dp(3), 1f);
            widget.addView(term);
        }
        widget.setVisibility(showWidget ? View.VISIBLE : View.GONE);
        View.OnClickListener clockTap=v->{ long now=System.currentTimeMillis(); if(now-lastWidgetTap<350){ lastWidgetTap=0; toggleTorch(); } else lastWidgetTap=now; };
        widget.setOnClickListener(clockTap);
        if (dotClock!=null) dotClock.setOnClickListener(clockTap);
        if (clock!=null) clock.setOnClickListener(clockTap);
        widget.setOnTouchListener((v,e)->{
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount()>=3){ takeScreenshot(); return true; }
            return false;
        });
        widget.setOnLongClickListener(v->{ customize(); return true; });
        root.addView(widget);

        homeNotifBox = new LinearLayout(this); homeNotifBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hnp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hnp.topMargin = dp(16); homeNotifBox.setLayoutParams(hnp);
        root.addView(homeNotifBox);
        lastHomeNotifJson = ""; renderHomeNotifications();

        searchBox = new LinearLayout(this); searchBox.setOrientation(LinearLayout.VERTICAL);
        searchBox.setVisibility(showSearch ? View.VISIBLE : View.GONE);
        search = new EditText(this);
        search.setFocusable(true); search.setFocusableInTouchMode(true);
        search.setHint(theme == 1 ? "> search_apps_" : "⌕  Search apps · Enter = first result");
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,a,e)->{ if(firstSearchApp!=null) launch(firstSearchApp); return true; });
        search.setOnFocusChangeListener((v, has) -> searchOpen = has);
        search.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)); search.setHintTextColor(dim()); search.setTextColor(fg()); search.setTextSize(15);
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
        actions.addView(chip("✦ ALL CUSTOMIZATION", v -> customize()));
        actions.addView(chip("◎ SHOT", v -> takeScreenshot()));
        actions.addView(chip(torchOn?"● TORCH ON":"○ TORCH", v -> { toggleTorch(); rebuild(); }));
        actions.addView(chip("> COMMAND", v -> { mode=1; save("mode",1); rebuild(); }));
        actions.addView(chip(editMode ? "✓ DONE EDIT" : "✥ EDIT LAYOUT", v -> { editMode=!editMode; rebuild(); if(editMode) Toast.makeText(this,"Drag anywhere · pinch = size+rotate · tap = sliders",Toast.LENGTH_LONG).show(); }));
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
            ea.addView(chip("EDIT ALL APPS SECTION", v -> transformDialog(allAppsBox, "section:allapps", "All apps section")));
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

        recentBox = null; recentRow = null; // v22u: Recent section removed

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
        allAppsBox = new LinearLayout(this); allAppsBox.setOrientation(LinearLayout.VERTICAL);
        allAppsBox.setClipChildren(false); allAppsBox.setClipToPadding(false);
        root.addView(allAppsBox);
        grid = new GridLayout(this); grid.setColumnCount(cols); // legacy ref for edit dialog
        grid.setClipChildren(false); grid.setClipToPadding(false);

        applyTransform(pinnedBox, "section:pinned");
        applyTransform(folderBox, "section:folders");
        applyTransform(allAppsBox, "section:allapps");
        TextView foot = tv("Mono Launcher v22 · No Ads · by Ain Uddin Al Azad", 10, dim(), false);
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
    void rebuild() { lastRenderKey = ""; buildUi(); render(); }

    void loadApps() {
        if (loadingApps) return;
        // v13 perf: cached list stays on screen; rescan at most every 60s,
        // so returning home never makes apps disappear/reappear.
        if (!apps.isEmpty() && System.currentTimeMillis() - lastLoadAt < (batterySaver ? 300000 : 60000)) return;
        lastLoadAt = System.currentTimeMillis();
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
                appsSignature = newSig; // keep icon cache: no flicker/re-decode
                apps = out;
                byPkg.clear();
                for (App a : apps) if (!byPkg.containsKey(a.pkg)) byPkg.put(a.pkg, a);
                try { render(); } catch (Exception ignored) {}
            });
            } catch (Exception e) { loadingApps = false; }
        }).start();
    }

    Set<String> pinned() { return new HashSet<>(prefs.getStringSet("pinned", new HashSet<>())); }
    Set<String> hiddenApps() { return new HashSet<>(prefs.getStringSet("hiddenApps", new HashSet<>())); }
    String displayLabel(App a) {
        try { JSONObject o=new JSONObject(prefs.getString("renames","{}")); String n=o.optString(a.pkg,""); if(!n.isEmpty()) return n; } catch(Exception ignored){}
        return a.label;
    }
    List<String> recentPkgs() {
        List<String> out=new ArrayList<>();
        try { JSONArray a=new JSONArray(prefs.getString("recentPkgs","[]")); for(int i=0;i<a.length();i++) out.add(a.optString(i)); } catch(Exception ignored){}
        return out;
    }
    int launchCount(String pkg) {
        try { return new JSONObject(prefs.getString("launchCounts","{}")).optInt(pkg,0); } catch(Exception e){ return 0; }
    }
    void recordLaunch(App a) {
        try {
            List<String> r=recentPkgs(); r.remove(a.pkg); r.add(0,a.pkg);
            while(r.size()>24) r.remove(r.size()-1);
            JSONObject c=new JSONObject(prefs.getString("launchCounts","{}"));
            c.put(a.pkg,c.optInt(a.pkg,0)+1);
            prefs.edit().putString("recentPkgs",new JSONArray(r).toString()).putString("launchCounts",c.toString()).apply();
        } catch(Exception ignored){}
    }
    boolean fuzzy(String text,String q) {
        if(q.isEmpty()) return true;
        text=text.toLowerCase(Locale.ENGLISH);
        if(text.contains(q)) return true;
        int i=0; for(int j=0;j<text.length()&&i<q.length();j++) if(text.charAt(j)==q.charAt(i)) i++;
        return i==q.length();
    }
    int searchScore(App a,String q) {
        String l=displayLabel(a).toLowerCase(Locale.ENGLISH), o=a.label.toLowerCase(Locale.ENGLISH), pk=a.pkg.toLowerCase(Locale.ENGLISH);
        if(l.equals(q)||o.equals(q)) return 0;
        if(l.startsWith(q)||o.startsWith(q)) return 1;
        if(l.contains(q)||o.contains(q)) return 2;
        if(pk.contains(q)) return 3;
        return 4;
    }
    void takeScreenshot() {
        if (ClearService.instance != null && ClearService.instance.takeScreenshot()) {
            Toast.makeText(this, "Screenshot নেওয়া হয়েছে", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Screenshot-এর জন্য Accessibility-তে Mono ON করুন", Toast.LENGTH_LONG).show();
            overlaySetup();
        }
    }
    void toggleTorch() {
        try {
            CameraManager cm=(CameraManager)getSystemService(CAMERA_SERVICE);
            String id=null; for(String x:cm.getCameraIdList()) { id=x; break; }
            if(id!=null){ torchOn=!torchOn; cm.setTorchMode(id,torchOn); Toast.makeText(this,"Torch "+(torchOn?"ON":"OFF"),Toast.LENGTH_SHORT).show(); }
        } catch(Exception e){ Toast.makeText(this,"Torch unavailable",Toast.LENGTH_SHORT).show(); }
    }
    void backupSettings() {
        try {
            JSONObject root=new JSONObject();
            for(Map.Entry<String,?> e:prefs.getAll().entrySet()){
                Object v=e.getValue(); JSONObject o=new JSONObject();
                if(v instanceof Integer){o.put("t","i");o.put("v",v);}
                else if(v instanceof Boolean){o.put("t","b");o.put("v",v);}
                else if(v instanceof Long){o.put("t","l");o.put("v",v);}
                else if(v instanceof Float){o.put("t","f");o.put("v",((Float)v).doubleValue());}
                else if(v instanceof Set){o.put("t","s");o.put("v",new JSONArray((Set<?>)v));}
                else {o.put("t","str");o.put("v",String.valueOf(v));}
                root.put(e.getKey(),o);
            }
            ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Mono backup",root.toString()));
            Toast.makeText(this,"Mono backup copied",Toast.LENGTH_LONG).show();
        } catch(Exception e){ Toast.makeText(this,"Backup failed",Toast.LENGTH_SHORT).show(); }
    }
    void restoreSettings() {
        try {
            ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            CharSequence txt=cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            JSONObject root=new JSONObject(txt.toString());
            SharedPreferences.Editor ed=prefs.edit(); java.util.Iterator<String> it=root.keys();
            while(it.hasNext()){ String k=it.next(); JSONObject o=root.optJSONObject(k); if(o==null)continue; String t=o.optString("t");
                if(t.equals("i")) ed.putInt(k,o.optInt("v"));
                else if(t.equals("b")) ed.putBoolean(k,o.optBoolean("v"));
                else if(t.equals("l")) ed.putLong(k,o.optLong("v"));
                else if(t.equals("f")) ed.putFloat(k,(float)o.optDouble("v"));
                else if(t.equals("s")){ JSONArray a=o.optJSONArray("v"); Set<String> set=new HashSet<>(); if(a!=null)for(int i=0;i<a.length();i++)set.add(a.optString(i)); ed.putStringSet(k,set); }
                else ed.putString(k,o.optString("v"));
            }
            ed.apply(); loadPrefs(); iconCache.clear(); rebuild();
            Toast.makeText(this,"Mono settings restored",Toast.LENGTH_LONG).show();
        } catch(Exception e){ Toast.makeText(this,"Clipboard-e valid Mono backup nai",Toast.LENGTH_LONG).show(); }
    }

    Bitmap iconBitmap(App a) { try {
        if (iconCache.size() > 400) iconCache.clear();
        String key = a.pkg + "|v22final4-premiumlogo26-nonotif|" + iconMode;
        Bitmap cached = iconCache.get(key);
        if (cached != null) return cached;
        int size = dp(56);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        if (a.icon != null) {
            Drawable d = a.icon.mutate();
            if (iconMode == 0) {
                // Premium Nothing dot icon: keep the original logo recognisable.
                // Sample the real (colour) logo on a fine 26x26 dot grid, remove
                // the icon's flat background colour, then draw clean white dots
                // whose size/alpha follows the logo shape + internal detail.
                int src = Math.max(size * 3, 192);
                Bitmap tmp = Bitmap.createBitmap(src, src, Bitmap.Config.ARGB_8888);
                Canvas tc = new Canvas(tmp);
                d.setColorFilter(null);
                d.setBounds(0, 0, src, src); d.draw(tc);
                // Estimate flat background from edge/corner pixels (premultiplied-safe averages).
                long bgR=0,bgG=0,bgB=0,bgA=0; int bgN=0;
                int[] edge = {2, src/4, src/2, (3*src)/4, src-3};
                for (int e : edge) {
                    int[] pts = {tmp.getPixel(e,2), tmp.getPixel(e,src-3), tmp.getPixel(2,e), tmp.getPixel(src-3,e)};
                    for (int px : pts) { int a=Color.alpha(px); if(a>200){bgR+=Color.red(px);bgG+=Color.green(px);bgB+=Color.blue(px);bgA+=a;bgN++;} }
                }
                boolean hasBg = bgN >= 8;
                float bgr = hasBg ? bgR/(float)bgN : 0, bgg = hasBg ? bgG/(float)bgN : 0, bgb = hasBg ? bgB/(float)bgN : 0;
                float bgLum = (0.299f*bgr + 0.587f*bgg + 0.114f*bgb) / 255f;
                int gridN = 26; float step = size / (float) gridN;
                float cell = src / (float) gridN;
                Paint dotP = new Paint(Paint.ANTI_ALIAS_FLAG);
                for (int gy = 0; gy < gridN; gy++) for (int gx = 0; gx < gridN; gx++) {
                    // Average the whole cell (not one pixel) = smooth, arranged dots.
                    long r=0,g=0,b=0,aSum=0; int n=0;
                    int x0=(int)(gx*cell), x1=Math.max(x0+1,(int)((gx+1)*cell));
                    int y0=(int)(gy*cell), y1=Math.max(y0+1,(int)((gy+1)*cell));
                    for (int y=y0;y<y1;y+=2) for (int x=x0;x<x1;x+=2) {
                        int px=tmp.getPixel(Math.min(src-1,x),Math.min(src-1,y));
                        int a=Color.alpha(px); aSum+=a; r+=(long)Color.red(px)*a; g+=(long)Color.green(px)*a; b+=(long)Color.blue(px)*a; n++;
                    }
                    if (n==0) continue;
                    float alpha = aSum/(255f*n); if (alpha < 0.08f) continue;
                    float cr = aSum>0 ? r/(float)aSum : 0, cg = aSum>0 ? g/(float)aSum : 0, cb = aSum>0 ? b/(float)aSum : 0;
                    float lum = (0.299f*cr + 0.587f*cg + 0.114f*cb) / 255f;
                    float strength;
                    if (hasBg) {
                        float dr=(cr-bgr)/255f, dg=(cg-bgg)/255f, db=(cb-bgb)/255f;
                        float dist=(float)Math.sqrt(dr*dr+dg*dg+db*db); // 0..~1.73
                        float fg = Math.min(1f, Math.max(0f, (dist - 0.10f) / 0.42f));
                        // Keep internal shading so the logo stays readable, not a blob.
                        float shade = 0.62f + 0.38f * Math.abs(lum - bgLum);
                        strength = alpha * fg * shade;
                    } else {
                        // Transparent-background logo: alpha is the shape, luminance is detail.
                        strength = alpha * (0.45f + 0.55f*lum);
                    }
                    strength = (float)Math.pow(strength, 0.72f); // lift mid-tones, premium contrast
                    if (strength < 0.16f) continue;
                    dotP.setColor(Color.argb(Math.round(70 + 185*Math.min(1f,strength)), 255, 255, 255));
                    float rad = step * (0.16f + 0.24f*Math.min(1f,strength));
                    c.drawCircle((gx+0.5f)*step, (gy+0.5f)*step, rad, dotP);
                }
                tmp.recycle();
            } else {
                if (iconMode == 2) d.setColorFilter(new PorterDuffColorFilter(accent(), PorterDuff.Mode.SRC_IN));
                else d.setColorFilter(null); // original icon, untouched
                d.setBounds(0, 0, size, size);
                d.draw(c);
            }
            // plain dot icon, no colour wash
        }
        iconCache.put(key, bmp);
        return bmp;
        } catch (Exception e) {
            try { return Bitmap.createBitmap(dp(56), dp(56), Bitmap.Config.ARGB_8888); }
            catch (Exception e2) { return null; }
        }
    }
    int shapeRadius() { return iconShape == 0 ? 30 : iconShape == 1 ? 18 : 7; }

    View appCell(App a, boolean inGrid, int fixedWidthDp) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(1), dp(5), dp(1), dp(5));
        cell.setBackground(ripple(null)); // v4 anti-lag: no per-cell card drawable
        FrameLayout iconBox = new FrameLayout(this);
        int iconSize = dp(iconSizePref);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        iconBox.setBackground(box(theme == 3 ? Color.rgb(238,238,238) : Color.rgb(8,8,8), Color.argb(215,255,45,32), shapeRadius())); // thin red premium border
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(iconBitmap(a));
        int pad = dp(7);
        iv.setPadding(pad, pad, pad, pad);
        iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cell.addView(iconBox);
        if (showLabels) {
            // v10: every app name in Nothing dot-matrix font, centered, fits cell
            DotTextView label = new DotTextView(this, displayLabel(a).toUpperCase(Locale.ENGLISH), fg(), dp(labelSizePref), true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(5); label.setLayoutParams(lp);
            cell.addView(label);
        }
        cell.setOnClickListener(v -> {
            if(haptics) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if(launchAnim && !editMode){ v.animate().scaleX(0.90f).scaleY(0.90f).translationY(dp(4)).alpha(0.65f).setDuration(110)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(()->{v.setScaleX(1f);v.setScaleY(1f);v.setTranslationY(0);v.setAlpha(1f);launch(a);}).start(); }
            else launch(a);
        });
        if (launchAnim && !editMode) { // v22u smooth sliding entrance
            cell.setAlpha(0f); cell.setTranslationY(dp(14));
            cell.post(() -> cell.animate().alpha(1f).translationY(0).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start());
        }
        cell.setOnLongClickListener(v -> { menu(a); return true; });
        applyTransform(cell, "app:" + a.pkg);
        if (editMode) makeEditable(cell, "app:" + a.pkg, a.label);
        if (inGrid) {
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0; gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            gp.setMargins(dp(2), dp(2), dp(2), dp(2));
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
        if (allAppsBox == null) return;
        String renderKey = appsSignature + "|" + query + "|" + azFilter + "|" + editMode + "|" + theme + "|" + iconMode + "|" + redTouch + redIntensity
                + "|" + pinned() + "|" + hiddenApps() + prefs.getString("renames","") + prefs.getString("recentPkgs","") + prefs.getString("launchCounts","")
                + showRecent + sortMode + "|" + prefs.getString("folders", "") + "|" + autoFolders + showPinned + showLabels + folderSizePref
                + "|" + azSections + azStyle + labelSizePref + cols + iconSizePref + nothingLanguage
                + "|" + prefs.getBoolean("showFolder_Social", true) + prefs.getBoolean("showFolder_Chat", true)
                + prefs.getBoolean("showFolder_Media", true) + prefs.getBoolean("showFolder_Games", true);
        if (renderKey.equals(lastRenderKey) && allAppsBox.getChildCount() > 0) return;
        lastRenderKey = renderKey;
        allAppsBox.removeAllViews(); pinnedRow.removeAllViews(); folderGrid.removeAllViews(); if(recentRow!=null)recentRow.removeAllViews();
        folderBox.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
        Set<String> pins = pinned(); Set<String> hidden = hiddenApps();
        int pinShown = 0;
        List<App> shownApps = new ArrayList<>();
        for (App a : apps) {
            if (pins.contains(a.pkg) && query.isEmpty() && !hidden.contains(a.pkg)) { pinnedRow.addView(appCell(a, true, 0)); pinShown++; }
            if (query.isEmpty() && hidden.contains(a.pkg)) continue;
            if (!query.isEmpty() && !fuzzy(displayLabel(a),query) && !fuzzy(a.label,query) && !a.pkg.toLowerCase(Locale.ENGLISH).contains(query)) continue;
            shownApps.add(a);
        }
        if(!query.isEmpty()){ List<String> rp0=recentPkgs(); Collections.sort(shownApps,(x,y)->{int d=searchScore(x,query)-searchScore(y,query); if(d!=0)return d; int ix=rp0.indexOf(x.pkg),iy=rp0.indexOf(y.pkg); if(ix<0)ix=999; if(iy<0)iy=999; if(ix!=iy)return ix-iy; return launchCount(y.pkg)-launchCount(x.pkg);}); }
        else if(sortMode==1) Collections.sort(shownApps,(x,y)->launchCount(y.pkg)-launchCount(x.pkg));
        firstSearchApp = shownApps.isEmpty()?null:shownApps.get(0);
        pinnedBox.setVisibility(showPinned && pinShown > 0 ? View.VISIBLE : View.GONE);
        // v15: all apps in one serial compact grid, no ABCD sections/gaps
        GridLayout g = new GridLayout(this); g.setColumnCount(cols);
        g.setClipChildren(false); g.setClipToPadding(false);
        for (App a : shownApps) g.addView(appCell(a, true, 0));
        allAppsBox.addView(g);
        if (shownApps.isEmpty()) {
            TextView none = tv("NO APP FOUND", 12, dim(), true); none.setGravity(Gravity.CENTER);
            none.setPadding(0, dp(30), 0, dp(30)); allAppsBox.addView(none);
        }
        renderAutoFolders();
        if (countDot != null) countDot.setText((theme == 1 ? "// ALL APPS " : "ALL APPS ") + shownApps.size());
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
            return "BAT " + batteryText() + "  " + free + "GB FREE";
        } catch (Exception e) { return "BAT " + batteryText(); }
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
        Set<String> hidden=hiddenApps(); for (App a : apps) { if(hidden.contains(a.pkg))continue; Folder cf = cats.get(categoryOf(a)); if (cf != null) cf.pkgs.add(a.pkg); }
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
    void openSettings(String action) {
        try { startActivity(new Intent(action)); }
        catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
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
        recordLaunch(a);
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
        boolean isHidden=hiddenApps().contains(a.pkg);
        String[] items = {isPinned ? "Unpin" : "Pin to top", "Add to folder", "Rename app", isHidden?"Unhide app":"Hide app", "✥ Edit this app (move/rotate/size)", "App info", "Uninstall"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(a.label).setItems(items, (d, w) -> {
                    if (w == 0) {
                        Set<String> p = pinned();
                        if (isPinned) p.remove(a.pkg); else p.add(a.pkg);
                        prefs.edit().putStringSet("pinned", p).apply(); render();
                    } else if (w == 1) addToFolder(a);
                    else if (w == 2) {
                        EditText et=new EditText(this); et.setText(displayLabel(a)); et.setSelection(et.getText().length());
                        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("Rename "+a.label).setView(et)
                            .setPositiveButton("Save",(d2,w2)->{ try{JSONObject o=new JSONObject(prefs.getString("renames","{}")); String n=et.getText().toString().trim(); if(n.isEmpty()||n.equals(a.label))o.remove(a.pkg); else o.put(a.pkg,n); prefs.edit().putString("renames",o.toString()).apply(); render();}catch(Exception ignored){} })
                            .setNegativeButton("Cancel",null).show();
                    } else if (w == 3) {
                        Set<String> h=hiddenApps(); if(isHidden)h.remove(a.pkg); else h.add(a.pkg);
                        prefs.edit().putStringSet("hiddenApps",h).apply(); render();
                        Toast.makeText(this,a.label+(isHidden?" unhidden":" hidden — search-e pawa jabe"),Toast.LENGTH_SHORT).show();
                    }
                    else if (w == 4) { editMode = true; rebuild();
                        Toast.makeText(this, "Drag " + a.label + " anywhere · pinch = size/rotate · tap = sliders", Toast.LENGTH_LONG).show(); }
                    else if (w == 5) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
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
    String floatText() { return prefs.getString("floatText", ""); }
    void editFloatText() {
        EditText et = new EditText(this);
        et.setText(floatText()); et.setSelection(et.getText().length());
        et.setHint("Floating text, e.g. AZAD · FOCUS");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Floating text · MONO-র নিচে").setView(et)
            .setPositiveButton("Save", (d,w) -> { prefs.edit().putString("floatText", et.getText().toString().trim()).apply(); rebuild(); })
            .setNegativeButton("Cancel", null).show();
    }
    void featureGuide() {
        String g =
        "★ MONO AMAZING FEATURES — কোথা থেকে কী use করবেন\n\n" +
        "• Screenshot: ◎ SHOT chip, অথবা clock widget-এ তিন আঙুল tap, অথবা /shot command (Accessibility ON লাগবে)\n" +
        "• Volume: volume button → লম্বা vertical dot panel; হালকা press = 1%, ধরে রাখলে fast বাড়বে/কমবে\n" +
        "• Mode button: volume panel-এর উপরে একটাই button — tap করলেই NORMAL → VIBRATE → SILENT\n" +
        "• MORE: volume panel-এর নিচে MORE চাপলে NORMAL/VIBRATE/SILENT + Media/Ring/Alarm/Notification/Call\n" +
        "• Floating text: MONO-র নিচের text-এ tap করে নিজের লেখা বসান\n" +
        "• Lock: কালো Nothing dot clock, নিচের লাল dot টেনে ডান দিকে নিলেই আসল password\n" +
        "• Torch: clock-এর উপর double-tap করলেই flashlight ON/OFF\n" +
        "• All Customization: Mono app খুললেই সরাসরি customization, অথবা widget long-press / ✦ ALL CUSTOMIZATION chip\n" +
        "• MOTO CUSTOMIZATION: Customize-এর ভিতরে — Moto app, wallpaper, display, gestures, sound, lock settings সরাসরি খুলবে\n" +
        "• Hide / Rename / Pin app: app-এ long-press\n" +
        "• Search: উপরের search bar, fuzzy + most-used আগে, Enter = প্রথম result\n" +
        "• Sort: Customize → Sort A-Z / Most used\n" +
        "• Backup/Restore: Customize → Backup (copy) / Restore (clipboard)\n" +
        "• Edit layout: ✥ EDIT LAYOUT → drag anywhere / pinch size+rotate / tap sliders / stack\n" +
        "• Command mode: > COMMAND chip → /help, /open whatsapp, /folder games, /pin …\n" +
        "• Themes: Nothing / Hacker / Glass / Paper + red touch + dot icon style\n" +
        "• Battery saver: event-driven, polling নেই — Customize থেকে ON/OFF";
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("★ GUIDE · Amazing Features").setMessage(g).setPositiveButton("বুঝেছি", null).show();
    }
    void openMoto(String... pkgs) {
        for (String pkg : pkgs) {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) { startActivity(i); return; }
            } catch (Exception ignored) {}
        }
        Toast.makeText(this, "Moto app পাওয়া যায়নি — system settings খুলছি", Toast.LENGTH_SHORT).show();
        try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
    }
    void openSetting(String action) {
        try { startActivity(new Intent(action)); }
        catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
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

        LinearLayout rg = optRow(body, "? FEATURE GUIDE · কোথা থেকে কী USE করবেন");
        rg.addView(optChip("? GUIDE খুলুন — সব feature কোথায়", true, v -> featureGuide()));
        TextView gnote = tv("Torch=clock double-tap · Screenshot=◎ SHOT chip / তিন আঙুল tap · Hide/Rename/Pin=app long-press · Sort/Backup/Haptic=নিচে section · Volume=volume button (ছোট curved dot, 1% step) · Modes=NORMAL/SILENT/VIBRATE · ALL VOLUMES=নিচে expand", 11, dim(), false);
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin=dp(10); gnote.setLayoutParams(gp); body.addView(gnote);
        LinearLayout rFloat = optRow(body, "FLOATING TEXT · MONO-র নিচে");
        rFloat.addView(optChip(floatText().isEmpty() ? "✎ Floating text লিখুন" : "✎ " + floatText(), true, v -> { if(holder[0]!=null)holder[0].dismiss(); editFloatText(); }));
        rFloat.addView(optChip("Clear", false, v -> { prefs.edit().putString("floatText","").apply(); refresh.run(); }));
        LinearLayout rMoto = optRow(body, "MOTO CUSTOMIZATION · PHONE SETTINGS");
        rMoto.addView(optChip("Moto app খুলুন", false, v -> openMoto("com.motorola.motocare","com.motorola.ccc.notification","com.motorola.actions","com.motorola.personalize")));
        rMoto.addView(optChip("Moto Actions / Gestures", false, v -> openMoto("com.motorola.actions","com.motorola.moto")));
        rMoto.addView(optChip("Wallpaper", false, v -> openSetting(Intent.ACTION_SET_WALLPAPER)));
        rMoto.addView(optChip("Display", false, v -> openSetting(Settings.ACTION_DISPLAY_SETTINGS)));
        rMoto.addView(optChip("Sound & vibration", false, v -> openSetting(Settings.ACTION_SOUND_SETTINGS)));
        rMoto.addView(optChip("Lock screen / Security", false, v -> openSetting(Settings.ACTION_SECURITY_SETTINGS)));
        rMoto.addView(optChip("Apps", false, v -> openSetting(Settings.ACTION_APPLICATION_SETTINGS)));
        rMoto.addView(optChip("Battery", false, v -> openSetting(Settings.ACTION_BATTERY_SAVER_SETTINGS)));
        rMoto.addView(optChip("Lock now", false, v -> { if (ClearService.instance != null) ClearService.instance.lockNow(); else Toast.makeText(this,"Accessibility ON করুন",Toast.LENGTH_SHORT).show(); }));
        TextView motoNote = tv("Moto phone হলে Moto app/Actions সরাসরি খুলবে; না থাকলে system settings-এ যাবে।", 11, dim(), false);
        LinearLayout.LayoutParams mnp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        mnp.topMargin=dp(8); motoNote.setLayoutParams(mnp); body.addView(motoNote);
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
        String[] iconModes = {"Nothing dot mono", "Original", "Accent tint"}; // v15 toggle, all apps+folders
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
        TextView note = tv("v19: lock swipe left-right glass + Nothing notifications. Guide shudhu Customize-e (home top-e nei). Volume = choto slightly-curved dot panel, NORMAL/SILENT/VIBRATE modes, ALL VOLUMES niche expand, auto-close fast. Clock details choto, all text Nothing dot/mono. Pinned upore, folders tar niche.", 11, dim(), false);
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

        LinearLayout ro = optRow(body, "OVERLAY: SHUTTER / VOLUME / LOCK (v13 · NO ISLAND)");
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
        ro.addView(optChip("Volume panel " + (overlayVolume ? "ON" : "OFF"), overlayVolume, v -> {
            overlayVolume = !overlayVolume; saveB("overlayVolume", overlayVolume);
            refreshOverlayService(); refresh.run(); // OFF removes the panel immediately (v11)
        }));
        ro.addView(optChip("Lock screen " + (overlayLock ? "ON" : "OFF"), overlayLock, v -> {
            overlayLock = !overlayLock; saveB("overlayLock", overlayLock);
            refreshOverlayService(); refresh.run();
        }));
        boolean lockNothingText = prefs.getBoolean("lockNothingText", true);
        ro.addView(optChip("Lock Nothing text " + (lockNothingText ? "ON" : "OFF"), lockNothingText, v -> {
            prefs.edit().putBoolean("lockNothingText", !lockNothingText).apply(); refresh.run();
        }));
        ro.addView(optChip("Remove stuck overlays", false, v -> {
            if (ClearService.instance != null) ClearService.instance.forceRemoveOverlays();
            overlayEnabled = false; saveB("overlayEnabled", false);
            OverlayService.stop(this);
            Toast.makeText(this, "Stuck overlay removed. Overlay abar ON korun Customize theke", Toast.LENGTH_LONG).show();
            if (holder[0] != null) holder[0].dismiss();
        }));
        LinearLayout ro2 = optRow(body, "OVERLAY SETUP & PREVIEW");
        ro2.addView(optChip("Setup permissions", Settings.canDrawOverlays(this) && ClearService.instance != null,
                v -> { if (holder[0] != null) holder[0].dismiss(); overlaySetup(); }));
        ro2.addView(optChip("Preview volume", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (Settings.canDrawOverlays(this)) { saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
                handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showVolumePanel(android.media.AudioManager.STREAM_MUSIC); }, 400);
            } else overlaySetup();
        }));
        ro2.addView(optChip("Preview lock screen", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (Settings.canDrawOverlays(this)) { saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
                handler.postDelayed(() -> startActivity(new Intent(this, LockActivity.class).putExtra("preview",true)), 400);
            } else overlaySetup();
        }));


        LinearLayout r14 = optRow(body, "V15 · NOTHING LANGUAGE / BATTERY / VOLUME");
        r14.addView(optChip("Nothing language " + (nothingLanguage?"ON":"OFF"), nothingLanguage, v->{nothingLanguage=!nothingLanguage;saveB("nothingLanguage",nothingLanguage);prefs.edit().putBoolean("lockNothingText",nothingLanguage).apply();refresh.run();}));
        r14.addView(optChip("Battery saver " + (batterySaver?"ON":"OFF"), batterySaver, v->{batterySaver=!batterySaver;saveB("batterySaver",batterySaver);refresh.run();}));
        int[] labSizes={10,12,14}; String[] labNames={"Label S","Label M","Label L"};
        for(int i=0;i<3;i++){final int sz=labSizes[i]; r14.addView(optChip(labNames[i],labelSizePref==sz,v->{labelSizePref=sz;save("labelSize",sz);refresh.run();}));}
        String[] volNames={"Volume S","Volume M","Volume L"};
        for(int i=0;i<3;i++){final int idx=i; r14.addView(optChip(volNames[i],volumeSizePref==idx,v->{volumeSizePref=idx;save("volumeSize",idx);refreshOverlayService();refresh.run();}));}
        TextView bnote=tv("Battery saver ON thakle rain animation bondho, clock 1 minute por por update, app rescan 5 minute, overlay polling nei (event-driven).",11,dim(),false);
        LinearLayout.LayoutParams bnp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        bnp.topMargin=dp(12); bnote.setLayoutParams(bnp); body.addView(bnote);
        LinearLayout rv16 = optRow(body, "SORT / BACKUP / HAPTIC / GESTURES");
        rv16.addView(optChip("◎ Screenshot now", false, v->{if(holder[0]!=null)holder[0].dismiss(); takeScreenshot();}));
        rv16.addView(optChip("Torch ON/OFF (clock double-tap)", torchOn, v->toggleTorch()));
        rv16.addView(optChip("Haptic " + (haptics?"ON":"OFF"), haptics, v->{haptics=!haptics;saveB("haptics",haptics);refresh.run();}));
        rv16.addView(optChip("Launch animation " + (launchAnim?"ON":"OFF"), launchAnim, v->{launchAnim=!launchAnim;saveB("launchAnim",launchAnim);refresh.run();}));
        String[] sortNames={"Sort A-Z","Sort most used"};
        for(int i=0;i<2;i++){final int idx=i; rv16.addView(optChip(sortNames[i],sortMode==idx,v->{sortMode=idx;save("sortMode",idx);refresh.run();}));}
        rv16.addView(optChip("Unhide all apps ("+hiddenApps().size()+")", false, v->{prefs.edit().remove("hiddenApps").apply();refresh.run();}));
        rv16.addView(optChip("Backup settings (copy)", false, v->backupSettings()));
        rv16.addView(optChip("Restore settings (clipboard)", false, v->{if(holder[0]!=null)holder[0].dismiss();restoreSettings();}));
        TextView v16note=tv("কোথা থেকে কী: Torch=widget double-tap · Customize=widget long-press · Hide/Rename/Pin=app long-press · Search Enter=first result · Volume button=choto curved dot panel (1% step) · Modes NORMAL/SILENT/VIBRATE · ALL VOLUMES niche expand. Guide shudhu Customize-e.",11,dim(),false);
        LinearLayout.LayoutParams v16p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        v16p.topMargin=dp(12); v16note.setLayoutParams(v16p); body.addView(v16note);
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

        holder[0] = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("✦ All Customization · Mono").setView(sv)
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
        TextView intro = tv("Top shutter/control bar nei. Volume button-e choto Mono volume, lock-e shudhu Nothing dot clock. 2ta permission ON kore test korun:", 12, dim(), false);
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
        LinearLayout r3 = optRow(body, "3 · TURN ON + TEST");
        r3.addView(optChip("Overlay " + (overlayEnabled ? "ON" : "OFF"), overlayEnabled, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "Age step 1 Allow korun", Toast.LENGTH_LONG).show(); return; }
            overlayEnabled = !overlayEnabled; saveB("overlayEnabled", overlayEnabled);
            if (overlayEnabled) OverlayService.start(this); else OverlayService.stop(this);
            if (holder[0] != null) holder[0].dismiss(); overlaySetup();
        }));
        r3.addView(optChip("Test lock", false, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this,"Step 1 age",Toast.LENGTH_SHORT).show(); return; }
            saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
            if (holder[0] != null) holder[0].dismiss();
            handler.postDelayed(() -> startActivity(new Intent(this, LockActivity.class).putExtra("preview",true)), 450);
        }));
        r3.addView(optChip("Test volume", false, v -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this,"Step 1 age",Toast.LENGTH_SHORT).show(); return; }
            saveB("overlayEnabled", true); overlayEnabled = true; OverlayService.start(this);
            if (holder[0] != null) holder[0].dismiss();
            handler.postDelayed(() -> { if (OverlayService.instance != null) OverlayService.instance.showVolumePanel(AudioManager.STREAM_MUSIC); }, 450);
        }));
        TextView note2 = tv("Setup shesh hole: volume button = choto Mono volume, screen on/lock = shudhu Nothing dot clock (swipe up = asol password). Upor theke tanle phone-er nijer system panel-i ashbe, Mono shutter nei.", 11, dim(), false);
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
                cmdPrint("/apps  /open <app>  /search <text>\n/folder social|chat|media|games\n/pin <app>  /unpin <app>\n/theme nothing|hacker|glass|paper\n/mode normal  /edit  /customize\n/lock  /volume\n/red on|off|0-100  /time  /battery  /clear");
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
            case "shot": case "screenshot": takeScreenshot(); break;
            case "torch": toggleTorch(); break;
            case "clear": if(cmdOut!=null)cmdOut.setText(""); break;
            case "clearall": cmdPrint("Clear All removed"); break;
            case "red": {
                if(arg.equalsIgnoreCase("off")){redTouch=false;saveB("redTouch",false);}
                else if(arg.equalsIgnoreCase("on")||arg.isEmpty()){redTouch=true;saveB("redTouch",true);}
                else{try{redIntensity=Math.max(0,Math.min(100,Integer.parseInt(arg)));redTouch=redIntensity>0;save("redIntensity",redIntensity);saveB("redTouch",redTouch);}catch(Exception e){cmdPrint("/red on|off|0-100");break;}}
                iconCache.clear(); cmdPrint("red touch "+(redTouch?"ON":"OFF")+" · intensity "+redIntensity+"%");
                break; }
            case "time": cmdPrint(new SimpleDateFormat("h:mm a · EEE dd MMM yyyy",Locale.ENGLISH).format(new Date())); break;
            case "battery": cmdPrint("Battery "+batteryText()); break;
            case "lock": case "volume": {
                if(!Settings.canDrawOverlays(this)){cmdPrint("overlay permission OFF — /customize → Overlay setup checklist");break;}
                saveB("overlayEnabled",true);overlayEnabled=true;OverlayService.start(this);
                handler.postDelayed(()->{ if(OverlayService.instance!=null){
                    if(op.equals("lock"))OverlayService.instance.showLock();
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
            String t = text.replaceAll("[^A-Z0-9 \\./>\\-\\+:_\\%]", " ").trim();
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
            case '%': return new String[]{"11001","11010","00010","00100","01000","01011","10011"};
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
            postInvalidateDelayed(batterySaver ? 400 : 140);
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
