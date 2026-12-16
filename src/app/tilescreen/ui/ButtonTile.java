package app.tilescreen.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.util.Map;

import app.tilescreen.core.Json;

/**
 * The button tile (screen.button, Tessera 0.4.117, docs/BUTTON.md): a key that looks pressable, a face in its own colour
 * on a deeper foot of the same colour, which sinks under a finger. Its icon, name and second line stand on the face, in
 * the middle or to the left or the right. Its colours are theme_lit.h's cap(); its layout button_view.cpp's.
 *
 * What a press does comes as words (button_press.h): "e" tells Tessera (the event esphome.screen_button, which runs the
 * Home Assistant action it keeps for the tile), "p3" goes to page 3, "back", "home", "standby" and "settings" are the
 * screen's own, joined by "+".
 */
final class ButtonTile {
    /** A press as button_press::parse reads it: tell Tessera, a page (from 1, 0 for none), the screen's own. */
    static final class Press {
        boolean event;
        int page;
        String local = "";

        boolean any() { return event || page > 0 || !local.isEmpty(); }

        static Press parse(String words, int pages) {
            Press p = new Press();
            if (words == null) return p;
            for (String part : words.split("\\+")) {
                if (part.equals("e")) p.event = true;
                else if (part.matches("p[1-9][0-9]?")) {
                    int n = Integer.parseInt(part.substring(1));
                    if (n <= pages) p.page = n;
                } else if (part.equals("back") || part.equals("home") || part.equals("standby") || part.equals("settings")) p.local = part;
            }
            return p;
        }
    }

    /** A button's options as the tile carries them (bt, bh, ask, kc, bold, al, bi, bk). */
    static final class Spec {
        Press tap, hold;
        boolean ask, bold;
        /** The colour, -1 for the neutral key. */
        int color = -1;
        /** 0 middle, 1 left, 2 right. */
        int align;
        String image = "", key = "";
        /** The name's Text size (ts, Tessera 0.4.119): 0 automatic, 1 S, 2 M, 3 L, 4 XL. */
        int size;

        static Spec of(Map<String, Object> o, int pages) {
            Spec s = new Spec();
            s.tap = Press.parse(Json.str(o, "bt"), pages);
            s.hold = Press.parse(Json.str(o, "bh"), pages);
            s.ask = Boolean.TRUE.equals(o.get("ask"));
            Double kc = Json.dbl(o, "kc");
            s.color = kc == null ? -1 : (kc.intValue() & 0xFFFFFF);
            s.bold = Boolean.TRUE.equals(o.get("bold"));
            String al = Json.str(o, "al");
            s.align = "left".equals(al) ? 1 : "right".equals(al) ? 2 : 0;
            String bi = Json.str(o, "bi");
            s.image = bi == null ? "" : bi;
            String bk = Json.str(o, "bk");
            s.key = bk == null ? "" : bk;
            String ts = Json.str(o, "ts");
            s.size = "s".equals(ts) ? 1 : "m".equals(ts) ? 2 : "l".equals(ts) ? 3 : "xl".equals(ts) ? 4 : 0;
            return s;
        }

        /** Whether the key is a strong one (pure white or black, or a colour set bold): it stands higher on its foot. */
        boolean strong() { return color == 0xFFFFFF || color == 0 || (bold && color >= 0); }
    }

    /** How deep a key's edge is (foot_of, 0.4.119): half a millimetre of its own colour, for every key. */
    static float foot(boolean strong, float mm, float px) { return Math.max(2 * px, mm / 2); }

    static int mix(int a, int b, int weight) {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int v = (((a >> shift) & 255) * weight + ((b >> shift) & 255) * (255 - weight)) / 255;
            out |= v << shift;
        }
        return out;
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double luminance(int rgb) {
        return 0.2126 * channel((rgb >> 16) & 255) + 0.7152 * channel((rgb >> 8) & 255) + 0.0722 * channel(rgb & 255);
    }

