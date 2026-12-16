package app.tilescreen.ui;

import android.graphics.Paint;
import android.graphics.RectF;

import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.tilescreen.core.Json;

/**
 * Custom card (StofLE/tessera-plugin-custom-card 0.9.1, MIT): a tile you put together yourself. Either the values of up
 * to six sensors picked in the inspector (Value 1 to 6), their shared words heading the card, with Traffic lights for
 * CO2, humidity and batteries; or, when the tile's entity is a template sensor with an `elements` attribute, the parts
 * it lists: `kind|value|unit|label|colour|icon|min|max`, kinds value, bar, text, row, ring and image (here its mark as
 * a value). Rows that follow each other stand as a table, values and rings side by side as large as fits. A tile one
 * row high and wide puts every part side by side. A tap opens the parts large on a card.
 */
final class CustomCardPlugin extends PluginKit.Plugin {
    CustomCardPlugin() { super("custom_card", "0.9.1"); }

    @Override
    String[] tiles() { return new String[]{"card"}; }

    private static final int MAX_PARTS = 8;

    static final class Part {
        String kind = "value", value = "", unit = "", label = "", colour = "", icon = "";
        float min = 0, max = 100;
        /** -1 for none, 1 good, 2 fair, 3 poor (the simple mode's traffic lights). */
        int tone;
    }

    /** The parts a tile showed last, kept while its sensor is away. */
    private final Map<Integer, List<Part>> kept = new HashMap<Integer, List<Part>>();
    private final Map<Integer, String> titles = new HashMap<Integer, String>();

    // ---- reading ----

    static Part parse(String line) {
        String[] f = line.split("\\|", -1);
        if (f.length < 2) return null;
        Part p = new Part();
        String kind = f[0].trim().toLowerCase(Locale.US);
        if (!kind.equals("value") && !kind.equals("bar") && !kind.equals("text") && !kind.equals("row") && !kind.equals("ring")
                && !kind.equals("image")) return null;
        p.kind = kind;
        p.value = f[1].trim();
        if (kind.equals("image")) {
            // image|mark|source|label|colour|icon|fit: no pictures in a plugin's tile here, so its mark stands as a value.
            p.kind = "value";
            p.label = f.length > 3 ? f[3].trim() : "";
            p.colour = f.length > 4 ? f[4].trim() : "";
            p.icon = f.length > 5 ? f[5].trim() : "";
            return p;
        }
        p.unit = f.length > 2 ? f[2].trim() : "";
        p.label = f.length > 3 ? f[3].trim() : "";
        p.colour = f.length > 4 ? f[4].trim().toLowerCase(Locale.US) : "";
        p.icon = f.length > 5 ? f[5].trim() : "";
        if (p.icon.startsWith("mdi:")) p.icon = p.icon.substring(4);
        if (f.length > 6) try { p.min = Float.parseFloat(f[6].trim().replace(',', '.')); } catch (NumberFormatException ignored) {}
        if (f.length > 7) try { p.max = Float.parseFloat(f[7].trim().replace(',', '.')); } catch (NumberFormatException ignored) {}
        return p;
    }

