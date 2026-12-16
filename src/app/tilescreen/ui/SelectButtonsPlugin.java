package app.tilescreen.ui;

import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.tilescreen.core.Json;

/**
 * Select buttons (woldhek/tessera-plugin-select-buttons 0.1.1, MIT): a key for each option of an input_select or a
 * select, up to six, the current one lit. A tap chooses an option (select_option); the key gets a ring until Home
 * Assistant has it (8 s at most), and with Tap twice to switch the first tap only asks "Tap again" (4 s). A wide tile puts
 * the keys in a row, a tall one stacks them, a square one makes a grid: of every grid, the one whose keys are nearest
 * twice as wide as high. Each key may have an icon over, beside or instead of its words.
 */
final class SelectButtonsPlugin extends PluginKit.Plugin {
    SelectButtonsPlugin() { super("select_buttons", "0.1.1"); }

    @Override
    String[] tiles() { return new String[]{"buttons"}; }

    private static final int MAX_KEYS = 6;
    private static final long PENDING_MS = 8000, ARMED_MS = 4000;
    /** An option this long or longer may have been cut on its way (texts of 48 bytes): it shows, but cannot be chosen. */
    private static final int CUT_AT = 46;

    /** Per tile: the key a tap sent (until Home Assistant has it) and the key that asks "Tap again", with their times. */
    private static final class State {
        int pending = -1, armed = -1;
        long pendingAt, armedAt;
        String lastState = "";
    }

    private final Map<Integer, State> states = new HashMap<Integer, State>();

