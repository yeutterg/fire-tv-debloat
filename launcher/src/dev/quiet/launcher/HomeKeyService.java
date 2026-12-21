package dev.quiet.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Fire OS has no "default home app" setting, so this sends the Home button here instead.
 * It handles exactly two things: the Home key, and the stock home screen coming to the front.
 */
public class HomeKeyService extends AccessibilityService {
    private static final String STOCK = "com.amazon.tv.launcher";
    /** Set from Settings > "Amazon home" so the stock home can be visited on purpose. */
    static volatile long bypassUntil;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int seq;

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
        final int mine = ++seq;
        if (!STOCK.contentEquals(e.getPackageName() == null ? "" : e.getPackageName())) return;
        if (!String.valueOf(e.getClassName()).contains("HomeActivity")) return;
        // Fire TV opens Settings and some other screens by way of its home screen. Wait a moment
        // and only take over if the stock home is still what is showing.
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (seq == mine && SystemClock.elapsedRealtime() > bypassUntil) goHome();
            }
        }, 700);
    }

    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra("home", true));
    }

    @Override public void onInterrupt() { }
}
