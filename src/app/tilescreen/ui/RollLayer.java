package app.tilescreen.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Rolling text (Tessera 0.4.111, "A long tile name or second line rolls by"): a tile's name or second line that is too
 * long for its tile scrolls past slowly, round and round, with a pause at its start, and fades out at its ends.
 *
 * It is a layer of its own over the tiles: TileView hands it the lines that don't fit (and leaves them out itself), and
 * only this layer is drawn again for each step, about 25 times a second, so a rolling line costs the drawing of a few
 * words, not of the whole page. TileView hands it nothing while a card, a popup or the settings cover the page, and the
 * layer stands still (at its start) while the screen is dimmed or out of sight.
 */
public final class RollLayer extends View {
    /** One line: its text and look, where its baseline starts, and the box it may show in. */
    static final class Roll {
        String text;
        Typeface face;
        float size, x, baseline, width;
        int color, alpha = 255;
        RectF clip;

        String key() { return text + "@" + Math.round(x) + "," + Math.round(baseline) + "," + Math.round(width); }
    }

    /** Pause at the start of each round, speed in units (1 % of the short side) a second, the gap before it comes again. */
    private static final long PAUSE_MS = 2000;
    private static final float SPEED_U = 6f, GAP_U = 6f;
    private static final long STEP_MS = 40;

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private List<Roll> rolls = new ArrayList<Roll>();
    private final Map<String, Long> started = new HashMap<String, Long>();
    private boolean moving = true;

    public RollLayer(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    /** The lines of the page as TileView drew it last; a line that stays keeps its place in its round. */
    void set(List<Roll> next) {
        long now = SystemClock.uptimeMillis();
        Map<String, Long> keep = new HashMap<String, Long>();
        for (Roll r : next) {
            Long at = started.get(r.key());
            keep.put(r.key(), at != null ? at : now);
        }
        started.clear();
        started.putAll(keep);
        boolean changed = next.size() != rolls.size();
        for (int i = 0; !changed && i < next.size(); i++) changed = !next.get(i).key().equals(rolls.get(i).key());
        rolls = next;
        if (changed || !next.isEmpty()) invalidate();
    }

    /** Lit and in sight: the lines roll; else they stand at their start. */
    public void moving(boolean on) {
        if (on == moving) return;
        moving = on;
        long now = SystemClock.uptimeMillis();
        for (Map.Entry<String, Long> e : started.entrySet()) e.setValue(now);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        List<Roll> list = rolls;
        if (list.isEmpty()) return;
        float u = Math.min(getWidth(), getHeight()) / 100f;
        long now = SystemClock.uptimeMillis();
        for (Roll r : list) {
            paint.setTypeface(r.face);
            paint.setTextSize(r.size);
            float tw = paint.measureText(r.text), gap = GAP_U * u, round = tw + gap;
            Long at = started.get(r.key());
            long since = at == null ? 0 : now - at;
            float offset = 0;
            if (moving) {
                long travel = (long) (round / (SPEED_U * u) * 1000);
                long t = since % (PAUSE_MS + travel);
                offset = t < PAUSE_MS ? 0 : (t - PAUSE_MS) / 1000f * SPEED_U * u;
            }
            // The ends fade: the right always, the left while it rolls.
            float fade = Math.min(3 * u, r.width * 0.15f), w = Math.max(1, r.width);
            int solid = (r.color & 0x00FFFFFF) | (Math.min(255, (r.color >>> 24) * r.alpha / 255) << 24);
            int clear = r.color & 0x00FFFFFF;
            paint.setShader(new LinearGradient(r.x, 0, r.x + w, 0,
                    new int[]{offset > 0 ? clear : solid, solid, solid, clear},
                    new float[]{0, fade / w, 1 - fade / w, 1}, Shader.TileMode.CLAMP));
            c.save();
            c.clipRect(r.clip.left, r.clip.top, r.clip.right, r.clip.bottom);
            c.drawText(r.text, r.x - offset, r.baseline, paint);
            if (offset > 0) c.drawText(r.text, r.x - offset + round, r.baseline, paint);
            c.restore();
            paint.setShader(null);
        }
        if (moving) postInvalidateDelayed(STEP_MS);
    }
}
