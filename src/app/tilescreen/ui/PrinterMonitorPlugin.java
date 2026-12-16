package app.tilescreen.ui;

import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;
import java.util.Map;

import app.tilescreen.core.Json;

/**
 * 3D Printer Monitor (Jabbada-x/tessera-printer-monitor 0.2.0, MIT): any printer whose integration has a status
 * sensor (Bambu Lab, OctoPrint, Moonraker, PrusaLink…). Options name the status, progress, file, time left, layer,
 * layers, bed, up to four tools and the chamber. The tile shows the status and the percent, a bar, then the time left,
 * the file and the layer, then a grid of temperatures each over a bar of 0 to 300 °C, as many as fit. (The plugin's
 * camera card, its tile's entity opened by a tap, is not here: put the camera on a tile of its own.)
 */
final class PrinterMonitorPlugin extends PluginKit.Plugin {
    PrinterMonitorPlugin() { super("printer_monitor", "0.2.0"); }

    @Override
    String[] tiles() { return new String[]{"printer"}; }

    private static final String[] TEMPS = {"bed", "tool_1", "tool_2", "tool_3", "tool_4", "chamber"};
    private static final String[] TEMP_WORDS = {"Bed", "Tool 1", "Tool 2", "Tool 3", "Tool 4", "Chamber"};

    static String statusKey(String state) {
        String k = state.toLowerCase(Locale.US);
        if (k.isEmpty()) return "unknown";
        switch (k) {
            case "unavailable": case "offline": case "disconnected": return "offline";
            case "unknown": return "unknown";
            case "printing": case "running": case "building": return "printing";
            case "busy": return "busy";
            case "calibrate_doing": case "calibrating": return "calibrating";
            case "paused": case "pause": return "paused";
            case "pausing": return "pausing";
            case "idle": case "standby": case "operational": return "idle";
            case "ready": return "ready";
            case "completed": case "complete": case "finished": return "completed";
            case "error": case "failed": case "fault": return "error";
            case "heating": case "preheating": return "heating";
            case "preparing": case "starting": return "preparing";
            case "cancel": case "cancelled": case "canceled": case "aborted": return "cancelled";
            case "canceling": case "cancelling": return "canceling";
            case "loading": case "downloading": case "sending": case "unzipping": return "loading";
            case "cloud_slicing": case "slicing": return "slicing";
            default: return null;
        }
    }

    static String statusWord(String key) {
        switch (key) {
            case "offline": return "Offline";
            case "printing": return "Printing";
            case "busy": return "Busy";
            case "calibrating": return "Calibrating";
            case "paused": return "Paused";
            case "pausing": return "Pausing";
            case "idle": return "Idle";
            case "ready": return "Ready";
            case "completed": return "Finished";
            case "error": return "Error";
            case "heating": return "Heating";
            case "preparing": return "Preparing";
            case "cancelled": return "Cancelled";
            case "canceling": return "Cancelling";
            case "loading": return "Loading";
            case "slicing": return "Slicing";
            default: return "Unknown";
        }
    }

