package ru.airat.vestahome;

import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Строка над карточками. Состав, порядок и вид каждого показателя выбирает водитель.
 * Часы и дата, стоящие последними, прижаты к правому краю.
 */
final class Strip extends ViewGroup {
    /** Что показать сейчас. Без данных known остаётся false. */
    static final class Reading {
        String text, unit;
        float value, from, to;
        boolean alarm, known;
        void of(String text, String unit) {
            this.text = text;
            this.unit = unit;
            known = true;
        }
        void scale(float value, float from, float to, boolean alarm) {
            this.value = value;
            this.from = from;
            this.to = to;
            this.alarm = alarm;
        }
    }

    interface Source {
        void read(String key, int view, Reading r);
        void tap(String key);
        void tune();
    }

    static final class Item {
        final String key;
        int view;
        boolean on;
        Item(String key, int view, boolean on) {
            this.key = key;
            this.view = view;
            this.on = on;
        }
        String name() { return NAMES[at(key)]; }
        String viewName() { return views()[view]; }
        String[] views() { return scaled(key) ? SCALE : key.equals("clock") ? CLOCK : key.equals("date") ? DATE : PLAIN; }
        boolean time() { return key.equals("clock") || key.equals("date"); }
    }

    static final int BOTH = 0, BAR = 1, DIGITS = 2;
    private static final String[] SCALE = {"Шкала и цифры", "Только шкала", "Только цифры"}, PLAIN = {"С подписью", "Только цифры"},
            CLOCK = {"Только время", "День и время"}, DATE = {"День и месяц словами", "Месяц словами", "Коротко, 29.12"};
    private static final String[] KEYS = {"speed", "volts", "trip", "time", "temp", "fuel", "rpm", "range", "use", "odo", "clock", "date"},
            NAMES = {"Скорость", "Напряжение", "Путь за поездку", "Время в пути", "Температура двигателя", "Топливо", "Обороты",
                    "Запас хода", "Расход", "Пробег", "Часы", "Дата"};
    private static final String USUAL = "speed:2,volts:2,trip:0,time:0,temp:0,fuel:0,rpm:2,range:2,use:2,-odo:0,-clock:0,date:0", PREF = "strip";
    /** Эти показатели есть не у всякой машины: пока данных нет, их места в строке нет. */
    private static final String MAYBE = " temp fuel rpm range use odo ";

    private static int at(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }

    private static boolean scaled(String key) { return " speed volts temp fuel rpm range use ".contains(" " + key + " "); }

    static List<Item> load(SharedPreferences p) {
        List<Item> out = new ArrayList<>();
        // Показатели, которых в сохранённой строке ещё нет, добавляются в конец по обычному набору.
        for (String s : (p.getString(PREF, "") + "," + USUAL).split(",")) {
            boolean on = !s.startsWith("-");
            String[] f = (on ? s : s.substring(1)).split(":");
            if (f.length != 2 || at(f[0]) < 0 || !f[1].matches("[0-9]")) continue;
            boolean seen = false;
            for (Item x : out) seen |= x.key.equals(f[0]);
            if (seen) continue;
            Item x = new Item(f[0], Integer.parseInt(f[1]), on);
            if (x.view >= x.views().length) x.view = 0;
            out.add(x);
        }
        return out;
    }

    static void save(SharedPreferences p, List<Item> list) {
        StringBuilder b = new StringBuilder();
        for (Item x : list) b.append(b.length() == 0 ? "" : ",").append(x.on ? "" : "-").append(x.key).append(':').append(x.view);
        p.edit().putString(PREF, b.toString()).apply();
    }

    static void reset(SharedPreferences p) { p.edit().remove(PREF).apply(); }

    private static final class Cell {
        Item item;
        LinearLayout box;
        View bar;
        Gauge gauge;
        TextView value, unit;
        boolean right, out;
    }

    private final Ui ui;
    private final Source src;
    private final boolean sample;       // образец в настройках не нажимается
    private final List<Cell> cells = new ArrayList<>();
    private boolean tight;
    /** Сообщает названия показателей, которым не хватило места. */
    Runnable onFit;
    String lost = "";

    Strip(Ui ui, Source src, boolean sample) {
        super(ui.c);
        this.ui = ui;
        this.src = src;
        this.sample = sample;
    }

    void show(List<Item> items) {
        removeAllViews();
        cells.clear();
        tight = false;
        for (Item x : items) if (x.on) cells.add(cell(x));
        for (int i = cells.size() - 1; i >= 0 && cells.get(i).item.time(); i--) cells.get(i).right = true;
        update();
    }

