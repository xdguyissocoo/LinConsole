package com.linconsole.controller;

import java.util.ArrayList;
import java.util.List;

/** LinConsole LAN protocol v1 (mirror of desktop Protocol.java). */
public final class Protocol {
    public static final int UDP_PORT = 17910;
    public static final int TCP_PORT = 17911;
    public static final String MAGIC = "LINCONSOLE1";

    public static final long BTN_A = 1L << 0;
    public static final long BTN_B = 1L << 1;
    public static final long BTN_UP = 1L << 2;
    public static final long BTN_DOWN = 1L << 3;
    public static final long BTN_LEFT = 1L << 4;
    public static final long BTN_RIGHT = 1L << 5;
    public static final long BTN_PLUS = 1L << 6;
    public static final long BTN_MINUS = 1L << 7;
    public static final long BTN_HOME = 1L << 8;

    public static final String C_DISCOVER = "DISCOVER";
    public static final String C_PAIR = "PAIR";
    public static final String C_JOIN = "JOIN";
    public static final String C_STATE = "STATE";
    public static final String C_MOTION = "MOTION";
    public static final String C_SLICE = "SLICE";
    public static final String C_TAP = "TAP";
    public static final String C_EVENT = "EVENT";
    public static final String C_PING = "PING";
    public static final String C_BYE = "BYE";

    public static final String S_BEACON = "BEACON";
    public static final String S_PAIR_OK = "PAIR_OK";
    public static final String S_PAIR_FAIL = "PAIR_FAIL";
    public static final String S_JOIN_OK = "JOIN_OK";
    public static final String S_JOIN_FAIL = "JOIN_FAIL";
    public static final String S_PONG = "PONG";
    public static final String S_LAUNCH = "LAUNCH";
    public static final String S_HUD = "HUD";
    public static final String S_BUZZ = "BUZZ";
    public static final String S_KICK = "KICK";

    private Protocol() {}

    public static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n").replace("\r", "");
    }

    public static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('|');
            sb.append(esc(parts[i]));
        }
        return sb.toString();
    }

    public static String[] split(String line) {
        if (line == null || line.isEmpty()) return new String[0];
        List<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                if (c == 'p') cur.append('|');
                else if (c == 'n') cur.append('\n');
                else cur.append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '|') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (escaped) cur.append('\\');
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }

    public static double d(String[] a, int i, double fallback) {
        try { return Double.parseDouble(a[i]); } catch (Exception e) { return fallback; }
    }
    public static long l(String[] a, int i, long fallback) {
        try { return Long.parseLong(a[i]); } catch (Exception e) { return fallback; }
    }
    public static int i(String[] a, int idx, int fallback) {
        try { return Integer.parseInt(a[idx]); } catch (Exception e) { return fallback; }
    }
}
