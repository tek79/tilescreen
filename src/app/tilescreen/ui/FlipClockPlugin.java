package app.tilescreen.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;

import java.util.Calendar;
import java.util.Map;

import app.tilescreen.App;
import app.tilescreen.core.Json;

/**
 * Flip clock (tessera-plugins/plugins/flip_clock 0.2.0): a face of the screensaver's clock. The hours and the minutes on
 * flip cards in the screen's clock digits, the date with the outside temperature under them. Options:
 * <ul>
 * <li>size: small (a climate card's digits), large (the default) or page (the bedside clock's); the largest that fit are
 * taken from there down;</li>
 * <li>style: classic (one block with a hinge), split (two halves with a seam that turn in two steps at each new minute)
 * or bare (digits only, a colon of two dots between them);</li>
 * <li>seconds, and seconds_card: the seconds on a third card instead of the blinking dot;</li>
 * <li>under: both (the date and the temperature), date, or none;</li>
 * <li>night (on): while the night levels hold, only soft digits on cards near black, no dot and no line under them.</li>
 * </ul>
 * White on black, moved a millimetre along a slow circle every minute as the screen moves every clock face.
 */
final class FlipClockPlugin extends PluginKit.Plugin {
    FlipClockPlugin() { super("flip_clock", "0.2.0"); }

    @Override
    String[] savers() { return new String[]{"flip"}; }

    private static final int CARD = 0xFF22252B, RAISED = 0xFF2C3038, INK = 0xFFFFFFFF, INK_SOFT = 0xFFD6DAE0, MUTED = 0xFF8A9099,
            NIGHT_CARD = 0xFF101114, BEDSIDE = 0xFF6E737B;

    /** A split card's turn: the digits each card showed before, and when it last changed. */
    private final String[] shown = {"", ""}, before = {"", ""};
    private final long[] turned = new long[2];

    private static String option(Map<String, Object> o, String key, String fallback) {
        Object v = o == null ? null : o.get(key);
        return v instanceof String ? (String) v : fallback;
    }

