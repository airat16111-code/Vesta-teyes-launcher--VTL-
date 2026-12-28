package ru.airat.vestahome;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Телефон, подключённый к магнитоле по Bluetooth: состояние, журнал вызовов и набор номера.
 * Всё идёт через модуль 2 службы com.syu.ms. Журнал она скачивает с телефона по командам 35, 36 и 37
 * (набранные, принятые, пропущенные) и присылает по одной записи с кодом 35.
 */
final class Phone implements Link.Sink {
    interface Listener { void onPhone(); }

    static final int OUT = 0, IN = 1, MISSED = 2;

    static final class Call {
        final String name, number;
        final int type;
        final long at;      // 0, если телефон не прислал время
        Call(String name, String number, int type, long at) {
            this.name = name;
            this.number = number;
            this.type = type;
            this.at = at;
        }
        String title() { return name.length() > 0 ? name : number; }
    }

    private static final int BT_MODULE = 2;
    private static final int DIAL = 7, ANSWER = 9, HANG = 10, LISTS = 35, DOWNLOAD_BOOK = 26;
    private static final int NAME = 7, NUMBER = 8, STATE = 9, BOOK = 22, SYNC = 29, ENTRY = 35;
    private static final int LINKED = 2, DIALING = 3, RINGING = 4, PAIR = 6;
    private static final long FIRST = 3000, NO_ANSWER = 12000, QUIET = 6000, AFTER_CALL = 5000, WITH_BOOK = 20000;
    private static final int MAX = 100;

    private final Context c;
    private final SharedPreferences p;
    private final Listener listener;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Link bt;

    /** Готовый к показу журнал, новые сверху. */
    List<Call> calls = new ArrayList<>();
    String device = "";
    private String number = "", dialed = "";
    private int state = -1, sync;
    private boolean outgoing, answered;
    private long callAt, talkAt;

    private int step = -1;      // какой из трёх списков скачивается, 3: телефонная книга
    private final List<Call> fresh = new ArrayList<>();
    private final Map<String, String> book = new HashMap<>();

    Phone(Context c, Listener l) {
        this.c = c;
        this.listener = l;
        p = c.getSharedPreferences("calls", Context.MODE_PRIVATE);
        bt = new Link(c, "com.syu.ms.toolkit", BT_MODULE, this, new int[]{NAME, NUMBER, STATE, BOOK, SYNC, ENTRY});
    }

    void start() { bt.bind(); }

    void stop() {
        bt.unbind();
        h.removeCallbacksAndMessages(null);
    }

    boolean connected() { return bt.module != null && (state == LINKED || inCall()); }
    boolean inCall() { return state >= DIALING && state != PAIR; }
    boolean ringing() { return state == RINGING; }
    boolean loading() { return step >= 0; }

    /** Кто на линии: имя, если оно известно, иначе номер. */
    String who() {
        String n = number.length() > 0 ? number : dialed;
        String s = nameOf(n);
        return s.length() > 0 ? s : n;
    }

    /** Сколько секунд идёт разговор или -1, пока трубку не взяли. */
    int talk() { return talkAt == 0 ? -1 : (int) ((System.currentTimeMillis() - talkAt) / 1000); }

    boolean dial(String to) {
        String n = clean(to);
        // Модуль набирает только со свободной линией, иначе молча отбрасывает команду.
        if (n.length() == 0 || state != LINKED || !bt.cmd(DIAL, n)) return false;
        dialed = n;
        return true;
    }

    void hang() { bt.cmd(HANG); }
    void answer() { bt.cmd(ANSWER); }

