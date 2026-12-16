package app.tilescreen.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import app.tilescreen.App;
import app.tilescreen.core.Assist;
import app.tilescreen.core.ScreenSettings;
import app.tilescreen.core.WakeWord;
import app.tilescreen.core.Tessera;

/**
 * Voice assistant (tessera-plugins/plugins/voice_assist 0.6.0), push to talk: the tablet listens for no wake word, a tap
 * asks. The tile ("assist": the assistant's icon, what it does now, and under it what it heard or answered; a tap asks or
 * stops), the top bar item ("busy": while it listens, thinks or answers) and the popup over the screen (TileView
 * drawAssistPopup). Where a question is, is core.Assist's; this draws it. The tablet names it in its hello only when it
 * has a microphone that gives sound (Tessera.hasMicrophone), so Tessera offers it there only.
 */
final class VoiceAssistPlugin extends PluginKit.Plugin {
    VoiceAssistPlugin() { super("voice_assist", "0.6.0"); }

    // Icons of the plugin (voice_assist.cpp): the assistant, listening, thinking, answering, the assistant that could not help.
    static final String ROBOT = "F06A9", LISTENING = "F036C", THINKING = "F01D8", ANSWERING = "F057E", FAILED = "F169F";
    /** A timer set by voice (timer-outline), and one that rings (bell-ring). */
    static final String TIMER = "F051B", RINGS = "F009E";

    /** The nearest timer's countdown, "+1" for each other: "9:41 +1"; "" without one. */
    static String countdown(Assist a) {
        if (a == null) return "";
        java.util.List<Assist.Timer> ts = a.timers();
        if (ts.isEmpty()) return "";
        Assist.Timer t = ts.get(0);
        return Assist.clock(t.left()) + (t.active() ? "" : " paused") + (ts.size() > 1 ? " +" + (ts.size() - 1) : "");
    }

    /** "Pasta timer" / "Timer": a timer's name as the tile and the popup say it. */
    static String timerName(String name) {
        if (name == null || name.isEmpty()) return "Timer";
        String n = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        return n.toLowerCase(java.util.Locale.US).endsWith("timer") ? n : n + " timer";
    }

    @Override
    String[] tiles() { return new String[]{"assist"}; }

    static Assist assist() {
        try {
            return app.tilescreen.App.get().screen().assist;
        } catch (Throwable t) {
            return null;
        }
    }

    static String icon(Assist a) {
        if (a == null) return ROBOT;
        switch (a.phase()) {
            case Assist.LISTENING: return LISTENING;
            case Assist.THINKING: return THINKING;
            case Assist.ANSWERING: return ANSWERING;
            case Assist.FAILED: return a.showingFailure() ? FAILED : ROBOT;
            default: return ROBOT;
        }
    }

    /** The tone of where it is: listening and answering the accent, thinking busy, a fresh failure the alert. */
    static int tone(Assist a, int normal) {
        if (a == null) return normal;
        switch (a.phase()) {
            case Assist.LISTENING:
            case Assist.ANSWERING: return Style.BLUE;
            case Assist.THINKING: return Style.AMBER;
            case Assist.FAILED: return a.showingFailure() ? Style.RED : normal;
            default: return normal;
        }
    }

    static String idleLine(Assist a) {
        if (a == null) return "No microphone";
        if (!a.ready()) return "Home Assistant is away";
        // voice_assist idle_line: the phrase to say while the wake word listens.
        ScreenSettings s = App.get().screen().screenSettings;
        if (s.assistWakeWord()) return "Say \u201C" + WakeWord.PHRASES[s.assistWakePhrase()] + "\u201D";
        return "Tap to ask";
    }

    static String word(Assist a) {
        if (a == null) return idleLine(null);
        if (a.phase() == Assist.FAILED && !a.replyFresh()) return idleLine(a);
        switch (a.phase()) {
            case Assist.LISTENING: return "Listening…";
            case Assist.THINKING: return "Thinking…";
            case Assist.ANSWERING: return "Answering";
            case Assist.FAILED: return "That did not work";
            default: return idleLine(a);
        }
    }

