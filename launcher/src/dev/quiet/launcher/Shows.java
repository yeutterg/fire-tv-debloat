package dev.quiet.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * In-progress titles, from two sources:
 *  1. Android's standard Watch Next list (apps that publish to it).
 *  2. What apps report as "now playing" through their media session, recorded by MediaWatchService.
 * Apps that report no real title (Prime Video on Fire OS reports only "PrimeVideo") cannot appear.
 */
final class Shows {
    static final class Show {
        String title, pkg, art, intentUri;
        long updated;
        int progress = -1;
    }

    private static final long MAX_AGE = 45L * 24 * 3600 * 1000;

    static List<Show> load(Context c) {
        List<Show> out = new ArrayList<Show>();
        long now = System.currentTimeMillis();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences("shows", 0).getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Show s = new Show();
                s.title = o.optString("title");
                s.pkg = o.optString("pkg");
                s.art = o.optString("art", null);
                s.updated = o.optLong("updated");
                long dur = o.optLong("dur"), pos = o.optLong("pos");
                if (dur > 0) s.progress = (int) Math.max(0, Math.min(100, pos * 100 / dur));
                if (now - s.updated < MAX_AGE && s.progress < 95) out.add(s);
            }
        } catch (Exception ignored) { }
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(Uri.parse("content://android.media.tv/watch_next_program"), null, null, null, null);
            while (cur != null && cur.moveToNext()) {
                if (str(cur, "watch_next_type") != null && !"0".equals(str(cur, "watch_next_type"))) continue; // 0 = continue
                Show s = new Show();
                s.title = str(cur, "title");
                String ep = str(cur, "episode_title");
                if (s.title == null) s.title = ep;
                s.pkg = str(cur, "package_name");
                s.art = str(cur, "poster_art_uri");
                s.intentUri = str(cur, "intent_uri");
                s.updated = num(cur, "last_engagement_time_utc_millis");
                long dur = num(cur, "duration_millis"), pos = num(cur, "last_playback_position_millis");
                if (dur > 0) s.progress = (int) Math.max(0, Math.min(100, pos * 100 / dur));
                if (s.title == null || s.pkg == null || s.pkg.equals(c.getPackageName())) continue;
                for (int i = out.size() - 1; i >= 0; i--)
                    if (out.get(i).pkg.equals(s.pkg) && out.get(i).title.equalsIgnoreCase(s.title)) out.remove(i);
                out.add(s);
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        Collections.sort(out, new Comparator<Show>() {
            @Override public int compare(Show x, Show y) { return Long.compare(y.updated, x.updated); }
        });
        return out.size() > 10 ? new ArrayList<Show>(out.subList(0, 10)) : out;
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i < 0 || c.isNull(i) ? null : c.getString(i);
    }

    private static long num(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i < 0 || c.isNull(i) ? 0 : c.getLong(i);
    }

    static void open(Context c, Show s) {
        try {
            if (s.intentUri != null) {
                c.startActivity(Intent.parseUri(s.intentUri, Intent.URI_INTENT_SCHEME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
        } catch (Exception ignored) { }
        Apps.App a = Apps.find(c, s.pkg);
        if (a != null) Apps.launch(c, a);
    }

    /** Background thread only. */
    static Bitmap art(Context c, Show s, int w) {
        if (s.art == null) return null;
        try {
            InputStream in;
            if (s.art.startsWith("http")) in = new URL(s.art).openStream();
            else if (s.art.startsWith("/")) in = new java.io.FileInputStream(s.art);
            else in = c.getContentResolver().openInputStream(Uri.parse(s.art));
            Bitmap b = BitmapFactory.decodeStream(in);
            in.close();
            if (b == null || b.getWidth() <= w) return b;
            return Bitmap.createScaledBitmap(b, w, b.getHeight() * w / b.getWidth(), true);
        } catch (Exception e) {
            return null;
        }
    }

    /** Called by MediaWatchService. Keeps one entry per app and title, newest 20. */
    static synchronized void record(Context c, String pkg, String title, long pos, long dur, Bitmap art) {
        try {
            SharedPreferences sp = c.getSharedPreferences("shows", 0);
            JSONArray old = new JSONArray(sp.getString("items", "[]")), out = new JSONArray();
            JSONObject me = null;
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.getJSONObject(i);
                if (o.optString("pkg").equals(pkg) && o.optString("title").equals(title)) me = o;
                else if (out.length() < 19) out.put(o);
            }
            if (me == null) me = new JSONObject().put("pkg", pkg).put("title", title);
            me.put("pos", pos).put("dur", dur).put("updated", System.currentTimeMillis());
            if (art != null && !me.has("art")) {
                File d = new File(c.getFilesDir(), "art");
                d.mkdirs();
                File f = new File(d, Integer.toHexString((pkg + title).hashCode()) + ".jpg");
                int w = Math.min(480, art.getWidth());
                Bitmap small = Bitmap.createScaledBitmap(art, w, Math.max(1, art.getHeight() * w / art.getWidth()), true);
                FileOutputStream fo = new FileOutputStream(f);
                small.compress(Bitmap.CompressFormat.JPEG, 85, fo);
                fo.close();
                me.put("art", f.getPath());
            }
            JSONArray fin = new JSONArray().put(me);
            for (int i = 0; i < out.length(); i++) fin.put(out.get(i));
            sp.edit().putString("items", fin.toString()).apply();
        } catch (Exception ignored) { }
    }

    private Shows() {}
}