    private Cell cell(final Item x) {
        Cell c = new Cell();
        c.item = x;
        LinearLayout l = c.box = ui.row();
        l.setGravity(Gravity.TOP);      // значение и единица стоят на одной строке, а не по центрам
        l.setContentDescription(x.name());
        if (!sample) {
            l.setBackground(ui.button(0, 0, Ui.R));
            l.setFocusable(true);
            l.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { src.tap(x.key); } });
            l.setOnLongClickListener(new OnLongClickListener() {
                @Override public boolean onLongClick(View v) { src.tune(); return true; }
            });
        }
        if (scaled(x.key) && x.view != DIGITS) {
            c.gauge = new Gauge(ui);
            c.bar = new View(ui.c);
            c.bar.setBackground(c.gauge);
            LinearLayout.LayoutParams p = Ui.lp(ui.px(120), ui.px(24), 0);
            p.topMargin = ui.px((HomeActivity.STRIP - 24) / 2f);
            l.addView(c.bar, p);
        }
        boolean date = x.key.equals("date");
        c.value = ui.text("", Ui.M, date ? ui.dim : ui.text, date ? ui.regular() : ui.medium());
        c.value.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams p = Ui.lp(LayoutParams.WRAP_CONTENT, ui.px(HomeActivity.STRIP), 0);
        if (c.bar != null) p.leftMargin = ui.px(digits(x) ? 16 : 0);
        if (x.key.equals("speed") && digits(x)) {        // скорость меняется всё время, остальное из-за неё не сдвигается
            if (c.bar == null) c.value.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            c.value.setMinWidth((int) Math.ceil(c.value.getPaint().measureText("000")));
        }
        l.addView(c.value, p);
        c.unit = ui.text("", Ui.XS, ui.dim, ui.regular());
        LinearLayout.LayoutParams u = Ui.lp(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 0);
        u.leftMargin = ui.px(8);
        if (!x.time() && (scaled(x.key) || x.view == 0)) l.addView(c.unit, u);
        addView(l);
        return c;
    }

    private static boolean digits(Item x) { return !scaled(x.key) || x.view != BAR; }

    /** Показателя нет в строке только потому, что машина его пока не прислала. */
    boolean waits(String key) {
        for (Cell c : cells) if (c.item.key.equals(key)) return c.box.getVisibility() == GONE;
        return false;
    }

    void update() {
        for (Cell c : cells) {
            Reading r = new Reading();
            src.read(c.item.key, c.item.view, r);
            boolean show = r.known || !MAYBE.contains(" " + c.item.key + " ");
            c.box.setVisibility(show ? VISIBLE : GONE);
            set(c.value, !digits(c.item) ? "" : r.known ? r.text : "–");
            set(c.unit, r.unit == null ? "" : r.unit);
            if (c.gauge != null) c.gauge.set(r.known ? r.value : r.from, r.from, r.to == r.from ? r.from + 1 : r.to, r.known && r.alarm);
        }
    }

    private static void set(TextView v, String s) { if (!s.contentEquals(v.getText())) v.setText(s); }

    // ---------- раскладка ----------

    /** Когда показателей много, поля и шкалы становятся уже. */
    private void squeeze(boolean on) {
        tight = on;
        int pad = ui.px(on ? 12 : Ui.GAP);
        for (int i = 0; i < cells.size(); i++) {
            Cell c = cells.get(i);
            c.box.setPadding(pad, 0, c.right && i == cells.size() - 1 ? ui.px(12) : pad, 0);
            if (c.bar == null) continue;
            c.bar.getLayoutParams().width = ui.px(on ? 80 : 120);
            c.bar.requestLayout();
        }
    }

    private int measureAll(int height) {
        int sum = 0;
        for (Cell c : cells) {
            if (c.box.getVisibility() == GONE) continue;
            c.box.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            sum += c.box.getMeasuredWidth();
        }
        return sum;
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w), height = MeasureSpec.getSize(h);
        squeeze(false);
        int sum = measureAll(height);
        if (sum > width) {
            squeeze(true);
            sum = measureAll(height);
        }
        String s = "";
        for (Cell c : cells) c.out = false;
        for (int pass = 0; pass < 2; pass++)        // сначала уступают место показатели, часы и дата последними
            for (int i = cells.size() - 1; i >= 0 && sum > width; i--) {
                Cell c = cells.get(i);
                if (c.out || c.box.getVisibility() == GONE || pass == 0 && c.right) continue;
                c.out = true;
                sum -= c.box.getMeasuredWidth();
                s = c.item.name() + (s.isEmpty() ? "" : ", ") + s;
            }
        if (!s.equals(lost)) {
            lost = s;
            if (onFit != null) post(onFit);
        }
        setMeasuredDimension(width, height);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = 0, right = r - l;
        for (Cell c : cells) if (c.right && !c.out && c.box.getVisibility() != GONE) right -= c.box.getMeasuredWidth();
        for (Cell c : cells) {
            if (c.box.getVisibility() == GONE) continue;
            int w = c.box.getMeasuredWidth();
            if (c.out) c.box.layout(0, 0, 0, 0);
            else if (c.right) { c.box.layout(right, 0, right + w, b - t); right += w; }
            else { c.box.layout(x, 0, x + w, b - t); x += w; }
        }
    }
}
