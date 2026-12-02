package app.tilescreen.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.tilescreen.core.Tessera;

/**
 * A robot vacuum's larger tile (docs/VACUUM.md, "A larger tile"; vacuum_tile.h, module_vacuum_tile.cpp): a small screen
 * of its own on a tile two rows high. A header (the icon, the name, the state, chips for how far it is and its battery),
 * a frame with the map, the rooms to pick, the routines or the map with the rooms, and a dock at the bottom with the
 * cleaning mode as icons and the robot's two keys, the first larger. A short tile gives way in Tessera's order: the mode
 * first, then the keys move up into the header, then a last room tile says "+N" and opens the card.
 */
final class VacuumTile {
    interface Host extends VacuumCard.Host {
        /** The tile's card, for "+N" and a tap anywhere else. */
        void openCard();
        /** The tile's card on its rooms ("By area" beside a map). */
        void openRooms();
    }

    static boolean face(String controls) {
        return controls.equals("map") || controls.equals("rooms") || controls.equals("routines") || controls.equals("map_rooms");
    }

    private static final int TEAL = 0xFF009688, ACCENT = 0xFF03A9F4, ERROR = 0xFFDB4437, CHARGING = 0xFF43A047;

    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint glyphs;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final android.content.Context context;
    /** The rooms picked on this tile, in the order of the taps. */
    final List<Integer> picks = new ArrayList<Integer>();
    private String entity = "";

    VacuumTile(android.content.Context context, TextPaint glyphs) {
        this.context = context;
        this.glyphs = glyphs;
    }

    private float u, fs, gap, key, row, pad;
    private Tessera.Tile t;
    private VacuumCard.Data d;
    private Host host;
    private int ink, dim, raised;
    private boolean avail;

