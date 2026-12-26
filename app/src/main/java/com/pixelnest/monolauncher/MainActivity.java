package com.pixelnest.monolauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    // Themes: 0 Nothing, 1 Hacker, 2 Glass, 3 Paper
    static final String[] THEME_NAMES = {"NOTHING", "HACKER", "GLASS", "PAPER"};
    int theme;
    SharedPreferences prefs;
    LinearLayout root, pinnedRow, pinnedBox;
    GridLayout grid;
    TextView clock, dateTv, themeBtn, countTv;
    EditText search;
    List<App> apps = new ArrayList<>();
    String query = "";
    Handler handler = new Handler(Looper.getMainLooper());

    static class App {
        String label, pkg, cls;
        Drawable icon;
    }

    int bg() { return theme == 3 ? Color.WHITE : Color.BLACK; }
    int fg() { return theme == 1 ? Color.rgb(0,255,90) : (theme == 3 ? Color.BLACK : Color.WHITE); }
    int dim() { return theme == 1 ? Color.rgb(0,160,60) : (theme == 3 ? Color.rgb(110,110,110) : Color.rgb(150,150,150)); }
    int accent() { return theme == 0 ? Color.rgb(255,45,32) : fg(); }
    Typeface font(boolean bold) {
        if (theme == 1) return Typeface.create(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        return Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL);
    }
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }
    int cardFill() {
        if (theme == 2) return Color.argb(38, 255, 255, 255);
        if (theme == 3) return Color.rgb(242,242,242);
        return Color.TRANSPARENT;
    }
    int cardStroke() {
        if (theme == 2) return Color.argb(70, 255, 255, 255);
        if (theme == 1) return Color.argb(90, 0, 255, 90);
        if (theme == 3) return Color.rgb(225,225,225);
        return Color.argb(45, 255, 255, 255);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("mono", MODE_PRIVATE);
        theme = prefs.getInt("theme", 0);
        buildUi();
        loadApps();
        tick();
    }
    @Override protected void onResume() { super.onResume(); tick(); if (!apps.isEmpty()) render(); }
    @Override public void onBackPressed() { /* launcher: stay home */ if (search != null) search.setText(""); }

    void tick() {
        handler.removeCallbacksAndMessages(null);
        Runnable r = new Runnable() { public void run() {
            if (clock != null) {
                clock.setText(new SimpleDateFormat(theme == 1 ? "HH:mm:ss" : "HH:mm", Locale.ENGLISH).format(new Date()));
                dateTv.setText(new SimpleDateFormat("EEE  dd MMM yyyy", Locale.ENGLISH).format(new Date()).toUpperCase(Locale.ENGLISH));
            }
            handler.postDelayed(this, theme == 1 ? 1000 : 15000);
        }};
        handler.post(r);
    }

    TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setTypeface(font(bold));
        return t;
    }
    TextView chip(String s, View.OnClickListener l) {
        TextView t = tv(s, 11, fg(), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackground(box(cardFill(), cardStroke(), 20));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, dp(8), 0); t.setLayoutParams(p);
        return t;
    }

    void buildUi() {
        getWindow().setStatusBarColor(bg()); getWindow().setNavigationBarColor(bg());
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg()); scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(root);

        // Top row: brand + theme
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = tv(theme == 1 ? ">_ MONO" : "MONO●", 15, fg(), true);
        brand.setLetterSpacing(0.25f);
        top.addView(brand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        themeBtn = chip(THEME_NAMES[theme] + "  ◐", v -> {
            theme = (theme + 1) % 4;
            prefs.edit().putInt("theme", theme).apply();
            buildUi(); render(); tick();
            Toast.makeText(this, THEME_NAMES[theme] + " theme", Toast.LENGTH_SHORT).show();
        });
        top.addView(themeBtn);
        root.addView(top);

        clock = tv("00:00", theme == 1 ? 52 : 64, fg(), theme != 0);
        clock.setLetterSpacing(theme == 0 ? 0.05f : 0f);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(26); clock.setLayoutParams(cp);
        root.addView(clock);

        LinearLayout dateRow = new LinearLayout(this); dateRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(box(accent(), 0, 6));
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(dp(8), dp(8));
        dp2.setMargins(0, 0, dp(8), 0); dot.setLayoutParams(dp2);
        dateRow.addView(dot);
        dateTv = tv("", 12, dim(), true); dateTv.setLetterSpacing(0.2f);
        dateRow.addView(dateTv);
        root.addView(dateRow);

        // Search
        search = new EditText(this);
        search.setHint(theme == 1 ? "> search_apps_" : "Search apps");
        search.setHintTextColor(dim()); search.setTextColor(fg()); search.setTextSize(15);
        search.setTypeface(font(false)); search.setSingleLine(true);
        search.setPadding(dp(18), dp(14), dp(18), dp(14));
        search.setBackground(box(theme == 2 ? Color.argb(30,255,255,255) : cardFill(), cardStroke(), theme == 1 ? 4 : 24));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(24); search.setLayoutParams(sp);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){ query = s.toString().trim().toLowerCase(Locale.ENGLISH); render(); }
            public void afterTextChanged(Editable s){}
        });
        root.addView(search);

        // Action chips
        LinearLayout actions = new LinearLayout(this);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(14); actions.setLayoutParams(ap);
        actions.addView(chip("SET DEFAULT", v -> setDefault()));
        actions.addView(chip("BLACK WALL", v -> blackWallpaper()));
        actions.addView(chip("SETTINGS", v -> startActivity(new Intent(Settings.ACTION_SETTINGS))));
        root.addView(actions);

        // Pinned
        pinnedBox = new LinearLayout(this); pinnedBox.setOrientation(LinearLayout.VERTICAL);
        TextView pinTitle = tv(theme == 1 ? "// PINNED" : "PINNED", 11, dim(), true);
        pinTitle.setLetterSpacing(0.25f);
        LinearLayout.LayoutParams ptp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptp.topMargin = dp(26); ptp.bottomMargin = dp(10); pinTitle.setLayoutParams(ptp);
        pinnedBox.addView(pinTitle);
        pinnedRow = new LinearLayout(this);
        pinnedBox.addView(pinnedRow);
        root.addView(pinnedBox);

        countTv = tv("ALL APPS", 11, dim(), true);
        countTv.setLetterSpacing(0.25f);
        LinearLayout.LayoutParams ctp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctp.topMargin = dp(26); ctp.bottomMargin = dp(12); countTv.setLayoutParams(ctp);
        root.addView(countTv);

        grid = new GridLayout(this); grid.setColumnCount(4);
        root.addView(grid);

        TextView foot = tv("Mono Launcher · No Ads · by Ain Uddin Al Azad", 10, dim(), false);
        foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = dp(30); foot.setLayoutParams(fp);
        root.addView(foot);

        setContentView(scroll);
    }

    void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            List<App> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : list) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                if (!seen.add(pkg + "/" + ri.activityInfo.name)) continue;
                App a = new App();
                a.label = ri.loadLabel(pm).toString();
                a.pkg = pkg; a.cls = ri.activityInfo.name;
                try { a.icon = ri.loadIcon(pm); } catch (Exception e) { a.icon = null; }
                out.add(a);
            }
            Collections.sort(out, (x, y) -> x.label.compareToIgnoreCase(y.label));
            runOnUiThread(() -> { apps = out; render(); });
        }).start();
    }

    Set<String> pinned() { return new HashSet<>(prefs.getStringSet("pinned", new HashSet<>())); }

    View appCell(App a, boolean inGrid) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(4), dp(12), dp(4), dp(12));
        if (theme == 2 || theme == 1) cell.setBackground(box(cardFill(), cardStroke(), theme == 1 ? 6 : 20));
        FrameLayout iconBox = new FrameLayout(this);
        int iconSize = dp(52);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        if (theme == 0 || theme == 3) iconBox.setBackground(box(theme == 3 ? Color.rgb(240,240,240) : Color.rgb(22,22,22), cardStroke(), 26));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(a.icon);
        ColorMatrix m = new ColorMatrix(); m.setSaturation(0f);
        iv.setColorFilter(new ColorMatrixColorFilter(m));
        int pad = dp(9);
        iv.setPadding(pad, pad, pad, pad);
        iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cell.addView(iconBox);
        TextView label = tv(a.label, 11, fg(), false);
        label.setGravity(Gravity.CENTER); label.setMaxLines(1); label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(7); label.setLayoutParams(lp);
        cell.addView(label);
        cell.setOnClickListener(v -> launch(a));
        cell.setOnLongClickListener(v -> { menu(a); return true; });
        if (inGrid) {
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0; gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            gp.setMargins(dp(4), dp(4), dp(4), dp(4));
            cell.setLayoutParams(gp);
        } else {
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(78), ViewGroup.LayoutParams.WRAP_CONTENT);
            pp.setMargins(0, 0, dp(6), 0); cell.setLayoutParams(pp);
        }
        return cell;
    }

    void render() {
        if (grid == null) return;
        grid.removeAllViews(); pinnedRow.removeAllViews();
        Set<String> pins = pinned();
        int shown = 0, pinShown = 0;
        for (App a : apps) {
            if (pins.contains(a.pkg) && query.isEmpty() && pinShown < 4) { pinnedRow.addView(appCell(a, false)); pinShown++; }
            if (!query.isEmpty() && !a.label.toLowerCase(Locale.ENGLISH).contains(query)) continue;
            grid.addView(appCell(a, true)); shown++;
        }
        pinnedBox.setVisibility(pinShown > 0 ? View.VISIBLE : View.GONE);
        countTv.setText((theme == 1 ? "// ALL_APPS " : "ALL APPS  ") + shown);
    }

    void launch(App a) {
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
        String[] items = {isPinned ? "Unpin" : "Pin to top", "App info", "Uninstall"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(a.label).setItems(items, (d, w) -> {
                if (w == 0) {
                    Set<String> p = pinned();
                    if (isPinned) p.remove(a.pkg); else p.add(a.pkg);
                    prefs.edit().putStringSet("pinned", p).apply(); render();
                } else if (w == 1) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
                } else {
                    startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)));
                }
            }).show();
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

    void blackWallpaper() {
        new Thread(() -> {
            try {
                Bitmap bmp = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888);
                new Canvas(bmp).drawColor(Color.BLACK);
                WallpaperManager.getInstance(this).setBitmap(bmp);
                runOnUiThread(() -> Toast.makeText(this, "Black wallpaper set", Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Wallpaper failed", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }
}