    // ---- the tile (assist_face.h, 0.6.0) ----
    // One face for every size: on the left the hero, beside it the words, and on a tile with room the other timers in
    // rows. At rest the hero is a pale blue disc with a microphone and the words say how to ask; during a question the
    // disc says where it is (blue listening and answering, amber thinking, red failed) beside what it heard or answered;
    // while a timer runs the hero is a ring that empties as the time runs out, the time left large inside it, its name
    // and when it is done beside it; a timer that rings colours the whole tile blue, a bell in the disc.

    private static float px(PluginKit.Ctx c, float n) { return n * 0.15f * c.mm; }

    @Override
    boolean drawTile(String tile, PluginKit.Ctx c) {
        if (!tile.equals("assist")) return false;
        Assist a = assist();
        int phase = a == null ? Assist.IDLE : a.phase();
        boolean busy = a != null && (phase == Assist.LISTENING || phase == Assist.THINKING || phase == Assist.ANSWERING);
        java.util.List<Assist.Timer> timers = a == null ? new java.util.ArrayList<Assist.Timer>() : a.timers();
        boolean ringing = a != null && a.ringing();
        int ink = c.ink, dim = c.dim;
        boolean dark = Style.isDark();
        // What the face shows: the hero's icon and its tone (0 rest, 1 accent, 2 busy, 3 alert), the title and the line.
        String glyph = LISTENING, title, line = "";
        int toneKind = 0;
        if (ringing) {
            if (c.whole != null) {
                c.fill.setColor(Style.pastel("blue"));
                c.c.drawRoundRect(c.whole, c.radius, c.radius, c.fill);
                ink = Style.DARK_TEXT;
                dim = Style.DARK_DIM;
                dark = false;
            }
            glyph = RINGS;
            toneKind = 1;
            title = a.ringingName().isEmpty() ? "Timer done" : timerName(a.ringingName()) + " done";
            line = "Tap to stop";
        } else if (busy || (a != null && a.showingFailure())) {
            glyph = icon(a);
            toneKind = phase == Assist.THINKING ? 2 : phase == Assist.FAILED ? 3 : 1;
            title = word(a);
            line = phase == Assist.THINKING ? a.heard() : a.reply();
        } else if (a != null && a.replyFresh() && a.reply() != null && !a.reply().isEmpty()) {
            glyph = ROBOT;
            title = a.heard() == null || a.heard().isEmpty() ? "Voice assistant" : a.heard();
            line = a.reply();
        } else {
            title = idleLine(a);
            ScreenSettings ss = App.get().screen().screenSettings;
            if (a != null && a.ready() && ss.assistWakeWord()) line = "or tap to ask";
        }
        if (line == null) line = "";
        boolean timerHero = !ringing && !busy && !(a != null && a.showingFailure()) && toneKind == 0 && glyph.equals(LISTENING) && !timers.isEmpty();
        int first = timerHero ? 1 : 0, others = Math.max(0, Math.min(4, timers.size()) - first);

        RectF b = c.box;
        float w = b.width(), h = b.height(), g = Math.max(6, px(c, 12));
        float headline = c.fs * 1.45f, bodyLarge = c.fs * 1.05f, body = c.fs * 0.9f, value = c.fs * 2.3f, titleF = c.fs * 1.2f;
        float pad = Math.max(5, px(c, 10)), barH = Math.max(3, px(c, 6));
        float rowH = pad + Math.max(headline, bodyLarge) * 1.25f + 2 * barH + pad;
        // Where the other timers go: a column beside the head on a tile at least twice as wide as high, under it on one
        // high enough for a row under a head, else nowhere (a badge counts them).
        float headW = w, headH = h, rowsX = 0, rowsY = 0, rowsW = 0;
        int rowN = 0;
        float rowWMin = c.width("Eggs 00:00", headline, c.light) + 2 * pad;
        if (others > 0) {
            float hw = Math.max(w / 2, Math.min(w - px(c, 200), h * 2));
            if (w >= h * 2 && w - hw - g >= rowWMin) {
                headW = hw;
                rowsX = hw + g;
                rowsW = w - rowsX;
                rowN = Math.min(Math.min(others, 3), Math.max(1, (int) ((h + g) / (rowH + g))));
                rowsY = (h - (rowN * rowH + (rowN - 1) * g)) / 2;
            } else if (h >= rowH + g + px(c, 90)) {
                rowN = Math.min(Math.min(others, 3), Math.max(1, (int) ((h - px(c, 90)) / (rowH + g))));
                headH = h - rowN * (rowH + g);
                rowsY = headH + g;
                rowsW = w;
            }
        }
        // The hero: a timer's ring as high as the head (at most two fifths of its width); a disc a size round its icon.
        float most = Math.min(headH, headW * 0.4f), iconLine = c.fs * 2.0f;
        float hero = timerHero ? most : Math.max(Math.min(most, iconLine * 1.6f), Math.min(most * 0.62f, iconLine * 2.4f));
        float lineNeed = c.width("00000000000000", body, c.regular);
        if (headW - hero - g < lineNeed) hero = Math.max(Math.min(hero, headH * 0.6f), headW - g - lineNeed);
        boolean stacked = headW - hero - g < lineNeed;
        if (stacked && timerHero) hero = Math.min(headW * 0.8f, headH * 0.6f);
        float heroX = b.left + (stacked ? (headW - hero) / 2 : 0), heroY = b.top + (stacked ? 0 : (headH - hero) / 2);
        float stroke = Math.min(Math.max(hero * 0.07f, Math.max(4, px(c, 5))), px(c, 14));
        int accent = dark ? Style.BLUE : 0xFF1976D2;
        String headTitle = title, headLine = line;
        if (timerHero) {
            Assist.Timer t = timers.get(0);
            RectF o = new RectF(heroX + stroke / 2, heroY + stroke / 2, heroX + hero - stroke / 2, heroY + hero - stroke / 2);
            c.line.setStrokeWidth(stroke);
            c.line.setStrokeCap(Paint.Cap.ROUND);
            c.line.setColor(c.raised);
            c.c.drawArc(o, 0, 360, false, c.line);
            float part = t.total() > 0 ? 360f * Math.min(t.left(), t.total()) / t.total() : 360;
            if (part > 0) {
                c.line.setColor(t.active() ? accent : c.dim);
                c.c.drawArc(o, -90, Math.max(1, part), false, c.line);
            }
            c.line.setStrokeCap(Paint.Cap.BUTT);
            String left = Assist.clock(t.left());
            float inner = hero - 2 * stroke, size = inner * 0.56f;
            while (size > c.fs && c.width(left, size, c.light) > inner * 0.8f) size -= 1;
            c.words(left, heroX + hero / 2, heroY + hero / 2 + size * 0.36f, size, t.active() ? ink : dim, c.light, Paint.Align.CENTER);
            headTitle = timerName(t.name());
            if (!t.active()) headLine = "Paused";
            else {
                java.util.Calendar at = java.util.Calendar.getInstance();
                at.add(java.util.Calendar.SECOND, t.left());
                int hh = at.get(java.util.Calendar.HOUR_OF_DAY), mm = at.get(java.util.Calendar.MINUTE);
                String clock = c.host.clock24() ? String.format(java.util.Locale.ROOT, "%02d:%02d", hh, mm)
                        : (hh % 12 == 0 ? 12 : hh % 12) + ":" + String.format(java.util.Locale.ROOT, "%02d", mm) + (hh < 12 ? " AM" : " PM");
                headLine = "done at " + clock;
            }
        } else {
            int disc, glyphColour;
            switch (toneKind) {
                case 1: disc = accent; glyphColour = 0xFFFFFFFF; break;
                case 2: disc = dark ? 0xFF5A4520 : 0xFFFFE3A6; glyphColour = ink; break;
                case 3: disc = dark ? Style.RED : 0xFFD32F2F; glyphColour = 0xFFFFFFFF; break;
                default: disc = dark ? 0xFF1E3A50 : 0xFFD9EAFB; glyphColour = dark ? 0xFFB0BCCB : 0xFF4A5363;
            }
            c.fill.setColor(disc);
            c.c.drawCircle(heroX + hero / 2, heroY + hero / 2, hero / 2, c.fill);
            float is = Math.min(hero * 0.55f, iconLine * 1.1f);
            c.glyphs.setColor(glyphColour);
            c.glyphs.setTextSize(is);
            c.c.drawText(Icons.glyph(glyph), heroX + hero / 2, heroY + hero / 2 + is * 0.36f, c.glyphs);
        }
        // The words: beside the hero, or under it, centred.
        float wordsX = stacked ? b.left : heroX + hero + g, wordsW = stacked ? headW : headW - hero - g;
        float wordsTop = stacked ? heroY + hero + Math.max(4, px(c, 8)) : b.top, wordsH = stacked ? b.top + headH - wordsTop : headH;
        float under = headLine.isEmpty() ? 0 : bodyLarge * 1.3f + Math.max(2, px(c, 4));
        float tf = body;
        for (float f : new float[]{value, headline, titleF, bodyLarge, body})
            if (f == body || (c.width(headTitle, f, c.medium) <= wordsW && f * 1.3f + under <= wordsH && (f != value || wordsH >= f * 3.9f))) {
                tf = f;
                break;
            }
        float lf = wordsW >= px(c, 200) && bodyLarge * 2.6f + tf * 1.3f <= wordsH ? bodyLarge : body;
        int room = (int) Math.max(0, (wordsH - tf * 1.3f - Math.max(2, px(c, 4))) / (lf * 1.3f));
        int lines = headLine.isEmpty() ? 0 : Math.min(3, room);
        float block = tf * 1.3f + (lines > 0 ? Math.max(2, px(c, 4)) + lines * lf * 1.3f : 0);
        float top = wordsTop + (stacked ? 0 : Math.max(0, (wordsH - block) / 2));
        Paint.Align al = stacked ? Paint.Align.CENTER : Paint.Align.LEFT;
        float tx = stacked ? wordsX + wordsW / 2 : wordsX;
        c.text.setTextSize(tf);
        c.text.setTypeface(c.medium);
        c.words(c.fit(headTitle, wordsW, c.text), tx, top + tf, tf, ink, c.medium, al);
        drawLines(c, headLine, tx, top + tf * 1.3f + Math.max(2, px(c, 4)) - lf * 0.15f, wordsW, lines, al, lf, dim);
        // The rows of the other timers, and a badge for those without a row.
        for (int i = 0; i < rowN; i++) {
            Assist.Timer t = timers.get(first + i);
            RectF r = new RectF(b.left + rowsX, b.top + rowsY + i * (rowH + g), b.left + rowsX + rowsW, b.top + rowsY + i * (rowH + g) + rowH);
            c.fill.setColor(c.raised);
            c.c.drawRoundRect(r, pad, pad, c.fill);
            float inner = r.width() - 2 * pad, ln = Math.max(headline, bodyLarge) * 1.25f, base = r.top + pad + ln * 0.8f;
            String time = Assist.clock(t.left());
            float tw = c.width(time, headline, c.light);
            c.words(time, r.right - pad, base, headline, t.active() ? ink : dim, c.light, Paint.Align.RIGHT);
            c.text.setTextSize(bodyLarge);
            c.words(c.fit(timerName(t.name()), inner - tw - pad, c.text), r.left + pad, base, bodyLarge, ink, c.regular, Paint.Align.LEFT);
            float by = r.top + pad + ln + barH;
            c.fill.setColor(dark ? 0xFF3A404C : 0xFFD5D9E0);
            c.c.drawRoundRect(new RectF(r.left + pad, by, r.right - pad, by + barH), barH / 2, barH / 2, c.fill);
            float fw = t.total() > 0 ? inner * Math.min(t.left(), t.total()) / t.total() : inner;
            if (fw > 0) {
                c.fill.setColor(t.active() ? accent : c.dim);
                c.c.drawRoundRect(new RectF(r.left + pad, by, r.left + pad + Math.max(barH, fw), by + barH), barH / 2, barH / 2, c.fill);
            }
        }
        int unseen = Math.max(0, Math.min(4, timers.size()) - first - rowN) + Math.max(0, timers.size() - 4);
        if (unseen > 0) {
            String more = "+" + unseen;
            float bh = body * 1.3f + Math.max(2, px(c, 4)), bw = Math.max(bh, c.width(more, body, c.medium) + bh / 2);
            float bx = Math.min(b.right - bw, heroX + hero - bw * 0.75f), byy = Math.min(b.bottom - bh, heroY + hero - bh * 0.75f);
            c.fill.setColor(accent);
            c.c.drawRoundRect(new RectF(bx, byy, bx + bw, byy + bh), bh / 2, bh / 2, c.fill);
            c.words(more, bx + bw / 2, byy + bh / 2 + body * 0.36f, body, 0xFFFFFFFF, c.medium, Paint.Align.CENTER);
        }
        if (busy || ringing) c.host.redraw(250);
        else if (!timers.isEmpty()) c.host.redraw(1000);
        return true;
    }

