package dev.quiet.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Mirrors an iCloud Shared Album (one with "Public Website" on) into local storage.
 * Uses the same unauthenticated web endpoints as the album's public page. No Apple login.
 */
final class Album {
    static final int MAX_PHOTOS = 60;
    private static final String B62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static volatile boolean running;

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "album");
        d.mkdirs();
        return d;
    }

    static List<File> photos(Context c) {
        File[] fs = dir(c).listFiles();
        List<File> out = new ArrayList<File>();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".jpg")) out.add(f);
        return out;
    }

    /** Accepts a full https://www.icloud.com/sharedalbum/#TOKEN link or the bare token. */
    static String token(String s) {
        if (s == null) return "";
        s = s.trim();
        int i = s.indexOf('#');
        if (i >= 0) s = s.substring(i + 1);
        i = s.indexOf(';');
        if (i >= 0) s = s.substring(0, i);
        return s.matches("[0-9A-Za-z]{8,40}") ? s : "";
    }

    private static String host(String t) {
        int n = t.charAt(0) == 'A' ? B62.indexOf(t.charAt(1)) : B62.indexOf(t.charAt(1)) * 62 + B62.indexOf(t.charAt(2));
        return "p" + (n < 10 ? "0" : "") + n + "-sharedstreams.icloud.com";
    }

    /** Runs on the caller's (background) thread. Returns true if the set of local photos changed. */
    static boolean sync(Context c) {
        SharedPreferences sp = c.getSharedPreferences(Ui.PREFS, 0);
        String token = sp.getString("album", "");
        if (token.isEmpty() || running) return false;
        running = true;
        boolean changed = false;
        try {
            String host = host(token);
            JSONObject stream = post(host, token, "webstream", "{\"streamCtag\":null}");
            String moved = stream.optString("X-Apple-MMe-Host", "");
            if (!moved.isEmpty()) {
                host = moved;
                stream = post(host, token, "webstream", "{\"streamCtag\":null}");
            }
            JSONArray photos = stream.optJSONArray("photos");
            if (photos == null) throw new Exception("album not found or not public");

            List<String[]> want = new ArrayList<String[]>(); // {guid, checksum}
            for (int i = photos.length() - 1; i >= 0 && want.size() < MAX_PHOTOS; i--) {
                JSONObject p = photos.getJSONObject(i);
                if ("video".equalsIgnoreCase(p.optString("mediaAssetType"))) continue;
                JSONObject ds = p.optJSONObject("derivatives");
                if (ds == null) continue;
                String best = null;
                int bestH = 0;
                for (Iterator<String> it = ds.keys(); it.hasNext(); ) {
                    JSONObject d = ds.getJSONObject(it.next());
                    int h = d.optInt("height", 0);
                    boolean better = best == null || (bestH < 1080 ? h > bestH : (h >= 1080 && h < bestH));
                    if (better) { best = d.optString("checksum"); bestH = h; }
                }
                if (best != null && !best.isEmpty()) want.add(new String[]{p.getString("photoGuid"), best});
            }

            Set<String> keep = new HashSet<String>();
            List<String[]> missing = new ArrayList<String[]>();
            for (String[] w : want) {
                String name = w[0].replaceAll("[^0-9A-Za-z-]", "") + ".jpg";
                keep.add(name);
                if (!new File(dir(c), name).exists()) missing.add(new String[]{w[0], w[1], name});
            }
            if (!missing.isEmpty()) {
                JSONArray guids = new JSONArray();
                for (String[] m : missing) guids.put(m[0]);
                JSONObject items = post(host, token, "webasseturls", new JSONObject().put("photoGuids", guids).toString())
                        .optJSONObject("items");
                for (String[] m : missing) {
                    JSONObject it = items == null ? null : items.optJSONObject(m[1]);
                    if (it == null) continue;
                    try {
                        download("https://" + it.getString("url_location") + it.getString("url_path"), new File(dir(c), m[2]));
                        changed = true;
                    } catch (Exception ignored) { }
                }
            }
            for (File f : photos(c)) if (!keep.contains(f.getName()) && f.delete()) changed = true;
            sp.edit().putLong("albumSynced", System.currentTimeMillis()).putString("albumError", "")
                    .putString("albumName", stream.optString("streamName", "")).apply();
        } catch (Exception e) {
            sp.edit().putString("albumError", String.valueOf(e.getMessage())).putLong("albumSynced", System.currentTimeMillis()).apply();
        } finally {
            running = false;
        }
        return changed;
    }

    private static JSONObject post(String host, String token, String op, String body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://" + host + "/" + token + "/sharedstreams/" + op).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setInstanceFollowRedirects(false);
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "text/plain");
        h.setRequestProperty("Origin", "https://www.icloud.com");
        OutputStream o = h.getOutputStream();
        o.write(body.getBytes("UTF-8"));
        o.close();
        int code = h.getResponseCode();
        InputStream in;
        try { in = h.getInputStream(); } catch (Exception e) { in = h.getErrorStream(); }
        String s = in == null ? "" : new String(read(in), "UTF-8");
        h.disconnect();
        if (code != 200 && code != 330) throw new Exception("iCloud answered " + code);
        return new JSONObject(s.isEmpty() ? "{}" : s);
    }

    private static void download(String url, File dest) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(60000);
        File tmp = new File(dest.getPath() + ".part");
        InputStream in = h.getInputStream();
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[32768];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        out.close();
        in.close();
        h.disconnect();
        if (tmp.length() < 1024 || !tmp.renameTo(dest)) { tmp.delete(); throw new Exception("download failed"); }
    }

    private static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        in.close();
        return b.toByteArray();
    }

    private Album() {}
}
