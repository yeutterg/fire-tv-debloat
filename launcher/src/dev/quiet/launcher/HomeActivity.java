package dev.quiet.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The home screen: a photo, the time, a settings gear, in-progress titles and recent apps. Nothing else. */
public class HomeActivity extends Activity {
    // Three queues, so the first photo never waits for the app list or for a round of downloads.
    static final ExecutorService bg = Executors.newSingleThreadExecutor(), net = Executors.newSingleThreadExecutor();
    private static final ExecutorService decode = Executors.newSingleThreadExecutor();
    private static final long ROTATE_MS = 12 * 1000, SYNC_MS = 12L * 3600 * 1000, SYNC_DELAY_MS = 10 * 1000;
    private static final int RECENT = 8;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ImageView[] photo = new ImageView[2];
    private final Random rnd = new Random();
    private int front, w, h;
    private LinearLayout showsRow, appsRow;
    private HorizontalScrollView showsScroll, appsScroll;
    private List<File> photos = new ArrayList<File>(), order = new ArrayList<File>();
    private File showing;
    private final Bitmap[] held = new Bitmap[2];
    private String sig = "";
    private boolean visible, adjusting;
    // True from when the TV is switched on (or Home is returned to from another app) until a button is pressed:
    // during that time the first app is the selection, whatever was selected before.
    private boolean fresh = true, inside;
    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            fresh = true;
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) focusFirst();
        }
    };
    private static final int SLIDER_DP = 132;
    private ImageView sun, gear;
    private FrameLayout slider;
    private View level;

    private final Runnable rotate = new Runnable() {
        @Override public void run() {
            nextPhoto();
            ui.postDelayed(this, ROTATE_MS);
        }
    };
    private final Runnable sync = new Runnable() {
        @Override public void run() { syncAlbum(); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        IntentFilter onOff = new IntentFilter(Intent.ACTION_SCREEN_ON);
        onOff.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(power, onOff);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF000000));
        w = getResources().getDisplayMetrics().widthPixels;
        h = getResources().getDisplayMetrics().heightPixels;
        FrameLayout root = new FrameLayout(this);
        root.setClipChildren(false);

        for (int i = 0; i < 2; i++) {
            photo[i] = new ImageView(this);
            photo[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo[i].setAlpha(0f);
            root.addView(photo[i], new FrameLayout.LayoutParams(-1, -1));
        }
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66000000, 0x00000000, 0x00000000, 0x40000000, 0xC7000000}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("H:mm");
        clock.setTextSize(21);
        clock.setTextColor(0xFFFFFFFF);
        clock.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        clock.setLetterSpacing(0.02f);
        clock.setShadowLayer(12f, 0f, 2f, 0x8C000000);
        gear = topButton(Ui.Glyph.GEAR);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { inside = true; startActivity(new Intent(HomeActivity.this, SettingsActivity.class)); }
        });
        sun = topButton(Ui.Glyph.SUN);
        sun.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { adjust(!adjusting); }
        });
        sun.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int code, KeyEvent e) {
                if (!adjusting) return false;
                boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (down) setBrightness(brightness() + (code == KeyEvent.KEYCODE_DPAD_UP ? 10 : -10));
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (!down) adjust(false);
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        gl.rightMargin = Ui.dp(this, 10);
        // Left and Right stay within the two buttons; only Down returns to the rows.
        sun.setId(View.generateViewId());
        gear.setId(View.generateViewId());
        sun.setNextFocusLeftId(sun.getId());
        sun.setNextFocusRightId(gear.getId());
        sun.setNextFocusUpId(sun.getId());
        gear.setNextFocusLeftId(sun.getId());
        gear.setNextFocusRightId(gear.getId());
        gear.setNextFocusUpId(gear.getId());
        topFocusable(false);   // until the rows are in, or the system would select one of these by itself
        top.addView(sun, gl);
        top.addView(gear, new LinearLayout.LayoutParams(gl));
        top.addView(clock);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        tl.setMargins(0, h / 22, w / 24, 0);
        root.addView(top, tl);

        // Brightness slider: a tall capsule that appears under the sun button while adjusting.
        slider = new FrameLayout(this);
        slider.setBackgroundColor(0x99505056);
        Ui.round(slider, Ui.dp(this, 9));
        level = new View(this);
        level.setBackgroundColor(0xFFFFFFFF);
        slider.addView(level, new FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM));
        slider.setAlpha(0f);
        slider.setVisibility(View.GONE);
        root.addView(slider, new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, SLIDER_DP)));

        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        showsRow = new LinearLayout(this);
        appsRow = new LinearLayout(this);
        showsScroll = scroller(showsRow);
        appsScroll = scroller(appsRow);
        showsScroll.setVisibility(View.GONE);
        rows.addView(showsScroll);
        rows.addView(appsScroll);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        rl.bottomMargin = h / 40;
        root.addView(rows, rl);
        setContentView(root);
    }

    /** A round icon button for the top corner. */
    private ImageView topButton(int glyph) {
        final ImageView v = new ImageView(this);
        v.setImageDrawable(new Ui.Glyph(glyph));
        v.setFocusable(true);
        v.setAlpha(0.85f);
        int pad = Ui.dp(this, 6);
        v.setPadding(pad, pad, pad, pad);
        final GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0x00FFFFFF);
        v.setBackground(ring);
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View x, boolean f) {
                ring.setColor(f ? 0x4DFFFFFF : 0x00FFFFFF);
                v.setAlpha(f ? 1f : 0.85f);
                v.animate().scaleX(f ? 1.15f : 1f).scaleY(f ? 1.15f : 1f).setDuration(160).start();
                if (!f && v == sun) adjust(false);
            }
        });
        return v;
    }

    private void topFocusable(boolean on) {
        sun.setFocusable(on);
        gear.setFocusable(on);
    }

    /** The TV backlight, 0-100, as last set from here. The TV offers no way to read it back. */
    private int brightness() {
        return getSharedPreferences(Ui.PREFS, 0).getInt("light", 60);
    }

    private void setBrightness(int pct) {
        pct = Math.max(0, Math.min(100, pct));
        Backlight.set(this, pct);
        showLevel(pct);
    }

    private void showLevel(int pct) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) level.getLayoutParams();
        lp.height = Ui.dp(this, SLIDER_DP) * pct / 100;
        level.setLayoutParams(lp);
    }

    /** Enters or leaves backlight mode, where Up and Down change the level. */
    private void adjust(boolean on) {
        if (on == adjusting) return;
        adjusting = on;
        if (on) {
            int[] at = new int[2];
            sun.getLocationInWindow(at);
            slider.setTranslationX(at[0] + (sun.getWidth() - Ui.dp(this, 18)) / 2f);
            slider.setTranslationY(at[1] + sun.getHeight() + Ui.dp(this, 12));
            showLevel(brightness());
            slider.setVisibility(View.VISIBLE);
            slider.animate().alpha(1f).setDuration(160).withEndAction(null).start();
        } else {
            slider.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
                @Override public void run() { slider.setVisibility(View.GONE); }
            }).start();
        }
    }

    private HorizontalScrollView scroller(LinearLayout row) {
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        s.setFocusable(false);
        s.setClipChildren(false);
        s.setClipToPadding(false);
        s.setPadding(w / 26, Ui.dp(this, 22), w / 26, Ui.dp(this, 8));
        row.setClipChildren(false);
        row.setClipToPadding(false);
        s.addView(row, new FrameLayout.LayoutParams(-2, -2));
        return s;
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        inside = false;
        Backlight.auto(this);
        if (fresh) focusFirst();
        photos = Album.photos(this);
        ui.removeCallbacks(rotate);
        rotate.run();
        refresh();
        // With photos to show already, let the screen settle and the network come up before fetching more.
        ui.removeCallbacks(sync);
        if (syncDue()) ui.postDelayed(sync, photos.isEmpty() ? 0 : SYNC_DELAY_MS);
    }

    private boolean syncDue() {
        return System.currentTimeMillis() - getSharedPreferences(Ui.PREFS, 0).getLong("albumSynced", 0) > SYNC_MS;
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        adjust(false);
        ui.removeCallbacks(rotate);
        ui.removeCallbacks(sync);
    }

    /** While another app is in front, hold no photo in memory. */
    @Override protected void onStop() {
        super.onStop();
        if (!inside) fresh = true;   // not for this launcher's own Settings and All Apps screens
        for (int i = 0; i < 2; i++) {
            photo[i].animate().cancel();
            photo[i].setAlpha(0f);
            release(i);
        }
        showing = null;
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("home", false)) {
            sig = "";
            fresh = true;
            showsScroll.scrollTo(0, 0);
            appsScroll.scrollTo(0, 0);
        }
    }

    @Override public void onBackPressed() { }

    private void syncAlbum() {
        net.execute(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                // Another sync may have finished while this one waited its turn.
                final boolean changed = syncDue() && Album.sync(HomeActivity.this);
                ui.post(new Runnable() {
                    @Override public void run() {
                        boolean first = photos.isEmpty();
                        photos = Album.photos(HomeActivity.this);
                        if (visible && (first || changed)) nextPhoto();
                    }
                });
            }
        });
    }

    /** Loads app and show lists off the UI thread, then rebuilds the rows only if something changed. */
    private void refresh() {
        bg.execute(new Runnable() {
            @Override public void run() {
                final List<Shows.Show> shows = Shows.load(HomeActivity.this);
                final List<Apps.App> apps = Apps.recent(HomeActivity.this, RECENT);
                if (apps.size() < 6)
                    for (Apps.App a : Apps.all(HomeActivity.this))
                        if (apps.size() < 6 && a.banner && !apps.contains(a) && !a.pkg.startsWith("com.amazon.")) apps.add(a);
                StringBuilder sb = new StringBuilder();
                for (Shows.Show s : shows) sb.append(s.pkg).append(s.title).append(s.progress).append(';');
                for (Apps.App a : apps) sb.append(a.pkg).append(';');
                final String now = sb.toString();
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (now.equals(sig)) return;
                        sig = now;
                        build(shows, apps);
                    }
                });
            }
        });
    }

    private void build(List<Shows.Show> shows, List<Apps.App> apps) {
        // Removing the selected tile makes the system select something else, and that would be a top button.
        boolean keepTop = !fresh && (sun.isFocused() || gear.isFocused());
        if (!keepTop) topFocusable(false);
        showsRow.removeAllViews();
        appsRow.removeAllViews();
        int sw = w * 19 / 100, aw = w * 125 / 1000;
        for (final Shows.Show s : shows) {
            final Ui.Card c = new Ui.Card(this, sw, sw * 9 / 16, s.title, s.progress);
            Apps.App app = Apps.find(this, s.pkg);
            if (app != null) c.image.setImageDrawable(app.art);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Shows.open(HomeActivity.this, s); }
            });
            showsRow.addView(c);
            if (s.art != null) bg.execute(new Runnable() {
                @Override public void run() {
                    final Bitmap bm = Shows.art(HomeActivity.this, s, w * 19 / 100);
                    if (bm != null) ui.post(new Runnable() {
                        @Override public void run() { c.image.setImageBitmap(bm); }
                    });
                }
            });
        }
        showsScroll.setVisibility(shows.isEmpty() ? View.GONE : View.VISIBLE);
        for (final Apps.App a : apps) {
            Ui.Card c = new Ui.Card(this, aw, aw * 9 / 16, a.label, -1);
            c.image.setImageDrawable(a.art);
            if (!a.banner) {
                c.image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int p = aw / 8;
                c.image.setPadding(p, p / 2, p, p / 2);
            }
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Apps.launch(HomeActivity.this, a); }
            });
            appsRow.addView(c);
        }
        Ui.Card all = new Ui.Card(this, aw, aw * 9 / 16, "All Apps", -1);
        all.image.setImageDrawable(new Ui.Glyph(false));
        all.image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        all.image.setPadding(aw / 3, aw / 8, aw / 3, aw / 8);
        all.art.setBackgroundColor(0x40FFFFFF);
        all.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { inside = true; startActivity(new Intent(HomeActivity.this, AllAppsActivity.class)); }
        });
        appsRow.addView(all);
        if (!keepTop) focusFirst();
        topFocusable(true);
    }

    /** Selects the first app, closing the brightness slider if it was left open. */
    private void focusFirst() {
        adjust(false);
        View first = appsRow.getChildCount() > 0 ? appsRow.getChildAt(0) : showsRow.getChildAt(0);
        if (first == null) return;
        showsScroll.scrollTo(0, 0);
        appsScroll.scrollTo(0, 0);
        first.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        // Only a deliberate press counts. The power button, volume and stray key releases do not.
        if (e.getAction() == KeyEvent.ACTION_DOWN) switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                fresh = false;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(power); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private void nextPhoto() {
        if (photos.isEmpty()) {
            photo[0].setAlpha(0f);
            photo[1].setAlpha(0f);
            return;
        }
        // Walk a shuffled order so every photo is seen once before any repeats.
        if (order.isEmpty() || !photos.containsAll(order)) {
            order = new ArrayList<File>(photos);
            java.util.Collections.shuffle(order, rnd);
            if (order.size() > 1 && order.get(0).equals(showing)) order.add(order.remove(0));
        }
        File pick = order.remove(0);
        final File f = pick;
        decode.execute(new Runnable() {
            @Override public void run() {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int s = 1;
                while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = s;
                // Keep the pixels on the GPU only, instead of a second copy in app memory.
                if (android.os.Build.VERSION.SDK_INT >= 26) o.inPreferredConfig = Bitmap.Config.HARDWARE;
                final Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (bm == null) {
                            // Replaced by a sync, or damaged: skip it, at once if the screen is still black.
                            photos.remove(f);
                            order.remove(f);
                            if (visible && showing == null && !photos.isEmpty()) nextPhoto();
                            return;
                        }
                        if (!visible) { bm.recycle(); return; }
                        boolean first = showing == null;
                        final ImageView in = photo[1 - front], out = photo[front];
                        front = 1 - front;
                        showing = f;
                        final int inIdx = front, outIdx = 1 - front;
                        release(inIdx);
                        held[inIdx] = bm;
                        in.setImageBitmap(bm);
                        in.setAlpha(0f);
                        restack();
                        in.animate().alpha(1f).setDuration(first ? 300 : 1200).withEndAction(new Runnable() {
                            @Override public void run() {
                                out.setAlpha(0f);
                                release(outIdx);
                            }
                        }).start();
                    }
                });
            }
        });
    }

    /** Frees a photo's memory at once instead of waiting for the garbage collector. */
    private void release(int i) {
        photo[i].setImageDrawable(null);
        if (held[i] != null) held[i].recycle();
        held[i] = null;
    }

    /** Puts the incoming photo just above the outgoing one, below the scrim and rows. */
    private void restack() {
        FrameLayout root = (FrameLayout) photo[0].getParent();
        View in = photo[front];
        root.removeView(in);
        root.addView(in, 1, new FrameLayout.LayoutParams(-1, -1));
    }
}
