package com.linconsole.desktop;

import java.util.ArrayList;
import java.util.List;

/**
 * LinConsole local-network wire protocol (v1).
 * Same-LAN only: UDP beacon on 17910, token-gated line TCP on 17911.
 * Fields are '|' separated and escaped with backslash.
 */
public final class Protocol {
    public static final int UDP_PORT = 17910;
    public static final int TCP_PORT = 17911;
    public static final String MAGIC = "LINCONSOLE1";
    public static final int MAX_SLOTS = 4;

    // Button bitmask (shared with phone client)
    public static final long BTN_A = 1L << 0;
    public static final long BTN_B = 1L << 1;
    public static final long BTN_UP = 1L << 2;
    public static final long BTN_DOWN = 1L << 3;
    public static final long BTN_LEFT = 1L << 4;
    public static final long BTN_RIGHT = 1L << 5;
    public static final long BTN_PLUS = 1L << 6;
    public static final long BTN_MINUS = 1L << 7;
    public static final long BTN_HOME = 1L << 8;

    // Client -> console
    public static final String C_DISCOVER = "DISCOVER"; // UDP probe from phone -> immediate unicast BEACON
    public static final String C_PAIR = "PAIR";       // PAIR|deviceId|nickname|pin
    public static final String C_JOIN = "JOIN";       // JOIN|deviceId|token
    public static final String C_STATE = "STATE";    // STATE|tiltX|tiltY|yaw|ax|ay|az|gx|gy|gz|stickX|stickY|buttons|pointerX|pointerY|roll|pitch
    public static final String C_MOTION = "MOTION";   // MOTION|type|power|x|y
    public static final String C_SLICE = "SLICE";     // SLICE|x1|y1|x2|y2 (normalized 0..1)
    public static final String C_TAP = "TAP";         // TAP|x|y|button
    public static final String C_EVENT = "EVENT";     // EVENT|name|value
    public static final String C_PING = "PING";
    public static final String C_BYE = "BYE";

    // Console -> client
    public static final String S_BEACON = "BEACON";   // BEACON|MAGIC|name|tcpPort|deviceId|pin|gameId|slotsUsed
    public static final String S_PAIR_OK = "PAIR_OK"; // PAIR_OK|token|slot|pin
    public static final String S_PAIR_FAIL = "PAIR_FAIL";
    public static final String S_JOIN_OK = "JOIN_OK"; // JOIN_OK|slot|gameId|pin|name
    public static final String S_JOIN_FAIL = "JOIN_FAIL";
    public static final String S_PONG = "PONG";
    public static final String S_LAUNCH = "LAUNCH";   // LAUNCH|gameId|title
    public static final String S_HUD = "HUD";         // HUD|line1|line2|line3
    public static final String S_BUZZ = "BUZZ";       // BUZZ|durationMs|pattern
    public static final String S_KICK = "KICK";       // KICK|reason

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

    public static String join(String first, String[] rest) {
        StringBuilder sb = new StringBuilder(esc(first));
        if (rest != null) {
            for (String s : rest) { sb.append('|').append(esc(s)); }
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

    /** Accept private IPv4 LAN ranges (and IPv4-mapped IPv6), including loopback for local tests. */
    public static boolean isPrivateLan(String ip) {
        if (ip == null) return false;
        String v = ip.trim();
        if (v.startsWith("::ffff:")) v = v.substring(7);
        String[] p = v.split("\\.", -1);
        if (p.length != 4) return false;
        int[] o = new int[4];
        for (int i = 0; i < 4; i++) {
            try { o[i] = Integer.parseInt(p[i]); } catch (Exception e) { return false; }
            if (o[i] < 0 || o[i] > 255) return false;
        }
        if (o[0] == 10 || o[0] == 127) return true;
        if (o[0] == 192 && o[1] == 168) return true;
        if (o[0] == 172 && o[1] >= 16 && o[1] <= 31) return true;
        if (o[0] == 169 && o[1] == 254) return true; // link-local / phone hotspot fallback
        return false;
    }
}
