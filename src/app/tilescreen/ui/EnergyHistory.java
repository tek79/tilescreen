package app.tilescreen.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import app.tilescreen.core.Json;

/**
 * The energy history (Tessera 0.4.114, module energy_history; docs/ENERGY_HISTORY.md), a port of
 * module_energy_history.cpp and energy_history.h: what the house used, what the sun made, what the batteries did and what
 * each device took, a day, a week, a month or a year at a time. Tessera does the sums and answers one view of one period
 * (op "energy"); this asks (esphome.screen_energy), keeps the answers, and draws the one the screen stands on.
 *
 * A full screen: the back key and the tabs the house has at the top (Usage, Solar, Storage, Devices), the period's number
 * and what it is made of, the bars (or the devices), and at the bottom the period before, Day Week Month Year and the
 * period after. On a glass 160 mm wide or more a panel beside the graph says where the energy came from and which
 * devices used it. A finger on the bars shows the bucket under it until it lifts.
 */
final class EnergyHistory {
    static final int USAGE = 0, SOLAR = 1, DEVICES = 2, DEVICE = 3, STORAGE = 4;
    static final int DAY = 0, WEEK = 1, MONTH = 2, YEAR = 3;
    static final String[] WHAT = {"usage", "solar", "devices", "device", "storage"};
    static final String[] SPAN = {"day", "week", "month", "year"};
    static final int[] MAX_BACK = {730, 104, 24, 10};
    private static final int TAB_SOLAR = 1, TAB_STORAGE = 2, TAB_DEVICES = 4;

    // Home Assistant's energy colours and its chart palette (theme.h).
    static final int E_SOLAR = 0xFFFF9800, E_GRID = 0xFF488FC2, E_BATTERY_OUT = 0xFF4DB6AC, E_BATTERY_IN = 0xFFF06292;
    static int eReturn() { return Style.isDark() ? 0xFFA280DB : 0xFF8353D1; }
    static int eRest() { return Style.isDark() ? 0xFF707070 : 0xFFBDBDBD; }
    static int empty() { return Style.isDark() ? 0xFF2A2A2A : 0xFFE6E6E6; }
    static final int[] CHART = {0xFF4269D0, 0xFFF4BD4A, 0xFFFF725C, 0xFF6CC5B0, 0xFFA463F2, 0xFFFF8AB7, 0xFF9C6B4E, 0xFF97BBF5, 0xFF01AB63};
    static final int ACCENT = 0xFF009FE3;

    /** The host: the answers Tessera sent, a question to it, places a finger takes, and closing. */
    interface Host {
        List<Map<String, Object>> answers();
        void ask(String what, String span, int back, String id, int page, int per);
        void tap(RectF r, Runnable run);
        void drag(RectF r, PluginKit.Drag drag);
        void close();
    }

    /** What the card asks. */
    static final class Ask {
        int what = USAGE, span = DAY, back, page, per = 4;
        String id = "";

        Ask copy() {
            Ask a = new Ask();
            a.what = what; a.span = span; a.back = back; a.page = page; a.per = per; a.id = id;
            return a;
        }

        boolean answeredBy(Data d) {
            return d.what == what && d.span == span && d.back == back
                    && (what == USAGE || what == SOLAR || what == STORAGE || d.id.equals(id)) && (what != DEVICES || d.page == page);
        }
    }

    /** One answer, as page_receiver.cpp reads op "energy". */
    static final class Data {
        int what, span, back, n, now = -1, page, pages = 1, tabs = 7;
        long t0;
        int offset;
        String id = "", name = "";
        String[] keys = new String[0];
        float[][] series = new float[0][];
        float[] totals = new float[0], forecast, charge;
        float used, tracked, untracked, biggest;
        float socNow = Float.NaN, power = Float.NaN, capacity = Float.NaN, cycles = Float.NaN;
        long fullAt, emptyAt;
        float[] split = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
        int coverage = -1, efficiency = -1;
        boolean error;
        List<Object[]> rows = new ArrayList<Object[]>();      // {entity, name, value, colour, inside, icon}
        List<Object[]> batteries = new ArrayList<Object[]>(); // {name, soc, capacity}

        boolean below(int l) { return l < keys.length && "charge".equals(keys[l]); }

        float bucket(int i) {
            float sum = 0;
            boolean any = false;
            for (int l = 0; l < series.length; l++)
                if (!below(l) && i < series[l].length && !Float.isNaN(series[l][i])) { sum += series[l][i]; any = true; }
            return any ? sum : Float.NaN;
        }

        float under(int i) {
            float sum = 0;
            boolean any = false;
            for (int l = 0; l < series.length; l++)
                if (below(l) && i < series[l].length && !Float.isNaN(series[l][i])) { sum += series[l][i]; any = true; }
            return any ? sum : Float.NaN;
        }

        float chargeAt(int i) { return charge != null && i >= 0 && i < charge.length ? charge[i] : Float.NaN; }

        boolean today() { return span == DAY && now >= 0; }
    }

    private static int index(String[] words, String w) {
        for (int i = 0; i < words.length; i++) if (words[i].equals(w)) return i;
        return -1;
    }

    private static float num(Object o) { return o instanceof Number ? ((Number) o).floatValue() : Float.NaN; }

    private static float[] floats(Object o, int n) {
        List<Object> l = Json.arr(o);
        if (l == null) return null;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = i < l.size() ? num(l.get(i)) : Float.NaN;
        return out;
    }

    static Data parse(Map<String, Object> m) {
        int what = index(WHAT, String.valueOf(m.get("what"))), span = index(SPAN, String.valueOf(m.get("span")));
        if (what < 0 || span < 0) return null;
        Data d = new Data();
        d.what = what;
        d.span = span;
        Integer back = Json.integer(m, "back");
        d.back = back == null ? 0 : Math.min(back, MAX_BACK[span]);
        Double t0 = Json.dbl(m, "t0");
        d.t0 = t0 == null ? 0 : t0.longValue();
        Integer o = Json.integer(m, "o");
        d.offset = o == null ? 0 : o;
        Integer n = Json.integer(m, "n");
        d.n = n == null ? 0 : Math.max(0, Math.min(31, n));
        Integer now = Json.integer(m, "now");
        d.now = now == null ? -1 : Math.max(-1, Math.min(d.n - 1, now));
        d.id = nz(Json.str(m, "id"));
        d.name = nz(Json.str(m, "name"));
        d.used = zero(num(m.get("u")));
        d.error = m.get("error") instanceof String;
        List<Object> k = Json.arr(m.get("k")), s = Json.arr(m.get("s"));
        int layers = Math.min(4, Math.min(k == null ? 0 : k.size(), s == null ? 0 : s.size()));
        d.keys = new String[layers];
        d.series = new float[layers][];
        for (int l = 0; l < layers; l++) {
            d.keys[l] = String.valueOf(k.get(l));
            float[] v = floats(s.get(l), d.n);
            d.series[l] = v == null ? new float[d.n] : v;
        }
        float[] tot = floats(m.get("tot"), layers);
        d.totals = tot == null ? new float[layers] : tot;
        for (int l = 0; l < d.totals.length; l++) d.totals[l] = zero(d.totals[l]);
        d.forecast = floats(m.get("f"), d.n);
        d.tracked = zero(num(m.get("t")));
        d.untracked = zero(num(m.get("x")));
        d.biggest = zero(num(m.get("max")));
        Integer pg = Json.integer(m, "pg"), pages = Json.integer(m, "pages"), tb = Json.integer(m, "tb");
        d.page = pg == null ? 0 : pg;
        d.pages = pages == null ? 1 : Math.max(1, pages);
        d.tabs = tb == null ? 7 : tb & 7;
        d.charge = floats(m.get("sc"), d.n);
        d.socNow = num(m.get("sn"));
        d.power = num(m.get("pw"));
        d.capacity = num(m.get("cap"));
        d.cycles = num(m.get("cy"));
        Double tf = Json.dbl(m, "tf"), te = Json.dbl(m, "te");
        d.fullAt = tf == null ? 0 : tf.longValue();
        d.emptyAt = te == null ? 0 : te.longValue();
        float[] sp = floats(m.get("sp"), 4);
        if (sp != null) d.split = sp;
        Integer cv = Json.integer(m, "cv"), ef = Json.integer(m, "ef");
        d.coverage = cv == null ? -1 : Math.max(-1, Math.min(100, cv));
        d.efficiency = ef == null ? -1 : Math.max(-1, Math.min(100, ef));
        List<Object> bt = Json.arr(m.get("bt"));
        if (bt != null) for (Object b : bt) {
            List<Object> x = Json.arr(b);
            if (x != null && x.size() >= 3 && d.batteries.size() < 4) d.batteries.add(new Object[]{String.valueOf(x.get(0)), num(x.get(1)), num(x.get(2))});
        }
        List<Object> rows = Json.arr(m.get("d"));
        if (rows != null) for (Object r : rows) {
            Map<String, Object> row = Json.obj(r);
            if (row == null || d.rows.size() >= 12) continue;
            String e = Json.str(row, "e");
            if (e == null || e.isEmpty()) continue;
            Integer c = Json.integer(row, "c"), in = Json.integer(row, "in");
            d.rows.add(new Object[]{e, nz(Json.str(row, "n")), zero(num(row.get("v"))), c == null ? 0 : Math.min(255, c), in == null ? 0 : in,
                    Json.str(row, "i")});
        }
        return d;
    }

