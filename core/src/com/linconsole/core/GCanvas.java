package com.linconsole.core;

/** Platform-neutral 2D drawing surface implemented by Java2D (desktop) and Android Canvas (mobile). */
public interface GCanvas {
    int width();
    int height();
    void save();
    void restore();
    GCanvas create();
    void dispose();

    void translate(double dx, double dy);
    void rotate(double radians);

    void setColor(Color color);
    void setStrokeWidth(float w);
    void setStrokeCapRound();

    void fillRect(int x, int y, int w, int h);
    void drawLine(int x1, int y1, int x2, int y2);
    void fillOval(int x, int y, int w, int h);
    void drawOval(int x, int y, int w, int h);
    void drawArc(int x, int y, int w, int h, int startAngle, int sweep);
    void fillRoundRect(int x, int y, int w, int h, int arcW, int arcH);
    void drawRoundRect(int x, int y, int w, int h, int arcW, int arcH);
    void fillPolygon(int[] xs, int[] ys, int nPoints);
    void gradientRect(int x, int y, int w, int h, Color top, Color bottom);

    void setFont(Font font);
    int stringWidth(String text);
    void drawString(String text, int x, int y);
}
