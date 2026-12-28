package ru.airat.vestahome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.browse.MediaBrowser;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;

import java.util.List;

/** Что играет в выбранном плеере и кнопки управления. Остальные плееры не показываются. */
final class Player implements MediaSessionManager.OnActiveSessionsChangedListener {
    interface Listener {
        void onPlayer();
        /** Плеер не заиграл из фона: открыть его незаметно. false, если это невозможно. */
        boolean openHidden();
        void onSilent();
    }

    private final Context c;
    private final Listener listener;
    private final ComponentName access;
    private final boolean system;       // системной сборке разрешение не нужно
    private MediaController now;
    private String bound;               // пакет выбранного плеера
    private boolean started;

    private static final long AGAIN = 2500, SEARCH = 4500, OPEN = 7500, GIVE_UP = 12000, GIVE_UP_OPENED = 15000, OPEN_REFUSED = 2000, WARM = 3000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaBrowser browser;
    private MediaController idle;       // сеанс, который плеер отдал при подключении, даже если он ещё не активен
    /** Чем закончился последний запуск музыки, для экрана «Данные машины». */
    String trace = "не запускался";
    private boolean refused;            // служба плеера нас не пускает, ждать её незачем
    private boolean late;               // ждать перестали, но плеер ещё может заиграть
    private long pressed;
    private boolean opened;
    private boolean raising;            // нажали «играть», ждём звука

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

    /** Привязать к одному приложению, null: плеер ещё не выбран. */
    void bind(String pkg) {
        if (pkg == null ? bound == null : pkg.equals(bound)) return;
        bound = pkg;
        refused = late = false;
        rest();
        leave();
        h.removeCallbacks(warm);
        h.postDelayed(warm, WARM);
        choose();
    }

    /** Музыку с телефона по Bluetooth открывает com.syu.bt, а сеанс у неё системный. */
    private boolean mine(String pkg) {
        return pkg.equals(bound) || "com.syu.bt".equals(bound) && pkg.equals("com.android.bluetooth");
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
        h.removeCallbacks(warm);
        h.postDelayed(warm, WARM);
    }

    void stop() {
        h.removeCallbacks(warm);
        if (started) manager().removeOnActiveSessionsChangedListener(this);
        started = false;
        rest();
        leave();
        attach(null);
    }

    private ComponentName key() { return system ? null : access; }

    private MediaSessionManager manager() {
        return (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) {
        choose();
    }

    /** У приложения бывает несколько сеансов: берём играющий, иначе самый недавний. */
    private void choose() {
        MediaController best = null;
        if (started) {
            try {
                for (MediaController m : manager().getActiveSessions(key())) {
                    if (bound == null || !mine(m.getPackageName())) continue;
                    if (best == null) best = m;
                    if (isPlaying(m)) { best = m; break; }
                }
            } catch (SecurityException e) {
                started = false;
            }
        }
        boolean fresh = best != null && now == null;
        attach(best);
        if (raising && playing()) {
            note("играет");
            rest();
        } else if (late && playing()) {
            late = false;
            note("всё же играет");
        }
        else if (raising && fresh) h.postDelayed(again, 500);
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
        if (raising) return;            // уже поднимаем, повторное нажатие поставило бы на паузу
        if (playing()) now.getTransportControls().pause();
        else if (bound == null) return;
        else if (!started) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);     // ответа плеера всё равно не увидим
        else raise();
    }

    /** Плеер поднимается, звука ещё нет. */
    boolean raising() { return raising; }

    /**
     * Заиграть без показа приложения. Сначала будим его службу в фоне, потом повторяем просьбу,
     * и только если звука так и нет, просим экран открыть плеер незаметно.
     */
    private void raise() {
        raising = true;
        late = false;
        pressed = SystemClock.uptimeMillis();
        trace = "нажали";
        if (now != null) note("сеанс есть");
        if (refused && now == null) note("службы нет, шлём кнопку");
        if (!ask() && (refused || !connect())) key(KeyEvent.KEYCODE_MEDIA_PLAY);
        h.postDelayed(again, AGAIN);
        h.postDelayed(search, SEARCH);
        h.postDelayed(open, refused && now == null ? OPEN_REFUSED : OPEN);
        h.postDelayed(silent, GIVE_UP);
        listener.onPlayer();
    }

    private void note(String s) { trace += ", " + s + " (" + (SystemClock.uptimeMillis() - pressed + 500) / 1000 + " с)"; }