    /**
     * The tile in `box` (its content), on the tile `tile` with corners of `radius` (Tessera 0.4.111, vacuum_tile.h plan):
     * one line at the bottom (the robot's icon, its name with its battery, its state, a word that opens the rooms beside
     * a map, the second key and the first) and one ground over it out to the tile's edges with the map, the rooms as
     * round icons, the routines as words, or the map with the rooms. How far a run is: a thin line on the seam between
     * the two. The cleaning mode is the card's.
     */
    void draw(Canvas c, Tessera.Tile tile, RectF box, RectF card, float radius, float unit, float fontSize, float mm, int ink, int dim,
              int raised, Host h) {
        if (!tile.entity.equals(entity)) {
            entity = tile.entity;
            picks.clear();
        }
        t = tile;
        d = VacuumCard.parse(tile);
        host = h;
        u = unit;
        fs = fontSize;
        this.ink = ink;
        this.dim = dim;
        this.raised = raised;
        avail = !Style.unavailable(tile);
        gap = 1.4f * u;
        key = Math.max(7 * mm, 8 * u);
        row = Math.max(7 * mm, 6.5f * u);
        pad = 1.2f * u;
        String face = tile.controls;
        List<String> rooms = new ArrayList<String>(), routines = new ArrayList<String>();
        if (d != null) {
            for (int i = picks.size() - 1; i >= 0; i--) if (picks.get(i) >= d.rooms.size()) picks.remove(i);
            for (VacuumCard.Room r : d.rooms) rooms.add(r.name);
            for (VacuumCard.Routine r : d.routines) routines.add(r.name);
        }
        VacuumCard.Can can = VacuumCard.can(VacuumCard.supported(tile));
        if (!can.byArea) rooms.clear();
        int first = VacuumCard.firstKey(tile.state, can), second = VacuumCard.secondKey(tile.state, can);
        // No Dock key while the robot is in its dock (Tessera 0.4.111).
        if (second == VacuumCard.K_DOCK && "docked".equals(tile.state)) second = VacuumCard.NONE;

        // The line: as high as the icon's circle, a key, or the name over the state.
        float circle = Math.min(fs * 2.7f, 11 * u);
        float lineH = Math.max(Math.max(circle, key), fs * 2.3f);
        float tilePad = box.left - card.left;
        boolean ground = box.height() - lineH - 2 * tilePad >= row;
        float footTop = ground ? box.bottom - lineH : box.centerY() - lineH / 2;
        float cy = footTop + lineH / 2;

        // The ground over the line, from the tile's own edges, with the tile's corners at its top.
        RectF hero = null, inner = null;
        if (ground) {
            hero = new RectF(card.left, card.top, card.right, footTop - tilePad);
            inner = new RectF(box.left, box.top, box.right, hero.bottom - tilePad);
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(card, radius, radius, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            fill.setColor(raised);
            c.drawRect(hero.left, hero.top, hero.right, hero.bottom, fill);
            int progress = d == null ? -1 : d.progress;
            if (progress >= 0 && ("cleaning".equals(tile.state) || "paused".equals(tile.state))) {
                float sh = Math.max(3, 0.8f * u);
                fill.setColor(withAlpha(TEAL, 60));
                c.drawRect(hero.left, hero.bottom - sh, hero.right, hero.bottom, fill);
                fill.setColor(TEAL);
                c.drawRect(hero.left, hero.bottom - sh, hero.left + hero.width() * Math.max(0, Math.min(100, progress)) / 100f, hero.bottom, fill);
            }
            c.restore();
        }

        // The keys at the right, the first one last.
        float kTop = cy - key / 2;
        RectF firstR = new RectF(box.right - key, kTop, box.right, kTop + key);
        keyAt(c, firstR, first, true, picks.size());
        float left = firstR.left;
        if (second != VacuumCard.NONE) {
            RectF secondR = new RectF(firstR.left - gap - key, kTop, firstR.left - gap, kTop + key);
            keyAt(c, secondR, second, false, 0);
            left = secondR.left;
        }
        // What gives way on a narrow line: the word that opens the rooms, then the icon with the battery.
        text.setTypeface(medium);
        text.setTextSize(fs);
        float nameLeast = Math.max(text.measureText("Vacuum"), 16 * u), tgap = 1.6f * u;
        double batteryLevel = VacuumCard.battery(tile);
        text.setTypeface(regular);
        text.setTextSize(fs * 0.8f);
        float batteryW = Double.isNaN(batteryLevel) ? 0 : text.measureText(Math.round(batteryLevel) + "%") + fs * 1.1f + u;
        // The icon gives way, and the battery with it, where the name would not keep its least beside them.
        boolean icon = left - box.left - gap - circle - tgap - batteryW >= nameLeast;
        float tx = icon ? box.left + circle + tgap : box.left;
        if (icon) {
            boolean on = "cleaning".equals(tile.state) || "returning".equals(tile.state);
            int accent = "error".equals(tile.state) ? ERROR : TEAL;
            fill.setColor(on ? withAlpha(accent, 60) : raised);
            c.drawCircle(box.left + circle / 2, cy, circle / 2, fill);
            glyphs.setColor(on ? accent : dim);
            glyphs.setTextSize(circle * 0.56f);
            c.drawText(Icons.forTile(context, tile), box.left + circle / 2, cy + circle * 0.2f, glyphs);
        }
        boolean byRoom = d != null && can.byArea && d.byRoom();
        if (icon && ground && face.equals("map") && byRoom) {
            String word = "By area";
            text.setTypeface(medium);
            text.setTextSize(fs * 0.9f);
            float pw = text.measureText(word) + key * 0.84f;
            if (left - gap - pw - gap - tx >= 2 * nameLeast) {
                RectF pill = new RectF(left - gap - pw, kTop, left - gap, kTop + key);
                fill.setColor(withAlpha(ink, 22));
                c.drawRoundRect(pill, key / 2, key / 2, fill);
                text.setColor(ink);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(word, pill.centerX(), pill.centerY() + fs * 0.32f, text);
                text.setTextAlign(Paint.Align.LEFT);
                host.tap(pill, new Runnable() {
                    public void run() { host.openRooms(); }
                });
                left = pill.left;
            }
        }
        float textW = left - gap - tx;
        // The name, with the battery beside it where the icon stands; the state under it.
        double battery = VacuumCard.battery(tile);
        String name = tile.name;
        text.setTypeface(medium);
        text.setTextSize(fs);
        text.setColor(ink);
        float nameY = cy - fs * 0.15f;
        if (icon && !Double.isNaN(battery)) {
            boolean charging = VacuumCard.charging(tile);
            int b = (int) Math.round(battery);
            String bt = b + "%";
            text.setTypeface(regular);
            text.setTextSize(fs * 0.8f);
            float bw = text.measureText(bt) + fs * 1.1f;
            text.setTypeface(medium);
            text.setTextSize(fs);
            String shown = fit(name, Math.max(0, textW - bw - u));
            c.drawText(shown, tx, nameY, text);
            float bx = tx + text.measureText(shown) + u;
            int col = charging ? CHARGING : b <= 20 ? ERROR : dim;
            glyphs.setColor(col);
            glyphs.setTextSize(fs * 0.9f);
            c.drawText(Icons.sure(context, charging ? "battery-charging" : b <= 20 ? "battery-alert" : "battery"), bx + fs * 0.45f, nameY, glyphs);
            text.setTypeface(regular);
            text.setTextSize(fs * 0.8f);
            text.setColor(col);
            c.drawText(bt, bx + fs * 0.95f, nameY, text);
        } else {
            c.drawText(fit(name, textW), tx, nameY, text);
        }
        String line = VacuumCard.stateWord(tile.state);
        if ("error".equals(tile.state) && d != null && !d.error.isEmpty()) line = d.error;
        if (!icon && !Double.isNaN(battery)) line += " · " + Math.round(battery) + "%";
        text.setTypeface(regular);
        text.setTextSize(fs * 0.85f);
        text.setColor("error".equals(tile.state) ? ERROR : dim);
        c.drawText(fit(line, textW), tx, cy + fs * 1.0f, text);

        // What the ground holds.
        if (inner == null || inner.width() <= 0 || inner.height() <= 0) return;
        if (face.equals("map")) {
            map(c, inner);
        } else if (face.equals("rooms")) {
            rooms(c, rooms, inner, 99, false);
        } else if (face.equals("routines")) {
            routines(c, routines, inner);
        } else if (face.equals("map_rooms")) {
            mapRooms(c, rooms, inner);
        }
    }

    /** The map and the rooms on one ground (map_rooms_in): side by side on a ground lying down, else the map over the rooms. */
    private void mapRooms(Canvas c, List<String> rooms, RectF r) {
        float g = 1.6f * u;
        int count = rooms.size();
        if (count == 0) {
            map(c, r);
            return;
        }
        if (r.width() * 5 >= r.height() * 8) {
            float wide = Math.min(r.width() * 3 / 5, r.height() * 3 / 2);
            RectF beside = new RectF(r.left + wide + g, r.top, r.right, r.bottom);
            if (reach(rooms, beside, 99) >= count) {
                map(c, new RectF(r.left, r.top, r.left + wide, r.bottom));
                rooms(c, rooms, beside, 99, false);
                return;
            }
            float mw = Math.min(r.width() * 2 / 5, r.height() * 3 / 2);
            map(c, new RectF(r.left, r.top, r.left + mw, r.bottom));
            rooms(c, rooms, new RectF(r.left + mw + g, r.top, r.right, r.bottom), 99, true);
            return;
        }
        for (int rows = 1; rows <= 2; rows++) {
            float strip = rows * roomNeedH() + (rows - 1) * u;
            RectF under = new RectF(r.left, r.bottom - strip, r.right, r.bottom);
            if (r.height() - strip - g < 16 * u * 0.75f || reach(rooms, under, rows) < count) continue;
            map(c, new RectF(r.left, r.top, r.right, under.top - g));
            rooms(c, rooms, under, rows, false);
            return;
        }
        float strip = Math.min(2, count) * row;
        map(c, new RectF(r.left, r.top, r.right, r.bottom - strip - g));
        rooms(c, rooms, new RectF(r.left, r.bottom - strip, r.right, r.bottom), 2, true);
    }

    // ---- the keys and the mode ----

    private void keyAt(Canvas c, final RectF r, final int k, boolean first, int counted) {
        if (k == VacuumCard.NONE) return;
        fill.setColor(!avail ? withAlpha(raised, 120) : first ? ACCENT : withAlpha(ink, 22));
        c.drawCircle(r.centerX(), r.centerY(), r.width() / 2, fill);
        glyphs.setColor(first ? 0xFFFFFFFF : ink);
        glyphs.setTextSize(r.width() * 0.5f);
        c.drawText(Icons.glyph(VacuumCard.keyIcon(k)), r.centerX(), r.centerY() + r.width() * 0.18f, glyphs);
        if (first && counted > 0 && (k == VacuumCard.K_START || k == VacuumCard.K_RESUME)) {
            // How many rooms Start cleans, on its shoulder.
            float b = r.width() * 0.38f;
            fill.setColor(TEAL);
            c.drawCircle(r.right - b * 0.35f, r.top + b * 0.35f, b / 2, fill);
            text.setTypeface(medium);
            text.setTextSize(b * 0.6f);
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(String.valueOf(counted), r.right - b * 0.35f, r.top + b * 0.35f + b * 0.21f, text);
            text.setTextAlign(Paint.Align.LEFT);
        }
        if (!avail) return;
        final boolean withPicks = first && counted > 0 && k == VacuumCard.K_START;
        host.tap(new RectF(r.left - u, r.top - u, r.right + u, r.bottom + u), new Runnable() {
            public void run() {
                if (withPicks && d != null) {
                    String areas = VacuumCard.areasTemplate(d, picks);
                    if (!areas.isEmpty()) {
                        Map<String, String> data = new LinkedHashMap<String, String>(), templates = new LinkedHashMap<String, String>();
                        data.put("entity_id", t.entity);
                        templates.put("cleaning_area_id", areas);
                        host.call("vacuum.clean_area", data, templates);
                        picks.clear();
                        return;
                    }
                }
                Map<String, String> data = new LinkedHashMap<String, String>();
                data.put("entity_id", t.entity);
                host.call(VacuumCard.service(k), data, null);
            }
        });
    }

    // ---- the map ----

    private void map(Canvas c, RectF box) {
        if (d == null || !d.hasMap() || box.width() < 16 || box.height() < 16) {
            glyphs.setColor(withAlpha(dim, 120));
            float s = Math.min(box.width(), box.height()) * 0.4f;
            glyphs.setTextSize(s);
            c.drawText(Icons.glyph(VacuumCard.ICON_ROBOT), box.centerX(), box.centerY() + s * 0.35f, glyphs);
            return;
        }
        Bitmap b = host.map(d.mapEntity, d.mapMark, Math.round(box.width()), Math.round(box.height()), raised, Style.isDark());
        if (b != null) {
            float scale = Math.min(box.width() / b.getWidth(), box.height() / b.getHeight());
            float pw = b.getWidth() * scale, ph = b.getHeight() * scale;
            RectF dst = new RectF(box.centerX() - pw / 2, box.centerY() - ph / 2, box.centerX() + pw / 2, box.centerY() + ph / 2);
            c.drawBitmap(b, new Rect(0, 0, b.getWidth(), b.getHeight()), dst, null);
        } else if (!host.mapMissing()) {
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(u * 0.8f);
            ring.setColor(withAlpha(dim, 140));
            float s = 5 * u;
            float spin = (SystemClock.uptimeMillis() % 1200) / 1200f * 360;
            c.drawArc(new RectF(box.centerX() - s / 2, box.centerY() - s / 2, box.centerX() + s / 2, box.centerY() + s / 2), spin, 270, false, ring);
        }
    }

    // ---- rooms as icon tiles (vacuum_tile.h room_grid) ----

    private float roomNeedW(List<String> rooms) {
        text.setTypeface(regular);
        text.setTextSize(fs * 0.8f);
        float w = 0;
        for (String r : rooms) w = Math.max(w, text.measureText(r));
        return Math.max(w + 2 * pad, key);
    }

    private float roomNeedH() { return Math.max(fs * 3.4f, key); }

    /** {cols, rows, w, h, shown} of the rooms in `r`, or null when not even two fit. */
    private float[] grid(List<String> rooms, RectF r, int maxRows) {
        float g = u, needW = roomNeedW(rooms), needH = roomNeedH();
        int count = rooms.size();
        int colsFit = (int) Math.max(0, (r.width() + g) / (needW + g)), rowsFit = Math.min(maxRows, (int) ((r.height() + g) / (needH + g)));
        if (colsFit == 0 || rowsFit <= 0 || count == 0) return null;
        float[] best = null;
        double score = 1e9;
        for (int rows = 1; rows <= rowsFit; rows++) {
            int cols = (count + rows - 1) / rows;
            if (cols > colsFit || cols * (rows - 1) >= count) continue;
            float w = (r.width() - (cols - 1) * g) / cols, h = Math.min((r.height() - (rows - 1) * g) / rows, 22 * u * 0.75f);
            double a = w / h, off = a > 1.2 ? a / 1.2 : 1.2 / a;
            if (off < score) {
                score = off;
                best = new float[]{cols, rows, w, h, count};
            }
        }
        if (best == null) {
            int cap = colsFit * rowsFit;
            if (cap < 2) return null;
            best = new float[]{colsFit, rowsFit, (r.width() - (colsFit - 1) * g) / colsFit,
                    Math.min((r.height() - (rowsFit - 1) * g) / rowsFit, 22 * u * 0.75f), cap - 1};
        }
        return best;
    }

    private int reach(List<String> rooms, RectF r, int maxRows) {
        float[] g = grid(rooms, r, maxRows);
        return g == null ? 0 : (int) g[4];
    }

    /**
     * The rooms in `r`: round icons over their names (rooms_in), or, with `words`, their names in rows a finger high,
     * two side by side where they fit (beside or under a map). A picked room is filled, its place in the order beside
     * it; a last "+N" opens the card.
     */
    private void rooms(Canvas c, List<String> rooms, RectF r, int maxRows, boolean words) {
        if (d == null || rooms.isEmpty()) return;
        if (words) {
            text.setTypeface(regular);
            text.setTextSize(fs * 0.85f);
            float widest = 0;
            for (String n : rooms) widest = Math.max(widest, text.measureText(n));
            wordList(c, rooms, r, widest + 3 * u, Math.min(maxRows, 99), true);
            return;
        }
        float[] gr = grid(rooms, r, maxRows);
        if (gr == null) return;
        int cols = (int) gr[0], rws = (int) gr[1], shown = (int) gr[4];
        float w = gr[2], h = gr[3], g = u;
        float used = rws * h + (rws - 1) * g, y0 = r.top + (r.height() - used) / 2;
        float disc = Math.min(Math.min(w - 2 * u, h - fs * 1.3f), fs * 3.4f);
        for (int i = 0; i < shown + (shown < rooms.size() ? 1 : 0); i++) {
            RectF p = new RectF(r.left + (i % cols) * (w + g), y0 + (i / cols) * (h + g), 0, 0);
            p.right = p.left + w;
            p.bottom = p.top + h;
            float block = disc + fs * 1.2f, top = p.centerY() - block / 2;
            float dx = p.centerX(), dy = top + disc / 2;
            if (i == shown) {
                fill.setColor(withAlpha(ink, 18));
                c.drawCircle(dx, dy, disc / 2, fill);
                text.setTypeface(medium);
                text.setTextSize(fs);
                text.setColor(dim);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText("+" + (rooms.size() - shown), dx, dy + fs * 0.35f, text);
                text.setTextAlign(Paint.Align.LEFT);
                host.tap(p, new Runnable() {
                    public void run() { host.openCard(); }
                });
                break;
            }
            final int index = i;
            int at = picks.indexOf(i);
            boolean picked = at >= 0;
            fill.setColor(picked ? ACCENT : Style.isDark() ? 0xFF2C313A : 0xFFFFFFFF);
            c.drawCircle(dx, dy, disc / 2, fill);
            VacuumCard.Room room = d.rooms.get(i);
            String g1 = room.icon > 0 ? Icons.glyph(Integer.toHexString(room.icon).toUpperCase()) : null;
            if (g1 == null) g1 = Icons.glyph(VacuumCard.ICON_ROOMS);
            glyphs.setColor(picked ? 0xFFFFFFFF : dim);
            glyphs.setTextSize(disc * 0.5f);
            c.drawText(g1, dx, dy + disc * 0.18f, glyphs);
            if (picked) {
                float b = disc * 0.36f;
                fill.setColor(TEAL);
                c.drawCircle(dx + disc * 0.36f, dy - disc * 0.36f, b / 2, fill);
                text.setTypeface(medium);
                text.setTextSize(b * 0.62f);
                text.setColor(0xFFFFFFFF);
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(String.valueOf(at + 1), dx + disc * 0.36f, dy - disc * 0.36f + b * 0.22f, text);
            }
            text.setTypeface(regular);
            text.setTextSize(fs * 0.8f);
            text.setColor(ink);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(fit(room.name, p.width() - u), dx, top + disc + fs * 1.0f, text);
            text.setTextAlign(Paint.Align.LEFT);
            if (avail) host.tap(p, new Runnable() {
                public void run() { pick(index); }
            });
        }
    }

    private void pick(int index) {
        int k = picks.indexOf(index);
        if (k >= 0) picks.remove(k);
        else if (picks.size() < VacuumCard.MAX_ROOMS) picks.add(index);
    }

    /**
     * Words in rows a finger high (words_in): side by side where the widest fits more than once, even rows, a last
     * "+N" for the rest. `rooms`: they are rooms to pick; else routines to run.
     */
    private void wordList(Canvas c, List<String> names, RectF r, float needW, int maxRows, final boolean rooms) {
        float g = u;
        int count = names.size();
        // At least one column where a finger's row fits: a long name is cut rather than the list left out.
        int fit = r.width() < row ? 0 : Math.min(2, Math.max(1, (int) ((r.width() + g) / (Math.max(needW, row) + g))));
        int rowsFit = Math.min(maxRows, (int) (r.height() / row)), cap = fit * rowsFit;
        if (cap < 1 || count < 1) return;
        int shown = count <= cap ? count : Math.max(1, cap - 1), places = Math.min(cap, count);
        int rws = (places + fit - 1) / fit, cols = (places + rws - 1) / rws;
        float cw = (r.width() - (cols - 1) * g) / cols, y0 = r.top + (r.height() - rws * row) / 2;
        for (int i = 0; i < shown + (shown < count && shown < cap ? 1 : 0); i++) {
            RectF p = new RectF(r.left + (i % cols) * (cw + g), y0 + (i / cols) * row, 0, 0);
            p.right = p.left + cw;
            p.bottom = p.top + row;
            if (i == shown) {
                text.setTypeface(medium);
                text.setTextSize(fs * 0.85f);
                text.setColor(dim);
                c.drawText("+" + (count - shown), p.left + u, p.centerY() + fs * 0.3f, text);
                host.tap(p, new Runnable() {
                    public void run() { host.openCard(); }
                });
                break;
            }
            final int index = i;
            boolean picked = rooms && picks.indexOf(i) >= 0;
            float mark = fs * 1.1f;
            glyphs.setColor(picked ? ACCENT : rooms ? dim : TEAL);
            glyphs.setTextSize(mark);
            String g1 = rooms ? Icons.sure(context, picked ? "checkbox-marked-circle" : "checkbox-blank-circle-outline")
                    : Icons.glyph(VacuumCard.ICON_PLAY);
            c.drawText(g1, p.left + mark / 2, p.centerY() + mark * 0.36f, glyphs);
            text.setTypeface(picked ? medium : regular);
            text.setTextSize(fs * 0.85f);
            text.setColor(ink);
            c.drawText(fit(names.get(i), cw - mark - 2 * u), p.left + mark + 1.2f * u, p.centerY() + fs * 0.3f, text);
            if (!avail) continue;
            if (rooms) {
                host.tap(p, new Runnable() {
                    public void run() { pick(index); }
                });
            } else {
                final String button = d.routines.get(i).entity;
                host.tap(p, new Runnable() {
                    public void run() {
                        Map<String, String> data = new LinkedHashMap<String, String>();
                        data.put("entity_id", button);
                        host.call(button.startsWith("script.") ? "script.turn_on" : "button.press", data, null);
                    }
                });
            }
        }
    }

    // ---- routines as a list of names ----

    private void routines(Canvas c, List<String> names, RectF r) {
        if (d == null || names.isEmpty()) return;
        text.setTypeface(regular);
        text.setTextSize(fs * 0.85f);
        float widest = 0;
        for (String n : names) widest = Math.max(widest, text.measureText(n));
        wordList(c, names, r, widest + fs * 1.1f + 4 * u, 99, false);
    }

    private String fit(String s, float width) {
        if (s == null || width <= 0) return "";
        return TextUtils.ellipsize(s, text, width, TextUtils.TruncateAt.END).toString();
    }

    private static int withAlpha(int color, int alpha) { return (color & 0x00FFFFFF) | (alpha << 24); }
}
