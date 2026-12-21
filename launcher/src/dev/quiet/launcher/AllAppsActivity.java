package dev.quiet.launcher;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.List;

/** Every installed app, alphabetical. */
public class AllAppsActivity extends Activity {
    private static final int COLS = 6;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF08080B));
        final int w = getResources().getDisplayMetrics().widthPixels;
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        col.setPadding(w / 22, w / 30, w / 22, w / 30);
        android.widget.TextView title = Ui.text(this, "All Apps", 30, 0xFFFFFFFF);
        title.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        title.setPadding(Ui.dp(this, 9), 0, 0, Ui.dp(this, 6));
        col.addView(title);
        ScrollView sv = new ScrollView(this);
        sv.setClipChildren(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        setContentView(sv);
        HomeActivity.bg.execute(new Runnable() {
            @Override public void run() {
                final List<Apps.App> apps = Apps.all(AllAppsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() { fill(col, apps, w); }
                });
            }
        });
    }

    private void fill(LinearLayout col, List<Apps.App> apps, int w) {
        int cw = (w - 2 * (w / 22)) / COLS - Ui.dp(this, 18);
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % COLS == 0) {
                row = new LinearLayout(this);
                row.setClipChildren(false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.topMargin = Ui.dp(this, 22);
                col.addView(row, lp);
            }
            final Apps.App a = apps.get(i);
            Ui.Card c = new Ui.Card(this, cw, cw * 9 / 16, a.label, -1);
            c.image.setImageDrawable(a.art);
            if (!a.banner) {
                c.image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                c.image.setPadding(cw / 8, cw / 16, cw / 8, cw / 16);
            }
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Apps.launch(AllAppsActivity.this, a);
                    finish();
                }
            });
            row.addView(c);
            if (i == 0) c.requestFocus();
        }
    }
}