    /** `s` over at most `lines` lines of `width`, the last one cut with an ellipsis. */
    private static void drawLines(PluginKit.Ctx c, String s, float x, float top, float width, int lines, Paint.Align align,
                                  float size, int colour) {
        if (s == null || s.isEmpty() || lines <= 0) return;
        float step = size * 1.3f;
        c.text.setTextSize(size);
        c.text.setTypeface(c.regular);
        String[] words = s.split(" ");
        StringBuilder line = new StringBuilder();
        int at = 0, n = 0;
        while (n < lines && at <= words.length) {
            boolean last = n == lines - 1;
            line.setLength(0);
            while (at < words.length) {
                String next = line.length() == 0 ? words[at] : line + " " + words[at];
                if (c.width(next, size, c.regular) > width && line.length() > 0) break;
                line.setLength(0);
                line.append(next);
                at++;
            }
            String shown = line.toString();
            if (last && at < words.length) shown = c.fit(shown + " " + words[at] + "…", width, c.text);
            c.words(shown, x, top + step * n + size, size, colour, c.regular, align);
            n++;
            if (at >= words.length) break;
        }
    }

    @Override
    void tapTile(String tile, PluginKit.Ctx c) {
        Assist a = assist();
        if (a == null) {
            c.host.say("This tablet has no microphone that works");
            return;
        }
        a.ask();
    }

    // ---- the top bar ----

    @Override
    PluginKit.Bar bar(String item, Tessera.Layout layout, PluginKit.Host h) {
        PluginKit.Bar out = new PluginKit.Bar();
        if (!item.equals("busy")) return out;
        Assist a = assist();
        if (a == null) return out;
        int phase = a.phase();
        if (a.ringing()) {
            out.shown = true;
            out.icon = RINGS;
            out.words = timerName(a.ringingName()) + " is done";
            out.color = Style.RED;
        } else if (a.busy() || phase == Assist.LISTENING || phase == Assist.THINKING || phase == Assist.ANSWERING || a.showingFailure()) {
            out.shown = true;
            out.icon = icon(a);
            out.words = word(a);
            out.color = tone(a, 0);
        } else if (!countdown(a).isEmpty()) {
            // A timer set by voice counts: the top bar shows it, as the bar's busy item.
            out.shown = true;
            out.icon = TIMER;
            out.words = countdown(a);
            out.color = 0;
        }
        return out;
    }
}
