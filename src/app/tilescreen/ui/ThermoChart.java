package app.tilescreen.ui;

import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import app.tilescreen.core.Json;

/**
 * Thermo dial 0.4.0's chart of the last 24 hours (history_chart.h, history_logic.h): the temperature and the target as
 * stepped lines, and the hours the heating signal was on as a shaded band behind them. Asked of Home Assistant through
 * the app (the plugin's ha_commands, one question at a time): the thermostat's history in windows, since an answer of
 * the app is cut at about 3 KB (its lists to 192, 96, 48 rows), narrowed until a window comes whole; the heating
 * signal's state at the start, then its logbook page by page.
 */
final class ThermoChart {
    static final double WINDOW_S = 24 * 3600;
    static final int NO_TEMP = Integer.MIN_VALUE, MAX_REQUESTS = 60, MAX_SAMPLES = 480, MAX_SWITCHES = 160;
    static final long REPLY_MS = 15000, FRESH_S = 60;

    enum Phase { EMPTY, CLIMATE, HEAT_START, HEAT_LOG, DONE, FAILED }

    Phase phase = Phase.EMPTY;
    private PluginKit.Host host;
    String climate = "", heating = "";
    double start, end, logCursor;
    int asked, requests;
    long askedAt;
    boolean heatFailed, samplesFull, switchesFull;

    // The samples: from `at` (seconds from the chart's start) these tenths of a degree hold.
    final List<float[]> samples = new ArrayList<float[]>();
    // The heating: the moments it went on or off.
    final List<float[]> switches = new ArrayList<float[]>();
    boolean startOn;

    // The pager of the thermostat's windows.
    double cursor, spanEnd;
    final double[] later = new double[24];
    int depth;

    static boolean maybeCut(int n) { return n == 48 || n == 96 || n == 192; }

    static int splitRow(int n) { return n < 2 ? -1 : maybeCut(n) ? n * 3 / 4 : n / 2; }

