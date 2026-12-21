package dev.quiet.launcher;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Installed apps, their artwork (cached for the life of the process) and when each was last opened. */
final class Apps {
    static final class App {
        String pkg, label;
        Intent intent;
        Drawable art;
        boolean banner;
        long last;
    }

    private static final Map<String, App> cache = new HashMap<String, App>();
    private static final String[] SKIP_RECENT = {"com.amazon.tv.launcher", "com.amazon.tv.settings.v2", "com.spocky.projengmenu"};

    static List<App> all(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, App> out = new LinkedHashMap<String, App>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(c.getPackageName()) || out.containsKey(pkg)) continue;
                App a = cache.get(pkg);
                if (a == null) {
                    a = new App();
                    a.pkg = pkg;
                    a.label = String.valueOf(ri.loadLabel(pm));
                    a.intent = new Intent(Intent.ACTION_MAIN).addCategory(cat)
                            .setClassName(pkg, ri.activityInfo.name)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    Drawable full = ri.activityInfo.loadBanner(pm);
                    a.banner = full != null;
                    if (full == null) full = ri.loadIcon(pm);
                    a.art = shrink(c, full, a.banner);
                    cache.put(pkg, a);
                }
                out.put(pkg, a);
            }
        }
        cache.keySet().retainAll(out.keySet());
        List<App> list = new ArrayList<App>(out.values());
        Collections.sort(list, new Comparator<App>() {
            @Override public int compare(App x, App y) { return x.label.compareToIgnoreCase(y.label); }
        });
        return list;
    }

    /** App banners can be 1280x720 or larger. Keep a tile-sized copy and let the original go. */
    private static Drawable shrink(Context c, Drawable d, boolean banner) {
        try {
            int w = banner ? 320 : 144, h = banner ? 180 : 144;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, w, h);
            d.draw(new Canvas(b));
            return new BitmapDrawable(c.getResources(), b);
        } catch (Throwable t) {
            return d;
        }
    }

    /** Apps opened at least once, most recent first. Uses system usage data when granted, plus our own launches. */
    static List<App> recent(Context c, int max) {
        List<App> all = all(c);
        SharedPreferences sp = c.getSharedPreferences("launches", 0);
        Map<String, UsageStats> usage = null;
        try {
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            usage = um.queryAndAggregateUsageStats(now - 60L * 24 * 3600 * 1000, now);
        } catch (Exception ignored) { }
        List<App> used = new ArrayList<App>();
        for (App a : all) {
            boolean skip = false;
            for (String s : SKIP_RECENT) if (s.equals(a.pkg)) skip = true;
            if (skip) continue;
            a.last = sp.getLong(a.pkg, 0);
            UsageStats u = usage == null ? null : usage.get(a.pkg);
            if (u != null && u.getTotalTimeInForeground() > 0) a.last = Math.max(a.last, u.getLastTimeUsed());
            if (a.last > 0) used.add(a);
        }
        Collections.sort(used, new Comparator<App>() {
            @Override public int compare(App x, App y) { return Long.compare(y.last, x.last); }
        });
        return used.size() > max ? new ArrayList<App>(used.subList(0, max)) : used;
    }

    static void launch(Context c, App a) {
        c.getSharedPreferences("launches", 0).edit().putLong(a.pkg, System.currentTimeMillis()).apply();
        try { c.startActivity(a.intent); } catch (Exception ignored) { }
    }

    static App find(Context c, String pkg) {
        if (!cache.containsKey(pkg)) all(c);
        return cache.get(pkg);
    }

    private Apps() {}
}
