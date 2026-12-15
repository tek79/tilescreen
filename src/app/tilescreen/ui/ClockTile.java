package app.tilescreen.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The clock card's flip display, after runtime_tiles.h (render_flip): hours and minutes on two blocks. The other faces
 * are the clock library's (ClockLibrary, Tessera 0.4.117, clock_library).
 */
final class ClockTile {
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    ClockTile() {
        fill.setStyle(Paint.Style.FILL);
    }

    /** What the card is: its content box, its colours and its shape on the grid. */
    static final class Card {
        RectF box;
        int ink, muted, accent, card, block;
        float fs;
        boolean clock24, wide, full, awake;
        int rows;
    }

    void draw(Canvas c, String display, Card k) {
        Calendar now = Calendar.getInstance();
        // Every other face is the clock library's (ClockLibrary, Tessera 0.4.117); the flip clock stays.
        flip(c, k, now);
        text.setTextAlign(Paint.Align.LEFT);
    }

    // ---- words
    private String time(Calendar now, boolean clock24) {
        return new SimpleDateFormat(clock24 ? "HH:mm" : "h:mm", Lang.locale()).format(now.getTime());
    }

    private String ampm(Calendar now, boolean clock24) {
        return clock24 ? "" : new SimpleDateFormat("a", Lang.locale()).format(now.getTime());
    }

    private static String weekday(Calendar now) { return new SimpleDateFormat("EEEE", Lang.locale()).format(now.getTime()); }

    private static String month(Calendar now) { return new SimpleDateFormat("MMM", Lang.locale()).format(now.getTime()); }

    private static String dayMonth(Calendar now) { return now.get(Calendar.DAY_OF_MONTH) + " " + month(now); }

    // ---- sizes: digits stand about 0.71 of the text size, a line about 1.17
    private static float digits(float size) { return size * 0.71f; }

    private float width(String s, float size, Typeface face) {
        text.setTypeface(face);
        text.setTextSize(size);
        return text.measureText(s);
    }

    /** The largest size whose digits are at most h tall and whose `s` is at most w wide. */
    private float fit(String s, float w, float h, Typeface face) {
        float size = Math.max(1, h / 0.71f);
        float tw = width(s, size, face);
        if (tw > w) size *= w / tw;
        return size;
    }