    private static final Pattern QUOTED = Pattern.compile("'((?:[^'\\\\]|\\\\.)*)'|\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** The `elements` attribute: a list of texts, or one text (a part, or a list written out). */
    static List<String> lines(Object elements) {
        List<String> out = new ArrayList<String>();
        List<Object> list = Json.arr(elements);
        if (list != null) {
            for (Object o : list) if (o instanceof String) out.add((String) o);
        } else if (elements instanceof String) {
            String s = ((String) elements).trim();
            if (s.startsWith("[")) {
                Matcher m = QUOTED.matcher(s);
                while (m.find()) out.add(m.group(1) != null ? m.group(1) : m.group(2));
            } else if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    static float number(String s) {
        try { return Float.parseFloat(s.trim().replace(',', '.')); } catch (NumberFormatException e) { return Float.NaN; }
    }

    private static final String[][] BY_CLASS = {
            {"temperature", "thermometer"}, {"humidity", "water-percent"}, {"moisture", "water-percent"},
            {"carbon_dioxide", "molecule-co2"}, {"power", "flash"}, {"energy", "meter-electric"}, {"voltage", "flash"},
            {"current", "flash"}, {"battery", "battery-high"}, {"illuminance", "weather-sunny"}, {"pressure", "gauge"},
            {"atmospheric_pressure", "gauge"}, {"gas", "meter-gas"}, {"water", "water"}, {"pm25", "air-purifier"},
            {"pm10", "air-purifier"}, {"pm1", "air-purifier"}, {"wind_speed", "weather-windy"},
            {"precipitation", "weather-rainy"}, {"duration", "timer-outline"}, {"timestamp", "clock-outline"}};
    private static final String[][] BY_UNIT = {
            {"ppm", "carbon_dioxide"}, {"°C", "temperature"}, {"°F", "temperature"}, {"W", "power"}, {"kW", "power"},
            {"Wh", "energy"}, {"kWh", "energy"}, {"lx", "illuminance"}, {"hPa", "pressure"}, {"mbar", "pressure"},
            {"V", "voltage"}, {"A", "current"}, {"µg/m³", "pm25"}};

    static String kindOf(String deviceClass, String unit) {
        if (!deviceClass.isEmpty()) return deviceClass;
        for (String[] p : BY_UNIT) if (p[0].equals(unit)) return p[1];
        return "";
    }

    /** Good (1), fair (2) or poor (3) for CO2, humidity and a battery; 0 for any other kind or no number. */
    static int traffic(String kind, String state) {
        float v = number(state);
        if (Float.isNaN(v)) return 0;
        if (kind.equals("carbon_dioxide")) return v <= 1000 ? 1 : v <= 1400 ? 2 : 3;
        if (kind.equals("humidity")) return v >= 40 && v <= 60 ? 1 : v >= 30 && v <= 70 ? 2 : 3;
        if (kind.equals("battery")) return v > 50 ? 1 : v > 20 ? 2 : 3;
        return 0;
    }

    /** A state as a value: one decimal at most (none from 100 on), the screen's decimal mark; a dash for none. */
    static String valueOf(String state, char mark) {
        if (state.isEmpty() || state.equals("unknown") || state.equals("unavailable")) return "–";
        float v = number(state);
        if (Float.isNaN(v)) return state;
        String t = state.trim();
        int dot = t.indexOf('.');
        if (dot >= 0 && t.length() - dot - 1 > 1) t = String.format(Locale.US, Math.abs(v) >= 100 ? "%.0f" : "%.1f", v);
        return mark == ',' ? t.replace('.', ',') : t;
    }

    private static List<String> words(String s) {
        List<String> out = new ArrayList<String>();
        for (String w : s.trim().split("\\s+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    /** The words every name has, in the order of the first: "Living room" of "Living room Temperature" and "Humidity living room". */
    static List<String> common(List<String> names) {
        List<String> out = new ArrayList<String>();
        if (names.size() < 2) return out;
        for (String w : words(names.get(0))) {
            boolean all = true;
            for (int i = 1; i < names.size() && all; i++) {
                boolean has = false;
                for (String x : words(names.get(i))) has |= x.equalsIgnoreCase(w);
                all = has;
            }
            if (all) out.add(w);
        }
        return out;
    }

    static String without(String name, List<String> common) {
        StringBuilder b = new StringBuilder();
        for (String w : words(name)) {
            boolean shared = false;
            for (String c : common) shared |= c.equalsIgnoreCase(w);
            if (shared) continue;
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        if (b.length() == 0) return name;
        return Character.toUpperCase(b.charAt(0)) + b.substring(1);
    }

    private static String text(Map<String, Object> m, String key) {
        Object o = m == null ? null : m.get(key);
        return o instanceof String ? (String) o : o == null ? "" : String.valueOf(o);
    }

    /** The parts and the card's heading for a tile; null parts while there is nothing to show (and why in title). */
    private List<Part> read(PluginKit.Ctx c, String[] title) {
        Map<String, Object> data = c.data();
        Map<String, Object> a = Json.obj(data.get("attributes"));
        String state = data.get("state") instanceof String ? (String) data.get("state") : "";
        Object elements = a == null ? null : a.get("elements");
        List<Part> parts = new ArrayList<Part>();
        String own = c.tile != null && c.tile.name != null ? c.tile.name : "";
        if (own.equals("Custom card")) own = "";
        if (elements != null) {
            for (String line : lines(elements)) {
                Part p = parse(line);
                if (p != null && parts.size() < MAX_PARTS) parts.add(p);
            }
            title[0] = own.isEmpty() ? text(data, "name") : own;
            if (parts.isEmpty()) title[1] = "No parts in elements";
            return parts;
        }
        if (!c.entity.isEmpty() && (state.equals("unavailable") || state.equals("unknown")) && kept.containsKey(c.index)) {
            // Away for a while: the last parts stay, its state stands in the heading.
            title[0] = titles.get(c.index) + " · " + Style.words("sensor", state);
            return kept.get(c.index);
        }
        // The simple mode: the tile's own sensor, where it has one, and Values 1 to 6.
        boolean lights = c.flag("traffic_lights", false);
        List<String[]> sensors = new ArrayList<String[]>();
        List<Map<String, Object>> attrs = new ArrayList<Map<String, Object>>();
        if (!state.isEmpty() && !c.entity.isEmpty()) {
            sensors.add(new String[]{state, text(data, "name")});
            attrs.add(a);
        }
        Map<String, Object> entities = Json.obj(data.get("entities"));
        for (int i = 1; i <= 6 && entities != null; i++) {
            Map<String, Object> e = Json.obj(entities.get("value_" + i));
            if (e == null || e.get("wait") != null) continue;
            sensors.add(new String[]{text(e, "state"), text(e, "name")});
            attrs.add(Json.obj(e.get("attributes")));
        }
        List<String> names = new ArrayList<String>();
        for (String[] s : sensors) names.add(s[1]);
        boolean alone = sensors.size() == 1;
        List<String> shared = common(names);
        title[0] = !own.isEmpty() ? own : alone ? sensors.get(0)[1] : android.text.TextUtils.join(" ", shared);
        char mark = DecimalFormatSymbols.getInstance(Lang.locale()).getDecimalSeparator();
        for (int i = 0; i < sensors.size() && parts.size() < MAX_PARTS; i++) {
            Part p = new Part();
            Map<String, Object> at = attrs.get(i);
            p.unit = text(at, "unit_of_measurement");
            String kind = kindOf(text(at, "device_class"), p.unit);
            p.value = valueOf(sensors.get(i)[0], mark);
            if (!alone) p.label = without(sensors.get(i)[1], shared);
            String icon = text(at, "icon");
            p.icon = icon.startsWith("mdi:") ? icon.substring(4) : icon;
            if (p.icon.isEmpty()) for (String[] k : BY_CLASS) if (k[0].equals(kind)) p.icon = k[1];
            if (lights) {
                p.tone = traffic(kind, sensors.get(i)[0]);
                p.colour = p.tone == 1 ? "green" : p.tone == 2 ? "yellow" : p.tone == 3 ? "red" : "";
            }
            parts.add(p);
        }
        if (parts.isEmpty()) title[1] = "Choose a sensor under Value 1 to 6, or a template sensor with elements";
        else {
            kept.put(c.index, parts);
            titles.put(c.index, title[0]);
        }
        return parts;
    }

    // ---- colours ----

    static int colour(String name, int fallback) {
        boolean dark = Style.isDark();
        switch (name) {
            case "red": return dark ? 0xFFFF6B6B : 0xFFD32F2F;
            case "orange": return dark ? 0xFFFF8A50 : 0xFFE65100;
            case "yellow": return dark ? 0xFFFFC857 : 0xFFB07D00;
            case "green": return dark ? 0xFF81C784 : 0xFF2E7D32;
            case "mint": return dark ? 0xFF4DD0C4 : 0xFF00897B;
            case "blue": return dark ? 0xFF4FC3F7 : 0xFF1976D2;
            case "purple": return dark ? 0xFFB39DDB : 0xFF7B1FA2;
            case "pink": return dark ? 0xFFF48FB1 : 0xFFC2185B;
            case "gray": case "grey": return dark ? 0xFF9AA3B2 : 0xFF6B7280;
            default: return fallback;
        }
    }

    // ---- drawing ----

    /** The look of one drawing: sizes from the value's size `v`. */
    private static final class Look {
        float v, label, line, small, gap;
        int perRow;

        Look(float v, PluginKit.Ctx c, boolean card) {
            this.v = v;
            label = Math.max(c.fs * 0.75f, Math.min(c.fs * (card ? 1.0f : 1.1f), v * 0.36f));
            small = Math.max(c.fs * 0.85f, Math.min(c.fs * 1.5f, v * 0.45f));
            line = label * 1.35f;
            gap = c.u * 1.2f;
        }
    }

    /** A block of the stacked layout: values and rings side by side, a bar, a text or a table of rows. */
    private static final class Block {
        String kind;
        List<Part> parts = new ArrayList<Part>();
    }

    private static List<Block> blocks(List<Part> parts) {
        List<Block> out = new ArrayList<Block>();
        for (Part p : parts) {
            String k = p.kind.equals("ring") ? "value" : p.kind;
            Block last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.kind.equals(k) && (k.equals("value") || k.equals("row"))) last.parts.add(p);
            else {
                Block b = new Block();
                b.kind = k;
                b.parts.add(p);
                out.add(b);
            }
        }
        return out;
    }

    private static float valueWidth(PluginKit.Ctx c, Part p, float v) {
        float w = c.width(p.value, v, c.light);
        if (!p.unit.isEmpty()) w += c.width(" " + p.unit, v * 0.45f, c.regular);
        return w;
    }

    /** A cell's height: the label line over the value, or a ring with the label under it. */
    private static float cellHeight(Part p, Look k) {
        return p.kind.equals("ring") ? k.v * 2.3f + k.line : k.line + k.v * 1.08f;
    }

    /** The columns of a values block at `v` (0 when none fits the width), as many as fit up to the option's. */
    private static int columns(PluginKit.Ctx c, Block b, Look k, float width, int perRow) {
        int n = b.parts.size();
        int most = perRow > 0 ? Math.min(perRow, n) : Math.min(n, 4);
        for (int cols = most; cols >= 1; cols--) {
            if (perRow > 0 && cols != most) break;
            float cw = (width - (cols - 1) * k.gap * 1.5f) / cols;
            boolean fits = true;
            for (Part p : b.parts)
                fits &= p.kind.equals("ring") ? k.v * 2.3f <= cw : valueWidth(c, p, k.v) <= cw;
            if (fits) return cols;
        }
        return 0;
    }

    private static float blockHeight(PluginKit.Ctx c, Block b, Look k, float width, int perRow) {
        switch (b.kind) {
            case "value": {
                int cols = columns(c, b, k, width, perRow);
                if (cols == 0) return Float.MAX_VALUE;
                int rows = (b.parts.size() + cols - 1) / cols;
                float h = 0;
                for (int r = 0; r < rows; r++) {
                    float rh = 0;
                    for (int i = r * cols; i < Math.min(b.parts.size(), (r + 1) * cols); i++) rh = Math.max(rh, cellHeight(b.parts.get(i), k));
                    h += rh;
                }
                return h + (rows - 1) * k.gap;
            }
            case "bar": return k.line + k.v * 0.75f + k.gap * 0.6f + Math.max(5, c.u);
            case "text": return k.small * 1.4f;
            default: return b.parts.size() * k.small * 1.55f;
        }
    }

    @Override
    boolean drawTile(String tile, PluginKit.Ctx c) {
        if (!tile.equals("card")) return false;
        draw(c, false);
        return true;
    }

    @Override
    void tapTile(String tile, PluginKit.Ctx c) {
        if (c.tile != null && "full".equals(c.tile.size)) return;  // the card would be smaller than the page
        c.host.openCard(id, "detail", c.entity, c.index);
    }

    @Override
    String cardTitle(String card) { return ""; }

    @Override
    boolean drawCard(String card, PluginKit.Ctx c) {
        if (!card.equals("detail")) return false;
        draw(c, true);
        return true;
    }

    private void draw(PluginKit.Ctx c, boolean card) {
        String[] title = {"", null};
        List<Part> parts = read(c, title);
        RectF b = c.box;
        int ink = c.ink, dim = c.dim;
        // Traffic lights: the tile's card yellow or red while one of its values is fair or poor.
        int worst = 0;
        for (Part p : parts) worst = Math.max(worst, p.tone);
        if (!card && worst >= 2 && c.whole != null) {
            c.fill.setColor(Style.pastel(worst == 3 ? "red" : "yellow"));
            c.c.drawRoundRect(c.whole, c.radius, c.radius, c.fill);
            ink = Style.DARK_TEXT;
            dim = Style.DARK_DIM;
        }
        if (title[1] != null) {
            c.text.setTextSize(c.fs * 0.85f);
            c.words(c.fit(title[1], b.width(), c.text), b.centerX(), b.centerY() + c.fs * 0.3f, c.fs * 0.85f, dim, c.regular, Paint.Align.CENTER);
            return;
        }
        float top = b.top;
        boolean named = !card && c.flag("show_name", true) && title[0] != null && !title[0].isEmpty();
        if (named) {
            c.text.setTextSize(c.fs * 0.9f);
            c.words(c.fit(title[0], b.width(), c.text), b.left, top + c.fs * 0.9f, c.fs * 0.9f, dim, c.medium, Paint.Align.LEFT);
            top += c.fs * 1.4f;
        }
        RectF room = new RectF(b.left, top, b.right, b.bottom);
        String per = card ? "auto" : c.option("per_row", "auto");
        int perRow = per.equals("all") ? MAX_PARTS : per.equals("two") ? 2 : 0;
        boolean coloured = !card && c.flag("coloured_values", false);
        // A tile one row high and wide: every part side by side.
        boolean flat = !card && room.width() >= room.height() * 2.6f && parts.size() > 1;
        float most = Math.min(c.fs * (card ? 3.4f : 3.0f), room.height() * 0.62f), least = c.fs * 0.8f;
        if (flat) {
            float cw = (room.width() - (parts.size() - 1) * c.u * 1.8f) / parts.size();
            Look k = new Look(least, c, card);
            for (float v = most; v >= least; v -= 1) {
                k = new Look(v, c, card);
                boolean fits = true;
                for (Part p : parts) fits &= flatHeight(p, k) <= room.height() && (p.kind.equals("ring") ? v * 2.3f <= cw
                        : p.kind.equals("text") || valueWidth(c, p, v) <= cw);
                if (fits) break;
            }
            for (int i = 0; i < parts.size(); i++) {
                Part p = parts.get(i);
                RectF cell = new RectF(room.left + i * (cw + c.u * 1.8f), room.top, room.left + i * (cw + c.u * 1.8f) + cw, room.bottom);
                float y = cell.top + (cell.height() - flatHeight(p, k)) / 2;
                if (p.kind.equals("text")) {
                    wrap(c, p, cell.left, cell.centerY(), cell.width(), k, ink, dim);
                } else if (p.kind.equals("ring")) {
                    ring(c, p, new RectF(cell.left, y, cell.right, y + k.v * 2.3f + k.line), k, ink, dim);
                } else {
                    value(c, p, cell.left, y, cell.width(), k, ink, dim, coloured);
                    if (p.kind.equals("bar")) bar(c, p, cell.left, y + k.line + k.v * 1.08f, cell.width(), c);
                }
            }
            return;
        }
        List<Block> blocks = blocks(parts);
        Look k = new Look(least, c, card);
        for (float v = most; v >= least; v -= 1) {
            Look t = new Look(v, c, card);
            float h = (blocks.size() - 1) * t.gap * 1.3f;
            for (Block bl : blocks) h += blockHeight(c, bl, t, room.width(), perRow);
            k = t;
            if (h <= room.height()) break;
        }
        // At the smallest look, the values two to a row or one, and only the blocks that fit whole.
        float used = 0;
        for (Block bl : blocks) {
            float h = blockHeight(c, bl, k, room.width(), perRow);
            if (h == Float.MAX_VALUE) h = blockHeight(c, bl, k, room.width(), 1);
            used += h;
        }
        used += (blocks.size() - 1) * k.gap * 1.3f;
        float y = used < room.height() ? room.top + (room.height() - used) / 2 : room.top;
        for (Block bl : blocks) {
            int pr = perRow;
            float h = blockHeight(c, bl, k, room.width(), pr);
            if (h == Float.MAX_VALUE) h = blockHeight(c, bl, k, room.width(), pr = 1);
            if (bl.kind.equals("row")) {
                // A table: as many rows as fit whole, at a size where each label keeps a few letters beside its value.
                Look t = new Look(k.v, c, card);
                for (Part p : bl.parts)
                    while (t.small > c.fs * 0.8f && c.width(p.value + (p.unit.isEmpty() ? "" : " " + p.unit), t.small, c.medium)
                            + (p.icon.isEmpty() && p.colour.isEmpty() ? 0 : t.small * 1.5f) + c.width(p.label.length() > 8 ? p.label.substring(0, 8) : p.label, t.small, c.regular) + t.small > room.width())
                        t.small -= 1;
                float rh = t.small * 1.55f;
                for (Part p : bl.parts) {
                    if (y + rh > room.bottom + 1) break;
                    row(c, p, room.left, y, room.width(), rh, t, ink, dim, coloured);
                    y += rh;
                }
                y += k.gap * 1.3f;
                continue;
            }
            if (y + h > room.bottom + 1 && !bl.kind.equals("value")) break;
            if (bl.kind.equals("value")) {
                int cols = Math.max(1, columns(c, bl, k, room.width(), pr));
                float g = k.gap * 1.5f, cw = (room.width() - (cols - 1) * g) / cols, ry = y;
                int n = bl.parts.size();
                for (int r = 0; r * cols < n; r++) {
                    float rh = 0;
                    for (int i = r * cols; i < Math.min(n, (r + 1) * cols); i++) rh = Math.max(rh, cellHeight(bl.parts.get(i), k));
                    if (ry + rh > room.bottom + 1) break;  // the rows of values that fit whole
                    rh = 0;
                    for (int i = r * cols; i < Math.min(n, (r + 1) * cols); i++) {
                        Part p = bl.parts.get(i);
                        float x = room.left + (i - r * cols) * (cw + g);
                        if (p.kind.equals("ring")) ring(c, p, new RectF(x, ry, x + cw, ry + cellHeight(p, k)), k, ink, dim);
                        else value(c, p, x, ry, cw, k, ink, dim, coloured);
                        rh = Math.max(rh, cellHeight(p, k));
                    }
                    ry += rh + k.gap;
                }
            } else if (bl.kind.equals("bar")) {
                Part p = bl.parts.get(0);
                Look small = new Look(k.v * 0.75f, c, card);
                small.label = k.label;
                small.line = k.line;
                value(c, p, room.left, y, room.width(), small, ink, dim, coloured);
                bar(c, p, room.left, y + k.line + k.v * 0.75f * 1.0f + k.gap * 0.3f, room.width(), c);
            } else {
                wrap(c, bl.parts.get(0), room.left, y + k.small * 0.7f, room.width(), k, ink, dim);
            }
            y += h + k.gap * 1.3f;
        }
    }

    private static float flatHeight(Part p, Look k) {
        if (p.kind.equals("ring")) return k.v * 2.3f + k.line;
        if (p.kind.equals("text")) return k.small * 2.8f;
        return k.line + k.v * 1.08f + (p.kind.equals("bar") ? k.gap + 6 : 0);
    }

    /** An icon, a badge ("#16") or, for a part with a colour and no icon, a dot; returns the width it took. */
    private static float mark(PluginKit.Ctx c, Part p, float x, float baseline, float size, int fallback) {
        int col = colour(p.colour, fallback);
        if (p.icon.startsWith("#")) {
            String t = p.icon.substring(1);
            if (t.length() > 8) t = t.substring(0, 8);
            float w = c.width(t, size * 0.85f, c.medium) + size * 0.6f, h = size * 1.2f;
            RectF r = new RectF(x, baseline - size * 0.98f, x + w, baseline - size * 0.98f + h);
            c.fill.setColor(colour(p.colour, c.accent));
            c.c.drawRoundRect(r, size * 0.25f, size * 0.25f, c.fill);
            c.words(t, r.centerX(), baseline, size * 0.85f, 0xFFFFFFFF, c.medium, Paint.Align.CENTER);
            return w + size * 0.4f;
        }
        if (!p.icon.isEmpty()) {
            c.icon(p.icon, x + size * 0.6f, baseline + size * 0.08f, size * 1.15f, col);
            return size * 1.5f;
        }
        if (!p.colour.isEmpty()) {
            c.fill.setColor(col);
            c.c.drawCircle(x + size * 0.3f, baseline - size * 0.34f, size * 0.28f, c.fill);
            return size * 0.9f;
        }
        return 0;
    }

    private static void value(PluginKit.Ctx c, Part p, float x, float y, float w, Look k, int ink, int dim, boolean coloured) {
        float base = y + k.label * 1.05f;
        float mx = mark(c, p, x, base, k.label, dim);
        if (!p.label.isEmpty()) {
            c.text.setTextSize(k.label);
            c.words(c.fit(p.label, w - mx, c.text), x + mx, base, k.label, dim, c.regular, Paint.Align.LEFT);
        }
        int vc = coloured ? colour(p.colour, ink) : ink;
        float vb = y + k.line + k.v * 0.86f;
        String v = p.value;
        c.text.setTextSize(k.v);
        c.text.setTypeface(c.light);
        v = c.fit(v, w, c.text);
        c.words(v, x, vb, k.v, vc, c.light, Paint.Align.LEFT);
        if (!p.unit.isEmpty()) {
            float vw = c.width(v, k.v, c.light);
            if (vw + c.width(" " + p.unit, k.v * 0.45f, c.regular) <= w) c.words(" " + p.unit, x + vw, vb, k.v * 0.45f, dim, c.regular, Paint.Align.LEFT);
        }
    }

    private static float fraction(Part p) {
        float v = number(p.value);
        if (Float.isNaN(v) || p.max == p.min) return Float.NaN;
        return Math.max(0, Math.min(1, (v - p.min) / (p.max - p.min)));
    }

    private static void bar(PluginKit.Ctx c, Part p, float x, float y, float w, PluginKit.Ctx k) {
        float h = Math.max(5, c.u);
        c.fill.setColor(c.raised);
        c.c.drawRoundRect(new RectF(x, y, x + w, y + h), h / 2, h / 2, c.fill);
        float f = fraction(p);
        if (Float.isNaN(f) || f <= 0) return;
        c.fill.setColor(colour(p.colour, c.accent));
        c.c.drawRoundRect(new RectF(x, y, x + Math.max(h, w * f), y + h), h / 2, h / 2, c.fill);
    }

    private static void ring(PluginKit.Ctx c, Part p, RectF cell, Look k, int ink, int dim) {
        float d = Math.min(cell.width(), k.v * 2.3f) * 0.92f, sw = Math.max(4, d * 0.09f);
        float cx = cell.centerX(), cy = cell.top + k.v * 1.15f;
        RectF o = new RectF(cx - d / 2 + sw / 2, cy - d / 2 + sw / 2, cx + d / 2 - sw / 2, cy + d / 2 - sw / 2);
        c.line.setStrokeWidth(sw);
        c.line.setStrokeCap(Paint.Cap.ROUND);
        c.line.setColor(c.raised);
        c.c.drawArc(o, 0, 360, false, c.line);
        float f = fraction(p);
        if (!Float.isNaN(f) && f > 0) {
            c.line.setColor(colour(p.colour, c.accent));
            c.c.drawArc(o, -90, 360 * f, false, c.line);
        }
        c.line.setStrokeCap(Paint.Cap.BUTT);
        float vs = d * 0.3f;
        c.text.setTextSize(vs);
        String v = c.fit(p.value, d - sw * 2.5f, c.text);
        c.words(v, cx, cy + (p.unit.isEmpty() ? vs * 0.36f : vs * 0.2f), vs, ink, c.light, Paint.Align.CENTER);
        if (!p.unit.isEmpty()) c.words(p.unit, cx, cy + vs * 0.2f + vs * 0.75f, vs * 0.42f, dim, c.regular, Paint.Align.CENTER);
        float lb = cell.top + k.v * 2.3f + k.label * 1.05f;
        float lw = (p.icon.isEmpty() ? 0 : k.label * 1.5f) + c.width(p.label, k.label, c.regular);
        float lx = cx - Math.min(lw, cell.width()) / 2;
        float mx = mark(c, p, lx, lb, k.label, dim);
        c.text.setTextSize(k.label);
        c.words(c.fit(p.label, cell.width() - mx, c.text), lx + mx, lb, k.label, dim, c.regular, Paint.Align.LEFT);
    }

    private static void row(PluginKit.Ctx c, Part p, float x, float y, float w, float h, Look k, int ink, int dim, boolean coloured) {
        float base = y + h / 2 + k.small * 0.36f;
        float mx = mark(c, p, x, base, k.small, dim);
        String val = p.value + (p.unit.isEmpty() ? "" : " " + p.unit);
        float vw = c.width(val, k.small, c.medium);
        c.words(val, x + w, base, k.small, coloured ? colour(p.colour, ink) : ink, c.medium, Paint.Align.RIGHT);
        c.text.setTextSize(k.small);
        c.words(c.fit(p.label, w - mx - vw - k.small, c.text), x + mx, base, k.small, ink, c.regular, Paint.Align.LEFT);
    }

    /** A line of words; a long one takes two lines where they fit. `cy` is the middle of its room. */
    private static void wrap(PluginKit.Ctx c, Part p, float x, float cy, float w, Look k, int ink, int dim) {
        String s = p.value;
        float size = k.small, mx = 0;
        if (!p.icon.isEmpty() || !p.colour.isEmpty()) mx = mark(c, p, x, cy + size * 0.36f, size, dim);
        c.text.setTextSize(size);
        c.text.setTypeface(c.regular);
        if (c.width(s, size, c.regular) <= w - mx) {
            c.words(s, x + mx, cy + size * 0.36f, size, ink, c.regular, Paint.Align.LEFT);
            return;
        }
        int cut = s.length();
        while (cut > 0 && (s.charAt(cut - 1) != ' ' || c.width(s.substring(0, cut).trim(), size, c.regular) > w - mx)) cut--;
        if (cut == 0) {
            c.words(c.fit(s, w - mx, c.text), x + mx, cy + size * 0.36f, size, ink, c.regular, Paint.Align.LEFT);
            return;
        }
        c.words(s.substring(0, cut).trim(), x + mx, cy - size * 0.32f, size, ink, c.regular, Paint.Align.LEFT);
        c.words(c.fit(s.substring(cut).trim(), w - mx, c.text), x + mx, cy + size * 1.05f, size, ink, c.regular, Paint.Align.LEFT);
    }
}
