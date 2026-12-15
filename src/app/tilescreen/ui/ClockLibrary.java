package app.tilescreen.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * The clock library, a port of Tessera's module_clock_faces.cpp (firmware 0.74.0, docs/CLOCK_FACES.md): one set of faces
 * the clock tile and the screensaver share. A face draws into a room of any size, a tile's whole card with its padding
 * and rounded corner or the screensaver's whole glass, and follows that room's outline. The firmware picks the largest
 * of its font steps that fits; here a size is worked out for the room, within the same bounds.
 */
public final class ClockLibrary {
    static final int RIM = 0, ROUND = 1, DOTS = 2, STACK = 3, CORNER = 4, RING = 5, FAN = 6, SUN = 7, WORDS = 8, LCD = 9,
            WANDER = 10, ONEDOT = 11, PRIDE = 12;
    private static final String[] KEYS = {"analog", "dial", "digital", "stack", "corner", "ring", "fan", "sun", "words", "lcd",
            "wander", "onedot", "pride"};
    private static final float PI = (float) Math.PI;
    /** Whether a rounded clip holds on this Android (4.3 and later, App sets it). */
    public static volatile boolean roundClip = true;

    /** The face of a key, as face_of reads it; -1 for one that is not in the library. The screensaver names the dots "dots". */
    static int faceOf(String key) {
        if (key == null || key.isEmpty()) return DOTS;
        if (key.equals("dots")) return DOTS;
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }

    /** The tones a face draws in (clock_faces::Tones), RGB without alpha. */
    static final class Tones {
        int ground, ink, soft, tick, minor, hand, edge, accent, track;
        boolean dark;
    }

    // theme.h's fixed colours.
    private static final int LCD_GROUND = 0x9FA892, LCD_INK = 0x1E2418, LCD_GHOST = 0x929B85, GOLD = 0xB8913A, AMBER = 0xFFC107,
            WHITE = 0xFFFFFF, BLACK = 0x000000;
    private static final int[] STRIPES = {0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x004DFF, 0x750787};
    // The chevron's bands, the outer first: colour, where its edges cross the hoist, how far its tip reaches (of the height).
    private static final float[][] WEDGES = {{BLACK, -0.2521f, 0.7517f}, {0x613915, -0.126f, 0.6257f}, {0x74D7EE, 0f, 0.5018f},
            {0xFFAFC8, 0.126f, 0.3727f}, {WHITE, 0.252f, 0.2496f}};

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Path path = new Path();
    private final RectF oval = new RectF();

    // What one draw works with: a millimetre and a design pixel of glass, the room, the font sizes and the clock's settings.
    private float mm, unit;
    private float W, H, pad, radius;
    private float label, control, small, watchValue, watch;
    private boolean clock24;

    ClockLibrary() {
        line.setStyle(Paint.Style.STROKE);
        fill.setStyle(Paint.Style.FILL);
    }

    /**
     * Draws face `face` into the room at (x, y), `w` by `h`, with its padding and corner radius. `fs` is the size of the
     * card's name (the label step), from which the other steps follow; `mm` a millimetre of glass in pixels; `rise` and
     * `set` today's sunrise and sunset ("HH:MM") for the sun face.
     */
    void draw(Canvas c, int face, float x, float y, float w, float h, float roomPad, float roomRadius, Tones k, Calendar now,
              boolean clock24, float fs, float mm, String rise, String set) {
        this.mm = mm;
        this.unit = mm / 6.3f;
        this.W = w; this.H = h; this.pad = roomPad; this.radius = roomRadius;
        this.clock24 = clock24;
        label = fs; small = fs * 0.86f; control = fs * 1.08f; watchValue = fs * 1.5f; watch = fs * 1.95f;
        c.save();
        c.translate(x, y);
        // Nothing past the room: a face's field (the fan) reaches beyond it, and the card's corners are round. A rounded
        // clip needs Android 4.3 where the view is drawn by the GPU; before it the room's rectangle holds it.
        c.clipRect(0, 0, w, h);
        if (radius > 0 && roundClip) {
            path.reset();
            oval.set(0, 0, w, h);
            path.addRoundRect(oval, radius, radius, Path.Direction.CW);
            c.clipPath(path);
        }
        switch (face) {
            case RIM: rim(c, k, now); break;
            case ROUND: round(c, k, now); break;
            case DOTS: dots(c, k, now); break;
            case STACK: stack(c, k, now); break;
            case CORNER: corner(c, k, now); break;
            case RING: ring(c, k, now); break;
            case FAN: fan(c, k, now); break;
            case SUN: sun(c, k, now, rise, set); break;
            case WORDS: words(c, k, now); break;
            case LCD: lcd(c, now); break;
            case WANDER: wander(c, k, now); break;
            case ONEDOT: onedot(c, k, now); break;
            case PRIDE: pride(c, now); break;
            default: break;
        }
        c.restore();
        text.setTextAlign(Paint.Align.LEFT);
    }

    private float px(float n) { return Math.max(1, n * unit); }