    /** WCAG's contrast of two colours. */
    static float contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (float) ((Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05));
    }

    private static int lightness(int rgb) { return (((rgb >> 16) & 255) * 299 + ((rgb >> 8) & 255) * 587 + (rgb & 255) * 114) / 1000; }

    private static int tint(int rgb, int amount, boolean dark, int card) {
        if (!dark) return mix(rgb, 0xFFFFFF, amount);
        return mix(rgb, card, Math.min(255, amount + amount / 3 + 8));
    }

    private static int foreground(int rgb, boolean dark) {
        if (!dark) return rgb;
        int l = lightness(rgb);
        return l >= 110 ? rgb : mix(rgb, 0xFFFFFF, 255 - (110 - l) * 3 / 2);
    }

    private static int icon(int rgb, boolean dark) { return dark ? mix(foreground(rgb, true), 0xFFFFFF, 230) : mix(rgb, 0x333333, 205); }

    /** What a key is painted in (theme::Cap), RGB without alpha. */
    static final class Cap {
        int face, top, foot, ink, soft, icon, line, rim, shadow;
    }

    /** cap(): the key's face, foot and words for its colour (-1 neutral), pushed down or not, bold or not. */
    static Cap cap(int color, boolean down, boolean bold, boolean dark) {
        Cap c = new Cap();
        boolean neutral = color < 0, white = color == 0xFFFFFF, black = color == 0;
        int rgb = neutral ? 0 : color, card = Style.CARD & 0xFFFFFF, inkC = Style.TEXT & 0xFFFFFF, muted = Style.DIM & 0xFFFFFF;
        int face = dark ? Style.RAISED & 0xFFFFFF : 0xFFFFFF;  // the stepper's key: white by day, graphite at night
        if (neutral) {
            c.ink = inkC; c.soft = muted; c.icon = Style.BLUE & 0xFFFFFF;
            if (!dark) c.icon = mix(c.icon, 0x000000, 150);
        } else if (white || black) {
            face = rgb;
            c.ink = c.soft = c.icon = white ? 0x1C1C1C : 0xFFFFFF;
        } else if (!bold) {
            // The pastel as strong as the words on it still read at 4.5:1.
            c.ink = inkC; c.soft = muted; c.icon = icon(rgb, dark);
            int amount = dark ? 70 : 56;
            face = tint(rgb, amount, dark, card);
            while (amount > 16 && contrast(c.ink, face) < 4.5f) face = tint(rgb, amount -= 8, dark, card);
            for (int step = 0; step < 6 && contrast(c.icon, face) < 3.0f; ++step) c.icon = mix(dark ? 0xFFFFFF : 0x000000, c.icon, 40);
        } else {
            int deeper = rgb;
            for (int step = 0; step < 2 && contrast(0xFFFFFF, deeper) < 3.0f; ++step) deeper = mix(0x000000, deeper, 18);
            face = rgb;
            if (contrast(0xFFFFFF, deeper) >= 3.0f) { face = deeper; c.ink = 0xFFFFFF; }
            else c.ink = 0x1C1C1C;
            c.soft = c.icon = c.ink;
        }
        // As flat as the cards (Tessera 0.4.119, theme_lit cap): no light from above and no shadow, a thin line around
        // the face and its edge, the edge's colour from the key at rest.
        boolean strong = white || black || (bold && !neutral);
        int rest = face;
        if (down) face = black ? mix(0xFFFFFF, face, 22) : mix(dark && !strong ? 0xFFFFFF : 0x000000, face, 14);
        c.face = face;
        c.top = face;
        c.foot = neutral ? mix(0x000000, rest, dark ? 120 : 52) : black ? 0x404040 : white ? 0xBDBDBD
                : bold ? mix(0x000000, rest, 92) : tint(rgb, dark ? 120 : 130, dark, card);
        c.line = neutral ? Style.LINE & 0xFFFFFF : black && dark ? c.foot : dark ? mix(rest, 0xFFFFFF, 232) : mix(rest, 0x000000, 220);
        c.rim = 1;
        c.shadow = 0;
        return c;
    }

    /** Where a name too long for its key goes to roll by (the page's roll layer), as a tile's long name does. */
    interface Roller {
        /** Rolls `s` in the text paint's look at `baseline` within [x, x + width); false where it cannot (it is cut). */
        boolean roll(String s, float x, float baseline, float width);
    }

    /** Set by the view for each key it draws: its name's chosen size steps (S, M, L, XL; 0 for none) and its roller. */
    float[] steps;
    int size;
    Roller roller;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    ButtonTile() {
        fill.setStyle(Paint.Style.FILL);
        rim.setStyle(Paint.Style.STROKE);
    }

    /**
     * Draws the key over the card `r`, its face `sink` pixels down into its foot (0 to foot), and returns the face's rect,
     * where its icon and words stand (pushed down with it). `photo`: its own picture for the face, or null.
     */
    RectF key(Canvas c, RectF r, float radius, Cap k, float foot, float sink, float px, Bitmap photo) {
        sink = Math.max(0, Math.min(foot, sink));
        // A soft shadow under the key, lighter as the face goes down.
        int shade = k.shadow * (int) (foot - sink) / Math.max(1, (int) foot);
        if (shade > 0) {
            fill.setShader(null);
            for (int i = 3; i >= 1; i--) {
                fill.setColor((shade / 5 * (4 - i) / 3) << 24);
                box.set(r.left + 2 * px - i * px, r.top + foot + 3 * px - i * px, r.right - 2 * px + i * px, r.bottom + 3 * px + i * px * 0.5f);
                c.drawRoundRect(box, radius + i * px, radius + i * px, fill);
            }
        }
        // The foot: the key's whole shape, under the face.
        box.set(r.left, r.top + foot, r.right, r.bottom);
        fill.setShader(null);
        fill.setColor(0xFF000000 | k.foot);
        c.drawRoundRect(box, radius, radius, fill);
        if (k.rim > 0) {
            rim.setStrokeWidth(k.rim);
            rim.setColor(0xFF000000 | k.line);
            c.drawRoundRect(box, radius, radius, rim);
        }
        // The face, `sink` down from the top, lit a little from above.
        RectF face = new RectF(r.left, r.top + sink, r.right, r.bottom - foot + sink);
        if (photo != null) {
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(face, radius, radius, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(photo, face.left + (face.width() - photo.getWidth()) / 2, face.top + (face.height() - photo.getHeight()) / 2, null);
            c.restore();
        } else {
            if (k.top != k.face) fill.setShader(new LinearGradient(0, face.top, 0, face.bottom, 0xFF000000 | k.top, 0xFF000000 | k.face, Shader.TileMode.CLAMP));
            else fill.setColor(0xFF000000 | k.face);
            c.drawRoundRect(face, radius, radius, fill);
            fill.setShader(null);
        }
        if (k.rim > 0) {
            rim.setStrokeWidth(k.rim);
            rim.setColor(0xFF000000 | k.line);
            c.drawRoundRect(face, radius, radius, rim);
        }
        return face;
    }

    /**
     * The icon, name and second line on the face (button_view::layout), in the content box `in` (the face less its
     * padding). `glyph` is the icon or null; a line that does not fit goes first, then the icon.
     */
    void words(Canvas c, RectF in, int align, String glyph, String name, String line, Cap k, TextPaint text, TextPaint glyphs,
               Typeface nameFace, Typeface lineFace, float nameSize, float lineSize, float iconSize, float bigIcon, boolean tall,
               float headline, float px) {
        boolean hasIcon = glyph != null && !glyph.isEmpty(), hasName = name != null && !name.isEmpty(), hasLine = line != null && !line.isEmpty();
        float w = in.width(), h = in.height();
        text.setTypeface(nameFace);
        if (size > 0 && steps != null) {
            // The Text size chosen (0.4.119): its step, or the largest step that stands on the face.
            for (int i = Math.min(size, steps.length) - 1; i >= 0; i--) {
                if (steps[i] <= 0) continue;
                nameSize = steps[i];
                if (steps[i] * 1.25f <= h) break;
            }
        } else if (tall && hasName && headline > nameSize) {
            // A key two rows tall says its name in the page's headline size where the whole name fits.
            text.setTextSize(headline);
            if (text.measureText(name) <= w) nameSize = headline;
        }
        float nameH = hasName ? nameSize * 1.25f : 0, lineH = hasLine ? lineSize * 1.3f : 0;
        boolean beside = align != 0 && hasIcon && (hasName || hasLine) && w >= 2 * h;
        float gap = (beside ? 10 : 4) * px;
        float wordsH = nameH + lineH;
        boolean bigWanted = tall || (!hasName && !hasLine);
        float room = beside ? h - 4 * px : h - wordsH - (wordsH > 0 ? gap : 0) - 6 * px;
        float ih = bigWanted && bigIcon <= room ? bigIcon : iconSize;
        boolean icon = hasIcon, showLine = hasLine;
        if (total(beside, icon, ih, nameH, showLine ? lineH : 0, gap) > h) showLine = false;
        if (total(beside, icon, ih, nameH, showLine ? lineH : 0, gap) > h && hasName) icon = false;
        float lh = showLine ? lineH : 0;
        Paint.Align a = align == 1 ? Paint.Align.LEFT : align == 2 ? Paint.Align.RIGHT : Paint.Align.CENTER;
        if (beside) {
            float iw = icon ? ih : 0, textW = w - iw - (icon ? gap : 0);
            float x0 = align == 1 ? in.left : in.right - iw;
            if (icon) drawGlyph(c, glyph, x0 + iw / 2, in.centerY(), ih, k.icon, glyphs);
            float tx = align == 1 ? in.left + iw + (icon ? gap : 0) : in.left;
            float y = in.top + (h - (nameH + lh)) / 2;
            if (hasName) { putName(c, name, tx, y, textW, nameSize, nameH, k.ink, nameFace, a, text); y += nameH; }
            if (showLine) put(c, line, tx, y, textW, lineSize, lh, k.soft, lineFace, a, text);
            return;
        }
        float y = in.top + (h - total(false, icon, ih, nameH, lh, gap)) / 2;
        if (icon) {
            float cx = align == 1 ? in.left + ih / 2 : align == 2 ? in.right - ih / 2 : in.centerX();
            drawGlyph(c, glyph, cx, y + ih / 2, ih, k.icon, glyphs);
            y += ih + (hasName || showLine ? gap : 0);
        }
        if (hasName) { putName(c, name, in.left, y, w, nameSize, nameH, k.ink, nameFace, a, text); y += nameH; }
        if (showLine) put(c, line, in.left, y, w, lineSize, lh, k.soft, lineFace, a, text);
    }

    private static float total(boolean beside, boolean icon, float ih, float nameH, float lineH, float gap) {
        return beside ? Math.max(icon ? ih : 0, nameH + lineH)
                : (icon ? ih : 0) + nameH + lineH + (icon && (nameH + lineH) > 0 ? gap : 0);
    }

    private static void drawGlyph(Canvas c, String glyph, float cx, float cy, float size, int color, TextPaint glyphs) {
        glyphs.setTextSize(size);
        glyphs.setColor(0xFF000000 | color);
        glyphs.setTextAlign(Paint.Align.CENTER);
        c.drawText(glyph, cx, cy + size * 0.36f, glyphs);
    }

    /** The name: where it is longer than its box and the page rolls lines, it rolls by; else as put. */
    private void putName(Canvas c, String s, float x, float top, float w, float size, float lineH, int color, Typeface face,
                         Paint.Align align, TextPaint text) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(0xFF000000 | color);
        if (roller != null && text.measureText(s) > w && roller.roll(s, x, top + lineH / 2 + size * 0.36f, w)) return;
        put(c, s, x, top, w, size, lineH, color, face, align, text);
    }

    /** One line in its box: cut with "…" where it is longer than the box. */
    private static void put(Canvas c, String s, float x, float top, float w, float size, float lineH, int color, Typeface face,
                            Paint.Align align, TextPaint text) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(0xFF000000 | color);
        text.setTextAlign(align);
        String shown = s;
        if (text.measureText(shown) > w) {
            while (shown.length() > 1 && text.measureText(shown + "…") > w) shown = shown.substring(0, shown.length() - 1);
            shown = shown + "…";
        }
        float ax = align == Paint.Align.LEFT ? x : align == Paint.Align.RIGHT ? x + w : x + w / 2;
        c.drawText(shown, ax, top + lineH / 2 + size * 0.36f, text);
        text.setTextAlign(Paint.Align.LEFT);
    }
}
