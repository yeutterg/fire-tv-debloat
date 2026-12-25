package dev.quiet.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import android.widget.Toast;

import java.io.File;
import java.util.List;

/** TV settings, the background albums, refresh photos, automatic backlight, Amazon home. */
public class SettingsActivity extends Activity {
    private LinearLayout col;
    private TextView refreshRow;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF08080B));
        int w = getResources().getDisplayMetrics().widthPixels;
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(w / 5, w / 20, w / 5, 0);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        setContentView(col);
        build(0);

        String album = getIntent().getStringExtra("album");
        if (album != null) addAlbum(album);
    }

    @Override protected void onResume() {
        super.onResume();
        status();
    }

    /** Lays the rows out again (the album rows come and go) and puts focus on the given row. */
    private void build(int focus) {
        col.removeAllViews();
        TextView title = Ui.text(this, "Settings", 30, 0xFFFFFFFF);
        title.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        title.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 14));
        col.addView(title);
        final SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);

        row("TV Settings", new Runnable() {
            @Override public void run() {
                HomeKeyService.bypassUntil = SystemClock.elapsedRealtime() + 5000;
                open(new Intent(Settings.ACTION_SETTINGS));
            }
        });
        final List<String> tokens = Album.tokens(sp);
        for (int i = 0; i < tokens.size(); i++) {
            final String token = tokens.get(i);
            String name = sp.getString("name." + token, ""), err = sp.getString("error." + token, "");
            String label = "Photo album " + (i + 1) + ": " + (name.isEmpty() ? "iCloud shared album" : name)
                    + (err.isEmpty() ? ", " + sp.getInt("count." + token, 0) + " landscape photos" : ", " + err);
            row(label, new Runnable() {
                @Override public void run() { askRemove(token); }
            });
        }
        if (tokens.size() < Album.MAX_ALBUMS)
            row(tokens.isEmpty() ? "Add a photo album" : "Add another photo album (up to " + Album.MAX_ALBUMS + ")", new Runnable() {
                @Override public void run() { askAlbum(); }
            });
        refreshRow = row("", new Runnable() {
            @Override public void run() { sync(); }
        });
        final boolean auto = sp.getBoolean("lightAuto", true);
        row("Backlight by time of day: " + (auto ? "On" : "Off") + "\n" + Backlight.DAY + " by day, "
                + Backlight.EVENING + " from " + (Backlight.EVENING_FROM - 12) + " pm to " + Backlight.DAY_FROM + " am", new Runnable() {
            @Override public void run() {
                sp.edit().putBoolean("lightAuto", !auto).remove("lightPeriod").apply();
                if (!auto) Backlight.auto(SettingsActivity.this);
                build(col.indexOfChild(getCurrentFocus()) - 1);
            }
        });
        row("Amazon home", new Runnable() {
            @Override public void run() {
                HomeKeyService.bypassUntil = SystemClock.elapsedRealtime() + 10 * 60 * 1000;
                open(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage("com.amazon.tv.launcher"));
            }
        });
        status();
        View f = col.getChildAt(Math.max(1, Math.min(col.getChildCount() - 1, focus + 1)));
        if (f != null) f.requestFocus();
    }

    private void open(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    /** A list cell in the tvOS manner: soft grey at rest, white with dark text and a lift when focused. */
    private TextView row(String label, final Runnable action) {
        final TextView t = Ui.text(this, label, 16, 0xFFFFFFFF);
        t.setShadowLayer(0f, 0f, 0f, 0);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setLineSpacing(Ui.dp(this, 3), 1f);
        int p = Ui.dp(this, 18);
        t.setPadding(p, p * 5 / 8, p, p * 5 / 8);
        t.setFocusable(true);
        t.setBackgroundColor(0x1FFFFFFF);
        Ui.round(t, Ui.dp(this, 12));
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean f) {
                t.setBackgroundColor(f ? 0xF2FFFFFF : 0x1FFFFFFF);
                t.setTextColor(f ? 0xFF111114 : 0xFFFFFFFF);
                t.animate().scaleX(f ? 1.03f : 1f).scaleY(f ? 1.03f : 1f).translationZ(f ? Ui.dp(SettingsActivity.this, 14) : 0)
                        .setDuration(160).setInterpolator(Ui.EASE).start();
            }
        });
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 8);
        col.addView(t, lp);
        return t;
    }

    private void status() {
        SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);
        long t = sp.getLong("albumSynced", 0);
        refreshRow.setText(Album.tokens(sp).isEmpty() ? "Refresh photos now\nNo album yet" : "Refresh photos now\n"
                + Album.photos(this).size() + " photos on this TV"
                + (t > 0 ? ", checked " + DateUtils.getRelativeTimeSpanString(t) : ", not checked yet"));
    }

    private void askAlbum() {
        final EditText e = new EditText(this);
        e.setHint("https://www.icloud.com/sharedalbum/#...");
        e.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("iCloud shared album link")
                .setMessage("The album needs Public Website turned on. Paste the link or type just the part after the #.")
                .setView(e)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { addAlbum(e.getText().toString()); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void askRemove(final String token) {
        SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);
        String name = sp.getString("name." + token, "");
        new AlertDialog.Builder(this)
                .setTitle(name.isEmpty() ? "iCloud shared album" : name)
                .setMessage("Stop showing photos from this album? The album itself is not touched.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { removeAlbum(token); }
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    /** Adds an album from its link or token. One that is already saved is just refreshed. */
    private void addAlbum(String link) {
        String token = Album.token(link);
        SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);
        List<String> tokens = Album.tokens(sp);
        if (token.isEmpty()) {
            if (!link.trim().isEmpty()) Toast.makeText(this, "That link was not recognised", Toast.LENGTH_LONG).show();
            return;
        }
        if (!tokens.contains(token)) {
            if (tokens.size() >= Album.MAX_ALBUMS) {
                Toast.makeText(this, "Remove an album first: " + Album.MAX_ALBUMS + " is the most", Toast.LENGTH_LONG).show();
                return;
            }
            tokens.add(token);
            Album.save(sp, tokens);
            build(tokens.size());
        }
        sync();
    }

    private void removeAlbum(String token) {
        SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);
        List<String> tokens = Album.tokens(sp);
        tokens.remove(token);
        Album.save(sp, tokens);
        sp.edit().remove("name." + token).remove("count." + token).remove("error." + token).apply();
        build(tokens.size() + 1);
        if (tokens.isEmpty()) {
            File[] old = Album.dir(this).listFiles();
            if (old != null) for (File f : old) f.delete();
            status();
        } else sync();   // drops this album's photos and fills the gaps from the others
    }

    private void sync() {
        refreshRow.setText("Refresh photos now\nChecking iCloud...");
        HomeActivity.net.execute(new Runnable() {
            @Override public void run() {
                Album.sync(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        build(col.indexOfChild(getCurrentFocus()) - 1);
                    }
                });
            }
        });
    }
}