    static int mix(int a, int b, int weight) {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int v = (((a >> shift) & 255) * weight + ((b >> shift) & 255) * (255 - weight)) / 255;
            out |= v << shift;
        }
        return out;
    }

    // ---- marks
    private void stroke(Canvas c, float x1, float y1, float x2, float y2, float w, int color, boolean round) {
        line.setStrokeWidth(Math.max(1, w));
        line.setStrokeCap(round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
        line.setColor(0xFF000000 | color);
        c.drawLine(x1, y1, x2, y2, line);
    }

    private void dot(Canvas c, float x, float y, float r, int color) {
        fill.setColor(0xFF000000 | color);
        c.drawCircle(x, y, Math.max(1, r), fill);
    }

    private void tri(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        path.reset();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        fill.setColor(0xFF000000 | color);
        c.drawPath(path, fill);
    }

    private void box(Canvas c, float x, float y, float w, float h, int color, float r) {
        fill.setColor(0xFF000000 | color);
        oval.set(x, y, x + w, y + h);
        if (r > 0) c.drawRoundRect(oval, r, r, fill);
        else c.drawRect(x, y, x + w, y + h, fill);
    }

    // ---- letters: digits stand about 0.71 of the size, a line about 1.17
    private static float digitsH(float size) { return size * 0.71f; }
    private static float lineH(float size) { return size * 1.17f; }

    private float width(String s, float size, Typeface face) {
        text.setTypeface(face);
        text.setTextSize(size);
        return text.measureText(s);
    }

    /** The largest size whose `s` fits w with its digits at most h tall; 0 where it would be under the smallest step. */
    private float fit(String s, float w, float h) {
        if (w <= 0 || h <= 0) return 0;
        float size = h / 0.71f, tw = width(s, size, regular);
        if (tw > w) size *= w / tw;
        return size < watch * 0.98f ? 0 : size;
    }

    private void wordsAt(Canvas c, String s, float x, float top, float w, float size, int color, Typeface face, Paint.Align align) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(0xFF000000 | color);
        text.setTextAlign(align);
        float ax = align == Paint.Align.CENTER ? x + w / 2 : align == Paint.Align.RIGHT ? x + w : x;
        c.drawText(s, ax, top + (lineH(size) + digitsH(size)) / 2, text);
    }

    /** Digits with their visible top at `top`. */
    private void digitsBox(Canvas c, String s, float x, float top, float w, float size, int color, Paint.Align align) {
        text.setTypeface(regular);
        text.setTextSize(size);
        text.setColor(0xFF000000 | color);
        text.setTextAlign(align);
        float ax = align == Paint.Align.CENTER ? x + w / 2 : align == Paint.Align.RIGHT ? x + w : x;
        c.drawText(s, ax, top + digitsH(size), text);
    }

    private void digitsMid(Canvas c, String s, float cx, float cy, float size, int color) {
        digitsBox(c, s, cx, cy - digitsH(size) / 2, 0, size, color, Paint.Align.CENTER);
    }

    // ---- words of the time
    private static String two(int v) { return (v < 10 ? "0" : "") + v; }
    private String hoursOf(Calendar t) {
        int h = t.get(Calendar.HOUR_OF_DAY);
        return clock24 ? two(h) : String.valueOf(h % 12 != 0 ? h % 12 : 12);
    }
    private static String minutesOf(Calendar t) { return two(t.get(Calendar.MINUTE)); }
    private String timeOf(Calendar t) { return hoursOf(t) + ":" + minutesOf(t); }
    private static String fmt(Calendar t, String pattern) { return new SimpleDateFormat(pattern, Lang.locale()).format(t.getTime()); }
    private static String dayLine(Calendar t) { return fmt(t, "EEEE d MMMM"); }
    private static String dayMonth(Calendar t) { return fmt(t, "d MMMM"); }
    private static String dayShort(Calendar t) { return fmt(t, "EEE d"); }
    private static String weekday(Calendar t) { return fmt(t, "EEEE"); }
    private static float hourAngle(Calendar t) { return (t.get(Calendar.HOUR) + t.get(Calendar.MINUTE) / 60f) * PI / 6; }
    private static float minuteAngle(Calendar t) { return t.get(Calendar.MINUTE) * PI / 30; }

    // ---- the room's outline
    private static float rectSdf(float x, float y, float hx, float hy, float r) {
        float qx = Math.abs(x) - (hx - r), qy = Math.abs(y) - (hy - r);
        return (float) Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
    }

    /** How far from the middle a ray at `theta` (clockwise from 12) leaves the rounded rectangle. */
    private static float ringEdge(float theta, float hx, float hy, float r) {
        float dx = (float) Math.sin(theta), dy = (float) -Math.cos(theta), lo = 0, hi = hx + hy;
        for (int i = 0; i < 32; i++) {
            float m = (lo + hi) / 2;
            if (rectSdf(m * dx, m * dy, hx, hy, r) < 0) lo = m; else hi = m;
        }
        return lo;
    }

    /** A point at `u` (0..1) along a rounded rectangle centred on (0, 0), clockwise from the top middle, into out. */
    private static void outlineAt(float u, float hx, float hy, float r, float[] out) {
        float sx = 2 * (hx - r), sy = 2 * (hy - r), arc = PI * r / 2, L = 2 * sx + 2 * sy + 4 * arc, d = u * L, rr = Math.max(1, r);
        float[] lens = {sx / 2, arc, sy, arc, sx, arc, sy, arc};
        int seg = 0;
        while (seg < lens.length && d > lens[seg]) { d -= lens[seg]; seg++; }
        double a = d / rr;
        switch (seg) {
            case 0: out[0] = d; out[1] = -hy; return;
            case 1: out[0] = hx - r + r * (float) Math.sin(a); out[1] = -(hy - r) - r * (float) Math.cos(a); return;
            case 2: out[0] = hx; out[1] = -(hy - r) + d; return;
            case 3: out[0] = hx - r + r * (float) Math.cos(a); out[1] = (hy - r) + r * (float) Math.sin(a); return;
            case 4: out[0] = (hx - r) - d; out[1] = hy; return;
            case 5: out[0] = -(hx - r) - r * (float) Math.sin(a); out[1] = (hy - r) + r * (float) Math.cos(a); return;
            case 6: out[0] = -hx; out[1] = (hy - r) - d; return;
            case 7: out[0] = -(hx - r) - r * (float) Math.cos(a); out[1] = -(hy - r) - r * (float) Math.sin(a); return;
            default: out[0] = Math.min(d, sx / 2) - sx / 2; out[1] = -hy;
        }
    }

    private final float[] p0 = new float[2], p1 = new float[2];

    /** A track along the room's outline `inset` in: up to `done` (0..1) in `on`, the rest in `off`. */
    private void track(Canvas c, float inset, float w, float done, int on, int off) {
        float cx = W / 2, cy = H / 2, hx = cx - inset - w / 2, hy = cy - inset - w / 2, r = Math.max(w, radius - inset - w / 2);
        if (hx <= r || hy <= r) return;
        float L = 4 * (hx - r) + 4 * (hy - r) + 2 * PI * r;
        int n = Math.max(60, (int) (L / Math.max(2, px(3))));
        outlineAt(0, hx, hy, r, p0);
        for (int i = 1; i <= n; i++) {
            float u = i / (float) n;
            outlineAt(u, hx, hy, r, p1);
            stroke(c, cx + p0[0], cy + p0[1], cx + p1[0], cy + p1[1], w, u <= done + 0.0001f ? on : off, true);
            p0[0] = p1[0]; p0[1] = p1[1];
        }
    }

    /** The room's outline `m` in from its edge: {cx, cy, hx, hy, r}. */
    private float[] rimOf(float m) { return new float[]{W / 2, H / 2, W / 2 - m, H / 2 - m, Math.max(0, radius - m * 0.8f)}; }

    // ---- hands: a thin stem out of the middle, then the blade; a dot over the middle
    private void hands(Canvas c, Tones k, float cx, float cy, float hourLen, float minuteLen, float blade, Calendar t) {
        float stem = Math.max(2, blade / 3);
        hand(c, k.hand, cx, cy, hourAngle(t), hourLen, blade, stem);
        hand(c, k.hand, cx, cy, minuteAngle(t), minuteLen, blade, stem);
        dot(c, cx, cy, blade * 0.62f, k.hand);
    }

    private void hand(Canvas c, int color, float cx, float cy, float a, float len, float blade, float stem) {
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a), from = Math.max(2 * mm, len * 0.16f);
        stroke(c, cx, cy, cx + dx * from, cy + dy * from, stem, color, true);
        stroke(c, cx + dx * from, cy + dy * from, cx + dx * len, cy + dy * len, blade, color, true);
    }

    /** The numerals' size: the first step whose digits stand at most `most` tall. */
    private float numeralSize(float most) {
        for (float s : new float[]{watch, watchValue, control, label}) if (digitsH(s) <= most) return s;
        return 0;
    }

    // ---- Rim: the card is the dial. Ticks follow its rounded outline, the hands reach the ticks.
    private void rim(Canvas c, Tones k, Calendar now) {
        float S = Math.min(W, H);
        float[] o = rimOf(Math.max(px(5), pad * 0.55f));
        boolean tiny = S < 22 * mm;
        float major = Math.max(px(6), S * 0.085f), minor = Math.max(px(3), S * 0.035f);
        float wmaj = Math.max(2, Math.round(S * 0.016f)), wmin = Math.max(1, Math.round(S * 0.006f));
        float nf = numeralSize(S * 0.11f);
        boolean numerals = !tiny && nf > 0;
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            if ((tiny && !hour) || (numerals && hour && (i / 5) % 3 == 0)) continue;
            float a = i * PI / 30, dx = (float) Math.sin(a), dy = (float) -Math.cos(a), e = ringEdge(a, o[2], o[3], o[4]), len = hour ? major : minor;
            stroke(c, o[0] + dx * e, o[1] + dy * e, o[0] + dx * (e - len), o[1] + dy * (e - len), hour ? wmaj : wmin, hour ? k.tick : k.minor, false);
        }
        if (numerals) for (int n = 3; n <= 12; n += 3) {
            float a = n * PI / 6, dx = (float) Math.sin(a), dy = (float) -Math.cos(a), e = ringEdge(a, o[2], o[3], o[4]);
            String t = String.valueOf(n);
            float w = width(t, nf, regular), h = digitsH(nf), d = e - minor * 0.6f - (Math.abs(dx) * w / 2 + Math.abs(dy) * h / 2) - px(2);
            digitsMid(c, t, o[0] + dx * d, o[1] + dy * d, nf, k.ink);
        }
        float inner = Math.min(o[2], o[3]);
        if (!tiny) {
            String d = dayShort(now);
            float pw = width(d, label, bold) + px(14), ph = lineH(label) + px(4), y = o[1] + inner * 0.42f;
            // Clear of the 6 where the numerals stand, or not at all.
            boolean clear = !numerals || y + ph + px(4) <= o[1] + ringEdge(PI, o[2], o[3], o[4]) - minor * 0.6f - digitsH(nf) - px(2);
            if (clear && y + ph < o[1] + inner - major) {
                box(c, o[0] - pw / 2, y, pw, ph, k.track, ph / 2);
                wordsAt(c, d, o[0] - pw / 2, y + px(2), pw, label, k.soft, bold, Paint.Align.CENTER);
            }
        }
        float blade = Math.max(px(4), Math.round(S * 0.038f)), ah = hourAngle(now), am = minuteAngle(now);
        hands(c, k, o[0], o[1], Math.min(inner * 0.75f, (ringEdge(ah, o[2], o[3], o[4]) - major) * 0.58f),
                ringEdge(am, o[2], o[3], o[4]) - major * (numerals ? 1.6f : 1.15f), blade, now);
    }

    // ---- Round: a round dial, the day beside it on a long room and under it on a tall one.
    private void round(Canvas c, Tones k, Calendar now) {
        float w = W - 2 * pad, h = H - 2 * pad, x0 = pad, y0 = pad;
        boolean side = w >= h * 1.35f, under = h >= w * 1.35f;
        float D = Math.min(w, h), cx = x0 + w / 2, cy = y0 + h / 2;
        if (side) {
            String number = String.valueOf(now.get(Calendar.DAY_OF_MONTH)), day = weekday(now), month = fmt(now, "MMMM");
            float big = fit(number, w - D - px(12), h * 0.45f);
            if (big > 0 && w - D - px(12) >= width(day, label, bold)) {
                float col = Math.max(width(day, label, bold), Math.max(width(number, big, regular), width(month, control, regular)));
                float gx = Math.max(0, Math.min(px(24), (w - D - col) / 2)), left = x0 + (w - (D + gx + col)) / 2;
                cx = left + D / 2;
                float total = lineH(label) + digitsH(big) + px(12) + lineH(control), y = y0 + (h - total) / 2, x = left + D + gx;
                wordsAt(c, day, x, y, col + 2, label, k.accent, bold, Paint.Align.LEFT);
                digitsBox(c, number, x, y + lineH(label) + px(4), col + 2, big, k.ink, Paint.Align.LEFT);
                wordsAt(c, month, x, y + lineH(label) + digitsH(big) + px(10), col + 2, control, k.soft, regular, Paint.Align.LEFT);
            }
        } else if (under) {
            float dh = lineH(control) + px(12);
            D = Math.min(w, h - dh);
            cy = y0 + (h - dh) / 2;
            wordsAt(c, dayLine(now), x0, cy + D / 2 + px(10), w, control, k.soft, regular, Paint.Align.CENTER);
        }
        float R = D / 2 - 1;
        dot(c, cx, cy, R, k.track);
        boolean tiny = R < 10 * mm;
        float nf = numeralSize(R * 0.2f);
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            if ((!hour && tiny) || (hour && !tiny && nf > 0 && (i / 5) % 3 == 0)) continue;
            float a = i * PI / 30, dx = (float) Math.sin(a), dy = (float) -Math.cos(a), ro = R * 0.92f, len = hour ? R * 0.12f : R * 0.05f;
            stroke(c, cx + dx * ro, cy + dy * ro, cx + dx * (ro - len), cy + dy * (ro - len), hour ? Math.max(2, R * 0.035f) : Math.max(1, R * 0.012f),
                    hour ? k.tick : k.minor, false);
        }
        if (!tiny && nf > 0) for (int n = 3; n <= 12; n += 3) {
            float a = n * PI / 6, dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
            String t = String.valueOf(n);
            float tw = width(t, nf, regular), th = digitsH(nf), d = R * 0.92f - R * 0.12f - px(3) - (Math.abs(dx) * tw / 2 + Math.abs(dy) * th / 2);
            digitsMid(c, t, cx + dx * d, cy + dy * d, nf, k.ink);
        }
        hands(c, k, cx, cy, R * 0.5f, R * 0.76f, Math.max(px(4), R * 0.075f), now);
    }

    // ---- Stack: the time as large as the room allows, the hours over the minutes on a room about as tall as wide.
    private float stackGap;

    private float plan(boolean stacked, float top, String line) {
        float w = W - 2 * pad, h = H - 2 * pad - top;
        float size = stacked ? fit("00", w, h / (2 + 1f / 7)) : fit(line, w, h);
        stackGap = size > 0 ? Math.max(px(2), digitsH(size) / 7) : 0;
        if (stacked && size > 0 && 2 * digitsH(size) + stackGap > h) size = 0;
        return size;
    }

    private void stack(Canvas c, Tones k, Calendar now) {
        float w = W - 2 * pad, h = H - 2 * pad, x0 = pad, y0 = pad;
        String hh = hoursOf(now), mmText = minutesOf(now), line = timeOf(now);
        float dl = lineH(label) + px(4);
        float one = plan(false, 0, line), twoRows = plan(true, 0, line);
        boolean stacked = twoRows > 0 && (one == 0 || twoRows > one * 1.25f);
        float font = stacked ? twoRows : one;
        if (font == 0) font = watch;
        float gap = stacked ? Math.max(px(2), digitsH(font) / 7) : 0;
        // The day over it where that leaves the digits as large.
        float with = plan(stacked, dl, line);
        boolean date = with >= font * 0.98f;
        float dh = digitsH(font), block = stacked ? 2 * dh + gap : dh, top = date ? dl : 0, y = y0 + top + (h - top - block) / 2;
        if (date) {
            String d = dayLine(now);
            if (width(d, label, bold) > w) d = dayShort(now);
            wordsAt(c, d, x0, y0, w, label, k.accent, bold, Paint.Align.LEFT);
        }
        if (stacked) {
            digitsBox(c, hh, x0, y, w, font, k.ink, Paint.Align.LEFT);
            digitsBox(c, mmText, x0, y + dh + gap, w, font, k.ink, Paint.Align.LEFT);
        } else {
            digitsBox(c, line, x0, y, w, font, k.ink, Paint.Align.LEFT);
        }
    }

    // ---- Corner: a card like every other, the day where a card has its name, the time where it has its value.
    private void corner(Canvas c, Tones k, Calendar now) {
        float w = W - 2 * pad, h = H - 2 * pad, x0 = pad, y0 = pad;
        String t = timeOf(now);
        boolean huge = h >= 55 * mm, big = h >= 32 * mm;
        float name = huge ? watch : label, sub = huge ? watchValue : big ? control : small;
        boolean two = h >= lineH(name) + lineH(sub) + px(16) + digitsH(watch);
        float head = lineH(name) + (two ? lineH(sub) : 0);
        float font = fit(t, w, h - head - px(8));
        if (font == 0) {
            font = fit(t, w, h);
            if (font == 0) font = watch;
            digitsBox(c, t, x0, y0 + (h - digitsH(font)) / 2, w, font, k.ink, Paint.Align.LEFT);
            return;
        }
        String day = weekday(now);
        wordsAt(c, width(day, name, bold) <= w ? day : fmt(now, "EEE"), x0, y0, w, name, k.accent, bold, Paint.Align.LEFT);
        if (two) wordsAt(c, dayMonth(now), x0, y0 + lineH(name), w, sub, k.soft, regular, Paint.Align.LEFT);
        digitsBox(c, t, x0, y0 + h - digitsH(font), w, font, k.ink, Paint.Align.LEFT);
    }

    /** The time centred in the room inside `edge`, with a line under it where there is room for both. */
    private void middle(Canvas c, Tones k, float edge, String t, String under, String shorter) {
        float iw = W - 2 * edge, ih = H - 2 * edge, df = H >= 40 * mm ? watchValue : control;
        float font = under == null ? 0 : fit(t, iw, ih - lineH(df) - px(4));
        boolean with = font > 0;
        if (font == 0) font = fit(t, iw, ih);
        if (font == 0) font = watch;
        float dh = digitsH(font), gap = px(6), total = dh + (with ? gap + lineH(df) : 0), y = (H - total) / 2;
        digitsBox(c, t, edge, y, iw, font, k.ink, Paint.Align.CENTER);
        if (with) wordsAt(c, width(under, df, regular) <= iw ? under : shorter, edge, y + dh + gap, iw, df, k.soft, regular, Paint.Align.CENTER);
    }

    // ---- Ring: the hour so far as a track along the room's outline, the time and the day in its middle.
    private void ring(Canvas c, Tones k, Calendar now) {
        float S = Math.min(W, H), tw = Math.max(px(4), S * 0.03f), in = Math.max(px(4), pad * 0.45f);
        float done = (now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f) / 60f;
        track(c, in, tw, done, k.accent, k.track);
        float[] o = rimOf(in + tw / 2);
        outlineAt(done, o[2], o[3], Math.max(tw, radius - in - tw / 2), p0);
        dot(c, o[0] + p0[0], o[1] + p0[1], tw * 0.9f, k.accent);
        dot(c, o[0] + p0[0], o[1] + p0[1], tw * 0.35f, k.ground);
        middle(c, k, Math.max(in + tw + px(6), pad), timeOf(now), dayLine(now), dayShort(now));
    }

    // ---- Fan: the hour so far as a soft field that sweeps from 12 to the minute hand, into the corners.
    private void fan(Canvas c, Tones k, Calendar now) {
        float S = Math.min(W, H), cx = W / 2, cy = H / 2, R = (float) Math.hypot(cx, cy) + 2;
        float[] o = rimOf(Math.max(px(5), pad * 0.55f));
        int minute = now.get(Calendar.MINUTE);
        if (minute > 0) {
            fill.setColor(0xFF000000 | mix(k.accent, k.ground, k.dark ? 70 : 48));
            oval.set(cx - R, cy - R, cx + R, cy + R);
            c.drawArc(oval, -90, minute * 6, true, fill);
        }
        for (int i = 0; i < 12; i++) {
            float a = i * PI / 6, e = ringEdge(a, o[2], o[3], o[4]), len = Math.max(px(5), S * 0.05f);
            float sx = (float) Math.sin(a), sy = (float) Math.cos(a);
            stroke(c, cx + sx * e, cy - sy * e, cx + sx * (e - len), cy - sy * (e - len), Math.max(2, S * 0.014f), i % 3 != 0 ? k.minor : k.tick, false);
        }
        float inner = Math.min(o[2], o[3]), ah = hourAngle(now), am = minuteAngle(now);
        hands(c, k, cx, cy, Math.min(inner * 0.7f, ringEdge(ah, o[2], o[3], o[4]) * 0.55f), ringEdge(am, o[2], o[3], o[4]) - px(4),
                Math.max(px(4), Math.round(S * 0.04f)), now);
    }

    /** Minutes of the day of "HH:MM", -1 when it is none. */
    private static int dayMinutes(String hhmm) {
        if (hhmm == null) return -1;
        int colon = hhmm.indexOf(':');
        if (hhmm.length() < 4 || colon < 0) return -1;
        try {
            return Integer.parseInt(hhmm.substring(0, colon).trim()) * 60 + Integer.parseInt(hhmm.substring(colon + 1, Math.min(hhmm.length(), colon + 3)));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static float dayAt(float minutes) {
        float u = (minutes / 60f - 12) / 24f;
        return u - (float) Math.floor(u);
    }

    // ---- Sun: the outline is the whole day, noon at the top; its light part is the day, a sun stands at the hour.
    private void sun(Canvas c, Tones k, Calendar now, String riseText, String setText) {
        float S = Math.min(W, H), tw = Math.max(px(5), S * 0.045f), in = Math.max(px(4), pad * 0.45f);
        float[] o = rimOf(in + tw / 2);
        float r = Math.max(tw, radius - in - tw / 2);
        int rise = dayMinutes(riseText), set = dayMinutes(setText);
        int light = mix(AMBER, k.ground, 120);
        float L = 4 * (o[2] - r) + 4 * (o[3] - r) + 2 * PI * r;
        int n = Math.max(90, (int) (L / Math.max(2, px(3))));
        float ur = rise >= 0 ? dayAt(rise) : 0, us = set >= 0 ? dayAt(set) : 0;
        outlineAt(0, o[2], o[3], r, p0);
        for (int i = 1; i <= n; i++) {
            float u = i / (float) n;
            outlineAt(u, o[2], o[3], r, p1);
            boolean lit = rise >= 0 && set >= 0 && (u >= ur || u <= us);
            stroke(c, o[0] + p0[0], o[1] + p0[1], o[0] + p1[0], o[1] + p1[1], lit ? tw : Math.max(2, tw * 0.45f), lit ? light : k.track, true);
            p0[0] = p1[0]; p0[1] = p1[1];
        }
        outlineAt(dayAt(now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)), o[2], o[3], r, p0);
        dot(c, o[0] + p0[0], o[1] + p0[1], tw * 1.05f, k.ground);
        dot(c, o[0] + p0[0], o[1] + p0[1], tw * 0.8f, AMBER);
        String under = set >= 0 ? "Sunset " + Style.clockText(setText) : null;
        middle(c, k, Math.max(in + tw + px(8), pad), timeOf(now), under, setText);
    }

    // ---- Dots: the time in a grid of dots over the whole room; the dots not lit stay faintly there.
    private static final String[] GLYPHS = {"01110100011000110001100011000101110", "00100011000010000100001000010001110",
            "01110100010000100010001000100011111", "11111000100010000010000011000101110", "00010001100101010010111110001000010",
            "11111100001111000001000011000101110", "00110010001000011110100011000101110", "11111000010001000100010000100001000",
            "01110100011000101110100011000101110", "01110100011000101111000010001001100"};

    private void dots(Canvas c, Tones k, Calendar now) {
        float w = W - 2 * pad, h = H - 2 * pad;
        int hour = now.get(Calendar.HOUR_OF_DAY);
        String hh = two(clock24 ? hour : (hour % 12 != 0 ? hour % 12 : 12)), mmText = minutesOf(now);
        float c1 = Math.min(w / 28f, h / 9f), c2 = Math.min(w / 13f, h / 17f);
        boolean stacked = c2 > c1 * 1.15f;
        float cell = stacked ? c2 : c1;
        int gc = Math.max(1, (int) (w / cell)), gr = Math.max(1, (int) (h / cell));
        float ox = pad + (w - gc * cell) / 2, oy = pad + (h - gr * cell) / 2, rad = cell * 0.36f;
        boolean[] lit = new boolean[gc * gr];
        int gw = stacked ? 11 : 25, gh = stacked ? 15 : 7, x0 = (gc - gw) / 2, y0 = (gr - gh) / 2;
        if (stacked) {
            put(lit, gc, gr, hh.charAt(0), x0, y0); put(lit, gc, gr, hh.charAt(1), x0 + 6, y0);
            put(lit, gc, gr, mmText.charAt(0), x0, y0 + 8); put(lit, gc, gr, mmText.charAt(1), x0 + 6, y0 + 8);
        } else {
            put(lit, gc, gr, hh.charAt(0), x0, y0); put(lit, gc, gr, hh.charAt(1), x0 + 6, y0); put(lit, gc, gr, ':', x0 + 12, y0);
            put(lit, gc, gr, mmText.charAt(0), x0 + 14, y0); put(lit, gc, gr, mmText.charAt(1), x0 + 20, y0);
        }
        int off = mix(k.ink, k.ground, k.dark ? 28 : 18);
        for (int y = 0; y < gr; y++)
            for (int x = 0; x < gc; x++) {
                boolean on = lit[y * gc + x];
                dot(c, ox + x * cell + cell / 2, oy + y * cell + cell / 2, on ? rad * 1.15f : rad * 0.55f, on ? k.ink : off);
            }
    }

    private static void put(boolean[] lit, int gc, int gr, char ch, int x0, int y0) {
        String g = ch >= '0' && ch <= '9' ? GLYPHS[ch - '0'] : null;
        int w = ch == ':' ? 1 : 5;
        for (int y = 0; y < 7; y++)
            for (int x = 0; x < w; x++) {
                boolean v = ch == ':' ? (y == 2 || y == 4) : (g != null && g.charAt(y * 5 + x) == '1');
                int gx = x0 + x, gy = y0 + y;
                if (v && gx >= 0 && gy >= 0 && gx < gc && gy < gr) lit[gy * gc + gx] = true;
            }
    }

    // ---- Words: a word clock, the time lit in words, the rest faint; the minutes past the five as dots in the corners.
    private static final String[] NL = {"HETKISAVIJF", "TIENATZVOOR", "OVERMEKWART", "HALFSPMOVER", "VOORTHGEENS",
            "TWEEPVCDRIE", "VIERVIJFZES", "ZEVENONEGEN", "ACHTTIENELF", "TWAALFBFUUR"};
    private static final String[] EN = {"ITLISASAMPM", "ACQUARTERDC", "TWENTYFIVEX", "HALFSTENFTO", "PASTERUNINE",
            "ONESIXTHREE", "FOURFIVETWO", "EIGHTELEVEN", "SEVENTWELVE", "TENSEOCLOCK"};
    private static final int[][] NL_HOURS = {{9, 0, 5}, {4, 7, 9}, {5, 0, 3}, {5, 7, 10}, {6, 0, 3}, {6, 4, 7}, {6, 8, 10}, {7, 0, 4},
            {8, 0, 3}, {7, 6, 10}, {8, 4, 7}, {8, 8, 10}};
    private static final int[][] EN_HOURS = {{8, 5, 10}, {5, 0, 2}, {6, 8, 10}, {5, 6, 10}, {6, 0, 3}, {6, 4, 7}, {5, 3, 5}, {8, 0, 4},
            {7, 0, 4}, {4, 7, 10}, {9, 0, 2}, {7, 5, 10}};
    private static final String[] NL_WORDS = {"twaalf", "een", "twee", "drie", "vier", "vijf", "zes", "zeven", "acht", "negen", "tien", "elf"};
    private static final String[] EN_WORDS = {"twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven"};
    private static final String[] NL_LEAD = {"", "vijf over", "tien over", "kwart over", "tien voor half", "vijf voor half", "half",
            "vijf over half", "tien over half", "kwart voor", "tien voor", "vijf voor"};
    private static final String[] EN_LEAD = {"", "five past", "ten past", "quarter past", "twenty past", "twenty-five past", "half past",
            "twenty-five to", "twenty to", "quarter to", "ten to", "five to"};
    private static final int[][][] NL_FIVES = {{{9, 8, 10}}, {{0, 7, 10}, {2, 0, 3}}, {{1, 0, 3}, {2, 0, 3}}, {{2, 6, 10}, {3, 7, 10}},
            {{1, 0, 3}, {1, 7, 10}, {3, 0, 3}}, {{0, 7, 10}, {1, 7, 10}, {3, 0, 3}}, {{3, 0, 3}}, {{0, 7, 10}, {3, 7, 10}, {3, 0, 3}},
            {{1, 0, 3}, {3, 7, 10}, {3, 0, 3}}, {{2, 6, 10}, {4, 0, 3}}, {{1, 0, 3}, {4, 0, 3}}, {{0, 7, 10}, {4, 0, 3}}};
    private static final int[][][] EN_FIVES = {{{9, 5, 10}}, {{2, 6, 9}}, {{3, 5, 7}}, {{1, 0, 0}, {1, 2, 8}}, {{2, 0, 5}},
            {{2, 0, 5}, {2, 6, 9}}, {{3, 0, 3}}, {{2, 0, 5}, {2, 6, 9}}, {{2, 0, 5}}, {{1, 0, 0}, {1, 2, 8}}, {{3, 5, 7}}, {{2, 6, 9}}};

    private void words(Canvas c, Tones k, Calendar now) {
        float w = W - 2 * pad, h = H - 2 * pad, x0 = pad, y0 = pad;
        boolean dutch = "nl".equals(Lang.locale().getLanguage());
        String[] grid = dutch ? NL : EN;
        int five = now.get(Calendar.MINUTE) / 5, hour = now.get(Calendar.HOUR_OF_DAY);
        java.util.List<int[]> on = new java.util.ArrayList<int[]>();
        String spoken;
        if (dutch) {
            on.add(new int[]{0, 0, 2}); on.add(new int[]{0, 4, 5});
            int next = (hour + (five >= 4 ? 1 : 0)) % 12;
            for (int[] l : NL_FIVES[five]) on.add(l);
            on.add(NL_HOURS[next]);
            spoken = NL_LEAD[five] + (five != 0 ? " " : "") + NL_WORDS[next] + (five != 0 ? "" : " uur");
        } else {
            on.add(new int[]{0, 0, 1}); on.add(new int[]{0, 3, 4});
            int next = (hour + (five >= 7 ? 1 : 0)) % 12;
            for (int[] l : EN_FIVES[five]) on.add(l);
            if (five != 0) on.add(five <= 6 ? new int[]{4, 0, 3} : new int[]{3, 9, 10});
            on.add(EN_HOURS[next]);
            spoken = EN_LEAD[five] + (five != 0 ? " " : "") + EN_WORDS[next] + (five != 0 ? "" : " o'clock");
        }
        float dr = Math.max(px(2), Math.min(w, h) * 0.012f), margin = dr * 5;
        float cell = Math.min((w - 2 * margin) / 11, (h - 2 * margin) / 10);
        // The letters as large as the cell takes them, up to the value step (the firmware's largest letter step for it).
        float lf = Math.min(watchValue, Math.min(cell * 0.8f / 0.71f, cell * 0.92f / Math.max(0.01f, width("W", 1, medium))));
        if (lf < small * 0.75f) lf = 0;
        int off = mix(k.ink, k.ground, k.dark ? 45 : 32);
        if (lf == 0) {
            // Too small for the grid: the words alone, as large as the room takes them, on two lines.
            int cut = spoken.lastIndexOf(' ');
            String a = cut < 0 ? spoken : spoken.substring(0, cut), b = cut < 0 ? "" : spoken.substring(cut + 1);
            float pf = label;
            for (float s : new float[]{watch, watchValue, control, label}) if (width(a, s, medium) <= w && 2 * lineH(s) <= h) { pf = s; break; }
            float y = y0 + (h - 2 * lineH(pf)) / 2;
            wordsAt(c, a, x0, y, w, pf, k.soft, medium, Paint.Align.LEFT);
            wordsAt(c, b, x0, y + lineH(pf), w, pf, k.ink, medium, Paint.Align.LEFT);
            return;
        }
        float gx = x0 + (w - 11 * cell) / 2, gy = y0 + (h - 10 * cell) / 2;
        for (int r = 0; r < 10; r++)
            for (int i = 0; i < 11; i++) {
                boolean lit = false;
                for (int[] l : on) lit = lit || (l[0] == r && i >= l[1] && i <= l[2]);
                wordsAt(c, String.valueOf(grid[r].charAt(i)), gx + i * cell, gy + r * cell + (cell - lineH(lf)) / 2, cell, lf, lit ? k.ink : off,
                        medium, Paint.Align.CENTER);
            }
        float in = dr * 2.5f;
        float[][] pts = {{x0 + in, y0 + in}, {x0 + w - in, y0 + in}, {x0 + w - in, y0 + h - in}, {x0 + in, y0 + h - in}};
        for (int i = 0; i < 4; i++) dot(c, pts[i][0], pts[i][1], dr, i < now.get(Calendar.MINUTE) % 5 ? k.accent : off);
    }

    // ---- LCD: grey-green seven-segment digits and the faint segments they leave unlit, and the day above them.
    private static final int[] SEGMENTS = {0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f};

    private void seven(Canvas c, char ch, float x, float y, float w, float h, float t) {
        int m = ch >= '0' && ch <= '9' ? SEGMENTS[ch - '0'] : 0;
        float g = t * 0.25f, hh = h / 2;
        float[][] sg = {{x + t / 2 + g, y + t / 2, x + w - t / 2 - g, y + t / 2}, {x + w - t / 2, y + t / 2 + g, x + w - t / 2, y + hh - g},
                {x + w - t / 2, y + hh + g, x + w - t / 2, y + h - t / 2 - g}, {x + t / 2 + g, y + h - t / 2, x + w - t / 2 - g, y + h - t / 2},
                {x + t / 2, y + hh + g, x + t / 2, y + h - t / 2 - g}, {x + t / 2, y + t / 2 + g, x + t / 2, y + hh - g},
                {x + t / 2 + g, y + hh, x + w - t / 2 - g, y + hh}};
        for (int i = 0; i < 7; i++) stroke(c, sg[i][0], sg[i][1], sg[i][2], sg[i][3], t, ((m >> i) & 1) != 0 ? LCD_INK : LCD_GHOST, false);
    }

    private void lcd(Canvas c, Calendar now) {
        box(c, 0, 0, W, H, LCD_GROUND, radius);
        String t = timeOf(now), digits = (t.length() == 4 ? " " : "") + t;
        float p = Math.max(pad, Math.min(W, H) * 0.08f);
        boolean top = H >= 16 * mm;
        float head = top ? lineH(label) + px(4) : 0;
        float u = (W - 2 * p) / (4 * 1.18f + 0.5f);
        float dh = Math.min(u * 1.75f, H - 2 * p - head), dw = dh / 1.75f, th = Math.max(2, dw * 0.16f);
        float x = (W - (4 * 1.18f * dw + 0.5f * dw)) / 2, y = p + head + (H - 2 * p - head - dh) / 2;
        for (int i = 0; i < digits.length(); i++) {
            char ch = digits.charAt(i);
            if (ch == ':') {
                dot(c, x + dw * 0.2f, y + dh * 0.3f, th * 0.55f, LCD_INK);
                dot(c, x + dw * 0.2f, y + dh * 0.7f, th * 0.55f, LCD_INK);
                x += dw * 0.5f;
                continue;
            }
            seven(c, ch, x, y, dw, dh, th);
            x += dw * 1.18f;
        }
        if (top) {
            String day = fmt(now, "EEE"), date = two(now.get(Calendar.DAY_OF_MONTH)) + "-" + two(now.get(Calendar.MONTH) + 1);
            wordsAt(c, day, p, p * 0.7f, W, label, LCD_INK, bold, Paint.Align.LEFT);
            wordsAt(c, date, 0, p * 0.7f, W - p, label, LCD_INK, bold, Paint.Align.RIGHT);
        }
    }

    // ---- Wandering hour: the hour itself travels along a scale of the minutes; where it stands is the minute.
    private void wander(Canvas c, Tones k, Calendar now) {
        boolean tall = H > W * 0.9f;
        float p = Math.max(pad + px(4), Math.min(W, H) * 0.08f);
        String h = hoursOf(now);
        int minute = now.get(Calendar.MINUTE);
        float frac = minute / 60f, sf = label;
        float scaleY = H - p - lineH(sf) - px(6), above = scaleY - px(14) - pad;
        float nf = fit("23", W * 0.35f, tall ? H * 0.3f : Math.min(H * 0.5f, above));
        if (nf == 0) nf = watch;
        if (!tall) {
            float y = scaleY, x0 = p, x1 = W - p;
            stroke(c, x0, y, x1, y, Math.max(2, px(2)), k.tick, true);
            for (int m = 0; m <= 60; m += 5) {
                float x = x0 + (x1 - x0) * m / 60f;
                stroke(c, x, y, x, y - (m % 15 == 0 ? px(10) : px(5)), Math.max(1, px(2)), k.tick, false);
                if (m % 15 == 0) wordsAt(c, String.valueOf(m), x - 50 * unit, y + px(6), 100 * unit, sf, k.soft, regular, Paint.Align.CENTER);
            }
            float x = x0 + (x1 - x0) * frac;
            stroke(c, x0, y, x, y, Math.max(3, px(4)), k.accent, true);
            tri(c, x, y - px(4), x - px(6), y - px(12), x + px(6), y - px(12), k.accent);
            // The hour travels with the minute but keeps the card's padding at either end of the scale.
            float w = width(h, nf, regular), hx = Math.max(pad, Math.min(W - pad - w, x - w / 2));
            digitsBox(c, h, hx, y - px(14) - digitsH(nf), w, nf, k.ink, Paint.Align.LEFT);
            return;
        }
        // Standing: an arc of 120 degrees, the hour riding it, the minutes under it.
        float cx = W / 2, cy = H * 0.72f, R = Math.min(W / 2 - p, H * 0.6f);
        for (int i = 0; i <= 60; i++) {
            float a = (-60 + i * 2) * PI / 180, dx = (float) Math.sin(a), dy = (float) -Math.cos(a), in = i % 15 == 0 ? 0.9f : 0.95f;
            stroke(c, cx + dx * R, cy + dy * R, cx + dx * R * in, cy + dy * R * in, i % 15 == 0 ? Math.max(2, px(2)) : 1, i <= minute ? k.accent : k.tick, false);
        }
        float a = (-60 + frac * 120) * PI / 180;
        digitsMid(c, h, cx + (float) Math.sin(a) * R * 0.62f, cy - (float) Math.cos(a) * R * 0.62f, nf, k.ink);
        wordsAt(c, ":" + minutesOf(now), 0, cy + px(4), W, watchValue, k.soft, regular, Paint.Align.CENTER);
    }

    // ---- One dot: an empty room, one gold dot at 12, two slim hands.
    private void onedot(Canvas c, Tones k, Calendar now) {
        float cx = W / 2, cy = H / 2, R = Math.min(W, H) / 2 - pad;
        dot(c, cx, cy - R * 0.82f, R * 0.11f, GOLD);
        stroke(c, cx, cy, cx + (float) Math.sin(hourAngle(now)) * R * 0.5f, cy - (float) Math.cos(hourAngle(now)) * R * 0.5f, Math.max(2, R * 0.035f), k.ink, true);
        stroke(c, cx, cy, cx + (float) Math.sin(minuteAngle(now)) * R * 0.8f, cy - (float) Math.cos(minuteAngle(now)) * R * 0.8f, Math.max(2, R * 0.025f), k.ink, true);
        dot(c, cx, cy, Math.max(2, R * 0.04f), k.ink);
    }

    // ---- Pride: the Progress Pride flag over the whole room, its six stripes and its chevron, with white hands.
    private void pride(Canvas c, Calendar now) {
        float S = Math.min(W, H), cx = W / 2, cy = H / 2;
        for (int i = 0; i < 6; i++) {
            float y0 = Math.round(H * i / 6f), y1 = Math.round(H * (i + 1) / 6f);
            box(c, 0, y0, W, y1 - y0 + (i < 5 ? 1 : 0), STRIPES[i], 0);
        }
        for (float[] w : WEDGES) tri(c, 0, H * w[1], H * w[2], cy, 0, H * (1 - w[1]), (int) w[0]);
        float r = S / 2 - pad, off = Math.max(1, S * 0.008f), blade = Math.max(px(4), Math.round(S * 0.045f)), stem = Math.max(2, blade / 3);
        float ah = hourAngle(now), am = minuteAngle(now);
        line.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < 2; i++) {
                float a = i == 0 ? ah : am, len = r * (i == 0 ? 0.52f : 0.84f), w = i == 0 ? blade : blade * 3 / 4;
                float dx = (float) Math.sin(a), dy = (float) -Math.cos(a), from = Math.max(px(5), len * 0.18f);
                if (pass == 0) {
                    line.setStrokeWidth(w + 2);
                    line.setColor(0x4D000000);
                    c.drawLine(cx + dx * from + off, cy + dy * from + off * 1.5f, cx + dx * len + off, cy + dy * len + off * 1.5f, line);
                } else {
                    stroke(c, cx, cy, cx + dx * from, cy + dy * from, stem, WHITE, true);
                    stroke(c, cx + dx * from, cy + dy * from, cx + dx * len, cy + dy * len, w, WHITE, true);
                }
            }
        dot(c, cx, cy, blade * 0.7f, WHITE);
        dot(c, cx, cy, Math.max(1, blade * 0.22f), BLACK);
    }
}
