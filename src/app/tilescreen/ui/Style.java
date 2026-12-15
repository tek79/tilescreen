package app.tilescreen.ui;

import java.util.Locale;

import app.tilescreen.core.Json;
import app.tilescreen.core.Tessera;

/** Colors and words: what a tile looks like in each state. */
final class Style {
    // The look: Tessera's Dark mode (black page, graphite cards, soft white text) or its light one.
    static int BG, CARD, CARD_ON, RAISED, TEXT, DIM, FAINT, LINE;
    private static Boolean dark;

    static {
        use(true);
    }

    static boolean isDark() { return dark == null || dark; }

    static void use(boolean d) {
        if (dark != null && dark == d) return;
        dark = d;
        if (d) {
            BG = 0xFF0F1115; CARD = 0xFF1C1F26; CARD_ON = 0xFF262A33; RAISED = 0xFF2C313B;
            TEXT = 0xFFF2F4F8; DIM = 0xFF9AA3B2; FAINT = 0xFF5D6573; LINE = 0xFF343A46;
        } else {
            BG = 0xFFE9ECF1; CARD = 0xFFFFFFFF; CARD_ON = 0xFFFFFFFF; RAISED = 0xFFEDEFF3;
            TEXT = 0xFF1E2430; DIM = 0xFF5D6573; FAINT = 0xFFB4BBC6; LINE = 0xFFD5D9E0;
        }
    }

    static final int DARK_TEXT = 0xFF1E2430, DARK_DIM = 0xFF4A5363,
            AMBER = 0xFFFFC857, BLUE = 0xFF4FC3F7, ORANGE = 0xFFFF8A50, GREEN = 0xFF81C784,
            RED = 0xFFFF6B6B, PURPLE = 0xFFB39DDB, TEAL = 0xFF4DD0C4;

    /** Tessera's pastel tile colors (core.TILE_BACKGROUNDS). */
    static int pastel(String name) {
        if (name == null) return 0;
        if (name.equals("red")) return 0xFFFADADD;
        if (name.equals("orange")) return 0xFFFFE1C6;
        if (name.equals("yellow")) return 0xFFFFF0C2;
        if (name.equals("green")) return 0xFFD9EEDC;
        if (name.equals("mint")) return 0xFFD5F0EA;
        if (name.equals("blue")) return 0xFFD9EAFB;
        if (name.equals("purple")) return 0xFFE9DDF5;
        if (name.equals("pink")) return 0xFFF7DDEC;
        if (name.equals("gray") || name.equals("grey")) return 0xFFE5E7EB;
        return 0;
    }

    /** A named color for alerts and buttons; the accent otherwise. */
    static int named(String name, int fallback) {
        int p = pastel(name);
        if (p != 0) return p;
        if (name == null) return fallback;
        if (name.equals("white")) return 0xFFFFFFFF;
        return fallback;
    }

    static boolean active(Tessera.Tile t) {
        String s = t.state == null ? "" : t.state;
        String d = t.domain();
        if (d.equals("climate")) return !s.equals("off") && !s.equals("unavailable");
        if (d.equals("cover")) return s.equals("open") || s.equals("opening");
        if (d.equals("lock")) return s.equals("unlocked") || s.equals("open");
        // Home Assistant's stateActive(), as Tessera's Tile::active: a player is active in every state but off, standby,
        // unknown and unavailable, so a TV or a receiver that is on shows its colour.
        if (d.equals("media_player")) return !s.isEmpty() && !s.equals("off") && !s.equals("standby")
                && !s.equals("unknown") && !s.equals("unavailable");
        // Every state but disarmed, as Tessera's Tile::active: armed, and the moments in between.
        if (d.equals("alarm_control_panel")) return s.startsWith("armed") || s.equals("arming") || s.equals("pending")
                || s.equals("triggered") || s.equals("disarming");
        if (d.equals("person") || d.equals("device_tracker")) return s.equals("home");
        if (d.equals("timer")) return s.equals("active");
        if (d.equals("vacuum")) return s.equals("cleaning");
        return s.equals("on") || s.equals("open") || s.equals("home") || s.equals("playing");
    }

    /**
     * Tessera's Tile::available, turned round: "unavailable", or "unknown" for all but the entities whose "unknown" still
     * takes a tap - a blind without feedback (Home Assistant's own cover keys stay on), a scene and a button.
     */
    static boolean unavailable(Tessera.Tile t) {
        if ("unavailable".equals(t.state)) return true;
        if (!"unknown".equals(t.state)) return false;
        String d = t.domain();
        // A remote is usable when unknown, as in Home Assistant: Android TV's (ADB, a Fire TV) never reports a state.
        return !(d.equals("sensor") || d.equals("cover") || d.equals("scene") || d.equals("button") || d.equals("input_button")
                || d.equals("remote")
                // A select with no option yet (WLED's preset after the lamp turns on) still takes one (Tessera 0.4.117).
                || d.equals("select") || d.equals("input_select"));
    }

