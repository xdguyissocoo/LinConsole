package com.linconsole.mobile;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import com.linconsole.core.Color;
import com.linconsole.core.Font;
import com.linconsole.core.GCanvas;

/** Android Canvas implementation of the shared GCanvas interface. */
public final class AndroidCanvas implements GCanvas {
    private final Canvas c;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    public AndroidCanvas(Canvas c) {
        this.c = c;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        text.setStyle(Paint.Style.FILL);
        text.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
    }

    @Override public int width() { return c.getWidth(); }
    @Override public int height() { return c.getHeight(); }
    @Override public void save() { c.save(); }
    @Override public void restore() { c.restore(); }
    @Override public GCanvas create() { c.save(); return new SubCanvas(this); }
    @Override public void dispose() {}

    @Override public void translate(double dx, double dy) { c.translate((float) dx, (float) dy); }
    @Override public void rotate(double radians) { c.rotate((float) Math.toDegrees(radians)); }
    @Override public void setColor(Color color) {
        fill.setColor(color.argb);
        stroke.setColor(color.argb);
        text.setColor(color.argb);
    }
    @Override public void setStrokeWidth(float w) { stroke.setStrokeWidth(w); }
    @Override public void setStrokeCapRound() { stroke.setStrokeCap(Paint.Cap.ROUND); }

    @Override public void fillRect(int x, int y, int w, int h) {
        fill.setStyle(Paint.Style.FILL);
        c.drawRect(x, y, x + w, y + h, fill);
    }
    @Override public void drawLine(int x1, int y1, int x2, int y2) {
        c.drawLine(x1, y1, x2, y2, stroke);
    }
    @Override public void fillOval(int x, int y, int w, int h) {
        fill.setStyle(Paint.Style.FILL);
        rect.set(x, y, x + w, y + h);
        c.drawOval(rect, fill);
    }
    @Override public void drawOval(int x, int y, int w, int h) {
        rect.set(x, y, x + w, y + h);
        c.drawOval(rect, stroke);
    }
    @Override public void drawArc(int x, int y, int w, int h, int startAngle, int sweep) {
        rect.set(x, y, x + w, y + h);
        c.drawArc(rect, startAngle, sweep, false, stroke);
    }
    @Override public void fillRoundRect(int x, int y, int w, int h, int arcW, int arcH) {
        fill.setStyle(Paint.Style.FILL);
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, Math.max(0, arcW / 2f), Math.max(0, arcH / 2f), fill);
    }
    @Override public void drawRoundRect(int x, int y, int w, int h, int arcW, int arcH) {
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, Math.max(0, arcW / 2f), Math.max(0, arcH / 2f), stroke);
    }
    @Override public void fillPolygon(int[] xs, int[] ys, int nPoints) {
        fill.setStyle(Paint.Style.FILL);
        path.reset();
        if (nPoints > 0) path.moveTo(xs[0], ys[0]);
        for (int i = 1; i < nPoints; i++) path.lineTo(xs[i], ys[i]);
        path.close();
        c.drawPath(path, fill);
    }
    @Override public void gradientRect(int x, int y, int w, int h, Color top, Color bottom) {
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(new LinearGradient(x, y, x, y + Math.max(1, h), top.argb, bottom.argb, Shader.TileMode.CLAMP));
        c.drawRect(x, y, x + w, y + h, fill);
        fill.setShader(null);
    }

    @Override public void setFont(Font font) {
        text.setTextSize(font.size);
        text.setTypeface(android.graphics.Typeface.create("sans-serif",
                font.bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
    }
    @Override public int stringWidth(String s) { return (int) text.measureText(s); }
    @Override public void drawString(String s, int x, int y) {
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(s, x, y, text);
    }

    /** Wraps create() so dispose() calls restore() on the underlying Android Canvas exactly once. */
    private static final class SubCanvas implements GCanvas {
        private final AndroidCanvas parent;
        private boolean disposed;
        SubCanvas(AndroidCanvas parent) { this.parent = parent; }
        @Override public int width() { return parent.width(); }
        @Override public int height() { return parent.height(); }
        @Override public void save() { parent.save(); }
        @Override public void restore() { parent.restore(); }
        @Override public GCanvas create() { return parent.create(); }
        @Override public void dispose() {
            if (disposed) return;
            disposed = true;
            parent.restore();
        }
        @Override public void translate(double dx, double dy) { parent.translate(dx, dy); }
        @Override public void rotate(double radians) { parent.rotate(radians); }
        @Override public void setColor(Color color) { parent.setColor(color); }
        @Override public void setStrokeWidth(float w) { parent.setStrokeWidth(w); }
        @Override public void setStrokeCapRound() { parent.setStrokeCapRound(); }
        @Override public void fillRect(int x, int y, int w, int h) { parent.fillRect(x, y, w, h); }
        @Override public void drawLine(int x1, int y1, int x2, int y2) { parent.drawLine(x1, y1, x2, y2); }
        @Override public void fillOval(int x, int y, int w, int h) { parent.fillOval(x, y, w, h); }
        @Override public void drawOval(int x, int y, int w, int h) { parent.drawOval(x, y, w, h); }
        @Override public void drawArc(int x, int y, int w, int h, int s, int e) { parent.drawArc(x, y, w, h, s, e); }
        @Override public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) { parent.fillRoundRect(x, y, w, h, aw, ah); }
        @Override public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) { parent.drawRoundRect(x, y, w, h, aw, ah); }
        @Override public void fillPolygon(int[] xs, int[] ys, int n) { parent.fillPolygon(xs, ys, n); }
        @Override public void gradientRect(int x, int y, int w, int h, Color t, Color b) { parent.gradientRect(x, y, w, h, t, b); }
        @Override public void setFont(Font f) { parent.setFont(f); }
        @Override public int stringWidth(String s) { return parent.stringWidth(s); }
        @Override public void drawString(String s, int x, int y) { parent.drawString(s, x, y); }
    }
}
