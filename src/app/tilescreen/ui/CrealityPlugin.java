package app.tilescreen.ui;

import android.graphics.Paint;
import android.graphics.RectF;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import app.tilescreen.core.Json;

/**
 * Creality (willobarboza/plugins_tessera, plugins/creality 0.1.1, MIT): a Creality printer through Home Assistant's
 * Creality integration. The tile's entity is its Print Status sensor (attributes file, progress, left_time_s,
 * error_code); options name the nozzle, bed and chamber temperatures, the layer and the layers, the light and the pause,
 * resume and stop buttons. The tile shows the state as a dot in its colour and its word with the percent at the right,
 * the file, the bar, the time left and when it is done, the temperatures and the layer, each only where it fits whole;
 * a small tile the percent large. A tap opens the control card: the printer large, and keys for pause or resume, stop
 * (a second tap within five seconds) and the light, each where its entity was chosen and it does something.
 */
final class CrealityPlugin extends PluginKit.Plugin {
    CrealityPlugin() { super("creality", "0.1.1"); }

    @Override
    String[] tiles() { return new String[]{"printer"}; }

    static final int ACCENT = 0xFF03A9F4, BUSY = 0xFFFFA000, GOOD = 0xFF43A047, ALERT = 0xFFE53935;

    /** What the printer says (the status sensor and the chosen entities). */
    static final class Printer {
        String st = "none", name = "", file = "";
        float progress = Float.NaN, nozzle = Float.NaN, bed = Float.NaN, chamber = Float.NaN;
        long left = -1, err, layer = -1, total = -1;
        int light = -1;

        boolean busy() { return st.equals("printing") || st.equals("paused") || st.equals("processing") || st.equals("testing"); }
        boolean here() { return !st.equals("none") && !st.equals("too_large") && !st.equals("wrong") && !st.equals("offline") && !st.equals("off"); }
        boolean hasProgress() { return busy() && !Float.isNaN(progress); }
        boolean hasTemps() { return !Float.isNaN(nozzle) || !Float.isNaN(bed) || !Float.isNaN(chamber); }
    }

    /** When each tile last heard a new time left, so it counts down between Home Assistant's updates. */
    private final Map<Integer, long[]> lefts = new java.util.HashMap<Integer, long[]>();

    static float number(Object v) {
        if (v instanceof Number) return ((Number) v).floatValue();
        if (v instanceof String) try { return Float.parseFloat(((String) v).trim()); } catch (NumberFormatException e) { return Float.NaN; }
        return Float.NaN;
    }

    private Printer read(PluginKit.Ctx c) {
        Printer p = new Printer();
        Map<String, Object> data = c.data();
        Map<String, Object> entities = Json.obj(data.get("entities"));
        if (entities != null) {
            p.nozzle = value(entities, "nozzle");
            p.bed = value(entities, "bed");
            p.chamber = value(entities, "chamber");
            float layer = value(entities, "layer"), total = value(entities, "total_layers");
            p.layer = Float.isNaN(layer) ? -1 : (long) layer;
            p.total = Float.isNaN(total) || total <= 0 ? -1 : (long) total;
            Map<String, Object> light = Json.obj(entities.get("light"));
            String ls = light == null ? "" : String.valueOf(light.get("state"));
            p.light = ls.equals("on") ? 1 : ls.equals("off") ? 0 : -1;
        }
        Object wait = data.get("wait");
        if ("too_large".equals(wait)) { p.st = "too_large"; return p; }
        if ("wrong_entity".equals(wait)) { p.st = "wrong"; return p; }
        if (!(data.get("state") instanceof String)) return p;
        String s = (String) data.get("state");
        p.st = s.equals("printing") || s.equals("paused") || s.equals("processing") || s.equals("completed") || s.equals("stopped")
                || s.equals("error") || s.equals("idle") || s.equals("off") ? s : s.equals("self-testing") ? "testing" : "offline";
        p.name = data.get("name") instanceof String ? (String) data.get("name") : "";
        Map<String, Object> a = Json.obj(data.get("attributes"));
        if (a != null) {
            p.file = fileOf(a.get("file") instanceof String ? (String) a.get("file") : "");
            p.progress = number(a.get("progress"));
            if (!Float.isNaN(p.progress)) p.progress = Math.max(0, Math.min(100, p.progress));
            float left = number(a.get("left_time_s"));
            if (!Float.isNaN(left) && left >= 0) {
                // Another entity's change brings the same value again: keep counting from when it was new.
                long[] was = lefts.get(c.index);
                long now = System.currentTimeMillis() / 1000;
                if (was == null || was[0] != (long) left) lefts.put(c.index, was = new long[]{(long) left, now});
                long l = (long) left;
                if (p.st.equals("printing")) l -= now - was[1];
                p.left = Math.max(0, l);
            }
            float err = number(a.get("error_code"));
            p.err = Float.isNaN(err) ? 0 : (long) err;
        }
        return p;
    }