    static String iso(double epoch) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(Math.round(epoch * 1000)));
    }

    boolean busy() { return phase == Phase.CLIMATE || phase == Phase.HEAT_START || phase == Phase.HEAT_LOG; }

    /** The view opens: ask, unless what it has is less than a minute old. */
    void load(PluginKit.Ctx c, String climateEntity, String heatingEntity) {
        double now = System.currentTimeMillis() / 1000.0;
        if (busy() && climateEntity.equals(climate)) return;
        if (phase == Phase.DONE && climateEntity.equals(climate) && heatingEntity.equals(heating) && now - end < FRESH_S) return;
        host = c.host;
        climate = climateEntity;
        heating = heatingEntity;
        samples.clear();
        switches.clear();
        startOn = false;
        heatFailed = samplesFull = switchesFull = false;
        requests = 0;
        asked = 0;
        end = now;
        start = end - WINDOW_S;
        cursor = start;
        spanEnd = end;
        depth = 0;
        phase = Phase.CLIMATE;
        ask();
    }

    private void ask() {
        if (++requests > MAX_REQUESTS) {
            fail();
            return;
        }
        Map<String, Object> request = new LinkedHashMap<String, Object>(), data = new LinkedHashMap<String, Object>();
        boolean log = phase == Phase.HEAT_LOG;
        request.put("ask", log ? "logbook/get_events" : "history/history_during_period");
        double from = cursor, to = spanEnd;
        if (phase == Phase.HEAT_START) { from = start; to = start + 1; }
        if (log) { from = logCursor; to = end; }
        data.put("start_time", iso(from));
        data.put("end_time", iso(to));
        List<Object> ids = new ArrayList<Object>();
        ids.add(phase == Phase.CLIMATE ? climate : heating);
        data.put("entity_ids", ids);
        if (!log) data.put("significant_changes_only", false);
        if (phase == Phase.HEAT_START) data.put("no_attributes", true);
        request.put("data", data);
        asked = host == null ? 0 : host.ask("thermo_dial", request);
        askedAt = SystemClock.uptimeMillis();
        if (asked == 0) fail();
    }

    private void fail() {
        if (phase == Phase.CLIMATE) phase = Phase.FAILED;
        else failHeating();
    }

    /** Without the heating's whole story its bands would lie: the two lines stay, and the legend says so. */
    private void failHeating() {
        heatFailed = true;
        switches.clear();
        phase = Phase.DONE;
    }

    /** A question nobody answered in time. */
    void tick() {
        if (asked != 0 && SystemClock.uptimeMillis() - askedAt >= REPLY_MS) {
            asked = 0;
            fail();
        }
    }

    private static int temperature(Object v) {
        return v instanceof Number ? (int) Math.round(((Number) v).doubleValue() * 10) : NO_TEMP;
    }

    private void add(float at, int now, int set) {
        if (!samples.isEmpty()) {
            float[] last = samples.get(samples.size() - 1);
            if ((int) last[1] == now && (int) last[2] == set) return;
        }
        if (samples.size() >= MAX_SAMPLES) {
            samplesFull = true;
            return;
        }
        samples.add(new float[]{at, now, set});
    }

    /** An answer; those to other questions do not count. */
    void onMessage(Map<String, Object> m) {
        if (take(m)) ask();
        if (host != null) host.redraw(0);
    }

    /** Whether the answer asks for another question. */
    private boolean take(Map<String, Object> m) {
        Double re = Json.dbl(m, "re");
        if (asked == 0 || re == null || re.intValue() != asked) return false;
        asked = 0;
        boolean ok = Boolean.TRUE.equals(m.get("ok"));
        Object result = m.get("result");
        if (phase == Phase.CLIMATE) {
            Map<String, Object> r = Json.obj(result);
            List<Object> at = r == null ? null : Json.arr(r.get("at"));
            if (!ok || at == null) {
                phase = Phase.FAILED;
                return false;
            }
            List<Object> now = Json.arr(r.get("now")), set = Json.arr(r.get("set"));
            int n = at.size(), nNow = now == null ? 0 : now.size(), nSet = set == null ? 0 : set.size(), row = splitRow(n);
            double split = row > 0 && at.get(row) instanceof Number ? ((Number) at.get(row)).doubleValue() : 0;
            if (!(!maybeCut(n) && nNow == n && nSet == n)) {
                // Narrow the window at a row's time, while that lies inside it; else there are no temperatures here.
                if (row > 0 && split > cursor + 0.001 && split < spanEnd - 0.001) {
                    if (depth < later.length) later[depth++] = spanEnd;
                    spanEnd = split;
                    return true;
                }
                add((float) (cursor - start), NO_TEMP, NO_TEMP);
            } else {
                for (int i = 0; i < n; i++) {
                    double since = Math.max(0, (at.get(i) instanceof Number ? ((Number) at.get(i)).doubleValue() : start) - start);
                    add((float) since, temperature(now.get(i)), temperature(set.get(i)));
                }
            }
            cursor = spanEnd;
            spanEnd = depth > 0 ? later[--depth] : end;
            if (cursor < end - 0.5) return true;
            if (!heating.isEmpty()) {
                phase = Phase.HEAT_START;
                return true;
            }
            phase = Phase.DONE;
            return false;
        }
        if (phase == Phase.HEAT_START) {
            Map<String, Object> r = Json.obj(result);
            if (!ok || r == null) {
                failHeating();
                return false;
            }
            startOn = "on".equals(r.get("first"));
            logCursor = start + 1;
            phase = Phase.HEAT_LOG;
            return true;
        }
        if (phase == Phase.HEAT_LOG) {
            List<Object> events = Json.arr(result);
            if (!ok || events == null) {
                failHeating();
                return false;
            }
            int fresh = 0;
            for (Object o : events) {
                Map<String, Object> e = Json.obj(o);
                if (e == null) continue;
                double when = e.get("when") instanceof Number ? ((Number) e.get("when")).doubleValue() : 0;
                String state = e.get("state") instanceof String ? (String) e.get("state") : "";
                if (when < logCursor || when > end || state.isEmpty()) continue;
                boolean on = state.equals("on");
                boolean was = switches.isEmpty() ? startOn : switches.get(switches.size() - 1)[1] > 0;
                if (on != was) {
                    if (switches.size() >= MAX_SWITCHES) switchesFull = true;
                    else switches.add(new float[]{(float) (when - start), on ? 1 : 0});
                }
                logCursor = when + 0.001;
                fresh++;
            }
            if (fresh > 0) return true;
            phase = Phase.DONE;
        }
        return false;
    }

    // ---- drawing ----

    private static int floorDegree(int t) { return (t >= 0 ? t / 10 : -((-t + 9) / 10)) * 10; }

    /** `legendRight`: where the legend's row ends (the card's key stands right of it); `legendH` that row's height. */
    void draw(PluginKit.Ctx c, RectF b, float legendRight, float legendH) {
        tick();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (float[] s : samples)
            for (int k = 1; k <= 2; k++) {
                int t = (int) s[k];
                if (t == NO_TEMP) continue;
                lo = Math.min(lo, t);
                hi = Math.max(hi, t);
            }
        float body = c.fs * 0.85f, line = body * 1.35f;
        if (phase != Phase.DONE || lo > hi) {
            String note = busy() || phase == Phase.EMPTY ? "Loading history..." : phase == Phase.FAILED ? "History unavailable"
                    : "No data in the last 24 hours";
            c.words(note, b.centerX(), b.centerY() + body * 0.35f, body, c.dim, c.regular, Paint.Align.CENTER);
            if (busy()) c.host.redraw(500);
            return;
        }
        int aLo = floorDegree(lo - 3), aHi = floorDegree(hi + 3 + 9);
        while (aHi - aLo < 40) {
            aHi += 10;
            if (aHi - aLo < 40) aLo -= 10;
        }
        int accent = Style.isDark() ? Style.BLUE : 0xFF1976D2;
        // The legend: Actual, Target and (with a heating signal) Heating.
        String[] words = {"Actual", "Target", heatFailed ? "Heating n/a" : "Heating"};
        int count = heating.isEmpty() ? 2 : 3;
        float mark = 3.5f * c.u, gap = 1.5f * c.u, total = 0;
        for (int i = 0; i < count; i++) total += mark + gap + c.width(words[i], body, c.regular);
        float between = Math.min(5 * c.u, Math.max(gap, (b.width() - total) / Math.max(1, count - 1)));
        float x = b.left + Math.max(0, (legendRight - b.left - total - between * (count - 1)) / 2), ly = b.top + legendH / 2;
        for (int i = 0; i < count; i++) {
            if (i == 2) {
                c.fill.setColor(0x66FFA000);
                c.c.drawRect(x, ly - mark / 2, x + mark, ly + mark / 2, c.fill);
            } else {
                c.fill.setColor(i == 0 ? c.ink : accent);
                float th = i == 0 ? Math.max(2, c.u) : Math.max(2, c.u * 0.5f);
                c.c.drawRect(x, ly - th / 2, x + mark, ly + th / 2, c.fill);
            }
            c.words(words[i], x + mark + gap, ly + body * 0.35f, body, c.dim, c.regular, Paint.Align.LEFT);
            x += mark + gap + c.width(words[i], body, c.regular) + between;
        }
        float left = b.left + c.width("-88°", body, c.regular) + gap;
        float top = b.top + Math.max(line, legendH) + gap + line / 2, bottom = b.bottom - line - gap;
        float pw = Math.max(1, b.right - left - 2), ph = Math.max(1, bottom - top);
        final int axLo = aLo, axHi = aHi;
        // The heating's bands.
        if (!heating.isEmpty() && !heatFailed) {
            c.fill.setColor(0x40FFA000);
            boolean on = startOn;
            float since = 0;
            for (float[] s : switches) {
                if (on) c.c.drawRect(left + xOf(since, pw), top, left + Math.max(xOf(s[0], pw), xOf(since, pw) + 1), top + ph, c.fill);
                on = s[1] > 0;
                since = s[0];
            }
            if (on) c.c.drawRect(left + xOf(since, pw), top, left + pw, top + ph, c.fill);
        }
        // The degree lines: at most six, at whole steps.
        int degrees = (aHi - aLo) / 10, every = Math.max(1, (degrees + 4) / 5);
        while (every < degrees && ph * every / degrees < line) every++;
        c.fill.setColor(Style.LINE);
        for (int i = 0, t = aLo; i < 6 && t <= aHi; i++, t += every * 10) {
            float y = top + ph - (float) (t - aLo) / (aHi - aLo) * ph;
            c.c.drawRect(left, y, left + pw, y + 1, c.fill);
            c.words((t / 10) + "°", left - gap, y + body * 0.35f, body, c.dim, c.regular, Paint.Align.RIGHT);
        }
        // The hours: the first whole hour divisible by six, then every six hours.
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis((long) (start * 1000));
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.HOUR_OF_DAY, 1);
        while (cal.get(Calendar.HOUR_OF_DAY) % 6 != 0) cal.add(Calendar.HOUR_OF_DAY, 1);
        for (int i = 0; i < 4 && cal.getTimeInMillis() / 1000.0 <= end; i++, cal.add(Calendar.HOUR_OF_DAY, 6)) {
            int h = cal.get(Calendar.HOUR_OF_DAY);
            String text = c.host.clock24() ? String.format(Locale.ROOT, "%02d:00", h) : (h % 12 == 0 ? 12 : h % 12) + (h < 12 ? " AM" : " PM");
            float tw = c.width(text, body, c.regular);
            float tx = Math.min(Math.max(left, left + xOf(cal.getTimeInMillis() / 1000.0 - start, pw) - tw / 2), left + pw - tw);
            c.words(text, tx, bottom + gap + body, body, c.dim, c.regular, Paint.Align.LEFT);
        }
        series(c, false, left, top, pw, ph, axLo, axHi, c.ink, Math.max(2, c.u * 0.7f));
        series(c, true, left, top, pw, ph, axLo, axHi, accent, Math.max(2, c.u * 0.45f));
        if (samplesFull || switchesFull)
            c.words("Chart incomplete", b.centerX(), top + body, body, c.dim, c.regular, Paint.Align.CENTER);
    }

    private static float xOf(double at, float pw) { return (float) (Math.min(Math.max(at, 0), WINDOW_S) / WINDOW_S * (pw - 1)); }

    /** A stepped series: each value holds until the next change; where one is missing the line breaks. */
    private void series(PluginKit.Ctx c, boolean set, float left, float top, float pw, float ph, int lo, int hi, int colour, float width) {
        Path path = new Path();
        boolean open = false;
        for (int i = 0; i < samples.size(); i++) {
            int v = (int) samples.get(i)[set ? 2 : 1];
            if (v == NO_TEMP) {
                open = false;
                continue;
            }
            float y = top + ph - (float) (v - lo) / (hi - lo) * ph;
            float x0 = left + xOf(samples.get(i)[0], pw), x1 = left + xOf(i + 1 < samples.size() ? samples.get(i + 1)[0] : WINDOW_S, pw);
            if (!open) path.moveTo(x0, y);
            else path.lineTo(x0, y);
            path.lineTo(x1, y);
            open = true;
        }
        c.line.setColor(colour);
        c.line.setStrokeWidth(width);
        c.line.setStrokeJoin(Paint.Join.ROUND);
        c.c.drawPath(path, c.line);
    }
}
