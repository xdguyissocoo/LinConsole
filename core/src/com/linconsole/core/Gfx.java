package com.linconsole.core;

/** Shared drawing helpers with the same API as desktop RenderUtils, for desktop and mobile. */
public final class Gfx {
    private Gfx() {}

    public static Color rgb(int r, int g, int b) { return new Color(r, g, b); }
    public static Color argb(int a, int r, int g, int b) { return new Color(r, g, b, a); }
    public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

    public static void aa(GCanvas g) { /* both backends render antialiased */ }

    public static Font font(int size, boolean bold) {
        return new Font(size, bold);
    }

    public static void roundRect(GCanvas g, double x, double y, double w, double h, double r, Color fill) {
        g.setColor(fill);
        g.fillRoundRect((int) x, (int) y, (int) w, (int) h, (int) (r * 2), (int) (r * 2));
    }

    public static void roundRectBorder(GCanvas g, double x, double y, double w, double h, double r,
                                       Color fill, Color border, float stroke) {
        if (fill != null) {
            g.setColor(fill);
            g.fillRoundRect((int) x, (int) y, (int) w, (int) h, (int) (r * 2), (int) (r * 2));
        }
        if (border != null) {
            g.setColor(border);
            g.setStrokeWidth(stroke);
            g.drawRoundRect((int) x, (int) y, (int) w, (int) h, (int) (r * 2), (int) (r * 2));
        }
    }

    public static void gradient(GCanvas g, int x, int y, int w, int h, Color top, Color bottom) {
        g.gradientRect(x, y, w, h, top, bottom);
    }

    public static void glowText(GCanvas g, String text, int x, int y, Font f, Color core, Color glow, int radius) {
        g.setFont(f);
        g.setColor(glow);
        for (int i = radius; i >= 2; i -= 2) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0) continue;
                    g.drawString(text, x + dx * i, y + dy * i);
                }
            }
        }
        g.setColor(core);
        g.drawString(text, x, y);
    }

    public static void centerText(GCanvas g, String text, int cx, int y, Font f, Color c) {
        g.setFont(f);
        int w = g.stringWidth(text);
        g.setColor(c);
        g.drawString(text, cx - w / 2, y);
    }

    public static void centerGlowText(GCanvas g, String text, int cx, int y, Font f, Color core, Color glow) {
        g.setFont(f);
        int w = g.stringWidth(text);
        glowText(g, text, cx - w / 2, y, f, core, glow, 5);
    }

    public static Color fade(Color c, double alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Gfx.clamp(alpha, 0, 1) * 255);
    }

    public static void starfield(GCanvas g, int w, int h, long t, int count) {
        g.setColor(new Color(8, 11, 26));
        g.fillRect(0, 0, w, h);
        for (int i = 0; i < count; i++) {
            double x = ((i * 9301 + 49297) % 233280) / 233280.0 * w;
            double y = ((i * 4231 + 12773) % 199999) / 199999.0 * h;
            double twinkle = 0.35 + 0.65 * Math.abs(Math.sin(t * 0.001 + i * 1.7));
            g.setColor(new Color(180, 210, 255, (int) (twinkle * 140)));
            int s = (i % 7 == 0) ? 3 : 2;
            g.fillRect((int) x, (int) y, s, s);
        }
    }
}
