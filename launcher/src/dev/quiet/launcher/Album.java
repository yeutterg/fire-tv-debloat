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
 * Shows photos from up to MAX_ALBUMS iCloud Shared Albums (ones with "Public Website" on) without
 * mirroring them. The TV keeps at most CACHE photos, each shrunk to screen size (about 0.4 MB),
 * and each sync replaces them with another random set drawn from all the albums together. Uses
 * the same unauthenticated web endpoints as an album's public page. No Apple login.
 */
final class Album {
    static final int CACHE = 15, SWAP = 15, MAX_ALBUMS = 5, W = 1920, H = 1080;
    private static final String B62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static volatile boolean running;

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "album");
        d.mkdirs();
        return d;
    }

    /** The saved albums, as link tokens. */
    static List<String> tokens(SharedPreferences sp) {
        String all = sp.getString("albums", null);
        if (all == null) all = sp.getString("album", "");   // saved before several albums were allowed
        List<String> out = new ArrayList<String>();
        for (String t : all.split("\n")) if (!t.isEmpty() && !out.contains(t) && out.size() < MAX_ALBUMS) out.add(t);
        return out;
    }

    static void save(SharedPreferences sp, List<String> tokens) {
        sp.edit().putString("albums", android.text.TextUtils.join("\n", tokens)).remove("album").putLong("albumSynced", 0).apply();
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
        return s.matches("[0-9A-Za-z_-]{8,160}") ? s : "";
    }

    private static String host(String t) {
        int n = t.charAt(0) == 'A' ? B62.indexOf(t.charAt(1)) : B62.indexOf(t.charAt(1)) * 62 + B62.indexOf(t.charAt(2));
        return "p" + (n < 10 ? "0" : "") + n + "-sharedstreams.icloud.com";
    }

    /** Runs on the caller's (background) thread. Returns true if the set of local photos changed. */
    static boolean sync(Context c) {
        SharedPreferences sp = c.getSharedPreferences(Ui.PREFS, 0);
        List<String> tokens = tokens(sp);
        if (tokens.isEmpty() || running) return false;
        running = true;
        boolean changed = false;
        try {
            // Every landscape still photo in every album: file name -> {token, host, guid, checksum of the largest rendition}.
            java.util.Map<String, String[]> pool = new java.util.HashMap<String, String[]>();
            boolean complete = true;
            SharedPreferences.Editor ed = sp.edit();
            for (String token : tokens) {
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
                    int count = 0;
                    for (int i = 0; i < photos.length(); i++) {
                        JSONObject p = photos.getJSONObject(i);
                        if ("video".equalsIgnoreCase(p.optString("mediaAssetType"))) continue;
                        JSONObject ds = p.optJSONObject("derivatives");
                        if (ds == null) continue;
                        String best = null;
                        int bestH = 0;
                        boolean wide = false;
                        for (Iterator<String> it = ds.keys(); it.hasNext(); ) {
                            JSONObject d = ds.getJSONObject(it.next());
                            int h = Math.max(d.optInt("height", 0), d.optInt("width", 0));
                            if (best == null || h > bestH) {
                                best = d.optString("checksum");
                                bestH = h;
                                wide = d.optInt("width", 0) > d.optInt("height", 0);
                            }
                        }
                        // Landscape only: portraits lose too much when cropped to a TV screen.
                        if (!wide || best == null || best.isEmpty()) continue;
                        String guid = p.getString("photoGuid");
                        pool.put(guid.replaceAll("[^0-9A-Za-z-]", "") + ".jpg", new String[]{token, host, guid, best});
                        count++;
                    }
                    ed.putString("name." + token, stream.optString("streamName", "")).putInt("count." + token, count)
                            .putString("error." + token, "");
                } catch (Exception e) {
                    complete = false;
                    ed.putString("error." + token, String.valueOf(e.getMessage()));
                }
            }
            ed.apply();

            List<File> have = photos(c);
            // Photos that left the albums go, but only when every album answered: a failed album keeps its photos.
            if (complete) for (File f : new ArrayList<File>(have))
                if (!pool.containsKey(f.getName())) { f.delete(); have.remove(f); changed = true; }
            List<String> candidates = new ArrayList<String>(pool.keySet());
            for (File f : have) candidates.remove(f.getName());
            java.util.Collections.shuffle(candidates);
            int need = have.size() < CACHE ? CACHE - have.size() : SWAP;
            List<String> pick = candidates.subList(0, Math.min(need, candidates.size()));
            // Download addresses are asked for one album at a time.
            java.util.Map<String, List<String>> byAlbum = new java.util.LinkedHashMap<String, List<String>>();
            for (String name : pick) {
                String token = pool.get(name)[0];
                if (!byAlbum.containsKey(token)) byAlbum.put(token, new ArrayList<String>());
                byAlbum.get(token).add(name);
            }
            for (java.util.Map.Entry<String, List<String>> e : byAlbum.entrySet()) {
                try {
                    JSONArray guids = new JSONArray();
                    for (String name : e.getValue()) guids.put(pool.get(name)[2]);
                    JSONObject items = post(pool.get(e.getValue().get(0))[1], e.getKey(), "webasseturls",
                            new JSONObject().put("photoGuids", guids).toString()).optJSONObject("items");
                    for (String name : e.getValue()) {
                        JSONObject it = items == null ? null : items.optJSONObject(pool.get(name)[3]);
                        if (it == null) continue;
                        try {
                            download("https://" + it.getString("url_location") + it.getString("url_path"), new File(dir(c), name));
                            changed = true;
                        } catch (Exception ignored) { }
                    }
                } catch (Exception ex) {
                    sp.edit().putString("error." + e.getKey(), String.valueOf(ex.getMessage())).apply();
                }
            }
            // Drop the oldest so the cache never exceeds CACHE photos.
            List<File> now = photos(c);
            java.util.Collections.sort(now, new java.util.Comparator<File>() {
                @Override public int compare(File x, File y) { return Long.compare(x.lastModified(), y.lastModified()); }
            });
            for (int i = 0; now.size() - i > CACHE; i++) now.get(i).delete();
        } finally {
            sp.edit().putLong("albumSynced", System.currentTimeMillis()).apply();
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
        if (tmp.length() < 1024) { tmp.delete(); throw new Exception("download failed"); }
        // Re-save cropped to exactly the screen's shape and size: less disk, and less memory when shown.
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(tmp.getPath(), o);
        int sample = 1;
        while (o.outWidth / (sample * 2) >= W && o.outHeight / (sample * 2) >= H) sample *= 2;
        o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = sample;
        android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(tmp.getPath(), o);
        tmp.delete();
        if (bm == null) throw new Exception("not an image");
        float scale = Math.max((float) W / bm.getWidth(), (float) H / bm.getHeight());
        int cw = Math.min(bm.getWidth(), Math.round(W / scale)), ch = Math.min(bm.getHeight(), Math.round(H / scale));
        // Portraits keep their upper part, where faces usually are; landscapes are centred.
        int top = bm.getHeight() > bm.getWidth() ? (bm.getHeight() - ch) / 4 : (bm.getHeight() - ch) / 2;
        android.graphics.Matrix m = new android.graphics.Matrix();
        if (scale < 1f) m.setScale(scale, scale);
        android.graphics.Bitmap fit = android.graphics.Bitmap.createBitmap(bm, (bm.getWidth() - cw) / 2, top, cw, ch, m, true);
        if (fit != bm) bm.recycle();
        bm = fit;
        FileOutputStream fo = new FileOutputStream(tmp);
        bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, fo);
        fo.close();
        bm.recycle();
        if (!tmp.renameTo(dest)) { tmp.delete(); throw new Exception("save failed"); }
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