    /** Часть модулей теряет «+», поэтому российские номера набираются через 8, остальные как есть. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray())
            if (ch >= '0' && ch <= '9' || ch == '*' || ch == '#' || ch == '+' && b.length() == 0) b.append(ch);
        String n = b.toString();
        if (n.startsWith("+7") && n.length() == 12) return "8" + n.substring(2);
        if (n.startsWith("7") && n.length() == 11) return "8" + n.substring(1);
        return n;
    }

    /** Одинаковые номера в разной записи: сравниваем последние десять цифр. */
    private static String key(String number) {
        String d = number.replaceAll("[^0-9*#]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private String nameOf(String number) {
        String k = key(number);
        String s = book.get(k);
        if (s != null) return s;
        for (Call x : calls) if (x.name.length() > 0 && key(x.number).equals(k)) return x.name;
        return "";
    }

    // ---------- обмен со службой ----------

    @Override public void got(Link from, int code, int[] ints, float[] floats, String[] strs) {
        int v = ints == null || ints.length == 0 ? 0 : ints[0];
        switch (code) {
            case STATE: onState(v); break;
            case NAME: known(last(strs)); break;
            case NUMBER:
                String n = findNumber(strs);
                if (n.length() > 0 && inCall()) number = n;
                break;
            case BOOK:
                int k = strs == null ? 0 : strs.length;
                if (k >= 2 && text(strs[k - 1]).length() > 0 && text(strs[k - 2]).length() > 0) book.put(key(strs[k - 1]), text(strs[k - 2]));
                return;
            case SYNC:
                sync = v;
                // 4: запись пришла; любое другое значение после запроса значит, что список закончился.
                if (step >= 0 && v != 4) later(next, step == 3 ? WITH_BOOK : 500);
                return;
            case ENTRY:
                onEntry(v, strs);
                return;
            default: return;
        }
        listener.onPhone();
    }

    private void onState(int now) {
        if (now == PAIR && inCall()) return;      // часть прошивок шлёт 6 посреди разговора
        boolean was = inCall(), had = state == LINKED || was;
        state = now;
        if (inCall() && !was) {
            callAt = System.currentTimeMillis();
            outgoing = answered = false;
            talkAt = 0;
            number = "";
            h.removeCallbacks(first);
            stopLoading();
        }
        if (now == DIALING) outgoing = true;
        if (inCall() && now != DIALING && now != RINGING && talkAt == 0) {
            talkAt = System.currentTimeMillis();
            answered = true;
        }
        if (was && !inCall()) {
            String n = number.length() > 0 ? number : dialed;
            if (n.length() > 0) {
                calls.add(0, new Call(nameOf(n), n, outgoing || dialed.length() > 0 ? OUT : answered ? IN : MISSED, callAt));
                save();
            }
            number = dialed = "";
            talkAt = 0;
        }
        if (now == LINKED && (was || !had)) later(first, was ? AFTER_CALL : FIRST);
        if (now < LINKED) {
            h.removeCallbacks(first);
            stopLoading();
            book.clear();
        }
    }

    /** Журнал показывается только того телефона, который подключён сейчас. */
    private void known(String name) {
        if (name.length() == 0) return;
        device = name;
        if (!name.equals(p.getString("owner", ""))) {
            calls = new ArrayList<>();
            p.edit().clear().putString("owner", name).apply();
        } else if (calls.isEmpty()) {
            calls = load();
        }
    }

    private void onEntry(int type, String[] strs) {
        if (strs == null || step < 0) return;
        // Впереди иногда стоит номер устройства, поэтому считаем с конца: дата, номер, имя.
        int i = strs.length - 1;
        long at = i >= 0 ? time(text(strs[i])) : 0;
        if (at > 0 || i >= 2) i--;
        String n = i >= 0 ? text(strs[i]) : "", name = i >= 1 ? text(strs[i - 1]) : "";
        later(next, QUIET);
        if (n.replaceAll("[^0-9]", "").length() < 2) return;
        if (name.equals(n)) name = "";
        fresh.add(new Call(name, n, type >= 1 && type <= 6 ? (type - 1) % 3 : Math.min(step, 2), at));
        if (fresh.size() % 10 == 0) listener.onPhone();
    }

    private final Runnable first = new Runnable() { @Override public void run() { refresh(); } };

    /** Скачать журнал заново. */
    void refresh() {
        if (!connected() || inCall() || step >= 0) return;
        if (sync == 2) { sync = 0; later(first, NO_ANSWER); return; }     // служба занята телефонной книгой
        fresh.clear();
        step = -1;
        next.run();
    }

    private final Runnable next = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            if (++step < 3) {
                bt.cmd(LISTS + step);
                later(this, NO_ANSWER);
            } else if (step == 3 && fresh.isEmpty()) {
                // Старые прошивки не знают отдельных списков и отдают журнал вслед за книгой.
                bt.cmd(DOWNLOAD_BOOK);
                later(this, WITH_BOOK);
            } else {
                step = -1;
                if (fresh.isEmpty()) readAndroid(); else accept(new ArrayList<>(fresh));
            }
            listener.onPhone();
        }
    };

    private void stopLoading() {
        h.removeCallbacks(next);
        step = -1;
    }

    private void later(Runnable r, long ms) {
        h.removeCallbacks(r);
        h.postDelayed(r, ms);
    }

    /** Новый журнал заменяет старый. Остаются списки, которые в этот раз не пришли, и звонки новее, замеченные самой оболочкой. */
    private void accept(List<Call> got) {
        long newest = 0;
        boolean[] came = new boolean[3];
        for (Call x : got) {
            newest = Math.max(newest, x.at);
            came[x.type] = true;
        }
        List<Call> all = new ArrayList<>();
        for (Call x : calls) if (!came[x.type] || newest > 0 && x.at > newest + 120000) all.add(x);
        all.addAll(got);
        Collections.sort(all, new Comparator<Call>() {
            @Override public int compare(Call a, Call b) { return Long.compare(b.at, a.at); }
        });
        calls = new ArrayList<>(all.subList(0, Math.min(MAX, all.size())));
        save();
        listener.onPhone();
    }

    /** На прошивках с обычным Bluetooth журнал телефона лежит в самом Android. */
    boolean canReadAndroid() {
        return c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
    }

    private void readAndroid() {
        if (!canReadAndroid()) return;
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Call> out = new ArrayList<>();
                try (Cursor q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.CACHED_NAME,
                        CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE}, null, null, CallLog.Calls.DATE + " DESC")) {
                    while (q != null && q.moveToNext() && out.size() < MAX) {
                        int t = q.getInt(2);
                        String n = text(q.getString(1));
                        if (n.length() > 0) out.add(new Call(text(q.getString(0)), n, t == CallLog.Calls.OUTGOING_TYPE ? OUT
                                : t == CallLog.Calls.INCOMING_TYPE ? IN : MISSED, q.getLong(3)));
                    }
                } catch (RuntimeException e) {
                    android.util.Log.w("Vesta", "call log", e);
                }
                h.post(new Runnable() { @Override public void run() { if (!out.isEmpty() && connected()) accept(out); } });
            }
        }).start();
    }

    // ---------- хранение и разбор ----------

    private void save() {
        StringBuilder b = new StringBuilder();
        for (Call x : calls) b.append(x.type).append('\t').append(x.at).append('\t').append(x.number).append('\t')
                .append(x.name.replace('\t', ' ').replace('\n', ' ')).append('\n');
        p.edit().putString("list", b.toString()).apply();
    }

    private List<Call> load() {
        List<Call> out = new ArrayList<>();
        for (String s : p.getString("list", "").split("\n")) {
            String[] f = s.split("\t", -1);
            if (f.length == 4) out.add(new Call(f[3], f[2], Integer.parseInt(f[0]), Long.parseLong(f[1])));
        }
        return out;
    }

    private static String text(String s) { return s == null ? "" : s.trim(); }

    private static String last(String[] s) { return s == null || s.length == 0 ? "" : text(s[s.length - 1]); }

    private static String findNumber(String[] strs) {
        if (strs != null) for (String s : strs)
            if (s != null && s.matches("[+*#0-9 ()-]*") && s.replaceAll("[^0-9]", "").length() >= 3) return s.trim();
        return "";
    }

    static long time(String s) {
        for (String f : new String[]{"yyyy/MM/dd HH:mm:ss", "yyyyMMdd'T'HHmmss", "yyyyMMddHHmmss"}) {
            if (s.length() != f.replace("'", "").length()) continue;
            try {
                SimpleDateFormat d = new SimpleDateFormat(f, Locale.ROOT);
                d.setLenient(false);
                return d.parse(s).getTime();
            } catch (ParseException e) {
                // пробуем следующий вид
            }
        }
        return 0;
    }
}
