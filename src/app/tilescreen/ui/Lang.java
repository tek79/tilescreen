package app.tilescreen.ui;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import app.tilescreen.core.Json;

/**
 * The language of the state words and the dates (0.29.1): Home Assistant's words for states as Tessera's screens draw
 * them (its translations' screen.ha.*, in assets/states.json, test/lang_table.py), in the language chosen on the tablet
 * (Settings, or its Language select in Home Assistant), else the tablet's own. English is the words in the code; the
 * table holds only those that differ. The same language goes to Tessera as the "Screen language", so the words it sends
 * (a select's options, a sensor's state, durations, subtitles) come in it too.
 */
public final class Lang {
    private static volatile String code = "en";
    private static volatile Locale locale = Locale.getDefault();
    private static volatile Map<String, Object> words = new HashMap<String, Object>();
    private static Map<String, Object> table;

    /** Reads the table once. */
    public static synchronized void load(InputStream in) {
        if (table != null || in == null) return;
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            Object parsed = Json.parse(new String(out.toByteArray(), "UTF-8"));
            table = parsed instanceof Map ? Json.obj(parsed) : new HashMap<String, Object>();
        } catch (Exception e) {
            table = new HashMap<String, Object>();
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
    }

    /**
     * Uses `chosen` ("" for the tablet's own) and returns the code Tessera is told: one of its languages, the base of a
     * regional one it lacks (pt-BR is pt), else English.
     */
    public static synchronized String use(String chosen) {
        Locale system = Locale.getDefault();
        String want = chosen == null || chosen.isEmpty() ? system.getLanguage() + (system.getCountry().isEmpty() ? "" : "-" + system.getCountry()) : chosen;
        String found = "en";
        if (want.equalsIgnoreCase("en-GB")) found = "en-GB";
        else {
            String base = want.split("-")[0].toLowerCase(Locale.US);
            if (table != null && table.containsKey(base)) found = base;
        }
        code = found;
        Map<String, Object> w = table == null ? null : Json.obj(table.get(found));
        words = w == null ? new HashMap<String, Object>() : w;
        // The dates follow: the tablet's own locale where it speaks that language, else the language alone.
        locale = system.getLanguage().equals(found.split("-")[0]) ? system
                : found.equals("en-GB") ? Locale.UK : new Locale(found.split("-")[0]);
        return found;
    }

    public static String code() { return code; }

    /** The locale dates and day names are written in. */
    public static Locale locale() { return locale; }

    /** The word for `key` (as in Tessera's screen.ha: "climate.heat", "binary.door_on"), else `english`. */
    public static String word(String key, String english) {
        Object w = words.get(key);
        return w instanceof String && !((String) w).isEmpty() ? (String) w : english;
    }

    private Lang() {}
}
