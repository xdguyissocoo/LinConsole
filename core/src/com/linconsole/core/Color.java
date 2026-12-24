package com.linconsole.core;

/** Platform-neutral ARGB color (maps to java.awt.Color and android.graphics.Color). */
public final class Color {
    public static final Color WHITE = new Color(255, 255, 255);
    public static final Color BLACK = new Color(0, 0, 0);
    public static final Color RED = new Color(255, 0, 0);
    public static final Color ORANGE = new Color(255, 165, 0);
    public static final Color YELLOW = new Color(255, 255, 0);
    public static final Color GREEN = new Color(0, 128, 0);
    public static final Color BLUE = new Color(0, 0, 255);
    public static final Color CYAN = new Color(0, 255, 255);
    public static final Color GRAY = new Color(128, 128, 128);
    public static final Color DARK_GRAY = new Color(64, 64, 64);
    public static final Color LIGHT_GRAY = new Color(192, 192, 192);
    public static final Color PINK = new Color(255, 192, 203);
    public static final Color MAGENTA = new Color(255, 0, 255);
    public static final Color TRANSPARENT = new Color(0, 0, 0, 0);

    public final int argb;

    public Color(int r, int g, int b) { this(255, r, g, b); }
    public Color(int r, int g, int b, int a) {
        this.argb = ((a & 255) << 24) | ((r & 255) << 16) | ((g & 255) << 8) | (b & 255);
    }
    public Color(int argb) { this.argb = argb; }

    public int getRGB() { return argb; }
    public int getRed() { return (argb >> 16) & 255; }
    public int getGreen() { return (argb >> 8) & 255; }
    public int getBlue() { return argb & 255; }
    public int getAlpha() { return (argb >>> 24) & 255; }

    public Color fade(double alpha) {
        int a = (int) Gfx.clamp(alpha, 0, 1) * 255;
        return new Color(getRed(), getGreen(), getBlue(), a);
    }
}