    @Override
    boolean drawTile(String tile, final PluginKit.Ctx c) {
        if (!tile.equals("buttons")) return false;
        final State st = stateOf(c.index);
        Map<String, Object> data = c.data();
        Map<String, Object> a = Json.obj(data.get("attributes"));
        final String state = data.get("state") instanceof String ? (String) data.get("state") : null;
        boolean wrong = "wrong_entity".equals(data.get("wait"));
        boolean available = state != null && !state.equals("unavailable");
        final List<String> choices = new ArrayList<String>();
        List<Object> raw = a == null ? null : Json.arr(a.get("options"));
        if (raw != null) for (Object o : raw) if (o instanceof String && !((String) o).isEmpty() && choices.size() < MAX_KEYS) choices.add((String) o);
        // What Home Assistant says wins: the option a tap sent has come, or something else changed it meanwhile.
        long now = SystemClock.uptimeMillis();
        boolean changed = state != null && !state.equals(st.lastState);
        if (state != null) st.lastState = state;
        if (st.pending >= 0 && (changed || st.pending >= choices.size() || choices.get(st.pending).equals(state) || now - st.pendingAt > PENDING_MS))
            st.pending = -1;
        if (st.armed >= 0 && (changed || st.armed >= choices.size() || now - st.armedAt > ARMED_MS)) st.armed = -1;
        if (st.pending >= 0 || st.armed >= 0) c.host.redraw(500);

        RectF b = c.box;
        String note = state == null || wrong || c.entity.isEmpty() ? "Choose an input select or a select"
                : choices.isEmpty() ? (available ? "No options" : "Unavailable") : null;
        if (note != null) {
            c.words(c.fit(note, b.width(), c.text), b.centerX(), b.centerY() + c.fs * 0.3f, c.fs * 0.9f, c.dim, c.regular, Paint.Align.CENTER);
            return true;
        }
        boolean showName = c.flag("show_name", true), showLabels = c.flag("show_labels", true);
        final boolean confirm = c.flag("confirm", false);
        String title = c.tile.name == null || c.tile.name.isEmpty() ? (data.get("name") instanceof String ? (String) data.get("name") : "") : c.tile.name;
        int n = choices.size();
        float g = c.u, least = 7 * c.mm, line = c.fs * 1.25f;
        float top = showName && !title.isEmpty() ? line + g : 0;
        // Every grid of `cols` columns; the best has the largest of min(width, 2 x height).
        int bestCols = 1;
        for (int attempt = 0; attempt < 2; attempt++) {
            float room = b.height() - top, bestScore = -1;
            boolean bestFits = false;
            for (int cols = 1; cols <= n; cols++) {
                int rows = (n + cols - 1) / cols;
                float w = (b.width() - (cols - 1) * g) / cols, h = (room - (rows - 1) * g) / rows;
                boolean fits = w >= least && h >= least;
                float score = Math.min(w, 2 * h);
                if ((fits && !bestFits) || (fits == bestFits && score > bestScore)) { bestCols = cols; bestScore = score; bestFits = fits; }
            }
            if (bestFits || top == 0) break;
            top = 0;  // the name takes too much: the keys first
        }
        if (top > 0) c.words(c.fit(title, b.width(), c.text), b.left, b.top + c.fs, c.fs * 0.9f, c.dim, c.regular, Paint.Align.LEFT);
        int cols = bestCols, rows = (n + cols - 1) / cols;
        float w = (b.width() - (cols - 1) * g) / cols, h = (b.height() - top - (rows - 1) * g) / rows;
        float p = w < 12 * c.mm ? c.u * 0.6f : c.u;
        // One look for all keys: the largest words in which the longest option fits.
        float words = Math.min(c.fs, h * 0.36f);
        String longest = Lang.word("tile.tap_again", "Tap again");
        for (String ch : choices) if (c.width(ch, 1, c.medium) > c.width(longest, 1, c.medium)) longest = ch;
        boolean anyIcon = false;
        for (int i = 0; i < n; i++) anyIcon |= !c.option("icon_" + (i + 1), "none").equals("none");
        float iconSize = Math.min(c.fs * 1.6f, Math.min(w, h) * 0.5f);
        String look = !anyIcon ? "words" : !showLabels ? "icon" : h >= iconSize + words * 1.3f + 2 * p ? "over" : "beside";
        if (look.equals("beside")) iconSize = Math.min(iconSize, h * 0.6f);
        float room = w - 2 * p - (look.equals("beside") ? iconSize + p * 0.6f : 0);
        while (words > c.fs * 0.6f && c.width(longest, words, c.medium) > room) words -= 1;
        if (look.equals("icon")) iconSize = Math.min(Math.min(w, h) * 0.6f, c.fs * 2.2f);
        int accent = 0xFF000000 | 0x03A9F4;
        for (int i = 0; i < n; i++) {
            final int index = i;
            final String option = choices.get(i);
            int row = i / cols, col = i % cols, inRow = row == rows - 1 ? n - row * cols : cols;
            float shift = (cols - inRow) * (w + g) / 2;
            RectF k = new RectF(b.left + shift + col * (w + g), b.top + top + row * (h + g), 0, 0);
            k.right = k.left + w;
            k.bottom = k.top + h;
            boolean active = option.equals(state), usable = available && option.length() < CUT_AT;
            boolean ringed = i == st.pending || i == st.armed;
            float radius = Math.min(Math.min(w, h) * 0.22f, 3 * c.u);
            c.fill.setColor(active ? accent : c.raised);
            c.c.drawRoundRect(k, radius, radius, c.fill);
            if (ringed) {
                c.line.setColor(accent);
                c.line.setStrokeWidth(Math.max(2, c.u * 0.45f));
                RectF in = new RectF(k.left + c.u * 0.25f, k.top + c.u * 0.25f, k.right - c.u * 0.25f, k.bottom - c.u * 0.25f);
                c.c.drawRoundRect(in, radius, radius, c.line);
            }
            int ink = active ? 0xFFFFFFFF : usable ? c.ink : c.dim;
            String label = i == st.armed ? Lang.word("tile.tap_again", "Tap again") : option;
            String icon = c.option("icon_" + (i + 1), "none");
            String mode = icon.equals("none") ? "words" : look;
            c.text.setTextSize(words);
            if (mode.equals("over")) {
                float y0 = k.top + (h - iconSize - words * 1.3f) / 2;
                c.icon(icon, k.centerX(), y0 + iconSize * 0.86f, iconSize, ink);
                c.words(c.fit(label, w - 2 * p, c.text), k.centerX(), y0 + iconSize + words * 1.05f, words, ink, c.medium, Paint.Align.CENTER);
            } else if (mode.equals("beside")) {
                c.icon(icon, k.left + p + iconSize / 2, k.centerY() + iconSize * 0.36f, iconSize, ink);
                float lx = k.left + p + iconSize + p * 0.6f;
                c.words(c.fit(label, k.right - p - lx, c.text), lx, k.centerY() + words * 0.36f, words, ink, c.medium, Paint.Align.LEFT);
            } else if (mode.equals("icon")) {
                c.icon(icon, k.centerX(), k.centerY() + iconSize * 0.36f, iconSize, ink);
            } else {
                c.words(c.fit(label, w - 2 * p, c.text), k.centerX(), k.centerY() + words * 0.36f, words, ink, c.medium, Paint.Align.CENTER);
            }
            if (!usable) continue;
            // A tap in the gap between two keys goes to the nearer one.
            c.host.tap(new RectF(k.left - g / 2, k.top - g / 2, k.right + g / 2, k.bottom + g / 2), new Runnable() {
                public void run() {
                    if (option.equals(st.lastState) && st.pending < 0) {
                        st.armed = -1;  // the current option: nothing to switch
                        return;
                    }
                    if (confirm && st.armed != index) {
                        st.armed = index;
                        st.armedAt = SystemClock.uptimeMillis();
                        return;
                    }
                    st.armed = -1;
                    String service = c.entity.startsWith("input_select.") ? "input_select.select_option"
                            : c.entity.startsWith("select.") ? "select.select_option" : null;
                    if (service == null) return;
                    Map<String, String> fields = new LinkedHashMap<String, String>();
                    fields.put("entity_id", c.entity);
                    fields.put("option", option);
                    if (c.host.perform(service, fields, null)) {
                        st.pending = index;
                        st.pendingAt = SystemClock.uptimeMillis();
                    }
                }
            });
        }
        return true;
    }

    private State stateOf(int index) {
        State s = states.get(index);
        if (s == null) states.put(index, s = new State());
        return s;
    }
}