    /** Used today or Solar today: the day's hours a tile carries (`et`). */
    static Data today(Map<String, Object> et, boolean solar) {
        if (et == null) return null;
        Data d = new Data();
        d.what = solar ? SOLAR : USAGE;
        d.span = DAY;
        d.used = zero(num(et.get("u")));
        List<Object> k = Json.arr(et.get("k")), s = Json.arr(et.get("s"));
        int layers = Math.min(4, Math.min(k == null ? 0 : k.size(), s == null ? 0 : s.size()));
        d.keys = new String[layers];
        d.series = new float[layers][];
        for (int l = 0; l < layers; l++) {
            d.keys[l] = String.valueOf(k.get(l));
            List<Object> v = Json.arr(s.get(l));
            int len = v == null ? 0 : Math.min(31, v.size());
            d.series[l] = floats(s.get(l), len);
            if (d.series[l] == null) d.series[l] = new float[0];
            d.n = Math.max(d.n, len);
        }
        Integer now = Json.integer(et, "now");
        d.now = now == null ? -1 : Math.max(-1, Math.min(d.n - 1, now));
        d.forecast = floats(et.get("f"), d.n);
        return d;
    }

    private static float zero(float v) { return Float.isNaN(v) ? 0 : v; }
    private static String nz(String s) { return s == null ? "" : s; }

    // ---- colours
    static int paint(String key) {
        if (key == null) return E_GRID;
        if (key.equals("solar")) return E_SOLAR;
        if (key.equals("battery")) return E_BATTERY_OUT;
        if (key.equals("return")) return eReturn();
        if (key.equals("home")) return ACCENT;
        if (key.equals("charge")) return E_BATTERY_IN;
        if (key.length() == 2 && key.charAt(0) == 'c' && key.charAt(1) >= '0' && key.charAt(1) <= '8') return CHART[key.charAt(1) - '0'];
        return E_GRID;
    }

    static int rowColor(int c) { return c == 255 ? eRest() : CHART[Math.min(c, 8)]; }

