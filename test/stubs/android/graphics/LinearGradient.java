package android.graphics;
public class LinearGradient extends Shader {
    final float x0, y0, x1, y1; final int[] colors; final float[] stops;
    public LinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] positions, TileMode mode) {
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.colors = colors; this.stops = positions;
    }
    public LinearGradient(float x0, float y0, float x1, float y1, int c0, int c1, TileMode mode) {
        this(x0, y0, x1, y1, new int[]{c0, c1}, new float[]{0f, 1f}, mode);
    }
    java.awt.Paint awt() {
        java.awt.Color[] c = new java.awt.Color[colors.length];
        for (int i = 0; i < c.length; i++) c[i] = new java.awt.Color(colors[i], true);
        float[] s = stops.clone();
        for (int i = 1; i < s.length; i++) if (s[i] <= s[i - 1]) s[i] = Math.min(1f, s[i - 1] + 1e-4f);
        return new java.awt.LinearGradientPaint(new java.awt.geom.Point2D.Float(x0, y0), new java.awt.geom.Point2D.Float(x1 + 0.01f, y1), s, c);
    }
}