    static int accent(Tessera.Tile t) {
        String d = t.domain();
        if (d.equals("light")) {
            java.util.List<Object> hs = t.list("hs_color");
            if (hs != null && hs.size() == 2 && hs.get(0) instanceof Double && hs.get(1) instanceof Double) {
                float sat = ((Double) hs.get(1)).floatValue() / 100f;
                if (sat > 0.15f) return hsv(((Double) hs.get(0)).floatValue(), Math.max(0.45f, sat * 0.8f), 1f);
            }
            return AMBER;
        }
        if (d.equals("climate")) {
            String action = t.text("hvac_action");
            String s = action != null ? action : t.state;
            if (s.startsWith("cool")) return BLUE;
            if (s.startsWith("dry") || s.startsWith("fan")) return TEAL;
            return ORANGE;
        }
        if (d.equals("cover") || d.equals("person") || d.equals("device_tracker")) return GREEN;
        if (d.equals("lock")) {
            String ls = t.state;
            return "locked".equals(ls) ? GREEN : "locking".equals(ls) || "unlocking".equals(ls) || "opening".equals(ls) ? ORANGE : RED;
        }
        if (d.equals("alarm_control_panel")) return AlarmPanel.colour(t.state);
        if (d.equals("media_player")) return BLUE;
        if (d.equals("binary_sensor")) return ORANGE;
        if (d.equals("fan") || d.equals("humidifier")) return TEAL;
        return BLUE;
    }

    static int hsv(float h, float s, float v) {
        float[] hsv = {h, s, v};
        return android.graphics.Color.HSVToColor(hsv);
    }

    /**
     * A state in words for its domain (0.29.1): Tessera's word in the chosen language (Lang, its screen.ha groups), else
     * the English below.
     */
    static String words(String domain, String state) {
        if (state == null || state.isEmpty()) return "";
        String group = domain == null ? "" : domain.equals("climate") ? "climate" : domain.equals("cover") ? "cover"
                : domain.equals("media_player") ? "media" : domain.equals("person") || domain.equals("device_tracker") ? "person"
                : domain.equals("sun") ? "sun" : domain.equals("vacuum") ? "vacuum" : domain.equals("weather") ? "weather"
                : domain.equals("alarm_control_panel") ? "alarm" : domain.equals("lock") ? "lock" : domain.equals("water_heater") ? "water_heater"
                : domain.equals("hvac_action") ? "hvac_action" : domain.equals("humidifier_action") ? "humidifier_action"
                : domain.equals("climate_fan") ? "climate_fan" : domain.equals("climate_swing") ? "climate_swing" : "";
        String english = domain != null && domain.equals("vacuum") ? VacuumCard.stateWord(state) : words(state);
        if (!group.isEmpty()) {
            String w = Lang.word(group + "." + state.replace('-', '_'), null);
            if (w != null) return w;
        }
        if (state.equals("on") || state.equals("off") || state.equals("unavailable")) return Lang.word(state, english);
        return english;
    }

    /** The tile's own state in words: Home Assistant's own word where Tessera sent one (x.w, in the same language). */
    static String stateWord(Tessera.Tile t) {
        String w = Json.str(t.extra, "w");
        return w != null && !w.isEmpty() ? w : words(t.domain(), t.state);
    }

    static String words(String state) {
        if (state == null || state.isEmpty()) return "";
        if (state.equals("on")) return "On";
        if (state.equals("off")) return "Off";
        if (state.equals("unavailable")) return "Unavailable";
        if (state.equals("unknown")) return "Unknown";
        if (state.equals("heat_cool")) return "Heat/Cool";
        if (state.equals("not_home")) return "Away";
        if (state.equals("above_horizon")) return "Above horizon";
        if (state.equals("below_horizon")) return "Below horizon";
        if (state.equals("partlycloudy")) return "Partly cloudy";
        if (state.equals("clear-night")) return "Clear";
        String s = state.replace('_', ' ').replace('-', ' ');
        return s.substring(0, 1).toUpperCase(Lang.locale()) + s.substring(1);
    }

    static String number(Double v) {
        if (v == null) return "";
        double d = v;
        if (Math.abs(d - Math.rint(d)) < 1e-9) return Long.toString((long) Math.rint(d));
        if (Math.abs(d * 10 - Math.rint(d * 10)) < 1e-9) return String.format(Locale.US, "%.1f", d);
        return String.format(Locale.US, "%.2f", d);
    }

    /** The line under a tile's name. */
    /** The screen's clock (Tessera's time format), for the times Style writes. */
    static volatile boolean clock24 = true;

