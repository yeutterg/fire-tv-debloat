package dev.quiet.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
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
        String cls = String.valueOf(e.getClassName());
        if (cls.contains("HomeActivity") && SystemClock.elapsedRealtime() > bypassUntil) goHome();
    }

    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra("home", true));
    }

    @Override public void onInterrupt() { }
}
