package dev.quiet.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers what was playing so the home screen can offer it again. Notification-listener access is
 * only the gate Android puts on reading media sessions; this service never reads notifications.
 */
public class MediaWatchService extends NotificationListenerService implements MediaSessionManager.OnActiveSessionsChangedListener {
    private static final long MIN_DURATION = 10 * 60 * 1000; // ignore music tracks and trailers
    private final Map<MediaSession.Token, MediaController.Callback> watched = new HashMap<MediaSession.Token, MediaController.Callback>();
    private final Map<String, Long> lastWrite = new HashMap<String, Long>();

    @Override public void onListenerConnected() {
        try {
            MediaSessionManager m = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName me = new ComponentName(this, MediaWatchService.class);
            m.addOnActiveSessionsChangedListener(this, me);
            onActiveSessionsChanged(m.getActiveSessions(me));
        } catch (Exception ignored) { }
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) {
        if (list == null) return;
        for (final MediaController mc : list) {
            if (watched.containsKey(mc.getSessionToken())) continue;
            MediaController.Callback cb = new MediaController.Callback() {
                @Override public void onMetadataChanged(MediaMetadata md) { note(mc, true); }
                @Override public void onPlaybackStateChanged(PlaybackState ps) { note(mc, ps == null || ps.getState() != PlaybackState.STATE_PLAYING); }
                @Override public void onSessionDestroyed() { watched.remove(mc.getSessionToken()); }
            };
            watched.put(mc.getSessionToken(), cb);
            mc.registerCallback(cb);
            note(mc, true);
        }
    }

    private void note(MediaController mc, boolean force) {
        try {
            MediaMetadata md = mc.getMetadata();
            if (md == null) return;
            String pkg = mc.getPackageName();
            String title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            long dur = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (title == null || title.trim().isEmpty() || dur < MIN_DURATION) return;
            Apps.App app = Apps.find(this, pkg);
            String flat = title.replaceAll("[^A-Za-z0-9]", "");
            if (app != null && flat.equalsIgnoreCase(app.label.replaceAll("[^A-Za-z0-9]", ""))) return; // just the app's name
            String key = pkg + "|" + title;
            long now = SystemClock.elapsedRealtime();
            Long prev = lastWrite.get(key);
            if (!force && prev != null && now - prev < 30000) return;
            lastWrite.put(key, now);
            long pos = 0;
            PlaybackState ps = mc.getPlaybackState();
            if (ps != null) {
                pos = ps.getPosition();
                if (ps.getState() == PlaybackState.STATE_PLAYING)
                    pos += (long) ((now - ps.getLastPositionUpdateTime()) * ps.getPlaybackSpeed());
            }
            Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            Shows.record(this, pkg, title.trim(), Math.max(0, pos), dur, art);
        } catch (Exception ignored) { }
    }
}