    private boolean ask() {
        MediaController m = now != null ? now : idle;
        if (m != null) m.getTransportControls().play();
        return m != null;
    }

    private void rest() {
        raising = opened = false;
        for (Runnable r : new Runnable[]{again, search, open, silent}) h.removeCallbacks(r);
    }

    private final Runnable again = new Runnable() {
        @Override public void run() {
            if (!raising || playing()) return;
            ask();
            if (now == null) key(KeyEvent.KEYCODE_MEDIA_PLAY);
            if (opened) h.postDelayed(this, AGAIN);      // открытый плеер может загружаться долго
        }
    };

    /** Пустой поиск по правилам Android значит «включи что-нибудь»: для плеера, которому нечего продолжать. */
    private final Runnable search = new Runnable() {
        @Override public void run() {
            MediaController m = now != null ? now : idle;
            if (!raising || playing() || m == null) return;
            note("просьба включить что-нибудь");
            m.getTransportControls().playFromSearch("", null);
        }
    };

    private final Runnable open = new Runnable() {
        @Override public void run() {
            if (!raising || !listener.openHidden()) return;
            note("открыт за снимком");
            h.removeCallbacks(silent);
            h.postDelayed(silent, GIVE_UP_OPENED);
            opened = true;
            h.removeCallbacks(again);
            h.postDelayed(again, AGAIN);
        }
    };

    private final Runnable silent = new Runnable() {
        @Override public void run() {
            if (!raising) return;
            rest();
            late = true;
            note("звука нет");
            listener.onPlayer();
            listener.onSilent();
        }
    };

    /**
     * Служба, через которую плееры отдают музыку машине и часам: её подключение запускает плеер без окна.
     * Подключаемся заранее, пока открыт главный экран, чтобы музыка начиналась сразу.
     */
    private boolean connect() {
        if (browser != null) return true;
        if (bound == null) return false;
        List<ResolveInfo> to = c.getPackageManager().queryIntentServices(
                new Intent("android.media.browse.MediaBrowserService").setPackage(bound), 0);
        if (to.isEmpty()) {
            if (raising) note("фоновой службы нет");
            return false;
        }
        browser = new MediaBrowser(c, new ComponentName(bound, to.get(0).serviceInfo.name), new MediaBrowser.ConnectionCallback() {
            @Override public void onConnected() {
                if (browser == null) return;
                refused = false;
                idle = new MediaController(c, browser.getSessionToken());
                if (!raising) return;
                note("служба подключена");
                ask();
            }
            @Override public void onConnectionSuspended() { idle = null; }
            @Override public void onConnectionFailed() {
                leave();
                refused = true;
                if (!raising) return;
                note("служба отказала");
                key(KeyEvent.KEYCODE_MEDIA_PLAY);
                if (opened || now != null) return;
                h.removeCallbacks(open);
                h.postDelayed(open, OPEN_REFUSED);
            }
        }, null);
        try {
            browser.connect();
            return true;
        } catch (RuntimeException e) {
            leave();
            return false;
        }
    }

    private final Runnable warm = new Runnable() { @Override public void run() { if (started) connect(); } };

    private void leave() {
        final MediaBrowser b = browser;
        browser = null;
        idle = null;
        if (b == null) return;
        // Играющий плеер к этому времени держит себя сам.
        h.postDelayed(new Runnable() { @Override public void run() { b.disconnect(); } }, 5000);
    }

    void next() {
        if (now == null) key(KeyEvent.KEYCODE_MEDIA_NEXT); else now.getTransportControls().skipToNext();
    }

    void prev() {
        if (now == null) key(KeyEvent.KEYCODE_MEDIA_PREVIOUS); else now.getTransportControls().skipToPrevious();
    }

    /** Плеер ещё не запущен или трек не виден: шлём медиакнопку прямо выбранному приложению. */
    private void key(int code) {
        if (bound == null) return;
        Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(bound)
                // Плеер, закрытый системой принудительно, без этого флага кнопку не получит.
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND);
        List<ResolveInfo> to = c.getPackageManager().queryBroadcastReceivers(i, 0);
        if (to.isEmpty()) {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
            return;
        }
        i.setComponent(new ComponentName(bound, to.get(0).activityInfo.name));
        for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP})
            c.sendBroadcast(new Intent(i).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(action, code)));
    }
}
