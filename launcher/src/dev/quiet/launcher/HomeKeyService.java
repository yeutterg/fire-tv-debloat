package dev.quiet.launcher;

import android.accessibilityservice.AccessibilityService;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Fire OS has no "default home app" setting, so this sends the Home button here instead.
 * It handles the Home key and the stock home screen coming to the front.
 */
public class HomeKeyService extends AccessibilityService {
    private static final String STOCK = "com.amazon.tv.launcher";
    /** Set from Settings > "Amazon home" so the stock home can be visited on purpose. */
    static volatile long bypassUntil;
    private final Handler handler = new Handler(Looper.getMainLooper());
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
        getSharedPreferences(Ui.PREFS, 0).edit().remove("dim").apply();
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
                    if (STOCK.equals(pkg) && cls != null && cls.contains("HomeActivity") && SystemClock.elapsedRealtime() > bypassUntil) goHome();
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
