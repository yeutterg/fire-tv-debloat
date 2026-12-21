package dev.quiet.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import java.util.Calendar;

/**
 * Sets the TV's real backlight (0-100), the same value as Picture > Backlight in Fire TV Settings.
 * MediaTek's picture service only takes calls from system apps, but the TV's settings app
 * (com.amazon.tv.settings.mediatek) has a service in front of it that any app may bind. This
 * sends it the one request the Backlight slider sends. Found on a TCL 58S571F, Fire OS 8.1.8.6.
 */
final class Backlight {
    private static final String PKG = "com.amazon.tv.settings.mediatek", CLS = PKG + ".configservice.MtkConfigSettingsProvider";
    private static final String IFACE = "com.amazon.tv.settingsframework.provider.ISettingsProviderService";
    private static final int SET_SETTINGS_VALUE = 3;

    static final int DAY = 100, EVENING = 50, DAY_FROM = 7, EVENING_FROM = 18;

    /**
     * Full backlight by day, half from the evening on. Runs when the home screen comes to the front
     * and acts once per change of period, so a level picked by hand lasts until the next one.
     */
    static void auto(Context c) {
        SharedPreferences sp = c.getSharedPreferences(Ui.PREFS, 0);
        if (!sp.getBoolean("lightAuto", true)) return;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean day = hour >= DAY_FROM && hour < EVENING_FROM;
        String period = day ? "day" : "evening";
        if (period.equals(sp.getString("lightPeriod", ""))) return;
        sp.edit().putString("lightPeriod", period).apply();
        set(c, day ? DAY : EVENING);
    }

    static void set(Context c, final int level) {
        final Context app = c.getApplicationContext();
        app.getSharedPreferences(Ui.PREFS, 0).edit().putInt("light", level).apply();
        final ServiceConnection[] conn = new ServiceConnection[1];
        conn[0] = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, final IBinder b) {
                new Thread(new Runnable() {
                    @Override public void run() {
                        if (!send(b, Math.max(0, Math.min(100, level)))) Log.w("Quiet", "backlight not set");
                        try { app.unbindService(conn[0]); } catch (Exception ignored) { }
                    }
                }).start();
            }
            @Override public void onServiceDisconnected(ComponentName n) { }
        };
        try {
            if (!app.bindService(new Intent().setClassName(PKG, CLS), conn[0], Context.BIND_AUTO_CREATE))
                Log.w("Quiet", "backlight service not available");
        } catch (Exception e) {
            Log.w("Quiet", "backlight", e);
        }
    }

    private static boolean send(IBinder b, int level) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(IFACE);
            d.writeInt(1);                       // a request follows
            d.writeInt(1);                       // holding one setting
            d.writeInt(1);                       // which is present
            d.writeString("pq_backlight_id");
            d.writeString(String.valueOf(level));
            b.transact(SET_SETTINGS_VALUE, d, r, 0);
            r.readException();
            return true;
        } catch (Exception e) {
            Log.w("Quiet", "backlight", e);
            return false;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private Backlight() {}
}
