package ru.airat.vestahome;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HomeActivity extends Activity implements Player.Listener, Gps.Listener, Car.Listener {
    private static final int FAV_COUNT = 5;
    private static final Locale RU = new Locale("ru");

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private Apps apps;
    private Player player;
    private Gps gps;
    private Car car;
    private Ui ui;

    private FrameLayout root, content, overlay;
    private int builtW, builtH;
    private boolean resumed, narrow, loading, reload, openingFull, mapFailed;
    private int tries;

    private ImageView art, artIcon, playBtn, turn;
    private TextView title, artist, clock, date, speed, volts, trip, tripTime, phoneName, navBig, navText, eta, left, time;
    private ImageView slotIcon;
    private View artShade, railBg;
    private LinearLayout favRow, navFacts, navButtons;
    private FrameLayout navFrame;
    private NavWindow navWindow;
    private TextView busText;
    private Bitmap shownArt;

    private interface Pick { void on(Apps.App a); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        apps = new Apps(this, prefs);
        player = new Player(this, this);
        gps = new Gps(this, prefs, this);
        navWindow = new NavWindow(this, prefs);
        apps.onLaunch = new Runnable() { @Override public void run() { navWindow.hide(); } };
        car = new Car(this, this);
        car.start();
        if (Sys.get.system()) Sys.get.prop(Sys.LAUNCHER, getPackageName());

        // Флаг окна нужен вместе с флагами вида: он действует и тогда, когда фокус у карты Навигатора.
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        fullscreen();
        root = new FrameLayout(this);
        content = new FrameLayout(this);
        railBg = new View(this);
        root.addView(railBg, new FrameLayout.LayoutParams(0, 0));
        root.addView(content, match());
        setContentView(root);
        // Если прошивка всё же оставит свою строку или кнопки, под них остаётся место.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                content.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                        in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in;
            }
        });
        content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int bt, int ol, int ot, int or, int ob) {
                final int w = r - l - v.getPaddingLeft() - v.getPaddingRight();
                final int hh = bt - t - v.getPaddingTop() - v.getPaddingBottom();
                if (w > 0 && hh > 0 && (w != builtW || hh != builtH)) {
                    builtW = w;
                    builtH = hh;
                    h.post(new Runnable() { @Override public void run() { build(); } });
                }
            }
        });

        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packages, f);
        registerReceiver(pipDied, new IntentFilter("com.lsec.pipdie"));

        if (!gps.allowed() && !prefs.getBoolean("askedGps", false)) {
            prefs.edit().putBoolean("askedGps", true).apply();
            askGps();
        }
    }

    /** Весь экран наш. Строка состояния выезжает на время, если провести пальцем от верхнего края. */
    private void fullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) fullscreen();
    }

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadApps(); }
    };

    private final BroadcastReceiver pipDied = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            navWindow.died();
            showRoute();
        }
    };

    @Override protected void onDestroy() {
        unregisterReceiver(packages);
        unregisterReceiver(pipDied);
        car.stop();
        gps.stop();
        super.onDestroy();
    }

    @Override protected void onStart() {
        super.onStart();
        player.start();
        gps.start();
        MediaAccess.onRoute = new Runnable() { @Override public void run() { showRoute(); } };
        h.post(tick);
    }

    @Override protected void onStop() {
        h.removeCallbacks(tick);
        player.stop();
        if (!Sys.get.system()) gps.stop();
        MediaAccess.onRoute = null;
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        openingFull = false;
        placeNavigator();
    }

    @Override protected void onPause() {
        resumed = false;
        h.removeCallbacks(navigator);
        h.removeCallbacks(checkMap);
        // Иначе карта останется поверх открытого приложения.
        if (!openingFull) navWindow.hide();
        super.onPause();
    }

    /** Ставит окно Навигатора на карточку, когда экран уже разложен. */
    private void placeNavigator() {
        h.removeCallbacks(navigator);
        tries = 0;
        h.postDelayed(navigator, 500);
    }

    private final Runnable navigator = new Runnable() {
        @Override public void run() {
            Apps.App a = apps.slot(Apps.NAV);
            if (!resumed || navFrame == null || navFrame.getWidth() == 0 || overlay != null || a == null || !navWindow.active()) return;
            int[] at = new int[2];
            navFrame.getLocationOnScreen(at);
            navWindow.show(apps, a, new android.graphics.Rect(at[0], at[1], at[0] + navFrame.getWidth(), at[1] + navFrame.getHeight()));
            h.removeCallbacks(checkMap);
            h.postDelayed(checkMap, 1500);
        }
    };

    /** Первый запуск после включения прошивка иногда пропускает, тогда пробуем ещё раз. */
    private final Runnable checkMap = new Runnable() {
        @Override public void run() {
            if (!resumed || overlay != null || !navWindow.active()) return;
            boolean ok = navWindow.visible();
            if (!ok && tries++ < 1) { navigator.run(); return; }
            mapFailed = !ok;
            showRoute();
        }
    };

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeOverlay();
    }

    @Override public void onBackPressed() {
        closeOverlay();     // с главного экрана уходить некуда
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (ui != null && ui.night != isNight()) build();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        gps.start();
        onGps();
    }

    private void askGps() {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            h.postDelayed(this, 1000);
            if (ui == null) return;
            if (ui.night != isNight() && overlay == null) { build(); return; }
            showTime();
            onGps();
        }
    };

    private boolean isNight() {
        String m = prefs.getString("night", "auto");
        return m.equals("auto") ? autoNight() : m.equals("sun") ? isDark() : m.equals("on");
    }

    /** Вместе с ближним светом, как подсветка у штатной оболочки. Пока магнитола молчит о свете, по закату. */
    private boolean autoNight() {
        return car.lights < 0 ? isDark() : car.lights == 1;
    }

    private boolean isDark() {
        return Sun.isDark(System.currentTimeMillis(), gps.lat, gps.lon, gps.known);
    }

    // ---------- главный экран ----------

    private void build() {
        if (builtW == 0) return;
        closeOverlay();
        narrow = builtW < builtH * 1.25f;    // половина экрана в режиме двух приложений
        ui = new Ui(this, Math.min(builtW / (narrow ? 1000f : 2000f), (builtH + content.getPaddingTop()) / 1200f), isNight());
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ui.bgTop, ui.bgBottom}));
        content.removeAllViews();
        date = speed = volts = trip = tripTime = phoneName = null;
        navFrame = null;
        shownArt = null;

        LinearLayout page = ui.row();
        page.setGravity(Gravity.FILL_VERTICAL);
        int railW = ui.px(narrow ? 130 : 158);
        page.addView(rail(), Ui.lp(railW, ViewGroup.LayoutParams.MATCH_PARENT, 0));
        // Фон полосы идёт на всю высоту, чтобы не обрываться под строкой состояния.
        railBg.setBackgroundColor(ui.rail);
        railBg.setLayoutParams(new FrameLayout.LayoutParams(content.getPaddingLeft() + railW, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout main = ui.col();
        main.setPadding(ui.px(30), 0, ui.px(32), ui.px(46));
        // Наверху место строки состояния. Если прошивка её не показывает, рисуем дату сами.
        if (content.getPaddingTop() == 0) {
            date = ui.text("", 34, ui.dim, ui.regular());
            date.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            main.addView(date, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(118), 0));
        } else {
            main.addView(ui.gap(1, 24));
        }
        LinearLayout cards = ui.row();
        if (!narrow) {
            cards.addView(carCard(), Ui.lp(ui.px(186), ViewGroup.LayoutParams.MATCH_PARENT, 0));
            cards.addView(ui.gap(30, 1));
        }
        LinearLayout grid = ui.col();
        LinearLayout top = ui.row();
        top.addView(musicCard(), Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 504));
        if (!narrow) {
            top.addView(ui.gap(30, 1));
            top.addView(navCard(), Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1090));
        }
        grid.addView(top, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        grid.addView(ui.gap(1, 30));
        LinearLayout bottom = ui.row();
        bottom.addView(appsCard(), Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 965));
        if (!narrow) {
            bottom.addView(ui.gap(30, 1));
            bottom.addView(phoneCard(), Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 682));
        }
        grid.addView(bottom, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(338), 0));
        cards.addView(grid, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        main.addView(cards, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(main, Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        content.addView(page, match());

        showFavourites();
        showTime();
        onPlayer();
        onGps();
        onCar();
        loadApps();
    }

    /** Левая полоса как у Teyes: часы, голос, настройки, приложения и навигация внизу. */
    private View rail() {
        LinearLayout r = ui.col();
        r.setGravity(Gravity.CENTER_HORIZONTAL);
        clock = ui.text("", narrow ? 40 : 47, ui.text, ui.regular());
        clock.setEllipsize(null);
        clock.setGravity(Gravity.CENTER);
        r.addView(clock, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(content.getPaddingTop() == 0 ? 170 : 120), 0));
        slotButton(railButton(r, R.drawable.ic_voice, "Голосовой помощник", 104), "Голосовой помощник", Apps.VOICE);
        railButton(r, R.drawable.ic_settings, "Настройки", 82).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        railButton(r, R.drawable.ic_apps, "Приложения", 82).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showApps(); }
        });
        FrameLayout nav = new FrameLayout(this);
        nav.setContentDescription("Навигация");
        nav.setBackground(new NavTile(ui));
        nav.setClickable(true);
        nav.setFocusable(true);
        ImageView i = ui.icon(R.drawable.ic_nav, 88, ui.text);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.px(88), ui.px(88), Gravity.CENTER);
        p.topMargin = ui.px(26);
        nav.addView(i, p);
        slotButton(nav, "Навигация", Apps.NAV);
        nav.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openNavigator(); }
        });
        r.addView(nav, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(200), 0));
        return r;
    }

    private View railButton(LinearLayout r, int icon, String label, float size) {
        LinearLayout b = ui.col();
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(label);
        b.setBackground(ui.button(0, 0, 22));
        b.setClickable(true);
        b.setFocusable(true);
        b.addView(ui.icon(icon, size, ui.text));
        r.addView(b, Ui.lp(ui.px(narrow ? 110 : 130), 0, 1));
        return b;
    }

    /** Короткое нажатие открывает приложение, долгое меняет его. */
    private void slotButton(View b, final String label, final String key) {
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Apps.App a = apps.slot(key);
                if (a != null) {
                    if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
                } else if (!key.equals(Apps.VOICE) || !apps.launch(new Intent(Intent.ACTION_VOICE_COMMAND))) {
                    pickSlot(label, key, true);
                }
            }
        });
        b.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { pickSlot(label, key, false); return true; }
        });
    }

    private void pickSlot(String label, final String key, final boolean open) {
        showGrid("Кнопка «" + label + "»: выберите приложение", new Pick() {
            @Override public void on(Apps.App a) {
                apps.assign(key, a);
                closeOverlay();
                showPhone();
                showRoute();
                if (open) apps.launch(a);
            }
        });
    }

    private View musicCard() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(ui.panelBg());
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPlayer(); }
        });

        final android.graphics.Path corners = new android.graphics.Path();
        art = new ImageView(this) {
            @Override protected void onDraw(android.graphics.Canvas g) {
                corners.reset();
                corners.addRoundRect(0, 0, getWidth(), getHeight(), ui.px(22), ui.px(22), android.graphics.Path.Direction.CW);
                g.clipPath(corners);
                super.onDraw(g);
            }
        };
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(art, match());
        artShade = new View(this);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(ui.bgBottom & 0xFFFFFF) | 0xC8000000, (ui.bgBottom & 0xFFFFFF) | 0x50000000, (ui.bgBottom & 0xFFFFFF) | 0xD8000000});
        shade.setCornerRadius(ui.px(22));
        artShade.setBackground(shade);
        card.addView(artShade, match());

        LinearLayout body = ui.col();
        body.setPadding(ui.px(44), ui.px(30), ui.px(28), ui.px(38));
        LinearLayout head = ui.row();
        title = ui.text("", 42, ui.text, ui.medium());
        head.addView(title, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView source = ui.icon(R.drawable.ic_note, 80, ui.dim);
        source.setPadding(ui.px(16), ui.px(16), ui.px(16), ui.px(16));
        source.setContentDescription("Сменить плеер");
        source.setBackground(ui.button(0, 0, 22));
        source.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickSlot("Плеер", Apps.MUSIC, true); }
        });
        head.addView(source);
        body.addView(head, wide());
        body.addView(ui.gap(1, 8));
        artist = ui.text("", 30, ui.dim, ui.regular());
        artist.setSingleLine(false);
        artist.setMaxLines(2);
        body.addView(artist, wide());

        FrameLayout mid = new FrameLayout(this);
        artIcon = ui.icon(R.drawable.ic_note, 190, ui.faint);
        mid.addView(artIcon, new FrameLayout.LayoutParams(ui.px(190), ui.px(190), Gravity.CENTER));
        body.addView(mid, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout keys = ui.row();
        keys.addView(mediaKey(R.drawable.ic_prev, "Предыдущий трек", 58, new Runnable() { @Override public void run() { player.prev(); } }), Ui.lp(0, ui.px(130), 1));
        playBtn = mediaKey(R.drawable.ic_play, "Играть или пауза", 72, new Runnable() { @Override public void run() { player.toggle(); } });
        playBtn.setBackground(ui.button(0x26FFFFFF, 0, 65));
        keys.addView(playBtn, Ui.lp(ui.px(130), ui.px(130), 0));
        keys.addView(mediaKey(R.drawable.ic_next, "Следующий трек", 58, new Runnable() { @Override public void run() { player.next(); } }), Ui.lp(0, ui.px(130), 1));
        body.addView(keys, wide());
        card.addView(body, match());
        return card;
    }

    private ImageView mediaKey(int icon, String label, float size, final Runnable run) {
        ImageView v = ui.icon(icon, size, ui.text);
        int pad = (ui.px(130) - ui.px(size)) / 2;
        v.setPadding(0, pad, 0, pad);
        v.setContentDescription(label);
        v.setBackground(ui.button(0, 0, 22));
        v.setFocusable(true);
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { run.run(); }
        });
        return v;
    }

    /** Узкий столбец рядом с полосой: скорость, напряжение, поездка и свет. Нет данных, стоит прочерк. */
    private View carCard() {
        LinearLayout card = ui.col();
        card.setBackground(ui.panelBg());
        card.setPadding(0, ui.px(18), 0, ui.px(18));
        speed = param(card, "км/ч", 80, "Скорость", new Runnable() {
            @Override public void run() { if (!gps.allowed()) fixGps(); }
        });
        volts = param(card, "вольт", 50, "Напряжение", new Runnable() { @Override public void run() { showBus(); } });
        Runnable reset = new Runnable() { @Override public void run() { showTrip(); } };
        trip = param(card, "км", 50, "Путь за поездку", reset);
        tripTime = param(card, "в пути", 50, "Время в пути", reset);

        LinearLayout b = ui.col();
        b.setGravity(Gravity.CENTER);
        b.setContentDescription("Ночной вид");
        b.setBackground(ui.button(0, 0, 22));
        b.setFocusable(true);
        b.addView(ui.icon(R.drawable.ic_lights, 66, ui.night ? ui.text : ui.dim));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                boolean on = !ui.night;
                prefs.edit().putString("night", on == autoNight() ? "auto" : on ? "on" : "off").apply();
                build();
                placeNavigator();
            }
        });
        card.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.8f));
        return card;
    }

    private TextView param(LinearLayout card, String unit, float size, String label, final Runnable run) {
        LinearLayout l = ui.col();
        l.setGravity(Gravity.CENTER);
        l.setContentDescription(label);
        l.setBackground(ui.button(0, 0, 22));
        l.setFocusable(true);
        l.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        TextView v = ui.text("–", size, ui.text, ui.medium());
        v.setGravity(Gravity.CENTER);
        l.addView(v, wide());
        l.addView(ui.gap(1, 4));
        TextView u = ui.text(unit, 26, ui.dim, ui.regular());
        u.setGravity(Gravity.CENTER);
        l.addView(u, wide());
        card.addView(l, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, size > 60 ? 1.25f : 1));
        View line = new View(this);
        line.setBackgroundColor(ui.panelEdge);
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.px(1.5f)), 0);
        p.leftMargin = p.rightMargin = ui.px(28);
        card.addView(line, p);
        return v;
    }

    /** Большая карточка целиком отдана Навигатору: поверх неё прошивка ставит живое окно, без него видны подсказки маршрута. */
    private View navCard() {
        navFrame = new FrameLayout(this);
        navFrame.setContentDescription("Карточка навигатора");
        navFrame.setBackground(ui.button(ui.panel, ui.panelEdge, 22));
        navFrame.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { openNavigator(); }
        });
        navFrame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View x) { pickSlot("Навигация", Apps.NAV, false); return true; }
        });
        LinearLayout body = ui.col();
        body.setPadding(ui.px(52), ui.px(40), ui.px(52), ui.px(40));
        LinearLayout now = ui.row();
        turn = ui.icon(R.drawable.ic_nav, 190, ui.text);
        now.addView(turn);
        LinearLayout words = ui.col();
        words.setPadding(ui.px(48), 0, 0, 0);
        navBig = ui.text("", 104, ui.text, ui.medium());
        navText = ui.text("", 42, ui.dim, ui.regular());
        navText.setSingleLine(false);
        navText.setMaxLines(3);
        words.addView(navBig, wide());
        words.addView(ui.gap(1, 14));
        words.addView(navText, wide());
        now.addView(words, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        body.addView(now, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        navFacts = ui.row();
        eta = fact(navFacts, "Прибытие");
        left = fact(navFacts, "Осталось");
        time = fact(navFacts, "Ещё ехать");
        body.addView(navFacts, wide());

        navButtons = ui.row();
        body.addView(navButtons, wide());
        navFrame.addView(body, match());
        showRoute();
        return navFrame;
    }

    private TextView fact(LinearLayout row, String name) {
        LinearLayout l = ui.col();
        TextView v = ui.text("", 52, ui.text, ui.regular());
        l.addView(v, wide());
        l.addView(ui.gap(1, 6));
        l.addView(ui.text(name, 28, ui.dim, ui.regular()), wide());
        row.addView(l, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return v;
    }

    private void navButton(String label, final Runnable run) {
        TextView b = ui.text(label, 32, ui.text, ui.regular());
        b.setGravity(Gravity.CENTER);
        b.setBackground(ui.button(ui.panelEdge, 0, 18));
        b.setFocusable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        LinearLayout.LayoutParams p = Ui.lp(0, ui.px(100), 1);
        if (navButtons.getChildCount() > 0) p.leftMargin = ui.px(20);
        navButtons.addView(b, p);
    }

    /** Подсказка маршрута из уведомления Навигатора, а без маршрута состояние и кнопки. */
    private void showRoute() {
        if (navFrame == null) return;
        Route r = MediaAccess.route;
        Apps.App a = apps.slot(Apps.NAV);
        navFacts.setVisibility(r != null && r.eta.length() > 0 ? View.VISIBLE : View.GONE);
        navButtons.setVisibility(r == null ? View.VISIBLE : View.GONE);
        navBig.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(r == null ? 54 : 104));
        if (r != null) {
            set(navBig, r.distance);
            set(navText, r.maneuver);
            set(eta, r.eta);
            set(left, r.left);
            set(time, r.time);
            if (r.icon != null) turn.setImageBitmap(r.icon); else turn.setImageResource(R.drawable.ic_nav);
            if (r.icon != null && !r.tint) turn.clearColorFilter(); else turn.setColorFilter(ui.text);
            return;
        }
        turn.setImageResource(R.drawable.ic_nav);
        turn.setColorFilter(ui.dim);
        navButtons.removeAllViews();
        if (a == null) {
            set(navBig, "Навигатор не найден");
            set(navText, "Установите Яндекс Навигатор или выберите другой");
            navButton("Выбрать", new Runnable() { @Override public void run() { pickSlot("Навигация", Apps.NAV, false); } });
            return;
        }
        set(navBig, a.label);
        boolean map = navWindow.active();
        set(navText, map && mapFailed ? "Карта не открылась. Перезагрузите магнитолу и попробуйте ещё раз"
                : map ? "Карта откроется здесь"
                : player.notifications() ? "Включите в нём «Фоновую навигацию», и повороты появятся здесь"
                : "Нужен доступ, чтобы показывать повороты");
        navButton("Открыть", new Runnable() { @Override public void run() { openNavigator(); } });
        if (map) navButton("Карта на этом месте", new Runnable() { @Override public void run() { placeNavigator(); } });
        else if (!player.notifications())
            navButton("Дать доступ", new Runnable() { @Override public void run() { openMediaAccess(); } });
    }

    private void openNavigator() {
        Apps.App a = apps.slot(Apps.NAV);
        if (a == null) pickSlot("Навигация", Apps.NAV, true);
        else if (!(openingFull = navWindow.full(apps, a))) toast("Не удалось открыть «" + a.label + "»");
    }

    private void note(LinearLayout list, String s) {
        TextView t = ui.text(s, 34, ui.text, ui.regular());
        t.setSingleLine(false);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(ui.px(8), ui.px(10), 0, ui.px(40));
        list.addView(t, wide());
    }

    private void showTrip() {
        LinearLayout l = sheet("Поездка");
        note(l, "Путь и время в движении считаются по GPS. Новая поездка начинается сама после часа стоянки.");
        rowItem(l, "Начать заново", null, new Runnable() {
            @Override public void run() { gps.resetTrip(); closeOverlay(); onGps(); }
        });
    }

    /** Что на самом деле присылает шина этой машины. По снимку экрана можно добавить нужный параметр. */
    private void showBus() {
        LinearLayout l = sheet("Данные машины");
        final int add = prefs.getInt("voltsAdd", 4);
        rowItem(l, "Поправка напряжения", String.format(RU, "+%.1f В", add / 10f), new Runnable() {
            @Override public void run() {
                prefs.edit().putInt("voltsAdd", (add + 1) % 11).apply();
                onCar();
                showBus();
            }
        });
        busText = ui.text("", 30, ui.text, ui.regular());
        busText.setSingleLine(false);
        busText.setLineSpacing(0, 1.3f);
        busText.setPadding(ui.px(8), ui.px(10), 0, ui.px(40));
        l.addView(busText, wide());
        car.watch(true);
        onCar();
    }

    private static String codes(java.util.Map<Integer, String> m) {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<Integer, String> e : m.entrySet())
            if (e.getValue().length() > 0) b.append(e.getKey()).append('=').append(e.getValue()).append("   ");
        return b.length() == 0 ? "нет данных" : b.toString();
    }

    @Override public void onCar() {
        if (ui == null) return;
        if (ui.night != isNight() && overlay == null) { build(); return; }
        if (volts != null) {
            float v = car.voltage(prefs.getInt("voltsAdd", 4));
            set(volts, v == 0 ? "–" : String.format(RU, "%.1f", v));
        }
        if (busText != null) set(busText, (car.connected() ? "" : "Служба магнитолы не отвечает\n\n")
                + "Свет: " + (car.lights < 0 ? "нет данных" : car.lights == 1 ? "включён" : "выключен")
                + "\n\nМагнитола: " + codes(car.mainData) + "\n\nCAN: " + codes(car.canData));
    }

    private View appsCard() {
        LinearLayout card = ui.col();
        card.setBackground(ui.panelBg());
        card.setPadding(ui.px(30), ui.px(32), ui.px(30), ui.px(14));
        TextView cap = ui.text("Приложения", 27, ui.dim, ui.regular());
        cap.setPadding(ui.px(20), 0, 0, 0);
        card.addView(cap, wide());
        favRow = ui.row();
        card.addView(favRow, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return card;
    }

    /** На месте радио: телефон. Долгое нажатие ставит сюда любое другое приложение. */
    private View phoneCard() {
        LinearLayout card = ui.row();
        card.setBackground(ui.button(ui.panel, ui.panelEdge, 22));
        card.setPadding(ui.px(48), ui.px(32), ui.px(44), ui.px(32));
        card.setContentDescription("Телефон");
        card.setFocusable(true);
        LinearLayout t = ui.col();
        t.setGravity(Gravity.CENTER_VERTICAL);
        phoneName = ui.text("", 42, ui.text, ui.medium());
        t.addView(phoneName, wide());
        t.addView(ui.gap(1, 10));
        t.addView(ui.text("Открыть", 30, ui.dim, ui.regular()), wide());
        card.addView(t, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        slotIcon = new ImageView(this);
        card.addView(slotIcon, Ui.lp(ui.px(200), ui.px(200), 0));
        slotButton(card, "Карточка справа", Apps.PHONE);
        showPhone();
        return card;
    }

    private void showPhone() {
        if (phoneName == null) return;
        Apps.App a = apps.slot(Apps.PHONE);
        boolean own = a != null && apps.isAssigned(Apps.PHONE);
        set(phoneName, own ? a.label : "Телефон");
        slotIcon.setBackground(own ? null : ui.box(ui.pressed, 0, 18));
        int p = ui.px(own ? 20 : 58);
        slotIcon.setPadding(p, p, p, p);
        if (own) {
            slotIcon.setImageBitmap(a.icon);
            slotIcon.setColorFilter(iconFilter());
        } else {
            slotIcon.setImageResource(R.drawable.ic_phone);
            slotIcon.setColorFilter(ui.text);
        }
    }

    private void showFavourites() {
        favRow.removeAllViews();
        int n = narrow ? 4 : FAV_COUNT;
        for (int i = 0; i < n; i++) {
            final String key = Apps.FAV + i;
            final Apps.App a = apps.slot(key);
            View tile = tile(a, 112, 25);
            tile.setBackground(ui.button(0, 0, 22));
            tile.setClickable(true);
            tile.setFocusable(true);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (a == null) pickFavourite(key);
                    else if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
                }
            });
            tile.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (a == null) pickFavourite(key); else favouriteMenu(key, a);
                    return true;
                }
            });
            LinearLayout.LayoutParams p = Ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            favRow.addView(tile, p);
        }
    }

    private void pickFavourite(final String key) {
        showGrid("Что поставить на главный экран", new Pick() {
            @Override public void on(Apps.App a) {
                apps.assign(key, a);
                closeOverlay();
                showFavourites();
            }
        });
    }

    private void favouriteMenu(final String key, Apps.App a) {
        LinearLayout list = sheet(a.label);
        rowItem(list, "Заменить", null, new Runnable() { @Override public void run() { pickFavourite(key); } });
        rowItem(list, "Убрать с главного экрана", null, new Runnable() {
            @Override public void run() {
                apps.assign(key, null);
                closeOverlay();
                showFavourites();
            }
        });
    }

    private LinearLayout tile(Apps.App a, float iconSize, float textSize) {
        LinearLayout t = ui.col();
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.px(4), ui.px(10), ui.px(4), ui.px(10));
        if (a == null) {
            ImageView plus = ui.icon(R.drawable.ic_plus, iconSize, ui.dim);
            int in = ui.px(iconSize * 0.24f);
            plus.setPadding(in, in, in, in);
            plus.setBackground(ui.box(ui.pressed, 0, iconSize * 0.24f));
            t.addView(plus);
            t.addView(ui.gap(1, 18));
            TextView add = ui.text("Добавить", textSize, ui.dim, ui.regular());
            add.setGravity(Gravity.CENTER);
            t.addView(add, wide());
            t.setContentDescription("Добавить приложение");
            return t;
        }
        ImageView v = new ImageView(this);
        v.setImageBitmap(a.icon);
        v.setColorFilter(iconFilter());
        t.addView(v, Ui.lp(ui.px(iconSize), ui.px(iconSize), 0));
        t.addView(ui.gap(1, 18));
        TextView s = ui.text(a.label, textSize, ui.text, ui.regular());
        s.setGravity(Gravity.CENTER);
        t.addView(s, wide());
        return t;
    }

    /** Значки без цвета и чуть темнее, чтобы белые подложки не слепили. */
    private ColorFilter iconFilter() {
        boolean grey = prefs.getBoolean("greyIcons", true);
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(grey ? 0 : 1);
        float s = ui.night ? 0.62f : grey ? 0.84f : 1;
        m.postConcat(new ColorMatrix(new float[]{s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, 1, 0}));
        return new ColorMatrixColorFilter(m);
    }

    private ColorFilter artFilter() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(prefs.getBoolean("greyIcons", true) ? 0.35f : 1);
        float s = ui.night ? 0.65f : 0.92f;
        m.postConcat(new ColorMatrix(new float[]{s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, s, 0, 0, 0, 0, 0, 1, 0}));
        return new ColorMatrixColorFilter(m);
    }

    private void loadApps() {
        if (ui == null) return;
        if (loading) { reload = true; return; }
        loading = true;
        final int size = ui.px(124);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Apps.App> list = apps.load(size);
                h.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        apps.all = list;
                        apps.seedFavourites(FAV_COUNT);
                        showFavourites();
                        showPhone();
                        showRoute();
                        placeNavigator();
                        if (reload) { reload = false; loadApps(); }
                    }
                });
            }
        }).start();
    }

    // ---------- данные на экране ----------

    private void showTime() {
        Date d = new Date();
        set(clock, new SimpleDateFormat("HH:mm", RU).format(d));
        if (date != null) set(date, new SimpleDateFormat("EEEE, d MMMM", RU).format(d));
    }

    @Override public void onPlayer() {
        if (ui == null) return;
        String t = player.title();
        if (!player.allowed()) {
            set(title, "Музыка");
            set(artist, "Нажмите, чтобы показать трек");
        } else if (t == null) {
            set(title, "Музыка");
            set(artist, player.pkg() == null ? "Ничего не играет" : "");
        } else {
            set(title, t);
            set(artist, player.artist() == null ? "" : player.artist());
        }
        playBtn.setImageResource(player.playing() ? R.drawable.ic_pause : R.drawable.ic_play);
        Bitmap b = player.art();
        int has = b == null ? View.GONE : View.VISIBLE;
        art.setVisibility(has);
        artShade.setVisibility(has);
        artIcon.setVisibility(b == null ? View.VISIBLE : View.GONE);
        if (b != null && b != shownArt) {
            art.setImageBitmap(b);
            art.setColorFilter(artFilter());
        }
        shownArt = b;
    }

    @Override public void onGps() {
        if (speed == null) return;
        set(speed, gps.hasFix() ? String.valueOf(Math.round(gps.speed)) : "–");
        boolean any = gps.hasFix() || gps.km() > 0;
        set(trip, any ? String.format(RU, gps.km() < 100 ? "%.1f" : "%.0f", gps.km()) : "–");
        set(tripTime, any ? gps.minutes() / 60 + String.format(RU, ":%02d", gps.minutes() % 60) : "–");
    }

    private static void set(TextView v, String s) {
        if (!s.contentEquals(v.getText())) v.setText(s);
    }

    private void openPlayer() {
        if (!player.allowed()) { openMediaAccess(); return; }
        String pkg = player.pkg();
        Intent i = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) { apps.launch(i); return; }
        Apps.App a = apps.slot(Apps.MUSIC);
        if (a != null) apps.launch(a);
        else pickSlot("Музыка", Apps.MUSIC, true);
    }

    private void openMediaAccess() {
        toast("Включите «Веста» в этом списке и вернитесь назад");
        if (!apps.launch(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")))
            toast("На этой прошивке нет экрана доступа к уведомлениям");
    }

    private void fixGps() {
        if (prefs.getBoolean("askedGps", false) && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION))
            apps.launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        else askGps();
    }

    // ---------- окна поверх главного экрана ----------

    private void closeOverlay() {
        if (overlay == null) return;
        root.removeView(overlay);
        overlay = null;
        if (busText != null) { busText = null; car.watch(false); }
        placeNavigator();
    }

    /** Полноэкранная подложка с заголовком и крестиком; возвращает место под содержимое. */
    private LinearLayout openOverlay(String heading) {
        closeOverlay();
        navWindow.hide();       // окно карты лежит поверх нашего экрана
        overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ui.bgTop, ui.bgBottom}));
        overlay.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), content.getPaddingBottom());
        LinearLayout page = ui.col();
        page.setPadding(ui.px(56), ui.px(24), ui.px(56), 0);
        LinearLayout head = ui.row();
        head.addView(ui.text(heading, 46, ui.text, ui.medium()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView x = ui.icon(R.drawable.ic_close, 112, ui.text);
        x.setPadding(ui.px(28), ui.px(28), ui.px(28), ui.px(28));
        x.setContentDescription("Закрыть");
        x.setBackground(ui.button(0, 0, 22));
        x.setFocusable(true);
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeOverlay(); }
        });
        head.addView(x);
        page.addView(head, wide());
        page.addView(ui.gap(1, 16));
        overlay.addView(page, match());
        root.addView(overlay, match());
        return page;
    }

    private void showApps() {
        showGrid("Приложения", null);
    }

    private void showGrid(String heading, final Pick pick) {
        LinearLayout page = openOverlay(heading);
        final List<Apps.App> list = apps.all;
        GridView g = new GridView(this);
        g.setNumColumns(narrow ? 4 : 7);
        g.setVerticalSpacing(ui.px(12));
        g.setHorizontalSpacing(ui.px(12));
        g.setSelector(ui.button(0, 0, 22));
        g.setClipToPadding(false);
        g.setPadding(0, 0, 0, ui.px(40));
        g.setOverScrollMode(View.OVER_SCROLL_NEVER);
        g.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int i) { return list.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                View t = tile(list.get(i), 124, 28);
                t.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(232)));
                return t;
            }
        });
        g.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                Apps.App a = list.get(i);
                if (pick != null) pick.on(a);
                else if (!apps.launch(a)) toast("Не удалось открыть «" + a.label + "»");
            }
        });
        if (pick == null) g.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int i, long id) {
                appMenu(list.get(i));
                return true;
            }
        });
        page.addView(g, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    private void appMenu(final Apps.App a) {
        final Uri pkg = Uri.parse("package:" + a.cn.getPackageName());
        LinearLayout list = sheet(a.label);
        rowItem(list, "Открыть", null, new Runnable() { @Override public void run() { apps.launch(a); } });
        rowItem(list, "О приложении", null, new Runnable() {
            @Override public void run() { apps.launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)); }
        });
        rowItem(list, "Удалить с магнитолы", null, new Runnable() {
            @Override public void run() { closeOverlay(); apps.launch(new Intent(Intent.ACTION_DELETE, pkg)); }
        });
    }

    private LinearLayout sheet(String heading) {
        LinearLayout page = openOverlay(heading);
        android.widget.ScrollView s = new android.widget.ScrollView(this);
        LinearLayout list = ui.col();
        s.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(s, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return list;
    }

    private void rowItem(LinearLayout list, String name, String value, final Runnable run) {
        LinearLayout r = ui.row();
        r.setPadding(ui.px(36), 0, ui.px(36), 0);
        r.setBackground(ui.button(ui.panel, ui.panelEdge, 22));
        r.setFocusable(true);
        r.addView(ui.text(name, 34, ui.text, ui.regular()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) r.addView(ui.text(value, 32, ui.dim, ui.regular()));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(108), 0);
        p.bottomMargin = ui.px(14);
        list.addView(r, p);
    }

    private void showSettings() {
        LinearLayout l = sheet("Настройки");
        final boolean grey = prefs.getBoolean("greyIcons", true);
        rowItem(l, "Значки и обложки", grey ? "Без ярких цветов" : "Цветные", new Runnable() {
            @Override public void run() {
                prefs.edit().putBoolean("greyIcons", !grey).apply();
                build();
                showSettings();
            }
        });
        final String m = prefs.getString("night", "auto");
        rowItem(l, "Ночной вид", m.equals("auto") ? "С ближним светом" : m.equals("sun") ? "По закату" : m.equals("on") ? "Всегда" : "Никогда", new Runnable() {
            @Override public void run() {
                prefs.edit().putString("night", m.equals("auto") ? "sun" : m.equals("sun") ? "on" : m.equals("on") ? "off" : "auto").apply();
                build();
                showSettings();
            }
        });
        if (navWindow.supported()) rowItem(l, "Навигатор на главном экране", navWindow.active() ? "Живая карта" : "Подсказки поворотов", new Runnable() {
            @Override public void run() {
                navWindow.want(!navWindow.active());
                showRoute();
                showSettings();
            }
        });
        if (!navWindow.active() || !player.allowed())
            rowItem(l, "Трек и повороты на главном экране", player.notifications() ? "Включены" : "Нужно разрешение", new Runnable() {
                @Override public void run() { openMediaAccess(); }
            });
        rowItem(l, "Скорость по GPS", gps.allowed() ? "Включена" : "Нужно разрешение", new Runnable() {
            @Override public void run() { fixGps(); }
        });
        rowItem(l, "Данные машины", null, new Runnable() { @Override public void run() { showBus(); } });
        final android.content.ComponentName stock = Sys.get.system() ? Sys.get.stock(this) : null;
        if (stock != null) rowItem(l, "Вернуть штатную оболочку", null, new Runnable() {
            @Override public void run() {
                navWindow.hide();
                Sys.get.setHome(HomeActivity.this, stock);
            }
        });
        else rowItem(l, "Главный экран по умолчанию", "Веста или штатный", new Runnable() {
            @Override public void run() {
                if (!apps.launch(new Intent(Settings.ACTION_HOME_SETTINGS))) toast("На этой прошивке нет такого экрана");
            }
        });
        rowItem(l, "Настройки Android", null, new Runnable() {
            @Override public void run() { apps.launch(new Intent(Settings.ACTION_SETTINGS)); }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