    private static boolean flag(Map<String, Object> o, String key, boolean fallback) {
        Object v = o == null ? null : o.get(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    @Override
    boolean drawSaver(String saver, Map<String, Object> options, Map<String, Object> contract, Canvas c, int w, int h,
                      float mm, PluginKit.Paints p) {
        if (!saver.equals("flip")) return false;
        String size = option(options, "size", "large"), style = option(options, "style", "classic"), under = option(options, "under", "both");
        boolean bare = style.equals("bare"), split = style.equals("split");
        boolean night = flag(options, "night", true) && App.get().screen().screenSettings.nightNow();
        boolean seconds = flag(options, "seconds", true), secondsCard = seconds && flag(options, "seconds_card", false);
        boolean dotBlinks = seconds && !secondsCard && !night;
        boolean showDate = !night && !under.equals("none"), showDegrees = showDate && !under.equals("date");
        int count = secondsCard ? 3 : 2;
        String degrees = !showDegrees || contract == null || Json.str(contract, "temperature") == null ? "" : Json.str(contract, "temperature");

        Calendar now = Calendar.getInstance();
        boolean h24 = App.get().screen().tessera.layout().clock24;
        int hour = now.get(Calendar.HOUR_OF_DAY), minute = now.get(Calendar.MINUTE);
        String[] digits = {h24 ? String.format(java.util.Locale.ROOT, "%02d", hour) : String.valueOf(hour % 12 == 0 ? 12 : hour % 12),
                String.format(java.util.Locale.ROOT, "%02d", minute), String.format(java.util.Locale.ROOT, "%02d", now.get(Calendar.SECOND))};
        String suffix = h24 ? "" : hour < 12 ? "AM" : "PM";

        // The digits of the size chosen, or a step smaller until the cards, an AM or PM and the line under them fit.
        float[] steps = {0.62f, 0.42f, 0.24f, 0.13f};
        int first = size.equals("page") ? 0 : size.equals("small") ? 2 : 1;
        float margin = 2 * mm, digitsSize = 0, pad = 0, gap = 0, cardW = 0, cardH = 0, row = 0;
        Paint.FontMetrics fm = null;
        p.text.setTypeface(p.medium);
        for (int i = first; i < steps.length; i++) {
            digitsSize = h * steps[i];
            p.text.setTextSize(digitsSize);
            fm = p.text.getFontMetrics();
            float line = fm.descent - fm.ascent;
            pad = bare ? 0 : Math.max(2 * mm, line / 12);
            cardW = p.text.measureText("88") + 2 * pad;
            cardH = line + 2 * pad * 0.4f;
            gap = Math.max(3 * mm, line / 14);
            row = showDate ? Math.max(4.5f * mm, digitsSize * 0.16f) * 1.3f : 0;
            p.text.setTextSize(Math.max(4.5f * mm, digitsSize * 0.16f) * 0.75f);
            float suffixW = h24 ? 0 : p.text.measureText("PM") + 1.5f * mm;
            p.text.setTextSize(digitsSize);
            if (count * cardW + (count - 1) * gap + 2 * suffixW <= w - 2 * margin && cardH + (row > 0 ? gap + row : 0) <= h - 2 * margin) break;
        }
        float total = count * cardW + (count - 1) * gap;
        float top = (h - cardH - (row > 0 ? gap + row : 0)) / 2, left = (w - total) / 2;
        // Shift the screensaver (the tablet's switch): a millimetre along a slow circle every minute (saver_view::drift).
        if (App.get().screen().screenSettings.saverShift()) {
            double a = (hour * 60 + minute) * 2 * Math.PI / 16;
            top += (float) Math.sin(a) * mm;
            left += (float) Math.cos(a) * mm;
        }
        long t = SystemClock.uptimeMillis();
        int ink = night ? BEDSIDE : INK;
        for (int i = 0; i < count; i++) {
            float x = left + i * (cardW + gap);
            int colour = i == 2 && !night ? INK_SOFT : ink;
            if (i < 2 && !digits[i].equals(shown[i])) {
                before[i] = shown[i];
                shown[i] = digits[i];
                turned[i] = t;
            }
            // A split card turns its upper half at the new minute and its lower half a second later.
            String lower = split && i < 2 && t - turned[i] < 1000 && !before[i].isEmpty() ? before[i] : digits[i];
            card(c, p, x, top, cardW, cardH, digits[i], lower, digitsSize, fm, pad, mm, bare ? 0 : split ? 2 : 1, night, colour);
        }
        // Between the cards: one dot that blinks with the seconds, or for bare digits a colon of two dots.
        float dot = Math.min(Math.max(2 * mm, cardH / (bare ? 11 : 16)), gap - 6);
        boolean on = now.get(Calendar.SECOND) % 2 == 0;
        for (int pair = 0; pair < count - 1; pair++) {
            float x = left + (pair + 1) * cardW + pair * gap + gap / 2;
            if (bare) {
                if (dotBlinks && !on) continue;
                p.fill.setColor(night ? BEDSIDE : MUTED);
                c.drawCircle(x, top + cardH * 0.36f, dot / 2, p.fill);
                c.drawCircle(x, top + cardH * 0.64f, dot / 2, p.fill);
            } else if (dotBlinks && pair == 0 && on) {
                p.fill.setColor(INK_SOFT);
                c.drawCircle(x, top + cardH / 2, dot / 2, p.fill);
            }
        }
        float title = Math.max(4.5f * mm, digitsSize * 0.16f);
        if (!suffix.isEmpty()) {
            p.text.setTypeface(p.regular);
            p.text.setTextSize(title * 0.75f);
            p.text.setColor(night ? BEDSIDE : MUTED);
            c.drawText(suffix, left + total + 1.5f * mm, top + cardH - mm, p.text);
        }
        if (!showDate) return true;
        // The date, and the temperature beside it.
        String date = new java.text.SimpleDateFormat("EEEE d MMMM", Lang.locale()).format(now.getTime());
        p.text.setTypeface(p.regular);
        p.text.setTextSize(title);
        float dw = p.text.measureText(date), tw = degrees.isEmpty() ? 0 : p.text.measureText(degrees);
        float between = tw > 0 ? 3 * mm : 0, x = (w - dw - between - tw) / 2 + (left - (w - total) / 2), y = top + cardH + gap + title;
        p.text.setColor(INK_SOFT);
        c.drawText(date, x, y, p.text);
        if (tw > 0) {
            p.text.setColor(MUTED);
            c.drawText(degrees, x + dw + between, y, p.text);
        }
        return true;
    }

    /**
     * A card: `kind` 0 bare digits, 1 a raised block with the black hinge where it folds, 2 split (the upper half a shade
     * lighter showing `upper`, the lower half `lower`, a seam of the black glass between them).
     */
    private static void card(Canvas c, PluginKit.Paints p, float x, float y, float w, float h, String upper, String lower,
                             float size, Paint.FontMetrics fm, float pad, float mm, int kind, boolean night, int ink) {
        float seam = Math.max(2, mm * 0.4f), baseline = y + h / 2 - (fm.ascent + fm.descent) / 2;
        p.text.setTypeface(p.medium);
        p.text.setTextSize(size);
        p.text.setColor(ink);
        p.text.setTextAlign(Paint.Align.CENTER);
        if (kind == 0) {
            c.drawText(upper, x + w / 2, baseline, p.text);
        } else if (kind == 1) {
            p.fill.setColor(night ? NIGHT_CARD : CARD);
            c.drawRoundRect(new RectF(x, y, x + w, y + h), 2 * mm, 2 * mm, p.fill);
            c.drawText(upper, x + w / 2, baseline, p.text);
            p.fill.setColor(0xFF000000);
            c.drawRect(x, y + h / 2 - seam / 2, x + w, y + h / 2 + seam / 2, p.fill);
        } else {
            float half = (h - seam) / 2;
            c.save();
            c.clipRect(x, y, x + w, y + half);
            p.fill.setColor(night ? NIGHT_CARD : RAISED);
            c.drawRoundRect(new RectF(x, y, x + w, y + h), 2 * mm, 2 * mm, p.fill);
            c.drawText(upper, x + w / 2, baseline, p.text);
            c.restore();
            c.save();
            c.clipRect(x, y + half + seam, x + w, y + h);
            p.fill.setColor(night ? NIGHT_CARD : CARD);
            c.drawRoundRect(new RectF(x, y, x + w, y + h), 2 * mm, 2 * mm, p.fill);
            c.drawText(lower, x + w / 2, baseline, p.text);
            c.restore();
        }
        p.text.setTextAlign(Paint.Align.LEFT);
    }
}
