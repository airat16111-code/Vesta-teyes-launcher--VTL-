package ru.airat.vestahome;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.provider.Settings;
import android.view.KeyEvent;

import java.util.List;

/** Что играет сейчас и кнопки управления. Работает с любым плеером, который публикует MediaSession. */
final class Player implements MediaSessionManager.OnActiveSessionsChangedListener {
    interface Listener { void onPlayer(); }

    private final Context c;
    private final Listener listener;
    private final ComponentName access;
    private final boolean system;       // системной сборке разрешение не нужно
    private MediaController now;
    private boolean started;

    Player(Context c, Listener l) {
        this.c = c;
        this.listener = l;
        access = new ComponentName(c, MediaAccess.class);
        system = c.checkSelfPermission("android.permission.MEDIA_CONTENT_CONTROL") == PackageManager.PERMISSION_GRANTED;
    }

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { choose(); }
        @Override public void onMetadataChanged(MediaMetadata m) { listener.onPlayer(); }
        @Override public void onSessionDestroyed() { choose(); }
    };

    /** Виден ли текущий трек. */
    boolean allowed() { return system || notifications(); }

    /** Есть ли доступ к уведомлениям, из них берутся повороты. */
    boolean notifications() {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(access.flattenToString());
    }

    void start() {
        if (!started && allowed()) {
            try {
                manager().addOnActiveSessionsChangedListener(this, key());
                started = true;
            } catch (SecurityException e) {
                started = false;
            }
        }
        choose();
    }

    void stop() {
        if (started) manager().removeOnActiveSessionsChangedListener(this);
        started = false;
        attach(null);
    }

    private ComponentName key() { return system ? null : access; }

    private MediaSessionManager manager() {
        return (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) {
        choose();
    }

    /** Берём играющий сеанс; если все на паузе, самый недавний. */
    private void choose() {
        MediaController best = null;
        if (started) {
            try {
                for (MediaController m : manager().getActiveSessions(key())) {
                    if (best == null) best = m;
                    if (isPlaying(m)) { best = m; break; }
                }
            } catch (SecurityException e) {
                started = false;
            }
        }
        attach(best);
        listener.onPlayer();
    }

    private void attach(MediaController m) {
        if (now != null && m != null && now.getSessionToken().equals(m.getSessionToken())) return;
        if (now != null) now.unregisterCallback(cb);
        now = m;
        if (now != null) now.registerCallback(cb);
    }

    private static boolean isPlaying(MediaController m) {
        PlaybackState s = m.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    boolean playing() { return now != null && isPlaying(now); }
    String pkg() { return now == null ? null : now.getPackageName(); }

    private MediaMetadata meta() { return now == null ? null : now.getMetadata(); }

    String title() {
        MediaMetadata m = meta();
        if (m == null) return null;
        String s = m.getString(MediaMetadata.METADATA_KEY_TITLE);
        return s != null ? s : m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    }

    String artist() {
        MediaMetadata m = meta();
        if (m == null) return null;
        String s = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        return s != null ? s : m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
    }

    Bitmap art() {
        MediaMetadata m = meta();
        if (m == null) return null;
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        return b != null ? b : m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
    }

    void toggle() {
        if (now == null) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        else if (playing()) now.getTransportControls().pause();
        else now.getTransportControls().play();
    }

    void next() {
        if (now == null) key(KeyEvent.KEYCODE_MEDIA_NEXT); else now.getTransportControls().skipToNext();
    }

    void prev() {
        if (now == null) key(KeyEvent.KEYCODE_MEDIA_PREVIOUS); else now.getTransportControls().skipToPrevious();
    }

    /** Без доступа к плееру хотя бы шлём обычную медиакнопку. */
    private void key(int code) {
        AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }
}