    /** A number only when the whole state is one. */
    static double number(Object state) {
        if (!(state instanceof String)) return state instanceof Number ? ((Number) state).doubleValue() : Double.NaN;
        try {
            double v = Double.parseDouble(((String) state).trim());
            return Double.isInfinite(v) ? Double.NaN : v;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    static double celsius(double v, String unit) {
        if (unit.equals("°C")) return v;
        if (unit.equals("°F")) return (v - 32) * 5 / 9;
        if (unit.equals("K")) return v - 273.15;
        return Double.NaN;
    }

    private static String state(Map<String, Object> e) { return e != null && e.get("state") instanceof String ? (String) e.get("state") : ""; }

    private static String unit(Map<String, Object> e) {
        Map<String, Object> a = e == null ? null : Json.obj(e.get("attributes"));
        return a != null && a.get("unit_of_measurement") instanceof String ? (String) a.get("unit_of_measurement") : "";
    }

    @Override
    boolean drawTile(String tile, PluginKit.Ctx c) {
        if (!tile.equals("printer")) return false;
        Map<String, Object> all = Json.obj(c.data().get("entities"));
        if (all == null) all = new java.util.HashMap<String, Object>();
        boolean configured = !c.option("status", "").isEmpty();
        // The status, its colour, the percent.
        String raw = state(Json.obj(all.get("status")));
        String key = configured ? statusKey(raw) : null;
        String status = !configured ? "Set status" : key == null ? raw : statusWord(key);
        int tone = "completed".equals(key) ? CrealityPlugin.GOOD : "paused".equals(key) || "heating".equals(key) ? CrealityPlugin.BUSY
                : "error".equals(key) ? CrealityPlugin.ALERT : CrealityPlugin.ACCENT;
        Map<String, Object> pe = Json.obj(all.get("progress"));
        double progress = number(state(pe));
        String pu = unit(pe);
        if (!(pu.isEmpty() || pu.equals("%")) || !(progress >= 0 && progress <= 100)) progress = Double.NaN;
        String percent = Double.isNaN(progress) ? "—" : (progress < 100 ? Math.min(99, Math.round(progress)) : 100) + "%";
        // The words under the bar.
        String remaining = "", file = "", layer = "";
        if (!c.option("remaining", "").isEmpty()) {
            Map<String, Object> re = Json.obj(all.get("remaining"));
            double v = number(state(re)), minutes = Double.NaN;
            String u = unit(re);
            if (v >= 0) minutes = u.equals("s") ? v / 60 : u.equals("min") ? v : u.equals("h") ? v * 60 : Double.NaN;
            if (minutes <= 365 * 24 * 60) {
                int total = (int) Math.ceil(minutes);
                remaining = "Left " + (total >= 60 ? total / 60 + " h " + String.format(Locale.US, "%02d", total % 60) + " min" : total + " min");
            }
        }
        if (!c.option("file", "").isEmpty()) {
            String f = state(Json.obj(all.get("file")));
            file = f.equals("unknown") || f.equals("unavailable") ? "" : f;
        }
        if (!c.option("layer", "").isEmpty()) {
            double cur = number(state(Json.obj(all.get("layer")))), tot = number(state(Json.obj(all.get("layers"))));
            if (cur >= 0 && cur <= 1e6 && Math.floor(cur) == cur) {
                layer = "Layer " + (long) cur;
                if (tot > 0 && tot <= 1e6 && Math.floor(tot) == tot && tot >= cur) layer += " / " + (long) tot;
            }
        }
        // The temperatures chosen.
        java.util.List<String> readings = new java.util.ArrayList<String>();
        java.util.List<Double> fractions = new java.util.ArrayList<Double>();
        for (int i = 0; i < TEMPS.length; i++) {
            if (c.option(TEMPS[i], "").isEmpty()) continue;
            Map<String, Object> e = Json.obj(all.get(TEMPS[i]));
            double v = number(state(e)), deg = celsius(v, unit(e));
            boolean ok = !Double.isNaN(deg) && deg >= -273.15 && deg <= 1000;
            readings.add(TEMP_WORDS[i] + " " + (ok ? Math.round(v) + " " + unit(e) : "—"));
            fractions.add(ok ? deg / 300 : Double.NaN);
        }

        RectF b = c.box;
        boolean compact = b.width() < 34 * c.mm && b.height() < 34 * c.mm;  // one cell
        float gap = c.u * 0.8f, body = c.fs * 0.9f, line = body * 1.3f;
        float statusSize = compact ? c.fs : c.fs * 1.25f, valueSize = compact ? c.fs * 1.6f : c.fs * 2.2f;
        boolean inline = !compact && b.width() >= 22 * c.mm;
        float barH = compact ? Math.max(3, c.u * 0.6f) : Math.max(5, c.u);
        // The title where the tile is large and has a name of its own.
        float y = b.top;
        boolean large = b.width() >= 40 * c.mm && b.height() >= 40 * c.mm;  // two by two and more
        if (large && c.tile.name != null && !c.tile.name.isEmpty() && b.height() > 12 * c.mm) {
            c.text.setTextSize(c.fs * 1.1f);
            c.words(c.fit(c.tile.name, b.width(), c.text), b.left, y + c.fs * 1.1f, c.fs * 1.1f, c.ink, c.medium, Paint.Align.LEFT);
            y += c.fs * 1.45f + gap;
        }
        float header;
        if (inline) {
            while (valueSize > c.fs && y + valueSize * 1.15f + gap + barH > b.bottom) valueSize -= 1;
            float pw = c.width(percent, valueSize, c.light);
            header = Math.max(statusSize * 1.3f, valueSize * 1.15f);
            c.text.setTextSize(statusSize);
            c.words(c.fit(status, b.width() - pw - gap, c.text), b.left, y + header / 2 + statusSize * 0.36f, statusSize, c.ink, c.medium, Paint.Align.LEFT);
            c.words(percent, b.right, y + header / 2 + valueSize * 0.36f, valueSize, c.ink, c.light, Paint.Align.RIGHT);
        } else {
            while (valueSize > c.fs * 0.9f && statusSize * 1.3f + valueSize * 1.15f + gap + barH > b.height()) valueSize -= 1;
            header = statusSize * 1.3f + valueSize * 1.15f;
            if (compact) y = b.top + Math.max(0, (b.height() - header - gap - barH) / 2);
            Paint.Align al = compact ? Paint.Align.CENTER : Paint.Align.LEFT;
            float x = compact ? b.centerX() : b.left;
            c.text.setTextSize(statusSize);
            c.words(c.fit(status, b.width(), c.text), x, y + statusSize * 1.0f, statusSize, c.ink, c.medium, al);
            c.words(percent, x, y + statusSize * 1.3f + valueSize * 0.92f, valueSize, c.ink, c.light, al);
        }
        y += header + gap;
        bar(c, b.left, y, b.width(), barH, Double.isNaN(progress) ? Double.NaN : progress / 100, tone);
        y += barH;
        if (compact) return true;
        String[] details = {remaining, file, layer};
        int[] colours = {c.ink, c.dim, c.dim};
        for (int i = 0; i < 3; i++) {
            if (details[i].isEmpty() || y + gap + line > b.bottom) continue;
            y += gap;
            c.text.setTextSize(body);
            c.words(c.fit(details[i], b.width(), c.text), b.left, y + line * 0.78f, body, colours[i], c.regular, Paint.Align.LEFT);
            y += line;
        }
        if (readings.isEmpty()) return true;
        float colGap = c.u * 1.5f, cell = c.width("Chamber 1832 °F", body, c.regular) + c.u;
        int cols = Math.max(1, Math.min(3, (int) ((b.width() + colGap) / (cell + colGap))));
        cols = Math.min(cols, readings.size());
        float cw = (b.width() - (cols - 1) * colGap) / cols, track = Math.max(3, c.u * 0.5f), rowH = line + gap * 0.5f + track, rowGap = gap * 1.4f;
        for (int i = 0; i < readings.size(); i++) {
            float ry = y + rowGap + (i / cols) * (rowH + rowGap), x = b.left + (i % cols) * (cw + colGap);
            if (ry + rowH > b.bottom) break;
            c.text.setTextSize(body);
            c.words(c.fit(readings.get(i), cw, c.text), x, ry + line * 0.78f, body, c.ink, c.regular, Paint.Align.LEFT);
            bar(c, x, ry + line + gap * 0.5f, cw, track, fractions.get(i), CrealityPlugin.BUSY);
        }
        return true;
    }

    private static void bar(PluginKit.Ctx c, float x, float y, float w, float h, double fraction, int colour) {
        c.fill.setColor(c.raised);
        c.c.drawRoundRect(new RectF(x, y, x + w, y + h), h / 2, h / 2, c.fill);
        if (Double.isNaN(fraction)) return;
        float f = (float) (w * Math.max(0, Math.min(1, fraction)));
        if (f <= 0) return;
        c.fill.setColor(colour);
        c.c.drawRoundRect(new RectF(x, y, x + Math.max(h, f), y + h), h / 2, h / 2, c.fill);
    }

}