    /** Text whose digits' top stands at y. */
    private void put(Canvas c, String s, float x, float digitsTop, float size, int color, Typeface face, Paint.Align align) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setTextAlign(align);
        text.setColor(color);
        c.drawText(s, x, digitsTop + digits(size), text);
    }

    private float px(Card k, float n) { return n * k.fs / 16f; }

    // ---- "flip": hours and minutes on two blocks with a seam across each.
    private void flip(Canvas c, Card k, Calendar now) {
        RectF b = k.box;
        float W = b.width(), H = b.height();
        boolean large = k.fs >= 14;
        int hour = now.get(Calendar.HOUR_OF_DAY);
        String hh = k.clock24 ? String.format(Locale.US, "%02d", hour) : Integer.toString(hour % 12 == 0 ? 12 : hour % 12);
        String mm = String.format(Locale.US, "%02d", now.get(Calendar.MINUTE));
        String ap = ampm(now, k.clock24);
        float small = k.fs, sh = digits(small), aw = ap.isEmpty() ? 0 : width(ap, small, regular);
        String weekday = weekday(now), date = dayMonth(now);
        if (k.full || (k.wide && k.rows >= 2)) {
            // The two blocks share the width; one line under them: the day at the left, AM or PM at the right.
            float lineGap = px(k, large ? 12 : 6), gb = Math.max(px(k, 6), W / 36), bw = (W - gb) / 2, air = Math.max(px(k, 6), H / 20);
            float bh = Math.min(H - 2 * air - lineGap - sh, bw * 0.92f);
            if (bh < 10) return;
            float size = fit("88", bw * 0.88f, bh * 0.72f, regular);
            float by = b.top + (H - (bh + lineGap + sh)) / 2;
            for (int i = 0; i < 2; i++) block(c, k, b.left + i * (bw + gb), by, bw, bh, i == 0 ? hh : mm, size, Math.max(px(k, 4), bh / 12), Math.max(1, bh / 60));
            put(c, weekday + " " + date, b.left, by + bh + lineGap, small, k.muted, regular, Paint.Align.LEFT);
            if (!ap.isEmpty()) put(c, ap, b.right, by + bh + lineGap, small, k.muted, regular, Paint.Align.RIGHT);
            return;
        }
        // Side by side or stacked, whichever gives the bigger blocks; a page never stacks.
        float[] row = blocks(k, false, W, H, aw), column = k.full ? null : blocks(k, true, W, H, aw);
        boolean stacked = column != null && (row == null || column[1] > row[1] * 1.1f);
        float[] ch = stacked ? column : row;
        if (ch == null) return;
        float size = ch[0], bh = ch[1], bw = ch[2], gb = ch[3];
        float radius = Math.max(px(k, 4), bh / 9), seam = Math.max(1, bh / 45), gap = px(k, large ? 16 : 8);
        float groupW = (stacked ? bw : 2 * bw + gb) + (aw > 0 ? px(k, 6) + aw : 0), groupH = stacked ? 2 * bh + gb : bh;
        float bold = k.fs * 1.05f, colW = Math.max(width(weekday, bold, medium), width(date, small, regular));
        float colH = digits(bold) + px(k, large ? 9 : 5) + sh;
        boolean side = !stacked && !k.full && groupW + gap + colW <= W && colH <= H;
        String underLine = stacked ? date : weekday + " " + date;
        boolean under = !side && (stacked || k.full) && groupH + gap + sh <= H && width(underLine, small, regular) <= W;
        float bx, by;
        if (side) {
            float spare = Math.max(0, W - (groupW + gap + colW)) / 2;
            bx = b.left + Math.min(spare, gap);
            by = b.top + (H - bh) / 2;
            float tx = bx + groupW + gap + Math.min(spare, gap), ty = b.top + (H - colH) / 2;
            put(c, weekday, tx, ty, bold, k.ink, medium, Paint.Align.LEFT);
            put(c, date, tx, ty + digits(bold) + px(k, large ? 9 : 5), small, k.muted, regular, Paint.Align.LEFT);
        } else {
            float total = groupH + (under ? gap + sh : 0);
            bx = b.left + (W - groupW) / 2;
            by = b.top + (H - total) / 2;
            if (under) put(c, underLine, b.centerX(), by + groupH + gap, small, k.muted, regular, Paint.Align.CENTER);
        }
        for (int i = 0; i < 2; i++) {
            float x = stacked ? bx : bx + i * (bw + gb), y = stacked ? by + i * (bh + gb) : by;
            block(c, k, x, y, bw, bh, i == 0 ? hh : mm, size, radius, seam);
        }
        if (!ap.isEmpty()) {
            float ax = stacked ? bx + bw + px(k, 6) : bx + 2 * bw + gb + px(k, 6);
            put(c, ap, ax, by + (bh - digits(size)) / 2 + digits(size) - sh, small, k.muted, regular, Paint.Align.LEFT);
        }
    }

    /** {size, block height, block width, gap} for blocks side by side or stacked, or null when none fit. */
    private float[] blocks(Card k, boolean stack, float W, float H, float aw) {
        float wantH = stack ? H : k.full ? H * 0.55f : H;
        float h = wantH;
        float g = Math.max(px(k, 3), h / 12);
        if (stack) h = Math.min(h, (H - g) / 2);
        // A block a little wider than tall, its digits at most 72 % of it.
        for (int step = 0; step < 40; step++) {
            float size = h * 0.72f / 0.71f;
            float bw = Math.max(width("88", size, regular) + digits(size) * 0.6f, h * 1.08f);
            float need = (stack ? bw : 2 * bw + g) + (aw > 0 ? px(k, 6) + aw : 0);
            if (need <= W) return new float[]{size, h, bw, g};
            h *= 0.93f;
            g = Math.max(px(k, 3), h / 12);
            if (h < k.fs) return null;
        }
        return null;
    }

    private void block(Canvas c, Card k, float x, float y, float w, float h, String digitsText, float size, float radius, float seam) {
        fill.setColor(k.block);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, fill);
        put(c, digitsText, x + w / 2, y + (h - digits(size)) / 2, size, k.ink, regular, Paint.Align.CENTER);
        fill.setColor(k.card);
        c.drawRect(x, y + h / 2 - seam / 2, x + w, y + h / 2 + seam / 2, fill);
    }
}