    /**
     * When a script, scene or button last ran (tile_words_lvgl.h last_run_text): "Last 14:32" today, "Yesterday 14:32"
     * ("Yest. 9:15 PM" where room is short), else "Last 13 Sep"; "Never run" without a time. `epoch` in seconds.
     */
    static String lastRun(long epoch, boolean compact) {
        if (epoch <= 0) return "Never run";
        java.util.Calendar when = java.util.Calendar.getInstance(), now = java.util.Calendar.getInstance();
        when.setTimeInMillis(epoch * 1000);
        String clock = new java.text.SimpleDateFormat(clock24 ? "HH:mm" : "h:mm a", java.util.Locale.US).format(when.getTime());
        if (now.get(java.util.Calendar.YEAR) == when.get(java.util.Calendar.YEAR)) {
            int d = now.get(java.util.Calendar.DAY_OF_YEAR) - when.get(java.util.Calendar.DAY_OF_YEAR);
            if (d == 0) return "Last " + clock;
            if (d == 1) return (compact ? "Yest. " : "Yesterday ") + clock;
        }
        return "Last " + when.get(java.util.Calendar.DAY_OF_MONTH) + " "
                + new java.text.SimpleDateFormat("MMM", java.util.Locale.US).format(when.getTime());
    }

    /** The line of what runs: Running… while it runs, else when it last ran (the add-on's `last`, seconds). */
    private static String runLine(Tessera.Tile t, boolean running) {
        if (running) return "Running…";
        Double at = Json.dbl(t.extra, "last");
        return lastRun(at == null ? 0 : at.longValue(), false);
    }

    /** A clock time "HH:MM" in the screen's format: "6:52 AM" with a 12-hour clock. */
    static String clockText(String hhmm) {
        if (hhmm == null || clock24) return hhmm == null ? "" : hhmm;
        try {
            String[] p = hhmm.split(":");
            int h = Integer.parseInt(p[0].trim()), m = Integer.parseInt(p[1].trim());
            return (h % 12 == 0 ? 12 : h % 12) + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
        } catch (Exception e) {
            return hhmm;
        }
    }

    // ---- A thermostat tile's own line (Tessera firmware 0.68.0, tile_controls.h climate_tile_line) ----
    // The parts the tile names in its second line ("show:mode,target,now", the inspector's switches), in this order,
    // joined by " · ": its mode (Cool), what it is doing (Cooling), the temperature it is set to (19°, or a range) and the
    // room's ("Now 22.5°"). Without a choice: the mode, the target and the room's. One that is off says Off and, when
    // chosen, the room's temperature. Where the tile's own -/+ shows the target, the line leaves it out.
    static final int CLIMATE_MODE = 1, CLIMATE_ACTION = 2, CLIMATE_TARGET = 4, CLIMATE_NOW = 8;
    static final int CLIMATE_DEFAULT = CLIMATE_MODE | CLIMATE_TARGET | CLIMATE_NOW;

    static int climateParts(String choice) {
        if (choice == null || !choice.startsWith("show:")) return CLIMATE_DEFAULT;
        int parts = 0;
        for (String part : choice.substring(5).split(",")) {
            if (part.equals("mode")) parts |= CLIMATE_MODE;
            else if (part.equals("action")) parts |= CLIMATE_ACTION;
            else if (part.equals("target")) parts |= CLIMATE_TARGET;
            else if (part.equals("now")) parts |= CLIMATE_NOW;
        }
        return parts;
    }

    /** The line; `drop`: parts left out where the whole has no room (the room's temperature first, then the mode). */
    static String climateLine(Tessera.Tile t, int parts, boolean stepper, int drop) {
        parts &= ~drop;
        StringBuilder b = new StringBuilder();
        String unit = degree(t);
        if ("off".equals(t.state)) {
            add(b, words("climate", "off"));
        } else {
            if ((parts & CLIMATE_MODE) != 0) add(b, words("climate", t.state));
            String action = t.text("hvac_action");
            if ((parts & CLIMATE_ACTION) != 0 && action != null && !action.isEmpty()) add(b, words("hvac_action", action));
            if ((parts & CLIMATE_TARGET) != 0 && !stepper) {
                Double target = t.number("temperature"), lo = t.number("target_temp_low"), hi = t.number("target_temp_high");
                if (target != null) add(b, number(target) + unit);
                else if (lo != null && hi != null) add(b, number(lo) + " - " + number(hi) + unit);
            }
        }
        Double cur = t.number("current_temperature");
        if ((parts & CLIMATE_NOW) != 0 && cur != null) add(b, Lang.word("climate.now", "Now {value}").replace("{value}", number(cur) + unit));
        return b.toString();
    }

