package com.linconsole.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

public final class RenderUtils {
    private RenderUtils() {}

    public static void aa(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    public static Font font(int size, boolean bold) {
        return new Font("DejaVu Sans", bold ? Font.BOLD : Font.PLAIN, size);
    }

    public static void roundRect(Graphics2D g, double x, double y, double w, double h, double r, Color fill) {
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, r, r));
    }

    public static void roundRectBorder(Graphics2D g, double x, double y, double w, double h, double r,
                                       Color fill, Color border, float stroke) {
        RoundRectangle2D.Double rr = new RoundRectangle2D.Double(x, y, w, h, r, r);
        if (fill != null) { g.setColor(fill); g.fill(rr); }
        if (border != null) {
            g.setColor(border);
            g.setStroke(new BasicStroke(stroke));
            g.draw(rr);
        }
    }

    public static void gradient(Graphics2D g, int x, int y, int w, int h, Color top, Color bottom) {
        g.setPaint(new GradientPaint(x, y, top, x, y + h, bottom));
        g.fillRect(x, y, w, h);
        g.setPaint(null);
    }

    public static void glowText(Graphics2D g, String text, int x, int y, Font f, Color core, Color glow, int radius) {
            Graphics2D g2 = (Graphics2D) g.create();
        g2.setFont(f);
        g2.setColor(glow);
        for (int i = radius; i >= 2; i -= 2) {
            g2.setStroke(new BasicStroke(i));
            g2.drawString(text, x, y);
        }
        g2.setColor(core);
        g2.drawString(text, x, y);
        g2.dispose();
    }

    public static void centerText(Graphics2D g, String text, int cx, int y, Font f, Color c) {
        g.setFont(f);
        int w = (int) g.getFontMetrics().stringWidth(text);
        g.setColor(c);
        g.drawString(text, cx - w / 2, y);
    }

    public static void centerGlowText(Graphics2D g, String text, int cx, int y, Font f, Color core, Color glow) {
        g.setFont(f);
        int w = (int) g.getFontMetrics().stringWidth(text);
        glowText(g, text, cx - w / 2, y, f, core, glow, 6);
    }

    public static Color fade(Color c, double alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.max(0, Math.min(255, alpha * 255)));
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static void starfield(Graphics2D g, int w, int h, long t, int count) {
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
