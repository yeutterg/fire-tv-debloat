package dev.quiet.launcher;

import android.accessibilityservice.AccessibilityService;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.graphics.PixelFormat;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Fire OS has no "default home app" setting, so this sends the Home button here instead.
 * It handles the Home key, the stock home screen coming to the front, and screen dimming.
 */
public class HomeKeyService extends AccessibilityService {
    private static final String STOCK = "com.amazon.tv.launcher";
    /** Set from Settings > "Amazon home" so the stock home can be visited on purpose. */
    static volatile long bypassUntil;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static HomeKeyService live;
    private View shade;

    /**
     * Dims the whole screen, in every app, to the given percentage (100 = untouched).
     * The TV's real backlight is behind a system-only permission, so this draws a
     * see-through black layer over everything instead.
     */
    static boolean dim(int pct) {
        HomeKeyService s = live;
        if (s == null) return false;
        s.shade(pct);
        return true;
    }

    private void shade(int pct) {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (pct >= 100) {
            if (shade != null) wm.removeView(shade);
            shade = null;
            return;
        }
        // 10% leaves a quarter of each pixel's value, which is dark but still readable.
        float keep = 0.25f + 0.75f * (Math.max(10, pct) - 10) / 90f;
        int color = Math.round((1f - keep) * 255) << 24;
        if (shade != null) {
            shade.setBackgroundColor(color);
            return;
        }
        shade = new View(this);
        shade.setBackgroundColor(color);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        wm.addView(shade, lp);
    }

    @Override public boolean onUnbind(Intent i) {
        live = null;
        return super.onUnbind(i);
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (e.getAction() == KeyEvent.ACTION_UP) {
            bypassUntil = 0;
            goHome();
        }
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (!STOCK.contentEquals(e.getPackageName() == null ? "" : e.getPackageName())) return;
        if (!String.valueOf(e.getClassName()).contains("HomeActivity")) return;
        // Fire OS handles the Home key itself and shows its own home screen, so take over at once.
        // Settings is reached through that same screen; SettingsActivity sets bypassUntil for that.
        if (SystemClock.elapsedRealtime() > bypassUntil) goHome();
    }

    /** After a restart or an update the stock home may already be showing, with no event to react to. */
    @Override protected void onServiceConnected() {
        live = this;
        shade(getSharedPreferences(Ui.PREFS, 0).getInt("dim", 100));
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    UsageStatsManager um = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
                    long now = System.currentTimeMillis();
                    UsageEvents ev = um.queryEvents(now - 6L * 3600 * 1000, now);
                    UsageEvents.Event e = new UsageEvents.Event();
                    String pkg = null, cls = null;
                    while (ev.hasNextEvent()) {
                        ev.getNextEvent(e);
                        if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) { pkg = e.getPackageName(); cls = e.getClassName(); }
                    }
                    if (STOCK.equals(pkg) && cls != null && cls.contains("HomeActivity")) goHome();
                } catch (Exception ignored) { }
            }
        }, 1500);
    }

    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra("home", true));
    }

    @Override public void onInterrupt() { }
}