    private static void add(StringBuilder b, String part) {
        if (part.isEmpty()) return;
        if (b.length() > 0) b.append(" · ");
        b.append(part);
    }

    static String stateLine(Tessera.Tile t) {
        String d = t.domain(), s = t.state;
        if (unavailable(t)) return words(d, s);
        // The sun says when it rises and sets, where the add-on sent the times (runtime_tiles.h).
        if (d.equals("sun") && Json.str(t.extra, "rise") != null && Json.str(t.extra, "set") != null) {
            return clockText(Json.str(t.extra, "rise")) + " - " + clockText(Json.str(t.extra, "set"));
        }
        if (d.equals("script") || d.equals("scene") || d.equals("button") || d.equals("input_button")) {
            return runLine(t, "on".equals(s));
        }
        // An automation set to run on a tap says what a script's button says, and Off while it is switched off.
        if (d.equals("automation") && "run".equals(t.tap)) {
            boolean running = Boolean.TRUE.equals(Json.bool(t.extra, "run"));
            return running ? "Running…" : "off".equals(s) ? words(d, s) : runLine(t, false);
        }
        if (d.equals("light")) {
            Double b = t.number("brightness");
            if ("on".equals(s) && b != null) return Math.round(b / 255.0 * 100) + "%";
            return stateWord(t);
        }
        if (d.equals("fan")) {
            Double p = t.number("percentage");
            if ("on".equals(s) && p != null) return number(p) + "%";
            return stateWord(t);
        }
        if (d.equals("cover")) {
            Double p = t.number("current_position");
            if (p != null && p > 0 && p < 100) return stateWord(t) + " · " + number(p) + "%";
            return stateWord(t);
        }
        if (d.equals("climate")) return climateLine(t, climateParts(t.sub), false, 0);
        if (d.equals("media_player")) {
            String title = t.text("media_title");
            if (title != null && !title.isEmpty() && ("playing".equals(s) || "paused".equals(s))) return title;
            return stateWord(t);
        }
        if (d.equals("weather")) {
            Double temp = t.number("temperature");
            String unit = t.text("temperature_unit");
            return stateWord(t) + (temp == null ? "" : " · " + number(temp) + (unit == null ? "°" : unit));
        }
        if (d.equals("sensor") || d.equals("number") || d.equals("input_number")) {
            String unit = t.text("unit_of_measurement");
            return s + (unit == null || unit.isEmpty() ? "" : (unit.startsWith("°") || unit.equals("%") ? "" : " ") + unit);
        }
        if (d.equals("vacuum")) {
            double b = VacuumCard.battery(t);
            return stateWord(t) + (Double.isNaN(b) ? "" : " · " + Math.round(b) + "%");
        }
        if (d.equals("timer")) {
            String r = t.text("remaining");
            return words(d, s) + (r != null && !"idle".equals(s) ? " · " + r : "");
        }
        if (d.equals("binary_sensor")) {
            String dc = t.text("device_class");
            boolean on = "on".equals(s);
            if (!on && !"off".equals(s)) return stateWord(t);
            String english = null;
            if ("door".equals(dc) || "window".equals(dc) || "garage_door".equals(dc) || "opening".equals(dc)) english = on ? "Open" : "Closed";
            else if ("motion".equals(dc) || "occupancy".equals(dc) || "presence".equals(dc)) english = on ? "Detected" : "Clear";
            else if ("moisture".equals(dc)) english = on ? "Wet" : "Dry";
            else if ("lock".equals(dc)) english = on ? "Unlocked" : "Locked";
            else if ("connectivity".equals(dc)) english = on ? "Connected" : "Disconnected";
            else if ("battery".equals(dc)) english = on ? "Low" : "Normal";
            else if ("problem".equals(dc) || "safety".equals(dc) || "smoke".equals(dc) || "gas".equals(dc)) english = on ? "Detected" : "OK";
            // Tessera's word for the device class (presence says Home and Away there), else the English above.
            String w = dc == null || dc.isEmpty() ? null : Lang.word("binary." + dc + (on ? "_on" : "_off"), null);
            return w != null ? w : english != null ? english : words(d, s);
        }
        if (d.equals("scene") || d.equals("script") || d.equals("button") || d.equals("input_button")) return "";
        if (t.entity.startsWith("screen.")) return "";
        return stateWord(t);
    }

    static String degree(Tessera.Tile t) {
        String u = t.text("temperature_unit");
        return u != null && u.startsWith("°") ? u.substring(0, 1) : "°";
    }

    /** True when the tile's main text is a number worth showing large. */
    static boolean bigValue(Tessera.Tile t) {
        String d = t.domain();
        if (!(d.equals("sensor") || d.equals("number") || d.equals("input_number"))) return false;
        return Json.tryParse(t.state) instanceof Double;
    }

    private Style() {}
}
