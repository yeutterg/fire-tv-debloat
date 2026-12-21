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

import java.io.File;

/** Four rows: TV settings, background album, refresh photos, Amazon home. */
public class SettingsActivity extends Activity {
    private TextView albumRow;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF08080B));
        int w = getResources().getDisplayMetrics().widthPixels;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(w / 5, w / 14, w / 5, 0);
        TextView title = Ui.text(this, "Settings", 22, 0xFFFFFFFF);
        title.setPadding(Ui.dp(this, 16), 0, 0, Ui.dp(this, 14));
        col.addView(title);

        row(col, "TV Settings", new Runnable() {
            @Override public void run() {
                HomeKeyService.bypassUntil = SystemClock.elapsedRealtime() + 5000;
                open(new Intent(Settings.ACTION_SETTINGS));
            }
        }).requestFocus();
        albumRow = row(col, "", new Runnable() {
            @Override public void run() { askAlbum(); }
        });
        row(col, "Refresh photos now", new Runnable() {
            @Override public void run() { sync(); }
        });
        row(col, "Amazon home", new Runnable() {
            @Override public void run() {
                HomeKeyService.bypassUntil = SystemClock.elapsedRealtime() + 10 * 60 * 1000;
                open(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage("com.amazon.tv.launcher"));
            }
        });
        setContentView(col);

        String album = getIntent().getStringExtra("album");
        if (album != null) setAlbum(album);
    }

    @Override protected void onResume() {
        super.onResume();
        status();
    }

    private void open(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    private TextView row(LinearLayout col, String label, final Runnable action) {
        final TextView t = Ui.text(this, label, 16, 0xFFFFFFFF);
        int p = Ui.dp(this, 16);
        t.setPadding(p, p * 3 / 4, p, p * 3 / 4);
        t.setFocusable(true);
        t.setAlpha(0.65f);
        Ui.round(t, Ui.dp(this, 8));
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean f) {
                t.setBackgroundColor(f ? 0x33FFFFFF : 0x00000000);
                t.setAlpha(f ? 1f : 0.65f);
            }
        });
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private void status() {
        SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);
        String s;
        if (sp.getString("album", "").isEmpty()) s = "Background album: not set";
        else {
            String name = sp.getString("albumName", ""), err = sp.getString("albumError", "");
            long t = sp.getLong("albumSynced", 0);
            s = "Background album: " + (name.isEmpty() ? "iCloud shared album" : name) + "\n"
                    + Album.photos(this).size() + " of " + sp.getInt("albumTotal", 0) + " photos on this TV"
                    + (t > 0 ? ", checked " + DateUtils.getRelativeTimeSpanString(t) : ", not checked yet")
                    + (err.isEmpty() ? "" : "\nLast error: " + err);
        }
        albumRow.setText(s);
    }

    private void askAlbum() {
        final EditText e = new EditText(this);
        e.setHint("https://www.icloud.com/sharedalbum/#...");
        e.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("iCloud shared album link")
                .setMessage("The album needs Public Website turned on. Paste the link or type just the part after the #.")
                .setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { setAlbum(e.getText().toString()); }
                })
                .setNeutralButton("Remove album", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { setAlbum(""); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setAlbum(String link) {
        String token = Album.token(link);
        SharedPreferences sp = getSharedPreferences(Ui.PREFS, 0);
        if (!token.equals(sp.getString("album", ""))) {
            File[] old = Album.dir(this).listFiles();
            if (old != null) for (File f : old) f.delete();
            sp.edit().putString("album", token).putLong("albumSynced", 0).putString("albumName", "")
                    .putString("albumError", link.trim().isEmpty() || !token.isEmpty() ? "" : "that link was not recognised").apply();
        }
        status();
        if (!token.isEmpty()) sync();
    }

    private void sync() {
        albumRow.setText("Background album: checking iCloud...");
        HomeActivity.bg.execute(new Runnable() {
            @Override public void run() {
                Album.sync(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() { status(); }
                });
            }
        });
    }
}