    // ---- numbers and dates, as Home Assistant writes energy
    static String kwh(float v, boolean unit) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return "--";
        float a = Math.abs(v);
        int dec = a >= 100 ? 0 : a >= 10 ? 1 : 2;
        return String.format(Locale.getDefault(), "%." + dec + "f", v) + (unit ? " kWh" : "");
    }

    private static Calendar at(long epoch, int offset) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Lang.locale());
        c.setTimeInMillis((epoch + offset) * 1000L);
        return c;
    }

    private static String fmt(Calendar c, String pattern) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(pattern, Lang.locale());
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(c.getTime());
    }

    private static String clock(long epoch, int offset, boolean h24) { return fmt(at(epoch, offset), h24 ? "HH:mm" : "h:mm a"); }

    private static String axisClock(long epoch, int offset, boolean h24) { return fmt(at(epoch, offset), h24 ? "HH:mm" : "h a"); }

    static long bucketStart(Data d, int i) {
        if (d.span == DAY) return d.t0 + i * 3600L;
        if (d.span != YEAR) return d.t0 + i * 86400L;
        return d.t0 + i * 2629746L;
    }

    static String periodLabel(Data d) {
        Calendar first = at(d.t0, d.offset);
        switch (d.span) {
            case DAY:
                if (d.back == 0) return "Today";
                if (d.back == 1) return "Yesterday";
                return fmt(first, "EEE d MMM");
            case WEEK:
                if (d.back == 0) return "This week";
                if (d.back == 1) return "Last week";
                return fmt(first, "d MMM") + " – " + fmt(at(d.t0 + 6 * 86400L, d.offset), "d MMM");
            case MONTH: {
                if (d.back == 0) return "This month";
                int nowYear = (first.get(Calendar.YEAR) * 12 + first.get(Calendar.MONTH) + d.back) / 12;
                return fmt(first, "MMMM") + (nowYear != first.get(Calendar.YEAR) ? " " + first.get(Calendar.YEAR) : "");
            }
            default:
                if (d.back == 0) return "This year";
                return String.valueOf(first.get(Calendar.YEAR));
        }
    }

    static String bucketLabel(Data d, int i, boolean h24) {
        long t = bucketStart(d, i);
        switch (d.span) {
            case DAY: return clock(t, d.offset, h24) + " – " + clock(t + 3600, d.offset, h24);
            case YEAR: return fmt(at(t, d.offset), "MMMM yyyy");
            default: return fmt(at(t, d.offset), "EEE d MMM");
        }
    }

    static String bucketShort(Data d, int i, boolean h24) {
        long t = bucketStart(d, i);
        switch (d.span) {
            case DAY: return clock(t, d.offset, h24);
            case YEAR: return fmt(at(t, d.offset), "MMM");
            default: return fmt(at(t, d.offset), "EEE d");
        }
    }

    /** The words under the bars: {bucket, word}. `fits(n)`: whether n of the widest fit side by side. */
    interface Fits { boolean fits(int n); }

    static List<Object[]> axis(Data d, boolean h24, Fits fits) {
        List<Object[]> out = new ArrayList<Object[]>();
        switch (d.span) {
            case DAY: {
                int step = fits.fits(4) ? 6 : 12;
                for (int h = 0; h < d.n; h += step) out.add(new Object[]{h, axisClock(bucketStart(d, h), d.offset, h24)});
                break;
            }
            case WEEK:
                for (int i = 0; i < d.n; i++) {
                    String w = fmt(at(bucketStart(d, i), d.offset), "EEE");
                    out.add(new Object[]{i, fits.fits(7) ? w : w.substring(0, 1)});
                }
                break;
            case MONTH:
                for (int i = 0; i < d.n; i += 7) out.add(new Object[]{i, String.valueOf(i + 1)});
                break;
            default:
                for (int i = 0; i < d.n; i++) {
                    if (!fits.fits(12) && i % 3 != 0) continue;
                    Calendar c = Calendar.getInstance(Lang.locale());
                    c.set(Calendar.MONTH, i);
                    out.add(new Object[]{i, new java.text.SimpleDateFormat("MMM", Lang.locale()).format(c.getTime())});
                }
        }
        return out;
    }

    static float roundLine(float span) {
        float[] steps = {0.05f, 0.1f, 0.2f, 0.25f, 0.5f, 1, 2, 2.5f, 5, 10, 20, 25, 50, 100, 200, 250, 500, 1000, 2000, 5000};
        float line = steps[0];
        for (float s : steps) if (s <= span * 0.8f) line = s;
        return line;
    }

    /** {top, line, bottom, lineBelow} in kWh. */
    static float[] scale(Data d) {
        float most = 0, deepest = 0;
        for (int i = 0; i < d.n; i++) {
            float b = d.bucket(i), u = d.under(i);
            if (!Float.isNaN(b)) most = Math.max(most, b);
            if (!Float.isNaN(u)) deepest = Math.max(deepest, u);
            if (d.forecast != null && i < d.forecast.length && !Float.isNaN(d.forecast[i])) most = Math.max(most, d.forecast[i]);
        }
        float top = Math.max(most, 0.01f) * 1.1f;
        float line = most > 0 || deepest <= 0 ? roundLine(top) : 0;
        float bottom = 0, below = 0;
        if (deepest > 0) {
            bottom = deepest * 1.1f;
            below = roundLine(bottom);
        }
        return new float[]{top, line, bottom, below};
    }

    /** The legend: {name, value, layer}; layer -1 none, -2 devices, -3 untracked. */
    static List<Object[]> legend(Data d, int finger, boolean h24) {
        List<Object[]> out = new ArrayList<Object[]>();
        if (d.what == DEVICES) {
            out.add(new Object[]{"Devices", kwh(d.tracked, true), -2});
            out.add(new Object[]{"Untracked", kwh(d.untracked, true), -3});
            return out;
        }
        if (d.what == STORAGE) {
            for (int pass = 0; pass < 2; pass++)
                for (int l = 0; l < d.keys.length; l++) {
                    if (d.below(l) != (pass == 0)) continue;
                    float v = l < d.totals.length ? d.totals[l] : 0;
                    if (finger >= 0 && finger < d.series[l].length) v = d.series[l][finger];
                    out.add(new Object[]{d.below(l) ? "Charged" : "Discharged", kwh(Float.isNaN(v) ? 0 : v, true), l});
                }
            return out;
        }
        if (d.what == DEVICE) {
            if (d.series.length == 0) return out;
            float[] s = d.series[0];
            float sum = 0, high = -1;
            int count = 0, at = -1;
            for (int i = 0; i < s.length; i++) {
                if (Float.isNaN(s[i])) continue;
                sum += s[i];
                count++;
                if (s[i] > high) { high = s[i]; at = i; }
            }
            if (count > 0) out.add(new Object[]{"Average", kwh(sum / count, true), -1});
            if (at >= 0) out.add(new Object[]{"Highest", kwh(high, true) + " · " + bucketShort(d, at, h24), -1});
            return out;
        }
        for (int l = 0; l < d.keys.length; l++) {
            String k = d.keys[l], name;
            if (k.equals("solar")) name = d.what == SOLAR ? "Self-consumed" : "Solar";
            else if (k.equals("battery")) name = "Battery";
            else if (k.equals("return")) name = "Exported";
            else if (k.equals("home")) name = "Home";
            else name = "Grid";
            float v = l < d.totals.length ? d.totals[l] : 0;
            if (finger >= 0 && finger < d.series[l].length) v = d.series[l][finger];
            out.add(new Object[]{name, kwh(Float.isNaN(v) ? 0 : v, true), l});
        }
        return out;
    }

    static boolean headlinePercent(Data d, int finger) {
        if (d.what != STORAGE) return false;
        if (finger >= 0 && finger < d.n) return d.span == DAY && !Float.isNaN(d.chargeAt(finger));
        return d.today() && !Float.isNaN(d.socNow);
    }

    static float headline(Data d, int finger) {
        if (headlinePercent(d, finger)) return finger >= 0 ? d.chargeAt(finger) : d.socNow;
        if (finger >= 0 && finger < d.n) return d.bucket(finger);
        return d.used;
    }

    static String storageState(Data d) {
        if (d.what != STORAGE) return "";
        if (d.today() && !Float.isNaN(d.socNow)) {
            if (!Float.isNaN(d.power) && d.power <= -10) return "charging";
            if (!Float.isNaN(d.power) && d.power >= 10) return "discharging";
            return "";
        }
        return "discharged";
    }

    static String storageUntil(Data d, boolean h24) {
        if (d.what != STORAGE || !d.today()) return "";
        if (d.fullAt != 0) return "full at " + clock(d.fullAt, d.offset, h24);
        if (d.emptyAt != 0) return "empty at " + clock(d.emptyAt, d.offset, h24);
        return "";
    }

    // =================================================================================================================
    // The card's state: what it asks, what it was told, the way back, the finger.
    private Ask ask = new Ask();
    private final Ask panelAsk = new Ask();
    private final List<String> groups = new ArrayList<String>();
    private boolean deviceFromList;
    private Ask listAsk;
    private String titleName = "";
    private int houseTabs = 7;
    private int finger = -1;
    private long askedAt;

    private final Context context;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint glyphs;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);

    EnergyHistory(Context context, TextPaint glyphs) {
        this.context = context;
        this.glyphs = glyphs;
        fill.setStyle(Paint.Style.FILL);
        rim.setStyle(Paint.Style.STROKE);
    }

    /** Opens on today: `what` (and for a device its power or energy sensor and name). */
    void start(int what, String id, String name) {
        ask = new Ask();
        ask.what = what;
        ask.id = id == null ? "" : id;
        groups.clear();
        deviceFromList = false;
        titleName = name == null ? "" : name;
        finger = -1;
        askedAt = 0;
    }

    private Data answerTo(Ask a, List<Map<String, Object>> answers) {
        for (int i = answers.size() - 1; i >= 0; i--) {
            Data d = parse(answers.get(i));
            if (d != null && a.answeredBy(d)) return d;
        }
        return null;
    }

    private void go(Ask next) {
        ask = next;
        finger = -1;
        askedAt = 0;
    }

    private void back(Host host) {
        if (ask.what == DEVICES && !groups.isEmpty()) {
            Ask up = ask.copy();
            up.id = groups.remove(groups.size() - 1);
            up.page = 0;
            go(up);
            return;
        }
        if (ask.what == DEVICE && deviceFromList && listAsk != null) {
            deviceFromList = false;
            Ask list = listAsk.copy();
            list.span = ask.span;
            list.back = ask.back;
            go(list);
            return;
        }
        host.close();
    }

    // ---- drawing helpers
    private float lineH(float size) { return size * 1.25f; }

    private float width(String s, float size, Typeface face) {
        text.setTypeface(face);
        text.setTextSize(size);
        return text.measureText(s);
    }

    private String fit(String s, float w, float size, Typeface face) {
        if (width(s, size, face) <= w) return s;
        String t = s;
        while (t.length() > 1 && width(t + "…", size, face) > w) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    /** Words with their line's top at `top`. */
    private void words(Canvas c, String s, float x, float top, float w, float size, int color, Typeface face, Paint.Align align) {
        String shown = fit(s, Math.max(1, w), size, face);
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(align);
        float ax = align == Paint.Align.CENTER ? x + w / 2 : align == Paint.Align.RIGHT ? x + w : x;
        c.drawText(shown, ax, top + size * 0.95f, text);
        text.setTextAlign(Paint.Align.LEFT);
    }

    /** A name at the left and its value at the right of one line, the value taking what the name leaves it. */
    private void pair(Canvas c, String name, String value, float x, float y, float w, float size, int nameColor, int valueColor, float gap) {
        // The name whole where the value leaves room for it, else the name gives way down to a third of the line.
        float want = width(name, size, regular) + 2, vw = width(value, size, regular) + 2;
        float nw = Math.max(Math.min(want, w / 3), Math.min(want, w - vw - gap));
        vw = Math.max(1, w - nw - gap);
        words(c, name, x, y, nw, size, nameColor, regular, Paint.Align.LEFT);
        words(c, value, x + w - vw, y, vw, size, valueColor, regular, Paint.Align.RIGHT);
    }

    private void box(Canvas c, float l, float t, float r, float b, int color, float radius) {
        fill.setColor(color);
        c.drawRoundRect(new RectF(l, t, r, b), radius, radius, fill);
    }

    private void glyph(Canvas c, String name, float cx, float cy, float size, int color) {
        glyphs.setTextSize(size);
        glyphs.setColor(color);
        glyphs.setTextAlign(Paint.Align.CENTER);
        c.drawText(Icons.sure(context, name), cx, cy + size * 0.36f, glyphs);
    }

    private static int alpha(int color, int a) { return (color & 0xFFFFFF) | (a << 24); }

    // =================================================================================================================
    /** Draws the whole screen, `w` by `h`; `u` a hundredth of the short side, `mm` a millimetre of glass. */
    void draw(Canvas c, int w, int h, float u, float mm, boolean h24, final Host host) {
        List<Map<String, Object>> answers = host.answers();
        fill.setColor(Style.BG);
        c.drawRect(0, 0, w, h, fill);
        host.tap(new RectF(0, 0, w, h), null);
        float pad = 3 * u, gap = 2 * u, key = 10 * u;
        float tabFont = 3.9f * u, wordFont = 3.6f * u, small = 3.0f * u, big = 10 * u;

        Data data = answerTo(ask, answers);
        if (data != null) houseTabs = data.tabs;
        boolean panel = w >= 160 * mm && w > h && (ask.what == USAGE || ask.what == SOLAR || ask.what == STORAGE);
        panelAsk.what = DEVICES;
        panelAsk.span = ask.span;
        panelAsk.back = ask.back;
        panelAsk.id = "";
        panelAsk.page = 0;
        boolean panelDevices = panel && ask.what != STORAGE;
        Data panelData = panelDevices ? answerTo(panelAsk, answers) : null;
        // Asks for what is missing, once more after ten seconds without an answer.
        long nowMs = SystemClock.uptimeMillis();
        if ((data == null || (panelDevices && panelData == null)) && (askedAt == 0 || nowMs - askedAt > 10000)) {
            askedAt = nowMs;
            if (data == null) host.ask(WHAT[ask.what], SPAN[ask.span], ask.back, ask.id, ask.page, ask.per);
            if (panelDevices && panelData == null)
                host.ask(WHAT[DEVICES], SPAN[panelAsk.span], panelAsk.back, "", 0, panelAsk.per);
        }

        // ---- the top bar: a capsule with the back key and the tabs, or the device's or the group's name.
        float barTop = 2 * u, barH = key + 1.6f * u;
        RectF bar = new RectF(pad, barTop, w - pad, barTop + barH);
        box(c, bar.left, bar.top, bar.right, bar.bottom, Style.CARD, barH / 2);
        RectF backKey = new RectF(bar.left + 0.8f * u, bar.top + 0.8f * u, bar.left + 0.8f * u + key, bar.bottom - 0.8f * u);
        box(c, backKey.left, backKey.top, backKey.right, backKey.bottom, Style.RAISED, key / 2);
        glyph(c, "arrow-left", backKey.centerX(), backKey.centerY(), 5.4f * u, Style.TEXT);
        host.tap(backKey, new Runnable() {
            public void run() { back(host); }
        });
        boolean tabs = ask.what != DEVICE && !(ask.what == DEVICES && !ask.id.isEmpty());
        if (tabs) {
            List<Integer> whats = new ArrayList<Integer>();
            whats.add(USAGE);
            if ((houseTabs & TAB_SOLAR) != 0) whats.add(SOLAR);
            if ((houseTabs & TAB_STORAGE) != 0) whats.add(STORAGE);
            if ((houseTabs & TAB_DEVICES) != 0) whats.add(DEVICES);
            String[] tabWords = {"Usage", "Solar", "Devices", "", "Storage"};
            float room = bar.right - backKey.right - 2 * u, total = 0;
            float[] widths = new float[whats.size()];
            for (int i = 0; i < whats.size(); i++) total += widths[i] = width(tabWords[whats.get(i)], tabFont, medium) + 6 * u;
            float tx = Math.max(backKey.right + u, w / 2f - total / 2);
            if (tx + total > bar.right - u) tx = backKey.right + u + Math.max(0, (room - total) / 2);
            for (int i = 0; i < whats.size(); i++) {
                final int what = whats.get(i);
                boolean on = ask.what == what;
                RectF tab = new RectF(tx, backKey.top, tx + widths[i], backKey.bottom);
                if (on) box(c, tab.left, tab.top, tab.right, tab.bottom, Style.RAISED, tab.height() / 2);
                words(c, tabWords[what], tab.left, tab.centerY() - lineH(tabFont) / 2, tab.width(), tabFont, on ? Style.TEXT : Style.DIM,
                        medium, Paint.Align.CENTER);
                if (!on) host.tap(tab, new Runnable() {
                    public void run() {
                        Ask next = ask.copy();
                        next.what = what;
                        next.id = "";
                        next.page = 0;
                        groups.clear();
                        go(next);
                    }
                });
                tx += widths[i];
            }
        } else {
            String name = data != null && !data.name.isEmpty() ? data.name : titleName;
            words(c, name, backKey.right + 2 * u, bar.centerY() - lineH(tabFont * 1.1f) / 2, bar.right - backKey.right - 4 * u, tabFont * 1.1f,
                    Style.TEXT, medium, Paint.Align.LEFT);
        }

        // ---- the keys at the bottom: the period before, Day Week Month Year, the period after.
        float keysY = h - pad - key, reach = Math.min(w - 2 * pad, 150 * mm), rx = (w - reach) / 2;
        final boolean canEarlier = ask.back < MAX_BACK[ask.span], canLater = ask.back > 0;
        RectF earlier = new RectF(rx, keysY, rx + key, keysY + key), later = new RectF(rx + reach - key, keysY, rx + reach, keysY + key);
        for (int side = 0; side < 2; side++) {
            RectF k = side == 0 ? earlier : later;
            boolean on = side == 0 ? canEarlier : canLater;
            box(c, k.left, k.top, k.right, k.bottom, Style.CARD, key / 2);
            glyph(c, side == 0 ? "chevron-left" : "chevron-right", k.centerX(), k.centerY(), 5.4f * u, on ? Style.TEXT : Style.FAINT);
            final boolean back = side == 0;
            if (on) host.tap(k, new Runnable() {
                public void run() {
                    Ask next = ask.copy();
                    next.back = back ? ask.back + 1 : ask.back - 1;
                    next.page = 0;
                    go(next);
                }
            });
        }
        RectF track = new RectF(earlier.right + gap, keysY, later.left - gap, keysY + key);
        box(c, track.left, track.top, track.right, track.bottom, Style.CARD, key / 2);
        String[] spanWords = {"Day", "Week", "Month", "Year"};
        float inset = Math.max(3, key / 12), sw = (track.width() - 2 * inset) / 4;
        boolean letters = false;
        for (String s : spanWords) if (width(s, wordFont, medium) + 2 * u > sw) letters = true;
        for (int i = 0; i < 4; i++) {
            final int span = i;
            boolean on = ask.span == i;
            RectF seg = new RectF(track.left + inset + i * sw, track.top + inset, track.left + inset + (i + 1) * sw, track.bottom - inset);
            if (on) box(c, seg.left, seg.top, seg.right, seg.bottom, ACCENT, seg.height() / 2);
            words(c, letters ? spanWords[i].substring(0, 1) : spanWords[i], seg.left, seg.centerY() - lineH(wordFont) / 2, seg.width(), wordFont,
                    on ? 0xFFFFFFFF : Style.TEXT, medium, Paint.Align.CENTER);
            if (!on) host.tap(seg, new Runnable() {
                public void run() {
                    Ask next = ask.copy();
                    next.span = span;
                    next.back = 0;
                    next.page = 0;
                    go(next);
                }
            });
        }

        // ---- the body between the bar and the keys
        float bodyY = bar.bottom + gap, bodyH = keysY - gap - bodyY;
        float panelW = panel ? Math.min(70 * mm, w / 3f) : 0;
        float mainW = w - 2 * pad - (panel ? panelW + gap : 0);
        List<Object[]> items = data != null ? legend(data, finger, h24) : new ArrayList<Object[]>();
        boolean panelLegend = panel && data != null && data.totals.length > 0;
        String period = data == null ? "" : periodLabel(data);
        if (data != null) {
            String state = storageState(data), until = storageUntil(data, h24);
            if (!until.isEmpty()) period += " · " + until;
            else if (!state.isEmpty()) period += " · " + state;
            if (finger >= 0) period = bucketLabel(data, finger, h24);
        }
        String number = data == null ? "--" : headlinePercent(data, finger) ? String.valueOf(Math.round(headline(data, finger)))
                : kwh(headline(data, finger), false);
        String unit = data != null && headlinePercent(data, finger) ? "%" : "kWh";
        // The number and its period; the legend at the right of it, or under it where its lines do not fit beside.
        float numberH = lineH(wordFont) + big * 1.05f;
        words(c, period, pad, bodyY, mainW, wordFont, Style.DIM, regular, Paint.Align.LEFT);
        text.setTypeface(light);
        text.setTextSize(big);
        text.setColor(Style.TEXT);
        float numberBase = bodyY + lineH(wordFont) + big * 0.82f;
        c.drawText(number, pad, numberBase, text);
        float nw = text.measureText(number);
        words(c, unit, pad + nw + 1.2f * u, numberBase - wordFont * 0.95f, 20 * u, wordFont, Style.DIM, regular, Paint.Align.LEFT);
        float cardY = bodyY + numberH + u;
        if (!panelLegend && !items.isEmpty()) {
            float dot = 2 * u, legendW = 0;
            for (Object[] it : items) legendW = Math.max(legendW, width(it[0] + " " + it[1], wordFont, regular) + dot * 2);
            float lh = lineH(wordFont);
            boolean beside = items.size() * lh <= numberH + u && legendW < mainW - nw - 25 * u;
            float lx = beside ? pad + mainW - legendW : pad, ly = beside ? bodyY + numberH - items.size() * lh : cardY;
            int columns = beside ? 1 : Math.max(1, Math.min(items.size(), (int) ((mainW + 4 * u) / (legendW + 4 * u))));
            float colW = beside ? legendW : (mainW - (columns - 1) * 4 * u) / columns;
            for (int i = 0; i < items.size(); i++) {
                Object[] it = items.get(i);
                int layer = (Integer) it[2];
                float x = lx + (i % columns) * (colW + 4 * u), y = ly + (i / columns) * lh;
                if (layer != -1) {
                    int col = layer == -3 ? eRest() : layer == -2 ? Style.DIM : data != null && layer < data.keys.length ? paint(data.keys[layer]) : Style.DIM;
                    fill.setColor(col);
                    c.drawCircle(x + dot / 2, y + lh / 2, dot / 2, fill);
                }
                words(c, it[0] + " " + it[1], x + (layer != -1 ? dot * 2 : 0), y + (lh - lineH(wordFont)) / 2, colW - dot * 2, wordFont, Style.DIM,
                        regular, Paint.Align.LEFT);
            }
            if (!beside) cardY += ((items.size() + columns - 1) / columns) * lh + u;
        }
        RectF card = new RectF(pad, cardY, pad + mainW, bodyY + bodyH);
        box(c, card.left, card.top, card.right, card.bottom, Style.CARD, 4 * u);
        float cp = 2.4f * u;
        if (data == null) {
            words(c, "Loading…", card.left, card.centerY() - lineH(wordFont) / 2, card.width(), wordFont, Style.DIM, regular, Paint.Align.CENTER);
        } else if (data.error) {
            words(c, "No data for this period", card.left, card.centerY() - lineH(wordFont) / 2, card.width(), wordFont, Style.DIM, regular,
                    Paint.Align.CENTER);
        } else if (ask.what == DEVICES) {
            float rowH = Math.max(9 * mm, lineH(tabFont) + 3 * u), innerH = card.height() - 2 * cp;
            int per = Math.max(2, Math.min(12, (int) (innerH / rowH)));
            if (per != ask.per && ask.page == 0 && (data.pages > 1 || data.rows.size() >= ask.per)) {
                ask.per = per;
                host.ask(WHAT[ask.what], SPAN[ask.span], ask.back, ask.id, ask.page, ask.per);
            }
            boolean paged = data.pages > 1;
            float rail = paged ? key : 0;
            if (data.rows.isEmpty()) words(c, "No data for this period", card.left, card.centerY() - lineH(wordFont) / 2, card.width(), wordFont,
                    Style.DIM, regular, Paint.Align.CENTER);
            rows(c, data, card.left + cp, card.top + cp, card.width() - 2 * cp - rail - (paged ? gap : 0), innerH, per, u, tabFont, wordFont, small, host);
            if (paged) {
                float kx = card.right - cp - rail;
                final Data dd = data;
                RectF up = new RectF(kx, card.top + cp, kx + rail, card.top + cp + rail);
                RectF down = new RectF(kx, card.bottom - cp - rail, kx + rail, card.bottom - cp);
                for (int side = 0; side < 2; side++) {
                    RectF k = side == 0 ? up : down;
                    final boolean isDown = side == 1;
                    boolean on = isDown ? data.page + 1 < data.pages : data.page > 0;
                    box(c, k.left, k.top, k.right, k.bottom, Style.RAISED, rail / 2);
                    glyph(c, isDown ? "chevron-down" : "chevron-up", k.centerX(), k.centerY(), 5 * u, on ? Style.TEXT : Style.FAINT);
                    if (on) host.tap(k, new Runnable() {
                        public void run() {
                            Ask next = ask.copy();
                            next.page = isDown ? dd.page + 1 : dd.page - 1;
                            go(next);
                        }
                    });
                }
                words(c, (data.page + 1) + "/" + data.pages, kx - 2 * u, card.centerY() - lineH(small) / 2, rail + 4 * u, small, Style.DIM, regular,
                        Paint.Align.CENTER);
            }
        } else if (data.n == 0 || !anyValue(data)) {
            words(c, "No data for this period", card.left, card.centerY() - lineH(wordFont) / 2, card.width(), wordFont, Style.DIM, regular,
                    Paint.Align.CENTER);
        } else {
            chart(c, data, new RectF(card.left + cp, card.top + cp, card.right - cp, card.bottom - cp), u, small, h24, host);
        }

        // ---- a big glass's panel: where the period's energy came from (or where the sun's went), and the devices.
        if (panel) {
            RectF p = new RectF(pad + mainW + gap, bodyY, w - pad, bodyY + bodyH);
            box(c, p.left, p.top, p.right, p.bottom, Style.CARD, 4 * u);
            float ip = 3 * u, y = p.top + ip;
            if (data != null && ask.what == STORAGE) {
                storagePanel(c, data, p, ip, u, tabFont, small * 1.1f, big * 0.55f, h24);
            } else if (data != null && data.totals.length > 0) {
                words(c, ask.what == SOLAR ? "Solar" : "Usage", p.left + ip, y, p.width() - 2 * ip, tabFont, Style.TEXT, medium, Paint.Align.LEFT);
                y += lineH(tabFont) + 1.5f * u;
                float sum = 0;
                for (float t : data.totals) sum += Math.max(0, t);
                float bx = p.left + ip, barW = p.width() - 2 * ip, barHh = 2 * u;
                for (int l = 0; l < data.totals.length; l++) {
                    float sw2 = sum > 0 ? barW * Math.max(0, data.totals[l]) / sum : 0;
                    if (sw2 > 2) box(c, bx, y, bx + sw2 - 2, y + barHh, paint(data.keys[l]), barHh / 2);
                    bx += sw2;
                }
                y += barHh + 1.5f * u;
                for (Object[] it : items) {
                    int layer = (Integer) it[2];
                    pair(c, (String) it[0], shareLine(data, (String) it[1], layer, finger), p.left + ip, y, p.width() - 2 * ip, wordFont, Style.DIM,
                            Style.TEXT, 2 * u);
                    y += lineH(wordFont) + 0.6f * u;
                }
                y += 2 * u;
            }
            if (ask.what != STORAGE) {
                words(c, "Devices", p.left + ip, y, p.width() - 2 * ip, tabFont, Style.TEXT, medium, Paint.Align.LEFT);
                y += lineH(tabFont) + 1.2f * u;
                float rowH = Math.max(9 * mm, lineH(tabFont) + 3 * u);
                int count = Math.max(0, Math.min(12, (int) ((p.bottom - ip - y) / rowH)));
                if (count > 0) {
                    if (panelData != null) rows(c, panelData, p.left + ip, y, p.width() - 2 * ip, count * rowH, count, u, tabFont, wordFont, small, host);
                    if (panelAsk.per != count) {
                        panelAsk.per = count;
                        host.ask(WHAT[DEVICES], SPAN[panelAsk.span], panelAsk.back, "", 0, count);
                    }
                }
            }
        }
    }

    private static boolean anyValue(Data d) {
        for (float[] s : d.series) for (float v : s) if (!Float.isNaN(v)) return true;
        return false;
    }

    private static String shareLine(Data d, String value, int layer, int finger) {
        float sum = 0, mine = 0;
        for (int l = 0; l < d.keys.length; l++) {
            float v = l < d.totals.length ? d.totals[l] : 0;
            if (finger >= 0 && finger < d.series[l].length) v = d.series[l][finger];
            v = Float.isNaN(v) ? 0 : Math.max(0, v);
            sum += v;
            if (l == layer) mine = v;
        }
        if (sum <= 0 || layer < 0) return value;
        return value + " · " + Math.round(100 * mine / sum) + " %";
    }

    // ---- the bars, the line across, the base, the charge
    private void chart(Canvas c, final Data d, RectF r, float u, float small, boolean h24, Host host) {
        float[] sc = scale(d);
        String lineText = kwh(sc[1], true);
        float gutter = width(lineText, small, regular) + 2 * u, axisH = lineH(small) + u;
        float chargeMargin = d.charge == null ? 0 : width("100%", small, regular) + u;
        final float plotX = r.left + gutter, plotW = r.width() - gutter - chargeMargin, plotH = r.height() - axisH;
        float span = sc[0] + sc[2];
        float zero = span > 0 ? plotH * sc[0] / span : plotH;
        float base = r.top + zero, perKwh = zero / sc[0];
        if (sc[1] > 0) {
            float ly = base - sc[1] * perKwh;
            fill.setColor(Style.LINE);
            c.drawRect(plotX, ly, plotX + plotW, ly + 1, fill);
            words(c, lineText, r.left, ly - lineH(small) / 2, gutter - u, small, Style.DIM, regular, Paint.Align.RIGHT);
        }
        if (sc[3] > 0) {
            float by = base + sc[3] * perKwh;
            if (by < r.top + plotH) {
                fill.setColor(Style.LINE);
                c.drawRect(plotX, by, plotX + plotW, by + 1, fill);
                words(c, kwh(sc[3], true), r.left, by - lineH(small) / 2, gutter - u, small, Style.DIM, regular, Paint.Align.RIGHT);
            }
        }
        if (chargeMargin > 0) words(c, "100%", plotX + plotW + u, r.top - lineH(small) / 2 + 1, chargeMargin, small, Style.DIM, regular, Paint.Align.LEFT);
        fill.setColor(Style.DIM);
        c.drawRect(plotX, base, plotX + plotW, base + Math.max(1, u * 0.2f), fill);
        final float slot = plotW / d.n;
        float share = d.span == WEEK ? 0.46f : d.span == MONTH ? 0.58f : 0.62f;
        float barW = Math.max(2, slot * share), radius = Math.min(Math.max(1, barW / 4), u * 0.7f);
        for (int i = 0; i < d.n; i++) {
            float x1 = plotX + slot * i + (slot - barW) / 2, x2 = x1 + barW;
            int a = finger < 0 || finger == i ? 255 : 77;
            float sum = 0, y = base;
            int last = -1;
            for (int l = 0; l < d.series.length; l++)
                if (!d.below(l) && i < d.series[l].length && !Float.isNaN(d.series[l][i]) && d.series[l][i] > 0) last = l;
            for (int l = 0; l < d.series.length; l++) {
                if (d.below(l) || i >= d.series[l].length || Float.isNaN(d.series[l][i]) || d.series[l][i] <= 0) continue;
                sum += d.series[l][i];
                float to = base - sum * perKwh;
                if (to >= y) continue;
                fill.setColor(alpha(paint(d.keys[l]), a));
                if (l == last && y - to > radius) {
                    c.drawRoundRect(new RectF(x1, to, x2, y), radius, radius, fill);
                    c.drawRect(x1, y - radius, x2, y, fill);
                } else c.drawRect(x1, to, x2, y, fill);
                y = to;
            }
            float depth = 0, yb = base + 1;
            for (int l = 0; l < d.series.length; l++) {
                if (!d.below(l) || i >= d.series[l].length || Float.isNaN(d.series[l][i]) || d.series[l][i] <= 0) continue;
                depth += d.series[l][i];
                float to = base + depth * perKwh;
                if (to <= yb) continue;
                fill.setColor(alpha(paint(d.keys[l]), a));
                if (to - yb > radius) {
                    c.drawRoundRect(new RectF(x1, yb, x2, to), radius, radius, fill);
                    c.drawRect(x1, yb, x2, yb + radius, fill);
                } else c.drawRect(x1, yb, x2, to, fill);
                yb = to + 1;
            }
            if (d.forecast != null && i < d.forecast.length && !Float.isNaN(d.forecast[i]) && d.forecast[i] > sum) {
                float to = base - d.forecast[i] * perKwh;
                if (to < y) {
                    fill.setColor(alpha(E_SOLAR, a * 70 / 255));
                    c.drawRoundRect(new RectF(x1, to, x2, y), radius, radius, fill);
                }
            }
        }
        // The charge: a line through each bucket's mean, a ring at the finger's bucket (or now), and today a dotted line
        // on to full or empty at the power of now.
        if (d.charge != null) {
            float wdt = Math.max(2, 0.4f * u), halo = wdt + 0.7f * u;
            int mark = finger;
            float markSoc = mark >= 0 ? d.chargeAt(mark) : Float.NaN;
            if (mark < 0 && d.today() && !Float.isNaN(d.socNow)) { mark = d.now; markSoc = d.socNow; }
            List<float[]> pieces = new ArrayList<float[]>();
            for (int i = 0; i + 1 < d.n && i + 1 < d.charge.length; i++)
                if (!Float.isNaN(d.charge[i]) && !Float.isNaN(d.charge[i + 1]))
                    pieces.add(new float[]{px(plotX, slot, i), py(r.top, plotH, d.charge[i]), px(plotX, slot, i + 1), py(r.top, plotH, d.charge[i + 1])});
            if (mark > 0 && !Float.isNaN(markSoc) && finger < 0 && !Float.isNaN(d.chargeAt(mark - 1)))
                pieces.add(new float[]{px(plotX, slot, mark - 1), py(r.top, plotH, d.chargeAt(mark - 1)), px(plotX, slot, mark), py(r.top, plotH, markSoc)});
            Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG);
            ln.setStyle(Paint.Style.STROKE);
            ln.setStrokeCap(Paint.Cap.ROUND);
            for (int pass = 0; pass < 2; pass++)
                for (float[] p : pieces) {
                    ln.setColor(pass == 0 ? Style.CARD : Style.TEXT);
                    ln.setStrokeWidth(pass == 0 ? halo : wdt);
                    c.drawLine(p[0], p[1], p[2], p[3], ln);
                }
            if (mark >= 0 && !Float.isNaN(markSoc)) {
                long until = finger < 0 ? (d.fullAt != 0 ? d.fullAt : d.emptyAt) : 0;
                float x1 = px(plotX, slot, mark), y1 = py(r.top, plotH, markSoc);
                if (until != 0 && d.span == DAY) {
                    float x2 = Math.min(plotX + plotW - 1, plotX + slot * (until - d.t0) / 3600f), y2 = py(r.top, plotH, d.fullAt != 0 ? 100 : 0);
                    float len = (float) Math.hypot(x2 - x1, y2 - y1), dot = Math.max(2, wdt), gapD = dot * 3;
                    fill.setColor(alpha(Style.TEXT, 153));
                    for (float t = gapD; t < len; t += gapD) c.drawCircle(x1 + (x2 - x1) * t / len, y1 + (y2 - y1) * t / len, dot / 2, fill);
                }
                float rr = Math.max(4, u);
                fill.setColor(Style.CARD);
                c.drawCircle(x1, y1, rr, fill);
                rim.setColor(Style.TEXT);
                rim.setStrokeWidth(Math.max(2, 0.5f * u));
                c.drawCircle(x1, y1, rr, rim);
            }
        }
        // The words under the bars.
        float widest = 0;
        for (Object[] l : axis(d, h24, new Fits() { public boolean fits(int n) { return true; } }))
            widest = Math.max(widest, width((String) l[1], small, regular));
        final float wd = widest, uu = u;
        for (Object[] l : axis(d, h24, new Fits() { public boolean fits(int n) { return n * (wd + 2 * uu) <= plotW; } })) {
            float cx = plotX + slot * ((Integer) l[0] + 0.5f), lw = width((String) l[1], small, regular) + 2;
            words(c, (String) l[1], cx - lw / 2, r.bottom - lineH(small), lw, small, Style.DIM, regular, Paint.Align.CENTER);
        }
        // A finger on the bars: the bucket under it until it lifts.
        host.drag(new RectF(plotX, r.top, plotX + plotW, r.top + plotH), new PluginKit.Drag() {
            public void at(float x, float y, boolean up) {
                if (up) { finger = -1; return; }
                int i = Math.max(0, Math.min(d.n - 1, (int) ((x - plotX) / slot)));
                if (!Float.isNaN(d.bucket(i))) finger = i;
            }
        });
    }

    private static float px(float plotX, float slot, int i) { return plotX + slot * (i + 0.5f); }

    private static float py(float top, float h, float soc) { return top + (1 - Math.max(0, Math.min(100, soc)) / 100f) * h; }

    // ---- the devices: an icon where there is room, the name, the devices inside it, the number, a bar of its share
    private void rows(Canvas c, final Data d, float x, float y, float w, float h, int count, float u, float nameFont, float valueFont, float small,
                      Host host) {
        if (d.rows.isEmpty() || count <= 0) return;
        float rowH = h / count, icon = Math.min(rowH - 2 * u, 6 * u), gap = 2 * u, barH = Math.max(3, u);
        float need = 0;
        for (Object[] r : d.rows) need = Math.max(need, width((String) r[1], nameFont, medium) + width(kwh((Float) r[2], true), valueFont, regular) + 4 * u);
        boolean withIcons = need + icon + gap <= w, units = need <= w || withIcons;
        float biggest = Math.max(d.biggest, 0.0001f);
        for (int i = 0; i < d.rows.size() && i < count; i++) {
            final Object[] r = d.rows.get(i);
            float ry = y + i * rowH;
            int color = rowColor((Integer) r[3]);
            float tx = x;
            if (withIcons) {
                fill.setColor(alpha(color, 51));
                c.drawCircle(x + icon / 2, ry + rowH / 2, icon / 2, fill);
                String g = r[5] != null ? Icons.glyph((String) r[5]) : null;
                glyphs.setTextSize(icon * 0.55f);
                glyphs.setColor(color);
                glyphs.setTextAlign(Paint.Align.CENTER);
                c.drawText(g != null ? g : Icons.sure(context, "flash"), x + icon / 2, ry + rowH / 2 + icon * 0.2f, glyphs);
                tx += icon + gap;
            }
            float tw = x + w - tx;
            String value = kwh((Float) r[2], units);
            float vw = width(value, valueFont, regular) + 2, lh = lineH(nameFont);
            float ty = ry + (rowH - lh - barH - u) / 2;
            words(c, value, x + w - vw, ty + lh - lineH(valueFont), vw, valueFont, Style.DIM, regular, Paint.Align.RIGHT);
            float nameW = Math.min(width((String) r[1], nameFont, medium) + 2, tw - vw - 1.5f * u);
            words(c, (String) r[1], tx, ty, nameW, nameFont, Style.TEXT, medium, Paint.Align.LEFT);
            int inside = (Integer) r[4];
            if (inside > 0) {
                String words = units ? (inside == 1 ? "1 device" : inside + " devices") : String.valueOf(inside);
                float cx = tx + nameW + 1.5f * u, cw = x + w - vw - 1.5f * u - cx;
                if (cw >= width(words, small, regular)) words(c, words, cx, ty + lh - lineH(small), cw, small, Style.FAINT, regular, Paint.Align.LEFT);
            }
            float bw = Math.max(barH, tw * Math.min(1f, (Float) r[2] / biggest));
            box(c, tx, ty + lh + u, tx + bw, ty + lh + u + barH, color, barH / 2);
            if ((Integer) r[3] == 255) continue;  // Untracked has no device
            host.tap(new RectF(x, ry, x + w, ry + rowH), new Runnable() {
                public void run() {
                    String entity = (String) r[0];
                    titleName = (String) r[1];
                    if ((Integer) r[4] > 0) {
                        groups.add(ask.id);
                        Ask next = ask.copy();
                        next.what = DEVICES;
                        next.id = entity;
                        next.page = 0;
                        go(next);
                        return;
                    }
                    listAsk = ask.copy();
                    deviceFromList = true;
                    Ask next = ask.copy();
                    next.what = DEVICE;
                    next.id = entity;
                    next.page = 0;
                    go(next);
                }
            });
        }
    }

    // ---- Storage's panel: the batteries filled as far as they are charged, what went in and out and where
    private void storagePanel(Canvas c, Data d, RectF p, float ip, float u, float tabFont, float wordFont, float big, boolean h24) {
        float y = p.top + ip, wh = lineH(wordFont);
        words(c, "Storage", p.left + ip, y, p.width() - 2 * ip, tabFont, Style.TEXT, medium, Paint.Align.LEFT);
        y += lineH(tabFont) + 2 * u;
        if (d.today() && !Float.isNaN(d.socNow)) {
            float bw = p.width() - 2 * ip - 1.6f * u, bh = Math.max(lineH(big) + 2.5f * u, 9 * u);
            rim.setColor(Style.TEXT);
            rim.setStrokeWidth(Math.max(2, 0.35f * u));
            c.drawRoundRect(new RectF(p.left + ip, y, p.left + ip + bw, y + bh), 2.2f * u, 2.2f * u, rim);
            box(c, p.left + ip + bw + 0.3f * u, y + bh / 2 - 1.8f * u, p.left + ip + bw + 1.3f * u, y + bh / 2 + 1.8f * u, Style.TEXT, 0.5f * u);
            float inner = bw - 1.6f * u, fw = Math.max(2 * u, inner * Math.max(0, Math.min(100, d.socNow)) / 100f);
            box(c, p.left + ip + 0.8f * u, y + 0.8f * u, p.left + ip + 0.8f * u + fw, y + bh - 0.8f * u, E_BATTERY_OUT, 1.6f * u);
            String soc = Math.round(d.socNow) + "%";
            float sw = width(soc, big, medium);
            boolean inside = fw >= sw + 4 * u;
            words(c, soc, inside ? p.left + ip + 2.5f * u : p.left + ip + fw + 2.8f * u, y + (bh - lineH(big)) / 2, sw + 2, big,
                    inside ? 0xFFFFFFFF : Style.TEXT, medium, Paint.Align.LEFT);
            y += bh + 2 * u;
            String line = Float.isNaN(d.capacity) ? "" : kwh(d.socNow / 100f * d.capacity, false) + " of " + kwh(d.capacity, true);
            String state = storageState(d);
            if (!state.isEmpty()) {
                line += (line.isEmpty() ? "" : " · ") + state;
                if (!Float.isNaN(d.power)) line += String.format(Locale.getDefault(), " %.1f kW", Math.abs(d.power) / 1000f);
            }
            if (!line.isEmpty()) { words(c, line, p.left + ip, y, p.width() - 2 * ip, wordFont, Style.DIM, regular, Paint.Align.LEFT); y += wh + 0.6f * u; }
            String until = storageUntil(d, h24);
            if (!until.isEmpty()) { words(c, until, p.left + ip, y, p.width() - 2 * ip, wordFont, Style.TEXT, regular, Paint.Align.LEFT); y += wh; }
            y += 3 * u;
        }
        List<Object[]> items = legend(d, finger, h24);
        String[][] names = {{"From the sun", "From the grid"}, {"To the house", "To the grid"}};
        int[][] colors = {{E_SOLAR, E_GRID}, {ACCENT, eReturn()}};
        for (int s = 0; s < 2 && s < items.size(); s++) {
            if (y + wh > p.bottom - ip) return;
            pair(c, (String) items.get(s)[0], (String) items.get(s)[1], p.left + ip, y, p.width() - 2 * ip, wordFont, Style.TEXT, Style.TEXT, 2 * u);
            y += wh + 1.2f * u;
            if (finger >= 0) { y += u; continue; }
            float a = d.split[s * 2], b = d.split[s * 2 + 1], total = zero(Math.max(0, a)) + zero(Math.max(0, b));
            float barW = p.width() - 2 * ip, barH = 1.6f * u, bx = p.left + ip;
            if (total <= 0) box(c, bx, y, bx + barW, y + barH, Style.RAISED, barH / 2);
            for (int k = 0; k < 2; k++) {
                float v = k == 0 ? a : b, pw = total > 0 && !Float.isNaN(v) ? barW * Math.max(0, v) / total : 0;
                if (pw > 2) box(c, bx, y, bx + pw - 2, y + barH, colors[s][k], barH / 2);
                bx += pw;
            }
            y += barH + 1.5f * u;
            for (int k = 0; k < 2; k++) {
                float v = k == 0 ? a : b;
                if (Float.isNaN(v) || y + wh > p.bottom - ip) continue;
                float dot = 1.6f * u;
                fill.setColor(colors[s][k]);
                c.drawCircle(p.left + ip + dot / 2, y + wh / 2, dot / 2, fill);
                String share = total > 0 ? " · " + Math.round(100 * Math.max(0, v) / total) + "%" : "";
                pair(c, names[s][k], kwh(v, true) + share, p.left + ip + dot * 2, y, p.width() - 2 * ip - dot * 2, wordFont, Style.DIM, Style.TEXT, 2 * u);
                y += wh + 0.8f * u;
            }
            y += 2.5f * u;
        }
        if (finger >= 0) return;
        if (d.coverage >= 0 && y + wh < p.bottom - ip) {
            words(c, "Covered " + d.coverage + "% of your use", p.left + ip, y, p.width() - 2 * ip, wordFont, Style.TEXT, regular, Paint.Align.LEFT);
            y += wh + 0.8f * u;
        }
        String facts = "";
        if (!Float.isNaN(d.cycles)) facts = "Cycles " + String.format(Locale.getDefault(), d.cycles < 10 ? "%.1f" : "%.0f", d.cycles);
        if (d.efficiency >= 0) facts += (facts.isEmpty() ? "" : " · ") + "Efficiency " + d.efficiency + "%";
        if (!facts.isEmpty() && y + wh < p.bottom - ip) {
            words(c, facts, p.left + ip, y, p.width() - 2 * ip, wordFont, Style.DIM, regular, Paint.Align.LEFT);
            y += wh + 2.5f * u;
        }
        if (d.batteries.size() > 1 && y + lineH(tabFont) < p.bottom - ip) {
            words(c, "Batteries", p.left + ip, y, p.width() - 2 * ip, tabFont, Style.TEXT, medium, Paint.Align.LEFT);
            y += lineH(tabFont) + 1.5f * u;
            for (Object[] b : d.batteries) {
                if (y + wh + 2 * u > p.bottom - ip) break;
                float soc = (Float) b[1], cap = (Float) b[2];
                String right = Float.isNaN(soc) ? "--" : Math.round(soc) + "%";
                if (!Float.isNaN(cap)) right += " · " + kwh(cap, true);
                pair(c, (String) b[0], right, p.left + ip, y, p.width() - 2 * ip, wordFont, Style.TEXT, Style.DIM, 2 * u);
                y += wh + 0.6f * u;
                float barW = p.width() - 2 * ip, barH = 1.3f * u;
                box(c, p.left + ip, y, p.left + ip + barW, y + barH, Style.RAISED, barH / 2);
                if (!Float.isNaN(soc)) box(c, p.left + ip, y, p.left + ip + Math.max(barH, barW * Math.max(0, Math.min(100, soc)) / 100f), y + barH,
                        E_BATTERY_OUT, barH / 2);
                y += barH + 2.2f * u;
            }
        }
    }

    // =================================================================================================================
    // Used today and Solar today: the day's number and today's hours, beside each other on a wide card.
    void drawToday(Canvas c, Data d, String name, RectF r, float fs, int ink, int dim, float u) {
        boolean wide = r.width() * 2 >= r.height() * 3;
        float nameH = lineH(fs), unitSize = fs * 0.8f;
        String value = d != null ? kwh(d.used, false) : "--";
        float big = Math.min(fs * 2.2f, r.height() * 0.42f);
        float unitW = width("kWh", unitSize, regular) + 2;
        float textW = wide ? Math.max(r.width() * 2 / 5, width(value, big, light) + unitW + 2 * u) : r.width();
        while (width(value, big, light) + unitW + 1.5f * u > textW && big > fs) big *= 0.92f;
        words(c, name, r.left, r.top, textW, fs, ink, medium, Paint.Align.LEFT);
        float numberTop = wide ? r.bottom - big * 1.05f : r.top + nameH;
        text.setTypeface(light);
        text.setTextSize(big);
        text.setColor(ink);
        float baseY = numberTop + big * 0.82f;
        c.drawText(value, r.left, baseY, text);
        float nw = text.measureText(value);
        words(c, "kWh", r.left + nw + u, baseY - unitSize * 0.95f, unitW, unitSize, dim, regular, Paint.Align.LEFT);
        float bx, by, bw, bh;
        if (wide) { bx = r.left + textW + 2 * u; by = r.top + r.height() / 4; bw = r.right - bx; bh = r.bottom - by; }
        else { bx = r.left; by = r.top + nameH + big * 1.05f + 1.5f * u; bw = r.width(); bh = r.bottom - by; }
        if (d == null || bw <= 8 * u || bh <= 2 * u) return;
        int n = Math.max(d.n, 24);
        float top = 0.01f;
        for (int i = 0; i < n; i++) {
            float b = i < d.n ? d.bucket(i) : Float.NaN;
            if (!Float.isNaN(b)) top = Math.max(top, b);
            if (d.forecast != null && i < d.forecast.length && !Float.isNaN(d.forecast[i])) top = Math.max(top, d.forecast[i]);
        }
        top *= 1.05f;
        float slot = bw / n, barW = Math.max(1, slot * 0.62f), base = by + bh, stub = Math.max(2, 0.7f * u);
        for (int i = 0; i < n; i++) {
            float x1 = bx + slot * i + (slot - barW) / 2, x2 = x1 + barW;
            float b = i < d.n ? d.bucket(i) : Float.NaN;
            float f = d.forecast != null && i < d.forecast.length && !Float.isNaN(d.forecast[i]) ? d.forecast[i] : 0;
            if (Float.isNaN(b) && f <= 0) {
                fill.setColor(empty());
                c.drawRect(x1, base - stub, x2, base, fill);
                continue;
            }
            float sum = 0, y = base;
            for (int l = 0; l < d.series.length; l++) {
                if (i >= d.series[l].length || Float.isNaN(d.series[l][i]) || d.series[l][i] <= 0) continue;
                sum += d.series[l][i];
                float to = base - sum / top * bh;
                if (to >= y) continue;
                fill.setColor(paint(d.keys[l]));
                c.drawRect(x1, to, x2, y, fill);
                y = to;
            }
            if (f > sum) {
                float to = base - f / top * bh;
                if (to < y) {
                    fill.setColor(alpha(E_SOLAR, 77));
                    c.drawRect(x1, to, x2, y, fill);
                }
            }
        }
    }
}