    private static float value(Map<String, Object> entities, String id) {
        Map<String, Object> e = Json.obj(entities.get(id));
        return e == null ? Float.NaN : number(e.get("state"));
    }

    /** The file without its folder and without ".gcode" (or the piece of it a 48-byte cut left). */
    static String fileOf(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".gcode")) return name.substring(0, name.length() - 6);
        if (path.length() >= 48)
            for (int k = 5; k >= 1; k--) if (name.length() > k && ".gcode".startsWith(lower.substring(name.length() - k))) return name.substring(0, name.length() - k);
        return name;
    }

    static String word(String st) {
        switch (st) {
            case "none": return "Waiting for the printer";
            case "too_large": return "No data";
            case "wrong": return "Choose the printer's Print Status sensor";
            case "off": return "Off";
            case "idle": return "Idle";
            case "processing": return "Preparing";
            case "printing": return "Printing";
            case "paused": return "Paused";
            case "stopped": return "Stopped";
            case "completed": return "Done";
            case "error": return "Error";
            case "testing": return "Self-test";
            default: return "Offline";
        }
    }

    static int tone(String st, int normal) {
        switch (st) {
            case "printing": return ACCENT;
            case "processing": case "testing": case "paused": return BUSY;
            case "completed": return GOOD;
            case "error": return ALERT;
            default: return normal;
        }
    }

    static String duration(long s) {
        long m = (s + 59) / 60;
        return m >= 60 ? (m / 60) + "h " + String.format(Locale.US, "%02d", m % 60) + "m" : m + " min";
    }

    private static String deg(float v) { return Math.round(v) + "°"; }

    /** The temperatures in the words that fit `w`, then shorter: "" when none fits or none is chosen. */
    static String temps(Printer p, PluginKit.Ctx c, float w, float size) {
        if (!p.hasTemps()) return "";
        for (int form = 0; form < 3; form++) {
            StringBuilder t = new StringBuilder();
            String[] words = {"Nozzle ", "Bed ", "Chamber "};
            float[] v = {p.nozzle, p.bed, form == 0 ? p.chamber : Float.NaN};
            for (int i = 0; i < 3; i++) {
                if (Float.isNaN(v[i])) continue;
                if (t.length() > 0) t.append(form == 2 ? " / " : " · ");
                t.append(form < 2 ? words[i] + deg(v[i]) : deg(v[i]));
            }
            if (t.length() > 0 && c.width(t.toString(), size, c.regular) <= w) return t.toString();
        }
        return "";
    }

    static String layer(Printer p, PluginKit.Ctx c, float w, float size) {
        if (p.layer < 0) return "";
        String t = p.total > 0 ? "Layer " + p.layer + " of " + p.total : "Layer " + p.layer;
        if (c.width(t, size, c.regular) <= w) return t;
        t = p.total > 0 ? p.layer + " / " + p.total : String.valueOf(p.layer);
        return c.width(t, size, c.regular) <= w ? t : "";
    }

    static String leftText(Printer p) {
        if (p.st.equals("error") && p.err != 0) return "Error " + p.err;
        return p.left < 0 || !p.busy() ? "" : duration(p.left) + " left";
    }

    static String eta(Printer p, boolean h24) {
        if (p.left <= 0 || !p.st.equals("printing")) return "";
        java.util.Calendar at = java.util.Calendar.getInstance();
        at.add(java.util.Calendar.SECOND, (int) p.left);
        int h = at.get(java.util.Calendar.HOUR_OF_DAY), m = at.get(java.util.Calendar.MINUTE);
        return "Done at " + Style.clockText((h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m);
    }

    private static String percent(float v) { return Math.round(v) + "%"; }

    /** The state as a dot in its colour and its word, the percent at the right with `withPct`; returns the line's height. */
    private static float head(PluginKit.Ctx c, Printer p, float x, float y, float w, float size, boolean withPct) {
        float lh = size * 1.3f, d = size * 0.45f;
        c.fill.setColor(tone(p.st, c.dim));
        c.c.drawCircle(x + d / 2, y + lh / 2, d / 2, c.fill);
        float sw = w - d * 1.8f;
        if (withPct && p.hasProgress()) {
            String t = percent(p.progress);
            c.words(t, x + w, y + lh / 2 + size * 0.36f, size, c.ink, c.medium, Paint.Align.RIGHT);
            sw -= c.width(t, size, c.medium) + size * 0.4f;
        }
        c.text.setTextSize(size);
        c.words(c.fit(word(p.st), sw, c.text), x + d * 1.8f, y + lh / 2 + size * 0.36f, size, c.ink, c.regular, Paint.Align.LEFT);
        return lh;
    }

    private static void bar(PluginKit.Ctx c, Printer p, float x, float y, float w, float h) {
        c.fill.setColor(c.raised);
        c.c.drawRoundRect(new RectF(x, y, x + w, y + h), h / 2, h / 2, c.fill);
        float f = w * p.progress / 100f;
        if (f > 0) {
            c.fill.setColor(p.st.equals("printing") ? ACCENT : BUSY);
            c.c.drawRoundRect(new RectF(x, y, x + Math.max(h, f), y + h), h / 2, h / 2, c.fill);
        }
    }

    @Override
    boolean drawTile(String tile, final PluginKit.Ctx c) {
        if (!tile.equals("printer")) return false;
        RectF b = c.box;
        if (c.entity.isEmpty()) {
            note(c, "Choose the printer's Print Status sensor in the inspector");
            return true;
        }
        Printer p = read(c);
        if (p.st.equals("none") || p.st.equals("too_large") || p.st.equals("wrong")) {
            note(c, word(p.st));
            return true;
        }
        if (p.st.equals("printing")) c.host.redraw(30000);
        String name = c.tile.name != null && !c.tile.name.isEmpty() ? c.tile.name : !p.name.isEmpty() ? p.name : "3D printer";
        float body = c.fs * 0.9f, bh = body * 1.3f, title = c.fs * 1.1f, th = title * 1.3f, gap = c.u, barH = Math.max(4, c.u * 0.9f);
        boolean progress = p.hasProgress();
        float full = bh + th + (progress ? gap + barH + c.u * 0.5f + bh : 0);
        if (b.height() < full) {
            // A small tile: the percent large with the state under it while it prints, else the state with the name.
            if (progress) {
                String t = percent(p.progress);
                float size = Math.min(c.fs * 2.4f, b.height() * 0.6f);
                while (size > c.fs && c.width(t, size, c.light) > b.width()) size -= 1;
                boolean under = size * 1.1f + bh <= b.height();
                float top = b.top + (b.height() - size * 1.1f - (under ? bh : 0)) / 2;
                c.words(t, b.left, top + size * 0.9f, size, c.ink, c.light, Paint.Align.LEFT);
                if (under) head(c, p, b.left, top + size * 1.1f, b.width(), body, false);
            } else {
                float top = b.top + (b.height() - th - bh) / 2;
                head(c, p, b.left, top, b.width(), title, false);
                c.text.setTextSize(body);
                c.words(c.fit(name, b.width(), c.text), b.left, top + th + bh * 0.75f, body, c.dim, c.regular, Paint.Align.LEFT);
            }
            return true;
        }
        float y = b.top + head(c, p, b.left, b.top, b.width(), body, true);
        String what = !p.file.isEmpty() && (p.busy() || p.st.equals("completed") || p.st.equals("stopped") || p.st.equals("error")) ? p.file : name;
        c.text.setTextSize(title);
        c.words(c.fit(what, b.width(), c.text), b.left, y + th * 0.78f, title, c.ink, c.medium, Paint.Align.LEFT);
        y += th;
        if (progress) {
            bar(c, p, b.left, y + gap, b.width(), barH);
            y += gap + barH + c.u * 0.5f;
        }
        String lt = leftText(p);
        if (!lt.isEmpty() && y + bh <= b.bottom) {
            c.words(lt, b.left, y + bh * 0.78f, body, p.st.equals("error") ? ALERT : c.dim, c.regular, Paint.Align.LEFT);
            String et = eta(p, c.host.clock24());
            if (!et.isEmpty() && c.width(lt, body, c.regular) + c.width(et, body, c.regular) + gap <= b.width())
                c.words(et, b.right, y + bh * 0.78f, body, c.dim, c.regular, Paint.Align.RIGHT);
            y += bh;
        }
        String tt = p.here() ? temps(p, c, b.width(), body) : "";
        if (!tt.isEmpty() && y + gap + bh <= b.bottom) {
            c.words(tt, b.left, y + gap + bh * 0.78f, body, c.ink, c.regular, Paint.Align.LEFT);
            y += gap + bh;
        }
        String ly = p.busy() ? layer(p, c, b.width(), body) : "";
        if (!ly.isEmpty() && y + bh <= b.bottom) c.words(ly, b.left, y + bh * 0.78f, body, c.dim, c.regular, Paint.Align.LEFT);
        return true;
    }

    private static void note(PluginKit.Ctx c, String words) {
        c.text.setTextSize(c.fs * 0.85f);
        c.words(c.fit(words, c.box.width(), c.text), c.box.centerX(), c.box.centerY() + c.fs * 0.3f, c.fs * 0.85f, c.dim, c.regular,
                Paint.Align.CENTER);
    }

    @Override
    void tapTile(String tile, PluginKit.Ctx c) {
        if (c.entity.isEmpty()) return;
        Printer p = read(c);
        if (p.st.equals("none") || p.st.equals("wrong")) return;
        armedAt = 0;
        message = "";
        c.host.openCard(id, "control", c.entity, c.index);
    }

    @Override
    String cardTitle(String card) { return "control".equals(card) ? "3D printer" : ""; }

    // ---- the control card ----
    private long armedAt, messageAt;
    private String message = "";

    @Override
    boolean drawCard(String card, final PluginKit.Ctx c) {
        if (!card.equals("control")) return false;
        final Printer p = read(c);
        RectF b = c.box;
        final String light = c.option("light", ""), pause = c.option("pause", ""), resume = c.option("resume", ""), stop = c.option("stop", "");
        long now = android.os.SystemClock.uptimeMillis();
        if (armedAt != 0 && now - armedAt > 5000) { armedAt = 0; message = ""; }
        if (!message.isEmpty() && armedAt == 0 && now - messageAt > 4000) message = "";
        c.host.redraw(1000);
        boolean wantPlay = p.st.equals("paused") ? !resume.isEmpty() : (p.st.equals("printing") || p.st.equals("processing") || p.st.equals("testing")) && !pause.isEmpty();
        boolean wantStop = p.busy() && !stop.isEmpty();
        boolean wantLight = !light.isEmpty() && !p.st.equals("none") && !p.st.equals("off");
        int count = (wantPlay ? 1 : 0) + (wantStop ? 1 : 0) + (wantLight ? 1 : 0);
        float body = c.fs * 0.9f, bh = body * 1.3f, large = c.fs * 1.15f, lh = large * 1.3f, kh = Math.max(12 * c.mm, c.fs * 2.6f);
        float keysTop = b.bottom - bh - c.u - (count > 0 ? kh : 0), room = keysTop - (count > 0 ? c.u * 1.5f : 0);
        float y = b.top + head(c, p, b.left, b.top, b.width(), large, true);
        String what = !p.file.isEmpty() && (p.busy() || p.st.equals("completed") || p.st.equals("stopped") || p.st.equals("error")) ? p.file
                : p.st.equals("idle") ? "Ready to print" : "";
        if (!what.isEmpty()) {
            float size = c.fs * 1.8f;
            while (size > c.fs && c.width(what, size, c.medium) > b.width()) size -= 1;
            c.text.setTextSize(size);
            c.words(c.fit(what, b.width(), c.text), b.left, y + size * 1.05f, size, c.ink, c.medium, Paint.Align.LEFT);
            y += size * 1.3f;
        }
        if (p.hasProgress() && y + c.u * 1.5f + c.u * 1.2f <= room) {
            bar(c, p, b.left, y + c.u * 1.5f, b.width(), c.u * 1.2f);
            y += c.u * 2.7f;
        }
        String lt = p.here() || p.st.equals("error") ? leftText(p) : "";
        if (!lt.isEmpty() && y + bh <= room) {
            c.words(lt, b.left, y + bh * 0.85f, body, p.st.equals("error") ? ALERT : c.dim, c.regular, Paint.Align.LEFT);
            String et = eta(p, c.host.clock24());
            if (!et.isEmpty()) c.words(et, b.right, y + bh * 0.85f, body, c.dim, c.regular, Paint.Align.RIGHT);
            y += bh;
        }
        String tt = p.here() ? temps(p, c, b.width(), body) : "";
        if (!tt.isEmpty() && y + c.u + bh <= room) {
            c.words(tt, b.left, y + c.u + bh * 0.85f, body, c.ink, c.regular, Paint.Align.LEFT);
            y += c.u + bh;
        }
        String ly = p.busy() ? layer(p, c, b.width(), body) : "";
        if (!ly.isEmpty() && y + bh <= room) c.words(ly, b.left, y + bh * 0.85f, body, c.dim, c.regular, Paint.Align.LEFT);
        if (count > 0) {
            float g = c.u * 1.5f, kw = (b.width() - g * (count - 1)) / count, kx = b.left;
            String[] icons = {p.st.equals("paused") ? "play" : "pause", "stop", p.light == 1 ? "lightbulb" : "lightbulb-off"};
            boolean[] want = {wantPlay, wantStop, wantLight};
            for (int i = 0; i < 3; i++) {
                if (!want[i]) continue;
                final int key = i;
                RectF k = new RectF(kx, keysTop, kx + kw, keysTop + kh);
                int ground = i == 1 && armedAt != 0 ? ALERT : i == 2 && p.light == 1 ? ACCENT : c.raised;
                c.fill.setColor(ground);
                c.c.drawRoundRect(k, kh * 0.3f, kh * 0.3f, c.fill);
                c.icon(icons[i], k.centerX(), k.centerY() + kh * 0.17f, kh * 0.48f, ground == c.raised ? c.ink : 0xFFFFFFFF);
                c.host.tap(k, new Runnable() {
                    public void run() { press(c, p, key, pause, resume, stop, light); }
                });
                kx += kw + g;
            }
        }
        if (!message.isEmpty()) {
            c.text.setTextSize(body);
            c.words(c.fit(message, b.width(), c.text), b.centerX(), b.bottom - bh * 0.2f, body, c.dim, c.regular, Paint.Align.CENTER);
        } else if (count == 0 && p.busy()) {
            c.text.setTextSize(body);
            c.words(c.fit("Choose the printer's buttons and light in the tile's inspector for keys", b.width(), c.text), b.centerX(),
                    b.bottom - bh * 0.2f, body, c.dim, c.regular, Paint.Align.CENTER);
        }
        return true;
    }

    private void press(PluginKit.Ctx c, Printer p, int key, String pause, String resume, String stop, String light) {
        boolean sent;
        Map<String, String> data = new LinkedHashMap<String, String>();
        if (key == 0) {
            armedAt = 0;
            data.put("entity_id", p.st.equals("paused") ? resume : pause);
            sent = c.host.perform("button.press", data, null);
            if (sent) say("Sent to the printer");
        } else if (key == 1) {
            if (armedAt == 0) {
                armedAt = android.os.SystemClock.uptimeMillis();
                message = "Tap stop again to stop the print";
                return;
            }
            armedAt = 0;
            data.put("entity_id", stop);
            sent = c.host.perform("button.press", data, null);
            if (sent) say("Stopping the print");
        } else {
            String domain = light.startsWith("switch.") ? "switch" : "light";
            data.put("entity_id", light);
            sent = c.host.perform(domain + (p.light == 1 ? ".turn_off" : ".turn_on"), data, null);
        }
        if (!sent) say("Not sent: may the screen perform actions?");
    }

    private void say(String words) {
        message = words;
        messageAt = android.os.SystemClock.uptimeMillis();
    }
}
