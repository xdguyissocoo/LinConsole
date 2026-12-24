package com.linconsole.desktop;

import com.linconsole.core.Color;
import com.linconsole.core.Font;
import com.linconsole.core.GCanvas;

import java.awt.BasicStroke;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/** Java2D implementation of the shared GCanvas interface. */
public final class Java2DCanvas implements GCanvas {
    private final Graphics2D g;

    public Java2DCanvas(Graphics2D g) {
        this.g = g;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    }

    private static java.awt.Color awt(Color c) {
        return new java.awt.Color(c.argb, true);
    }

    @Override public int width() { return g.getClipBounds() == null ? 0 : g.getClipBounds().width; }
    @Override public int height() { return g.getClipBounds() == null ? 0 : g.getClipBounds().height; }
    @Override public void save() {}
    @Override public void restore() {}
    @Override public GCanvas create() { return new Java2DCanvas((Graphics2D) g.create()); }
    @Override public void dispose() { g.dispose(); }

    @Override public void translate(double dx, double dy) { g.translate(dx, dy); }
    @Override public void rotate(double radians) { g.rotate(radians); }
    @Override public void setColor(Color color) { g.setColor(awt(color)); }
    @Override public void setStrokeWidth(float w) {
        g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    }
    @Override public void setStrokeCapRound() {
        g.setStroke(new BasicStroke(g.getStroke() instanceof BasicStroke
                ? ((BasicStroke) g.getStroke()).getLineWidth() : 1f,
                BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    }

    @Override public void fillRect(int x, int y, int w, int h) { g.fillRect(x, y, w, h); }
    @Override public void drawLine(int x1, int y1, int x2, int y2) { g.drawLine(x1, y1, x2, y2); }
    @Override public void fillOval(int x, int y, int w, int h) { g.fillOval(x, y, w, h); }
    @Override public void drawOval(int x, int y, int w, int h) { g.drawOval(x, y, w, h); }
    @Override public void drawArc(int x, int y, int w, int h, int startAngle, int sweep) {
        g.drawArc(x, y, w, h, startAngle, sweep);
    }
    @Override public void fillRoundRect(int x, int y, int w, int h, int arcW, int arcH) {
        g.fill(new RoundRectangle2D.Double(x, y, w, h, arcW, arcH));
    }
    @Override public void drawRoundRect(int x, int y, int w, int h, int arcW, int arcH) {
        g.draw(new RoundRectangle2D.Double(x, y, w, h, arcW, arcH));
    }
    @Override public void fillPolygon(int[] xs, int[] ys, int nPoints) { g.fillPolygon(xs, ys, nPoints); }
    @Override public void gradientRect(int x, int y, int w, int h, Color top, Color bottom) {
        g.setPaint(new GradientPaint(x, y, awt(top), x, y + Math.max(1, h), awt(bottom)));
        g.fillRect(x, y, w, h);
        g.setPaint(null);
    }

    @Override public void setFont(Font font) {
        g.setFont(new java.awt.Font("DejaVu Sans", font.bold ? java.awt.Font.BOLD : java.awt.Font.PLAIN, font.size));
    }
    @Override public int stringWidth(String text) { return (int) g.getFontMetrics().stringWidth(text); }
    @Override public void drawString(String text, int x, int y) { g.drawString(text, x, y); }
}
