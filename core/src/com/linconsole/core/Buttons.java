package com.linconsole.core;

public final class Buttons {
    public static final long A = 1L << 0;
    public static final long B = 1L << 1;
    public static final long UP = 1L << 2;
    public static final long DOWN = 1L << 3;
    public static final long LEFT = 1L << 4;
    public static final long RIGHT = 1L << 5;
    public static final long PLUS = 1L << 6;
    public static final long MINUS = 1L << 7;
    public static final long HOME = 1L << 8;
    public static final long BTN_A = A, BTN_B = B, BTN_UP = UP, BTN_DOWN = DOWN;
    public static final long BTN_LEFT = LEFT, BTN_RIGHT = RIGHT;
    public static final long BTN_PLUS = PLUS, BTN_MINUS = MINUS, BTN_HOME = HOME;
    private Buttons() {}
}
